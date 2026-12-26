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
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Official Google AI Studio (Gemini) REST API adapter.
 * Uses user-entered API key from SecureStore (never hardcoded, never logged).
 */
public final class GeminiAdapter implements AiProviderAdapter {

    @Override
    public ProviderId id() {
        return ProviderId.GEMINI;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return capability == AiCapability.CHAT
                || capability == AiCapability.CODE
                || capability == AiCapability.VISION;
    }

    private Map<String, String> headers(ProviderConfig config) {
        Map<String, String> h = new HashMap<>();
        h.put("x-goog-api-key", config.apiKey);
        return h;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        if (config.apiKey.isEmpty()) {
            return new ProviderConfig.TestResult(false,
                    "Gemini API key is not configured.", 0L, AiErrorType.NOT_CONFIGURED, null);
        }
        try {
            String url = config.effectiveBaseUrl() + "/v1beta/models";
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
                for (int i = 0; i < arr.length() && models.size() < 30; i++) {
                    JSONObject m = arr.optJSONObject(i);
                    if (m == null) {
                        continue;
                    }
                    String name = m.optString("name", "").replaceFirst("^models/", "");
                    if (name.startsWith("gemini-")) {
                        models.add(name);
                    }
                }
            }
            return new ProviderConfig.TestResult(true,
                    "Gemini connected (" + models.size() + " model(s) available). Free-tier limits apply.",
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
            return AiResponse.error(id(), AiErrorType.NOT_CONFIGURED,
                    "Gemini API key abhi set nahi hai. Providers & API Management mein add karein.", 0L);
        }
        long start = System.currentTimeMillis();
        try {
            JSONObject body = new JSONObject();
            if (!request.systemPrompt.isEmpty()) {
                body.put("systemInstruction", new JSONObject().put("parts",
                        new JSONArray().put(new JSONObject().put("text", request.systemPrompt))));
            }
            JSONArray contents = new JSONArray();
            for (String[] h : request.history) {
                if (h.length >= 2) {
                    contents.put(textContent("assistant".equals(h[0]) ? "model" : h[0], h[1]));
                }
            }
            JSONArray userParts = new JSONArray();
            userParts.put(new JSONObject().put("text", request.prompt));
            if (request.imageBase64 != null && !request.imageBase64.isEmpty()) {
                userParts.put(new JSONObject().put("inline_data",
                        new JSONObject()
                                .put("mime_type", request.imageMimeType)
                                .put("data", request.imageBase64)));
            }
            contents.put(new JSONObject().put("role", "user").put("parts", userParts));
            body.put("contents", contents);
            body.put("generationConfig", new JSONObject()
                    .put("maxOutputTokens", request.capability == AiCapability.CODE ? 800 : 450)
                    .put("temperature", 0.7));

            String url = config.effectiveBaseUrl() + "/v1beta/models/" + config.model + ":generateContent";
            HttpSupport.HttpReply reply = HttpSupport.request("POST", url, headers(config), body.toString(), config);
            if (reply.code < 200 || reply.code >= 300) {
                return AiResponse.error(id(),
                        HttpSupport.classifyHttpStatus(reply.code, false),
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body),
                        reply.latencyMs);
            }
            JSONObject json = new JSONObject(reply.body);
            JSONArray cands = json.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                return AiResponse.error(id(), AiErrorType.UNKNOWN, "Gemini se jawab nahi mila.", reply.latencyMs);
            }
            JSONObject contentObj = cands.getJSONObject(0).optJSONObject("content");
            JSONArray parts = contentObj == null ? null : contentObj.optJSONArray("parts");
            if (parts == null) {
                return AiResponse.error(id(), AiErrorType.UNKNOWN, "Gemini ne is sawal ka jawab nahi diya.", reply.latencyMs);
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                sb.append(parts.getJSONObject(i).optString("text", ""));
            }
            String out = sb.toString().trim();
            if (out.isEmpty()) {
                return AiResponse.error(id(), AiErrorType.UNKNOWN, "Gemini ne khaali jawab diya.", reply.latencyMs);
            }
            return AiResponse.success(id(), config.model, out, reply.latencyMs);
        } catch (Exception e) {
            return AiResponse.error(id(), HttpSupport.classifyException(e, false),
                    HttpSupport.friendlyException(id(), e), System.currentTimeMillis() - start);
        }
    }

    private static JSONObject textContent(String role, String text) throws JSONException {
        return new JSONObject()
                .put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }
}
