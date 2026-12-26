package com.nimra.ai.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Central Smart AI Router (pure Java, fully unit-testable).
 * - Prefers enabled Local AI services first (or respects user's configured priority sequence).
 * - Supports manual provider override.
 * - Strictly gates Cloud providers behind explicit user consent (cloudConsentGranted).
 * - Retries transient errors with bounded backoff (maxRetries = 2, never infinite loops).
 * - Immediately fails over on invalid key, quota exhaustion, offline, or model errors.
 */
public final class SmartAiRouter {

    public interface ConfigSource {
        ProviderConfig getConfig(ProviderId id);

        boolean isCloudConsentGranted();

        int maxRetries();

        long baseBackoffMs();
    }

    public interface SleepFn {
        void sleep(long millis) throws InterruptedException;
    }

    public interface StatusListener {
        void onTrying(ProviderId id, int attempt);
    }

    private final ProviderRegistry registry;
    private final ConfigSource configSource;
    private final SleepFn sleeper;

    public SmartAiRouter(ProviderRegistry registry, ConfigSource configSource) {
        this(registry, configSource, Thread::sleep);
    }

    public SmartAiRouter(ProviderRegistry registry, ConfigSource configSource, SleepFn sleeper) {
        this.registry = registry;
        this.configSource = configSource;
        this.sleeper = sleeper;
    }

    public AiResponse route(AiRequest request, StatusListener listener) {
        List<ProviderConfig> ordered = buildCandidateOrder(request);
        List<String> trail = new ArrayList<>();

        if (ordered.isEmpty()) {
            if (!configSource.isCloudConsentGranted()) {
                return AiResponse.error(null, AiErrorType.CONSENT_REQUIRED,
                        "No local AI service is enabled, and Cloud AI permission is off. Enable a local server or allow Cloud AI in Settings -> Privacy.",
                        0L).withTrail(trail);
            }
            return AiResponse.error(null, AiErrorType.NOT_CONFIGURED,
                    "No AI provider is enabled for " + request.capability + ". Configure one in Providers & API Management.",
                    0L).withTrail(trail);
        }

        int maxRetries = Math.max(0, Math.min(2, configSource.maxRetries()));
        long baseBackoff = Math.max(0L, Math.min(2000L, configSource.baseBackoffMs()));
        boolean sawConsentBlock = false;
        AiResponse lastError = null;

        for (ProviderConfig cfg : ordered) {
            if (request.cancelled.get()) {
                return AiResponse.error(cfg.id, AiErrorType.CANCELLED, "Request cancelled.", 0L).withTrail(trail);
            }
            if (!cfg.id.local && !configSource.isCloudConsentGranted()) {
                sawConsentBlock = true;
                trail.add(cfg.id.displayName + ": skipped (cloud consent off)");
                continue;
            }
            AiProviderAdapter adapter = registry.get(cfg.id);
            if (adapter == null || !adapter.supports(request.capability)) {
                trail.add(cfg.id.displayName + ": unsupported");
                continue;
            }
            if (cfg.id.requiresKey && cfg.apiKey.isEmpty()) {
                trail.add(cfg.id.displayName + ": missing key");
                lastError = AiResponse.error(cfg.id, AiErrorType.NOT_CONFIGURED,
                        cfg.id.displayName + " API key is not configured.", 0L);
                continue;
            }

            for (int attempt = 0; attempt <= maxRetries; attempt++) {
                if (request.cancelled.get()) {
                    return AiResponse.error(cfg.id, AiErrorType.CANCELLED, "Request cancelled.", 0L).withTrail(trail);
                }
                if (listener != null) {
                    listener.onTrying(cfg.id, attempt);
                }
                AiResponse resp = adapter.execute(cfg, request);
                if (resp.ok) {
                    trail.add(cfg.id.displayName + ": ok (" + resp.latencyMs + "ms)");
                    return resp.withTrail(trail);
                }
                lastError = resp;
                trail.add(cfg.id.displayName + " [try " + (attempt + 1) + "]: " + resp.errorType);
                if (!resp.errorType.isRetryable() || attempt == maxRetries) {
                    break;
                }
                long delay = baseBackoff * (1L << attempt);
                if (delay > 0L) {
                    try {
                        sleeper.sleep(delay);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return AiResponse.error(cfg.id, AiErrorType.CANCELLED, "Interrupted.", 0L).withTrail(trail);
                    }
                }
            }
        }

        if (sawConsentBlock && (lastError == null || lastError.errorType == AiErrorType.OFFLINE)) {
            String prefix = lastError == null ? "" : lastError.errorMessage + " ";
            return AiResponse.error(null, AiErrorType.CONSENT_REQUIRED,
                    prefix + "Cloud fallback requires explicit permission in Settings -> Privacy & Security.",
                    0L).withTrail(trail);
        }
        if (lastError != null) {
            return lastError.withTrail(trail);
        }
        return AiResponse.error(null, AiErrorType.NOT_CONFIGURED,
                "No configured provider could handle this request.", 0L).withTrail(trail);
    }

    private List<ProviderConfig> buildCandidateOrder(AiRequest request) {
        List<ProviderConfig> candidates = new ArrayList<>();
        if (request.manualProvider != null) {
            ProviderConfig manual = configSource.getConfig(request.manualProvider);
            if (manual != null) {
                candidates.add(manual);
            }
            return candidates;
        }
        for (ProviderId id : ProviderId.values()) {
            ProviderConfig cfg = configSource.getConfig(id);
            if (cfg != null && cfg.enabled && id.supports(request.capability)) {
                candidates.add(cfg);
            }
        }
        // Sort strictly by user priority; break ties preferring local over cloud.
        candidates.sort(Comparator
                .comparingInt((ProviderConfig c) -> c.priority)
                .thenComparingInt(c -> c.id.local ? 0 : 1));
        return candidates;
    }
}
