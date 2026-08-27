#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
qwen_port="${QWEN_PORT:-8080}"
backend_port="${NEST_BACKEND_PORT:-8000}"
backend_host="${NEST_BACKEND_HOST:-127.0.0.1}"
qwen_health="http://127.0.0.1:${qwen_port}/health"
backend_health="http://127.0.0.1:${backend_port}/api/v1/health"
runtime_dir="$backend_root/.runtime"
qwen_log="$runtime_dir/qwen.log"
backend_log="$runtime_dir/backend.log"
qwen_pid=""
backend_pid=""

mkdir -p "$runtime_dir"

stop_owned_process() {
    local pid="${1:-}"
    [[ -n "$pid" ]] || return 0
    kill -0 "$pid" 2>/dev/null || return 0
    kill "$pid" 2>/dev/null || true
    for _ in {1..50}; do
        kill -0 "$pid" 2>/dev/null || return 0
        sleep 0.1
    done
    echo "WARNING: PID $pid did not stop gracefully; forcing shutdown" >&2
    kill -KILL "$pid" 2>/dev/null || true
}

cleanup() {
    trap - EXIT INT TERM
    stop_owned_process "$backend_pid"
    stop_owned_process "$qwen_pid"
}
trap cleanup EXIT INT TERM

wait_for_url() {
    local name="$1" url="$2" pid="$3" timeout_seconds="$4" log_file="$5"
    local deadline=$((SECONDS + timeout_seconds))
    while (( SECONDS < deadline )); do
        if [[ -n "$pid" ]] && ! kill -0 "$pid" 2>/dev/null; then
            echo "ERROR: $name exited before becoming ready" >&2
            tail -n 40 "$log_file" >&2 || true
            return 1
        fi
        if curl --silent --show-error --fail --max-time 2 "$url" >/dev/null 2>&1; then
            return 0
        fi
        sleep 0.25
    done
    echo "ERROR: $name was not ready after ${timeout_seconds}s" >&2
    tail -n 40 "$log_file" >&2 || true
    return 1
}

command -v curl >/dev/null || { echo "ERROR: curl is required" >&2; exit 1; }
[[ -x "$backend_root/run-qwen.sh" ]] || { echo "ERROR: run-qwen.sh is missing or not executable" >&2; exit 1; }
[[ -x "$backend_root/run-backend.sh" ]] || { echo "ERROR: run-backend.sh is missing or not executable" >&2; exit 1; }

if curl --silent --show-error --fail --max-time 2 "$qwen_health" >/dev/null 2>&1; then
    echo "Using existing ready Qwen server on 127.0.0.1:$qwen_port"
else
    echo "Starting Qwen3.5-4B..."
    : >"$qwen_log"
    QWEN_PORT="$qwen_port" "$backend_root/run-qwen.sh" >>"$qwen_log" 2>&1 &
    qwen_pid=$!
    wait_for_url "Qwen" "$qwen_health" "$qwen_pid" 120 "$qwen_log"
fi

if curl --silent --show-error --fail --max-time 2 "$backend_health" >/dev/null 2>&1; then
    echo "Using existing ready FastAPI server on 127.0.0.1:$backend_port"
else
    echo "Starting FastAPI and loading cached EmoPillars..."
    : >"$backend_log"
    QWEN_BASE_URL="http://127.0.0.1:${qwen_port}/v1" \
        QWEN_TIMEOUT="${QWEN_TIMEOUT:-120}" \
        NEST_BACKEND_HOST="$backend_host" \
        NEST_BACKEND_PORT="$backend_port" \
        "$backend_root/run-backend.sh" >>"$backend_log" 2>&1 &
    backend_pid=$!
    wait_for_url "FastAPI" "$backend_health" "$backend_pid" 120 "$backend_log"
fi

echo
echo "Nest backend ready:"
echo "FastAPI bind: http://$backend_host:$backend_port"
echo "Qwen: http://127.0.0.1:$qwen_port"
echo "Logs: $runtime_dir"

if [[ -z "$qwen_pid" && -z "$backend_pid" ]]; then
    echo "Both services were already running; this launcher owns no processes."
    exit 0
fi

echo "Press Ctrl+C to stop the processes started by this launcher."
if [[ -n "$qwen_pid" && -n "$backend_pid" ]]; then
    wait -n "$qwen_pid" "$backend_pid"
elif [[ -n "$qwen_pid" ]]; then
    wait "$qwen_pid"
else
    wait "$backend_pid"
fi
