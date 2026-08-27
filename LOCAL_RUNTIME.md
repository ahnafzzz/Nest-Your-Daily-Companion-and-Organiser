# Nest local runtime quick reference

The authoritative architecture, provisioning, privacy, troubleshooting, and demo documentation is
in [README.md](README.md).

For the normal emulator/demo workflow:

```bash
./start-nest.sh
```

Press Ctrl+C to stop the persistent Qwen and FastAPI services. Text and turn-based voice chat use
this local runtime. Voice requires the project-local whisper.cpp, Piper, and SmolLM3 artifacts:

```bash
./nest-backend/provision-speech.sh
```

Android uploads one app-private turn WAV to FastAPI. FastAPI invokes whisper.cpp and Piper as
short-lived CPU subprocesses and routes reply generation to the CPU-only SmolLM3 runtime on the
loopback-only port 8081. FastAPI starts SmolLM3 when a voice session begins, reuses it across that
session, and stops it after the end-session grace period. Text and Notebook continue using the
Qwen3.5 runtime on port 8080. The persistent conversation recording remains in Android app-private
storage.

The Android emulator defaults to `http://10.0.2.2:8000/`. Open Dashboard settings and choose
**Developer / Local Runtime Status** to check health or change the URL without reinstalling.

## Physical Android device

The phone and development host must be reachable on the same trusted LAN. Start FastAPI
deliberately on the LAN interface:

```bash
NEST_BACKEND_HOST=0.0.0.0 ./nest-backend/run-backend.sh
```

Find the host's private LAN address and configure Android with a URL such as
`http://192.168.1.20:8000/`. Permit TCP port 8000 only from the trusted LAN in the host
firewall. LAN HTTP is unencrypted: other devices on that network may observe conversation
traffic, so do not use it on public/untrusted Wi-Fi. Prefer HTTPS for anything beyond the
local university prototype.

Both llama.cpp ports 8080 and 8081 stay bound to `127.0.0.1`; never expose them directly. Only FastAPI may be
LAN-accessible when explicitly requested. Return FastAPI to its default loopback binding
after physical-device testing.

The health endpoint reports FastAPI, core, voice, emotion, STT, and TTS readiness separately:

```bash
curl http://127.0.0.1:8000/api/v1/health
```
