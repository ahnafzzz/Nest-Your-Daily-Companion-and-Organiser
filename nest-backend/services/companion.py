import json
import logging
import os
from urllib import error, request

logger = logging.getLogger(__name__)

MODEL_ID = "Qwen/Qwen3.5-4B"
NEST_SYSTEM_PROMPT = """
You are Nest, an emotionally aware AI companion. Be warm, natural, practical, and concise
unless detail is useful. You may occasionally be playful. Do not sound robotic or force
positivity. Never pretend to be human or a therapist, and never diagnose mental-health
conditions. Use emotional context naturally without quoting scores or classifier labels.
Ask a grounded follow-up when it would help, and offer concrete support when appropriate.
""".strip()


class CompanionUnavailable(RuntimeError):
    pass


class CompanionService:
    """Calls exact Qwen3.5-4B weights hosted by a local llama.cpp server."""

    def __init__(self, endpoint: str | None = None):
        base_url = os.getenv("QWEN_BASE_URL", "http://127.0.0.1:8080/v1").rstrip("/")
        self.endpoint = endpoint or f"{base_url}/chat/completions"
        self.model = os.getenv("QWEN_MODEL", MODEL_ID)
        self.timeout = float(os.getenv("QWEN_TIMEOUT", "120"))
        self.enable_thinking = os.getenv("QWEN_ENABLE_THINKING", "false").lower() == "true"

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
        emotion_summary: str | None,
    ) -> str:
        system_prompt = NEST_SYSTEM_PROMPT
        if emotion_summary:
            system_prompt += f"\nCurrent emotional context: {emotion_summary}."
        payload = {
            "model": self.model,
            "messages": [{"role": "system", "content": system_prompt}, *recent_messages],
            "temperature": 0.7,
            "max_tokens": 240,
            "chat_template_kwargs": {"enable_thinking": self.enable_thinking},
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
                raise CompanionUnavailable("Companion returned an empty response")
            return content
        except CompanionUnavailable:
            raise
        except (error.URLError, TimeoutError, KeyError, ValueError, json.JSONDecodeError) as exc:
            logger.warning("Companion runtime unavailable: %s", type(exc).__name__)
            raise CompanionUnavailable("The local Nest companion model is unavailable") from exc
