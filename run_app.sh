#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$project_root"
command -v adb >/dev/null || { echo "ERROR: adb is not installed or not on PATH" >&2; exit 1; }

mapfile -t devices < <(adb devices | awk '$2 == "device" {print $1}')
if (( ${#devices[@]} == 0 )); then
    echo "ERROR: no authorized Android emulator or device is connected" >&2
    exit 1
fi

echo "Building and installing Nest debug APK..."
./gradlew installDebug
for device in "${devices[@]}"; do
    echo "Launching Nest on $device"
    adb -s "$device" shell am start \
        -n com.example.nestyourdailyemotionalcompanion/.MainActivity >/dev/null
done
