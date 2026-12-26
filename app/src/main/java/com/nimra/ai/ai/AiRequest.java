package com.nimra.ai.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Request payload passed through SmartAiRouter to any local or cloud adapter. */
public final class AiRequest {

    public interface StreamCallback {
        void onToken(String partialFullText);
    }

    public final String prompt;
    public final String systemPrompt;
    public final List<String[]> history; // {role, text}
    public final AiCapability capability;
    public final String imageBase64;
    public final String imageMimeType;
    public final ProviderId manualProvider;
    public final AtomicBoolean cancelled;
    public final StreamCallback streamCallback;

    public AiRequest(
            String prompt,
            String systemPrompt,
            List<String[]> history,
            AiCapability capability,
            String imageBase64,
            String imageMimeType,
            ProviderId manualProvider,
            AtomicBoolean cancelled,
            StreamCallback streamCallback
    ) {
        this.prompt = prompt == null ? "" : prompt;
        this.systemPrompt = systemPrompt == null ? "" : systemPrompt;
        this.history = history == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(history));
        this.capability = capability == null ? AiCapability.CHAT : capability;
        this.imageBase64 = imageBase64;
        this.imageMimeType = imageMimeType == null ? "image/jpeg" : imageMimeType;
        this.manualProvider = manualProvider;
        this.cancelled = cancelled == null ? new AtomicBoolean(false) : cancelled;
        this.streamCallback = streamCallback;
    }

    public static AiRequest chat(String prompt, String systemPrompt, List<String[]> history) {
        return new AiRequest(prompt, systemPrompt, history, AiCapability.CHAT,
                null, null, null, null, null);
    }

    public static AiRequest code(String prompt, String systemPrompt, ProviderId manual) {
        return new AiRequest(prompt, systemPrompt, null, AiCapability.CODE,
                null, null, manual, null, null);
    }

    public static AiRequest vision(String prompt, String base64, String mime, ProviderId manual) {
        return new AiRequest(prompt, null, null, AiCapability.VISION,
                base64, mime, manual, null, null);
    }

    public static AiRequest search(String query) {
        return new AiRequest(query, null, null, AiCapability.SEARCH,
                null, null, ProviderId.SEARXNG, null, null);
    }
}
