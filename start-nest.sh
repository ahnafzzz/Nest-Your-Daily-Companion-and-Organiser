#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
backend_root="$project_root/nest-backend"
qwen_port="${QWEN_PORT:-8080}"
backend_port="${NEST_BACKEND_PORT:-8000}"
runtime_dir="$(mktemp -d -t nest-runtime.XXXXXX)"
qwen_log="$runtime_dir/qwen.log"
backend_log="$runtime_dir/backend.log"
qwen_pid=""
backend_pid=""

cleanup() {
    trap - EXIT INT TERM
    stop_child "$backend_pid"
    stop_child "$qwen_pid"
    rm -rf -- "$runtime_dir"
}

stop_child() {
    local pid="${1:-}"
    [[ -n "$pid" ]] || return 0
    if kill -0 "$pid" 2>/dev/null; then
        kill "$pid" 2>/dev/null || true
        for _ in {1..50}; do
            kill -0 "$pid" 2>/dev/null || break
            sleep 0.1
        done
        if kill -0 "$pid" 2>/dev/null; then
            echo "WARNING: runtime PID $pid did not stop gracefully; forcing shutdown" >&2
            kill -KILL "$pid" 2>/dev/null || true
        fi
    fi
    wait "$pid" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

command -v curl >/dev/null || { echo "ERROR: curl is required" >&2; exit 1; }
[[ -x "$backend_root/run-qwen.sh" ]] || { echo "ERROR: run-qwen.sh is missing or not executable" >&2; exit 1; }
[[ -x "$backend_root/run-backend.sh" ]] || { echo "ERROR: run-backend.sh is missing or not executable" >&2; exit 1; }

wait_for_url() {
    local name="$1" url="$2" pid="$3" timeout_seconds="$4" log_file="$5"
    local deadline=$((SECONDS + timeout_seconds))
    while (( SECONDS < deadline )); do
        if ! kill -0 "$pid" 2>/dev/null; then
            echo "ERROR: $name stopped before becoming ready" >&2
            tail -n 30 "$log_file" >&2 || true
            return 1
        fi
        if curl --silent --show-error --fail --max-time 1 "$url" >/dev/null 2>&1; then
            return 0
        fi
        sleep 0.25
    done
    echo "ERROR: $name was not ready after ${timeout_seconds}s" >&2
    tail -n 30 "$log_file" >&2 || true
    return 1
}

echo "Starting Qwen3.5 Companion runtime..."
QWEN_PORT="$qwen_port" "$backend_root/run-qwen.sh" >"$qwen_log" 2>&1 &
qwen_pid=$!
wait_for_url "Qwen" "http://127.0.0.1:$qwen_port/health" "$qwen_pid" 120 "$qwen_log"
echo "Qwen model ready on 127.0.0.1:$qwen_port"

echo "Starting FastAPI and preloading EmoPillars..."
QWEN_BASE_URL="http://127.0.0.1:$qwen_port/v1" \
    NEST_BACKEND_PORT="$backend_port" \
    "$backend_root/run-backend.sh" >"$backend_log" 2>&1 &
backend_pid=$!
wait_for_url "FastAPI" "http://127.0.0.1:$backend_port/api/v1/health" "$backend_pid" 120 "$backend_log"

health="$(curl --silent --show-error --fail "http://127.0.0.1:$backend_port/api/v1/health")"
echo "Nest is ready: $health"
echo "Runtime logs: $runtime_dir"
echo "Press Ctrl+C to stop Qwen and FastAPI cleanly."

wait -n "$qwen_pid" "$backend_pid"
echo "ERROR: a Nest runtime stopped unexpectedly" >&2
exit 1
