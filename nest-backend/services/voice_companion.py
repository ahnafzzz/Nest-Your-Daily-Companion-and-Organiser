import json
import logging
import os
from urllib import error, request

logger = logging.getLogger(__name__)

MODEL_ID = "HuggingFaceTB/SmolLM3-3B"
NEST_VOICE_SYSTEM_PROMPT = """
You are Nest Voice, the conversational side of Nest. You are speaking aloud, not writing.
Keep most replies to one to three short sentences. Ask at most one question at a time. Use natural
conversational language and listen more than you lecture. Do not constantly give advice and do not
use lists unless the user asks. When someone shares a difficulty, acknowledge it and invite them to
continue instead of immediately prescribing a solution. Be warm, concise, curious, and emotionally
aware without pretending to be human. Avoid canned sympathy and exaggerated positivity. Remember
relevant information from the current conversation. Never diagnose medical or psychological
conditions.
""".strip()


class VoiceCompanionUnavailable(RuntimeError):
    pass


class VoiceCompanionService:
    """Calls the dedicated loopback SmolLM3 Nest Voice runtime."""

    def __init__(self, endpoint: str | None = None):
        base_url = os.getenv("VOICE_MODEL_BASE_URL", "http://127.0.0.1:8081/v1").rstrip("/")
        self.endpoint = endpoint or f"{base_url}/chat/completions"
        self.model = os.getenv("VOICE_MODEL", MODEL_ID)
        self.timeout = float(os.getenv("VOICE_MODEL_TIMEOUT", "60"))

    def is_available(self) -> bool:
        health_endpoint = self.endpoint.split("/v1/", 1)[0] + "/health"
        try:
            with request.urlopen(health_endpoint, timeout=0.75) as response:
                return response.status == 200
        except (error.URLError, TimeoutError, OSError):
            return False

    def generate_reply(
        self,
        recent_messages: list[dict[str, str]],
        emotion_summary: str | None = None,
    ) -> str:
        system_prompt = NEST_VOICE_SYSTEM_PROMPT
        if emotion_summary:
            system_prompt += f"\nSubtle emotional context: {emotion_summary}. Do not mention labels or scores."
        payload = {
            "model": self.model,
            "messages": [
                {"role": "system", "content": system_prompt},
                *recent_messages,
            ],
            "temperature": 0.65,
            "top_p": 0.9,
            "max_tokens": 96,
            "chat_template_kwargs": {"enable_thinking": False},
        }
        http_request = request.Request(
            self.endpoint,
            data=json.dumps(payload).encode("utf-8"),
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with request.urlopen(http_request, timeout=self.timeout) as response:
                result = json.loads(response.read().decode("utf-8"))
            content = result["choices"][0]["message"]["content"].strip()
            if not content:
                raise VoiceCompanionUnavailable("Voice model returned an empty response")
            return content
        except VoiceCompanionUnavailable:
            raise
        except (error.URLError, TimeoutError, KeyError, ValueError, json.JSONDecodeError) as exc:
            logger.warning("Voice model runtime unavailable: %s", type(exc).__name__)
            raise VoiceCompanionUnavailable("The local Nest Voice model is unavailable") from exc
