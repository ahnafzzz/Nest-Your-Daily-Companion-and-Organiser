# Nest — local companion and organizer MVP

Nest is a university prototype combining an Android app with local-host AI inference. The
organizer is offline-first on Android; AI requests travel only between Android and a developer
machine running FastAPI. Text, voice, emotion, and organizer inference use the local Nest stack.
Firebase remains in use for authentication and
analytics, so the complete application should not be described as fully offline.

## Architecture

```text
Android (Compose + ViewModels)
  ├─ Room: conversations, messages, emotion records, tasks, events, memories, surveys
  ├─ DataStore: selected FastAPI URL
  ├─ text ─────────────────────────────┐
  ├─ voice: AudioRecord → FastAPI voice turn ─┤       ├─ SmolLM3 llama.cpp :8081 (lazy, CPU)
  └─ Notebook organizer extraction ───────────┘       ├─ Qwen3.5 llama.cpp :8080 (loopback)
                                               ├─ EmoPillars/Transformers (CPU)
                                               ├─ whisper.cpp (CPU subprocess)
                                               └─ Piper (CPU subprocess)
```

Android Room is the organizer source of truth. Backend SQLite stores Companion context,
messages, emotion signals, validated session insights, and pending candidate review state. Notebook extraction results are validated by FastAPI, validated again on
Android, and inserted into Room with stable IDs. Tasks, events, memories, Today, and conversation
history continue to work while FastAPI and every model are stopped.

## Models and responsibilities

| Purpose | Exact model/runtime | Local artifact size |
|---|---|---:|
| Companion replies | `Qwen/Qwen3.5-4B`, llama.cpp Vulkan, Q4_K_M GGUF | 3,013,027,808 B |
| Emotion context | `alex-shvets/roberta-large-emopillars-contextless-goemotions`, Transformers CPU | 1,424,969,793 B cached |
| Organizer extraction | `Qwen/Qwen3.5-4B`, shared Nest Core llama.cpp runtime | same resident model |
| Provisioned Nest Voice | `HuggingFaceTB/SmolLM3-3B`, llama.cpp CPU, Q4_K_M GGUF | 1,915,305,792 B |
| Voice STT | whisper.cpp `base.en` q5_1 | 59,721,011 B |
| Voice TTS | Piper `en_US-lessac-medium` | 63,201,294 B |

Qwen3.5 generates conversation and schema-constrained organizer JSON using separate prompts.
EmoPillars supplies multi-label emotional context only and is not diagnostic. whisper.cpp and Piper
are deliberately CPU-only because the RTX 3050 Laptop GPU has 4 GiB VRAM and resident Qwen3.5
uses about 3 GiB. Notebook extraction reuses the resident Qwen3.5 server rather than loading a
second organizer model.

Checked model artifacts:

```text
13c16f426047e2de38cd075bdade4a7bcbc8c774384876f677740cda65f8a983  Qwen_Qwen3.5-4B-Q4_K_M.gguf
519732558d5fa7420ab058e1b776dcfe73da78013c2fe59c7ca43c325ef89132  HuggingFaceTB_SmolLM3-3B-Q4_K_M.gguf
4baf70dd0d7c4247ba2b81fafd9c01005ac77c2f9ef064e00dcf195d0e2fdd2f  ggml-base.en-q5_1.bin
5efe09e69902187827af646e1a6e9d269dee769f9877d17b16b1b46eeaaf019f  en_US-lessac-medium.onnx
```

## Requirements and provisioning

- Linux x86_64 host; the verified machine uses an i7-12650H, 31 GiB RAM, and RTX 3050 Laptop GPU
- working Vulkan/NVIDIA driver for Companion acceleration
- Android Studio/SDK, JDK 11+, and an emulator or Android 7.0+ device
- project-local `nest-backend/.venv` containing `requirements.txt`
- project-local llama.cpp runtime under `nest-backend/.local/llama/usr`
- the Qwen3.5 GGUF file used by `nest-backend/run-qwen.sh`
- an intentionally provisioned local Hugging Face cache for the exact EmoPillars model

Provision voice after reviewing its pinned revisions and checksums:

```bash
./nest-backend/provision-speech.sh
```

SmolLM3 is the dedicated Nest Voice reply model. FastAPI starts it lazily when Android opens a
voice session, reuses the same process across turns, and stops the owned process after the session
ends and the configured idle grace period expires. It can also be started independently for
diagnostics:

