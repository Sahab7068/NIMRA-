package com.nimra.ai;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.provider.ContactsContract;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Fast on-device commands. Anything not matched here goes to Gemini.
 * Sensitive actions (calls) are returned with an approval prompt instead of running.
 */
public final class CommandRouter {

    public static final class Outcome {
        public final boolean handled;
        public final String reply;
        public final boolean stopService;
        public final Runnable approvalAction;

        private Outcome(boolean handled, String reply, boolean stopService, Runnable approvalAction) {
            this.handled = handled;
            this.reply = reply;
            this.stopService = stopService;
            this.approvalAction = approvalAction;
        }

        static Outcome say(String reply) {
            return new Outcome(true, reply, false, null);
        }

        static Outcome stop(String reply) {
            return new Outcome(true, reply, true, null);
        }

        static Outcome ask(String prompt, Runnable action) {
            return new Outcome(true, prompt, false, action);
        }

        static final Outcome PASS = new Outcome(false, "", false, null);
    }

    private static final Set<String> OPEN_FILLER = new HashSet<>(Arrays.asList(
            "open", "kholo", "khol", "do", "karo", "kar", "launch", "start", "app", "ko",
            "chalu", "please", "the", "my", "ओपन", "खोलो", "खोल", "दो", "करो", "ऐप", "को"));

    private static final Set<String> YT_FILLER = new HashSet<>(Arrays.asList(
            "open", "youtube", "and", "play", "search", "chalao", "chala", "karo", "kholo", "khol",
            "do", "par", "pe", "on", "me", "mein", "ko", "kar", "please", "यूट्यूब", "खोलो", "चलाओ"));

    private static final String NO_ACCESS =
            "Accessibility service chalu nahi hai. App mein Setup dabakar usse on karo.";

    private CommandRouter() {
    }

