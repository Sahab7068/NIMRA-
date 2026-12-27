package com.nimra.ai;

import android.Manifest;
import android.app.KeyguardManager;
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
import android.provider.AlarmClock;
import android.provider.ContactsContract;
import android.provider.Settings;

import androidx.core.content.ContextCompat;

import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.ThemePreset;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fast on-device Pilot Mode command router.
 * - Supports Hindi, English, and Hinglish commands.
 * - Respects Android lock screen (never bypasses PIN/pattern/biometrics).
 * - Sensitive actions (calls, messages, purchases, deletes) return an approval prompt.
 * - Anything not matched locally passes through to SmartAiRouter (Local-first -> Cloud with consent).
 */
public final class CommandRouter {

    public static final class Outcome {
        public final boolean handled;
        public final String reply;
        public final boolean stopService;
        public final boolean needsUnlock;
        public final boolean needsAccessibility;
        public final boolean repeatLast;
        public final boolean cancelTask;
        public final boolean pauseTask;
        public final boolean resumeTask;
        public final Runnable approvalAction;

        private Outcome(
                boolean handled,
                String reply,
                boolean stopService,
                boolean needsUnlock,
                boolean needsAccessibility,
                boolean repeatLast,
                boolean cancelTask,
                boolean pauseTask,
                boolean resumeTask,
                Runnable approvalAction
        ) {
            this.handled = handled;
            this.reply = reply;
            this.stopService = stopService;
            this.needsUnlock = needsUnlock;
            this.needsAccessibility = needsAccessibility;
            this.repeatLast = repeatLast;
            this.cancelTask = cancelTask;
            this.pauseTask = pauseTask;
            this.resumeTask = resumeTask;
            this.approvalAction = approvalAction;
        }

        static Outcome say(String reply) {
            return new Outcome(true, reply, false, false, false, false, false, false, false, null);
        }

        static Outcome stop(String reply) {
            return new Outcome(true, reply, true, false, false, false, false, false, false, null);
        }

        static Outcome ask(String prompt, Runnable action) {
            return new Outcome(true, prompt, false, false, false, false, false, false, false, action);
        }

        static Outcome unlockNeeded(String prompt) {
            return new Outcome(true, prompt, false, true, false, false, false, false, false, null);
        }

        static Outcome noAccess() {
            return new Outcome(true, NO_ACCESS, false, false, true, false, false, false, false, null);
        }

        static final Outcome REPEAT = new Outcome(true, "", false, false, false, true, false, false, false, null);
        static final Outcome CANCEL = new Outcome(true, "Theek hai, task cancel kar diya.", false, false, false, false, true, false, false, null);
        static final Outcome PAUSE = new Outcome(true, "Task pause kar diya. Resume bolkar aage badhao.", false, false, false, false, false, true, false, null);
        static final Outcome RESUME = new Outcome(true, "Task resume kar rahi hoon.", false, false, false, false, false, false, true, null);
        static final Outcome PASS = new Outcome(false, "", false, false, false, false, false, false, false, null);
    }

    private static final Set<String> OPEN_FILLER = new HashSet<>(Arrays.asList(
            "open", "kholo", "khol", "do", "karo", "kar", "launch", "start", "app", "ko",
            "chalu", "please", "the", "my", "ओपन", "खोलो", "खोल", "दो", "करो", "ऐप", "को"));

    private static final Set<String> YT_FILLER = new HashSet<>(Arrays.asList(
            "open", "youtube", "and", "play", "search", "for", "chalao", "chala", "karo", "kholo", "khol",
            "do", "par", "pe", "on", "me", "mein", "ko", "kar", "please", "यूट्यूब", "खोलो", "चलाओ"));

    private static final String NO_ACCESS =
            "Accessibility service chalu nahi hai. Setup mein jakar NIMRA ko allow karein.";

    private CommandRouter() {
    }

    public static String normalizeCommand(String raw) {
        if (raw == null) {
            return "";
        }
        String t = raw.toLowerCase(Locale.ROOT).trim().replaceAll("\\s+", " ");
        t = t.replace("you tube", "youtube")
                .replace("whats app", "whatsapp")
                .replace("what's app", "whatsapp")
                .replace("wi fi", "wifi")
                .replace("wi-fi", "wifi")
                .replace("flash light", "flashlight")
                .replace("blue tooth", "bluetooth")
                .replace("face book", "facebook")
                .replace("insta gram", "instagram")
                .replace("tele gram", "telegram")
                .replace("play store", "playstore")
                .replace("g mail", "gmail")
                .replace("cal culator", "calculator")
                .replace("hot spot", "hotspot");
        return t;
    }

