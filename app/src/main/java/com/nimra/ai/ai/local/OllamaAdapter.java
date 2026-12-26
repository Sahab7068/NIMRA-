package com.nimra.ai.ai.local;

import com.nimra.ai.ai.AiCapability;
import com.nimra.ai.ai.AiErrorType;
import com.nimra.ai.ai.AiProviderAdapter;
import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.HttpSupport;
import com.nimra.ai.ai.ProviderConfig;
import com.nimra.ai.ai.ProviderId;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Local Ollama server adapter (no API key required).
 * - Model discovery: GET /api/tags
 * - Chat/Code/Vision with streaming NDJSON support: POST /api/chat
 */
public final class OllamaAdapter implements AiProviderAdapter {

    @Override
    public ProviderId id() {
        return ProviderId.OLLAMA;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return capability == AiCapability.CHAT
                || capability == AiCapability.CODE
                || capability == AiCapability.VISION;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        try {
            String url = config.effectiveBaseUrl() + "/api/tags";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, null, null, config);
            if (reply.code < 200 || reply.code >= 300) {
                return new ProviderConfig.TestResult(false,
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body),
                        reply.latencyMs,
                        HttpSupport.classifyHttpStatus(reply.code, true),
                        null);
            }
            JSONObject obj = new JSONObject(reply.body);
            JSONArray models = obj.optJSONArray("models");
            List<String> names = new ArrayList<>();
            if (models != null) {
                for (int i = 0; i < models.length(); i++) {
                    JSONObject m = models.optJSONObject(i);
                    if (m != null) {
                        String n = m.optString("name", "").trim();
                        if (!n.isEmpty()) {
                            names.add(n);
                        }
                    }
                }
            }
            String msg = names.isEmpty()
                    ? "Ollama online, no models pulled yet. Run: ollama pull llama3.2"
                    : "Ollama online (" + names.size() + " model(s) detected).";
            return new ProviderConfig.TestResult(true, msg, reply.latencyMs, AiErrorType.NONE, names);
        } catch (Exception e) {
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyException(id(), e),
                    0L,
                    HttpSupport.classifyException(e, true),
                    null);
        }
    }

    @Override
    public AiResponse execute(ProviderConfig config, AiRequest request) {
        long start = System.currentTimeMillis();
        HttpURLConnection conn = null;
        try {
            String urlStr = config.effectiveBaseUrl() + "/api/chat";
            URL url = HttpSupport.validateUrl(urlStr, config.enforceHttpsRemote);
            JSONObject body = new JSONObject();
            body.put("model", config.model);
            boolean stream = request.streamCallback != null;
            body.put("stream", stream);

            JSONArray messages = new JSONArray();
            if (!request.systemPrompt.isEmpty()) {
                messages.put(new JSONObject().put("role", "system").put("content", request.systemPrompt));
            }
            for (String[] h : request.history) {
                if (h.length >= 2) {
                    String role = "model".equals(h[0]) ? "assistant" : h[0];
                    messages.put(new JSONObject().put("role", role).put("content", h[1]));
                }
            }
            JSONObject userMsg = new JSONObject().put("role", "user").put("content", request.prompt);
            if (request.imageBase64 != null && !request.imageBase64.isEmpty()) {
                userMsg.put("images", new JSONArray().put(request.imageBase64));
            }
            messages.put(userMsg);
            body.put("messages", messages);

            conn = (HttpURLConnection) url.openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setConnectTimeout(config.connectTimeoutMs);
            conn.setReadTimeout(config.readTimeoutMs);
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            long latency = System.currentTimeMillis() - start;
            if (code < 200 || code >= 300) {
                String errBody = conn.getErrorStream() != null ? HttpSupport.readAll(conn.getErrorStream()) : "";
                return AiResponse.error(id(), HttpSupport.classifyHttpStatus(code, true),
                        HttpSupport.friendlyHttpError(id(), code, errBody), latency);
            }

            if (stream) {
                StringBuilder full = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (request.cancelled.get()) {
                            return AiResponse.error(id(), AiErrorType.CANCELLED, "Cancelled.",
                                    System.currentTimeMillis() - start);
                        }
                        if (line.trim().isEmpty()) {
                            continue;
                        }
                        JSONObject chunk = new JSONObject(line);
                        JSONObject m = chunk.optJSONObject("message");
                        if (m != null) {
                            full.append(m.optString("content", ""));
                            request.streamCallback.onToken(full.toString());
                        }
                        if (chunk.optBoolean("done", false)) {
                            break;
                        }
                    }
                }
                String out = full.toString().trim();
                if (out.isEmpty()) {
                    return AiResponse.error(id(), AiErrorType.UNKNOWN, "Ollama returned an empty reply.",
                            System.currentTimeMillis() - start);
                }
                return AiResponse.success(id(), config.model, out, System.currentTimeMillis() - start);
            } else {
                String respStr = HttpSupport.readAll(conn.getInputStream());
                JSONObject json = new JSONObject(respStr);
                JSONObject m = json.optJSONObject("message");
                String out = m == null ? "" : m.optString("content", "").trim();
                if (out.isEmpty()) {
                    return AiResponse.error(id(), AiErrorType.UNKNOWN, "Ollama returned an empty reply.", latency);
                }
                return AiResponse.success(id(), config.model, out, System.currentTimeMillis() - start);
            }
        } catch (Exception e) {
            return AiResponse.error(id(), HttpSupport.classifyException(e, true),
                    HttpSupport.friendlyException(id(), e), System.currentTimeMillis() - start);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
