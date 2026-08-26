# Nest local runtime quick reference

The authoritative architecture, provisioning, privacy, troubleshooting, and demo documentation is
in [README.md](README.md).

For the normal emulator/demo workflow:

```bash
./start-nest.sh
```

Press Ctrl+C to stop both services. Voice uses CPU-only whisper.cpp and Piper subprocesses managed
by FastAPI. Provision them once before starting the backend:

```bash
./nest-backend/provision-speech.sh
```

No additional voice server or port is started. A voice turn uploads its temporary WAV only
to FastAPI, which deletes its temporary inference copy after transcription. The persistent
conversation recording remains in Android app-private storage.

The Android emulator defaults to `http://10.0.2.2:8000/`. Open **Local AI runtime**
on the Dashboard to check health or change the URL without reinstalling the app.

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

llama.cpp stays bound to `127.0.0.1:8080`; never expose it directly. Only FastAPI may be
LAN-accessible when explicitly requested. Return FastAPI to its default loopback binding
after physical-device testing.

The health endpoint reports FastAPI separately from Companion and Organizer readiness:

```bash
curl http://127.0.0.1:8000/api/v1/health
```
