package com.lightwars.ar.weapons

/**
 * Weapon archetypes and firing configuration contracts.
 */
enum class WeaponId {
    PULSE_PISTOL,
    LIGHT_RIFLE,
    ION_SCATTER,
    PLASMA_SNIPER
}

data class WeaponSpec(
    val id: WeaponId,
    val displayName: String,
    val damage: Int,
    val fireRateMs: Long,
    val magazineSize: Int,
    val reloadDurationMs: Long,
    val maxRangeMeters: Float
)
