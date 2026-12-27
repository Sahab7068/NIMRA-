package com.nimra.ai;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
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

import com.nimra.ai.core.DiagnosticsLog;
import com.nimra.ai.memory.MemoryStore;
import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.AssistantState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 24-hour listening foreground service.
 * - Respects customizable wake word & confidence threshold.
 * - Runs fast Pilot Mode & Autopilot commands locally first.
 * - Routes general queries through SmartAiRouter (Local-first -> Cloud with consent).
 * - Resumes lock-screen-deferred commands ONLY after normal secure unlock (ACTION_USER_PRESENT).
 * - Supports immediate Stop/Cancel/Pause/Resume & Repeat.
 */
public class NimraService extends Service implements RecognitionListener {

    public static final String ACTION_STOP = "com.nimra.ai.action.STOP";
    public static final String ACTION_STOP_SPEAKING = "com.nimra.ai.action.STOP_SPEAKING";
    public static final String ACTION_REPEAT = "com.nimra.ai.action.REPEAT";
    public static final String ACTION_LISTEN_ONCE = "com.nimra.ai.action.LISTEN_ONCE";
    public static final String ACTION_TEXT_COMMAND = "com.nimra.ai.action.TEXT_COMMAND";
    public static final String EXTRA_COMMAND = "extra_command";

    private static final String CHANNEL_ID = "nimra_listening";
    private static final int NOTIF_ID = 42;
    private static final long AWAKE_MS = 20_000L;
    private static final long APPROVAL_MS = 22_000L;

