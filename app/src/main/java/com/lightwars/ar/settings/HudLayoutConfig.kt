package com.lightwars.ar.settings

import java.util.Locale

/**
 * Every independently customizable combat HUD element.
 * Core trigger/aim/reload/swap buttons stay visible; optional widgets can be toggled off.
 */
enum class HudElementId(val label: String, val optional: Boolean) {
    FIRE("FIRE", optional = false),
    SCOPE("SCOPE", optional = false),
    RELOAD("RELOAD", optional = false),
    SWAP_WEAPON("SWAP WEAPON", optional = false),
    RE_SYNC("RE-SYNC", optional = true),
    MOTION_RADAR("MOTION RADAR", optional = true),
    HP_SHIELD_BAR("HP/SHIELD BAR", optional = true),
    AMMO_HEAT_PANEL("AMMO/HEAT PANEL", optional = true),
    KILLFEED("KILLFEED", optional = true)
}

/**
 * Normalized placement inside the screen safe area.
 * (0.0, 0.0) = top-left safe corner, (1.0, 1.0) = bottom-right safe corner.
 */
data class HudElementPlacement(
    val xNorm: Float,
    val yNorm: Float,
    val scale: Float = 1.0f,
    val opacity: Float = 1.0f,
    val visible: Boolean = true
) {
    fun clamped(): HudElementPlacement = copy(
        xNorm = finiteOr(xNorm, 0.5f).coerceIn(HudLayoutConfig.MIN_X, HudLayoutConfig.MAX_X),
        yNorm = finiteOr(yNorm, 0.5f).coerceIn(HudLayoutConfig.MIN_Y, HudLayoutConfig.MAX_Y),
        scale = finiteOr(scale, 1.0f).coerceIn(HudLayoutConfig.MIN_SCALE, HudLayoutConfig.MAX_SCALE),
        opacity = finiteOr(opacity, 1.0f).coerceIn(HudLayoutConfig.MIN_OPACITY, HudLayoutConfig.MAX_OPACITY)
    )

    private fun finiteOr(v: Float, fallback: Float): Float = if (v.isFinite()) v else fallback
}

enum class HudPreset(val label: String) {
    TWO_FINGER_THUMB("2-Finger Thumb"),
    FOUR_FINGER_CLAW("4-Finger Claw"),
    LEFT_HANDED("Left-Handed"),
    DEFAULT("Reset to Default")
}

/**
 * Complete customizable HUD layout serialized to JSON in SharedPreferences.
 */