    public static Outcome route(Context c, String raw) {
        String t = raw.toLowerCase(Locale.ROOT).trim();
        int words = t.split("\\s+").length;

        if (any(t, "stop listening", "listening band", "band ho jao", "sunna band", "good night",
                "goodbye", "बंद हो जाओ", "सुनना बंद")) {
            return Outcome.stop("Theek hai, main band ho rahi hoon. Phir milte hain.");
        }
        if (words <= 2 && any(t, "stop", "chup", "चुप")) {
            return Outcome.say("");
        }

        if (any(t, "torch", "flashlight", "टॉर्च", "फ्लैशलाइट")) {
            boolean off = any(t, " off", "band", "bujha", "बंद", "बुझा");
            return Outcome.say(torch(c, !off));
        }

        if (any(t, "volume", "वॉल्यूम", "awaaz", "आवाज")) {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            if (any(t, "mute", "silent", "म्यूट")) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE,
                        AudioManager.FLAG_SHOW_UI);
                return Outcome.say("Volume mute kar diya.");
            }
            if (any(t, "up", "badha", "zyada", "jyada", "increase", "high", "बढ़ा", "ज्यादा")) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE,
                        AudioManager.FLAG_SHOW_UI);
                return Outcome.say("Volume badha diya.");
            }
            if (any(t, "down", "kam", "ghata", "decrease", "low", "कम", "घटा")) {
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER,
                        AudioManager.FLAG_SHOW_UI);
                return Outcome.say("Volume kam kar diya.");
            }
        }

        if (words <= 6 && any(t, "battery", "बैटरी")) {
            BatteryManager bm = (BatteryManager) c.getSystemService(Context.BATTERY_SERVICE);
            int pct = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
            return Outcome.say("Battery " + pct + " percent hai.");
        }

        if (words <= 6 && (word(t, "time") || any(t, "samay", "kitne baje", "टाइम", "समय", "कितने बजे"))) {
            String now = new SimpleDateFormat("h:mm a", Locale.ENGLISH).format(new Date());
            return Outcome.say("Abhi " + now + " ho rahe hain.");
        }
        if (words <= 6 && (word(t, "date") || any(t, "tarikh", "तारीख", "kaun sa din"))) {
            String d = new SimpleDateFormat("EEEE, d MMMM yyyy", new Locale("en", "IN")).format(new Date());
            return Outcome.say("Aaj " + d + " hai.");
        }

        if (any(t, "wifi", "wi-fi", "वाईफाई")) {
            return launchSettings(c, Settings.ACTION_WIFI_SETTINGS, "Wi-Fi settings khol di.");
        }
        if (any(t, "bluetooth", "ब्लूटूथ")) {
            return launchSettings(c, Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings khol di.");
        }

        // ---- Screen control (Accessibility) ----
        if (any(t, "peeche jao", "wapas jao", "पीछे जाओ", "वापस जाओ") || (words <= 3 && word(t, "back"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.back();
            return Outcome.say("");
        }
        if (words <= 3 && (word(t, "home") || any(t, "होम"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.home();
            return Outcome.say("");
        }
        if (any(t, "recent apps", "recents", "recent app", "रिसेंट")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.recents();
            return Outcome.say("");
        }
        if (words <= 4 && any(t, "notification", "नोटिफिकेशन")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.notifications();
            return Outcome.say("");
        }
        boolean scrollWord = any(t, "scroll", "स्क्रॉल");
        boolean shortHindi = words <= 2;
        if ((scrollWord && (word(t, "down") || any(t, "neeche", "नीचे")))
                || (shortHindi && any(t, "neeche", "नीचे"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.scroll(true);
            return Outcome.say("");
        }
        if ((scrollWord && (word(t, "up") || any(t, "upar", "ऊपर")))
                || (shortHindi && any(t, "upar", "ऊपर"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            s.scroll(false);
            return Outcome.say("");
        }

        String clickTarget = clickTarget(t);
        if (clickTarget != null) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            return Outcome.say(s.clickByText(clickTarget) ? "" : clickTarget + " screen par nahi mila.");
        }

        String typeText = prefixed(raw, "type ", "likho ", "लिखो ");
        if (typeText != null && !typeText.isEmpty() && !t.startsWith("type of")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.say(NO_ACCESS);
            }
            return Outcome.say(s.typeText(typeText) ? "" : "Typing ke liye koi text box select nahi hai.");
        }

        // ---- Call (needs approval) ----
        if (word(t, "call") || any(t, "कॉल", "फोन लगा", "phone lagao", "phone karo")) {
            return callOutcome(c, t);
        }

        // ---- YouTube ----
        if (any(t, "youtube", "यूट्यूब")) {
            String q = removeWords(t, YT_FILLER);
            if (q.isEmpty()) {
                return openApp(c, "youtube");
            }
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                c.startActivity(i);
            } catch (Exception e) {
                return Outcome.say("YouTube nahi khul paaya.");
            }
            return Outcome.say("YouTube par " + q + " khol rahi hoon.");
        }

        // ---- Open app ----
        if (any(t, "open ", "kholo", "khol do", "khol ", "launch ", "ओपन", "खोलो", "खोल")) {
            String name = removeWords(t, OPEN_FILLER);
            if (name.isEmpty()) {
                return Outcome.say("Kaunsa app kholun?");
            }
            return openApp(c, name);
        }

        return Outcome.PASS;
    }

    // ------------------------------------------------------------------

    private static Outcome callOutcome(final Context c, String t) {
        String name = t.replaceAll("(?i)\\b(call|phone|karo|kar|do|ko|lagao|dial|please)\\b", " ")
                .replace("कॉल", " ").replace("फोन", " ").replace("लगा", " ")
                .replaceAll("\\s+", " ").trim();
        if (name.isEmpty()) {
            return Outcome.say("Kisko call karun?");
        }
        String compact = name.replaceAll("[\\s-]", "");
        final String number;
        if (Pattern.matches("\\+?\\d{5,}", compact)) {
            number = compact;
        } else {
            number = findNumber(c, name);
            if (number == null) {
                boolean hasPerm = ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS)
                        == PackageManager.PERMISSION_GRANTED;
                return Outcome.say(hasPerm
                        ? name + " naam ka contact nahi mila."
                        : "Contacts ki permission chahiye. App mein Setup se de do.");
            }
        }
        final boolean canCall = ContextCompat.checkSelfPermission(c, Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED;
        Runnable action = () -> {
            Intent i = new Intent(canCall ? Intent.ACTION_CALL : Intent.ACTION_DIAL,
                    Uri.parse("tel:" + Uri.encode(number)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        };
        return Outcome.ask(name + " ko call karun? Haan ya na bolo.", action);
    }

    private static String findNumber(Context c, String name) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            return null;
        }
        Cursor cur = c.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                new String[]{"%" + name + "%"}, null);
        try {
            if (cur != null && cur.moveToFirst()) {
                return cur.getString(0);
            }
        } finally {
            if (cur != null) {
                cur.close();
            }
        }
        return null;
    }

    private static Outcome openApp(Context c, String name) {
        PackageManager pm = c.getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(main, 0);
        String n = alias(norm(name));
        ResolveInfo best = null;
        int bestScore = 0;
        for (ResolveInfo ri : list) {
            String label = norm(String.valueOf(ri.loadLabel(pm)));
            if (label.isEmpty()) {
                continue;
            }
            int score = 0;
            if (label.equals(n)) {
                score = 3;
            } else if (label.startsWith(n) || (n.startsWith(label) && label.length() > 2)) {
                score = 2;
            } else if (label.contains(n) || (n.contains(label) && label.length() > 3)) {
                score = 1;
            }
            if (score > bestScore) {
                bestScore = score;
                best = ri;
            }
        }
        if (best == null) {
            return Outcome.say(name + " naam ka app nahi mila.");
        }
        Intent li = pm.getLaunchIntentForPackage(best.activityInfo.packageName);
        if (li == null) {
            return Outcome.say(name + " nahi khul paaya.");
        }
        li.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(li);
        } catch (Exception e) {
            return Outcome.say(name + " nahi khul paaya.");
        }
        return Outcome.say(String.valueOf(best.loadLabel(pm)) + " khol rahi hoon.");
    }

    private static Outcome launchSettings(Context c, String action, String reply) {
        Intent i = new Intent(action);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return Outcome.say(reply);
        } catch (Exception e) {
            return Outcome.say("Settings nahi khul paayi.");
        }
    }

    private static String torch(Context c, boolean on) {
        try {
            CameraManager cm = (CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
            for (String id : cm.getCameraIdList()) {
                Boolean flash = cm.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                if (flash != null && flash) {
                    cm.setTorchMode(id, on);
                    return on ? "Torch on kar di." : "Torch band kar di.";
                }
            }
            return "Is phone mein flash nahi mila.";
        } catch (Exception e) {
            return "Torch control nahi ho paaya.";
        }
    }

    private static String clickTarget(String t) {
        String s = prefixed(t, "click on ", "click ", "tap on ", "tap ", "press ", "dabao ", "क्लिक ");
        if (s != null && !s.isEmpty()) {
            return s;
        }
        java.util.regex.Matcher m = Pattern
                .compile("^(.+?)\\s+(par|pe|पर)\\s+(click|tap|dabao|क्लिक|दबाओ).*$").matcher(t);
        if (m.matches()) {
            return m.group(1).trim();
        }
        return null;
    }

    /** Returns the text after one of the prefixes (case-insensitive), or null. */
    private static String prefixed(String raw, String... prefixes) {
        String lower = raw.toLowerCase(Locale.ROOT);
        for (String p : prefixes) {
            if (lower.startsWith(p)) {
                return raw.substring(p.length()).trim();
            }
        }
        return null;
    }

    private static String removeWords(String t, Set<String> filler) {
        StringBuilder sb = new StringBuilder();
        for (String w : t.split("\\s+")) {
            if (!filler.contains(w)) {
                if (sb.length() > 0) {
                    sb.append(' ');
                }
                sb.append(w);
            }
        }
        return sb.toString().trim();
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    private static String alias(String n) {
        switch (n) {
            case "यूट्यूब":
                return "youtube";
            case "व्हाट्सएप":
            case "वॉट्सऐप":
            case "व्हाट्सऐप":
                return "whatsapp";
            case "कैमरा":
                return "camera";
            case "सेटिंग":
            case "सेटिंग्स":
                return "settings";
            case "गैलरी":
                return "gallery";
            case "क्रोम":
                return "chrome";
            case "इंस्टाग्राम":
                return "instagram";
            case "फोन":
                return "phone";
            case "कैलकुलेटर":
                return "calculator";
            default:
                return n;
        }
    }

    private static boolean any(String t, String... keys) {
        for (String k : keys) {
            if (t.contains(k)) {
                return true;
            }
        }
        return false;
    }

    private static boolean word(String t, String w) {
        return Pattern.compile("(^|\\W)" + Pattern.quote(w) + "(\\W|$)").matcher(t).find();
    }
}
