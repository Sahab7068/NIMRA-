package com.nimra.ai;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nimra.ai.ai.AiProviderAdapter;
import com.nimra.ai.ai.ProviderConfig;
import com.nimra.ai.ai.ProviderConfigStore;
import com.nimra.ai.ai.ProviderId;
import com.nimra.ai.core.DiagnosticsLog;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * AI Providers & API Management Dashboard.
 * Configures all 7 Local/Self-Hosted servers + all 7 Cloud AI providers with:
 * - Enable/Disable toggle & Priority reordering for SmartAiRouter
 * - Server URL / Port config (local) or Keystore-encrypted API Key Show/Hide/Save/Remove (cloud)
 * - Live Test Connection & Model Detection dialog
 * - Honest Free/Paid billing badge & Setup/Download instructions
 */
public class ProvidersActivity extends AppCompatActivity {

    private LinearLayout container;
    private ProviderConfigStore store;
    private final ExecutorService bg = Executors.newCachedThreadPool();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_providers);
        store = new ProviderConfigStore(this);
        container = findViewById(R.id.providersContainer);
        findViewById(R.id.btnBackProviders).setOnClickListener(v -> finish());
        render();
    }

    @Override
    protected void onDestroy() {
        bg.shutdownNow();
        super.onDestroy();
    }

    private void render() {
        container.removeAllViews();

        // Explicit Cloud Processing Consent Banner
        LinearLayout consentBanner = new LinearLayout(this);
        consentBanner.setOrientation(LinearLayout.VERTICAL);
        consentBanner.setBackgroundResource(R.drawable.bg_glass_violet);
        consentBanner.setPadding(28, 22, 28, 22);
        LinearLayout.LayoutParams cbp = lp(0, 14);
        consentBanner.setLayoutParams(cbp);

        SwitchCompat consentSwitch = new SwitchCompat(this);
        consentSwitch.setText("Allow Cloud AI fallback (requires explicit consent)");
        consentSwitch.setTextColor(getColor(R.color.text_white));
        consentSwitch.setMinHeight(48);
        consentSwitch.setChecked(Prefs.cloudConsent(this));
        consentSwitch.setOnCheckedChangeListener((b, checked) -> {
            Prefs.setCloudConsent(this, checked);
            DiagnosticsLog.info("Privacy", "Cloud AI consent set to " + checked);
        });
        consentBanner.addView(consentSwitch);

        TextView note = new TextView(this);
        note.setText("Local AI is always tried first. Cloud APIs are only used when enabled AND consented above. Free-tier quotas are limited; paid models may charge money.");
        note.setTextColor(getColor(R.color.text_dim));
        note.setTextSize(11f);
        consentBanner.addView(note);
        container.addView(consentBanner);

        List<ProviderId> order = store.orderedIds();
        for (int i = 0; i < order.size(); i++) {
            container.addView(buildProviderCard(order.get(i), i + 1));
        }
    }

    private LinearLayout buildProviderCard(ProviderId id, int rank) {
        ProviderConfig cfg = store.getConfig(id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(id.local ? R.drawable.bg_glass : R.drawable.bg_glass_violet);
        card.setPadding(26, 22, 26, 22);
        card.setLayoutParams(lp(0, 12));

        // Header row: Name + Switch
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        TextView title = new TextView(this);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        title.setText("#" + rank + "  " + id.displayName + (id.local ? "  [LOCAL]" : "  [CLOUD]"));
        title.setTextColor(getColor(id.local ? R.color.emerald : R.color.cyan));
        title.setTextSize(14f);
        header.addView(title);

        SwitchCompat toggle = new SwitchCompat(this);
        toggle.setMinHeight(48);
        toggle.setChecked(cfg.enabled);
        toggle.setOnCheckedChangeListener((b, on) -> store.setEnabled(id, on));
        header.addView(toggle);
        card.addView(header);

        // Billing label (honest free vs paid)
        TextView billing = new TextView(this);
        billing.setText(id.billingLabel);
        billing.setTextColor(getColor(id.local ? R.color.text_dim : R.color.amber));
        billing.setTextSize(11f);
        card.addView(billing);

        // Priority reorder row
        LinearLayout prioRow = new LinearLayout(this);
        prioRow.setOrientation(LinearLayout.HORIZONTAL);
        MaterialButton up = outlineBtn("↑ Move Up");
        up.setOnClickListener(v -> {
            store.movePriority(id, true);
            render();
        });
        MaterialButton down = outlineBtn("↓ Move Down");
        down.setOnClickListener(v -> {
            store.movePriority(id, false);
            render();
        });
        prioRow.addView(up, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        prioRow.addView(down, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        card.addView(prioRow);

        // URL / Port inputs (for local servers)
        EditText urlInput = null;
        EditText portInput = null;
        if (id.local) {
            urlInput = makeInput("Server URL (e.g. " + id.defaultBaseUrl + ")", cfg.baseUrl, false);
            card.addView(urlInput);
            portInput = makeInput("Port (default " + id.defaultPort + ")", String.valueOf(cfg.port), false);
            portInput.setInputType(InputType.TYPE_CLASS_NUMBER);
            card.addView(portInput);
        }

        // Model input
        final EditText modelInput = makeInput("Model name", cfg.model, false);
        card.addView(modelInput);

        // API key input (for cloud providers, masked & encrypted in Android Keystore)
        EditText keyInput = null;
        if (id.requiresKey) {
            TextView keyStatus = new TextView(this);
            keyStatus.setText("Saved key: " + store.getMaskedKey(id) + " (Android Keystore AES-256)");
            keyStatus.setTextColor(getColor(store.hasApiKey(id) ? R.color.emerald : R.color.text_dim));
            keyStatus.setTextSize(11f);
            card.addView(keyStatus);

            keyInput = makeInput("Enter new API key / token", "", true);
            card.addView(keyInput);

            final EditText fKey = keyInput;
            LinearLayout keyBtns = new LinearLayout(this);
            keyBtns.setOrientation(LinearLayout.HORIZONTAL);
            MaterialButton showHide = outlineBtn("Show/Hide");
            showHide.setOnClickListener(v -> {
                boolean isPw = (fKey.getInputType() & InputType.TYPE_TEXT_VARIATION_PASSWORD) != 0;
                fKey.setInputType(isPw
                        ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            });
            MaterialButton removeKey = outlineBtn("Remove Key");
            removeKey.setTextColor(getColor(R.color.rose));
            removeKey.setOnClickListener(v -> {
                store.removeApiKey(id);
                render();
                toast(id.displayName + " key removed.");
            });
            keyBtns.addView(showHide, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            keyBtns.addView(removeKey, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            card.addView(keyBtns);
        }

        // Status readout
        TextView statusText = new TextView(this);
        String lastErr = store.getLastError(id);
        statusText.setText("Status: " + store.getLastStatus(id)
                + (lastErr.isEmpty() ? "" : "\n" + lastErr));
        statusText.setTextColor(getColor(lastErr.isEmpty() ? R.color.text_dim : R.color.amber));
        statusText.setTextSize(11f);
        card.addView(statusText);

        // Action row: Save | Test & Models | Setup Guide
        final EditText fUrl = urlInput;
        final EditText fPort = portInput;
        final EditText fKey = keyInput;

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);

        MaterialButton btnSave = primaryBtn("Save");
        btnSave.setOnClickListener(v -> {
            saveFields(id, toggle.isChecked(), fUrl, fPort, modelInput, fKey, cfg.priority);
            toast(id.displayName + " saved.");
            render();
        });

        MaterialButton btnTest = outlineBtn("Test / Models");
        btnTest.setOnClickListener(v -> {
            saveFields(id, toggle.isChecked(), fUrl, fPort, modelInput, fKey, cfg.priority);
            statusText.setText("Testing connection…");
            statusText.setTextColor(getColor(R.color.cyan));
            bg.execute(() -> {
                AiProviderAdapter adapter = GeminiClient.registry().get(id);
                ProviderConfig.TestResult res = adapter.testConnection(store.getConfig(id));
                store.saveLastStatus(id,
                        res.ok ? "Online (" + res.latencyMs + "ms)" : "Offline / Error",
                        res.ok ? "" : res.message);
                DiagnosticsLog.info("Test", id.displayName + ": " + res.message);
                main.post(() -> {
                    statusText.setText("Status: " + (res.ok ? "Online (" + res.latencyMs + "ms)" : "Error")
                            + "\n" + res.message);
                    statusText.setTextColor(getColor(res.ok ? R.color.emerald : R.color.rose));
                    if (res.ok && !res.detectedModels.isEmpty()) {
                        String[] arr = res.detectedModels.toArray(new String[0]);
                        new MaterialAlertDialogBuilder(this)
                                .setTitle("Select Detected Model (" + id.displayName + ")")
                                .setItems(arr, (d, which) -> {
                                    modelInput.setText(arr[which]);
                                    store.setModel(id, arr[which]);
                                    toast("Model set: " + arr[which]);
                                })
                                .setNegativeButton("Keep current", null)
                                .show();
                    }
                });
            });
        });

        MaterialButton btnGuide = outlineBtn("Setup");
        btnGuide.setOnClickListener(v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle(id.displayName + " Setup Guide")
                        .setMessage(id.installHint + "\n\nBilling: " + id.billingLabel + "\nDocs: " + id.docsUrl)
                        .setPositiveButton("Open Docs", (d, w) ->
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(id.docsUrl))))
                        .setNegativeButton("Close", null)
                        .show());

        actions.addView(btnSave, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actions.addView(btnTest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f));
        actions.addView(btnGuide, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.9f));
        card.addView(actions);

        return card;
    }

    private void saveFields(
            ProviderId id,
            boolean enabled,
            EditText urlInput,
            EditText portInput,
            EditText modelInput,
            EditText keyInput,
            int priority
    ) {
        String url = urlInput != null ? urlInput.getText().toString().trim() : id.defaultBaseUrl;
        int port = id.defaultPort;
        if (portInput != null) {
            try {
                port = Integer.parseInt(portInput.getText().toString().trim());
            } catch (NumberFormatException ignored) {
                port = id.defaultPort;
            }
        }
        String model = modelInput.getText().toString().trim();
        store.saveConfig(id, enabled, url, port, model, priority);
        if (keyInput != null) {
            String newKey = keyInput.getText().toString().trim();
            if (!newKey.isEmpty()) {
                store.saveApiKey(id, newKey);
                keyInput.setText("");
            }
        }
    }

    private EditText makeInput(String hint, String text, boolean password) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(text);
        et.setTextColor(getColor(R.color.text_white));
        et.setHintTextColor(getColor(R.color.text_dim));
        et.setTextSize(12f);
        et.setMinHeight(48);
        et.setBackgroundResource(R.drawable.bg_input_holo);
        et.setPadding(22, 12, 22, 12);
        if (password) {
            et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        }
        et.setLayoutParams(lp(0, 8));
        return et;
    }

    private MaterialButton outlineBtn(String label) {
        MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(label);
        b.setTextSize(11f);
        b.setTextColor(getColor(R.color.cyan));
        b.setMinimumHeight(48);
        return b;
    }

    private MaterialButton primaryBtn(String label) {
        MaterialButton b = new MaterialButton(this);
        b.setText(label);
        b.setTextSize(11f);
        b.setMinimumHeight(48);
        return b;
    }

    private LinearLayout.LayoutParams lp(int top, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.topMargin = top;
        p.bottomMargin = bottom;
        return p;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
