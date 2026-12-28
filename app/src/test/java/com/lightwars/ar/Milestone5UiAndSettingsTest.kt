package com.lightwars.ar

import com.lightwars.ar.network.Team
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.settings.GraphicsQuality
import com.lightwars.ar.settings.ScopeMode
import com.lightwars.ar.ui.PlayerMatchStats
import com.lightwars.ar.ui.computeMvpPlayerId
import com.lightwars.ar.ui.formatMatchTimer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
