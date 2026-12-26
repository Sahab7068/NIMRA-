package com.nimra.ai.memory;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Local-first user-controlled Memory System:
 * - Searchable conversation history
 * - Editable user facts / preferences
 * - Autopilot task execution history
 * - Export JSON / delete individual entries / clear all
 */
public final class MemoryStore {

    public static final class ChatEntry {
        public final String id;
        public final long timeMs;
        public final String userText;
        public final String replyText;
        public final String engine;

        public ChatEntry(String id, long timeMs, String userText, String replyText, String engine) {
            this.id = id;
            this.timeMs = timeMs;
            this.userText = userText;
            this.replyText = replyText;
            this.engine = engine;
        }
    }

    public static final class MemoryNote {
        public final String id;
        public final String text;
        public final long updatedMs;

        public MemoryNote(String id, String text, long updatedMs) {
            this.id = id;
            this.text = text;
            this.updatedMs = updatedMs;
        }
    }

    public static final class TaskRecord {
        public final String id;
        public final long timeMs;
        public final String command;
        public final String summary;
        public final boolean ok;

        public TaskRecord(String id, long timeMs, String command, String summary, boolean ok) {
            this.id = id;
            this.timeMs = timeMs;
            this.command = command;
            this.summary = summary;
            this.ok = ok;
        }
    }

    private static final String PREF = "nimra_memory";
    private static final String K_CHATS = "chats";
    private static final String K_NOTES = "notes";
    private static final String K_TASKS = "tasks";
    private static final int MAX_CHATS = 120;
    private static final int MAX_TASKS = 60;

    private MemoryStore() {
    }

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    public static synchronized void addChat(Context c, String user, String reply, String engine) {
        if (!PrefsCheck.autoSave(c)) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_CHATS, "[]"));
            JSONObject obj = new JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("t", System.currentTimeMillis())
                    .put("u", user == null ? "" : user)
                    .put("r", reply == null ? "" : reply)
                    .put("e", engine == null ? "" : engine);
            JSONArray next = new JSONArray();
            next.put(obj);
            for (int i = 0; i < arr.length() && next.length() < MAX_CHATS; i++) {
                next.put(arr.get(i));
            }
            sp(c).edit().putString(K_CHATS, next.toString()).apply();
        } catch (Exception ignored) {
            // ignore storage errors
        }
    }

    public static synchronized List<ChatEntry> getChats(Context c, String query) {
        List<ChatEntry> out = new ArrayList<>();
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_CHATS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                String u = o.optString("u", "");
                String r = o.optString("r", "");
                String e = o.optString("e", "");
                if (!q.isEmpty() && !u.toLowerCase(Locale.ROOT).contains(q)
                        && !r.toLowerCase(Locale.ROOT).contains(q)) {
                    continue;
                }
                out.add(new ChatEntry(o.optString("id"), o.optLong("t"), u, r, e));
            }
        } catch (Exception ignored) {
            // return empty
        }
        return out;
    }

    public static synchronized void deleteChat(Context c, String id) {
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_CHATS, "[]"));
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.optString("id").equals(id)) {
                    next.put(o);
                }
            }
            sp(c).edit().putString(K_CHATS, next.toString()).apply();
        } catch (Exception ignored) {
            // ignore
        }
    }

    public static synchronized void addOrUpdateNote(Context c, String existingId, String text) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) {
            return;
        }
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_NOTES, "[]"));
            JSONArray next = new JSONArray();
            boolean updated = false;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (existingId != null && o.optString("id").equals(existingId)) {
                    next.put(new JSONObject()
                            .put("id", existingId)
                            .put("text", clean)
                            .put("t", System.currentTimeMillis()));
                    updated = true;
                } else {
                    next.put(o);
                }
            }
            if (!updated) {
                next.put(new JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("text", clean)
                        .put("t", System.currentTimeMillis()));
            }
            sp(c).edit().putString(K_NOTES, next.toString()).apply();
        } catch (Exception ignored) {
            // ignore
        }
    }

    public static synchronized List<MemoryNote> getNotes(Context c) {
        List<MemoryNote> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_NOTES, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new MemoryNote(o.optString("id"), o.optString("text"), o.optLong("t")));
            }
        } catch (Exception ignored) {
            // empty
        }
        return out;
    }

    public static synchronized void deleteNote(Context c, String id) {
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_NOTES, "[]"));
            JSONArray next = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (!o.optString("id").equals(id)) {
                    next.put(o);
                }
            }
            sp(c).edit().putString(K_NOTES, next.toString()).apply();
        } catch (Exception ignored) {
            // ignore
        }
    }

    public static synchronized void addTask(Context c, String command, String summary, boolean ok) {
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_TASKS, "[]"));
            JSONArray next = new JSONArray();
            next.put(new JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("t", System.currentTimeMillis())
                    .put("cmd", command == null ? "" : command)
                    .put("sum", summary == null ? "" : summary)
                    .put("ok", ok));
            for (int i = 0; i < arr.length() && next.length() < MAX_TASKS; i++) {
                next.put(arr.get(i));
            }
            sp(c).edit().putString(K_TASKS, next.toString()).apply();
        } catch (Exception ignored) {
            // ignore
        }
    }

    public static synchronized List<TaskRecord> getTasks(Context c) {
        List<TaskRecord> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString(K_TASKS, "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                out.add(new TaskRecord(
                        o.optString("id"), o.optLong("t"),
                        o.optString("cmd"), o.optString("sum"), o.optBoolean("ok")));
            }
        } catch (Exception ignored) {
            // empty
        }
        return out;
    }

    public static synchronized void clearAll(Context c) {
        sp(c).edit().clear().apply();
    }

    public static synchronized String exportJson(Context c) {
        try {
            JSONObject root = new JSONObject()
                    .put("exportedAt", new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(new Date()))
                    .put("note", "NIMRA AI local data export. API keys are intentionally excluded.")
                    .put("chats", new JSONArray(sp(c).getString(K_CHATS, "[]")))
                    .put("memories", new JSONArray(sp(c).getString(K_NOTES, "[]")))
                    .put("tasks", new JSONArray(sp(c).getString(K_TASKS, "[]")));
            return root.toString(2);
        } catch (Exception e) {
            return "{}";
        }
    }

    private static final class PrefsCheck {
        static boolean autoSave(Context c) {
            return com.nimra.ai.Prefs.autoSaveMemory(c);
        }
    }
}