```bash
./nest-backend/run-smollm.sh
```

It binds only to `127.0.0.1:8081`, runs CPU-only with a 2048-token context, and leaves the
Qwen3.5 Vulkan runtime on `127.0.0.1:8080` unchanged. `POST /api/v1/nest/voice-session/{id}/start`
waits for readiness before Android enables recording; the corresponding `/end` endpoint schedules
shutdown without interrupting an active turn.

Provision EmoPillars into the normal local Hugging Face cache before runtime (FastAPI never
downloads it during startup):

```bash
cd nest-backend
./.venv/bin/python -c 'from transformers import AutoModelForSequenceClassification, AutoTokenizer; m="alex-shvets/roberta-large-emopillars-contextless-goemotions"; AutoTokenizer.from_pretrained(m); AutoModelForSequenceClassification.from_pretrained(m)'
```

Qwen GGUF provisioning is deliberate and external to application startup. Preserve the exact
model identities, filenames, quantization, and checksums above; do not silently substitute a
different model. Runtime paths and timeouts are configurable through the environment variables
documented in `nest-backend/.env.example`.

## Start and stop

For the emulator/demo, one command starts Qwen, waits until the model health endpoint responds,
starts FastAPI, preloads EmoPillars, and waits for FastAPI health:

```bash
./start-nest.sh
```

The exact manual startup order is:

```bash
# Terminal 1: Nest Core / Qwen3.5
./nest-backend/run-qwen.sh

# Terminal 2: FastAPI, EmoPillars, Whisper and Piper integration
./nest-backend/run-backend.sh
```

SmolLM3 does not need a third persistent terminal. Opening Nest Voice calls the voice-session
start endpoint, which launches the loopback-only CPU runtime on port 8081, waits for readiness,
reuses it for the session, and shuts it down after the configured grace period.

Press Ctrl+C once; the launcher terminates and waits for both child processes. Logs live in a
temporary directory printed by the launcher and are removed on clean shutdown. Individual
scripts remain available for diagnostics:

```bash
./nest-backend/run-qwen.sh
./nest-backend/run-backend.sh
curl http://127.0.0.1:8000/api/v1/health
```

Build and test Android, then install/launch on every authorized connected target:

```bash
./gradlew testDebugUnitTest assembleDebug
./run_app.sh
```

The emulator default is `http://10.0.2.2:8000/`. Open the Dashboard settings and choose
**Developer / Local Runtime Status** to validate, save, and health-check another URL without
reinstalling. Runtime details and backend URLs stay out of the normal Home experience.

### Physical device

Use only a trusted private LAN. The phone and host must reach each other, the host firewall must
allow TCP 8000 from the phone, and FastAPI must be deliberately LAN-bound:

```bash
NEST_BACKEND_HOST=0.0.0.0 ./start-nest.sh
```

Configure `http://<host-private-LAN-IP>:8000/` in the app. llama.cpp remains on loopback and must
never be exposed. LAN HTTP is unencrypted and can reveal request/response traffic to observers on
that network; return to loopback mode after testing. Use HTTPS and proper authentication for any
deployment beyond this trusted-LAN prototype.

## Data and privacy

- Android Room stores local conversation metadata/transcripts, organizer records, surveys, and
  emotion records used by the UI.
- Complete voice-session archives are retained intentionally under Android app-private
  `files/conversations` and referenced by `Conversation.audioUri`.
- Per-turn microphone and synthesized reply files live in app cache. Successful turns and
  finalization clean them; a failed turn recording is retained for explicit retry. Stale crash
  leftovers are removed after 24 hours when a Companion session starts.
- Voice turn WAV data travels only to the configured local FastAPI host. FastAPI invokes
  whisper.cpp, dedicated SmolLM3 Nest Voice replies, and Piper; raw audio is not stored
  in backend SQLite.
- Backend `nest.db` stores Companion conversation messages and emotion signals for local context.
  It is generated locally and ignored by Git.
- Android cloud backup is disabled so Room and retained audio are not uploaded through Android
  backup. Model inference remains on the host. Firebase authentication/analytics remain external
  services.
- Application and backend logs contain technical state/error types, not raw conversation text,
  prompts, responses, or audio.

## Tests

