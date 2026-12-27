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
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nimra.ai.ai.AiRequest;
import com.nimra.ai.ai.AiResponse;
import com.nimra.ai.ai.ProviderConfigStore;
import com.nimra.ai.ai.ProviderId;
import com.nimra.ai.ai.SmartAiRouter;
import com.nimra.ai.core.DiagnosticsLog;
import com.nimra.ai.memory.MemoryStore;
import com.nimra.ai.pilot.AutopilotPlanner;
import com.nimra.ai.ui.ThemePreset;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages the slide-up NIMRA Hub drawer (Pilot, Tools, Memory, Config) so MainActivity
 * remains crisp, minimal, and modular while preserving every advanced feature.
 */
final class HubController {

    interface Host {
        void runCommand(String cmd);
        void toggle24hListening();
        void launchVisionPicker();
        void requestExtraPermissions(String[] perms);
        void showToast(String msg);
        void speakText(String text);
    }

    private final AppCompatActivity activity;
    private final Host host;
    private final ExecutorService bg;
    private final Handler handler;
    private final AtomicBoolean cancelAutopilot = new AtomicBoolean(false);

    private final View hubOverlay;
    private final View hubSheet;
    private final View[] tabViews = new View[4];
    private final TextView[] navButtons = new TextView[4];
    private final MaterialButton btnListen;

    private final TextView pilotReadinessText;
    private final TextView autopilotTimelineText;
    private final TextView taskHistoryText;
    private final TextView sysStatsSummary;
    private final TextView configSummaryText;
    private final TextView codeOutputText;
    private final TextView visionResultText;
    private final ImageView visionPreview;
    private final EditText autopilotInput;
    private final EditText searchQueryInput;
    private final EditText codePromptInput;
    private final EditText visionPromptInput;
    private final EditText memorySearchInput;
    private final LinearLayout searchResultsContainer;
    private final LinearLayout memoryNotesContainer;
    private final LinearLayout memoryChatContainer;

    private List<AiResponse.SearchResult> lastSearchResults = new ArrayList<>();
    private int currentTab = 0;

    HubController(AppCompatActivity activity, Host host, ExecutorService bg, Handler handler) {
        this.activity = activity;
        this.host = host;
        this.bg = bg;
        this.handler = handler;

        hubOverlay = activity.findViewById(R.id.hubOverlay);
        hubSheet = activity.findViewById(R.id.hubSheet);
        btnListen = activity.findViewById(R.id.btnListen);

        tabViews[0] = activity.findViewById(R.id.tabPilot);
        tabViews[1] = activity.findViewById(R.id.tabTools);
        tabViews[2] = activity.findViewById(R.id.tabMemory);
        tabViews[3] = activity.findViewById(R.id.tabConfig);

        navButtons[0] = activity.findViewById(R.id.navPilot);
        navButtons[1] = activity.findViewById(R.id.navTools);
        navButtons[2] = activity.findViewById(R.id.navMemory);
        navButtons[3] = activity.findViewById(R.id.navConfig);

        pilotReadinessText = activity.findViewById(R.id.pilotReadinessText);
        autopilotTimelineText = activity.findViewById(R.id.autopilotTimelineText);
        taskHistoryText = activity.findViewById(R.id.taskHistoryText);
        sysStatsSummary = activity.findViewById(R.id.sysStatsSummary);
        configSummaryText = activity.findViewById(R.id.configSummaryText);
        codeOutputText = activity.findViewById(R.id.codeOutputText);
        visionResultText = activity.findViewById(R.id.visionResultText);
        visionPreview = activity.findViewById(R.id.visionPreview);
        autopilotInput = activity.findViewById(R.id.autopilotInput);
        searchQueryInput = activity.findViewById(R.id.searchQueryInput);
        codePromptInput = activity.findViewById(R.id.codePromptInput);
        visionPromptInput = activity.findViewById(R.id.visionPromptInput);
        memorySearchInput = activity.findViewById(R.id.memorySearchInput);
        searchResultsContainer = activity.findViewById(R.id.searchResultsContainer);
        memoryNotesContainer = activity.findViewById(R.id.memoryNotesContainer);
        memoryChatContainer = activity.findViewById(R.id.memoryChatContainer);

        wire();
    }

