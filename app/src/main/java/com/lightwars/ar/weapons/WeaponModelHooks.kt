package com.lightwars.ar.weapons

import android.content.Context

/**
 * Optional `assets/models/<slug>.glb` override hook.
 * Drop a custom glTF/GLB blaster model into `app/src/main/assets/models/` matching a weapon's
 * [WeaponSpec.modelAssetSlug] (e.g. `vx9_pulse_rifle.glb`) and SceneView/Filament can load it
 * without modifying any Kotlin source code.
 */
object WeaponModelHooks {
    const val MODELS_DIR = "models"

    fun assetPathFor(spec: WeaponSpec): String = "$MODELS_DIR/${spec.modelAssetSlug}"

    fun resolveOverrideAsset(context: Context, spec: WeaponSpec): String? {
        if (spec.modelAssetSlug.isBlank()) return null
        return try {
            val available = context.assets.list(MODELS_DIR)?.toSet() ?: return null
            if (spec.modelAssetSlug in available) assetPathFor(spec) else null
        } catch (_: Throwable) {
            null
        }
    }
}
