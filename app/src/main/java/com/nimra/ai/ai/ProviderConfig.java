package com.nimra.ai.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Configuration snapshot for a single local or cloud provider. */
public final class ProviderConfig {
    public final ProviderId id;
    public final boolean enabled;
    public final String baseUrl;
    public final int port;
    public final String model;
    public final String apiKey;
    public final int priority;
    public final boolean enforceHttpsRemote;
    public final int connectTimeoutMs;
    public final int readTimeoutMs;

    public ProviderConfig(
            ProviderId id,
            boolean enabled,
            String baseUrl,
            int port,
            String model,
            String apiKey,
            int priority,
            boolean enforceHttpsRemote,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        this.id = id;
        this.enabled = enabled;
        this.baseUrl = baseUrl == null ? id.defaultBaseUrl : baseUrl.trim();
        this.port = port > 0 ? port : id.defaultPort;
        this.model = (model == null || model.trim().isEmpty()) ? id.defaultModel : model.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.priority = priority;
        this.enforceHttpsRemote = enforceHttpsRemote;
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : 10000;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : 30000;
    }

    /** Computes normalized endpoint base URL without trailing slash. */
    public String effectiveBaseUrl() {
        String u = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        if (!id.local) {
            return u;
        }
        // Only append port if URL does not already specify one after scheme://host
        int schemeEnd = u.indexOf("://");
        String afterScheme = schemeEnd >= 0 ? u.substring(schemeEnd + 3) : u;
        int slash = afterScheme.indexOf('/');
        String hostPart = slash >= 0 ? afterScheme.substring(0, slash) : afterScheme;
        if (!hostPart.contains(":") && port > 0 && port != 80 && port != 443) {
            String pathPart = slash >= 0 ? afterScheme.substring(slash) : "";
            String scheme = schemeEnd >= 0 ? u.substring(0, schemeEnd + 3) : "http://";
            return scheme + hostPart + ":" + port + pathPart;
        }
        return u;
    }

    /** Result of a live connection probe & optional model discovery. */
    public static final class TestResult {
        public final boolean ok;
        public final String message;
        public final long latencyMs;
        public final AiErrorType errorType;
        public final List<String> detectedModels;

        public TestResult(boolean ok, String message, long latencyMs, AiErrorType errorType, List<String> models) {
            this.ok = ok;
            this.message = message == null ? "" : message;
            this.latencyMs = latencyMs;
            this.errorType = errorType == null ? AiErrorType.NONE : errorType;
            this.detectedModels = models == null
                    ? Collections.emptyList()
                    : Collections.unmodifiableList(new ArrayList<>(models));
        }
    }
}
