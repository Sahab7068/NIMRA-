# NIMRA AI — 3D Holographic Multi-Model Personal AI Assistant

NIMRA AI is a futuristic, modular, local-first Android voice assistant built with Java, Material 3, and a custom interactive 3D perspective-projected holographic UI.

## Key Modules

- **3D Holographic Command Center** (`OrbView`, `WaveformView`, `MainActivity`): Interactive 3D wireframe globe, tilted gyroscope rings, particle cloud reacting to live mic RMS, touch parallax tilt, and 5 navigation tabs (**Core**, **Pilot**, **Tools**, **Memory**, **Config**).
- **Smart AI Router** (`SmartAiRouter`, `ProviderRegistry`, `ProviderConfigStore`):
  - Local-first routing with user-configurable priority order.
  - Explicit Cloud Processing Consent gate before any cloud fallback.
  - Bounded exponential backoff retry (max 2) on transient errors (`TIMEOUT`, `5xx`), zero infinite loops.
  - Immediate failover on `INVALID_KEY`, `QUOTA_EXHAUSTED`, or `OFFLINE`.
- **7 Local / Self-Hosted Service Adapters** (run on your PC/LAN server, no Cloud API Key required):
  - **Ollama** (`GET /api/tags`, `POST /api/chat` with streaming NDJSON)
  - **LM Studio** (OpenAI-compatible `/v1/models`, `/v1/chat/completions`)
  - **Whisper (Local STT)** (configurable HTTP server URL/port)
  - **Vosk (Offline STT)** (configurable server health check & model download guide)
  - **SpeechBrain** (configurable speech enhancement / speaker processing toggles)
  - **Tabby** (`/v1/health`, `/v1/completions` optional coding assistant)
  - **SearXNG** (`/search?q=...&format=json` self-hosted web search + AI summarization)
- **7 Cloud AI Provider Adapters** (BYOK, encrypted with Android Keystore AES-256-GCM):
  - Google AI Studio (Gemini), Groq, OpenRouter (detects `:free` models), Hugging Face, Cohere (v2 `/v2/chat`), Fireworks AI, DeepInfra.
- **Pilot Mode & Autopilot Engine** (`CommandRouter`, `AutopilotPlanner`, `NimraAccessibilityService`, `NimraNotificationListener`):
  - Hindi, English & Hinglish voice commands.
  - Multi-step task planning timeline with pause/resume/cancel and confirmation gates for calls, messages, payments, and deletions.
  - Lock-screen safe mode: never bypasses Android PIN/pattern/biometrics; resumes deferred task after normal unlock (`ACTION_USER_PRESENT`).
- **Vision Mode**: Consent-based screenshot/image selection via zero-permission Android Photo Picker routed to your configured Vision model.
- **Memory System** (`MemoryStore`): Searchable local conversation history, editable user memories, task execution history, JSON export (API keys excluded).
- **18-Section Settings Dashboard** (`SettingsActivity`) & **AI Providers & API Management** (`ProvidersActivity`).

## Security & Privacy

- API keys are encrypted in **Android Keystore (`AES/GCM/NoPadding`)**, never hardcoded, never logged, and `android:allowBackup="false"`.
- `DiagnosticsLog` automatically scrubs API keys and Bearer tokens.
- Remote public HTTP URLs are blocked by default unless HTTPS is used (configurable in Privacy & Security settings).
- Local services are never falsely reported as running; each shows honest live status, errors, and setup guides.

## Building & Testing

```bash
gradle testDebugUnitTest   # Runs SmartAiRouter, AutopilotPlanner & DiagnosticsLog tests
gradle assembleDebug       # Debug APK -> app/build/outputs/apk/debug/app-debug.apk
gradle bundleRelease       # Release AAB -> app/build/outputs/bundle/release/app-release.aab
```

GitHub Actions (`.github/workflows/build.yml`) builds and tests the Android app (it does **not** host Ollama/Whisper/etc. as AI servers).

## Adding a New AI Provider

1. Add an entry to `ProviderId.java` with official URL, port, model, billing note, and capabilities.
2. Implement `AiProviderAdapter` (or reuse `OpenAiCompatAdapter`).
3. Register it inside `ProviderRegistry.java`.
