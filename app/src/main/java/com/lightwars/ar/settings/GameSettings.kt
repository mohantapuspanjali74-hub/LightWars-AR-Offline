package com.lightwars.ar.settings

enum class GraphicsQuality(val label: String, val maxParticles: Int) {
    LOW("Low", 12),
    MEDIUM("Med", 28),
    HIGH("High", 56)
}

enum class PreferredTeamColor(val label: String, val colorHex: Long) {
    CYAN("Cyan", 0xFF38BDF8L),
    RED("Red", 0xFFF43F5EL),
    BLUE("Blue", 0xFF60A5FAL),
    GREEN("Green", 0xFF34D399L),
    AMBER("Amber", 0xFFFBBF24L)
}

enum class ScopeMode(val label: String) {
    TOGGLE("Toggle"),
    HOLD("Hold")
}

/**
 * Persistent local user preferences (100% offline, zero telemetry).
 */
data class GameSettings(
    // Audio & Profile
    val playerCallsign: String = "Pilot-01",
    val masterVolume: Float = 0.85f,
    val sfxVolume: Float = 0.90f,
    val preferredTeamColor: PreferredTeamColor = PreferredTeamColor.CYAN,

    // Performance
    val targetFrameRate: Int = 60, // 30 (Cool/Battery) or 60
    val depthOcclusionEnabled: Boolean = true,
    val graphicsQuality: GraphicsQuality = GraphicsQuality.MEDIUM,

    // Controls
    val aimSensitivity: Float = 1.0f,
    val leftHandedHud: Boolean = false,
    val hudOpacity: Float = 0.88f,
    val hapticsEnabled: Boolean = true,
    val scopeMode: ScopeMode = ScopeMode.TOGGLE,
    val hudLayout: HudLayoutConfig = HudLayoutConfig.default(),

    // Network
    val lanDiscoveryPort: Int = 47777
) {
    fun clampedVolume(): Float = masterVolume.coerceIn(0f, 1f)
    fun clampedSfxVolume(): Float = sfxVolume.coerceIn(0f, 1f)
    fun effectiveSfxVolume(): Float = (clampedVolume() * clampedSfxVolume()).coerceIn(0f, 1f)
    fun clampedHudOpacity(): Float = hudOpacity.coerceIn(0.35f, 1f)
    fun clampedSensitivity(): Float = aimSensitivity.coerceIn(0.4f, 2.0f)
    fun normalizedFps(): Int = if (targetFrameRate <= 30) 30 else 60
}
