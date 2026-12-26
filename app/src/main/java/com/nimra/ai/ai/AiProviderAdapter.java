package com.nimra.ai.ai;

/**
 * Modular adapter contract so new local services or cloud AI providers can be added
 * without modifying SmartAiRouter or core application flows.
 */
public interface AiProviderAdapter {
    ProviderId id();

    boolean supports(AiCapability capability);

    ProviderConfig.TestResult testConnection(ProviderConfig config);

    AiResponse execute(ProviderConfig config, AiRequest request);
}
