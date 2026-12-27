package com.nimra.ai;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.nimra.ai.ui.ThemePreset;

/**
 * Look and theme screen matching NIMRA's minimal holographic dashboard.
 * Allows selecting between 3 core visualizers (Neural orb, Web orb, Humanoid)
 * and 7 glowing color accents with live instant re-tinting.
 */
public class LookThemeActivity extends AppCompatActivity {

    private LinearLayout root;
    private LinearLayout lookCardContainer;
    private LinearLayout swatchRow1;
    private LinearLayout swatchRow2;
    private TextView selectedColorLabel;
    private ImageButton btnBack;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_look_theme);

        root = findViewById(R.id.lookThemeRoot);
        lookCardContainer = findViewById(R.id.lookCardContainer);
        swatchRow1 = findViewById(R.id.swatchRow1);
        swatchRow2 = findViewById(R.id.swatchRow2);
        selectedColorLabel = findViewById(R.id.selectedColorLabel);
        btnBack = findViewById(R.id.btnBackLookTheme);

        btnBack.setOnClickListener(v -> finish());
        render();
    }

    private void render() {
        ThemePreset.LookMode activeLook = ThemePreset.currentLook(this);
        ThemePreset.AccentColor activeAccent = ThemePreset.currentAccent(this);

        // Live-recolor background & system bars to selected glowing theme
        root.setBackgroundColor(activeAccent.bg);
        getWindow().setStatusBarColor(activeAccent.bg);
        getWindow().setNavigationBarColor(activeAccent.bg);
        btnBack.setColorFilter(0xFFF4F8FF);

        // Rounded card container with subtle accent border
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setShape(GradientDrawable.RECTANGLE);
        cardBg.setCornerRadius(dp(20));
        cardBg.setColor(activeAccent.surface);
        cardBg.setStroke(dp(1), activeAccent.border);
        lookCardContainer.setBackground(cardBg);
        lookCardContainer.removeAllViews();

        ThemePreset.LookMode[] modes = ThemePreset.LookMode.values();
        for (int i = 0; i < modes.length; i++) {
            final ThemePreset.LookMode mode = modes[i];
            boolean selected = mode == activeLook;

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(20), dp(18), dp(20), dp(18));
            row.setMinimumHeight(dp(76));
            row.setClickable(true);
            row.setFocusable(true);
            row.setContentDescription(mode.title + (selected ? ", selected" : ""));
            row.setOnClickListener(v -> {
                Prefs.setLookMode(this, mode.key);
                NimraState.notifyThemeChanged();
                render();
            });

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView title = new TextView(this);
            title.setText(mode.title);
            title.setTextColor(0xFFF4F8FF);
            title.setTextSize(17f);
            title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
            textCol.addView(title);

            TextView subtitle = new TextView(this);
            subtitle.setText(mode.subtitle);
            subtitle.setTextColor(0xFFB4BDCB);
            subtitle.setTextSize(14f);
            subtitle.setPadding(0, dp(4), dp(12), 0);
            textCol.addView(subtitle);

            row.addView(textCol);

            // Custom glowing radio ring matching reference screenshot
            View radio = buildRadioDot(selected, activeAccent.primary);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(dp(28), dp(28));
            radio.setLayoutParams(rlp);
            row.addView(radio);

            lookCardContainer.addView(row);

            if (i < modes.length - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(activeAccent.border);
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                divider.setLayoutParams(dlp);
                lookCardContainer.addView(divider);
            }
        }

        // Colour header label
        selectedColorLabel.setText(activeAccent.label);

        // 7 glowing swatches across 2 rows (6 on top, 1 on bottom like screenshot)
        swatchRow1.removeAllViews();
        swatchRow2.removeAllViews();
        ThemePreset.AccentColor[] accents = ThemePreset.AccentColor.values();
        for (int i = 0; i < accents.length; i++) {
            final ThemePreset.AccentColor swatch = accents[i];
            boolean selected = swatch == activeAccent;
            View swatchView = buildGlowingSwatch(swatch, selected);
            LinearLayout targetRow = i < 6 ? swatchRow1 : swatchRow2;
            targetRow.addView(swatchView);
        }
    }

    private View buildRadioDot(boolean selected, int accentColor) {
        FrameLayout frame = new FrameLayout(this);

        GradientDrawable outer = new GradientDrawable();
        outer.setShape(GradientDrawable.OVAL);
        if (selected) {
            outer.setColor(Color.TRANSPARENT);
            outer.setStroke(dp(2), 0xFFF4F8FF);
        } else {
            outer.setColor(0x22FFFFFF);
            outer.setStroke(dp(1), 0x66FFFFFF);
        }
        frame.setBackground(outer);

        if (selected) {
            View inner = new View(this);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(accentColor);
            inner.setBackground(dot);
            FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER);
            inner.setLayoutParams(ilp);
            frame.addView(inner);
        }
        return frame;
    }

    private View buildGlowingSwatch(ThemePreset.AccentColor swatch, boolean selected) {
        FrameLayout touchTarget = new FrameLayout(this);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(54), dp(54));
        tlp.rightMargin = dp(4);
        touchTarget.setLayoutParams(tlp);
        touchTarget.setClickable(true);
        touchTarget.setFocusable(true);
        touchTarget.setContentDescription(swatch.label + (selected ? ", selected" : ""));
        touchTarget.setOnClickListener(v -> {
            Prefs.setAccentColor(this, swatch.key);
            NimraState.notifyThemeChanged();
            render();
        });

        // Soft glowing aura + solid swatch circle
        GradientDrawable glow = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{swatch.withAlpha(110), swatch.withAlpha(30)});
        glow.setShape(GradientDrawable.OVAL);
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientRadius(dp(27));

        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(swatch.primary);
        if (selected) {
            circle.setStroke(dp(3), 0xFFFFFFFF);
        }

        LayerDrawable layers = new LayerDrawable(new android.graphics.drawable.Drawable[]{glow, circle});
        layers.setLayerInset(0, 0, 0, 0, 0);
        layers.setLayerInset(1, dp(5), dp(5), dp(5), dp(5));

        View dot = new View(this);
        dot.setBackground(layers);
        FrameLayout.LayoutParams dlp = new FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER);
        dot.setLayoutParams(dlp);
        touchTarget.addView(dot);
        return touchTarget;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
