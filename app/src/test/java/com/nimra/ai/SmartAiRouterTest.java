package com.nimra.ai;

import com.nimra.ai.ai.AiCapability;
import com.nimra.ai.ai.AiErrorType;
import com.nimra.ai.ai.AiProviderAdapter;
import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.ProviderConfig;
import com.nimra.ai.ai.ProviderId;
import com.nimra.ai.ai.ProviderRegistry;
import com.nimra.ai.ai.SmartAiRouter;

import org.junit.Test;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SmartAiRouterTest {

    private static final class FakeConfig implements SmartAiRouter.ConfigSource {
        final Map<ProviderId, ProviderConfig> map = new EnumMap<>(ProviderId.class);
        boolean consent = true;
        int retries = 2;

        @Override
        public ProviderConfig getConfig(ProviderId id) {
            return map.get(id);
        }

        @Override
        public boolean isCloudConsentGranted() {
            return consent;
        }

        @Override
        public int maxRetries() {
            return retries;
        }

        @Override
        public long baseBackoffMs() {
            return 1L;
        }
    }

    private static AiProviderAdapter stubAdapter(
            ProviderId id,
            AiCapability cap,
            AtomicInteger calls,
            AiResponse[] responses
    ) {
        return new AiProviderAdapter() {
            @Override
            public ProviderId id() {
                return id;
            }

            @Override
            public boolean supports(AiCapability capability) {
                return capability == cap;
            }

            @Override
            public ProviderConfig.TestResult testConnection(ProviderConfig config) {
                return new ProviderConfig.TestResult(true, "ok", 10, AiErrorType.NONE, null);
            }

            @Override
            public AiResponse execute(ProviderConfig config, AiRequest request) {
                int i = calls.getAndIncrement();
                return responses[Math.min(i, responses.length - 1)];
            }
        };
    }

    @Test
    public void prefersLocalAndFallsBackToCloudWhenConsented() {
        ProviderRegistry reg = new ProviderRegistry();
        AtomicInteger ollamaCalls = new AtomicInteger();
        AtomicInteger geminiCalls = new AtomicInteger();

        reg.register(stubAdapter(ProviderId.OLLAMA, AiCapability.CHAT, ollamaCalls, new AiResponse[]{
                AiResponse.error(ProviderId.OLLAMA, AiErrorType.OFFLINE, "offline", 5)
        }));
        reg.register(stubAdapter(ProviderId.GEMINI, AiCapability.CHAT, geminiCalls, new AiResponse[]{
                AiResponse.success(ProviderId.GEMINI, "gemini-2.5-flash", "Hello from Gemini", 50)
        }));

        FakeConfig cfg = new FakeConfig();
        cfg.consent = true;
        cfg.map.put(ProviderId.OLLAMA, new ProviderConfig(ProviderId.OLLAMA, true, "http://127.0.0.1", 11434, "llama3.2", "", 0, true, 1000, 1000));
        cfg.map.put(ProviderId.GEMINI, new ProviderConfig(ProviderId.GEMINI, true, ProviderId.GEMINI.defaultBaseUrl, 443, "gemini-2.5-flash", "fake-key-for-test", 10, true, 1000, 1000));

        SmartAiRouter router = new SmartAiRouter(reg, cfg, ms -> {
        });
        AiResponse resp = router.route(AiRequest.chat("hi", "", null), null);

        assertTrue(resp.ok);
        assertEquals(ProviderId.GEMINI, resp.providerId);
        assertEquals(1, ollamaCalls.get()); // OFFLINE is not retried
        assertEquals(1, geminiCalls.get());
    }

    @Test
    public void blocksCloudFallbackWhenConsentIsFalse() {
        ProviderRegistry reg = new ProviderRegistry();
        AtomicInteger ollamaCalls = new AtomicInteger();
        AtomicInteger groqCalls = new AtomicInteger();

        reg.register(stubAdapter(ProviderId.OLLAMA, AiCapability.CHAT, ollamaCalls, new AiResponse[]{
                AiResponse.error(ProviderId.OLLAMA, AiErrorType.OFFLINE, "offline", 5)
        }));
        reg.register(stubAdapter(ProviderId.GROQ, AiCapability.CHAT, groqCalls, new AiResponse[]{
                AiResponse.success(ProviderId.GROQ, "llama", "should not run", 20)
        }));

        FakeConfig cfg = new FakeConfig();
        cfg.consent = false;
        cfg.map.put(ProviderId.OLLAMA, new ProviderConfig(ProviderId.OLLAMA, true, "http://127.0.0.1", 11434, "llama3.2", "", 0, true, 1000, 1000));
        cfg.map.put(ProviderId.GROQ, new ProviderConfig(ProviderId.GROQ, true, ProviderId.GROQ.defaultBaseUrl, 443, "llama", "fake-key-for-test", 10, true, 1000, 1000));

        SmartAiRouter router = new SmartAiRouter(reg, cfg, ms -> {
        });
        AiResponse resp = router.route(AiRequest.chat("hi", "", null), null);

        assertFalse(resp.ok);
        assertEquals(AiErrorType.CONSENT_REQUIRED, resp.errorType);
        assertEquals(0, groqCalls.get());
    }

    @Test
    public void retriesTransientTimeoutWithBoundedLimitAndNoInfiniteLoop() {
        ProviderRegistry reg = new ProviderRegistry();
        AtomicInteger calls = new AtomicInteger();
        reg.register(stubAdapter(ProviderId.OLLAMA, AiCapability.CHAT, calls, new AiResponse[]{
                AiResponse.error(ProviderId.OLLAMA, AiErrorType.TIMEOUT, "timeout", 100)
        }));

        FakeConfig cfg = new FakeConfig();
        cfg.retries = 2;
        cfg.map.put(ProviderId.OLLAMA, new ProviderConfig(ProviderId.OLLAMA, true, "http://127.0.0.1", 11434, "llama3.2", "", 0, true, 1000, 1000));

        SmartAiRouter router = new SmartAiRouter(reg, cfg, ms -> {
        });
        AiResponse resp = router.route(AiRequest.chat("hi", "", null), null);

        assertFalse(resp.ok);
        assertEquals(AiErrorType.TIMEOUT, resp.errorType);
        assertEquals(3, calls.get()); // 1 initial + 2 retries max
    }

    @Test
    public void invalidKeySkipsRetriesAndMovesToNextProvider() {
        ProviderRegistry reg = new ProviderRegistry();
        AtomicInteger gemCalls = new AtomicInteger();
        AtomicInteger groqCalls = new AtomicInteger();

        reg.register(stubAdapter(ProviderId.GEMINI, AiCapability.CHAT, gemCalls, new AiResponse[]{
                AiResponse.error(ProviderId.GEMINI, AiErrorType.INVALID_KEY, "bad key", 10)
        }));
        reg.register(stubAdapter(ProviderId.GROQ, AiCapability.CHAT, groqCalls, new AiResponse[]{
                AiResponse.success(ProviderId.GROQ, "llama", "ok via groq", 30)
        }));

        FakeConfig cfg = new FakeConfig();
        cfg.consent = true;
        cfg.map.put(ProviderId.GEMINI, new ProviderConfig(ProviderId.GEMINI, true, ProviderId.GEMINI.defaultBaseUrl, 443, "gemini-2.5-flash", "bad", 0, true, 1000, 1000));
        cfg.map.put(ProviderId.GROQ, new ProviderConfig(ProviderId.GROQ, true, ProviderId.GROQ.defaultBaseUrl, 443, "llama", "ok", 10, true, 1000, 1000));

        SmartAiRouter router = new SmartAiRouter(reg, cfg, ms -> {
        });
        AiResponse resp = router.route(AiRequest.chat("hi", "", null), null);

        assertTrue(resp.ok);
        assertEquals(ProviderId.GROQ, resp.providerId);
        assertEquals(1, gemCalls.get());
        assertEquals(1, groqCalls.get());
    }
}