    public static ThemePreset.LookMode detectLookMode(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        if (any(normalized, "humanoid mode", "humanoid look", "hologram mode", "hologram look",
                "human mode", "ह्यूमनॉइड", "होलोग्राम")
                || word(normalized, "humanoid")) {
            return ThemePreset.LookMode.HUMANOID;
        }
        if (any(normalized, "web orb", "web mode", "web look", "network orb", "वेब ऑर्ब")) {
            return ThemePreset.LookMode.WEB_ORB;
        }
        if (any(normalized, "neural orb", "neural mode", "orb mode", "particle orb", "न्यूरल ऑर्ब", "ऑर्ब मोड")) {
            return ThemePreset.LookMode.NEURAL_ORB;
        }
        return null;
    }

    public static ThemePreset.AccentColor detectAccentColor(String normalized) {
        if (normalized == null || normalized.isEmpty()) {
            return null;
        }
        if (any(normalized, "color", "colour", "theme", "rang", "रंग", "mode",
                "crimson", "reactor blue", "arc cyan", "neon rose", "solar gold", "cyber emerald", "holo violet")) {
            if (any(normalized, "crimson", "red", "laal", "lal", "लाल")) {
                return ThemePreset.AccentColor.CRIMSON;
            }
            if (any(normalized, "cyan", "aqua", "teal", "सियान")) {
                return ThemePreset.AccentColor.ARC_CYAN;
            }
            if (any(normalized, "blue", "neela", "nila", "नीला")) {
                return ThemePreset.AccentColor.REACTOR_BLUE;
            }
            if (any(normalized, "rose", "pink", "gulabi", "गुलाबी")) {
                return ThemePreset.AccentColor.NEON_ROSE;
            }
            if (any(normalized, "gold", "yellow", "amber", "peela", "pila", "पीला")) {
                return ThemePreset.AccentColor.SOLAR_GOLD;
            }
            if (any(normalized, "emerald", "green", "hara", "हरा")) {
                return ThemePreset.AccentColor.CYBER_EMERALD;
            }
            if (any(normalized, "violet", "purple", "baingani", "बैंगनी")) {
                return ThemePreset.AccentColor.HOLO_VIOLET;
            }
        }
        return null;
    }

