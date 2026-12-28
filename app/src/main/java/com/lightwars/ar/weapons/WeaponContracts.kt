package com.lightwars.ar.weapons

import com.lightwars.ar.ar.Vec3

/**
 * Weapon archetypes and specification contracts for LightWars AR.
 */
enum class WeaponId {
    LIGHT_RIFLE,   // VX-9 Pulse Rifle
    ION_SCATTER,   // M44 Scatter Blaster
    PLASMA_SNIPER, // K-7 Rail Sniper
    PULSE_PISTOL   // Arc Plasma Pistol
}

enum class FireMode {
    FULL_AUTO,
    SEMI_AUTO
}

data class WeaponSpec(
    val id: WeaponId,
    val displayName: String,
    val shortName: String,
    val fireMode: FireMode,
    val damage: Int,
    val headshotDamage: Int,
    val pelletCount: Int = 1,
    val spreadDegrees: Float = 0f,
    val fireRateMs: Long,
    val magazineSize: Int, // 0 means infinite ammo with overheat bar
    val reloadDurationMs: Long,
    val maxRangeMeters: Float,
    val recoilKick: Float,
    val adsZoomFactor: Float = 1.0f,
    val adsSpreadMultiplier: Float = 0.4f,
    val adsRecoilMultiplier: Float = 0.6f,
    val usesOverheat: Boolean = false,
    val heatPerShot: Float = 0f,
    val coolRatePerSec: Float = 0.28f,
    val manualVentCoolRatePerSec: Float = 0.85f,
    val modelAssetSlug: String = "",
    val boltColorHex: Long
)

data class WeaponRuntimeState(
    val spec: WeaponSpec,
    val ammoInMag: Int,
    val isReloading: Boolean = false,
    val reloadProgress: Float = 0f,
    val equipProgress: Float = 1f,
    val heat: Float = 0f,
    val isOverheated: Boolean = false,
    val isVenting: Boolean = false,
    val isAdsActive: Boolean = false,
    val recoilOffset: Float = 0f,
    val lastFiredEpochMs: Long = 0L
)

data class FiredShotResult(
    val weapon: WeaponSpec,
    val rays: List<Vec3>,
    val muzzleFlashIntensity: Float,
    val recoilKick: Float
)