    private static final String[] BUILTIN_WAKE = {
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
    private final AtomicBoolean cancelTask = new AtomicBoolean(false);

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
    private String pendingAfterUnlock = null;

    private final BroadcastReceiver unlockReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_USER_PRESENT.equals(intent.getAction()) && pendingAfterUnlock != null) {
                String cmd = pendingAfterUnlock;
                pendingAfterUnlock = null;
                DiagnosticsLog.info("Pilot", "Device unlocked, resuming pending task.");
                process(cmd);
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        speaker = new TtsSpeaker(this);
        createChannel();
        registerReceiver(unlockReceiver, new IntentFilter(Intent.ACTION_USER_PRESENT));
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            shutdown();
            return START_NOT_STICKY;
        }
        if (ACTION_STOP_SPEAKING.equals(action)) {
            cancelTask.set(true);
            if (speaker != null) {
                speaker.stop();
            }
            busy = false;
            NimraState.setState(running ? AssistantState.LISTENING : AssistantState.IDLE);
            if (running) {
                startListening();
            }
            return START_STICKY;
        }
        if (ACTION_REPEAT.equals(action)) {
            if (speaker != null) {
                NimraState.setState(AssistantState.SPEAKING);
                speaker.repeatLast(() -> NimraState.setState(running ? AssistantState.LISTENING : AssistantState.IDLE));
            }
            return START_STICKY;
        }
        if (ACTION_LISTEN_ONCE.equals(action)) {
            awakeUntil = System.currentTimeMillis() + 25_000L;
            if (running) {
                busy = false;
                if (speaker != null) {
                    speaker.stop();
                }
                startListening();
                return START_STICKY;
            }
        }
        if (ACTION_TEXT_COMMAND.equals(action) && intent.hasExtra(EXTRA_COMMAND)) {
            String cmd = intent.getStringExtra(EXTRA_COMMAND);
            if (cmd != null && !cmd.trim().isEmpty()) {
                process(cmd.trim());
            }
            return running ? START_STICKY : START_NOT_STICKY;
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
            DiagnosticsLog.error("Service", "Foreground start failed: " + e.getMessage());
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
        DiagnosticsLog.info("Voice", "24h listening started.");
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
        try {
            unregisterReceiver(unlockReceiver);
        } catch (Exception ignored) {
            // already unregistered
        }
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
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN");
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            recognizerIntent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            recognizerIntent.putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 950L);
            recognizerIntent.putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 750L);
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
        float[] scores = results.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES);
        if (r == null || r.isEmpty() || r.get(0).trim().isEmpty()) {
            scheduleRestart(60);
            return;
        }
        float threshold = Prefs.confidenceThreshold(this);
        if (scores != null && scores.length > 0 && scores[0] > 0f && scores[0] < threshold) {
            DiagnosticsLog.warn("Voice", "Low confidence (" + scores[0] + "), asking clarification.");
            respond("Mujhe clear sunai nahi diya. Kripya dobara boliye.", false, "Voice");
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
            scheduleRestart(60);
            return;
        }
        errorStreak++;
        if (error == 12 || error == 13 || errorStreak == 3) {
            if (recognizerIntent != null) {
                recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN");
                recognizerIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN");
            }
        }
        if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                || error == SpeechRecognizer.ERROR_CLIENT
                || error == SpeechRecognizer.ERROR_AUDIO) {
            resetRecognizer();
        }
        scheduleRestart(Math.min(5000L, 350L * errorStreak));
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

    // ---- Command & Autopilot handling ----------------------------------

    private void handleHeard(String heard) {
        long now = System.currentTimeMillis();
        String lower = heard.toLowerCase(Locale.ROOT);

        if (pendingAction != null) {
            if (now > pendingUntil) {
                pendingAction = null;
            } else if (hasToken(lower, NO)) {
                pendingAction = null;
                respond("Theek hai, cancel kar diya.", false, "Pilot Mode");
                return;
            } else if (hasToken(lower, YES)) {
                final Runnable action = pendingAction;
                pendingAction = null;
                busy = true;
                NimraState.setState(AssistantState.THINKING);
                worker.execute(() -> {
                    try {
                        action.run();
                    } catch (Exception e) {
                        DiagnosticsLog.error("Pilot", "Approved action failed: " + e.getMessage());
                    }
                    main.post(() -> respond("Ho gaya.", false, "Pilot Mode"));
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
            respond("Ji, boliye.", false, "NIMRA");
            return;
        }
        process(cmd);
    }

    private String afterWakeWord(String original) {
        String lower = original.toLowerCase(Locale.ROOT);
        String custom = Prefs.wakeWord(this).toLowerCase(Locale.ROOT);
        int bestEnd = -1;
        if (!custom.isEmpty()) {
            int i = lower.indexOf(custom);
            if (i >= 0) {
                bestEnd = Math.max(bestEnd, i + custom.length());
            }
        }
        for (String w : BUILTIN_WAKE) {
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
        cancelTask.set(false);
        NimraState.setPaused(false);
        NimraState.setState(AssistantState.THINKING);
        NimraState.setUser(cmd);

        worker.execute(() -> {
            List<AutopilotPlanner.TaskStep> steps = AutopilotPlanner.plan(cmd);
            if (steps.size() > 1) {
                NimraState.setCurrentSteps(steps);
                StringBuilder combined = new StringBuilder();
                boolean allOk = true;
                for (AutopilotPlanner.TaskStep step : steps) {
                    if (cancelTask.get()) {
                        step.status = AutopilotPlanner.StepStatus.CANCELLED;
                        NimraState.setCurrentSteps(steps);
                        break;
                    }
                    step.status = AutopilotPlanner.StepStatus.RUNNING;
                    NimraState.setCurrentSteps(steps);

                    CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), step.command);
                    if (o.needsUnlock) {
                        step.status = AutopilotPlanner.StepStatus.WAITING_APPROVAL;
                        pendingAfterUnlock = step.command;
                        combined.append(o.reply).append(' ');
                        allOk = false;
                        break;
                    }
                    if (o.approvalAction != null) {
                        step.status = AutopilotPlanner.StepStatus.WAITING_APPROVAL;
                        pendingAction = o.approvalAction;
                        pendingUntil = System.currentTimeMillis() + APPROVAL_MS;
                        combined.append(o.reply).append(' ');
                        break;
                    }
                    if (o.handled) {
                        step.status = AutopilotPlanner.StepStatus.DONE;
                        step.detail = o.reply;
                        if (!o.reply.isEmpty()) {
                            combined.append(o.reply).append(' ');
                        }
                    } else {
                        GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), step.command,
                                new ArrayList<>(history));
                        step.status = g.ok ? AutopilotPlanner.StepStatus.DONE : AutopilotPlanner.StepStatus.FAILED;
                        step.detail = g.text;
                        combined.append(g.text).append(' ');
                        allOk = allOk && g.ok;
                    }
                    NimraState.setCurrentSteps(steps);
                    try {
                        Thread.sleep(650L);
                    } catch (InterruptedException ignored) {
                        break;
                    }
                }
                final String finalReply = combined.toString().trim();
                MemoryStore.addTask(getApplicationContext(), cmd, finalReply, allOk);
                main.post(() -> respond(finalReply, false, "Autopilot"));
                return;
            }

            CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), cmd);
            final String reply;
            final String engine;
            if (o.repeatLast) {
                main.post(() -> {
                    if (speaker != null) {
                        NimraState.setState(AssistantState.SPEAKING);
                        speaker.repeatLast(() -> {
                            busy = false;
                            if (running) {
                                startListening();
                            } else {
                                NimraState.setState(AssistantState.IDLE);
                            }
                        });
                    }
                });
                return;
            }
            if (o.cancelTask) {
                cancelTask.set(true);
            }
            if (o.pauseTask) {
                NimraState.setPaused(true);
            }
            if (o.resumeTask) {
                NimraState.setPaused(false);
            }
            if (o.needsUnlock) {
                pendingAfterUnlock = cmd;
            }
            if (o.handled) {
                reply = o.reply;
                engine = "Pilot Mode (Local)";
                NimraState.setActiveEngine(engine);
            } else {
                GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), cmd,
                        new ArrayList<>(history));
                reply = g.text;
                engine = g.engineLabel;
                if (g.ok) {
                    history.add(new String[]{"user", cmd});
                    history.add(new String[]{"model", g.text});
                    while (history.size() > 10) {
                        history.remove(0);
                    }
                }
            }
            if (!reply.isEmpty()) {
                MemoryStore.addChat(getApplicationContext(), cmd, reply, engine);
            }
            main.post(() -> {
                if (o.approvalAction != null) {
                    pendingAction = o.approvalAction;
                    pendingUntil = System.currentTimeMillis() + APPROVAL_MS;
                }
                respond(reply, o.stopService, engine);
            });
        });
    }

    // ---- Speaking & lifecycle ------------------------------------------

    private void respond(String reply, final boolean thenStop, String engine) {
        busy = true;
        if (reply == null || reply.isEmpty()) {
            busy = false;
            awakeUntil = System.currentTimeMillis() + AWAKE_MS;
            if (thenStop) {
                shutdown();
            } else if (running) {
                startListening();
            } else {
                NimraState.setState(AssistantState.IDLE);
            }
            return;
        }
        NimraState.setReply(reply);
        if (engine != null && !engine.isEmpty()) {
            NimraState.setActiveEngine(engine);
        }
        NimraState.setState(AssistantState.SPEAKING);
        if (speaker == null) {
            busy = false;
            return;
        }
        speaker.speak(reply, () -> {
            busy = false;
            if (thenStop) {
                shutdown();
            } else if (running) {
                awakeUntil = System.currentTimeMillis() + AWAKE_MS;
                startListening();
            } else {
                NimraState.setState(AssistantState.IDLE);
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
                .setContentText("\"" + Prefs.wakeWord(this) + "\" bolkar command do. Stop ke liye tap karein.")
                .setContentIntent(open)
                .addAction(0, "Stop", stop)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build();
    }
}
