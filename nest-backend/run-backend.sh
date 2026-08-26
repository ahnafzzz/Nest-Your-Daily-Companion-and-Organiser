#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$backend_root"

export QWEN_BASE_URL="${QWEN_BASE_URL:-http://127.0.0.1:8080/v1}"
export QWEN_MODEL="${QWEN_MODEL:-Qwen/Qwen3.5-4B}"
export QWEN_TIMEOUT="${QWEN_TIMEOUT:-120}"
export QWEN_ENABLE_THINKING="${QWEN_ENABLE_THINKING:-false}"

exec .venv/bin/python -m uvicorn main:app \
    --host "${NEST_BACKEND_HOST:-0.0.0.0}" \
    --port "${NEST_BACKEND_PORT:-8000}"
