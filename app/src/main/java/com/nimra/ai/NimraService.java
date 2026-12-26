package com.nimra.ai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.nimra.ai.ui.AssistantState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 24-hour listening service. Listens in a loop, runs fast local commands first,
 * falls back to Gemini, then goes back to listening. Stays on until turned off manually.
 */
public class NimraService extends Service implements RecognitionListener {

    public static final String ACTION_STOP = "com.nimra.ai.action.STOP";

    private static final String CHANNEL_ID = "nimra_listening";
    private static final int NOTIF_ID = 42;
    private static final long AWAKE_MS = 10_000L;
    private static final long APPROVAL_MS = 20_000L;

    private static final String[] WAKE = {
            "nimra", "nimrah", "nimara", "nimera", "neemra", "nimrha",
            "निम्रा", "निमरा", "नीमरा", "नम्रा", "निम्र", "निमारा"
    };
    private static final Set<String> YES = new HashSet<>(Arrays.asList(
            "haan", "han", "ha", "haa", "yes", "yeah", "ok", "okay", "theek", "thik", "karo",
            "kar", "kardo", "sure", "हां", "हाँ", "हा", "जी", "ठीक", "कर", "करो"));
    private static final Set<String> NO = new HashSet<>(Arrays.asList(
            "nahi", "nahin", "no", "nope", "cancel", "mat", "ruko", "ruk", "stop", "na",
            "नहीं", "नही", "ना", "मत", "रुको", "रुक"));

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final List<String[]> history = new ArrayList<>();
    private final Runnable restartRunnable = this::startListening;

    private SpeechRecognizer recognizer;
    private Intent recognizerIntent;
    private TtsSpeaker speaker;
    private PowerManager.WakeLock wakeLock;

    private boolean running = false;
    private boolean busy = false;
    private int errorStreak = 0;
    private long awakeUntil = 0L;
    private Runnable pendingAction = null;
    private long pendingUntil = 0L;

