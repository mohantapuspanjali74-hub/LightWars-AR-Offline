package com.lightwars.ar

import com.lightwars.ar.network.Team
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.settings.GraphicsQuality
import com.lightwars.ar.settings.HudElementId
import com.lightwars.ar.settings.HudLayoutConfig
import com.lightwars.ar.settings.HudPreset
import com.lightwars.ar.settings.ScopeMode
import com.lightwars.ar.ui.PlayerMatchStats
import com.lightwars.ar.ui.computeMvpPlayerId
import com.lightwars.ar.ui.formatMatchTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Milestone5UiAndSettingsTest {

    @Test
    fun gameSettings_clampsSensitivityOpacitySfxAndFps() {
        val s = GameSettings(
            masterVolume = 0.5f,
            sfxVolume = 0.8f,
            aimSensitivity = 9.0f,
            hudOpacity = 0.1f,
            targetFrameRate = 24,
            graphicsQuality = GraphicsQuality.HIGH
        )
        assertEquals(0.4f, s.effectiveSfxVolume(), 0.001f)
        assertEquals(2.0f, s.clampedSensitivity(), 0.001f)
        assertEquals(0.35f, s.clampedHudOpacity(), 0.001f)
        assertEquals(30, s.normalizedFps())
        assertEquals(56, s.graphicsQuality.maxParticles)
        assertEquals(ScopeMode.TOGGLE, s.scopeMode)
        assertEquals(ScopeMode.HOLD, s.copy(scopeMode = ScopeMode.HOLD).scopeMode)
    }

    @Test
    fun formatMatchTimer_formatsMinutesAndSeconds() {
        assertEquals("05:00", formatMatchTimer(300))
        assertEquals("01:09", formatMatchTimer(69))
        assertEquals("00:00", formatMatchTimer(-5))
    }

    @Test
    fun scoreboard_calculatesAccuracyAndSelectsMvpWithTieBreakers() {
        assertNull(computeMvpPlayerId(emptyList()))

        val alpha = PlayerMatchStats("a", "Alpha", Team.RED, kills = 12, deaths = 5, headshots = 3, shotsFired = 40, shotsHit = 20)
        val bravo = PlayerMatchStats("b", "Bravo", Team.BLUE, kills = 12, deaths = 4, headshots = 5, shotsFired = 0, shotsHit = 0)
        val charlie = PlayerMatchStats("c", "Charlie", Team.RED, kills = 8, deaths = 7, headshots = 1, shotsFired = 10, shotsHit = 9)

        assertEquals(50, alpha.accuracyPercent())
        assertEquals(0, bravo.accuracyPercent())
        assertEquals(90, charlie.accuracyPercent())

        // Bravo wins tie on kills (12) via higher headshots (5 > 3)
        assertEquals("b", computeMvpPlayerId(listOf(alpha, bravo, charlie)))
    }

    @Test
    fun hudLayout_roundTripsJsonAndClampsBoundsAndProtectsCoreButtons() {
        val custom = HudLayoutConfig.default()
            .withElement(HudElementId.FIRE) {
                it.copy(xNorm = 2.0f, yNorm = -1.0f, scale = 2.5f, opacity = 0.05f, visible = false)
            }
            .withElement(HudElementId.MOTION_RADAR) {
                it.copy(xNorm = 0.22f, yNorm = 0.72f, scale = 1.35f, opacity = 0.65f, visible = false)
            }

        // Core FIRE stays clamped inside safe area and locked visible
        val fire = custom.placementFor(HudElementId.FIRE)
        assertEquals(HudLayoutConfig.MAX_X, fire.xNorm, 0.001f)
        assertEquals(HudLayoutConfig.MIN_Y, fire.yNorm, 0.001f)
        assertEquals(HudLayoutConfig.MAX_SCALE, fire.scale, 0.001f)
        assertEquals(HudLayoutConfig.MIN_OPACITY, fire.opacity, 0.001f)
        assertTrue(fire.visible)

        // JSON serialization round-trips exact optional visibility, size, opacity, and coordinates
        val decoded = HudLayoutConfig.fromJson(custom.toJson())
        val radar = decoded.placementFor(HudElementId.MOTION_RADAR)
        assertEquals(0.22f, radar.xNorm, 0.001f)
        assertEquals(0.72f, radar.yNorm, 0.001f)
        assertEquals(1.35f, radar.scale, 0.001f)
        assertEquals(0.65f, radar.opacity, 0.001f)
        assertFalse(radar.visible)

        // Malformed JSON safely falls back to defaults
        val fallback = HudLayoutConfig.fromJson("{not-valid-json")
        assertEquals(HudLayoutConfig.default(), fallback)
    }

    @Test
    fun hudLayout_presetsProduceDistinctClawAndMirroredLeftHandedLayouts() {
        val thumb = HudLayoutConfig.preset(HudPreset.TWO_FINGER_THUMB)
        val claw = HudLayoutConfig.preset(HudPreset.FOUR_FINGER_CLAW)
        val lefty = HudLayoutConfig.preset(HudPreset.LEFT_HANDED)

        // 4-Finger Claw places FIRE in upper-left shoulder zone
        assertTrue(claw.placementFor(HudElementId.FIRE).xNorm < 0.25f)
        assertTrue(claw.placementFor(HudElementId.FIRE).yNorm < 0.30f)

        // Left-Handed mirrors thumb FIRE horizontally
        val sumX = thumb.placementFor(HudElementId.FIRE).xNorm + lefty.placementFor(HudElementId.FIRE).xNorm
        assertEquals(1.0f, sumX, 0.001f)
    }
}
