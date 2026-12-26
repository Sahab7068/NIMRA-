package com.nimra.ai.ai;

/**
 * All supported Local/Self-Hosted and Cloud AI providers.
 */
public enum ProviderId {
    // ---- Local / Self-hosted (no Cloud API key required) ----
    OLLAMA(
            "Ollama",
            true,
            false,
            "http://192.168.1.100",
            11434,
            "llama3.2",
            "Self-hosted (Free)",
            "https://ollama.com/download",
            "Install Ollama on PC/server, run 'ollama pull llama3.2' and set OLLAMA_HOST=0.0.0.0:11434 on your LAN.",
            true, true, true, false, false, false
    ),
    LM_STUDIO(
            "LM Studio",
            true,
            false,
            "http://192.168.1.100",
            1234,
            "local-model",
            "Self-hosted (Free)",
            "https://lmstudio.ai",
            "Open LM Studio -> Local Server tab -> load a model -> enable CORS/LAN -> Start Server on port 1234.",
            true, true, true, false, false, false
    ),
    WHISPER(
            "Whisper (Local STT)",
            true,
            false,
            "http://192.168.1.100",
            9000,
            "whisper-1",
            "Self-hosted (Free)",
            "https://github.com/openai/whisper",
            "Run whisper-asr-webservice or faster-whisper-server (OpenAI-compatible /v1/audio/transcriptions) on PC/server.",
            false, false, false, true, false, false
    ),
    VOSK(
            "Vosk (Offline STT)",
            true,
            false,
            "http://192.168.1.100",
            2700,
            "vosk-model-small-hi-0.22",
            "Offline / Self-hosted (Free)",
            "https://alphacephei.com/vosk/models",
            "Not bundled in APK. Download a Hindi/English Vosk model & run vosk-server, or use Android on-device speech.",
            false, false, false, true, false, false
    ),
    SPEECHBRAIN(
            "SpeechBrain",
            true,
            false,
            "http://192.168.1.100",
            8088,
            "speechbrain/metricgan-plus-voicebank",
            "Self-hosted (Free)",
            "https://speechbrain.github.io",
            "Host a SpeechBrain FastAPI wrapper exposing /health and enabled task endpoints. Speaker ID/emotion depend on loaded model.",
            false, false, false, false, true, false
    ),
    TABBY(
            "Tabby (Code)",
            true,
            false,
            "http://192.168.1.100",
            8080,
            "StarCoder-1B",
            "Self-hosted (Free / Optional)",
            "https://tabby.tabbyml.com/docs/installation/",
            "Run Tabby Docker/binary on PC/server (port 8080) for local code completion & coding assistance.",
            false, false, true, false, false, false
    ),
    SEARXNG(
            "SearXNG (Search)",
            true,
            false,
            "http://192.168.1.100",
            8888,
            "default",
            "Self-hosted (Free)",
            "https://docs.searxng.org",
            "Host SearXNG and enable 'json' format in settings.yml -> search.formats so NIMRA can read results.",
            false, false, false, false, false, true
    ),

