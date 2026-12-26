package com.nimra.ai.ai.local;

import android.net.Uri;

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
 * Self-hosted SearXNG web search adapter (no paid Search API required when instance enables JSON format).
 */
public final class SearXngAdapter implements AiProviderAdapter {

    @Override
    public ProviderId id() {
        return ProviderId.SEARXNG;
    }

    @Override
    public boolean supports(AiCapability capability) {
        return capability == AiCapability.SEARCH;
    }

    @Override
    public ProviderConfig.TestResult testConnection(ProviderConfig config) {
        try {
            String url = config.effectiveBaseUrl() + "/search?q=android&format=json";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, null, null, config);
            if (reply.code == 403) {
                return new ProviderConfig.TestResult(false,
                        "SearXNG is reachable, but JSON output is disabled. Enable 'json' under search.formats in settings.yml.",
                        reply.latencyMs, AiErrorType.UNSUPPORTED, null);
            }
            if (reply.code < 200 || reply.code >= 300) {
                return new ProviderConfig.TestResult(false,
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body),
                        reply.latencyMs, HttpSupport.classifyHttpStatus(reply.code, true), null);
            }
            JSONObject obj = new JSONObject(reply.body);
            JSONArray results = obj.optJSONArray("results");
            int count = results == null ? 0 : results.length();
            return new ProviderConfig.TestResult(true,
                    "SearXNG online (" + count + " test result(s)).",
                    reply.latencyMs, AiErrorType.NONE, null);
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
            String encoded = Uri.encode(request.prompt);
            String url = config.effectiveBaseUrl() + "/search?q=" + encoded + "&format=json&language=auto";
            HttpSupport.HttpReply reply = HttpSupport.request("GET", url, null, null, config);
            if (reply.code == 403) {
                return AiResponse.error(id(), AiErrorType.UNSUPPORTED,
                        "SearXNG JSON format disabled. Enable 'json' in settings.yml -> search.formats.",
                        reply.latencyMs);
            }
            if (reply.code < 200 || reply.code >= 300) {
                return AiResponse.error(id(), HttpSupport.classifyHttpStatus(reply.code, true),
                        HttpSupport.friendlyHttpError(id(), reply.code, reply.body), reply.latencyMs);
            }
            JSONObject json = new JSONObject(reply.body);
            JSONArray arr = json.optJSONArray("results");
            List<AiResponse.SearchResult> items = new ArrayList<>();
            if (arr != null) {
                int max = Math.min(arr.length(), 10);
                for (int i = 0; i < max; i++) {
                    JSONObject r = arr.optJSONObject(i);
                    if (r == null) {
                        continue;
                    }
                    String title = r.optString("title", "").trim();
                    String content = r.optString("content", "").trim();
                    String link = r.optString("url", "").trim();
                    String engine = r.optString("engine", "").trim();
                    if (!title.isEmpty() && (link.startsWith("https://") || link.startsWith("http://"))) {
                        items.add(new AiResponse.SearchResult(title, content, link, engine));
                    }
                }
            }
            JSONArray unresponsive = json.optJSONArray("unresponsive_engines");
            String note = "";
            if (unresponsive != null && unresponsive.length() > 0) {
                note = " (" + unresponsive.length() + " engine(s) temporarily unavailable)";
            }
            if (items.isEmpty()) {
                return AiResponse.searchSuccess(id(), "No search results returned" + note + ".", items, reply.latencyMs);
            }
            StringBuilder sb = new StringBuilder();
            sb.append("Found ").append(items.size()).append(" results").append(note).append(":\n");
            for (int i = 0; i < Math.min(items.size(), 5); i++) {
                AiResponse.SearchResult sr = items.get(i);
                sb.append(i + 1).append(". ").append(sr.title).append("\n");
            }
            return AiResponse.searchSuccess(id(), sb.toString().trim(), items, reply.latencyMs);
        } catch (Exception e) {
            return AiResponse.error(id(), HttpSupport.classifyException(e, true),
                    HttpSupport.friendlyException(id(), e), System.currentTimeMillis() - start);
        }
    }
}
