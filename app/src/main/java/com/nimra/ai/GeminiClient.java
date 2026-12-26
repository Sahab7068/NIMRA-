package com.nimra.ai;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Calls the official Gemini REST API. The key comes from Settings and is never logged. */
public final class GeminiClient {

    public static final class Reply {
        public final String text;
        public final boolean ok;

        Reply(String text, boolean ok) {
            this.text = text;
            this.ok = ok;
        }
    }

    private static final String SYSTEM =
            "Tum NIMRA ho, ek friendly female voice assistant. User jis bhasha mein bole "
                    + "(Hindi, English ya Hinglish) usi mein jawab do. Tumhara jawab bola jayega, "
                    + "isliye chhota rakho (1 se 3 vakya), bina markdown, bina emoji, bina bullet points. "
                    + "Agar phone ka koi kaam tum nahi kar sakti, seedha bata do.";

    private GeminiClient() {
    }

    /** history entries are {role, text} with role "user" or "model". */
    public static Reply ask(Context c, String userText, List<String[]> history) {
        String key = Prefs.apiKey(c);
        if (key.isEmpty()) {
            return new Reply("Gemini ki API key abhi set nahi hai. Settings mein key daaliye.", false);
        }
        HttpURLConnection conn = null;
        try {
            JSONObject body = new JSONObject();
            body.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", SYSTEM))));
            JSONArray contents = new JSONArray();
            for (String[] h : history) {
                contents.put(content(h[0], h[1]));
            }
            contents.put(content("user", userText));
            body.put("contents", contents);
            body.put("generationConfig", new JSONObject()
                    .put("maxOutputTokens", 400)
                    .put("temperature", 0.7));

            URL url = new URL("https://generativelanguage.googleapis.com/v1beta/models/"
                    + Prefs.model(c) + ":generateContent");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("x-goog-api-key", key);
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(20000);
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes(StandardCharsets.UTF_8));
            }

            int code = conn.getResponseCode();
            if (code == 429) {
                return new Reply("Gemini ki quota limit poori ho gayi hai. Thodi der baad try karo.", false);
            }
            if (code == 400 || code == 401 || code == 403 || code == 404) {
                return new Reply("Gemini ne request reject ki. API key ya model ka naam check karo.", false);
            }
            if (code >= 400) {
                return new Reply("Gemini mein problem aayi, error " + code + ".", false);
            }
            JSONObject json = new JSONObject(read(conn.getInputStream()));
            JSONArray cands = json.optJSONArray("candidates");
            if (cands == null || cands.length() == 0) {
                return new Reply("Gemini se jawab nahi mila.", false);
            }
            JSONObject first = cands.getJSONObject(0);
            JSONObject contentObj = first.optJSONObject("content");
            JSONArray parts = contentObj == null ? null : contentObj.optJSONArray("parts");
            if (parts == null) {
                return new Reply("Gemini ne is sawal ka jawab nahi diya.", false);
            }
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < parts.length(); i++) {
                sb.append(parts.getJSONObject(i).optString("text", ""));
            }
            String out = sb.toString().trim();
            if (out.isEmpty()) {
                return new Reply("Gemini ne khaali jawab diya.", false);
            }
            return new Reply(out, true);
        } catch (UnknownHostException | SocketTimeoutException e) {
            return new Reply("Internet nahi chal raha, isliye Gemini se baat nahi ho paayi.", false);
        } catch (Exception e) {
            return new Reply("Gemini se jawab laate waqt error aaya.", false);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static JSONObject content(String role, String text) throws JSONException {
        return new JSONObject()
                .put("role", role)
                .put("parts", new JSONArray().put(new JSONObject().put("text", text)));
    }

    private static String read(InputStream in) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
            return sb.toString();
        }
    }
}
