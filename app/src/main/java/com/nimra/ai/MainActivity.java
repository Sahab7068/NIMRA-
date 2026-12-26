package com.nimra.ai;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.nimra.ai.ai.AiCapability;
import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.ProviderConfigStore;
import com.nimra.ai.ai.ProviderId;
import com.nimra.ai.ai.SmartAiRouter;
import com.nimra.ai.core.DiagnosticsLog;
import com.nimra.ai.memory.MemoryStore;
import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.AssistantState;
import com.nimra.ai.ui.OrbView;
import com.nimra.ai.ui.WaveformView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * NIMRA AI Futuristic 3D Holographic Command Center.
 * 5 Tabs: Core, Pilot Mode & Autopilot, Tools (SearXNG / Tabby / Vision), Memory, Config Hub.
 */
public class MainActivity extends AppCompatActivity implements NimraState.Listener {

    private OrbView orb;
    private WaveformView waveform;
    private TextView stateLabel;
    private TextView enginePill;
    private TextView userBubble;
    private TextView replyBubble;
    private TextView localAiValue;
    private TextView cloudAiValue;
    private TextView sysValue;
    private TextView netValue;
    private TextView pilotReadinessText;
    private TextView autopilotTimelineText;
    private TextView taskHistoryText;
    private TextView configSummaryText;
    private TextView codeOutputText;
    private TextView visionResultText;
    private ImageView visionPreview;
    private MaterialButton btnListen;
    private EditText quickCommandInput;
    private EditText autopilotInput;
    private EditText searchQueryInput;
    private EditText codePromptInput;
    private EditText visionPromptInput;
    private EditText memorySearchInput;
    private LinearLayout searchResultsContainer;
    private LinearLayout memoryNotesContainer;
    private LinearLayout chatHistoryContainer;
    private View rootContainer;
    private ImageView bgHoloImage;

    private final View[] tabViews = new View[5];
    private final TextView[] navButtons = new TextView[5];
    private int currentTab = 0;

    private final ExecutorService bg = Executors.newCachedThreadPool();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean cancelAutopilot = new AtomicBoolean(false);
    private List<AiResponse.SearchResult> lastSearchResults = new ArrayList<>();
    private TtsSpeaker localSpeaker;

    private final Runnable statsTick = new Runnable() {
        @Override
        public void run() {
            updateStats();
            handler.postDelayed(this, 4000);
        }
    };

