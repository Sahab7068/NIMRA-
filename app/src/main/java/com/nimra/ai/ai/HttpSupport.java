package com.nimra.ai.ai;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Safe HTTP helper for AI adapters.
 * - Strictly validates http/https schemes.
 * - Enforces HTTPS for remote public hosts when configured.
 * - Disables automatic redirects so API key headers never leak cross-host.
 * - Never logs raw API keys or Authorization headers.
 */
public final class HttpSupport {

    public static final class HttpReply {
        public final int code;
        public final String body;
        public final long latencyMs;

        public HttpReply(int code, String body, long latencyMs) {
            this.code = code;
            this.body = body == null ? "" : body;
            this.latencyMs = latencyMs;
        }
    }

    public static final class UrlPolicyException extends IOException {
        public final AiErrorType errorType;

        public UrlPolicyException(AiErrorType errorType, String message) {
            super(message);
            this.errorType = errorType;
        }
    }

    private HttpSupport() {
    }

    public static boolean isPrivateOrLocalHost(String host) {
        if (host == null || host.isEmpty()) {
            return false;
        }
        String h = host.toLowerCase();
        if (h.equals("localhost") || h.equals("127.0.0.1") || h.equals("::1")
                || h.equals("10.0.2.2") || h.endsWith(".local") || h.endsWith(".lan")) {
            return true;
        }
        if (h.startsWith("192.168.") || h.startsWith("10.")) {
            return true;
        }
        if (h.startsWith("172.")) {
            String[] parts = h.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    public static URL validateUrl(String rawUrl, boolean enforceHttpsRemote) throws IOException {
        URI uri;
        try {
            uri = URI.create(rawUrl.trim());
        } catch (IllegalArgumentException e) {
            throw new UrlPolicyException(AiErrorType.NOT_CONFIGURED, "Invalid server URL format.");
        }
        String scheme = uri.getScheme();
        String host = uri.getHost();
        if (scheme == null || host == null) {
            throw new UrlPolicyException(AiErrorType.NOT_CONFIGURED, "URL must include http:// or https:// and host.");
        }
        String lower = scheme.toLowerCase();
        if (!lower.equals("http") && !lower.equals("https")) {
            throw new UrlPolicyException(AiErrorType.NOT_CONFIGURED, "Only http:// and https:// URLs are allowed.");
        }
        if (enforceHttpsRemote && lower.equals("http") && !isPrivateOrLocalHost(host)) {
            throw new UrlPolicyException(AiErrorType.HTTPS_REQUIRED,
                    "HTTPS is required for remote servers. Use https:// or disable HTTPS enforcement in Privacy settings.");
        }
        try {
            return uri.toURL();
        } catch (MalformedURLException e) {
            throw new UrlPolicyException(AiErrorType.NOT_CONFIGURED, "Malformed server URL.");
        }
    }

    public static HttpReply request(
            String method,
            String urlStr,
            Map<String, String> headers,
            String jsonBody,
            ProviderConfig config
    ) throws IOException {
        long start = System.currentTimeMillis();
        URL url = validateUrl(urlStr, config.enforceHttpsRemote);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod(method);
        conn.setConnectTimeout(config.connectTimeoutMs);
        conn.setReadTimeout(config.readTimeoutMs);
        if (headers != null) {
            for (Map.Entry<String, String> e : headers.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    conn.setRequestProperty(e.getKey(), e.getValue());
                }
            }
        }
        if (jsonBody != null) {
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
            }
        }
        try {
            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = stream == null ? "" : readAll(stream);
            return new HttpReply(code, body, System.currentTimeMillis() - start);
        } finally {
            conn.disconnect();
        }
    }

    public static String readAll(InputStream in) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
            return sb.toString().trim();
        }
    }

    public static AiErrorType classifyHttpStatus(int code, boolean isLocal) {
        if (code == 401 || code == 403) {
            return AiErrorType.INVALID_KEY;
        }
        if (code == 429) {
            return AiErrorType.QUOTA_EXHAUSTED;
        }
        if (code == 404) {
            return AiErrorType.MODEL_NOT_FOUND;
        }
        if (code == 402) {
            return AiErrorType.QUOTA_EXHAUSTED;
        }
        if (code >= 500) {
            return AiErrorType.SERVER_ERROR;
        }
        return isLocal ? AiErrorType.OFFLINE : AiErrorType.UNKNOWN;
    }

    public static AiErrorType classifyException(Exception e, boolean isLocal) {
        if (e instanceof UrlPolicyException) {
            return ((UrlPolicyException) e).errorType;
        }
        if (e instanceof SocketTimeoutException) {
            return AiErrorType.TIMEOUT;
        }
        if (e instanceof ConnectException) {
            return isLocal ? AiErrorType.OFFLINE : AiErrorType.NO_INTERNET;
        }
        if (e instanceof UnknownHostException) {
            return isLocal ? AiErrorType.OFFLINE : AiErrorType.NO_INTERNET;
        }
        return AiErrorType.UNKNOWN;
    }

    public static String friendlyHttpError(ProviderId id, int code, String body) {
        AiErrorType type = classifyHttpStatus(code, id.local);
        switch (type) {
            case INVALID_KEY:
                return id.displayName + " rejected credentials (HTTP " + code + "). Check API key/token.";
            case QUOTA_EXHAUSTED:
                return id.displayName + " quota/credit limit reached (HTTP " + code + ").";
            case MODEL_NOT_FOUND:
                return id.displayName + " model or endpoint not found (HTTP 404). Check model name/server.";
            case SERVER_ERROR:
                return id.displayName + " server error (HTTP " + code + ").";
            default:
                String shortBody = body == null ? "" : body.replace('\n', ' ');
                if (shortBody.length() > 140) {
                    shortBody = shortBody.substring(0, 140) + "…";
                }
                return id.displayName + " error (HTTP " + code + ")"
                        + (shortBody.isEmpty() ? "." : ": " + shortBody);
        }
    }

    public static String friendlyException(ProviderId id, Exception e) {
        if (e instanceof UrlPolicyException) {
            return e.getMessage();
        }
        if (e instanceof SocketTimeoutException) {
            return id.displayName + " connection timed out.";
        }
        if (e instanceof ConnectException || e instanceof UnknownHostException) {
            return id.local
                    ? id.displayName + " server is offline or unreachable on this network."
                    : "Internet unavailable or cannot reach " + id.displayName + ".";
        }
        return id.displayName + " error: " + (e.getMessage() == null ? "connection failed" : e.getMessage());
    }
}
