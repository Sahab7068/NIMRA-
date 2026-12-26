package com.nimra.ai.ai;

import android.content.Context;
import android.content.SharedPreferences;

import com.nimra.ai.Prefs;
import com.nimra.ai.security.SecureStore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Android persistence layer for provider configs.
 * - Non-sensitive fields (URL, port, model, enabled, priority, last status) live in SharedPreferences.
 * - API keys & tokens live ONLY in hardware-backed Android Keystore SecureStore.
 */
public final class ProviderConfigStore implements SmartAiRouter.ConfigSource {

    private static final String PREF = "nimra_providers";
    private final Context ctx;

    public ProviderConfigStore(Context context) {
        this.ctx = context.getApplicationContext();
        migrateLegacyGeminiKeyIfPresent();
    }

    private SharedPreferences sp() {
        return ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    private void migrateLegacyGeminiKeyIfPresent() {
        String legacy = Prefs.legacyApiKeyOnly(ctx);
        if (!legacy.isEmpty() && !SecureStore.hasSecret(ctx, secretKey(ProviderId.GEMINI))) {
            SecureStore.putSecret(ctx, secretKey(ProviderId.GEMINI), legacy);
            Prefs.clearLegacyApiKey(ctx);
        }
    }

    public static String secretKey(ProviderId id) {
        return "key_" + id.name().toLowerCase();
    }

    @Override
    public ProviderConfig getConfig(ProviderId id) {
        SharedPreferences p = sp();
        String k = id.name().toLowerCase();
        boolean defaultEnabled = id == ProviderId.OLLAMA;
        boolean enabled = p.getBoolean(k + "_enabled", defaultEnabled);
        if (id == ProviderId.GEMINI && !p.contains(k + "_enabled") && SecureStore.hasSecret(ctx, secretKey(id))) {
            enabled = true;
        }
        String url = p.getString(k + "_url", id.defaultBaseUrl);
        int port = p.getInt(k + "_port", id.defaultPort);
        String model = p.getString(k + "_model", id.defaultModel);
        int priority = p.getInt(k + "_priority", defaultPriority(id));
        String apiKey = id.requiresKey ? SecureStore.getSecret(ctx, secretKey(id)) : "";
        return new ProviderConfig(
                id, enabled, url, port, model, apiKey, priority,
                Prefs.enforceHttpsRemote(ctx),
                Prefs.connectTimeoutMs(ctx),
                Prefs.readTimeoutMs(ctx)
        );
    }

    public void saveConfig(
            ProviderId id,
            boolean enabled,
            String baseUrl,
            int port,
            String model,
            int priority
    ) {
        String k = id.name().toLowerCase();
        sp().edit()
                .putBoolean(k + "_enabled", enabled)
                .putString(k + "_url", baseUrl == null || baseUrl.trim().isEmpty() ? id.defaultBaseUrl : baseUrl.trim())
                .putInt(k + "_port", port > 0 ? port : id.defaultPort)
                .putString(k + "_model", model == null || model.trim().isEmpty() ? id.defaultModel : model.trim())
                .putInt(k + "_priority", priority)
                .apply();
    }

    public void setEnabled(ProviderId id, boolean enabled) {
        sp().edit().putBoolean(id.name().toLowerCase() + "_enabled", enabled).apply();
    }

    public void setModel(ProviderId id, String model) {
        if (model != null && !model.trim().isEmpty()) {
            sp().edit().putString(id.name().toLowerCase() + "_model", model.trim()).apply();
        }
    }

    public void setPriority(ProviderId id, int priority) {
        sp().edit().putInt(id.name().toLowerCase() + "_priority", priority).apply();
    }

    public void saveApiKey(ProviderId id, String rawKey) {
        SecureStore.putSecret(ctx, secretKey(id), rawKey);
    }

    public void removeApiKey(ProviderId id) {
        SecureStore.removeSecret(ctx, secretKey(id));
    }

    public boolean hasApiKey(ProviderId id) {
        return SecureStore.hasSecret(ctx, secretKey(id));
    }

    public String getMaskedKey(ProviderId id) {
        return SecureStore.mask(SecureStore.getSecret(ctx, secretKey(id)));
    }

    public void saveLastStatus(ProviderId id, String status, String error) {
        String k = id.name().toLowerCase();
        sp().edit()
                .putString(k + "_status", status == null ? "Not tested" : status)
                .putString(k + "_error", error == null ? "" : error)
                .apply();
    }

    public String getLastStatus(ProviderId id) {
        return sp().getString(id.name().toLowerCase() + "_status", "Not configured");
    }

    public String getLastError(ProviderId id) {
        return sp().getString(id.name().toLowerCase() + "_error", "");
    }

    public List<ProviderId> orderedIds() {
        List<ProviderId> list = new ArrayList<>(Arrays.asList(ProviderId.values()));
        list.sort(Comparator.comparingInt(id -> getConfig(id).priority));
        return list;
    }

    public void movePriority(ProviderId id, boolean up) {
        List<ProviderId> order = orderedIds();
        int idx = order.indexOf(id);
        int swap = up ? idx - 1 : idx + 1;
        if (idx < 0 || swap < 0 || swap >= order.size()) {
            return;
        }
        ProviderId other = order.get(swap);
        order.set(idx, other);
        order.set(swap, id);
        for (int i = 0; i < order.size(); i++) {
            setPriority(order.get(i), i * 10);
        }
    }

    public String activeLocalSummary() {
        for (ProviderId id : orderedIds()) {
            if (id.local && id.supportsChat && getConfig(id).enabled) {
                return id.displayName + " • " + getConfig(id).model;
            }
        }
        return "Not configured";
    }

    public String activeCloudSummary() {
        int count = 0;
        String first = "";
        for (ProviderId id : orderedIds()) {
            if (!id.local && getConfig(id).enabled && hasApiKey(id)) {
                if (first.isEmpty()) {
                    first = id.displayName;
                }
                count++;
            }
        }
        if (count == 0) {
            return "None configured";
        }
        if (!Prefs.cloudConsent(ctx)) {
            return first + " (consent off)";
        }
        return count == 1 ? first : first + " +" + (count - 1);
    }

    @Override
    public boolean isCloudConsentGranted() {
        return Prefs.cloudConsent(ctx);
    }

    @Override
    public int maxRetries() {
        return Prefs.maxRetries(ctx);
    }

    @Override
    public long baseBackoffMs() {
        return 400L;
    }

    private static int defaultPriority(ProviderId id) {
        return id.ordinal() * 10;
    }
}