    @Override
    public void onCreate() {
        super.onCreate();
        speaker = new TtsSpeaker(this);
        createChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (running) {
            return START_STICKY;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            Notification n = buildNotification();
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(NOTIF_ID, n);
            }
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            running = true;
            speakAndShutdown("Is phone mein speech recognition available nahi hai.");
            return START_NOT_STICKY;
        }
        running = true;
        acquireWake();
        Prefs.setListening(this, true);
        NimraState.setServiceRunning(true);
        startListening();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        running = false;
        main.removeCallbacksAndMessages(null);
        resetRecognizer();
        if (speaker != null) {
            speaker.shutdown();
            speaker = null;
        }
        releaseWake();
        worker.shutdownNow();
        NimraState.setServiceRunning(false);
        NimraState.setState(AssistantState.IDLE);
        super.onDestroy();
    }

    // ---- Listening loop ------------------------------------------------

    private void ensureRecognizer() {
        if (recognizer != null) {
            return;
        }
        recognizer = SpeechRecognizer.createSpeechRecognizer(this);
        recognizer.setRecognitionListener(this);
        if (recognizerIntent == null) {
            recognizerIntent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            recognizerIntent.putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 800L);
            recognizerIntent.putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L);
        }
    }

    private void resetRecognizer() {
        if (recognizer != null) {
            try {
                recognizer.cancel();
                recognizer.destroy();
            } catch (Exception ignored) {
                // already gone
            }
            recognizer = null;
        }
    }

    private void startListening() {
        if (!running || busy) {
            return;
        }
        main.removeCallbacks(restartRunnable);
        try {
            ensureRecognizer();
            recognizer.startListening(recognizerIntent);
            NimraState.setState(AssistantState.LISTENING);
        } catch (Exception e) {
            resetRecognizer();
            scheduleRestart(1000);
        }
    }

    private void scheduleRestart(long delay) {
        main.removeCallbacks(restartRunnable);
        main.postDelayed(restartRunnable, delay);
    }

    @Override
    public void onResults(Bundle results) {
        errorStreak = 0;
        ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        if (r == null || r.isEmpty() || r.get(0).trim().isEmpty()) {
            scheduleRestart(50);
            return;
        }
        handleHeard(r.get(0).trim());
    }

    @Override
    public void onError(int error) {
        if (!running || busy) {
            return;
        }
        if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            speakAndShutdown("Mic ki permission chahiye.");
            return;
        }
        if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
            errorStreak = 0;
            scheduleRestart(50);
            return;
        }
        errorStreak++;
        if (error == 12 || error == 13) {
            // Hindi not available on this device: fall back to Indian English
            if (recognizerIntent != null) {
                recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
            }
        }
        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || error == SpeechRecognizer.ERROR_CLIENT) {
            resetRecognizer();
        }
        scheduleRestart(Math.min(5000L, 300L * errorStreak));
    }

    @Override
    public void onRmsChanged(float rmsdB) {
        NimraState.setLevel(Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)));
    }

    @Override
    public void onReadyForSpeech(Bundle params) {
    }

    @Override
    public void onBeginningOfSpeech() {
    }

    @Override
    public void onBufferReceived(byte[] buffer) {
    }

    @Override
    public void onEndOfSpeech() {
    }

    @Override
    public void onPartialResults(Bundle partialResults) {
    }

    @Override
    public void onEvent(int eventType, Bundle params) {
    }

    // ---- Understanding what was said -----------------------------------

    private void handleHeard(String heard) {
        long now = System.currentTimeMillis();
        String lower = heard.toLowerCase(Locale.ROOT);

        if (pendingAction != null) {
            if (now > pendingUntil) {
                pendingAction = null;
            } else if (hasToken(lower, NO)) {
                pendingAction = null;
                respond("Theek hai, cancel kar diya.", false);
                return;
            } else if (hasToken(lower, YES)) {
                final Runnable action = pendingAction;
                pendingAction = null;
                busy = true;
                NimraState.setState(AssistantState.THINKING);
                worker.execute(() -> {
                    try {
                        action.run();
                    } catch (Exception ignored) {
                        // action failed
                    }
                    main.post(() -> respond("Ho gaya.", false));
                });
                return;
            } else {
                startListening();
                return;
            }
        }

        String cmd;
        String afterWake = afterWakeWord(heard);
        boolean awake = now < awakeUntil;
        if (afterWake != null) {
            cmd = afterWake;
        } else if (!Prefs.requireWake(this) || awake) {
            cmd = heard;
        } else {
            startListening();
            return;
        }
        if (cmd.isEmpty()) {
            respond("Ji, boliye.", false);
            return;
        }
        process(cmd);
    }

    private String afterWakeWord(String original) {
        String lower = original.toLowerCase(Locale.ROOT);
        int bestEnd = -1;
        for (String w : WAKE) {
            int i = lower.indexOf(w);
            if (i >= 0) {
                bestEnd = Math.max(bestEnd, i + w.length());
            }
        }
        if (bestEnd < 0) {
            return null;
        }
        return original.substring(Math.min(bestEnd, original.length()))
                .replaceFirst("^[\\s,.!?\\-]+", "").trim();
    }

    private static boolean hasToken(String s, Set<String> set) {
        for (String tok : s.split("[^\\p{L}\\p{M}]+")) {
            if (set.contains(tok)) {
                return true;
            }
        }
        return false;
    }

    private void process(final String cmd) {
        busy = true;
        NimraState.setState(AssistantState.THINKING);
        NimraState.setUser(cmd);
        worker.execute(() -> {
            CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), cmd);
            final String reply;
            if (o.handled) {
                reply = o.reply;
            } else {
                GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), cmd,
                        new ArrayList<>(history));
                reply = g.text;
                if (g.ok) {
                    history.add(new String[]{"user", cmd});
                    history.add(new String[]{"model", g.text});
                    while (history.size() > 8) {
                        history.remove(0);
                    }
                }
            }
            main.post(() -> {
                if (!running) {
                    return;
                }
                if (o.approvalAction != null) {
                    pendingAction = o.approvalAction;
                    pendingUntil = System.currentTimeMillis() + APPROVAL_MS;
                }
                respond(reply, o.stopService);
            });
        });
    }

    // ---- Speaking and going back to listening --------------------------

    private void respond(String reply, final boolean thenStop) {
        busy = true;
        if (reply == null || reply.isEmpty()) {
            busy = false;
            awakeUntil = System.currentTimeMillis() + AWAKE_MS;
            if (thenStop) {
                shutdown();
            } else {
                startListening();
            }
            return;
        }
        NimraState.setReply(reply);
        NimraState.setState(AssistantState.SPEAKING);
        if (speaker == null) {
            return;
        }
        speaker.speak(reply, () -> {
            busy = false;
            if (thenStop) {
                shutdown();
            } else {
                awakeUntil = System.currentTimeMillis() + AWAKE_MS;
                startListening();
            }
        });
    }

    private void speakAndShutdown(String message) {
        busy = true;
        NimraState.setReply(message);
        if (speaker == null) {
            shutdown();
            return;
        }
        speaker.speak(message, this::shutdown);
    }

    private void shutdown() {
        running = false;
        main.removeCallbacksAndMessages(null);
        resetRecognizer();
        releaseWake();
        Prefs.setListening(this, false);
        NimraState.setServiceRunning(false);
        NimraState.setState(AssistantState.IDLE);
        stopForeground(true);
        stopSelf();
    }

    // ---- Wake lock and notification ------------------------------------

    private void acquireWake() {
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null && wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nimra:listening");
            wakeLock.acquire();
        }
    }

    private void releaseWake() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        wakeLock = null;
    }

    private void createChannel() {
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "NIMRA Listening",
                NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) {
            nm.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification() {
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, NimraService.class).setAction(ACTION_STOP),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("NIMRA sun rahi hai")
                .setContentText("\"NIMRA\" bolkar command do. Band karne ke liye button dabao.")
                .setContentIntent(open)
                .addAction(0, "Band karo", stop)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }
}
