package com.nimra.ai;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.ArrayList;
import java.util.List;

/**
 * Opt-in NotificationListenerService so Pilot Mode can read recent notifications ONLY after
 * explicit user consent in Android Notification Access settings.
 */
public class NimraNotificationListener extends NotificationListenerService {

    private static volatile NimraNotificationListener instance;

    public static NimraNotificationListener get() {
        return instance;
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        instance = this;
    }

    @Override
    public void onListenerDisconnected() {
        instance = null;
        super.onListenerDisconnected();
    }

    public List<String> getRecentSummaries(int maxCount) {
        List<String> out = new ArrayList<>();
        StatusBarNotification[] active = getActiveNotifications();
        if (active == null) {
            return out;
        }
        for (StatusBarNotification sbn : active) {
            if (out.size() >= maxCount) {
                break;
            }
            if (getPackageName().equals(sbn.getPackageName())) {
                continue;
            }
            Notification n = sbn.getNotification();
            if (n == null || n.extras == null) {
                continue;
            }
            CharSequence title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
            String t = title == null ? "" : title.toString().trim();
            String b = text == null ? "" : text.toString().trim();
            if (!t.isEmpty() || !b.isEmpty()) {
                out.add(t + (b.isEmpty() ? "" : ": " + b));
            }
        }
        return out;
    }
}
