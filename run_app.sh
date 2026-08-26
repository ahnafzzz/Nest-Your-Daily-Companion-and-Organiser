#!/bin/bash

# Navigate to project root if not already there
cd "$(dirname "$0")"

echo "🚀 Building and installing Nest..."
if ./gradlew installDebug; then
    echo "✅ Build Successful. Launching app..."
    devices=$(adb devices | grep -w "device" | cut -f1)
    for device in $devices; do
        echo "Starting on target device: $device..."
        adb -s "$device" shell am start -n com.example.nestyourdailyemotionalcompanion/.MainActivity
    done
else
    echo "❌ Build Failed. Please check the logs above."
    exit 1
fi
