package com.nimra.ai;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.nimra.ai.core.DiagnosticsLog;
import com.nimra.ai.memory.MemoryStore;
import com.nimra.ai.security.SecureStore;

import java.util.List;

/**
 * Complete 18-section futuristic NIMRA AI Settings Dashboard.
 */
public class SettingsActivity extends AppCompatActivity {

    private LinearLayout container;
    private TtsSpeaker testSpeaker;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        testSpeaker = new TtsSpeaker(this);
        container = findViewById(R.id.settingsContainer);
        findViewById(R.id.btnBackSettings).setOnClickListener(v -> finish());
        buildSections();
    }

    @Override
    protected void onDestroy() {
        if (testSpeaker != null) {
            testSpeaker.shutdown();
            testSpeaker = null;
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (container != null) {
            buildSections();
        }
    }

    private void buildSections() {
        container.removeAllViews();

        // 0. Look and theme (Neural orb, Web orb, Humanoid + 7 glowing colours)
        LinearLayout lookCard = addSection("Look and theme", R.drawable.bg_glass_violet);
        String lookLabel = com.nimra.ai.ui.ThemePreset.currentLook(this).title;
        String accentLabel = com.nimra.ai.ui.ThemePreset.currentAccent(this).label;
        addText(lookCard, "Current: " + lookLabel + " • " + accentLabel
                + "\nSwitch between Neural orb, Web orb, Humanoid hologram, and 7 glowing colour accents.");
        addButton(lookCard, "Open Look and theme", v ->
                startActivity(new Intent(this, LookThemeActivity.class)));

        // 1-4. AI Providers, API Keys, Local Connections, Models
        LinearLayout aiCard = addSection("1–4. AI Providers, Keys, Local & Models", R.drawable.bg_glass);
        addText(aiCard, "Manage Ollama, LM Studio, Whisper, Vosk, SpeechBrain, Tabby, SearXNG, Gemini, Groq, OpenRouter, Hugging Face, Cohere, Fireworks AI & DeepInfra.");
        addButton(aiCard, "Open AI Providers & API Management", v ->
                startActivity(new Intent(this, ProvidersActivity.class)));

        // 5. Voice Recognition
        LinearLayout voiceCard = addSection("5. Voice Recognition (Offline-First)", R.drawable.bg_glass_violet);
        addSwitch(voiceCard, "Require wake word before commands", Prefs.requireWake(this),
                v -> Prefs.setRequireWake(this, v));
        EditText wakeEt = addInput(voiceCard, "Wake word", Prefs.wakeWord(this));
        addButton(voiceCard, "Save Wake Word", v -> {
            Prefs.setWakeWord(this, wakeEt.getText().toString());
            toast("Wake word saved.");
        });
        addButton(voiceCard, "Primary Voice Engine: " + Prefs.voiceEngine(this).toUpperCase(), v -> {
            String[] opts = {"android (On-Device default)", "vosk (Local server / model)", "whisper (Local Whisper server)"};
            String[] vals = {"android", "vosk", "whisper"};
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Select Primary Voice Engine")
                    .setItems(opts, (d, which) -> {
                        Prefs.setVoiceEngine(this, vals[which]);
                        buildSections();
                    })
                    .show();
        });
        addSlider(voiceCard, "Confidence threshold", (int) (Prefs.confidenceThreshold(this) * 100), 90,
                p -> Prefs.setConfidenceThreshold(this, p / 100f));
        addSwitch(voiceCard, "SpeechBrain Speech Enhancement (if server loaded)", Prefs.speechBrainEnhance(this),
                v -> Prefs.setSpeechBrainEnhance(this, v));
        addSwitch(voiceCard, "SpeechBrain Speaker Processing (model required)", Prefs.speechBrainSpeaker(this),
                v -> Prefs.setSpeechBrainSpeaker(this, v));

        // 6. Text-to-Speech
        LinearLayout ttsCard = addSection("6. Text-to-Speech (TTS)", R.drawable.bg_glass);
        addSlider(ttsCard, "Speed (50 = 1.0x)", (int) (Prefs.speechRate(this) * 50), 100,
                p -> Prefs.setSpeechRate(this, Math.max(0.5f, p / 50f)));
        addSlider(ttsCard, "Pitch (50 = 1.0x)", (int) (Prefs.speechPitch(this) * 50), 90,
                p -> Prefs.setSpeechPitch(this, Math.max(0.6f, p / 50f)));
        addSlider(ttsCard, "Volume (%)", (int) (Prefs.ttsVolume(this) * 100), 100,
                p -> Prefs.setTtsVolume(this, Math.max(0.1f, p / 100f)));
        addButton(ttsCard, "Choose Assistant Voice", v -> {
            List<String> voices = testSpeaker.getAvailableVoiceNames();
            if (voices.isEmpty()) {
                toast("TTS still initializing or no extra voices installed.");
                return;
            }
            String[] arr = voices.toArray(new String[0]);
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Installed Hindi / English Voices")
                    .setItems(arr, (d, which) -> {
                        Prefs.setTtsVoiceName(this, arr[which]);
                        toast("Voice set: " + arr[which]);
                    })
                    .setNegativeButton("Auto", (d, w) -> Prefs.setTtsVoiceName(this, ""))
                    .show();
        });
        addButton(ttsCard, "Test Voice", v ->
                testSpeaker.speak("Namaste! Main NIMRA hoon, aapki personal AI assistant.", null));

        // 7-10. Pilot Mode, Accessibility, Permissions, Vision
        LinearLayout pilotCard = addSection("7–10. Pilot Mode, Accessibility, Permissions & Vision", R.drawable.bg_glass_violet);
        addSwitch(pilotCard, "Enable NIMRA Pilot Mode", Prefs.pilotEnabled(this),
                v -> Prefs.setPilotEnabled(this, v));
        addSwitch(pilotCard, "Lock-Screen Safe Mode (never bypasses PIN)", Prefs.lockScreenSafeOnly(this),
                v -> Prefs.setLockScreenSafeOnly(this, v));
        addButton(pilotCard, "Open Android Accessibility Settings", v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        addText(pilotCard, "Vision Mode uses Android's zero-permission Photo Picker. Configure Vision-capable models inside AI Providers.");

        // 11. Memory Settings
        LinearLayout memCard = addSection("11. Memory Settings", R.drawable.bg_glass);
        addSwitch(memCard, "Auto-save chat history locally", Prefs.autoSaveMemory(this),
                v -> Prefs.setAutoSaveMemory(this, v));
        addButton(memCard, "Clear All Conversation History & Memories", v -> {
            MemoryStore.clearAll(this);
            toast("Local memory cleared.");
        });

        // 12. Privacy & Security
        LinearLayout privCard = addSection("12. Privacy & Security", R.drawable.bg_glass_violet);
        addSwitch(privCard, "Allow Cloud AI Processing (explicit consent)", Prefs.cloudConsent(this),
                v -> Prefs.setCloudConsent(this, v));
        addSwitch(privCard, "Allow Cloud Speech-to-Text (disabled by default)", Prefs.cloudSttAllowed(this),
                v -> Prefs.setCloudSttAllowed(this, v));
        addSwitch(privCard, "Enforce HTTPS for remote public servers", Prefs.enforceHttpsRemote(this),
                v -> Prefs.setEnforceHttpsRemote(this, v));
        addButton(privCard, "Clear All Encrypted API Keys", v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle("Remove all API keys?")
                        .setMessage("Deletes all credentials stored inside Android Keystore.")
                        .setPositiveButton("Remove All", (d, w) -> {
                            SecureStore.clearAll(this);
                            toast("All API keys deleted.");
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
        addButton(privCard, "View Privacy Policy", v ->
                new MaterialAlertDialogBuilder(this)
                        .setTitle("NIMRA AI Privacy Policy")
                        .setMessage("• Local-first: chats, memories, and API keys stay on your device.\n"
                                + "• API keys are encrypted via Android Keystore (AES-256-GCM) and never logged or committed.\n"
                                + "• Cloud providers receive data ONLY if you enable Cloud Consent and configure a key.\n"
                                + "• Microphone, Accessibility, Notification Access, and Image Picking require explicit user consent.\n"
                                + "• Lock-screen security (PIN/pattern/biometric) is never bypassed.")
                        .setPositiveButton("OK", null)
                        .show());

        // 13-16. Network, Notifications, Language, Appearance
        LinearLayout sysCard = addSection("13–16. Network, Notifications, Language & Appearance", R.drawable.bg_glass);
        addSlider(sysCard, "Connect timeout (s)", Prefs.connectTimeoutMs(this) / 1000, 30,
                p -> Prefs.setConnectTimeoutMs(this, Math.max(2, p) * 1000));
        addSlider(sysCard, "Max retries on transient errors (0–2)", Prefs.maxRetries(this), 2,
                p -> Prefs.setMaxRetries(this, p));
        addButton(sysCard, "Open Notification Access Settings", v ->
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        addButton(sysCard, "UI Language: " + Prefs.uiLanguage(this).toUpperCase(), v -> {
            String[] langs = {"hinglish", "english", "hindi"};
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Select Language")
                    .setItems(langs, (d, which) -> {
                        Prefs.setUiLanguage(this, langs[which]);
                        buildSections();
                    })
                    .show();
        });
        addSwitch(sysCard, "Light Theme (off = Dark AMOLED Holographic)", Prefs.lightTheme(this),
                v -> Prefs.setLightTheme(this, v));

        // 17. Backup & Restore
        LinearLayout backupCard = addSection("17. Backup & Export", R.drawable.bg_glass);
        addButton(backupCard, "Export Local Data (JSON, no keys)", v -> {
            Intent share = new Intent(Intent.ACTION_SEND)
                    .setType("application/json")
                    .putExtra(Intent.EXTRA_SUBJECT, "NIMRA AI Export")
                    .putExtra(Intent.EXTRA_TEXT, MemoryStore.exportJson(this));
            startActivity(Intent.createChooser(share, "Export JSON"));
        });

        // 18. Diagnostics & Logs (Redacted)
        LinearLayout diagCard = addSection("18. Diagnostics & Redacted Logs", R.drawable.bg_glass_violet);
        String logDump = DiagnosticsLog.dumpText();
        TextView logTv = addText(diagCard, logDump.isEmpty() ? "No diagnostic events yet." : logDump);
        logTv.setTypeface(android.graphics.Typeface.MONOSPACE);
        logTv.setTextSize(10f);
        addButton(diagCard, "Copy Logs", v -> {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("NIMRA Logs", DiagnosticsLog.dumpText()));
            toast("Redacted logs copied.");
        });
        addButton(diagCard, "Clear Logs", v -> {
            DiagnosticsLog.clear();
            buildSections();
        });
    }

    private LinearLayout addSection(String title, int bgRes) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(bgRes);
        card.setPadding(26, 20, 26, 20);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.bottomMargin = 14;
        card.setLayoutParams(p);

        TextView hdr = new TextView(this);
        hdr.setText(title);
        hdr.setTextColor(getColor(R.color.cyan));
        hdr.setTextSize(14f);
        hdr.setPadding(0, 0, 0, 10);
        card.addView(hdr);

        container.addView(card);
        return card;
    }

    private TextView addText(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(getColor(R.color.text_dim));
        tv.setTextSize(11f);
        tv.setPadding(0, 4, 0, 6);
        parent.addView(tv);
        return tv;
    }

    private LinearLayout voiceLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(getColor(R.color.text_white));
        tv.setTextSize(12f);
        tv.setPadding(0, 6, 0, 0);
        parent.addView(tv);
        return parent;
    }

    private void addSwitch(LinearLayout parent, String label, boolean initial, BoolCb cb) {
        SwitchCompat sw = new SwitchCompat(this);
        sw.setText(label);
        sw.setTextColor(getColor(R.color.text_white));
        sw.setTextSize(12f);
        sw.setMinHeight(48);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, c) -> cb.onChange(c));
        parent.addView(sw);
    }

    private EditText addInput(LinearLayout parent, String hint, String value) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextColor(getColor(R.color.text_white));
        et.setHintTextColor(getColor(R.color.text_dim));
        et.setBackgroundResource(R.drawable.bg_input_holo);
        et.setPadding(20, 12, 20, 12);
        et.setMinHeight(48);
        parent.addView(et);
        return et;
    }

    private void addButton(LinearLayout parent, String label, android.view.View.OnClickListener click) {
        MaterialButton b = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setText(label);
        b.setTextColor(getColor(R.color.cyan));
        b.setTextSize(12f);
        b.setMinimumHeight(48);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = 6;
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        parent.addView(b);
    }

    private void addSlider(LinearLayout parent, String label, int value, int max, IntCb cb) {
        TextView tv = null;
        if (!label.isEmpty() && parent != null) {
            tv = new TextView(this);
            tv.setText(label + ": " + value);
            tv.setTextColor(getColor(R.color.text_dim));
            tv.setTextSize(11f);
            parent.addView(tv);
        }
        final TextView fTv = tv;
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(Math.min(max, Math.max(0, value)));
        sb.setMinimumHeight(48);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fTv != null) {
                    fTv.setText(label + ": " + progress);
                }
                if (fromUser) {
                    cb.onChange(progress);
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        parent.addView(sb);
    }

    private interface BoolCb {
        void onChange(boolean v);
    }

    private interface IntCb {
        void onChange(int v);
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }
}
