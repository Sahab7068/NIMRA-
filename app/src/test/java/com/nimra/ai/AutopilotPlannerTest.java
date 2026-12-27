package com.nimra.ai;

import com.nimra.ai.core.DiagnosticsLog;
import com.nimra.ai.pilot.AutopilotPlanner;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class AutopilotPlannerTest {

    @Test
    public void splitsHinglishCompoundCommandIntoSteps() {
        List<AutopilotPlanner.TaskStep> steps = AutopilotPlanner.plan(
                "YouTube kholo, Java tutorial search karo aur pehla result play karo");
        assertEquals(3, steps.size());
        assertEquals("YouTube kholo", steps.get(0).command);
        assertEquals("Java tutorial search karo", steps.get(1).command);
        assertEquals("pehla result play karo", steps.get(2).command);
    }

    @Test
    public void flagsSensitiveCommandsForConfirmation() {
        assertTrue(AutopilotPlanner.requiresConfirmation("call Rahul"));
        assertTrue(AutopilotPlanner.requiresConfirmation("send message to Mom"));
        assertTrue(AutopilotPlanner.requiresConfirmation("buy shoes"));
        assertFalse(AutopilotPlanner.requiresConfirmation("open calculator"));
    }

    @Test
    public void lockScreenSafetyClassifierBlocksAppLaunch() {
        assertTrue(AutopilotPlanner.isSafeWhenLocked("what time is it"));
        assertTrue(AutopilotPlanner.isSafeWhenLocked("battery status"));
        assertTrue(AutopilotPlanner.isSafeWhenLocked("torch on"));
        assertFalse(AutopilotPlanner.isSafeWhenLocked("open chrome"));
        assertFalse(AutopilotPlanner.isSafeWhenLocked("read my notifications"));
    }

    @Test
    public void diagnosticsLogRedactsApiKeysAndBearerTokens() {
        String raw = "Failed with Authorization: Bearer abcdef1234567890xyz and key sk-1234567890abcdef12345";
        String clean = DiagnosticsLog.redact(raw);
        assertFalse(clean.contains("abcdef1234567890xyz"));
        assertFalse(clean.contains("sk-1234567890abcdef12345"));
        assertTrue(clean.contains("[REDACTED]"));
    }

    @Test
    public void normalizesCommonSpeechToTextQuirks() {
        assertEquals("open youtube", CommandRouter.normalizeCommand("Open You Tube"));
        assertEquals("open whatsapp", CommandRouter.normalizeCommand("open whats app"));
        assertEquals("wifi on", CommandRouter.normalizeCommand("Wi-Fi on"));
        assertEquals("flashlight off", CommandRouter.normalizeCommand("flash light off"));
    }

    @Test
    public void detectsLookModesAndThemeColorsFromVoice() {
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.HUMANOID,
                CommandRouter.detectLookMode(CommandRouter.normalizeCommand("humanoid mode")));
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.WEB_ORB,
                CommandRouter.detectLookMode(CommandRouter.normalizeCommand("switch to web orb")));
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.NEURAL_ORB,
                CommandRouter.detectLookMode(CommandRouter.normalizeCommand("orb mode")));
        assertEquals(com.nimra.ai.ui.ThemePreset.AccentColor.ARC_CYAN,
                CommandRouter.detectAccentColor(CommandRouter.normalizeCommand("cyan color")));
        assertEquals(com.nimra.ai.ui.ThemePreset.AccentColor.CRIMSON,
                CommandRouter.detectAccentColor(CommandRouter.normalizeCommand("crimson red")));
        assertEquals(com.nimra.ai.ui.ThemePreset.AccentColor.SOLAR_GOLD,
                CommandRouter.detectAccentColor(CommandRouter.normalizeCommand("solar gold")));
        assertEquals(com.nimra.ai.ui.ThemePreset.AccentColor.CYBER_EMERALD,
                CommandRouter.detectAccentColor(CommandRouter.normalizeCommand("green colour")));
    }

    @Test
    public void themePresetCyclesAndHasAllSevenColors() {
        assertEquals(3, com.nimra.ai.ui.ThemePreset.LookMode.values().length);
        assertEquals(7, com.nimra.ai.ui.ThemePreset.AccentColor.values().length);
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.WEB_ORB,
                com.nimra.ai.ui.ThemePreset.LookMode.NEURAL_ORB.next());
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.HUMANOID,
                com.nimra.ai.ui.ThemePreset.LookMode.WEB_ORB.next());
        assertEquals(com.nimra.ai.ui.ThemePreset.LookMode.NEURAL_ORB,
                com.nimra.ai.ui.ThemePreset.LookMode.HUMANOID.next());
        assertEquals(com.nimra.ai.ui.ThemePreset.AccentColor.ARC_CYAN,
                com.nimra.ai.ui.ThemePreset.AccentColor.fromKey("unknown"));
    }
}