    // ---- Cloud AI Providers (BYOK, explicit consent required) ----
    GEMINI(
            "Google AI Studio (Gemini)",
            false,
            true,
            "https://generativelanguage.googleapis.com",
            443,
            "gemini-2.5-flash",
            "Free tier available • Paid beyond quota",
            "https://aistudio.google.com/apikey",
            "Create a key in Google AI Studio. Free tier has RPM/RPD limits; check billing before heavy use.",
            true, true, true, false, false, false
    ),
    GROQ(
            "Groq",
            false,
            true,
            "https://api.groq.com/openai/v1",
            443,
            "llama-3.3-70b-versatile",
            "Free tier limits • Paid plan available",
            "https://console.groq.com/keys",
            "Fast LPU inference via OpenAI-compatible API. Rate limits apply on free developer tier.",
            true, false, true, true, false, false
    ),
    OPENROUTER(
            "OpenRouter",
            false,
            true,
            "https://openrouter.ai/api/v1",
            443,
            "meta-llama/llama-3.3-70b-instruct:free",
            "Some :free models • Paid credits for others",
            "https://openrouter.ai/keys",
            "Supports multiple providers. Free models have strict daily limits; paid models charge per token.",
            true, true, true, false, false, false
    ),
    HUGGING_FACE(
            "Hugging Face",
            false,
            true,
            "https://router.huggingface.co/v1",
            443,
            "meta-llama/Llama-3.1-8B-Instruct",
            "Limited free credits • Paid inference",
            "https://huggingface.co/settings/tokens",
            "Use a fine-grained Access Token with Inference Providers permission. Check free vs paid tier on HF.",
            true, false, true, false, false, false
    ),
    COHERE(
            "Cohere",
            false,
            true,
            "https://api.cohere.com",
            443,
            "command-a-03-2025",
            "Trial key limited • Paid production",
            "https://dashboard.cohere.com/api-keys",
            "Uses official Cohere v2 /v2/chat API with Command models. Trial keys are rate-limited.",
            true, false, true, false, false, false
    ),
    FIREWORKS(
            "Fireworks AI",
            false,
            true,
            "https://api.fireworks.ai/inference/v1",
            443,
            "accounts/fireworks/models/llama-v3p3-70b-instruct",
            "Trial credits • Pay-per-token paid",
            "https://fireworks.ai/account/api-keys",
            "OpenAI-compatible fast inference. Charges apply after starter credits are exhausted.",
            true, false, true, false, false, false
    ),
    DEEPINFRA(
            "DeepInfra",
            false,
            true,
            "https://api.deepinfra.com/v1/openai",
            443,
            "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "Paid per-token • Check starter credits",
            "https://deepinfra.com/dash/api_keys",
            "OpenAI-compatible serverless inference. Monitor credits and usage limits in DeepInfra dashboard.",
            true, false, true, false, false, false
    );

    public final String displayName;
    public final boolean local;
    public final boolean requiresKey;
    public final String defaultBaseUrl;
    public final int defaultPort;
    public final String defaultModel;
    public final String billingLabel;
    public final String docsUrl;
    public final String installHint;
    public final boolean supportsChat;
    public final boolean supportsVision;
    public final boolean supportsCode;
    public final boolean supportsStt;
    public final boolean supportsSpeechProcess;
    public final boolean supportsSearch;

    ProviderId(
            String displayName,
            boolean local,
            boolean requiresKey,
            String defaultBaseUrl,
            int defaultPort,
            String defaultModel,
            String billingLabel,
            String docsUrl,
            String installHint,
            boolean supportsChat,
            boolean supportsVision,
            boolean supportsCode,
            boolean supportsStt,
            boolean supportsSpeechProcess,
            boolean supportsSearch
    ) {
        this.displayName = displayName;
        this.local = local;
        this.requiresKey = requiresKey;
        this.defaultBaseUrl = defaultBaseUrl;
        this.defaultPort = defaultPort;
        this.defaultModel = defaultModel;
        this.billingLabel = billingLabel;
        this.docsUrl = docsUrl;
        this.installHint = installHint;
        this.supportsChat = supportsChat;
        this.supportsVision = supportsVision;
        this.supportsCode = supportsCode;
        this.supportsStt = supportsStt;
        this.supportsSpeechProcess = supportsSpeechProcess;
        this.supportsSearch = supportsSearch;
    }

    public boolean supports(AiCapability cap) {
        switch (cap) {
            case CHAT:
                return supportsChat;
            case VISION:
                return supportsVision;
            case CODE:
                return supportsCode;
            case STT:
                return supportsStt;
            case SPEECH_PROCESS:
                return supportsSpeechProcess;
            case SEARCH:
                return supportsSearch;
            default:
                return false;
        }
    }
}
