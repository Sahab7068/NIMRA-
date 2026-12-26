package com.nimra.ai;

import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Configurable Text-to-Speech with voice picker, rate, pitch, volume, interrupt, and repeat. */
public class TtsSpeaker {

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Runnable> callbacks = new ConcurrentHashMap<>();

    private TextToSpeech tts;
    private boolean ready = false;
    private boolean failed = false;
    private String queuedText;
    private Runnable queuedDone;
    private String lastSpoken = "";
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

    public List<String> getAvailableVoiceNames() {
        List<String> names = new ArrayList<>();
        if (!ready || tts == null) {
            return names;
        }
        try {
            Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                for (Voice v : voices) {
                    String lang = v.getLocale().getLanguage();
                    if ("hi".equals(lang) || "en".equals(lang)) {
                        names.add(v.getName());
                    }
                }
            }
        } catch (Exception ignored) {
            // empty
        }
        return names;
    }

    public void repeatLast(Runnable onDone) {
        if (lastSpoken != null && !lastSpoken.isEmpty()) {
            speak(lastSpoken, onDone);
        } else {
            speak("Abhi maine kuch nahi bola hai.", onDone);
        }
    }

    public void speak(String text, Runnable onDone) {
        if (text != null && !text.trim().isEmpty()) {
            lastSpoken = text;
        }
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
        tts.setPitch(Prefs.speechPitch(context));
        Bundle params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, Prefs.ttsVolume(context));
        int result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, id);
        if (result != TextToSpeech.SUCCESS) {
            finish(id);
        }
    }

    private void applyVoice(String text) {
        String custom = Prefs.ttsVoiceName(context);
        if (!custom.isEmpty()) {
            try {
                Set<Voice> voices = tts.getVoices();
                if (voices != null) {
                    for (Voice v : voices) {
                        if (v.getName().equals(custom)) {
                            tts.setVoice(v);
                            return;
                        }
                    }
                }
            } catch (Exception ignored) {
                // fall back
            }
        }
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
            // keep default
        }
    }

    private static boolean hasDevanagari(String s) {
        if (s == null) {
            return false;
        }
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
