package com.nimra.ai.core;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Safe ring-buffer diagnostics log that automatically scrubs API keys & bearer tokens.
 */
public final class DiagnosticsLog {

    private static final int MAX_ENTRIES = 120;
    private static final LinkedList<String> ENTRIES = new LinkedList<>();

    private static final Pattern[] SECRET_PATTERNS = {
            Pattern.compile("AIza[0-9A-Za-z_\\-]{20,}"),
            Pattern.compile("sk-[0-9A-Za-z_\\-]{16,}"),
            Pattern.compile("gsk_[0-9A-Za-z_\\-]{16,}"),
            Pattern.compile("hf_[0-9A-Za-z_\\-]{16,}"),
            Pattern.compile("fw_[0-9A-Za-z_\\-]{16,}"),
            Pattern.compile("(?i)(Bearer\\s+)[0-9A-Za-z._\\-]{12,}"),
            Pattern.compile("(?i)(x-goog-api-key[\"']?\\s*[:=]\\s*[\"']?)[0-9A-Za-z._\\-]{12,}")
    };

    private DiagnosticsLog() {
    }

    public static String redact(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String out = input;
        for (int i = 0; i < SECRET_PATTERNS.length; i++) {
            if (i >= 5) {
                out = SECRET_PATTERNS[i].matcher(out).replaceAll("$1[REDACTED]");
            } else {
                out = SECRET_PATTERNS[i].matcher(out).replaceAll("[REDACTED]");
            }
        }
        return out;
    }

    public static synchronized void info(String tag, String message) {
        add("INFO", tag, message);
    }

    public static synchronized void warn(String tag, String message) {
        add("WARN", tag, message);
    }

    public static synchronized void error(String tag, String message) {
        add("ERR", tag, message);
    }

    private static void add(String level, String tag, String msg) {
        String ts = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date());
        String line = ts + " [" + level + "] " + tag + ": " + redact(msg);
        ENTRIES.addFirst(line);
        while (ENTRIES.size() > MAX_ENTRIES) {
            ENTRIES.removeLast();
        }
    }

    public static synchronized List<String> getEntries() {
        return Collections.unmodifiableList(new ArrayList<>(ENTRIES));
    }

    public static synchronized String dumpText() {
        StringBuilder sb = new StringBuilder();
        for (String s : ENTRIES) {
            sb.append(s).append('\n');
        }
        return sb.toString().trim();
    }

    public static synchronized void clear() {
        ENTRIES.clear();
    }
}
