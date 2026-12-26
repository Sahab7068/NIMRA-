package com.nimra.ai.ai.local;

import com.nimra.ai.ai.AiCapability;
import com.nimra.ai.ai.AiErrorType;
import com.nimra.ai.ai.AiProviderAdapter;
import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.HttpSupport;
import com.nimra.ai.ai.ProviderConfig;
import com.nimra.ai.ai.ProviderId;

/**
 * Adapter for self-hosted local STT / speech-processing servers:
 * - Whisper (local HTTP server e.g. faster-whisper-server / whisper-asr-webservice)
 * - Vosk (local vosk-server health check + honest model-setup status)
 * - SpeechBrain (local FastAPI wrapper; does not claim speaker ID or emotion without loaded model)
 */
public final class LocalSpeechServiceAdapter implements AiProviderAdapter {

    private final ProviderId providerId;
    private final String healthPath;
    private final AiCapability capability;

    public LocalSpeechServiceAdapter(ProviderId providerId, String healthPath, AiCapability capability) {
        this.providerId = providerId;
        this.healthPath = healthPath;
        this.capability = capability;
    }

    @Override
    public ProviderId id() {
        return providerId;
    }

    @Override
    public boolean supports(AiCapability cap) {
        return this.capability == cap;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        try {
            String url = config.effectiveBaseUrl() + healthPath;
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, null, null, config);
            if (reply.code >= 200 && reply.code < 300) {
                return new ProviderConfig.TestResult(true,
                        providerId.displayName + " server reachable. Active model: " + config.model,
                        reply.latencyMs, AiErrorType.NONE, null);
            }
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyHttpError(providerId, reply.code, reply.body),
                    reply.latencyMs, HttpSupport.classifyHttpStatus(reply.code, true), null);
        } catch (Exception e) {
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyException(providerId, e),
                    0L, HttpSupport.classifyException(e, true), null);
        }
    }

    @Override
    public AiResponse execute(ProviderConfig config, AiRequest request) {
        if (providerId == ProviderId.SPEECHBRAIN) {
            return AiResponse.error(providerId, AiErrorType.UNSUPPORTED,
                    "SpeechBrain task requires a running local SpeechBrain server with a compatible loaded model. Speaker ID/emotion are not faked.",
                    0L);
        }
        return AiResponse.error(providerId, AiErrorType.UNSUPPORTED,
                providerId.displayName + " requires local audio stream / server connection. Configure server URL & model, or use Android on-device recognition.",
                0L);
    }
}
