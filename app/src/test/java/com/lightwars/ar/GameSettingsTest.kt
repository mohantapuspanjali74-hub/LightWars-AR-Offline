package com.lightwars.ar

import com.lightwars.ar.network.LanDefaults
import com.lightwars.ar.settings.GameSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class GameSettingsTest {
    @Test
    fun clampedVolume_keepsValueWithinUnitRange() {
        assertEquals(0f, GameSettings(masterVolume = -0.5f).clampedVolume(), 0.0001f)
        assertEquals(1f, GameSettings(masterVolume = 1.8f).clampedVolume(), 0.0001f)
        assertEquals(0.75f, GameSettings(masterVolume = 0.75f).clampedVolume(), 0.0001f)
    }

    @Test
    fun defaultLanPort_matchesNetworkDefaults() {
        assertEquals(LanDefaults.DEFAULT_UDP_PORT, GameSettings().lanDiscoveryPort)
    }
}