    public static Outcome route(Context c, String raw) {
        String t = normalizeCommand(raw);
        if (t.isEmpty()) {
            return Outcome.PASS;
        }
        int words = t.split("\\s+").length;

        // ---- Control commands (always allowed) ----
        if (any(t, "stop listening", "listening band", "band ho jao", "sunna band", "good night",
                "goodbye", "बंद हो जाओ", "सुनना बंद")) {
            return Outcome.stop("Theek hai, main band ho rahi hoon. Phir milte hain.");
        }
        if (words <= 2 && any(t, "stop", "chup", "quiet", "चुप", "stop speaking")) {
            return Outcome.say("");
        }
        if (any(t, "repeat", "dobara bolo", "phir se bolo", "दोबारा बोलो", "फिर से बोलो")) {
            return Outcome.REPEAT;
        }
        if (any(t, "cancel task", "task cancel", "task band karo")) {
            return Outcome.CANCEL;
        }
        if (any(t, "pause task", "task pause", "ruk jao")) {
            return Outcome.PAUSE;
        }
        if (any(t, "resume task", "task resume", "aage badho")) {
            return Outcome.RESUME;
        }

        // ---- Live look & theme voice switching ----
        ThemePreset.LookMode look = detectLookMode(t);
        if (look != null) {
            Prefs.setLookMode(c, look.key);
            NimraState.notifyThemeChanged();
            return Outcome.say(look.title + " mode activate kar diya.");
        }
        ThemePreset.AccentColor accent = detectAccentColor(t);
        if (accent != null && words <= 5) {
            Prefs.setAccentColor(c, accent.key);
            NimraState.notifyThemeChanged();
            return Outcome.say("Theme colour " + accent.label + " set kar diya.");
        }

        // ---- Lock-screen awareness (NEVER bypass Android PIN/pattern/biometric) ----
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        if (km != null && km.isKeyguardLocked() && Prefs.lockScreenSafeOnly(c)
                && !AutopilotPlanner.isSafeWhenLocked(t)) {
            return Outcome.unlockNeeded(
                    "Phone abhi locked hai. Security ke liye pehle apna PIN, pattern ya fingerprint se unlock karein; phir main ye kaam kar dungi.");
        }

        // ---- Safe hardware/info commands ----
        if (any(t, "torch", "flashlight", "batti", "flash on", "flash off", "light on", "light off",
                "टॉर्च", "फ्लैशलाइट", "बत्ती")) {
            boolean off = any(t, "off", "band", "bujha", "bujhao", "बंद", "बुझा");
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

        // ---- Check if Pilot Mode is enabled for device control ----
        if (!Prefs.pilotEnabled(c)) {
            return Outcome.PASS;
        }

        // ---- Destructive / financial safety gate ----
        if (any(t, "delete important", "send money", "transfer money", "pay ", "buy ", "purchase ", "upi ")) {
            return Outcome.ask("Ye sensitive action hai. Security ke liye confirm karein — main bina aapki permission ke payment ya delete nahi karungi.", () -> {
            });
        }

        // ---- Brightness ----
        if (any(t, "brightness", "roshni", "ब्राइटनेस")) {
            if (Settings.System.canWrite(c)) {
                try {
                    int cur = Settings.System.getInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
                    int next = any(t, "down", "kam", "decrease", "low", "कम")
                            ? Math.max(20, cur - 60) : Math.min(255, cur + 60);
                    Settings.System.putInt(c.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, next);
                    return Outcome.say("Brightness adjust kar di.");
                } catch (Exception ignored) {
                    // fall through to display settings
                }
            }
            return launchSettings(c, Settings.ACTION_DISPLAY_SETTINGS,
                    "Brightness badalne ke liye Display settings khol di.");
        }

        // ---- Alarm ----
        if (any(t, "alarm", "अलार्म")) {
            return setAlarm(c, t);
        }

        // ---- Settings ----
        if (any(t, "wifi", "wi-fi", "वाईफाई")) {
            return launchSettings(c, Settings.ACTION_WIFI_SETTINGS, "Wi-Fi settings khol di.");
        }
        if (any(t, "bluetooth", "ब्लूटूथ")) {
            return launchSettings(c, Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth settings khol di.");
        }
        if (any(t, "open settings", "my settings", "settings kholo", "सेटिंग्स खोलो")) {
            return launchSettings(c, Settings.ACTION_SETTINGS, "Settings khol di.");
        }

        // ---- Read Notifications (explicit Notification Access required) ----
        if (any(t, "read notification", "read my notification", "notification padho", "नोटिफिकेशन पढ़ो")) {
            NimraNotificationListener nl = NimraNotificationListener.get();
            if (nl == null) {
                return Outcome.say("Notification Access abhi off hai. Settings -> Notifications mein permission allow karein.");
            }
            List<String> list = nl.getRecentSummaries(4);
            if (list.isEmpty()) {
                return Outcome.say("Abhi koi naya notification nahi hai.");
            }
            StringBuilder sb = new StringBuilder("Recent notifications: ");
            for (String item : list) {
                sb.append(item).append(". ");
            }
            return Outcome.say(sb.toString().trim());
        }

        // ---- Screen Control (Accessibility) ----
        if (any(t, "read this screen", "read screen", "screen padho", "स्क्रीन पढ़ो")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            String screenText = s.readScreenText(380);
            return Outcome.say(screenText.isEmpty()
                    ? "Is screen par readable text nahi mila."
                    : "Screen par likha hai: " + screenText);
        }
        if (any(t, "lock my phone", "lock phone", "lock screen", "phone lock", "screen lock", "फोन लॉक")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            return Outcome.say(s.lockScreen() ? "Phone lock kar diya." : "Is Android version par lock action supported nahi hai.");
        }
        if (any(t, "close the current screen", "close screen", "peeche jao", "wapas jao", "पीछे जाओ", "वापस जाओ")
                || (words <= 3 && word(t, "back"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.back();
            return Outcome.say("");
        }
        if (words <= 3 && (word(t, "home") || any(t, "होम")) || any(t, "home screen")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.home();
            return Outcome.say("");
        }
        if (any(t, "recent apps", "recents", "recent app", "रिसेंट")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.recents();
            return Outcome.say("");
        }
        if (words <= 4 && any(t, "notification", "नोटिफिकेशन")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.notifications();
            return Outcome.say("");
        }
        if (any(t, "first result", "pehla result", "play first", "पहला रिजल्ट")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            return Outcome.say(s.clickFirstSearchResult()
                    ? "Pehla result open kar rahi hoon."
                    : "Pehla result tap nahi ho paaya. Screen par directly tap karein.");
        }
        boolean scrollWord = any(t, "scroll", "स्क्रॉल");
        boolean shortHindi = words <= 2;
        if ((scrollWord && (word(t, "down") || any(t, "neeche", "नीचे")))
                || (shortHindi && any(t, "neeche", "नीचे"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.scroll(true);
            return Outcome.say("");
        }
        if ((scrollWord && (word(t, "up") || any(t, "upar", "ऊपर")))
                || (shortHindi && any(t, "upar", "ऊपर"))) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            s.scroll(false);
            return Outcome.say("");
        }

        String clickTarget = clickTarget(t);
        if (clickTarget != null) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            return Outcome.say(s.clickByText(clickTarget) ? "" : clickTarget + " screen par nahi mila.");
        }

        String typeText = prefixed(raw, "type ", "likho ", "लिखो ");
        if (typeText != null && !typeText.isEmpty() && !t.startsWith("type of")) {
            NimraAccessibilityService s = NimraAccessibilityService.get();
            if (s == null) {
                return Outcome.noAccess();
            }
            return Outcome.say(s.typeText(typeText) ? "" : "Typing ke liye koi text box select nahi hai.");
        }

        // ---- Send Message (requires explicit approval) ----
        if (any(t, "send a message to", "send message to", "message bhejo")) {
            return messageOutcome(c, t);
        }

        // ---- Call (requires explicit approval) ----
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
            return Outcome.say("YouTube par " + q + " search kar rahi hoon.");
        }

        // ---- Web / Google search intent ----
        String searchQ = prefixed(raw, "search for ", "search ", "google ");
        if (searchQ != null && !searchQ.isEmpty()) {
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=" + Uri.encode(searchQ)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                c.startActivity(i);
                return Outcome.say(searchQ + " search kar rahi hoon.");
            } catch (Exception e) {
                return Outcome.say("Browser nahi khul paaya.");
            }
        }

        // ---- Open app ----
        if (any(t, "open ", "kholo", "khol do", "khol ", "launch ", "chalu karo", "ओपन", "खोलो", "खोल", "चालू")) {
            String name = removeWords(t, OPEN_FILLER);
            if (name.isEmpty()) {
                return Outcome.say("Kaunsa app kholun?");
            }
            return openApp(c, name);
        }

        return Outcome.PASS;
    }

    // ------------------------------------------------------------------

    private static Outcome setAlarm(Context c, String t) {
        Matcher m = Pattern.compile("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|baje|बजे)?", Pattern.CASE_INSENSITIVE).matcher(t);
        if (!m.find()) {
            return Outcome.say("Alarm kitne baje ka lagana hai? Jaise: Set an alarm for 7 AM.");
        }
        int hour = Integer.parseInt(m.group(1));
        int min = m.group(2) != null ? Integer.parseInt(m.group(2)) : 0;
        String ampm = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT);
        if (ampm.equals("pm") && hour < 12) {
            hour += 12;
        } else if (ampm.equals("am") && hour == 12) {
            hour = 0;
        }
        hour = Math.max(0, Math.min(23, hour));
        min = Math.max(0, Math.min(59, min));
        Intent i = new Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, min)
                .putExtra(AlarmClock.EXTRA_MESSAGE, "NIMRA Alarm")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(i);
            return Outcome.say(String.format(Locale.US, "Alarm %02d:%02d ke liye open kar diya.", hour, min));
        } catch (Exception e) {
            return Outcome.say("Is phone mein Clock alarm intent supported nahi mila.");
        }
    }

    private static Outcome messageOutcome(final Context c, String t) {
        String contact = t.replaceAll("(?i)(send a message to|send message to|message bhejo|ko|please)", " ")
                .replaceAll("\\s+", " ").trim();
        if (contact.isEmpty()) {
            return Outcome.say("Kisko message bhejna hai?");
        }
        String number = findNumber(c, contact);
        final String target = number != null ? number : "";
        Runnable action = () -> {
            Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(target)));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        };
        if (number == null) {
            return Outcome.ask(contact + " ka number nahi mila. Blank SMS app kholun? Haan ya na bolo.", action);
        }
        return Outcome.ask(contact + " ko message app kholun? Haan ya na bolo.", action);
    }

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
                        : "Contacts ki permission chahiye. Setup se allow karein.");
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
            return Outcome.say(name + " naam ka app installed nahi mila.");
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
        Matcher m = Pattern
                .compile("^(.+?)\\s+(par|pe|पर)\\s+(click|tap|dabao|क्लिक|दबाओ).*$").matcher(t);
        if (m.matches()) {
            return m.group(1).trim();
        }
        return null;
    }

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
