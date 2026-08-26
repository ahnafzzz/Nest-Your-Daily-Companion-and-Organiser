#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
runtime_root="$backend_root/.local/llama/usr"
model_path="$backend_root/model-cache/qwen/Qwen_Qwen3.5-4B-Q4_K_M.gguf"

export LD_LIBRARY_PATH="$runtime_root/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"

exec "$runtime_root/bin/llama-server" \
    --model "$model_path" \
    --host 127.0.0.1 \
    --port 8080 \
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
