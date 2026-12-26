package com.nimra.ai;

import android.os.Handler;
import android.os.Looper;

import com.nimra.ai.ui.AssistantState;

import java.util.concurrent.CopyOnWriteArrayList;

/** Shared state so the service can update the dashboard. */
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
    private static volatile float level = 0f;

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

    public static float getLevel() {
        return level;
    }

    public static void setLevel(float l) {
        level = l;
    }
}
