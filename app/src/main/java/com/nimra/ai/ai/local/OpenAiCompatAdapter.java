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

import java.util.ArrayList;
import java.util.List;

/**
 * Shared OpenAI-compatible Chat Completions adapter used by LM Studio (local)
 * and cloud providers (Groq, OpenRouter, Fireworks AI, DeepInfra, Hugging Face Router).
 */
public class OpenAiCompatAdapter implements AiProviderAdapter {

    private final ProviderId providerId;
    private final boolean freeFilterHint;

    public OpenAiCompatAdapter(ProviderId providerId, boolean freeFilterHint) {
        this.providerId = providerId;
        this.freeFilterHint = freeFilterHint;
    }

    @Override
    public ProviderId id() {
        return providerId;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return providerId.supports(capability);
    }

    private java.util.Map<String, String> headers(ProviderConfig config) {
        java.util.Map<String, String> h = new java.util.HashMap<>();
        if (config.apiKey != null && !config.apiKey.isEmpty()) {
            h.put("Authorization", "Bearer " + config.apiKey);
        }
        if (providerId == ProviderId.OPENROUTER) {
            h.put("X-Title", "NIMRA AI");
        }
        return h;
    }

    private String baseV1(ProviderConfig config) {
        String base = config.effectiveBaseUrl();
        if (providerId == ProviderId.LM_STUDIO && !base.endsWith("/v1")) {
            return base + "/v1";
        }
        return base;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        if (providerId.requiresKey && config.apiKey.isEmpty()) {
            return new ProviderConfig.TestResult(false,
                    providerId.displayName + " API key is not configured.",
                    0L, AiErrorType.NOT_CONFIGURED, null);
        }
        try {
            String url = providerId == ProviderId.HUGGING_FACE
                    ? "https://huggingface.co/api/whoami-v2"
                    : baseV1(config) + "/models";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, headers(config), null, config);
            if (reply.code < 200 || reply.code >= 300) {
                return new ProviderConfig.TestResult(false,
                        HttpSupport.friendlyHttpError(providerId, reply.code, reply.body),
                        reply.latencyMs,
                        HttpSupport.classifyHttpStatus(reply.code, providerId.local),
                        null);
            }
            if (providerId == ProviderId.HUGGING_FACE) {
                JSONObject who = new JSONObject(reply.body);
                String name = who.optString("name", "token valid");
                return new ProviderConfig.TestResult(true,
                        "Hugging Face token verified (" + name + "). Check free vs paid inference quota.",
                        reply.latencyMs, AiErrorType.NONE, null);
            }
            List<String> models = parseModels(reply.body);
            String msg = models.isEmpty()
                    ? providerId.displayName + " connected (no models listed)."
                    : providerId.displayName + " connected (" + models.size() + " model(s) detected).";
            return new ProviderConfig.TestResult(true, msg, reply.latencyMs, AiErrorType.NONE, models);
        } catch (Exception e) {
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyException(providerId, e),
                    0L, HttpSupport.classifyException(e, providerId.local), null);
        }
    }

    private List<String> parseModels(String body) {
        List<String> list = new ArrayList<>();
        try {
            JSONObject obj = new JSONObject(body);
            JSONArray data = obj.optJSONArray("data");
            if (data != null) {
                int limit = Math.min(data.length(), 40);
                for (int i = 0; i < data.length() && list.size() < limit; i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) {
                        continue;
                    }
                    String modelId = item.optString("id", "").trim();
                    if (modelId.isEmpty()) {
                        continue;
                    }
                    if (freeFilterHint) {
                        if (modelId.endsWith(":free")) {
                            list.add(0, modelId);
                        } else if (list.size() < limit) {
                            list.add(modelId);
                        }
                    } else {
                        list.add(modelId);
                    }
                }
            }
        } catch (Exception ignored) {
            // keep empty list
        }
        return list;
    }

    @Override
    public AiResponse execute(ProviderConfig config, AiRequest request) {
        if (providerId.requiresKey && config.apiKey.isEmpty()) {
            return AiResponse.error(providerId, AiErrorType.NOT_CONFIGURED,
                    providerId.displayName + " API key is missing.", 0L);
        }
        long start = System.currentTimeMillis();
        try {
            JSONObject body = new JSONObject();
            body.put("model", config.model);
            body.put("temperature", 0.7);
            body.put("max_tokens", request.capability == AiCapability.CODE ? 800 : 450);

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
            if (request.imageBase64 != null && !request.imageBase64.isEmpty() && providerId.supportsVision) {
                JSONArray parts = new JSONArray();
                parts.put(new JSONObject().put("type", "text").put("text", request.prompt));
                parts.put(new JSONObject().put("type", "image_url")
                        .put("image_url", new JSONObject().put("url",
                                "data:" + request.imageMimeType + ";base64," + request.imageBase64)));
                messages.put(new JSONObject().put("role", "user").put("content", parts));
            } else {
                messages.put(new JSONObject().put("role", "user").put("content", request.prompt));
            }
            body.put("messages", messages);

            String url = baseV1(config) + "/chat/completions";
            HttpSupport.HttpReply reply = HttpSupport.request("POST", url, headers(config), body.toString(), config);
            if (reply.code < 200 || reply.code >= 300) {
                return AiResponse.error(providerId,
                        HttpSupport.classifyHttpStatus(reply.code, providerId.local),
                        HttpSupport.friendlyHttpError(providerId, reply.code, reply.body),
                        reply.latencyMs);
            }
            JSONObject json = new JSONObject(reply.body);
            JSONArray choices = json.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                return AiResponse.error(providerId, AiErrorType.UNKNOWN,
                        providerId.displayName + " returned no choices.", reply.latencyMs);
            }
            JSONObject msg = choices.getJSONObject(0).optJSONObject("message");
            String text = msg == null ? "" : msg.optString("content", "").trim();
            if (text.isEmpty()) {
                return AiResponse.error(providerId, AiErrorType.UNKNOWN,
                        providerId.displayName + " returned an empty answer.", reply.latencyMs);
            }
            return AiResponse.success(providerId, config.model, text, reply.latencyMs);
        } catch (Exception e) {
            return AiResponse.error(providerId,
                    HttpSupport.classifyException(e, providerId.local),
                    HttpSupport.friendlyException(providerId, e),
                    System.currentTimeMillis() - start);
        }
    }
}
