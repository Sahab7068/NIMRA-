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

/**
 * Optional self-hosted Tabby coding assistant adapter.
 * Health: GET /v1/health
 * Completion: POST /v1/completions
 */
public final class TabbyAdapter implements AiProviderAdapter {

    @Override
    public ProviderId id() {
        return ProviderId.TABBY;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return capability == AiCapability.CODE;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        try {
            String url = config.effectiveBaseUrl() + "/v1/health";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, null, null, config);
            if (reply.code >= 200 && reply.code < 300) {
                return new ProviderConfig.TestResult(true,
                        "Tabby server online and ready for code completions.",
                        reply.latencyMs, AiErrorType.NONE, null);
            }
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyHttpError(id(), reply.code, reply.body),
                    reply.latencyMs, HttpSupport.classifyHttpStatus(reply.code, true), null);
        } catch (Exception e) {
            return new ProviderConfig.TestResult(false,
                    HttpSupport.friendlyException(id(), e),
                    0L, HttpSupport.classifyException(e, true), null);
        }
    }

    @Override
    public AiResponse execute(ProviderConfig config, AiRequest request) {
        long start = System.currentTimeMillis();
        try {
            JSONObject segments = new JSONObject().put("prefix", request.prompt);
            JSONObject body = new JSONObject()
                    .put("language", "java")
                    .put("segments", segments);
            String url = config.effectiveBaseUrl() + "/v1/completions";
            HttpSupport.HttpReply reply = HttpSupport.request("POST", url, null, body.toString(), config);
            if (reply.code < 200 || reply.code >= 300) {
                return AiResponse.error(id(), HttpSupport.classifyHttpStatus(reply.code, true),
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body), reply.latencyMs);
            }
            JSONObject json = new JSONObject(reply.body);
            JSONArray choices = json.optJSONArray("choices");
            if (choices == null || choices.length() == 0) {
                return AiResponse.error(id(), AiErrorType.UNKNOWN, "Tabby returned no completion.", reply.latencyMs);
            }
            String text = choices.getJSONObject(0).optString("text", "").trim();
            return AiResponse.success(id(), config.model, text, reply.latencyMs);
        } catch (Exception e) {
            return AiResponse.error(id(), HttpSupport.classifyException(e, true),
                    HttpSupport.friendlyException(id(), e), System.currentTimeMillis() - start);
        }
    }
}
