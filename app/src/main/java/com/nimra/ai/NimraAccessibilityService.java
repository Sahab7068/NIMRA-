package com.nimra.ai;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.os.Build;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.List;

/**
 * Lets NIMRA perform authorized Pilot Mode actions (back/home/scroll/tap/type/read screen/lock)
 * strictly on explicit user voice commands. Does not secretly record or bypass Android security.
 */
public class NimraAccessibilityService extends AccessibilityService {

    private static volatile NimraAccessibilityService instance;

    public static NimraAccessibilityService get() {
        return instance;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public boolean onUnbind(android.content.Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // NIMRA only acts on explicit voice commands; it does not silently watch the screen.
    }

    @Override
    public void onInterrupt() {
    }

    public boolean back() {
        return performGlobalAction(GLOBAL_ACTION_BACK);
    }

    public boolean home() {
        return performGlobalAction(GLOBAL_ACTION_HOME);
    }

    public boolean recents() {
        return performGlobalAction(GLOBAL_ACTION_RECENTS);
    }

    public boolean notifications() {
        return performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS);
    }

    public boolean lockScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN);
        }
        return false;
    }

    /** down = true shows content further down the page. */
    public boolean scroll(boolean down) {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels / 2f;
        float from = dm.heightPixels * (down ? 0.70f : 0.30f);
        float to = dm.heightPixels * (down ? 0.30f : 0.70f);
        Path path = new Path();
        path.moveTo(x, from);
        path.lineTo(x, to);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, 300))
                .build();
        return dispatchGesture(gesture, null, null);
    }

    public boolean clickByText(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        List<AccessibilityNodeInfo> nodes = root.findAccessibilityNodeInfosByText(text);
        if (nodes == null) {
            return false;
        }
        for (AccessibilityNodeInfo n : nodes) {
            AccessibilityNodeInfo c = n;
            while (c != null && !c.isClickable()) {
                c = c.getParent();
            }
            if (c != null && c.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true;
            }
        }
        return false;
    }

    public boolean clickFirstSearchResult() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        return findAndClickFirstContent(root, 0);
    }

    private boolean findAndClickFirstContent(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 8) {
            return false;
        }
        CharSequence desc = node.getContentDescription();
        CharSequence txt = node.getText();
        if (node.isClickable() && depth >= 2) {
            String s = (desc != null ? desc.toString() : "") + " " + (txt != null ? txt.toString() : "");
            if (s.trim().length() > 18) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            }
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            if (findAndClickFirstContent(node.getChild(i), depth + 1)) {
                return true;
            }
        }
        return false;
    }

    public boolean typeText(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return false;
        }
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus == null) {
            return false;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        return focus.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
    }

    /** Reads visible accessible screen text on explicit user request only. */
    public String readScreenText(int maxChars) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        collectText(root, sb, maxChars, 0);
        return sb.toString().trim();
    }

    private void collectText(AccessibilityNodeInfo node, StringBuilder sb, int maxChars, int depth) {
        if (node == null || depth > 10 || sb.length() >= maxChars) {
            return;
        }
        CharSequence t = node.getText();
        if (t != null) {
            String s = t.toString().trim();
            if (!s.isEmpty()) {
                if (sb.length() > 0) {
                    sb.append(". ");
                }
                sb.append(s);
            }
        }
        for (int i = 0; i < node.getChildCount() && sb.length() < maxChars; i++) {
            collectText(node.getChild(i), sb, maxChars, depth + 1);
        }
    }
}
