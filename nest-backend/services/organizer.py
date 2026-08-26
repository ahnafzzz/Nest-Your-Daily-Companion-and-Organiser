import hashlib
import json
import logging
import os
from datetime import datetime, timezone
from pathlib import Path
import subprocess
import threading
import time
from urllib import error, request

from pydantic import BaseModel, ConfigDict, Field, ValidationError

from models import (
    BrainDumpResponse,
    OrganizerEventResponse,
    OrganizerMemoryResponse,
    OrganizerTaskResponse,
)

logger = logging.getLogger(__name__)

MODEL_ID = "Qwen/Qwen3-1.7B"
BACKEND_ROOT = Path(__file__).resolve().parents[1]


class OrganizerUnavailable(RuntimeError):
    pass


class OrganizerInvalidOutput(RuntimeError):
    pass


class _RawTask(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str = Field(min_length=1, max_length=240)
    description: str | None = Field(default=None, max_length=2_000)
    due_at: str | None = None
    priority: str | None = None


class _RawEvent(BaseModel):
    model_config = ConfigDict(extra="forbid")

    title: str = Field(min_length=1, max_length=240)
    description: str | None = Field(default=None, max_length=2_000)
    start_at: str | None = None
    end_at: str | None = None
    location: str | None = Field(default=None, max_length=500)


class _RawMemory(BaseModel):
    model_config = ConfigDict(extra="forbid")

    content: str = Field(min_length=1, max_length=4_000)
    category: str | None = Field(default=None, max_length=100)


class _RawOrganizerResult(BaseModel):
    model_config = ConfigDict(extra="forbid")

    tasks: list[_RawTask] = Field(max_length=50)
    events: list[_RawEvent] = Field(max_length=50)
    memories: list[_RawMemory] = Field(max_length=50)
    unresolved: list[str] = Field(max_length=100)


ORGANIZER_JSON_SCHEMA = {
    "type": "object",
    "additionalProperties": False,
    "required": ["tasks", "events", "memories", "unresolved"],
    "properties": {
        "tasks": {
            "type": "array",
            "maxItems": 50,
            "items": {
                "type": "object",
                "additionalProperties": False,
                "required": ["title", "description", "due_at", "priority"],
                "properties": {
                    "title": {"type": "string", "minLength": 1},
                    "description": {"type": ["string", "null"]},
                    "due_at": {"type": ["string", "null"]},
                    "priority": {"type": ["string", "null"]},
                },
            },
        },
        "events": {
            "type": "array",
            "maxItems": 50,
            "items": {
                "type": "object",
                "additionalProperties": False,
                "required": ["title", "description", "start_at", "end_at", "location"],
                "properties": {
                    "title": {"type": "string", "minLength": 1},
                    "description": {"type": ["string", "null"]},
                    "start_at": {"type": ["string", "null"]},
                    "end_at": {"type": ["string", "null"]},
                    "location": {"type": ["string", "null"]},
                },
            },
        },
        "memories": {
            "type": "array",
            "maxItems": 50,
            "items": {
                "type": "object",
                "additionalProperties": False,
                "required": ["content", "category"],
                "properties": {
                    "content": {"type": "string", "minLength": 1},
                    "category": {"type": ["string", "null"]},
                },
            },
        },
        "unresolved": {
            "type": "array",
            "maxItems": 100,
            "items": {"type": "string"},
        },
    },
}

ORGANIZER_SYSTEM_PROMPT = """
You are Nest Organizer. Convert the user's brain dump into structured organizer data only.
Assign each fact to exactly one primary category: tasks are actions to complete, events are things
happening at a date/time, and memories are durable facts/preferences/notes. Do not copy an event or
task into memories, do not turn an event into a task, and treat "remember that X" as a memory rather
than a task. Never invent a date, time, location, priority, or detail. Use null when information is
missing. Put only genuinely ambiguous information that prevents safe structuring in unresolved.
Only emit RFC 3339 timestamps with a timezone when the user's wording and supplied current time are
sufficient to determine them. An event may have a null start_at when its timing is ambiguous. Do
not provide advice or prose outside the schema. Classification examples: "submit the report
tomorrow" is a task; "project meeting tomorrow from 2 PM to 3 PM" is an event; "remember that my
supervisor prefers email" is a memory; and "remember to email my supervisor" is a task.
""".strip()


class OrganizerService:
    """Runs exact Qwen3-1.7B transiently on CPU for one extraction at a time."""

    _inference_lock = threading.Lock()

    def __init__(self):
        runtime_root = Path(
            os.getenv("ORGANIZER_RUNTIME_ROOT", BACKEND_ROOT / ".local/llama/usr")
        )
        self.server_binary = Path(
            os.getenv("ORGANIZER_SERVER_BINARY", runtime_root / "bin/llama-server")
        )
        self.library_path = runtime_root / "lib"
        self.model_path = Path(
            os.getenv(
                "ORGANIZER_MODEL_PATH",
                BACKEND_ROOT / "model-cache/qwen/Qwen_Qwen3-1.7B-Q4_K_M.gguf",
            )
        )
        self.host = "127.0.0.1"
        self.port = int(os.getenv("ORGANIZER_PORT", "8081"))
        self.timeout = float(os.getenv("ORGANIZER_TIMEOUT", "120"))
        self.startup_timeout = float(os.getenv("ORGANIZER_STARTUP_TIMEOUT", "30"))
        self.context_size = int(os.getenv("ORGANIZER_CONTEXT_SIZE", "4096"))

    def is_available(self) -> bool:
        return self.server_binary.is_file() and os.access(self.server_binary, os.X_OK) and self.model_path.is_file()

    def organize(self, source_text: str) -> BrainDumpResponse:
        with self._inference_lock:
            process = self._start_server()
            try:
                self._wait_until_ready(process)
                raw_content = self._request_extraction(source_text)
                return self._validate_result(source_text, raw_content)
            finally:
                self._stop_server(process)

    def _start_server(self) -> subprocess.Popen:
        if not self.server_binary.is_file() or not self.model_path.is_file():
            raise OrganizerUnavailable("The local Nest organizer model is unavailable")
        environment = os.environ.copy()
        existing_library_path = environment.get("LD_LIBRARY_PATH")
        environment["LD_LIBRARY_PATH"] = str(self.library_path) + (
            f":{existing_library_path}" if existing_library_path else ""
        )
        command = [
            str(self.server_binary),
            "--model", str(self.model_path),
            "--host", self.host,
            "--port", str(self.port),
            "--ctx-size", str(self.context_size),
            "--threads", "8",
            "--threads-batch", "8",
            "--device", "none",
            "--gpu-layers", "0",
            "--flash-attn", "off",
            "--parallel", "1",
            "--alias", MODEL_ID,
        ]
        try:
            return subprocess.Popen(
                command,
                env=environment,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
            )
        except OSError as exc:
            logger.warning("Organizer runtime could not start: %s", type(exc).__name__)
            raise OrganizerUnavailable("The local Nest organizer model is unavailable") from exc

    def _wait_until_ready(self, process: subprocess.Popen) -> None:
        deadline = time.monotonic() + self.startup_timeout
        health_url = f"http://{self.host}:{self.port}/health"
        while time.monotonic() < deadline:
            if process.poll() is not None:
                raise OrganizerUnavailable("The local Nest organizer model failed to load")
            try:
                with request.urlopen(health_url, timeout=1) as response:
                    if response.status == 200:
                        return
            except (error.URLError, TimeoutError):
                time.sleep(0.1)
        raise OrganizerUnavailable("The local Nest organizer model timed out while loading")

    def _request_extraction(self, source_text: str) -> str:
        now = datetime.now(timezone.utc).isoformat()
        payload = {
            "model": MODEL_ID,
            "messages": [
                {"role": "system", "content": ORGANIZER_SYSTEM_PROMPT},
                {
                    "role": "user",
                    "content": f"Current UTC time: {now}\nBrain dump:\n{source_text}",
                },
            ],
            "temperature": 0.0,
            "max_tokens": 1_000,
            "chat_template_kwargs": {"enable_thinking": False},
            "response_format": {
                "type": "json_schema",
                "json_schema": {
                    "name": "brain_dump",
                    "strict": True,
                    "schema": ORGANIZER_JSON_SCHEMA,
                },
            },
        }
        http_request = request.Request(
            f"http://{self.host}:{self.port}/v1/chat/completions",
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with request.urlopen(http_request, timeout=self.timeout) as response:
                result = json.loads(response.read().decode("utf-8"))
            return result["choices"][0]["message"]["content"]
        except (error.URLError, TimeoutError, KeyError, ValueError, json.JSONDecodeError) as exc:
            logger.warning("Organizer inference failed: %s", type(exc).__name__)
            raise OrganizerUnavailable("The local Nest organizer model is unavailable") from exc

    def _validate_result(self, source_text: str, raw_content: str) -> BrainDumpResponse:
        try:
            decoded = json.loads(raw_content)
            raw = _RawOrganizerResult.model_validate(decoded)
        except (json.JSONDecodeError, ValidationError, TypeError) as exc:
            logger.warning("Organizer returned invalid structured output: %s", type(exc).__name__)
            raise OrganizerInvalidOutput("The organizer returned invalid structured data") from exc

        normalized_source = " ".join(source_text.split())
        brain_dump_id = hashlib.sha256(normalized_source.encode("utf-8")).hexdigest()[:24]
        unresolved = [
            cleaned for item in raw.unresolved
            if (cleaned := self._clean_optional(item)) is not None
        ]

        tasks = []
        for index, item in enumerate(raw.tasks):
            due_at = self._timestamp_or_none(item.due_at, f"Task '{item.title}' due date", unresolved)
            priority = self._clean_optional(item.priority)
            if priority and priority.lower() not in normalized_source.lower():
                priority = None
            tasks.append(
                OrganizerTaskResponse(
                    id=self._item_id(brain_dump_id, "task", index, item.title),
                    title=item.title.strip(),
                    description=self._clean_optional(item.description),
                    due_at=due_at,
                    priority=priority,
                )
            )

        events = []
        for index, item in enumerate(raw.events):
            start_at = self._timestamp_or_none(
                item.start_at, f"Event '{item.title}' start time", unresolved
            )
            end_at = self._timestamp_or_none(
                item.end_at, f"Event '{item.title}' end time", unresolved
            )
            if start_at is None:
                unresolved.append(f"Event '{item.title.strip()}' needs a specific date and time.")
            if start_at is not None and end_at is not None and end_at < start_at:
                unresolved.append(f"Event '{item.title.strip()}' has an end before its start.")
                end_at = None
            events.append(
                OrganizerEventResponse(
                    id=self._item_id(brain_dump_id, "event", index, item.title),
                    title=item.title.strip(),
                    description=self._clean_optional(item.description),
                    start_at=start_at,
                    end_at=end_at,
                    location=self._clean_optional(item.location),
                )
            )

        memories = [
            OrganizerMemoryResponse(
                id=self._item_id(brain_dump_id, "memory", index, item.content),
                content=item.content.strip(),
                category=self._clean_optional(item.category),
            )
            for index, item in enumerate(raw.memories)
        ]

        event_descriptions = {
            self._normalized_text(item.description)
            for item in events
            if item.description and item.start_at is not None
        }
        memories = [
            item for item in memories
            if (item.category or "").lower() not in {"task", "event"}
            and self._normalized_text(item.content) not in event_descriptions
        ]
        memory_contents = {self._normalized_text(item.content) for item in memories}
        tasks = [
            item for item in tasks
            if self._normalized_text(item.description) not in event_descriptions
            and not any(
                event.start_at is not None
                and self._word_set(event.title).issubset(self._word_set(item.title))
                for event in events
            )
            and not (
                item.title.lower().startswith("remember that ")
                and self._normalized_text(item.description or item.title) in memory_contents
            )
        ]
        normalized_source_lower = self._normalized_text(source_text)
        ambiguous_markers = {
            marker for marker in ("sometime", "someday", "later", "eventually", "one day")
            if marker in normalized_source_lower
        }
        if ambiguous_markers:
            action_prefixes = ("meet ", "call ", "visit ", "attend ", "schedule ", "book ")
            memories = [
                item for item in memories
                if not (
                    self._normalized_text(item.content).startswith(action_prefixes)
                    and any(marker in self._normalized_text(item.content) for marker in ambiguous_markers)
                )
            ]
            unresolved.append(
                f"Scheduling remains ambiguous: {' '.join(source_text.split())}"
            )
        task_descriptions = {
            self._normalized_text(item.description)
            for item in tasks
            if item.description and item.due_at is not None
        }
        categorized_text = event_descriptions | memory_contents | task_descriptions
        unresolved = [
            item for item in unresolved if self._normalized_text(item) not in categorized_text
        ]
        return BrainDumpResponse(
            brain_dump_id=brain_dump_id,
            source_text=source_text,
            tasks=tasks,
            events=events,
            memories=memories,
            unresolved=list(dict.fromkeys(unresolved)),
        )

    @staticmethod
    def _timestamp_or_none(value: str | None, label: str, unresolved: list[str]) -> int | None:
        if value is None or value.strip().lower() in {"", "null", "none", "unknown", "n/a"}:
            return None
        try:
            parsed = datetime.fromisoformat(value.strip().replace("Z", "+00:00"))
            if parsed.tzinfo is None:
                raise ValueError("timezone required")
            return int(parsed.timestamp() * 1_000)
        except (ValueError, OverflowError):
            unresolved.append(f"{label} could not be resolved: {value.strip()}")
            return None

    @staticmethod
    def _clean_optional(value: str | None) -> str | None:
        if value is None:
            return None
        cleaned = value.strip()
        return None if cleaned.lower() in {"", "null", "none", "unknown", "n/a"} else cleaned

    @staticmethod
    def _item_id(brain_dump_id: str, kind: str, index: int, value: str) -> str:
        material = f"{brain_dump_id}|{kind}|{index}|{' '.join(value.split()).lower()}"
        return hashlib.sha256(material.encode("utf-8")).hexdigest()[:24]

    @staticmethod
    def _normalized_text(value: str | None) -> str:
        return " ".join((value or "").split()).strip().rstrip(".").lower()

    @staticmethod
    def _word_set(value: str) -> set[str]:
        return {word.strip(".,!?;:()[]{}\"'").lower() for word in value.split() if word.strip()}

    @staticmethod
    def _stop_server(process: subprocess.Popen) -> None:
        if process.poll() is not None:
            return
        process.terminate()
        try:
            process.wait(timeout=5)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=5)
