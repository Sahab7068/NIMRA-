package com.nimra.ai.pilot;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Pure Java Autopilot task planner & safety classifier (unit-testable).
 * Splits compound Hindi/English/Hinglish voice commands into sequential steps
 * and classifies lock-screen safety and destructive/sensitive confirmation gates.
 */
public final class AutopilotPlanner {

    public enum StepStatus {
        PENDING,
        RUNNING,
        DONE,
        FAILED,
        WAITING_APPROVAL,
        PAUSED,
        CANCELLED
    }

    public static final class TaskStep {
        public final int index;
        public final String command;
        public final boolean needsConfirmation;
        public volatile StepStatus status;
        public volatile String detail;

        public TaskStep(int index, String command, boolean needsConfirmation) {
            this.index = index;
            this.command = command;
            this.needsConfirmation = needsConfirmation;
            this.status = StepStatus.PENDING;
            this.detail = "";
        }
    }

    private static final Pattern SPLIT_PATTERN = Pattern.compile(
            "\\s*(?:,|\\band then\\b|\\bthen\\b|\\band\\b|\\baur\\b|\\bphir\\b|\\buske baad\\b|और|फिर|उसके बाद)\\s*",
            Pattern.CASE_INSENSITIVE
    );

    private AutopilotPlanner() {
    }

    /** Splits a compound voice command into clean sequential steps. */
    public static List<TaskStep> plan(String rawCommand) {
        List<TaskStep> steps = new ArrayList<>();
        if (rawCommand == null || rawCommand.trim().isEmpty()) {
            return steps;
        }
        String trimmed = rawCommand.trim();
        // Keep simple "open youtube and search java" intact as a single smart command if only 2 parts?
        // Actually splitting cleanly lets Autopilot track each step visually in the timeline!
        String[] parts = SPLIT_PATTERN.split(trimmed);
        int idx = 1;
        for (String p : parts) {
            String step = p.trim();
            if (step.isEmpty()) {
                continue;
            }
            steps.add(new TaskStep(idx++, step, requiresConfirmation(step)));
        }
        if (steps.isEmpty()) {
            steps.add(new TaskStep(1, trimmed, requiresConfirmation(trimmed)));
        }
        return steps;
    }

    /** Flags sensitive or potentially destructive commands requiring explicit approval. */
    public static boolean requiresConfirmation(String cmd) {
        if (cmd == null) {
            return false;
        }
        String t = cmd.toLowerCase(Locale.ROOT);
        return containsAny(t,
                "call ", "phone lagao", "phone karo", "कॉल",
                "send message", "message bhejo", "sms ", "whatsapp message",
                "delete", "remove file", "factory reset", "format",
                "buy ", "purchase", "order ", "pay ", "send money", "transfer ",
                "upi ", "paise bhejo", "खरीद", "पैसे भेज", "डिलीट");
    }

    /** Returns true if a command is safe to execute while the phone is locked (no unlock bypass). */
    public static boolean isSafeWhenLocked(String cmd) {
        if (cmd == null) {
            return false;
        }
        String t = cmd.toLowerCase(Locale.ROOT);
        return containsAny(t,
                "time", "samay", "kitne baje", "टाइम", "समय",
                "date", "tarikh", "तारीख",
                "battery", "बैटरी",
                "torch", "flashlight", "टॉर्च", "फ्लैशलाइट",
                "volume", "awaaz", "वॉल्यूम", "आवाज",
                "stop", "chup", "चुप", "repeat", "dobara", "दोबारा",
                "stop listening", "listening band", "band ho jao");
    }

    private static boolean containsAny(String t, String... keys) {
        for (String k : keys) {
            if (t.contains(k)) {
                return true;
            }
        }
        return false;
    }
}