data class HudLayoutConfig(
    val elements: Map<HudElementId, HudElementPlacement>
) {
    fun placementFor(id: HudElementId): HudElementPlacement =
        (elements[id] ?: default().elements.getValue(id)).clamped()

    fun withElement(
        id: HudElementId,
        transform: (HudElementPlacement) -> HudElementPlacement
    ): HudLayoutConfig {
        val current = placementFor(id)
        val updated = transform(current).clamped()
        val finalPlacement = if (!id.optional) updated.copy(visible = true) else updated
        return HudLayoutConfig(elements + (id to finalPlacement))
    }

    /**
     * Pure-Kotlin JSON encoding (works identically on Android and JVM unit tests with zero deps).
     */
    fun toJson(): String = buildString {
        append('{')
        HudElementId.entries.forEachIndexed { index, id ->
            if (index > 0) append(',')
            val p = placementFor(id)
            append('"').append(id.name).append("\":{")
            append("\"x\":").append(fmt(p.xNorm)).append(',')
            append("\"y\":").append(fmt(p.yNorm)).append(',')
            append("\"scale\":").append(fmt(p.scale)).append(',')
            append("\"opacity\":").append(fmt(p.opacity)).append(',')
            append("\"visible\":").append(p.visible)
            append('}')
        }
        append('}')
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.4f", v)

    companion object {
        const val MIN_X = 0.06f
        const val MAX_X = 0.94f
        const val MIN_Y = 0.08f
        const val MAX_Y = 0.92f
        const val MIN_SCALE = 0.60f
        const val MAX_SCALE = 1.60f
        const val MIN_OPACITY = 0.20f
        const val MAX_OPACITY = 1.00f

        private val ENTRY_REGEX = Regex(""""([A-Z_]+)"\s*:\s*\{([^}]*)\}""")
        private val FLOAT_REGEX_CACHE = mapOf(
            "x" to Regex(""""x"\s*:\s*(-?\d+(?:\.\d+)?)"""),
            "y" to Regex(""""y"\s*:\s*(-?\d+(?:\.\d+)?)"""),
            "scale" to Regex(""""scale"\s*:\s*(-?\d+(?:\.\d+)?)"""),
            "opacity" to Regex(""""opacity"\s*:\s*(-?\d+(?:\.\d+)?)""")
        )
        private val VISIBLE_REGEX = Regex(""""visible"\s*:\s*(true|false)""")

        fun default(): HudLayoutConfig = preset(HudPreset.TWO_FINGER_THUMB)

        fun preset(preset: HudPreset): HudLayoutConfig = when (preset) {
            HudPreset.DEFAULT,
            HudPreset.TWO_FINGER_THUMB -> HudLayoutConfig(
                mapOf(
                    HudElementId.FIRE to HudElementPlacement(0.89f, 0.80f, scale = 1.0f, opacity = 0.95f),
                    HudElementId.SCOPE to HudElementPlacement(0.89f, 0.60f, scale = 1.0f, opacity = 0.92f),
                    HudElementId.RELOAD to HudElementPlacement(0.79f, 0.60f, scale = 1.0f, opacity = 0.90f),
                    HudElementId.SWAP_WEAPON to HudElementPlacement(0.70f, 0.60f, scale = 1.0f, opacity = 0.90f),
                    HudElementId.AMMO_HEAT_PANEL to HudElementPlacement(0.84f, 0.49f, scale = 1.0f, opacity = 0.92f),
                    HudElementId.RE_SYNC to HudElementPlacement(0.74f, 0.10f, scale = 0.95f, opacity = 0.88f),
                    HudElementId.MOTION_RADAR to HudElementPlacement(0.09f, 0.80f, scale = 1.0f, opacity = 0.90f),
                    HudElementId.HP_SHIELD_BAR to HudElementPlacement(0.26f, 0.86f, scale = 1.0f, opacity = 0.92f),
                    HudElementId.KILLFEED to HudElementPlacement(0.88f, 0.24f, scale = 1.0f, opacity = 0.90f)
                )
            )

            HudPreset.FOUR_FINGER_CLAW -> HudLayoutConfig(
                mapOf(
                    // Left index finger fires, right index scopes & reloads
                    HudElementId.FIRE to HudElementPlacement(0.11f, 0.20f, scale = 1.15f, opacity = 0.92f),
                    HudElementId.SCOPE to HudElementPlacement(0.89f, 0.20f, scale = 1.15f, opacity = 0.92f),
                    HudElementId.RELOAD to HudElementPlacement(0.89f, 0.39f, scale = 1.0f, opacity = 0.88f),
                    HudElementId.SWAP_WEAPON to HudElementPlacement(0.88f, 0.82f, scale = 1.05f, opacity = 0.90f),
                    HudElementId.AMMO_HEAT_PANEL to HudElementPlacement(0.84f, 0.68f, scale = 0.95f, opacity = 0.88f),
                    HudElementId.RE_SYNC to HudElementPlacement(0.26f, 0.10f, scale = 0.90f, opacity = 0.85f),
                    HudElementId.MOTION_RADAR to HudElementPlacement(0.09f, 0.80f, scale = 0.95f, opacity = 0.86f),
                    HudElementId.HP_SHIELD_BAR to HudElementPlacement(0.50f, 0.90f, scale = 1.0f, opacity = 0.92f),
                    HudElementId.KILLFEED to HudElementPlacement(0.75f, 0.12f, scale = 0.90f, opacity = 0.82f)
                )
            )

            HudPreset.LEFT_HANDED -> mirroredHorizontal(preset(HudPreset.TWO_FINGER_THUMB))
        }

        fun mirroredHorizontal(source: HudLayoutConfig): HudLayoutConfig = HudLayoutConfig(
            HudElementId.entries.associateWith { id ->
                val p = source.placementFor(id)
                p.copy(xNorm = (1f - p.xNorm).coerceIn(MIN_X, MAX_X))
            }
        )

        /**
         * Safely parses a saved HUD layout JSON string. Missing or malformed entries fall back to defaults.
         */
        fun fromJson(raw: String?): HudLayoutConfig {
            val base = default().elements.toMutableMap()
            if (raw.isNullOrBlank()) return HudLayoutConfig(base)

            ENTRY_REGEX.findAll(raw).forEach { match ->
                val keyName = match.groupValues[1]
                val body = match.groupValues[2]
                val id = HudElementId.entries.firstOrNull { it.name == keyName } ?: return@forEach
                val fallback = base.getValue(id)

                val x = FLOAT_REGEX_CACHE.getValue("x").find(body)?.groupValues?.get(1)?.toFloatOrNull() ?: fallback.xNorm
                val y = FLOAT_REGEX_CACHE.getValue("y").find(body)?.groupValues?.get(1)?.toFloatOrNull() ?: fallback.yNorm
                val scale = FLOAT_REGEX_CACHE.getValue("scale").find(body)?.groupValues?.get(1)?.toFloatOrNull() ?: fallback.scale
                val opacity = FLOAT_REGEX_CACHE.getValue("opacity").find(body)?.groupValues?.get(1)?.toFloatOrNull() ?: fallback.opacity
                val visible = VISIBLE_REGEX.find(body)?.groupValues?.get(1)?.toBooleanStrictOrNull() ?: fallback.visible

                base[id] = HudElementPlacement(
                    xNorm = x,
                    yNorm = y,
                    scale = scale,
                    opacity = opacity,
                    visible = if (!id.optional) true else visible
                ).clamped()
            }
            return HudLayoutConfig(base)
        }
    }
}
