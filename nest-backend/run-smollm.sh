#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
runtime_root="${LLAMA_RUNTIME_ROOT:-$backend_root/.local/llama/usr}"
server_binary="${LLAMA_SERVER_BINARY:-$runtime_root/bin/llama-server}"
model_path="${SMOLLM_MODEL_PATH:-$backend_root/model-cache/smollm/HuggingFaceTB_SmolLM3-3B-Q4_K_M.gguf}"
port="${SMOLLM_PORT:-8081}"

[[ -x "$server_binary" ]] || { echo "ERROR: llama-server missing: $server_binary" >&2; exit 1; }
[[ -f "$model_path" ]] || { echo "ERROR: SmolLM3 GGUF missing: $model_path" >&2; exit 1; }
if command -v ss >/dev/null && ss -ltn "sport = :$port" | grep -q LISTEN; then
    echo "ERROR: port $port is already in use. Stop the existing runtime or set SMOLLM_PORT." >&2
    exit 1
fi

echo "Starting Nest Voice SmolLM3 CPU runtime on loopback port $port"
export LD_LIBRARY_PATH="$runtime_root/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
exec "$server_binary" \
    --model "$model_path" \
    --host 127.0.0.1 \
    --port "$port" \
    --ctx-size "${SMOLLM_CONTEXT_SIZE:-2048}" \
    --threads "${SMOLLM_THREADS:-8}" \
    --threads-batch "${SMOLLM_BATCH_THREADS:-8}" \
    --device none \
    --gpu-layers 0 \
    --flash-attn off \
    --parallel 1 \
    --alias HuggingFaceTB/SmolLM3-3B
