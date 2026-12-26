package com.nimra.ai;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Text-to-speech with a female voice where the phone offers one. */
public class TtsSpeaker {

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Runnable> callbacks = new ConcurrentHashMap<>();

    private TextToSpeech tts;
    private boolean ready = false;
    private boolean failed = false;
    private String queuedText;
    private Runnable queuedDone;
    private int counter = 0;

    public TtsSpeaker(Context ctx) {
        context = ctx.getApplicationContext();
        tts = new TextToSpeech(context, status -> {
            if (status == TextToSpeech.SUCCESS) {
                ready = true;
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) {
                    }

                    @Override
                    public void onDone(String utteranceId) {
                        finish(utteranceId);
                    }

                    @Override
                    @SuppressWarnings("deprecation")
                    public void onError(String utteranceId) {
                        finish(utteranceId);
                    }
                });
                if (queuedText != null) {
                    String t = queuedText;
                    Runnable d = queuedDone;
                    queuedText = null;
                    queuedDone = null;
                    speak(t, d);
                }
            } else {
                failed = true;
                if (queuedDone != null) {
                    main.post(queuedDone);
                    queuedDone = null;
                }
            }
        });
    }

    private void finish(String id) {
        Runnable r = callbacks.remove(id);
        if (r != null) {
            main.post(r);
        }
    }

    public void speak(String text, Runnable onDone) {
        if (failed) {
            if (onDone != null) {
                main.post(onDone);
            }
            return;
        }
        if (!ready) {
            queuedText = text;
            queuedDone = onDone;
            return;
        }
        String id = "nimra-" + (counter++);
        if (onDone != null) {
            callbacks.put(id, onDone);
        }
        applyVoice(text);
        tts.setSpeechRate(Prefs.speechRate(context));
        int result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id);
        if (result != TextToSpeech.SUCCESS) {
            finish(id);
        }
    }

    private void applyVoice(String text) {
        Locale loc = hasDevanagari(text) ? new Locale("hi", "IN") : new Locale("en", "IN");
        int r = tts.setLanguage(loc);
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.setLanguage(Locale.US);
            return;
        }
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices == null) {
                return;
            }
            for (Voice v : voices) {
                String name = v.getName().toLowerCase(Locale.ROOT);
                if (v.getLocale().getLanguage().equals(loc.getLanguage()) && name.contains("female")) {
                    tts.setVoice(v);
                    return;
                }
            }
        } catch (Exception ignored) {
            // keep the default voice
        }
    }

    private static boolean hasDevanagari(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '\u0900' && ch <= '\u097F') {
                return true;
            }
        }
        return false;
    }

    public void stop() {
        callbacks.clear();
        if (tts != null) {
            tts.stop();
        }
    }

    public void shutdown() {
        callbacks.clear();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
            tts = null;
        }
    }
}
