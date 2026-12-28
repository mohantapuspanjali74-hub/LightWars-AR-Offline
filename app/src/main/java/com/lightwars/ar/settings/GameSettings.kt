package com.lightwars.ar.settings

/**
 * Persistent local user preferences (100% offline, zero telemetry).
 */
data class GameSettings(
    val playerCallsign: String = "Pilot-01",
    val masterVolume: Float = 0.85f,
    val hapticsEnabled: Boolean = true,
    val depthOcclusionEnabled: Boolean = true,
    val targetFrameRate: Int = 60,
    val lanDiscoveryPort: Int = 47777
) {
    fun clampedVolume(): Float = masterVolume.coerceIn(0f, 1f)
}
