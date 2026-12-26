package com.nimra.ai.ai;

import com.nimra.ai.ai.cloud.CohereAdapter;
import com.nimra.ai.ai.cloud.GeminiAdapter;
import com.nimra.ai.ai.local.LocalSpeechServiceAdapter;
import com.nimra.ai.ai.local.OllamaAdapter;
import com.nimra.ai.ai.local.OpenAiCompatAdapter;
import com.nimra.ai.ai.local.SearXngAdapter;
import com.nimra.ai.ai.local.TabbyAdapter;

import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/**
 * Modular registry for all AI provider & local service adapters.
 * Future adapters can be registered with register(...) without modifying core router logic.
 */
public final class ProviderRegistry {

    private final Map<ProviderId, AiProviderAdapter> adapters = new EnumMap<>(ProviderId.class);

    public ProviderRegistry() {
        // Local / self-hosted
        register(new OllamaAdapter());
        register(new OpenAiCompatAdapter(ProviderId.LM_STUDIO, false));
        register(new LocalSpeechServiceAdapter(ProviderId.WHISPER, "/health", AiCapability.STT));
        register(new LocalSpeechServiceAdapter(ProviderId.VOSK, "/health", AiCapability.STT));
        register(new LocalSpeechServiceAdapter(ProviderId.SPEECHBRAIN, "/health", AiCapability.SPEECH_PROCESS));
        register(new TabbyAdapter());
        register(new SearXngAdapter());

        // Cloud (BYOK + explicit consent)
        register(new GeminiAdapter());
        register(new OpenAiCompatAdapter(ProviderId.GROQ, false));
        register(new OpenAiCompatAdapter(ProviderId.OPENROUTER, true));
        register(new OpenAiCompatAdapter(ProviderId.HUGGING_FACE, false));
        register(new CohereAdapter());
        register(new OpenAiCompatAdapter(ProviderId.FIREWORKS, false));
        register(new OpenAiCompatAdapter(ProviderId.DEEPINFRA, false));
    }

    public void register(AiProviderAdapter adapter) {
        adapters.put(adapter.id(), adapter);
    }

    public AiProviderAdapter get(ProviderId id) {
        return adapters.get(id);
    }

    public Collection<AiProviderAdapter> all() {
        return adapters.values();
    }
}
