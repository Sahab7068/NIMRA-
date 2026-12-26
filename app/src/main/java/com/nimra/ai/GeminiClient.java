package com.nimra.ai;

import android.content.Context;

import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.ProviderConfigStore;
import com.nimra.ai.ai.ProviderId;
import com.nimra.ai.ai.ProviderRegistry;
import com.nimra.ai.ai.SmartAiRouter;
import com.nimra.ai.core.DiagnosticsLog;

import java.util.List;

/**
 * Unified AI facade preserving existing callers while delegating to SmartAiRouter
 * (Local-first Ollama/LM Studio -> Cloud fallback only with explicit user consent).
 */
public final class GeminiClient {

    public static final class Reply {
        public final String text;
        public final boolean ok;
        public final String engineLabel;

        Reply(String text, boolean ok, String engineLabel) {
            this.text = text;
            this.ok = ok;
            this.engineLabel = engineLabel == null ? "" : engineLabel;
        }
    }

    private static final String SYSTEM =
            "Tum NIMRA ho, ek futuristic aur friendly female personal AI voice assistant. "
                    + "User jis bhasha mein bole (Hindi, English ya Hinglish) usi mein jawab do. "
                    + "Tumhara jawab bola jayega, isliye clear aur concise rakho (1 se 3 vakya), "
                    + "bina markdown, bina emoji, bina bullet points. "
                    + "Agar koi Android kaam restricted ho ya provider unavailable ho, seedha bata do.";

    private static final ProviderRegistry REGISTRY = new ProviderRegistry();

    private GeminiClient() {
    }

    public static ProviderRegistry registry() {
        return REGISTRY;
    }

    /** Routes a voice/chat message through SmartAiRouter respecting local-first priority & consent. */
    public static Reply ask(Context c, String userText, List<String[]> history) {
        return ask(c, userText, history, null, null);
    }

    public static Reply ask(
            Context c,
            String userText,
            List<String[]> history,
            ProviderId manualProvider,
            AiRequest.StreamCallback streamCallback
    ) {
        ProviderConfigStore store = new ProviderConfigStore(c);
        SmartAiRouter router = new SmartAiRouter(REGISTRY, store);
        AiRequest req = new AiRequest(
                userText, SYSTEM, history,
                com.nimra.ai.ai.AiCapability.CHAT,
                null, null, manualProvider, null, streamCallback
        );
        AiResponse resp = router.route(req, (id, attempt) ->
                NimraState.setActiveEngine(id.displayName + (attempt > 0 ? " (retry)" : "…")));

        if (resp.ok) {
            String engine = (resp.providerId != null ? resp.providerId.displayName : "AI")
                    + (resp.model.isEmpty() ? "" : " • " + resp.model);
            NimraState.setActiveEngine(engine);
            DiagnosticsLog.info("Router", "OK via " + engine + " in " + resp.latencyMs + "ms");
            return new Reply(resp.text, true, engine);
        }
        String err = resp.errorMessage.isEmpty()
                ? "Koi AI engine available nahi hai. Settings -> AI Providers mein check karein."
                : resp.errorMessage;
        DiagnosticsLog.warn("Router", "Failed: " + resp.errorType + " | " + err);
        NimraState.setActiveEngine("Unavailable");
        return new Reply(err, false, "");
    }
}