    private void wire() {
        hubOverlay.setOnClickListener(v -> close());
        activity.findViewById(R.id.btnCloseHub).setOnClickListener(v -> close());
        btnListen.setOnClickListener(v -> host.toggle24hListening());

        for (int i = 0; i < navButtons.length; i++) {
            final int idx = i;
            navButtons[i].setOnClickListener(v -> showTab(idx));
        }

        // Pilot tab
        activity.findViewById(R.id.btnSetup).setOnClickListener(v -> showSetupDialog());
        activity.findViewById(R.id.btnActTorch).setOnClickListener(v -> host.runCommand("torch on"));
        activity.findViewById(R.id.btnActWifi).setOnClickListener(v -> host.runCommand("wifi"));
        activity.findViewById(R.id.btnActNotif).setOnClickListener(v -> host.runCommand("read notifications"));
        activity.findViewById(R.id.btnActScreen).setOnClickListener(v -> host.runCommand("read this screen"));
        activity.findViewById(R.id.btnActAlarm).setOnClickListener(v -> host.runCommand("set an alarm for 7 AM"));
        activity.findViewById(R.id.btnActLock).setOnClickListener(v -> host.runCommand("lock my phone"));

        activity.findViewById(R.id.btnRunAutopilot).setOnClickListener(v -> {
            String cmd = autopilotInput.getText().toString().trim();
            if (cmd.isEmpty()) {
                host.showToast("Enter a multi-step command first.");
                return;
            }
            runAutopilot(cmd);
        });
        activity.findViewById(R.id.btnCancelAutopilot).setOnClickListener(v -> {
            cancelAutopilot.set(true);
            host.showToast("Autopilot cancelled.");
        });

        // Tools tab
        activity.findViewById(R.id.btnRunSearch).setOnClickListener(v -> runSearxngSearch());
        activity.findViewById(R.id.btnSummarizeSearch).setOnClickListener(v -> summarizeSearchResults());
        activity.findViewById(R.id.btnRunCode).setOnClickListener(v -> runCodingAssist());
        activity.findViewById(R.id.btnPickVisionImage).setOnClickListener(v -> host.launchVisionPicker());

        // Memory tab
        activity.findViewById(R.id.btnAddMemory).setOnClickListener(v -> showMemoryDialog(null, ""));
        activity.findViewById(R.id.btnExportMemory).setOnClickListener(v -> {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_SUBJECT, "NIMRA AI Local Export")
                    .putExtra(Intent.EXTRA_TEXT, MemoryStore.exportJson(activity));
            activity.startActivity(Intent.createChooser(share, "Export NIMRA Data (no API keys)"));
        });
        activity.findViewById(R.id.btnClearMemory).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(activity)
                        .setTitle("Clear all history & memories?")
                        .setMessage("Removes saved local chats, notes, and task records. API keys remain untouched.")
                        .setPositiveButton("Clear", (d, w) -> {
                            MemoryStore.clearAll(activity);
                            renderMemory();
                            host.showToast("Memory cleared.");
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
        memorySearchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { renderMemory(); }
            @Override public void afterTextChanged(Editable s) {}
        });

