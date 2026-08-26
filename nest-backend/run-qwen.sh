#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
runtime_root="$backend_root/.local/llama/usr"
model_path="$backend_root/model-cache/qwen/Qwen_Qwen3.5-4B-Q4_K_M.gguf"
server_binary="$runtime_root/bin/llama-server"
port="${QWEN_PORT:-8080}"

[[ -x "$server_binary" ]] || { echo "ERROR: llama-server missing or not executable: $server_binary" >&2; exit 1; }
[[ -f "$model_path" ]] || { echo "ERROR: Qwen3.5 GGUF missing: $model_path" >&2; exit 1; }
if command -v ss >/dev/null && ss -ltn "sport = :$port" | grep -q LISTEN; then
    echo "ERROR: port $port is already in use. Stop the existing runtime or set QWEN_PORT." >&2
    exit 1
fi
echo "Starting Companion Qwen on loopback port $port"
echo "Model: $model_path"

export LD_LIBRARY_PATH="$runtime_root/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"

exec "$server_binary" \
    --model "$model_path" \
    --host 127.0.0.1 \
    --port "$port" \
    --ctx-size 4096 \
    --threads 8 \
    --threads-batch 8 \
    --device Vulkan1 \
    --gpu-layers auto \
    --fit on \
    --fit-target 512 \
    --flash-attn on \
    --parallel 1 \
    --alias Qwen/Qwen3.5-4B
