import logging
import os
from pathlib import Path
import subprocess
import threading
import time

from services.voice_companion import VoiceCompanionService

logger = logging.getLogger(__name__)
BACKEND_ROOT = Path(__file__).resolve().parents[1]


class VoiceRuntimeUnavailable(RuntimeError):
    pass


class VoiceRuntimeController:
    """Owns one SmolLM process and lightweight conversation-keyed activity state."""

    def __init__(
        self,
        service: VoiceCompanionService | None = None,
        launcher: Path | None = None,
        startup_timeout: float | None = None,
        idle_seconds: float | None = None,
    ):
        self.service = service or VoiceCompanionService()
        self.launcher = launcher or BACKEND_ROOT / "run-smollm.sh"
        self.startup_timeout = startup_timeout or float(os.getenv("VOICE_MODEL_STARTUP_TIMEOUT", "30"))
        self.idle_seconds = idle_seconds or float(os.getenv("VOICE_MODEL_IDLE_SECONDS", "45"))
        self._lock = threading.RLock()
        self._process: subprocess.Popen | None = None
        self._sessions: dict[str, float] = {}
        self._active_requests = 0
        self._shutdown_timer: threading.Timer | None = None
        self._state = "unavailable"
        self._log_handle = None

    @property
    def state(self) -> str:
        with self._lock:
            if self.service.is_available():
                return "available"
            if self._state == "starting":
                return "starting"
            return "unavailable"

    def prepare_session(self, conversation_id: str) -> None:
        with self._lock:
            self._sessions[conversation_id] = time.monotonic()
            self._cancel_shutdown_locked()
            if self.service.is_available():
                self._state = "available"
                self._schedule_idle_check_locked()
                return
            self._start_locked()
        self._wait_until_ready()
        with self._lock:
            self._sessions[conversation_id] = time.monotonic()
            self._state = "available"
            self._schedule_idle_check_locked()

    def begin_turn(self, conversation_id: str) -> VoiceCompanionService:
        self.prepare_session(conversation_id)
        with self._lock:
            self._active_requests += 1
            self._sessions[conversation_id] = time.monotonic()
            self._cancel_shutdown_locked()
            return self.service

    def finish_turn(self, conversation_id: str) -> None:
        with self._lock:
            self._active_requests = max(0, self._active_requests - 1)
            if conversation_id in self._sessions:
                self._sessions[conversation_id] = time.monotonic()
            self._schedule_idle_check_locked()

    def end_session(self, conversation_id: str) -> None:
        with self._lock:
            self._sessions.pop(conversation_id, None)
            self._schedule_idle_check_locked()

    def shutdown(self) -> None:
        with self._lock:
            self._sessions.clear()
            self._cancel_shutdown_locked()
            self._stop_locked()

    def _start_locked(self) -> None:
        if self._process is not None and self._process.poll() is None:
            self._state = "starting"
            return
        if not self.launcher.is_file() or not os.access(self.launcher, os.X_OK):
            raise VoiceRuntimeUnavailable("Nest Voice runtime launcher is unavailable")
        runtime_dir = BACKEND_ROOT / ".runtime"
        runtime_dir.mkdir(parents=True, exist_ok=True)
        self._log_handle = (runtime_dir / "smollm.log").open("ab")
        try:
            self._process = subprocess.Popen(
                [str(self.launcher)],
                cwd=BACKEND_ROOT,
                stdout=self._log_handle,
                stderr=subprocess.STDOUT,
            )
            self._state = "starting"
            logger.info("voice_runtime state=starting")
        except OSError as exc:
            self._close_log_locked()
            self._state = "unavailable"
            raise VoiceRuntimeUnavailable("Nest Voice runtime could not start") from exc

    def _wait_until_ready(self) -> None:
        deadline = time.monotonic() + self.startup_timeout
        while time.monotonic() < deadline:
            with self._lock:
                process = self._process
                if process is not None and process.poll() is not None:
                    self._state = "unavailable"
                    self._process = None
                    self._close_log_locked()
                    raise VoiceRuntimeUnavailable("Nest Voice runtime exited during startup")
            if self.service.is_available():
                logger.info("voice_runtime state=available")
                return
            time.sleep(0.1)
        with self._lock:
            self._stop_locked()
        raise VoiceRuntimeUnavailable("Nest Voice runtime timed out during startup")

    def _schedule_idle_check_locked(self) -> None:
        self._cancel_shutdown_locked()
        self._shutdown_timer = threading.Timer(self.idle_seconds, self._shutdown_if_idle)
        self._shutdown_timer.daemon = True
        self._shutdown_timer.start()

    def _shutdown_if_idle(self) -> None:
        with self._lock:
            self._shutdown_timer = None
            if self._active_requests > 0:
                self._schedule_idle_check_locked()
                return
            cutoff = time.monotonic() - self.idle_seconds
            self._sessions = {
                conversation_id: activity
                for conversation_id, activity in self._sessions.items()
                if activity > cutoff
            }
            if self._sessions:
                self._schedule_idle_check_locked()
                return
            self._stop_locked()

    def _stop_locked(self) -> None:
        process = self._process
        self._process = None
        self._state = "unavailable"
        if process is not None and process.poll() is None:
            process.terminate()
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                process.kill()
                process.wait(timeout=5)
            logger.info("voice_runtime state=stopped")
        self._close_log_locked()

    def _cancel_shutdown_locked(self) -> None:
        if self._shutdown_timer is not None:
            self._shutdown_timer.cancel()
            self._shutdown_timer = None

    def _close_log_locked(self) -> None:
        if self._log_handle is not None:
            self._log_handle.close()
            self._log_handle = None