        // Config tab
        activity.findViewById(R.id.btnOpenLookTheme).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, LookThemeActivity.class)));
        activity.findViewById(R.id.btnOpenProviders).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, ProvidersActivity.class)));
        activity.findViewById(R.id.btnOpenFullSettings).setOnClickListener(v ->
                activity.startActivity(new Intent(activity, SettingsActivity.class)));
    }

    boolean isOpen() {
        return hubOverlay.getVisibility() == View.VISIBLE;
    }

    void open(int tabIndex) {
        applyTheme(ThemePreset.currentAccent(activity));
        hubOverlay.setVisibility(View.VISIBLE);
        showTab(tabIndex);
        updateListenButton();
    }

    void close() {
        hubOverlay.setVisibility(View.GONE);
    }

    void applyTheme(ThemePreset.AccentColor accent) {
        float d = activity.getResources().getDisplayMetrics().density;
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setShape(GradientDrawable.RECTANGLE);
        sheetBg.setCornerRadii(new float[]{28 * d, 28 * d, 28 * d, 28 * d, 0, 0, 0, 0});
        sheetBg.setColor((accent.bg & 0x00FFFFFF) | 0xF0000000);
        sheetBg.setStroke(Math.round(d), accent.border);
        hubSheet.setBackground(sheetBg);

        btnListen.setBackgroundTintList(ColorStateList.valueOf(accent.primary));
        btnListen.setTextColor(accent.bg);
        for (int i = 0; i < navButtons.length; i++) {
            navButtons[i].setTextColor(i == currentTab ? accent.primary : 0xFF9EB0C7);
        }
    }

    void updateListenButton() {
        boolean on = NimraState.isServiceRunning();
        ThemePreset.AccentColor accent = ThemePreset.currentAccent(activity);
        btnListen.setText(on ? "Stop 24h" : "24h Listen");
        btnListen.setBackgroundTintList(ColorStateList.valueOf(on ? 0xFFFF4F7B : accent.primary));
        btnListen.setTextColor(on ? 0xFFFFFFFF : accent.bg);
    }

    void showTab(int index) {
        currentTab = Math.max(0, Math.min(3, index));
        ThemePreset.AccentColor accent = ThemePreset.currentAccent(activity);
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setVisibility(i == currentTab ? View.VISIBLE : View.GONE);
            navButtons[i].setTextColor(i == currentTab ? accent.primary : 0xFF9EB0C7);
        }
        if (currentTab == 0) {
            updatePilotReadiness();
            renderTaskHistory();
            renderTimeline(NimraState.getCurrentSteps());
        } else if (currentTab == 2) {
            renderMemory();
        } else if (currentTab == 3) {
            updateConfigSummary();
        }
    }

    void renderTimeline(List<AutopilotPlanner.TaskStep> steps) {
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

    void updatePilotReadiness() {
        PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
        String s = mark(granted(Manifest.permission.RECORD_AUDIO)) + " Microphone permission\n"
                + mark(NimraAccessibilityService.get() != null) + " Accessibility Service (UI control & Read Screen)\n"
                + mark(NimraNotificationListener.get() != null) + " Notification Access (Read Notifications)\n"
                + mark(Settings.canDrawOverlays(activity)) + " Display over other apps\n"
                + mark(battery) + " Battery optimization unrestricted\n"
                + mark(granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.READ_CONTACTS))
                + " Call & Contacts (with voice approval)\n"
                + mark(Prefs.lockScreenSafeOnly(activity)) + " Lock-screen Safe Mode active";
        pilotReadinessText.setText(s);
    }

    void analyzeVisionImage(Uri uri) {
        open(1);
        visionPreview.setVisibility(View.VISIBLE);
        visionPreview.setImageURI(uri);
        visionResultText.setText("Reading image & routing to Vision-capable model…");
        String q = visionPromptInput.getText().toString().trim();
        final String prompt = q.isEmpty()
                ? "Read any visible text (OCR) and briefly explain what is on this screen or image."
                : q;
        bg.execute(() -> {
            try {
                InputStream is = activity.getContentResolver().openInputStream(uri);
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

                ProviderConfigStore store = new ProviderConfigStore(activity.getApplicationContext());
                SmartAiRouter router = new SmartAiRouter(GeminiClient.registry(), store);
                AiResponse resp = router.route(AiRequest.vision(prompt, b64, "image/jpeg", null), null);
                handler.post(() -> {
                    if (resp.ok) {
                        String engine = resp.providerId != null ? resp.providerId.displayName : "Vision AI";
                        visionResultText.setText("[" + engine + "]\n" + resp.text);
                        host.speakText(resp.text);
                    } else {
                        visionResultText.setText(resp.errorMessage
                                + "\nConfigure a Vision model in AI Providers (with Cloud Consent if remote).");
                    }
                });
            } catch (Exception e) {
                DiagnosticsLog.error("Vision", e.getMessage());
                handler.post(() -> visionResultText.setText("Error reading image: " + e.getMessage()));
            }
        });
    }

    void cancelAutopilotTask() {
        cancelAutopilot.set(true);
    }

    private void runAutopilot(String command) {
        cancelAutopilot.set(false);
        List<AutopilotPlanner.TaskStep> steps = AutopilotPlanner.plan(command);
        NimraState.setCurrentSteps(steps);
        renderTimeline(steps);

        bg.execute(() -> {
            StringBuilder summary = new StringBuilder();
            boolean allOk = true;
            for (AutopilotPlanner.TaskStep step : steps) {
                if (cancelAutopilot.get()) {
                    step.status = AutopilotPlanner.StepStatus.CANCELLED;
                    handler.post(() -> renderTimeline(steps));
                    break;
                }
                step.status = AutopilotPlanner.StepStatus.RUNNING;
                handler.post(() -> renderTimeline(steps));

                CommandRouter.Outcome o = CommandRouter.route(activity.getApplicationContext(), step.command);
                if (o.approvalAction != null || o.needsUnlock || o.needsAccessibility) {
                    step.status = AutopilotPlanner.StepStatus.WAITING_APPROVAL;
                    step.detail = o.reply;
                    summary.append(o.reply).append(' ');
                    allOk = false;
                    handler.post(() -> {
                        renderTimeline(steps);
                        host.showToast(o.reply);
                    });
                    break;
                }
                if (o.handled) {
                    step.status = AutopilotPlanner.StepStatus.DONE;
                    step.detail = o.reply;
                    summary.append(o.reply.isEmpty() ? "Done" : o.reply).append(" • ");
                } else {
                    GeminiClient.Reply g = GeminiClient.ask(activity.getApplicationContext(), step.command, new ArrayList<>());
                    step.status = g.ok ? AutopilotPlanner.StepStatus.DONE : AutopilotPlanner.StepStatus.FAILED;
                    step.detail = g.text;
                    summary.append(g.text).append(" • ");
                    allOk = allOk && g.ok;
                }
                handler.post(() -> renderTimeline(steps));
                try {
                    Thread.sleep(550L);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
            MemoryStore.addTask(activity.getApplicationContext(), command, summary.toString().trim(), allOk);
            handler.post(this::renderTaskHistory);
        });
    }

    private void runSearxngSearch() {
        String q = searchQueryInput.getText().toString().trim();
        if (q.isEmpty()) {
            host.showToast("Enter a search query.");
            return;
        }
        searchResultsContainer.removeAllViews();
        addInfoText(searchResultsContainer, "Searching SearXNG…", R.color.cyan);
        bg.execute(() -> {
            ProviderConfigStore store = new ProviderConfigStore(activity.getApplicationContext());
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
                    LinearLayout card = new LinearLayout(activity);
                    card.setOrientation(LinearLayout.VERTICAL);
                    card.setBackgroundResource(R.drawable.bg_input_holo);
                    card.setPadding(24, 18, 24, 18);
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    lp.topMargin = 10;
                    card.setLayoutParams(lp);
                    card.setOnClickListener(v -> {
                        if (sr.url.startsWith("https://") || sr.url.startsWith("http://")) {
                            activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(sr.url)));
                        }
                    });
                    TextView title = new TextView(activity);
                    title.setText(sr.title);
                    title.setTextColor(activity.getColor(R.color.cyan));
                    title.setTextSize(13f);
                    card.addView(title);
                    if (!sr.snippet.isEmpty()) {
                        TextView snip = new TextView(activity);
                        snip.setText(sr.snippet);
                        snip.setTextColor(activity.getColor(R.color.text_white));
                        snip.setTextSize(11f);
                        card.addView(snip);
                    }
                    TextView src = new TextView(activity);
                    src.setText(sr.engine + " • " + sr.url);
                    src.setTextColor(activity.getColor(R.color.text_dim));
                    src.setTextSize(10f);
                    card.addView(src);
                    searchResultsContainer.addView(card);
                }
            });
        });
    }

    private void summarizeSearchResults() {
        if (lastSearchResults.isEmpty()) {
            host.showToast("Run a SearXNG search first.");
            return;
        }
        StringBuilder sb = new StringBuilder("Summarize these search results concisely in 3 bullet points:\n");
        for (int i = 0; i < Math.min(lastSearchResults.size(), 5); i++) {
            AiResponse.SearchResult sr = lastSearchResults.get(i);
            sb.append(i + 1).append(". ").append(sr.title).append(" - ").append(sr.snippet).append('\n');
        }
        addInfoText(searchResultsContainer, "Summarizing via Smart AI Router…", R.color.violet);
        bg.execute(() -> {
            GeminiClient.Reply r = GeminiClient.ask(activity.getApplicationContext(), sb.toString(), new ArrayList<>());
            handler.post(() -> addInfoText(searchResultsContainer, "Summary: " + r.text, R.color.text_white));
        });
    }

    private void runCodingAssist() {
        String prompt = codePromptInput.getText().toString().trim();
        if (prompt.isEmpty()) {
            host.showToast("Enter a code prompt or prefix.");
            return;
        }
        codeOutputText.setText("Contacting Tabby / configured code model…");
        bg.execute(() -> {
            ProviderConfigStore store = new ProviderConfigStore(activity.getApplicationContext());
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

    private void renderTaskHistory() {
        List<MemoryStore.TaskRecord> tasks = MemoryStore.getTasks(activity);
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
        List<MemoryStore.MemoryNote> notes = MemoryStore.getNotes(activity);
        if (notes.isEmpty()) {
            addInfoText(memoryNotesContainer, "No saved memories yet.", R.color.text_dim);
        } else {
            for (MemoryStore.MemoryNote n : notes) {
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setBackgroundResource(R.drawable.bg_glass);
                row.setPadding(24, 12, 14, 12);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = 8;
                row.setLayoutParams(lp);

                TextView tv = new TextView(activity);
                tv.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                tv.setText(n.text);
                tv.setTextColor(activity.getColor(R.color.text_white));
                tv.setTextSize(12f);
                tv.setMinHeight(48);
                tv.setOnClickListener(v -> showMemoryDialog(n.id, n.text));
                row.addView(tv);

                MaterialButton del = new MaterialButton(activity, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                del.setText("Del");
                del.setMinimumHeight(48);
                del.setOnClickListener(v -> {
                    MemoryStore.deleteNote(activity, n.id);
                    renderMemory();
                });
                row.addView(del);
                memoryNotesContainer.addView(row);
            }
        }

        memoryChatContainer.removeAllViews();
        List<MemoryStore.ChatEntry> chats = MemoryStore.getChats(activity, memorySearchInput.getText().toString());
        if (chats.isEmpty()) {
            addInfoText(memoryChatContainer, "No matching chat history.", R.color.text_dim);
        } else {
            for (int i = 0; i < Math.min(chats.size(), 25); i++) {
                MemoryStore.ChatEntry ce = chats.get(i);
                LinearLayout card = new LinearLayout(activity);
                card.setOrientation(LinearLayout.VERTICAL);
                card.setBackgroundResource(R.drawable.bg_input_holo);
                card.setPadding(22, 14, 22, 10);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.topMargin = 8;
                card.setLayoutParams(lp);

                TextView u = new TextView(activity);
                u.setText("You: " + ce.userText);
                u.setTextColor(activity.getColor(R.color.cyan));
                u.setTextSize(12f);
                card.addView(u);

                TextView r = new TextView(activity);
                r.setText("NIMRA (" + ce.engine + "): " + ce.replyText);
                r.setTextColor(activity.getColor(R.color.text_white));
                r.setTextSize(11f);
                card.addView(r);

                MaterialButton del = new MaterialButton(activity, null, com.google.android.material.R.attr.borderlessButtonStyle);
                del.setText("Delete");
                del.setTextColor(activity.getColor(R.color.rose));
                del.setMinimumHeight(48);
                del.setOnClickListener(v -> {
                    MemoryStore.deleteChat(activity, ce.id);
                    renderMemory();
                });
                card.addView(del);
                memoryChatContainer.addView(card);
            }
        }
    }

    private void showMemoryDialog(String existingId, String initial) {
        EditText input = new EditText(activity);
        input.setText(initial);
        input.setHint("e.g. Prefer concise Hindi explanations");
        input.setMinHeight(48);
        new MaterialAlertDialogBuilder(activity)
                .setTitle(existingId == null ? "Add Memory" : "Edit Memory")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    MemoryStore.addOrUpdateNote(activity, existingId, input.getText().toString());
                    renderMemory();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateConfigSummary() {
        ActivityManager am = (ActivityManager) activity.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        int ramUsed = mi.totalMem == 0 ? 0 : (int) (100 - (mi.availMem * 100 / mi.totalMem));
        int battery = -1;
        Intent b = activity.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scl = b.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (lvl >= 0 && scl > 0) battery = lvl * 100 / scl;
        }
        String net = "Offline";
        ConnectivityManager cm = (ConnectivityManager) activity.getSystemService(Context.CONNECTIVITY_SERVICE);
        Network n = cm.getActiveNetwork();
        if (n != null) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                net = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi Online"
                        : caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "Mobile Data" : "Online";
            }
        }
        sysStatsSummary.setText("RAM " + ramUsed + "% • Battery " + (battery < 0 ? "—" : battery + "%") + " • " + net);

        ProviderConfigStore store = new ProviderConfigStore(activity);
        StringBuilder sb = new StringBuilder();
        for (ProviderId id : store.orderedIds()) {
            boolean enabled = store.getConfig(id).enabled;
            String state = enabled ? (id.requiresKey && !store.hasApiKey(id) ? "No key" : "Enabled") : "Off";
            sb.append("• ").append(id.displayName).append(" (").append(id.local ? "Local" : "Cloud").append(") — ")
                    .append(state).append('\n');
        }
        sb.append("\nCloud Consent: ").append(Prefs.cloudConsent(activity) ? "ALLOWED" : "OFF");
        configSummaryText.setText(sb.toString().trim());
    }

    private void showSetupDialog() {
        PowerManager pm = (PowerManager) activity.getSystemService(Context.POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(activity.getPackageName());
        String[] items = {
                mark(granted(Manifest.permission.RECORD_AUDIO)) + "  Mic & Notification permission",
                mark(NimraAccessibilityService.get() != null) + "  Accessibility (Pilot UI control)",
                mark(NimraNotificationListener.get() != null) + "  Notification Access (Read notifications)",
                mark(Settings.canDrawOverlays(activity)) + "  Display over other apps",
                mark(battery) + "  Battery: Unrestricted",
                mark(granted(Manifest.permission.CALL_PHONE) && granted(Manifest.permission.READ_CONTACTS))
                        + "  Call & Contacts permission",
                "ℹ  App Info (Restricted settings)"
        };
        new MaterialAlertDialogBuilder(activity)
                .setTitle("NIMRA Pilot Mode Setup")
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            List<String> need = new ArrayList<>();
                            need.add(Manifest.permission.RECORD_AUDIO);
                            if (Build.VERSION.SDK_INT >= 33) {
                                need.add(Manifest.permission.POST_NOTIFICATIONS);
                            }
                            host.requestExtraPermissions(need.toArray(new String[0]));
                            break;
                        case 1:
                            activity.startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                            break;
                        case 2:
                            activity.startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
                            break;
                        case 3:
                            activity.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + activity.getPackageName())));
                            break;
                        case 4:
                            activity.startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                            break;
                        case 5:
                            host.requestExtraPermissions(new String[]{
                                    Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS});
                            break;
                        default:
                            activity.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + activity.getPackageName())));
                            break;
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void addInfoText(LinearLayout parent, String text, int colorRes) {
        TextView tv = new TextView(activity);
        tv.setText(text);
        tv.setTextColor(activity.getColor(colorRes));
        tv.setTextSize(12f);
        tv.setPadding(4, 8, 4, 8);
        parent.addView(tv);
    }

    private boolean granted(String perm) {
        return ContextCompat.checkSelfPermission(activity, perm) == PackageManager.PERMISSION_GRANTED;
    }

    private static String mark(boolean ok) {
        return ok ? "✅" : "⬜";
    }
}
