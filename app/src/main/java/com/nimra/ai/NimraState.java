package com.nimra.ai;

import android.os.Handler;
import android.os.Looper;

import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.AssistantState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Shared live state so Service, Pilot Mode, and Dashboard stay synchronized. */
public final class NimraState {

    public interface Listener {
        void onStateChanged();
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final CopyOnWriteArrayList<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static volatile AssistantState state = AssistantState.IDLE;
    private static volatile boolean serviceRunning = false;
    private static volatile String lastUser = "";
    private static volatile String lastReply = "";
    private static volatile String activeEngine = "Local-first • Ready";
    private static volatile float level = 0f;
    private static volatile boolean paused = false;
    private static volatile int themeVersion = 0;
    private static volatile List<AutopilotPlanner.TaskStep> currentSteps = Collections.emptyList();

    private NimraState() {
    }

    public static void addListener(Listener l) {
        LISTENERS.addIfAbsent(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private static void fire() {
        MAIN.post(() -> {
            for (Listener l : LISTENERS) {
                l.onStateChanged();
            }
        });
    }

    public static AssistantState getState() {
        return state;
    }

    public static void setState(AssistantState s) {
        state = s;
        fire();
    }

    public static boolean isServiceRunning() {
        return serviceRunning;
    }

    public static void setServiceRunning(boolean running) {
        serviceRunning = running;
        fire();
    }

    public static String getLastUser() {
        return lastUser;
    }

    public static void setUser(String text) {
        lastUser = text == null ? "" : text;
        lastReply = "";
        fire();
    }

    public static String getLastReply() {
        return lastReply;
    }

    public static void setReply(String text) {
        lastReply = text == null ? "" : text;
        fire();
    }

    public static String getActiveEngine() {
        return activeEngine;
    }

    public static void setActiveEngine(String engine) {
        activeEngine = engine == null ? "" : engine;
        fire();
    }

    public static float getLevel() {
        return level;
    }

    public static void setLevel(float l) {
        level = l;
    }

    public static boolean isPaused() {
        return paused;
    }

    public static void setPaused(boolean p) {
        paused = p;
        fire();
    }

    public static List<AutopilotPlanner.TaskStep> getCurrentSteps() {
        return currentSteps;
    }

    public static void setCurrentSteps(List<AutopilotPlanner.TaskStep> steps) {
        currentSteps = steps == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(steps));
        fire();
    }

    public static int getThemeVersion() {
        return themeVersion;
    }

    public static void notifyThemeChanged() {
        themeVersion++;
        fire();
    }
}
