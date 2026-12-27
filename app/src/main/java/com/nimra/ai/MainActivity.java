package com.nimra.ai;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.nimra.ai.memory.MemoryStore;
import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.AssistantState;
import com.nimra.ai.ui.OrbView;
import com.nimra.ai.ui.ThemePreset;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Minimal full-screen holographic NIMRA AI Dashboard matching reference screenshots.
 * - Top bar: NIMRA wordmark + status | Figure (cycle look), Hub (Pilot/Tools/Memory/Config), Sliders (Settings).
 * - Centerpiece: Live-tinted 3D OrbView (Neural orb / Web orb / Humanoid) with 7 glowing accents.
 * - Bottom: Greeting / live transcript + quick-action pills + frosted capsule input bar.
 * - Reliable Voice Pilot Mode: inline SpeechRecognizer + automatic system RecognizerIntent fallback.
 */
public class MainActivity extends AppCompatActivity implements NimraState.Listener, HubController.Host {

    private View rootContainer;
    private View bgGlow;
    private OrbView orb;
    private View statusDot;
    private TextView statusSubtitle;
    private ImageButton btnCycleLook;
    private ImageButton btnOpenHub;
    private ImageButton btnSettings;
    private TextView coreHint;
    private TextView greetingHeadline;
    private TextView liveSubLine;
    private LinearLayout liveActionRow;
    private LinearLayout inputCapsule;
    private ImageButton btnBarCamera;
    private ImageButton btnBarPilot;
    private EditText quickCommandInput;
    private FrameLayout btnMicSend;
    private ImageView iconMicSend;

    private HubController hub;
    private TtsSpeaker localSpeaker;
    private SpeechRecognizer inlineRecognizer;
    private boolean inlineListening = false;
    private boolean pilotVoiceRequested = false;
    private boolean triedEnglishFallback = false;
    private int lastThemeVersion = -1;

    private final ExecutorService bg = Executors.newCachedThreadPool();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<View> pillViews = new ArrayList<>();
    private final List<ImageView> pillIcons = new ArrayList<>();

