#!/usr/bin/env bash
set -euo pipefail

backend_root="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
whisper_revision="978113305b2ead22249b881deafa131dc8884911"
whisper_sha="4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f"
piper_archive_sha="a50cb45f355b7af1f6d758c1b360717877ba0a398cc8cbe6d2a7a3a26e225992"
piper_voice_sha="5efe09e69902187827af646e1a6e9d269dee769f9877d17b16b1b46eeaaf019f"

command -v git >/dev/null || { echo "ERROR: git is required" >&2; exit 1; }
command -v cmake >/dev/null || { echo "ERROR: cmake is required" >&2; exit 1; }
command -v curl >/dev/null || { echo "ERROR: curl is required" >&2; exit 1; }

mkdir -p "$backend_root/.local" "$backend_root/model-cache/whisper" "$backend_root/model-cache/piper"
if [[ ! -d "$backend_root/.local/whisper-src/.git" ]]; then
    git clone https://github.com/ggml-org/whisper.cpp.git "$backend_root/.local/whisper-src"
fi
git -C "$backend_root/.local/whisper-src" fetch --depth 1 origin "$whisper_revision"
git -C "$backend_root/.local/whisper-src" checkout --detach "$whisper_revision"
cmake -S "$backend_root/.local/whisper-src" -B "$backend_root/.local/whisper-src/build" \
    -DCMAKE_BUILD_TYPE=Release -DGGML_CUDA=OFF -DGGML_VULKAN=OFF \
    -DWHISPER_BUILD_TESTS=OFF -DWHISPER_BUILD_SERVER=OFF
cmake --build "$backend_root/.local/whisper-src/build" --target whisper-cli -j4

whisper_model="$backend_root/model-cache/whisper/ggml-base.en-q5_1.bin"
curl -fL -o "$whisper_model" https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base.en-q5_1.bin
echo "$whisper_sha  $whisper_model" | sha256sum --check

piper_archive="$(mktemp)"
trap 'rm -f "$piper_archive"' EXIT
curl -fL -o "$piper_archive" https://github.com/rhasspy/piper/releases/download/2023.11.14-2/piper_linux_x86_64.tar.gz
echo "$piper_archive_sha  $piper_archive" | sha256sum --check
mkdir -p "$backend_root/.local/piper"
tar -xzf "$piper_archive" -C "$backend_root/.local/piper" --strip-components=1

voice_root="https://huggingface.co/rhasspy/piper-voices/resolve/2525f22960f62209936f0ae3cce3ffe7b2c18f1f/en/en_US/lessac/medium"
voice_model="$backend_root/model-cache/piper/en_US-lessac-medium.onnx"
curl -fL -o "$voice_model" "$voice_root/en_US-lessac-medium.onnx"
curl -fL -o "$voice_model.json" "$voice_root/en_US-lessac-medium.onnx.json"
echo "$piper_voice_sha  $voice_model" | sha256sum --check
echo "Speech runtimes provisioned successfully."
