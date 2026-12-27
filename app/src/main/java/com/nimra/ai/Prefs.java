package com.nimra.ai;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Non-sensitive app preferences stored locally on this phone.
 * API keys are stored separately inside hardware-backed Android Keystore SecureStore.
 */
public final class Prefs {

    private static final String FILE = "nimra_prefs";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    // Legacy Gemini key migration helpers (used only by ProviderConfigStore)
    public static String legacyApiKeyOnly(Context c) {
        return sp(c).getString("gemini_key", "").trim();
    }

    public static void clearLegacyApiKey(Context c) {
        sp(c).edit().remove("gemini_key").apply();
    }

    // Wake word & voice recognition
    public static boolean requireWake(Context c) {
        return sp(c).getBoolean("require_wake", false);
    }

    public static void setRequireWake(Context c, boolean v) {
        sp(c).edit().putBoolean("require_wake", v).apply();
    }

    public static String lookMode(Context c) {
        return sp(c).getString("look_mode", "neural");
    }

    public static void setLookMode(Context c, String mode) {
        sp(c).edit().putString("look_mode", mode == null ? "neural" : mode).apply();
    }

    public static String accentColor(Context c) {
        return sp(c).getString("accent_color", "cyan");
    }

    public static void setAccentColor(Context c, String color) {
        sp(c).edit().putString("accent_color", color == null ? "cyan" : color).apply();
    }

    public static String wakeWord(Context c) {
        String w = sp(c).getString("wake_word", "nimra").trim();
        return w.isEmpty() ? "nimra" : w;
    }

    public static void setWakeWord(Context c, String w) {
        sp(c).edit().putString("wake_word", w == null || w.trim().isEmpty() ? "nimra" : w.trim()).apply();
    }

    public static String voiceEngine(Context c) {
        // "android", "vosk", or "whisper"
        return sp(c).getString("voice_engine", "android");
    }

    public static void setVoiceEngine(Context c, String engine) {
        sp(c).edit().putString("voice_engine", engine == null ? "android" : engine).apply();
    }

    public static float confidenceThreshold(Context c) {
        return sp(c).getFloat("confidence_threshold", 0.15f);
    }

    public static void setConfidenceThreshold(Context c, float v) {
        sp(c).edit().putFloat("confidence_threshold", Math.max(0f, Math.min(0.95f, v))).apply();
    }

    // TTS settings
    public static float speechRate(Context c) {
        return sp(c).getFloat("speech_rate", 1.02f);
    }

    public static void setSpeechRate(Context c, float v) {
        sp(c).edit().putFloat("speech_rate", Math.max(0.5f, Math.min(2.0f, v))).apply();
    }

    public static float speechPitch(Context c) {
        return sp(c).getFloat("speech_pitch", 1.02f);
    }

    public static void setSpeechPitch(Context c, float v) {
        sp(c).edit().putFloat("speech_pitch", Math.max(0.6f, Math.min(1.8f, v))).apply();
    }

    public static float ttsVolume(Context c) {
        return sp(c).getFloat("tts_volume", 1.0f);
    }

    public static void setTtsVolume(Context c, float v) {
        sp(c).edit().putFloat("tts_volume", Math.max(0.1f, Math.min(1.0f, v))).apply();
    }

    public static String ttsVoiceName(Context c) {
        return sp(c).getString("tts_voice_name", "");
    }

    public static void setTtsVoiceName(Context c, String name) {
        sp(c).edit().putString("tts_voice_name", name == null ? "" : name).apply();
    }

    // Pilot Mode & Lock-Screen safety
    public static boolean pilotEnabled(Context c) {
        return sp(c).getBoolean("pilot_enabled", true);
    }

    public static void setPilotEnabled(Context c, boolean v) {
        sp(c).edit().putBoolean("pilot_enabled", v).apply();
    }

    public static boolean lockScreenSafeOnly(Context c) {
        return sp(c).getBoolean("lock_screen_safe", true);
    }

    public static void setLockScreenSafeOnly(Context c, boolean v) {
        sp(c).edit().putBoolean("lock_screen_safe", v).apply();
    }

    // Privacy, Cloud consent & Network
    public static boolean cloudConsent(Context c) {
        return sp(c).getBoolean("cloud_consent", false);
    }

    public static void setCloudConsent(Context c, boolean v) {
        sp(c).edit().putBoolean("cloud_consent", v).apply();
    }

    public static boolean cloudSttAllowed(Context c) {
        return sp(c).getBoolean("cloud_stt_allowed", false);
    }

    public static void setCloudSttAllowed(Context c, boolean v) {
        sp(c).edit().putBoolean("cloud_stt_allowed", v).apply();
    }

    public static boolean enforceHttpsRemote(Context c) {
        return sp(c).getBoolean("enforce_https_remote", true);
    }

    public static void setEnforceHttpsRemote(Context c, boolean v) {
        sp(c).edit().putBoolean("enforce_https_remote", v).apply();
    }

    public static boolean autoSaveMemory(Context c) {
        return sp(c).getBoolean("auto_save_memory", true);
    }

    public static void setAutoSaveMemory(Context c, boolean v) {
        sp(c).edit().putBoolean("auto_save_memory", v).apply();
    }

    public static int connectTimeoutMs(Context c) {
        return sp(c).getInt("connect_timeout_ms", 8000);
    }

    public static void setConnectTimeoutMs(Context c, int ms) {
        sp(c).edit().putInt("connect_timeout_ms", Math.max(2000, Math.min(30000, ms))).apply();
    }

    public static int readTimeoutMs(Context c) {
        return sp(c).getInt("read_timeout_ms", 30000);
    }

    public static void setReadTimeoutMs(Context c, int ms) {
        sp(c).edit().putInt("read_timeout_ms", Math.max(5000, Math.min(120000, ms))).apply();
    }

    public static int maxRetries(Context c) {
        return sp(c).getInt("max_retries", 1);
    }

    public static void setMaxRetries(Context c, int r) {
        sp(c).edit().putInt("max_retries", Math.max(0, Math.min(2, r))).apply();
    }

    // Appearance & Language
    public static String uiLanguage(Context c) {
        return sp(c).getString("ui_language", "hinglish");
    }

    public static void setUiLanguage(Context c, String lang) {
        sp(c).edit().putString("ui_language", lang == null ? "hinglish" : lang).apply();
    }

    public static boolean lightTheme(Context c) {
        return sp(c).getBoolean("light_theme", false);
    }

    public static void setLightTheme(Context c, boolean v) {
        sp(c).edit().putBoolean("light_theme", v).apply();
    }

    public static void setListening(Context c, boolean on) {
        sp(c).edit().putBoolean("listening_on", on).apply();
    }

    public static boolean isListeningSaved(Context c) {
        return sp(c).getBoolean("listening_on", false);
    }

    // SpeechBrain task flags
    public static boolean speechBrainEnhance(Context c) {
        return sp(c).getBoolean("sb_enhance", false);
    }

    public static void setSpeechBrainEnhance(Context c, boolean v) {
        sp(c).edit().putBoolean("sb_enhance", v).apply();
    }

    public static boolean speechBrainSpeaker(Context c) {
        return sp(c).getBoolean("sb_speaker", false);
    }

    public static void setSpeechBrainSpeaker(Context c, boolean v) {
        sp(c).edit().putBoolean("sb_speaker", v).apply();
    }
}
