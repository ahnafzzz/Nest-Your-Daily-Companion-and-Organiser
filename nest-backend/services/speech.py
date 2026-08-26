import os
from pathlib import Path
import re
import subprocess
import tempfile

BACKEND_ROOT = Path(__file__).resolve().parents[1]


class SttUnavailable(RuntimeError):
    pass


class SttFailed(RuntimeError):
    pass


class TtsUnavailable(RuntimeError):
    pass


class TtsFailed(RuntimeError):
    pass


class SpeechService:
    """Short-lived CPU-only whisper.cpp and Piper inference; no runtime ports are exposed."""

    def __init__(self):
        self.whisper_binary = Path(os.getenv(
            "STT_BINARY", BACKEND_ROOT / ".local/whisper-src/build/bin/whisper-cli"
        ))
        self.whisper_model = Path(os.getenv(
            "STT_MODEL", BACKEND_ROOT / "model-cache/whisper/ggml-base.en-q5_1.bin"
        ))
        self.piper_binary = Path(os.getenv(
            "TTS_BINARY", BACKEND_ROOT / ".local/piper/piper"
        ))
        self.piper_model = Path(os.getenv(
            "TTS_MODEL", BACKEND_ROOT / "model-cache/piper/en_US-lessac-medium.onnx"
        ))
        self.piper_config = Path(os.getenv("TTS_CONFIG", f"{self.piper_model}.json"))
        self.stt_timeout = float(os.getenv("STT_TIMEOUT", "45"))
        self.tts_timeout = float(os.getenv("TTS_TIMEOUT", "30"))

    def stt_available(self) -> bool:
        return self.whisper_binary.is_file() and os.access(self.whisper_binary, os.X_OK) and self.whisper_model.is_file()

    def tts_available(self) -> bool:
        return self.piper_binary.is_file() and os.access(self.piper_binary, os.X_OK) and self.piper_model.is_file() and self.piper_config.is_file()

    def transcribe(self, wav_bytes: bytes) -> str:
        if not self.stt_available():
            raise SttUnavailable("The local speech-to-text runtime is unavailable")
        if len(wav_bytes) < 45:
            return ""
        with tempfile.TemporaryDirectory(prefix="nest-stt-") as directory:
            audio_path = Path(directory) / "turn.wav"
            audio_path.write_bytes(wav_bytes)
            command = [
                str(self.whisper_binary), "-m", str(self.whisper_model), "-f", str(audio_path),
                "-l", "en", "-t", "6", "-nt", "-np", "-ng",
            ]
            try:
                result = subprocess.run(command, capture_output=True, text=True, timeout=self.stt_timeout, check=True)
            except (OSError, subprocess.TimeoutExpired, subprocess.CalledProcessError) as exc:
                raise SttFailed("Speech transcription failed") from exc
        lines = []
        for line in result.stdout.splitlines():
            cleaned = " ".join(line.split()).strip()
            if not cleaned or re.fullmatch(r"\[[^]]+\]", cleaned):
                continue
            lines.append(cleaned)
        return " ".join(lines).strip()

    def synthesize(self, text: str) -> bytes:
        if not self.tts_available():
            raise TtsUnavailable("The local text-to-speech runtime is unavailable")
        with tempfile.TemporaryDirectory(prefix="nest-tts-") as directory:
            output_path = Path(directory) / "reply.wav"
            command = [
                str(self.piper_binary), "--model", str(self.piper_model),
                "--config", str(self.piper_config), "--output_file", str(output_path),
            ]
            try:
                subprocess.run(
                    command, input=text, capture_output=True, text=True,
                    timeout=self.tts_timeout, check=True,
                )
                audio = output_path.read_bytes()
            except (OSError, subprocess.TimeoutExpired, subprocess.CalledProcessError) as exc:
                raise TtsFailed("Speech synthesis failed") from exc
        if len(audio) < 45:
            raise TtsFailed("Speech synthesis returned empty audio")
        return audio