    private final ActivityResultLauncher<String[]> startPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> {
                        if (granted(Manifest.permission.RECORD_AUDIO)) {
                            startNimra();
                        } else {
                            toast("Mic permission required for 24h voice listening.");
                        }
                    });

    private final ActivityResultLauncher<String[]> extraPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> updatePilotReadiness());

    private final ActivityResultLauncher<PickVisualMediaRequest> visionPicker =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    analyzeVisionImage(uri);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        localSpeaker = new TtsSpeaker(this);
        bindViews();
        applyTitleGradient();
        wireNavigation();
        wireCoreControls();
        wirePilotControls();
        wireToolsControls();
        wireMemoryControls();
        wireConfigControls();
    }

    private void bindViews() {
        rootContainer = findViewById(R.id.rootContainer);
        bgHoloImage = findViewById(R.id.bgHoloImage);
        orb = findViewById(R.id.orb);
        waveform = findViewById(R.id.waveform);
        stateLabel = findViewById(R.id.stateLabel);
        enginePill = findViewById(R.id.enginePill);
        userBubble = findViewById(R.id.userBubble);
        replyBubble = findViewById(R.id.replyBubble);
        localAiValue = findViewById(R.id.localAiValue);
        cloudAiValue = findViewById(R.id.cloudAiValue);
        sysValue = findViewById(R.id.sysValue);
        netValue = findViewById(R.id.netValue);
        pilotReadinessText = findViewById(R.id.pilotReadinessText);
        autopilotTimelineText = findViewById(R.id.autopilotTimelineText);
        taskHistoryText = findViewById(R.id.taskHistoryText);
        configSummaryText = findViewById(R.id.configSummaryText);
        codeOutputText = findViewById(R.id.codeOutputText);
        visionResultText = findViewById(R.id.visionResultText);
        visionPreview = findViewById(R.id.visionPreview);
        btnListen = findViewById(R.id.btnListen);
        quickCommandInput = findViewById(R.id.quickCommandInput);
        autopilotInput = findViewById(R.id.autopilotInput);
        searchQueryInput = findViewById(R.id.searchQueryInput);
        codePromptInput = findViewById(R.id.codePromptInput);
        visionPromptInput = findViewById(R.id.visionPromptInput);
        memorySearchInput = findViewById(R.id.memorySearchInput);
        searchResultsContainer = findViewById(R.id.searchResultsContainer);
        memoryNotesContainer = findViewById(R.id.memoryNotesContainer);
        chatHistoryContainer = findViewById(R.id.chatHistoryContainer);

        tabViews[0] = findViewById(R.id.tabCore);
        tabViews[1] = findViewById(R.id.tabPilot);
        tabViews[2] = findViewById(R.id.tabTools);
        tabViews[3] = findViewById(R.id.tabMemory);
        tabViews[4] = findViewById(R.id.tabConfig);

        navButtons[0] = findViewById(R.id.navCore);
        navButtons[1] = findViewById(R.id.navPilot);
        navButtons[2] = findViewById(R.id.navTools);
        navButtons[3] = findViewById(R.id.navMemory);
        navButtons[4] = findViewById(R.id.navConfig);
    }

    private void applyTitleGradient() {
        TextView title = findViewById(R.id.title);
        float w = Math.max(200f, title.getPaint().measureText(title.getText().toString()));
        title.getPaint().setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xFF00E5FF, 0xFF7C8CFF, 0xFFB24DFF}, null, Shader.TileMode.CLAMP));
    }

    private void wireNavigation() {
        for (int i = 0; i < navButtons.length; i++) {
            final int idx = i;
            navButtons[i].setOnClickListener(v -> showTab(idx));
        }
    }

    private void showTab(int index) {
        currentTab = index;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == index ? View.VISIBLE : View.GONE);
            navButtons[i].setTextColor(getColor(i == index ? R.color.cyan : R.color.text_dim));
        }
        if (index == 1) {
            updatePilotReadiness();
            renderTaskHistory();
        } else if (index == 3) {
            renderMemory();
        } else if (index == 4) {
            updateConfigSummary();
        }
    }

    private void wireCoreControls() {
        btnListen.setOnClickListener(v -> toggleListening());
        orb.setOnClickListener(v -> toggleListening());
        findViewById(R.id.btnStopSpeech).setOnClickListener(v -> emergencyStop());
        findViewById(R.id.btnRepeat).setOnClickListener(v -> {
            if (NimraState.isServiceRunning()) {
                startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_REPEAT));
            } else if (localSpeaker != null) {
                localSpeaker.repeatLast(null);
            }
        });
        findViewById(R.id.btnProvidersQuick).setOnClickListener(v ->
                startActivity(new Intent(this, ProvidersActivity.class)));
        findViewById(R.id.cardLocalAi).setOnClickListener(v ->
                startActivity(new Intent(this, ProvidersActivity.class)));
        findViewById(R.id.cardCloudAi).setOnClickListener(v ->
                startActivity(new Intent(this, ProvidersActivity.class)));

        findViewById(R.id.btnSendCommand).setOnClickListener(v -> sendTypedCommand());
        quickCommandInput.setOnEditorActionListener((tv, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTypedCommand();
                return true;
            }
            return false;
        });
    }

    private void wirePilotControls() {
        findViewById(R.id.btnSetup).setOnClickListener(v -> showSetup());
        findViewById(R.id.btnActTorch).setOnClickListener(v -> runQuickCommand("torch on"));
        findViewById(R.id.btnActWifi).setOnClickListener(v -> runQuickCommand("wifi"));
        findViewById(R.id.btnActNotif).setOnClickListener(v -> runQuickCommand("read notifications"));
        findViewById(R.id.btnActScreen).setOnClickListener(v -> runQuickCommand("read this screen"));
        findViewById(R.id.btnActAlarm).setOnClickListener(v -> runQuickCommand("set an alarm for 7 AM"));
        findViewById(R.id.btnActLock).setOnClickListener(v -> runQuickCommand("lock my phone"));

        findViewById(R.id.btnRunAutopilot).setOnClickListener(v -> {
            String cmd = autopilotInput.getText().toString().trim();
            if (cmd.isEmpty()) {
                toast("Enter a multi-step command first.");
                return;
            }
            runAutopilot(cmd);
        });
        findViewById(R.id.btnCancelAutopilot).setOnClickListener(v -> {
            cancelAutopilot.set(true);
            toast("Autopilot cancelled.");
        });
    }

    private void wireToolsControls() {
        findViewById(R.id.btnRunSearch).setOnClickListener(v -> runSearxngSearch());
        findViewById(R.id.btnSummarizeSearch).setOnClickListener(v -> summarizeSearchResults());
        findViewById(R.id.btnRunCode).setOnClickListener(v -> runCodingAssist());
        findViewById(R.id.btnPickVisionImage).setOnClickListener(v ->
                visionPicker.launch(new PickVisualMediaRequest.Builder()
                        .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                        .build()));
    }

    private void wireMemoryControls() {
        findViewById(R.id.btnAddMemory).setOnClickListener(v -> showMemoryDialog(null, ""));
        findViewById(R.id.btnExportMemory).setOnClickListener(v -> {
            String json = MemoryStore.exportJson(this);
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_SUBJECT, "NIMRA AI Local Export")
                    .putExtra(Intent.EXTRA_TEXT, json);
            startActivity(Intent.createChooser(share, "Export NIMRA Data (no API keys)"));
        });
        findViewById(R.id.btnClearMemory).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Clear all history & memories?")
                        .setMessage("This removes saved local chats, notes, and task records. API keys remain untouched.")
                        .setPositiveButton("Clear", (d, w) -> {
                            MemoryStore.clearAll(this);
                            renderMemory();
                            toast("Memory cleared.");
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
        memorySearchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                renderMemory();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    private void wireConfigControls() {
        findViewById(R.id.btnOpenProviders).setOnClickListener(v ->
                startActivity(new Intent(this, ProvidersActivity.class)));
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        applyThemePreference();
        NimraState.addListener(this);
        updateUi();
        updateProviderCards();
        updatePilotReadiness();
        renderTaskHistory();
        if (currentTab == 3) {
            renderMemory();
        }
        if (currentTab == 4) {
            updateConfigSummary();
        }
        handler.post(statsTick);
    }

    @Override
    protected void onStop() {
        NimraState.removeListener(this);
        handler.removeCallbacks(statsTick);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (localSpeaker != null) {
            localSpeaker.shutdown();
            localSpeaker = null;
        }
        bg.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onStateChanged() {
        updateUi();
        renderAutopilotTimeline(NimraState.getCurrentSteps());
    }

    private void applyThemePreference() {
        boolean light = Prefs.lightTheme(this);
        rootContainer.setBackgroundColor(getColor(light ? R.color.light_bg : R.color.nimra_bg));
        bgHoloImage.setAlpha(light ? 0.14f : 0.88f);
    }

    // ---- Voice & Command Execution -------------------------------------

    private void toggleListening() {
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
            startNimra();
        } else {
            startPermLauncher.launch(need.toArray(new String[0]));
        }
    }

    private void startNimra() {
        ContextCompat.startForegroundService(this, new Intent(this, NimraService.class));
    }

    private void emergencyStop() {
        cancelAutopilot.set(true);
        if (localSpeaker != null) {
            localSpeaker.stop();
        }
        if (NimraState.isServiceRunning()) {
            startService(new Intent(this, NimraService.class).setAction(NimraService.ACTION_STOP_SPEAKING));
        }
        NimraState.setState(AssistantState.IDLE);
        toast("Stopped speaking / task cancelled.");
    }

    private void sendTypedCommand() {
        String text = quickCommandInput.getText().toString().trim();
        if (text.isEmpty()) {
            return;
        }
        quickCommandInput.setText("");
        runQuickCommand(text);
    }

    private void runQuickCommand(String cmd) {
        if (NimraState.isServiceRunning()) {
            Intent i = new Intent(this, NimraService.class)
                    .setAction(NimraService.ACTION_TEXT_COMMAND)
                    .putExtra(NimraService.EXTRA_COMMAND, cmd);
            startService(i);
            return;
        }
        NimraState.setUser(cmd);
        NimraState.setState(AssistantState.THINKING);
        bg.execute(() -> {
            CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), cmd);
            final String reply;
            final String engine;
            if (o.handled) {
                reply = o.reply.isEmpty() ? "Action executed." : o.reply;
                engine = "Pilot Mode (Local)";
            } else {
                GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), cmd, new ArrayList<>());
                reply = g.text;
                engine = g.engineLabel;
            }
            MemoryStore.addChat(getApplicationContext(), cmd, reply, engine);
            handler.post(() -> {
                NimraState.setActiveEngine(engine);
                NimraState.setReply(reply);
                NimraState.setState(AssistantState.SPEAKING);
                if (o.approvalAction != null) {
                    new MaterialAlertDialogBuilder(this)
                            .setTitle("Confirm Sensitive Action")
                            .setMessage(reply)
                            .setPositiveButton("Allow", (d, w) -> bg.execute(o.approvalAction))
                            .setNegativeButton("Cancel", null)
                            .show();
                }
                if (localSpeaker != null) {
                    localSpeaker.speak(reply, () -> NimraState.setState(AssistantState.IDLE));
                } else {
                    NimraState.setState(AssistantState.IDLE);
                }
            });
        });
    }

    private void runAutopilot(String command) {
        cancelAutopilot.set(false);
        List<AutopilotPlanner.TaskStep> steps = AutopilotPlanner.plan(command);
        NimraState.setCurrentSteps(steps);
        renderAutopilotTimeline(steps);

        bg.execute(() -> {
            StringBuilder summary = new StringBuilder();
            boolean allOk = true;
            for (AutopilotPlanner.TaskStep step : steps) {
                if (cancelAutopilot.get()) {
                    step.status = AutopilotPlanner.StepStatus.CANCELLED;
                    handler.post(() -> renderAutopilotTimeline(steps));
                    break;
                }
                step.status = AutopilotPlanner.StepStatus.RUNNING;
                handler.post(() -> renderAutopilotTimeline(steps));

                CommandRouter.Outcome o = CommandRouter.route(getApplicationContext(), step.command);
                if (o.approvalAction != null || o.needsUnlock) {
                    step.status = AutopilotPlanner.StepStatus.WAITING_APPROVAL;
                    step.detail = o.reply;
                    summary.append(o.reply).append(' ');
                    allOk = false;
                    handler.post(() -> {
                        renderAutopilotTimeline(steps);
                        toast(o.reply);
                    });
                    break;
                }
                if (o.handled) {
                    step.status = AutopilotPlanner.StepStatus.DONE;
                    step.detail = o.reply;
                    summary.append(o.reply.isEmpty() ? "Done" : o.reply).append(" • ");
                } else {
                    GeminiClient.Reply g = GeminiClient.ask(getApplicationContext(), step.command, new ArrayList<>());
                    step.status = g.ok ? AutopilotPlanner.StepStatus.DONE : AutopilotPlanner.StepStatus.FAILED;
                    step.detail = g.text;
                    summary.append(g.text).append(" • ");
                    allOk = allOk && g.ok;
                }
                handler.post(() -> renderAutopilotTimeline(steps));
                try {
                    Thread.sleep(600L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            MemoryStore.addTask(getApplicationContext(), command, summary.toString().trim(), allOk);
            handler.post(this::renderTaskHistory);
        });
    }

    // ---- Tools: SearXNG, Tabby, Vision ---------------------------------

    private void runSearxngSearch() {
        String q = searchQueryInput.getText().toString().trim();
        if (q.isEmpty()) {
            toast("Enter a search query.");
            return;
        }
        searchResultsContainer.removeAllViews();
        addInfoText(searchResultsContainer, "Searching SearXNG…", R.color.cyan);
        bg.execute(() -> {
            ProviderConfigStore store = new ProviderConfigStore(getApplicationContext());
            SmartAiRouter router = new SmartAiRouter(GeminiClient.registry(), store);
            AiResponse resp = router.route(AiRequest.search(q), null);
            handler.post(() -> {
                searchResultsContainer.removeAllViews();
                if (!resp.ok) {
                    addInfoText(searchResultsContainer, resp.errorMessage + "\nConfigure SearXNG in Providers.", R.color.amber);
                    return;
                }
                lastSearchResults = new ArrayList<>(resp.searchResults);
                addInfoText(searchResultsContainer, resp.text, R.color.emerald);
                for (AiResponse.SearchResult sr : lastSearchResults) {
                    LinearLayout card = new LinearLayout(this);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackgroundResource(R.drawable.bg_input_holo);
                    card.setPadding(24, 18, 24, 18);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = 12;
                    card.setLayoutParams(lp);
                    card.setClickable(true);
                    card.setFocusable(true);
                    card.setOnClickListener(v -> {
                        if (sr.url.startsWith("https://") || sr.url.startsWith("http://")) {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sr.url)));
                        }
                    });

                    TextView title = new TextView(this);
                    title.setText(sr.title);
                    title.setTextColor(getColor(R.color.cyan));
                    title.setTextSize(13f);
                    card.addView(title);

                    if (!sr.snippet.isEmpty()) {
                        TextView snip = new TextView(this);
                        snip.setText(sr.snippet);
                        snip.setTextColor(getColor(R.color.text_white));
                        snip.setTextSize(11f);
                        card.addView(snip);
                    }
                    TextView src = new TextView(this);
                    src.setText(sr.engine + " • " + sr.url);
                    src.setTextColor(getColor(R.color.text_dim));
                    src.setTextSize(10f);
                    card.addView(src);
                    searchResultsContainer.addView(card);
                }
            });
        });
    }

    private void summarizeSearchResults() {
        if (lastSearchResults.isEmpty()) {
            toast("Run a SearXNG search first.");
            return;
        }
        StringBuilder sb = new StringBuilder("Summarize these search results concisely in 3 bullet points:\n");
        for (int i = 0; i < Math.min(lastSearchResults.size(), 5); i++) {
            AiResponse.SearchResult sr = lastSearchResults.get(i);
            sb.append(i + 1).append(". ").append(sr.title).append(" - ").append(sr.snippet).append('\n');
        }
        addInfoText(searchResultsContainer, "Summarizing via Smart AI Router…", R.color.violet);
        bg.execute(() -> {
            GeminiClient.Reply r = GeminiClient.ask(getApplicationContext(), sb.toString(), new ArrayList<>());
            handler.post(() -> addInfoText(searchResultsContainer, "Summary: " + r.text, R.color.text_white));
        });
    }

    private void runCodingAssist() {
        String prompt = codePromptInput.getText().toString().trim();
        if (prompt.isEmpty()) {
            toast("Enter a code prompt or prefix.");
            return;
        }
        codeOutputText.setText("Contacting Tabby / configured code model…");
        bg.execute(() -> {
            ProviderConfigStore store = new ProviderConfigStore(getApplicationContext());
            SmartAiRouter router = new SmartAiRouter(GeminiClient.registry(), store);
            AiResponse resp = router.route(
                    AiRequest.code(prompt, "You are an expert coding assistant. Return clean, accurate code.", null),
                    null);
            handler.post(() -> {
                if (resp.ok) {
                    String tag = resp.providerId != null ? resp.providerId.displayName : "AI";
                    codeOutputText.setText("// via " + tag + "\n" + resp.text);
                } else {
                    codeOutputText.setText(resp.errorMessage);
                }
            });
        });
    }

    private void analyzeVisionImage(Uri uri) {
        visionPreview.setVisibility(View.VISIBLE);
        visionPreview.setImageURI(uri);
        visionResultText.setText("Reading image & routing to Vision-capable model…");
        String q = visionPromptInput.getText().toString().trim();
        final String prompt = q.isEmpty()
                ? "Read any visible text (OCR) and briefly explain what is on this screen or image."
                : q;
        bg.execute(() -> {
            try {
                InputStream is = getContentResolver().openInputStream(uri);
                Bitmap raw = BitmapFactory.decodeStream(is);
                if (is != null) {
                    is.close();
                }
                if (raw == null) {
                    handler.post(() -> visionResultText.setText("Could not decode selected image."));
                    return;
                }
                int max = 768;
                float scale = Math.min(1f, (float) max / Math.max(raw.getWidth(), raw.getHeight()));
                Bitmap scaled = scale < 1f
                        ? Bitmap.createScaledBitmap(raw,
                        Math.max(1, (int) (raw.getWidth() * scale)),
                        Math.max(1, (int) (raw.getHeight() * scale)), true)
                        : raw;
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, baos);
                String b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);

                ProviderConfigStore store = new ProviderConfigStore(getApplicationContext());
                SmartAiRouter router = new SmartAiRouter(GeminiClient.registry(), store);
                AiResponse resp = router.route(AiRequest.vision(prompt, b64, "image/jpeg", null), null);
                handler.post(() -> {
                    if (resp.ok) {
                        String engine = resp.providerId != null ? resp.providerId.displayName : "Vision AI";
                        visionResultText.setText("[" + engine + "]\n" + resp.text);
                        if (localSpeaker != null) {
                            localSpeaker.speak(resp.text, null);
                        }
                    } else {
                        visionResultText.setText(resp.errorMessage
                                + "\nNote: Enable a Vision-capable local server (Ollama/LM Studio) or Cloud Vision provider with consent.");
                    }
                });
            } catch (Exception e) {
                DiagnosticsLog.error("Vision", e.getMessage());
                handler.post(() -> visionResultText.setText("Error reading image: " + e.getMessage()));
            }
        });
    }

    // ---- UI Refreshers -------------------------------------------------

    private void updateUi() {
        boolean on = NimraState.isServiceRunning();
        AssistantState s = on ? NimraState.getState() : AssistantState.IDLE;

        orb.setState(s, on || s != AssistantState.IDLE);
        waveform.setState(s);
        enginePill.setText(NimraState.getActiveEngine());

        int label;
        if (s == AssistantState.LISTENING) {
            label = R.string.state_listening;
        } else if (s == AssistantState.THINKING) {
            label = R.string.state_thinking;
        } else if (s == AssistantState.SPEAKING) {
            label = R.string.state_speaking;
        } else {
            label = on ? R.string.state_idle : R.string.state_off;
        }
        stateLabel.setText(label);

        btnListen.setText(on ? R.string.btn_stop : R.string.btn_start);
        btnListen.setBackgroundTintList(ColorStateList.valueOf(
                getColor(on ? R.color.violet : R.color.cyan)));
        btnListen.setTextColor(getColor(on ? R.color.text_white : R.color.nimra_bg));

        String u = NimraState.getLastUser();
        String r = NimraState.getLastReply();
        userBubble.setVisibility(u.isEmpty() ? View.GONE : View.VISIBLE);
        userBubble.setText("Aap: " + u);
        replyBubble.setVisibility(r.isEmpty() ? View.GONE : View.VISIBLE);
        replyBubble.setText("NIMRA: " + r);
    }

    private void updateProviderCards() {
        ProviderConfigStore store = new ProviderConfigStore(this);
        localAiValue.setText(store.activeLocalSummary());
        cloudAiValue.setText(store.activeCloudSummary());
    }

    private void updateConfigSummary() {
        ProviderConfigStore store = new ProviderConfigStore(this);
        StringBuilder sb = new StringBuilder();
        for (ProviderId id : store.orderedIds()) {
            boolean enabled = store.getConfig(id).enabled;
            String tag = id.local ? "Local" : "Cloud";
            String state = enabled ? (id.requiresKey && !store.hasApiKey(id) ? "No key" : "Enabled") : "Off";
            sb.append("• ").append(id.displayName).append(" (").append(tag).append(") — ")
                    .append(state).append('\n');
        }
        sb.append("\nCloud Processing Consent: ").append(Prefs.cloudConsent(this) ? "ALLOWED" : "OFF");
        configSummaryText.setText(sb.toString().trim());
    }

    private void updatePilotReadiness() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        String s = mark(granted(Manifest.permission.RECORD_AUDIO)) + " Microphone permission\n"
                + mark(NimraAccessibilityService.get() != null) + " Accessibility Service (UI control & Read Screen)\n"
                + mark(NimraNotificationListener.get() != null) + " Notification Access (Read Notifications)\n"
                + mark(Settings.canDrawOverlays(this)) + " Display over other apps\n"
                + mark(battery) + " Battery optimization unrestricted\n"
                + mark(granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.READ_CONTACTS))
                + " Call & Contacts (with voice approval)\n"
                + mark(Prefs.lockScreenSafeOnly(this)) + " Lock-screen Safe Mode active (never bypasses PIN)";
        pilotReadinessText.setText(s);
    }

    private void renderAutopilotTimeline(List<AutopilotPlanner.TaskStep> steps) {
        if (steps == null || steps.isEmpty()) {
            autopilotTimelineText.setText("No multi-step task running.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (AutopilotPlanner.TaskStep st : steps) {
            sb.append(st.index).append(". [").append(st.status).append("] ").append(st.command);
            if (st.needsConfirmation) {
                sb.append(" (approval gate)");
            }
            if (st.detail != null && !st.detail.isEmpty()) {
                sb.append("\n   → ").append(st.detail);
            }
            sb.append('\n');
        }
        autopilotTimelineText.setText(sb.toString().trim());
    }

    private void renderTaskHistory() {
        List<MemoryStore.TaskRecord> tasks = MemoryStore.getTasks(this);
        if (tasks.isEmpty()) {
            taskHistoryText.setText("No completed tasks yet.");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(tasks.size(), 8); i++) {
            MemoryStore.TaskRecord tr = tasks.get(i);
            sb.append(tr.ok ? "✅ " : "⚠️ ").append(tr.command).append('\n');
        }
        taskHistoryText.setText(sb.toString().trim());
    }

    private void renderMemory() {
        memoryNotesContainer.removeAllViews();
        List<MemoryStore.MemoryNote> notes = MemoryStore.getNotes(this);
        if (notes.isEmpty()) {
            addInfoText(memoryNotesContainer, "No saved memories yet. Tap 'Add Memory' to teach NIMRA preferences.", R.color.text_dim);
        } else {
            for (MemoryStore.MemoryNote n : notes) {
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBackgroundResource(R.drawable.bg_glass);
                row.setPadding(24, 14, 16, 14);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = 8;
                row.setLayoutParams(lp);

                TextView tv = new TextView(this);
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                tv.setText(n.text);
                tv.setTextColor(getColor(R.color.text_white));
                tv.setTextSize(12f);
                tv.setMinHeight(48);
                tv.setOnClickListener(v -> showMemoryDialog(n.id, n.text));
                row.addView(tv);

                MaterialButton del = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                del.setText("Del");
                del.setMinimumHeight(48);
                del.setOnClickListener(v -> {
                    MemoryStore.deleteNote(this, n.id);
                    renderMemory();
                });
                row.addView(del);
                memoryNotesContainer.addView(row);
            }
        }

        chatHistoryContainer.removeAllViews();
        String query = memorySearchInput.getText().toString();
        List<MemoryStore.ChatEntry> chats = MemoryStore.getChats(this, query);
        if (chats.isEmpty()) {
            addInfoText(chatHistoryContainer, "No matching chat history.", R.color.text_dim);
        } else {
            for (int i = 0; i < Math.min(chats.size(), 25); i++) {
                MemoryStore.ChatEntry ce = chats.get(i);
                LinearLayout card = new LinearLayout(this);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_input_holo);
                card.setPadding(22, 16, 22, 12);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = 8;
                card.setLayoutParams(lp);

                TextView u = new TextView(this);
                u.setText("You: " + ce.userText);
                u.setTextColor(getColor(R.color.cyan));
                u.setTextSize(12f);
                card.addView(u);

                TextView r = new TextView(this);
                r.setText("NIMRA (" + ce.engine + "): " + ce.replyText);
                r.setTextColor(getColor(R.color.text_white));
                r.setTextSize(11f);
                card.addView(r);

                MaterialButton del = new MaterialButton(this, null, com.google.android.material.R.attr.borderlessButtonStyle);
                del.setText("Delete");
                del.setTextColor(getColor(R.color.rose));
                del.setMinimumHeight(48);
                del.setOnClickListener(v -> {
                    MemoryStore.deleteChat(this, ce.id);
                    renderMemory();
                });
                card.addView(del);
                chatHistoryContainer.addView(card);
            }
        }
    }

    private void showMemoryDialog(String existingId, String initial) {
        EditText input = new EditText(this);
        input.setText(initial);
        input.setHint("e.g. Prefer concise Hindi explanations");
        input.setMinHeight(48);
        new MaterialAlertDialogBuilder(this)
                .setTitle(existingId == null ? "Add Memory" : "Edit Memory")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    MemoryStore.addOrUpdateNote(this, existingId, input.getText().toString());
                    renderMemory();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateStats() {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        int ramUsed = mi.totalMem == 0 ? 0 : (int) (100 - (mi.availMem * 100 / mi.totalMem));

        int battery = -1;
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                battery = level * 100 / scale;
            }
        }
        sysValue.setText("RAM " + ramUsed + "% • Bat " + (battery < 0 ? "—" : battery + "%"));

        String net = "Offline";
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network n = cm.getActiveNetwork();
        if (n != null) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    net = "Wi-Fi Online";
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    net = "Mobile Data";
                } else {
                    net = "Online";
                }
            }
        }
        netValue.setText(net);
    }

    private void showSetup() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        String[] items = {
                mark(granted(Manifest.permission.RECORD_AUDIO)) + "  Mic & Notification permission",
                mark(NimraAccessibilityService.get() != null) + "  Accessibility (Pilot UI control)",
                mark(NimraNotificationListener.get() != null) + "  Notification Access (Read notifications)",
                mark(Settings.canDrawOverlays(this)) + "  Display over other apps",
                mark(battery) + "  Battery: Unrestricted",
                mark(granted(Manifest.permission.CALL_PHONE)
                        && granted(Manifest.permission.READ_CONTACTS)) + "  Call & Contacts permission",
                "ℹ  App Info (Restricted settings)"
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle("NIMRA Pilot Mode Setup")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            List<String> need = new ArrayList<>();
                            need.add(Manifest.permission.RECORD_AUDIO);
                            if (Build.VERSION.SDK_INT >= 33) {
                                need.add(Manifest.permission.POST_NOTIFICATIONS);
                            }
                            extraPermLauncher.launch(need.toArray(new String[0]));
                            break;
                        case 1:
                            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                            break;
                        case 2:
                            startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                            break;
                        case 3:
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                            break;
                        case 4:
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                            break;
                        case 5:
                            extraPermLauncher.launch(new String[]{
                                    Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS});
                            break;
                        default:
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                            break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void addInfoText(LinearLayout parent, String text, int colorRes) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(getColor(colorRes));
        tv.setTextSize(12f);
        tv.setPadding(4, 8, 4, 8);
        parent.addView(tv);
    }

    private boolean granted(String permission) {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private static String mark(boolean ok) {
        return ok ? "✅" : "⬜";
    }

    private void toast(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG).show();
    }
}
