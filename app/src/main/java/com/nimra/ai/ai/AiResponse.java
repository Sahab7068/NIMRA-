package com.nimra.ai.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Unified response from any AI provider or local service adapter. */
public final class AiResponse {

    public static final class SearchResult {
        public final String title;
        public final String snippet;
        public final String url;
        public final String engine;

        public SearchResult(String title, String snippet, String url, String engine) {
            this.title = title == null ? "" : title;
            this.snippet = snippet == null ? "" : snippet;
            this.url = url == null ? "" : url;
            this.engine = engine == null ? "" : engine;
        }
    }

    public final boolean ok;
    public final String text;
    public final ProviderId providerId;
    public final String model;
    public final long latencyMs;
    public final AiErrorType errorType;
    public final String errorMessage;
    public final List<String> fallbackTrail;
    public final List<SearchResult> searchResults;

    private AiResponse(
            boolean ok,
            String text,
            ProviderId providerId,
            String model,
            long latencyMs,
            AiErrorType errorType,
            String errorMessage,
            List<String> fallbackTrail,
            List<SearchResult> searchResults
    ) {
        this.ok = ok;
        this.text = text == null ? "" : text;
        this.providerId = providerId;
        this.model = model == null ? "" : model;
        this.latencyMs = latencyMs;
        this.errorType = errorType == null ? AiErrorType.NONE : errorType;
        this.errorMessage = errorMessage == null ? "" : errorMessage;
        this.fallbackTrail = fallbackTrail == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(fallbackTrail));
        this.searchResults = searchResults == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(searchResults));
    }

    public static AiResponse success(ProviderId id, String model, String text, long latencyMs) {
        return new AiResponse(true, text, id, model, latencyMs, AiErrorType.NONE, "", null, null);
    }

    public static AiResponse searchSuccess(ProviderId id, String summary, List<SearchResult> results, long latencyMs) {
        return new AiResponse(true, summary, id, "search", latencyMs, AiErrorType.NONE, "", null, results);
    }

    public static AiResponse error(ProviderId id, AiErrorType type, String message, long latencyMs) {
        return new AiResponse(false, "", id, "", latencyMs, type, message, null, null);
    }

    public AiResponse withTrail(List<String> trail) {
        return new AiResponse(ok, text, providerId, model, latencyMs, errorType, errorMessage, trail, searchResults);
    }
}
