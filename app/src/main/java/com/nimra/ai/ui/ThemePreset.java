package com.nimra.ai.ui;

import android.content.Context;
import android.graphics.Color;

import com.nimra.ai.Prefs;

/**
 * Customizable visual look modes & 7 glowing accent themes matching NIMRA's holographic dashboard.
 */
public final class ThemePreset {

    public enum LookMode {
        NEURAL_ORB("neural", "Neural orb", "The glowing particle orb that reacts to everything"),
        WEB_ORB("web", "Web orb", "A glowing 3D web. Lighter, crisp on every phone"),
        HUMANOID("humanoid", "Humanoid", "The hologram, full screen");

        public final String key;
        public final String title;
        public final String subtitle;

        LookMode(String key, String title, String subtitle) {
            this.key = key;
            this.title = title;
            this.subtitle = subtitle;
        }

        public static LookMode fromKey(String key) {
            if (key != null) {
                for (LookMode m : values()) {
                    if (m.key.equalsIgnoreCase(key)) {
                        return m;
                    }
                }
            }
            return NEURAL_ORB;
        }

        public LookMode next() {
            LookMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum AccentColor {
        CRIMSON("crimson", "Crimson red", 0xFFFF2F21, 0xFFFF8A33, 0xFF0A0303, 0xFF210A0A, 0xFF3E1515),
        REACTOR_BLUE("blue", "Reactor blue", 0xFF3B9CFF, 0xFF74D6FF, 0xFF030712, 0xFF0B1930, 0xFF1A365E),
        ARC_CYAN("cyan", "Arc cyan", 0xFF2CE6FF, 0xFF66FFE0, 0xFF02090D, 0xFF08202B, 0xFF164454),
        NEON_ROSE("rose", "Neon rose", 0xFFFF4D6D, 0xFFFFA3B8, 0xFF0F0307, 0xFF260B14, 0xFF471828),
        SOLAR_GOLD("gold", "Solar gold", 0xFFFFC233, 0xFFFFE57F, 0xFF0E0902, 0xFF241A07, 0xFF453310),
        CYBER_EMERALD("emerald", "Cyber emerald", 0xFF2EFF9C, 0xFF8CFFCB, 0xFF020D08, 0xFF082417, 0xFF12452E),
        HOLO_VIOLET("violet", "Holo violet", 0xFFB589FF, 0xFFE0B3FF, 0xFF080412, 0xFF1B0E30, 0xFF341C5C);

        public final String key;
        public final String label;
        public final int primary;
        public final int secondary;
        public final int bg;
        public final int surface;
        public final int border;

        AccentColor(String key, String label, int primary, int secondary, int bg, int surface, int border) {
            this.key = key;
            this.label = label;
            this.primary = primary;
            this.secondary = secondary;
            this.bg = bg;
            this.surface = surface;
            this.border = border;
        }

        public static AccentColor fromKey(String key) {
            if (key != null) {
                for (AccentColor c : values()) {
                    if (c.key.equalsIgnoreCase(key)) {
                        return c;
                    }
                }
            }
            return ARC_CYAN;
        }

        public int withAlpha(int alpha) {
            return Color.argb(alpha, Color.red(primary), Color.green(primary), Color.blue(primary));
        }

        public int secondaryWithAlpha(int alpha) {
            return Color.argb(alpha, Color.red(secondary), Color.green(secondary), Color.blue(secondary));
        }
    }

    private ThemePreset() {
    }

    public static LookMode currentLook(Context c) {
        return LookMode.fromKey(Prefs.lookMode(c));
    }

    public static AccentColor currentAccent(Context c) {
        return AccentColor.fromKey(Prefs.accentColor(c));
    }
}
