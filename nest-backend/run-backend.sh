#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$backend_root"

python_binary="$backend_root/.venv/bin/python"
host="${NEST_BACKEND_HOST:-127.0.0.1}"
port="${NEST_BACKEND_PORT:-8000}"
[[ -x "$python_binary" ]] || { echo "ERROR: backend virtual environment missing: $python_binary" >&2; exit 1; }
[[ -f "$backend_root/main.py" ]] || { echo "ERROR: backend source missing under $backend_root" >&2; exit 1; }
if command -v ss >/dev/null && ss -ltn "sport = :$port" | grep -q LISTEN; then
    echo "ERROR: port $port is already in use. Stop the stale backend or choose NEST_BACKEND_PORT." >&2
    exit 1
fi

export QWEN_BASE_URL="${QWEN_BASE_URL:-http://127.0.0.1:8080/v1}"
export QWEN_MODEL="${QWEN_MODEL:-Qwen/Qwen3.5-4B}"
export QWEN_TIMEOUT="${QWEN_TIMEOUT:-120}"
export QWEN_ENABLE_THINKING="${QWEN_ENABLE_THINKING:-false}"
export EMOTION_PRELOAD="${EMOTION_PRELOAD:-true}"
export STT_BINARY="${STT_BINARY:-$backend_root/.local/whisper-src/build/bin/whisper-cli}"
export STT_MODEL="${STT_MODEL:-$backend_root/model-cache/whisper/ggml-base.en-q5_1.bin}"
export TTS_BINARY="${TTS_BINARY:-$backend_root/.local/piper/piper}"
export TTS_MODEL="${TTS_MODEL:-$backend_root/model-cache/piper/en_US-lessac-medium.onnx}"
export TTS_CONFIG="${TTS_CONFIG:-$TTS_MODEL.json}"

echo "Starting Nest FastAPI on $host:$port"
[[ -x "$STT_BINARY" && -f "$STT_MODEL" ]] && echo "STT ready (CPU): $STT_MODEL" || echo "WARNING: STT unavailable; run provision-speech.sh" >&2
[[ -x "$TTS_BINARY" && -f "$TTS_MODEL" && -f "$TTS_CONFIG" ]] && echo "TTS ready (CPU): $TTS_MODEL" || echo "WARNING: TTS unavailable; run provision-speech.sh" >&2
if [[ "$host" == "0.0.0.0" ]]; then
    echo "WARNING: FastAPI will be reachable from the LAN; allow only trusted networks/firewall peers." >&2
fi

exec "$python_binary" -m uvicorn main:app --host "$host" --port "$port"