    private final ActivityResultLauncher<String[]> voicePermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (granted(Manifest.permission.RECORD_AUDIO)) {
                    startVoiceCapture(pilotVoiceRequested);
                } else {
                    showToast("Mic permission chahiye voice commands ke liye.");
                }
            });

    private final ActivityResultLauncher<String[]> bgListenPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (granted(Manifest.permission.RECORD_AUDIO)) {
                    ContextCompat.startForegroundService(this, new Intent(this, NimraService.class));
                } else {
                    showToast("Mic permission required for 24h voice listening.");
                }
            });

    private final ActivityResultLauncher<String[]> extraPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (hub != null) {
                    hub.updatePilotReadiness();
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> visionPicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null && hub != null) {
                    hub.analyzeVisionImage(uri);
                }
            });

    private final ActivityResultLauncher<Intent> speechFallbackLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), res -> {
                inlineListening = false;
                if (res.getResultCode() == RESULT_OK && res.getData() != null) {
                    ArrayList<String> matches = res.getData()
                            .getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty() && !matches.get(0).trim().isEmpty()) {
                        runCommand(matches.get(0).trim());
                        return;
                    }
                }
                NimraState.setState(AssistantState.IDLE);
                updateUi();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        localSpeaker = new TtsSpeaker(this);

        bindViews();
        hub = new HubController(this, this, bg, handler);
        wireDashboard();
        applyTheme();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (hub.isOpen()) {
                    hub.close();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }

    private void bindViews() {
        rootContainer = findViewById(R.id.rootContainer);
        bgGlow = findViewById(R.id.bgGlow);
        orb = findViewById(R.id.orb);
        statusDot = findViewById(R.id.statusDot);
        statusSubtitle = findViewById(R.id.statusSubtitle);
        btnCycleLook = findViewById(R.id.btnCycleLook);
        btnOpenHub = findViewById(R.id.btnOpenHub);
        btnSettings = findViewById(R.id.btnSettings);
        coreHint = findViewById(R.id.coreHint);
        greetingHeadline = findViewById(R.id.greetingHeadline);
        liveSubLine = findViewById(R.id.liveSubLine);
        liveActionRow = findViewById(R.id.liveActionRow);
        inputCapsule = findViewById(R.id.inputCapsule);
        btnBarCamera = findViewById(R.id.btnBarCamera);
        btnBarPilot = findViewById(R.id.btnBarPilot);
        quickCommandInput = findViewById(R.id.quickCommandInput);
        btnMicSend = findViewById(R.id.btnMicSend);
        iconMicSend = findViewById(R.id.iconMicSend);

        int[] pills = {R.id.pillVision, R.id.pillPilot, R.id.pillLook, R.id.pillSearch, R.id.pillCode, R.id.pillMemory};
        for (int id : pills) {
            pillViews.add(findViewById(id));
        }
        pillIcons.add(findViewById(R.id.pillVisionIcon));
        pillIcons.add(findViewById(R.id.pillPilotIcon));
        pillIcons.add(findViewById(R.id.pillLookIcon));
    }

    private void wireDashboard() {
        // Core tap → immediate voice command capture (works reliably for Pilot Mode!)
        orb.setOnClickListener(v -> triggerVoiceCommand(false));

        // Top bar icons
        btnCycleLook.setOnClickListener(v -> {
            ThemePreset.LookMode next = ThemePreset.currentLook(this).next();
            Prefs.setLookMode(this, next.key);
            NimraState.notifyThemeChanged();
            showToast(next.title);
        });
        btnCycleLook.setOnLongClickListener(v -> {
            startActivity(new Intent(this, LookThemeActivity.class));
            return true;
        });
        btnOpenHub.setOnClickListener(v -> hub.open(0));
        btnSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        // Live controls (shown only during active reply / speaking)
        findViewById(R.id.btnQuickStop).setOnClickListener(v -> emergencyStop());
        findViewById(R.id.btnQuickRepeat).setOnClickListener(v -> {
            if (NimraState.isServiceRunning()) {
                startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_REPEAT));
            } else if (localSpeaker != null) {
                localSpeaker.repeatLast(null);
            }
        });
        findViewById(R.id.btnQuickClear).setOnClickListener(v -> {
            NimraState.setUser("");
            NimraState.setReply("");
            updateUi();
        });

        // Quick-action pills
        findViewById(R.id.pillVision).setOnClickListener(v -> launchVisionPicker());
        findViewById(R.id.pillPilot).setOnClickListener(v -> triggerVoiceCommand(true));
        findViewById(R.id.pillLook).setOnClickListener(v -> startActivity(new Intent(this, LookThemeActivity.class)));
        findViewById(R.id.pillSearch).setOnClickListener(v -> hub.open(1));
        findViewById(R.id.pillCode).setOnClickListener(v -> hub.open(1));
        findViewById(R.id.pillMemory).setOnClickListener(v -> hub.open(2));

        // Bottom frosted capsule controls
        btnBarCamera.setOnClickListener(v -> launchVisionPicker());
        btnBarPilot.setOnClickListener(v -> triggerVoiceCommand(true));

        btnMicSend.setOnClickListener(v -> {
            String text = quickCommandInput.getText().toString().trim();
            if (text.isEmpty()) {
                triggerVoiceCommand(false);
            } else {
                sendTypedCommand();
            }
        });

        quickCommandInput.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTypedCommand();
                return true;
            }
            return false;
        });

        quickCommandInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void afterTextChanged(Editable s) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                boolean hasText = s != null && s.toString().trim().length() > 0;
                iconMicSend.setImageResource(hasText ? R.drawable.ic_send : R.drawable.ic_mic);
            }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        applyTheme();
        NimraState.addListener(this);
        updateUi();
    }

    @Override
    protected void onStop() {
        NimraState.removeListener(this);
        stopInlineRecognizer();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        stopInlineRecognizer();
        if (localSpeaker != null) {
            localSpeaker.shutdown();
            localSpeaker = null;
        }
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onStateChanged() {
        if (NimraState.getThemeVersion() != lastThemeVersion) {
            applyTheme();
        }
        updateUi();
        if (hub != null) {
            hub.updateListenButton();
            hub.renderTimeline(NimraState.getCurrentSteps());
        }
    }

    // ---- Theme & Visual Styling ----------------------------------------

    private void applyTheme() {
        lastThemeVersion = NimraState.getThemeVersion();
        ThemePreset.LookMode look = ThemePreset.currentLook(this);
        ThemePreset.AccentColor accent = ThemePreset.currentAccent(this);

        rootContainer.setBackgroundColor(accent.bg);
        getWindow().setStatusBarColor(accent.bg);
        getWindow().setNavigationBarColor(accent.bg);

        orb.setLookAndAccent(look, accent);

        // Soft ambient radial glow at bottom matching screenshots
        GradientDrawable glow = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{accent.withAlpha(65), accent.withAlpha(18), Color.TRANSPARENT});
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0.5f, 1.0f);
        glow.setGradientRadius(Math.max(420f, getResources().getDisplayMetrics().widthPixels * 0.95f));
        bgGlow.setBackground(glow);

        // Hollow glowing status dot under NIMRA wordmark
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(NimraState.isServiceRunning() || inlineListening ? accent.primary : Color.TRANSPARENT);
        dot.setStroke(dp(1.5f), accent.primary);
        statusDot.setBackground(dot);

        // Minimalist icon tints
        btnCycleLook.setColorFilter(0xFFF4F8FF);
        btnOpenHub.setColorFilter(0xFFF4F8FF);
        btnSettings.setColorFilter(0xFFF4F8FF);
        btnBarCamera.setColorFilter(0xFFE6EDF7);
        btnBarPilot.setColorFilter(pilotVoiceRequested && inlineListening ? accent.primary : 0xFFE6EDF7);
        iconMicSend.setColorFilter(0xFFFFFFFF);

        // Frosted quick-action pill backgrounds
        for (View pill : pillViews) {
            GradientDrawable pbg = new GradientDrawable();
            pbg.setShape(GradientDrawable.RECTANGLE);
            pbg.setCornerRadius(dp(26));
            pbg.setColor((accent.surface & 0x00FFFFFF) | 0x9E000000);
            pbg.setStroke(dp(1f), accent.border);
            pill.setBackground(pbg);
        }
        for (ImageView iv : pillIcons) {
            iv.setColorFilter(0xFFE6EDF7);
        }

        // Bottom frosted capsule input bar
        GradientDrawable capBg = new GradientDrawable();
        capBg.setShape(GradientDrawable.RECTANGLE);
        capBg.setCornerRadius(dp(32));
        capBg.setColor((accent.surface & 0x00FFFFFF) | 0xBD000000);
        capBg.setStroke(dp(1f), accent.border);
        inputCapsule.setBackground(capBg);

        // Glowing circular Mic / Send button tinted in active accent color
        GradientDrawable micBg = new GradientDrawable();
        micBg.setShape(GradientDrawable.OVAL);
        micBg.setColor(accent.primary);
        btnMicSend.setBackground(micBg);

        if (hub != null) {
            hub.applyTheme(accent);
        }
    }

    // ---- Reliable Voice Capture for Pilot Mode -------------------------

    private void triggerVoiceCommand(boolean pilotMode) {
        pilotVoiceRequested = pilotMode;
        if (pilotMode && !Prefs.pilotEnabled(this)) {
            Prefs.setPilotEnabled(this, true);
        }

        // Stop any speaking audio first so user's command isn't drowned out
        if (localSpeaker != null) {
            localSpeaker.stop();
        }

        // If already inline-listening, toggle off cleanly
        if (inlineListening) {
            stopInlineRecognizer();
            NimraState.setState(AssistantState.IDLE);
            updateUi();
            return;
        }

        // If 24h background service is running, wake it directly without wake word
        if (NimraState.isServiceRunning()) {
            startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_LISTEN_ONCE));
            showToast(pilotMode ? "Pilot listening… command boliye." : "Listening…");
            return;
        }

        if (!granted(Manifest.permission.RECORD_AUDIO)) {
            voicePermLauncher.launch(new String[]{Manifest.permission.RECORD_AUDIO});
            return;
        }
        startVoiceCapture(pilotMode);
    }

    private void startVoiceCapture(boolean pilotMode) {
        pilotVoiceRequested = pilotMode;
        triedEnglishFallback = false;

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchSystemSpeechDialog(pilotMode);
            return;
        }

        stopInlineRecognizer();
        try {
            inlineRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            inlineRecognizer.setRecognitionListener(new RecognitionListener() {
                @Override
                public void onReadyForSpeech(Bundle params) {
                    inlineListening = true;
                    NimraState.setState(AssistantState.LISTENING);
                    applyTheme();
                    updateUi();
                }

                @Override public void onBeginningOfSpeech() {}

                @Override
                public void onRmsChanged(float rmsdB) {
                    NimraState.setLevel(Math.max(0f, Math.min(1f, (rmsdB + 2f) / 12f)));
                }

                @Override public void onBufferReceived(byte[] buffer) {}
                @Override public void onEndOfSpeech() {}
                @Override public void onPartialResults(Bundle partialResults) {}
                @Override public void onEvent(int eventType, Bundle params) {}

                @Override
                public void onResults(Bundle results) {
                    inlineListening = false;
                    ArrayList<String> r = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    if (r != null && !r.isEmpty() && !r.get(0).trim().isEmpty()) {
                        runCommand(r.get(0).trim());
                    } else {
                        NimraState.setState(AssistantState.IDLE);
                        updateUi();
                        showToast("Clear sunai nahi diya — dobara boliye.");
                    }
                }

                @Override
                public void onError(int error) {
                    inlineListening = false;
                    if ((error == 12 || error == 13) && !triedEnglishFallback) {
                        triedEnglishFallback = true;
                        startListeningWithLang("en-IN", pilotMode);
                        return;
                    }
                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        NimraState.setState(AssistantState.IDLE);
                        updateUi();
                        showToast("Koi command sunai nahi diya.");
                        return;
                    }
                    // Automatic fallback to Android's system speech dialog so voice Pilot works everywhere
                    launchSystemSpeechDialog(pilotMode);
                }
            });
            startListeningWithLang("hi-IN", pilotMode);
        } catch (Exception e) {
            launchSystemSpeechDialog(pilotMode);
        }
    }

    private void startListeningWithLang(String lang, boolean pilotMode) {
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L);
        try {
            inlineListening = true;
            NimraState.setState(AssistantState.LISTENING);
            updateUi();
            inlineRecognizer.startListening(intent);
            if (pilotMode) {
                coreHint.setText("Pilot listening… say \"open YouTube\", \"torch on\", \"scroll down\"");
            }
        } catch (Exception e) {
            inlineListening = false;
            launchSystemSpeechDialog(pilotMode);
        }
    }

    private void launchSystemSpeechDialog(boolean pilotMode) {
        stopInlineRecognizer();
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT,
                pilotMode ? "Speak a Pilot command (e.g. Open YouTube, Torch on)" : "Ask NIMRA anything");
        try {
            speechFallbackLauncher.launch(i);
        } catch (Exception e) {
            NimraState.setState(AssistantState.IDLE);
            updateUi();
            showToast("Speech recognition is unavailable on this device. Type your command below.");
        }
    }

    private void stopInlineRecognizer() {
        inlineListening = false;
        if (inlineRecognizer != null) {
            try {
                inlineRecognizer.cancel();
                inlineRecognizer.destroy();
            } catch (Exception ignored) {
                // already destroyed
            }
            inlineRecognizer = null;
        }
    }

    // ---- Command Execution ---------------------------------------------

    private void sendTypedCommand() {
        String text = quickCommandInput.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        quickCommandInput.setText("");
        runCommand(text);
    }

    private void emergencyStop() {
        stopInlineRecognizer();
        if (hub != null) {
            hub.cancelAutopilotTask();
        }
        if (localSpeaker != null) {
            localSpeaker.stop();
        }
        if (NimraState.isServiceRunning()) {
            startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_STOP_SPEAKING));
        }
        NimraState.setState(AssistantState.IDLE);
        updateUi();
    }

    @Override
    public void runCommand(String cmd) {
        if (cmd == null || cmd.trim().isEmpty()) {
            return;
        }
        final String clean = cmd.trim();
        if (NimraState.isServiceRunning()) {
            Intent i = new Intent(this, NimraService.class)
                    .setAction(NimraService.ACTION_TEXT_COMMAND)
                    .putExtra(NimraService.EXTRA_COMMAND, clean);
            startService(i);
            return;
        }

        NimraState.setUser(clean);
        NimraState.setState(AssistantState.THINKING);
        updateUi();

        bg.execute(() -> {
            List<AutopilotPlanner.TaskStep> steps = AutopilotPlanner.plan(clean);
            if (steps.size() > 1) {
                StringBuilder combined = new StringBuilder();
                boolean allOk = true;
                for (AutopilotPlanner.TaskStep step : steps) {
                    CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), step.command);
                    if (o.needsAccessibility) {
                        handler.post(() -> showAccessibilityDialog(o.reply));
                        combined.append(o.reply).append(' ');
                        allOk = false;
                        break;
                    }
                    if (o.approvalAction != null) {
                        final Runnable action = o.approvalAction;
                        handler.post(() -> showApprovalDialog(o.reply, action));
                        combined.append(o.reply).append(' ');
                        break;
                    }
                    if (o.handled) {
                        combined.append(o.reply.isEmpty() ? "Done" : o.reply).append(' ');
                    } else {
                        GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), step.command, new ArrayList<>());
                        combined.append(g.text).append(' ');
                        allOk = allOk && g.ok;
                    }
                }
                final String finalReply = combined.toString().trim();
                MemoryStore.addTask(getApplicationContext(), clean, finalReply, allOk);
                handler.post(() -> finishCommandUi(finalReply, "Autopilot"));
                return;
            }

            CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), clean);
            final String reply;
            final String engine;
            if (o.handled) {
                reply = o.reply.isEmpty() ? "Ho gaya." : o.reply;
                engine = "Pilot Mode";
            } else {
                GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), clean, new ArrayList<>());
                reply = g.text;
                engine = g.engineLabel;
            }
            MemoryStore.addChat(getApplicationContext(), clean, reply, engine);
            handler.post(() -> {
                if (o.needsAccessibility) {
                    showAccessibilityDialog(reply);
                } else if (o.approvalAction != null) {
                    showApprovalDialog(reply, o.approvalAction);
                }
                finishCommandUi(reply, engine);
            });
        });
    }

    private void finishCommandUi(String reply, String engine) {
        NimraState.setActiveEngine(engine);
        NimraState.setReply(reply);
        NimraState.setState(AssistantState.SPEAKING);
        updateUi();
        if (localSpeaker != null && reply != null && !reply.isEmpty()) {
            localSpeaker.speak(reply, () -> handler.post(() -> {
                NimraState.setState(AssistantState.IDLE);
                updateUi();
            }));
        } else {
            NimraState.setState(AssistantState.IDLE);
            updateUi();
        }
    }

    private void showApprovalDialog(String message, Runnable action) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Confirm Sensitive Action")
                .setMessage(message)
                .setPositiveButton("Allow", (d, w) -> bg.execute(action))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAccessibilityDialog(String message) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Enable Pilot Accessibility")
                .setMessage(message + "\n\nTurn on NIMRA AI in Accessibility settings to control scrolling, tapping, back/home, and reading screen by voice.")
                .setPositiveButton("Open Settings", (d, w) ->
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)))
                .setNegativeButton("Later", null)
                .show();
    }

    // ---- HubController.Host callbacks ----------------------------------

    @Override
    public void toggle24hListening() {
        if (NimraState.isServiceRunning()) {
            startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_STOP));
            return;
        }
        List<String> need = new ArrayList<>();
        if (!granted(Manifest.permission.RECORD_AUDIO)) {
            need.add(Manifest.permission.RECORD_AUDIO);
        }
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            need.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (need.isEmpty()) {
            ContextCompat.startForegroundService(this, new Intent(this, NimraService.class));
        } else {
            bgListenPermLauncher.launch(need.toArray(new String[0]));
        }
    }

    @Override
    public void launchVisionPicker() {
        visionPicker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    @Override
    public void requestExtraPermissions(String[] perms) {
        extraPermLauncher.launch(perms);
    }

    @Override
    public void speakText(String text) {
        if (localSpeaker != null && text != null && !text.isEmpty()) {
            localSpeaker.speak(text, null);
        }
    }

    @Override
    public void showToast(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_SHORT).show();
    }

    // ---- UI State Refresh ----------------------------------------------

    private void updateUi() {
        AssistantState s = NimraState.getState();
        boolean active = NimraState.isServiceRunning() || inlineListening || s != AssistantState.IDLE;
        orb.setState(s, active);

        ThemePreset.AccentColor accent = ThemePreset.currentAccent(this);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(active ? accent.primary : Color.TRANSPARENT);
        dot.setStroke(dp(1.5f), accent.primary);
        statusDot.setBackground(dot);

        if (s == AssistantState.LISTENING || inlineListening) {
            statusSubtitle.setText(pilotVoiceRequested ? "Pilot listening" : "Listening");
            coreHint.setText(pilotVoiceRequested
                    ? "Pilot listening… speak a phone command"
                    : "Listening… speak now");
        } else if (s == AssistantState.THINKING) {
            statusSubtitle.setText("Thinking");
            coreHint.setText("Thinking…");
        } else if (s == AssistantState.SPEAKING) {
            statusSubtitle.setText(NimraState.getActiveEngine().isEmpty() ? "Speaking" : NimraState.getActiveEngine());
            coreHint.setText("Speaking… tap to interrupt");
        } else if (NimraState.isServiceRunning()) {
            statusSubtitle.setText("24h active");
            coreHint.setText("Tap the core to talk");
        } else {
            statusSubtitle.setText(R.string.dashboard_standalone);
            coreHint.setText(R.string.dashboard_tap_core);
        }

        String u = NimraState.getLastUser();
        String r = NimraState.getLastReply();
        if (!r.isEmpty()) {
            greetingHeadline.setTextSize(22f);
            greetingHeadline.setText(r);
            liveSubLine.setVisibility(u.isEmpty() ? View.GONE : View.VISIBLE);
            liveSubLine.setText("You: " + u);
            liveActionRow.setVisibility(View.VISIBLE);
        } else if (!u.isEmpty()) {
            greetingHeadline.setTextSize(24f);
            greetingHeadline.setText(u);
            liveSubLine.setVisibility(View.GONE);
            liveActionRow.setVisibility(View.VISIBLE);
        } else {
            greetingHeadline.setTextSize(31f);
            greetingHeadline.setText(timeGreeting());
            liveSubLine.setVisibility(View.GONE);
            liveActionRow.setVisibility(View.GONE);
        }
    }

    private String timeGreeting() {
        int hour = Calendar.getInstance(Locale.getDefault()).get(Calendar.HOUR_OF_DAY);
        if (hour < 12) {
            return "Good morning";
        } else if (hour < 17) {
            return "Good afternoon";
        } else {
            return "Good evening";
        }
    }

    private boolean granted(String perm) {
        return ContextCompat.checkSelfPermission(this, perm) == PackageManager.PERMISSION_GRANTED;
    }

    private int dp(float val) {
        return Math.round(val * getResources().getDisplayMetrics().density);
    }
}
