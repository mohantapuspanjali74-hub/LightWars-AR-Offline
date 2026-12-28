package com.lightwars.ar.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Offline SharedPreferences-backed repository for [GameSettings].
 * Persists all performance, control, audio, and profile tweaks locally on-device.
 */
class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readFromPrefs())
    val settings: StateFlow<GameSettings> = _settings.asStateFlow()

    val current: GameSettings get() = _settings.value

    fun update(transform: (GameSettings) -> GameSettings) {
        val updated = transform(_settings.value).let { s ->
            s.copy(
                playerCallsign = s.playerCallsign.trim().ifEmpty { "Pilot-01" }.take(16),
                masterVolume = s.clampedVolume(),
                sfxVolume = s.clampedSfxVolume(),
                aimSensitivity = s.clampedSensitivity(),
                hudOpacity = s.clampedHudOpacity(),
                targetFrameRate = s.normalizedFps()
            )
        }
        _settings.value = updated
        writeToPrefs(updated)
    }

    fun resetDefaults() {
        val defaults = GameSettings()
        _settings.value = defaults
        writeToPrefs(defaults)
    }

    fun applyHudPreset(preset: HudPreset) {
        update { s ->
            s.copy(
                hudLayout = HudLayoutConfig.preset(preset),
                leftHandedHud = (preset == HudPreset.LEFT_HANDED)
            )
        }
    }

    private fun readFromPrefs(): GameSettings {
        val qualityName = prefs.getString(KEY_GRAPHICS_QUALITY, GraphicsQuality.MEDIUM.name)
        val colorName = prefs.getString(KEY_TEAM_COLOR, PreferredTeamColor.CYAN.name)
        val scopeName = prefs.getString(KEY_SCOPE_MODE, ScopeMode.TOGGLE.name)
        val layoutJson = prefs.getString(KEY_HUD_LAYOUT_JSON, null)
        return GameSettings(
            playerCallsign = prefs.getString(KEY_CALLSIGN, "Pilot-01") ?: "Pilot-01",
            masterVolume = prefs.getFloat(KEY_MASTER_VOLUME, 0.85f).coerceIn(0f, 1f),
            sfxVolume = prefs.getFloat(KEY_SFX_VOLUME, 0.90f).coerceIn(0f, 1f),
            preferredTeamColor = PreferredTeamColor.entries.firstOrNull { it.name == colorName }
                ?: PreferredTeamColor.CYAN,
            targetFrameRate = if (prefs.getInt(KEY_TARGET_FPS, 60) <= 30) 30 else 60,
            depthOcclusionEnabled = prefs.getBoolean(KEY_DEPTH_OCCLUSION, true),
            graphicsQuality = GraphicsQuality.entries.firstOrNull { it.name == qualityName }
                ?: GraphicsQuality.MEDIUM,
            aimSensitivity = prefs.getFloat(KEY_SENSITIVITY, 1.0f).coerceIn(0.4f, 2.0f),
            leftHandedHud = prefs.getBoolean(KEY_LEFT_HANDED, false),
            hudOpacity = prefs.getFloat(KEY_HUD_OPACITY, 0.88f).coerceIn(0.35f, 1f),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            scopeMode = ScopeMode.entries.firstOrNull { it.name == scopeName } ?: ScopeMode.TOGGLE,
            hudLayout = HudLayoutConfig.fromJson(layoutJson),
            lanDiscoveryPort = prefs.getInt(KEY_LAN_PORT, 47777)
        )
    }

    private fun writeToPrefs(s: GameSettings) {
        prefs.edit()
            .putString(KEY_CALLSIGN, s.playerCallsign)
            .putFloat(KEY_MASTER_VOLUME, s.masterVolume)
            .putFloat(KEY_SFX_VOLUME, s.sfxVolume)
            .putString(KEY_TEAM_COLOR, s.preferredTeamColor.name)
            .putInt(KEY_TARGET_FPS, s.targetFrameRate)
            .putBoolean(KEY_DEPTH_OCCLUSION, s.depthOcclusionEnabled)
            .putString(KEY_GRAPHICS_QUALITY, s.graphicsQuality.name)
            .putFloat(KEY_SENSITIVITY, s.aimSensitivity)
            .putBoolean(KEY_LEFT_HANDED, s.leftHandedHud)
            .putFloat(KEY_HUD_OPACITY, s.hudOpacity)
            .putBoolean(KEY_HAPTICS, s.hapticsEnabled)
            .putString(KEY_SCOPE_MODE, s.scopeMode.name)
            .putString(KEY_HUD_LAYOUT_JSON, s.hudLayout.toJson())
            .putInt(KEY_LAN_PORT, s.lanDiscoveryPort)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "lightwars_settings"
        private const val KEY_CALLSIGN = "callsign"
        private const val KEY_MASTER_VOLUME = "master_volume"
        private const val KEY_SFX_VOLUME = "sfx_volume"
        private const val KEY_TEAM_COLOR = "team_color"
        private const val KEY_TARGET_FPS = "target_fps"
        private const val KEY_DEPTH_OCCLUSION = "depth_occlusion"
        private const val KEY_GRAPHICS_QUALITY = "graphics_quality"
        private const val KEY_SENSITIVITY = "aim_sensitivity"
        private const val KEY_LEFT_HANDED = "left_handed_hud"
        private const val KEY_HUD_OPACITY = "hud_opacity"
        private const val KEY_HAPTICS = "haptics_enabled"
        private const val KEY_SCOPE_MODE = "scope_mode"
        private const val KEY_HUD_LAYOUT_JSON = "hud_layout_json"
        private const val KEY_LAN_PORT = "lan_port"
    }
}
