package com.nimra.ai.ai.cloud;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Official Cohere v2 REST API adapter (/v2/chat and /v1/models).
 */
public final class CohereAdapter implements AiProviderAdapter {

    @Override
    public ProviderId id() {
        return ProviderId.COHERE;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return capability == AiCapability.CHAT || capability == AiCapability.CODE;
    }

    private Map<String, String> headers(ProviderConfig config) {
        Map<String, String> h = new HashMap<>();
        h.put("Authorization", "Bearer " + config.apiKey);
        return h;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        if (config.apiKey.isEmpty()) {
            return new ProviderConfig.TestResult(false,
                    "Cohere API key is not configured.", 0L, AiErrorType.NOT_CONFIGURED, null);
        }
        try {
            String url = config.effectiveBaseUrl() + "/v1/models";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, headers(config), null, config);
            if (reply.code < 200 || reply.code >= 300) {
                return new ProviderConfig.TestResult(false,
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body),
                        reply.latencyMs, HttpSupport.classifyHttpStatus(reply.code, false), null);
            }
            JSONObject obj = new JSONObject(reply.body);
            JSONArray arr = obj.optJSONArray("models");
            List<String> models = new ArrayList<>();
            if (arr != null) {
                for (int i = 0; i < arr.length() && models.size() < 25; i++) {
                    JSONObject m = arr.optJSONObject(i);
                    if (m != null) {
                        String name = m.optString("name", "").trim();
                        if (name.startsWith("command")) {
                            models.add(name);
                        }
                    }
                }
            }
            return new ProviderConfig.TestResult(true,
                    "Cohere connected (" + models.size() + " Command model(s)). Trial limits apply.",
                    reply.latencyMs, AiErrorType.NONE, models);
        } catch (Exception e) {
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyException(id(), e),
                    0L, HttpSupport.classifyException(e, false), null);
        }
    }

    @Override
    public AiResponse execute(ProviderConfig config, AiRequest request) {
        if (config.apiKey.isEmpty()) {
            return AiResponse.error(id(), AiErrorType.NOT_CONFIGURED, "Cohere API key is missing.", 0L);
        }
        long start = System.currentTimeMillis();
        try {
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
            messages.put(new JSONObject().put("role", "user").put("content", request.prompt));
            JSONObject body = new JSONObject()
                    .put("model", config.model)
                    .put("messages", messages);

            String url = config.effectiveBaseUrl() + "/v2/chat";
            HttpSupport.HttpReply reply = HttpSupport.request("POST", url, headers(config), body.toString(), config);
            if (reply.code < 200 || reply.code >= 300) {
                return AiResponse.error(id(), HttpSupport.classifyHttpStatus(reply.code, false),
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body), reply.latencyMs);
            }
            JSONObject json = new JSONObject(reply.body);
            JSONObject msg = json.optJSONObject("message");
            JSONArray content = msg == null ? null : msg.optJSONArray("content");
            if (content == null || content.length() == 0) {
                return AiResponse.error(id(), AiErrorType.UNKNOWN, "Cohere returned an empty reply.", reply.latencyMs);
            }
            String text = content.getJSONObject(0).optString("text", "").trim();
            return AiResponse.success(id(), config.model, text, reply.latencyMs);
        } catch (Exception e) {
            return AiResponse.error(id(), HttpSupport.classifyException(e, false),
                    HttpSupport.friendlyException(id(), e), System.currentTimeMillis() - start);
        }
    }
}