```bash
./gradlew clean testDebugUnitTest assembleDebug
./gradlew connectedDebugAndroidTest
cd nest-backend && ./.venv/bin/python -m pytest
cd ..
bash -n nest-backend/*.sh start-nest.sh run_app.sh
git diff --check
./gradlew assembleRelease
```

`connectedDebugAndroidTest` requires an authorized running emulator/device. A release APK built by
`assembleRelease` is unsigned unless release signing is configured separately; never commit
signing credentials.

## Demo procedure

1. Close memory-heavy applications where practical, run `./start-nest.sh`, and wait for both
   readiness messages.
2. Launch the app with `./run_app.sh`; sign in and check runtime availability under Dashboard
   settings only if needed.
3. Open Text Companion. Send `I have a presentation Friday.` followed by
   `I'm not prepared at all.` Demonstrate context, emotion-aware phrasing, history, and retry by
   briefly stopping only the Qwen runtime if desired.
4. Open Voice Companion. Record `Hello Nest, how are you?`, then
   `I have a presentation tomorrow and I'm nervous.` Show transcript-once persistence, spoken
   replies, stop/replay speech, and the retained session recording in Conversations.
5. Notebook: `Submit my thesis report tomorrow at 5 PM UTC. Project meeting tomorrow from 2 PM
   to 3 PM UTC. Remember that my supervisor prefers email.` Confirm the task, event, memory, and
   any unresolved ambiguity before saving.
6. Show Tasks, Events, Memories, and Today; edit/complete/delete with confirmation.
7. Stop `start-nest.sh`. Demonstrate that organizer CRUD, Today, and existing conversation history
   still work. Companion and Notebook should show actionable availability errors, not crash.
8. For URL configuration, reject a malformed/public URL, optionally test a trusted private LAN
   host, then restore the emulator default without reinstalling.

## Troubleshooting

- **Qwen never becomes ready:** inspect the temporary Qwen log path printed on failure, check
  `nvidia-smi`, verify the GGUF checksum, and confirm port 8080 is free.
- **FastAPI unavailable:** verify `nest-backend/.venv`, port 8000, and the backend log. Startup can
  take several seconds because EmoPillars is preloaded before health becomes available.
- **Companion unavailable but health works:** FastAPI is reachable; Qwen is stopped/not ready.
- **Notebook/session analysis unavailable:** verify the shared Qwen3.5 runtime on port 8080.
  Conversations remain stored and completed conversations can be re-analyzed from Conversation details.
- **STT/TTS unavailable:** rerun `provision-speech.sh` and verify its checksum output.
- **Emulator cannot connect:** retain `10.0.2.2`, not `127.0.0.1`, in Android settings.
- **Physical device cannot connect:** check same-LAN reachability, private host IP, firewall, and
  intentional `NEST_BACKEND_HOST=0.0.0.0` binding.
- **Memory pressure:** close emulators/browser instances not needed for the demo. Avoid running an
  Organizer extraction concurrently with other heavy CPU work.

## Known MVP limitations

- Push-to-talk/turn-based voice; no wake word or background listening.
- Local task, event, and daily reminders use WorkManager; exact delivery may be deferred by
  Android battery optimization. Organizer records are not synchronized with backend SQLite.
- Retained voice archives are removed when their conversation is deleted from the app.
- Firebase means sign-in is not offline, although organizer data remains locally usable after an
  authenticated session is established.
- Trusted-LAN mode uses cleartext HTTP. The release build has no production signing setup.

## Verified demo-host resource profile

Measurements on the i7-12650H/31 GiB/RTX 3050 Laptop host (warm filesystem cache varies):

- Qwen3.5 model readiness: 8.40s; 3,006–3,017 MiB VRAM; about 646 MiB process RSS.
- EmoPillars cold load plus first classification: 9.13s; warm classification: 0.09s;
  1,951,240 KiB peak RSS. Preloading moves this cost before FastAPI health becomes available.
- First Companion request after readiness: 2.52s; next contextual request: 2.15s;
  generation 45.6–46.1 tokens/s.
- whisper.cpp endpoint: 0.89s for the short verified clip; 205,284 KiB child peak RSS.
- Piper endpoint: 0.44s to a complete WAV; 148,996 KiB child peak RSS.
- Notebook extraction shares the resident Qwen3.5 runtime and does not allocate a second LLM.

The measured host was already under substantial swap pressure. For a predictable demo, close
unneeded browsers/IDEs/emulators and wait for readiness rather than starting a request immediately.
