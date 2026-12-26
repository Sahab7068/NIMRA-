package com.nimra.ai;

import android.content.Context;
import android.content.SharedPreferences;

/** Small wrapper over SharedPreferences. Everything stays on this phone. */
public final class Prefs {

    private static final String FILE = "nimra_prefs";

    private Prefs() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(FILE, Context.MODE_PRIVATE);
    }

    public static String apiKey(Context c) {
        return sp(c).getString("gemini_key", "").trim();
    }

    public static void setApiKey(Context c, String key) {
        sp(c).edit().putString("gemini_key", key == null ? "" : key.trim()).apply();
    }

    public static String model(Context c) {
        String m = sp(c).getString("gemini_model", "").trim();
        return m.isEmpty() ? "gemini-2.5-flash" : m;
    }

    public static void setModel(Context c, String model) {
        sp(c).edit().putString("gemini_model", model == null ? "" : model.trim()).apply();
    }

    public static boolean requireWake(Context c) {
        return sp(c).getBoolean("require_wake", true);
    }

    public static void setRequireWake(Context c, boolean v) {
        sp(c).edit().putBoolean("require_wake", v).apply();
    }

    public static float speechRate(Context c) {
        return sp(c).getFloat("speech_rate", 1.05f);
    }

    public static void setListening(Context c, boolean on) {
        sp(c).edit().putBoolean("listening_on", on).apply();
    }
}
