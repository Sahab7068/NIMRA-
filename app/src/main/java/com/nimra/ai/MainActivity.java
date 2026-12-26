package com.nimra.ai;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.nimra.ai.ui.AssistantState;
import com.nimra.ai.ui.OrbView;
import com.nimra.ai.ui.WaveformView;

import java.util.ArrayList;
import java.util.List;

/** NIMRA dashboard: holographic orb, live status cards and the 24h listening switch. */
public class MainActivity extends AppCompatActivity implements NimraState.Listener {

    private OrbView orb;
    private WaveformView waveform;
    private TextView stateLabel;
    private TextView userBubble;
    private TextView replyBubble;
    private TextView sysValue;
    private TextView netValue;
    private TextView memValue;
    private MaterialButton btnListen;

    private final Handler handler = new Handler(Looper.getMainLooper());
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
                            toast("Mic ki permission ke bina NIMRA sun nahi sakti.");
                        }
                    });

    private final ActivityResultLauncher<String[]> extraPermLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(),
                    result -> { });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        orb = findViewById(R.id.orb);
        waveform = findViewById(R.id.waveform);
        stateLabel = findViewById(R.id.stateLabel);
        userBubble = findViewById(R.id.userBubble);
        replyBubble = findViewById(R.id.replyBubble);
        sysValue = findViewById(R.id.sysValue);
        netValue = findViewById(R.id.netValue);
        memValue = findViewById(R.id.memValue);
        btnListen = findViewById(R.id.btnListen);

        TextView title = findViewById(R.id.title);
        float w = title.getPaint().measureText(title.getText().toString());
        title.getPaint().setShader(new LinearGradient(0, 0, w, 0,
                new int[]{0xFF00E5FF, 0xFF7C8CFF, 0xFFB24DFF}, null, Shader.TileMode.CLAMP));

        btnListen.setOnClickListener(v -> toggle());
        orb.setOnClickListener(v -> toggle());
        findViewById(R.id.btnSetup).setOnClickListener(v -> showSetup());
        findViewById(R.id.btnSettings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
    }

    @Override
    protected void onStart() {
        super.onStart();
        NimraState.addListener(this);
        updateUi();
        handler.post(statsTick);
    }

    @Override
    protected void onStop() {
        NimraState.removeListener(this);
        handler.removeCallbacks(statsTick);
        super.onStop();
    }

    @Override
    public void onStateChanged() {
        updateUi();
    }

    // ---- Start / stop --------------------------------------------------

    private void toggle() {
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

    private boolean granted(String permission) {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    // ---- UI ------------------------------------------------------------

    private void updateUi() {
        boolean on = NimraState.isServiceRunning();
        AssistantState s = on ? NimraState.getState() : AssistantState.IDLE;

        orb.setState(s, on);
        waveform.setState(s);

        int label;
        if (!on) {
            label = R.string.state_off;
        } else if (s == AssistantState.LISTENING) {
            label = R.string.state_listening;
        } else if (s == AssistantState.THINKING) {
            label = R.string.state_thinking;
        } else if (s == AssistantState.SPEAKING) {
            label = R.string.state_speaking;
        } else {
            label = R.string.state_idle;
        }
        stateLabel.setText(label);

        btnListen.setText(on ? R.string.btn_stop : R.string.btn_start);
        btnListen.setBackgroundTintList(ColorStateList.valueOf(
                getColor(on ? R.color.violet : R.color.cyan)));
        btnListen.setTextColor(getColor(on ? R.color.text_white : R.color.nimra_bg));

        String u = NimraState.getLastUser();
        String r = NimraState.getLastReply();
        if (u.isEmpty()) {
            userBubble.setVisibility(View.GONE);
        } else {
            userBubble.setVisibility(View.VISIBLE);
            userBubble.setText("Aap: " + u);
        }
        if (r.isEmpty()) {
            replyBubble.setVisibility(View.GONE);
        } else {
            replyBubble.setVisibility(View.VISIBLE);
            replyBubble.setText("NIMRA: " + r);
        }
        memValue.setText(u.isEmpty() ? "—" : u);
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
        sysValue.setText("RAM " + ramUsed + "%\nBattery " + (battery < 0 ? "—" : battery + "%"));

        String net = "Offline";
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network n = cm.getActiveNetwork();
        if (n != null) {
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            if (caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    net = "Wi-Fi";
                } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                    net = "Mobile data";
                } else {
                    net = "Online";
                }
            }
        }
        netValue.setText(net);
    }

    // ---- Setup checklist -----------------------------------------------

    private void showSetup() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        boolean battery = pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
        String[] items = {
                mark(granted(Manifest.permission.RECORD_AUDIO)) + "  Mic aur Notification permission",
                mark(NimraAccessibilityService.get() != null) + "  Accessibility (phone control)",
                mark(Settings.canDrawOverlays(this)) + "  Display over other apps",
                mark(battery) + "  Battery: Unrestricted",
                mark(granted(Manifest.permission.CALL_PHONE)
                        && granted(Manifest.permission.READ_CONTACTS)) + "  Call aur Contacts permission",
                "ℹ  App info (Restricted settings allow karo)"
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle("NIMRA Setup")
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
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName())));
                            break;
                        case 3:
                            startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATIONS_SETTINGS));
                            break;
                        case 4:
                            extraPermLauncher.launch(new String[]{
                                    Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS});
                            break;
                        default:
                            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName())));
                            break;
                    }
                })
                .setNegativeButton("Band karo", null)
                .show();
    }

    private static String mark(boolean ok) {
        return ok ? "✅" : "⬜";
    }

    private void toast(String msg) {
        Snackbar.make(findViewById(android.R.id.content), msg, Snackbar.LENGTH_LONG).show();
    }
}
