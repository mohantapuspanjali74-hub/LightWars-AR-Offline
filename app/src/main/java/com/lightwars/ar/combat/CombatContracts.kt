package com.lightwars.ar.combat

import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.weapons.WeaponId

/**
 * Combat constants matching Milestone 4 rules:
 * - 100 HP + 50 Energy Shield
 * - Shield regenerates after 4.0s out of combat
 * - 5.0s respawn timer
 * - 2.0s post-spawn invulnerability shield
 */
object CombatDefaults {
    const val MAX_HEALTH = 100
    const val MAX_SHIELD = 50
    const val SHIELD_REGEN_DELAY_MS = 4_000L
    const val SHIELD_REGEN_PER_SEC = 15f
    const val RESPAWN_DURATION_MS = 5_000L
    const val SPAWN_SHIELD_DURATION_MS = 2_000L
    const val LOW_HP_THRESHOLD = 30
    const val HEAD_RADIUS_METERS = 0.16f
    const val TORSO_RADIUS_METERS = 0.24f
    const val TORSO_TOP_OFFSET_Y = -0.18f
    const val TORSO_BOTTOM_OFFSET_Y = -0.88f
}

enum class HitZone(val multiplier: Float) {
    HEAD(2.0f),
    TORSO(1.0f)
}

data class HitResult3D(
    val targetId: String,
    val zone: HitZone,
    val distanceMeters: Float,
    val impactPoint: Vec3
)

data class HitEvent(
    val shooterId: String,
    val targetId: String,
    val weaponId: WeaponId,
    val impactPoint: Vec3,
    val damage: Int,
    val isHeadshot: Boolean,
    val shieldBroken: Boolean = false,
    val eliminated: Boolean = false,
    val timestampMs: Long
)

data class DamageOutcome(
    val applied: Boolean,
    val blockedBySpawnShield: Boolean = false,
    val shieldAbsorbed: Int = 0,
    val healthDamage: Int = 0,
    val shieldBroken: Boolean = false,
    val eliminated: Boolean = false
)

data class PlayerCombatState(
    val playerId: String,
    val callsign: String,
    val health: Int = CombatDefaults.MAX_HEALTH,
    val maxHealth: Int = CombatDefaults.MAX_HEALTH,
    val shield: Float = CombatDefaults.MAX_SHIELD.toFloat(),
    val maxShield: Int = CombatDefaults.MAX_SHIELD,
    val isAlive: Boolean = true,
    val spawnShieldRemainingMs: Long = 0L,
    val respawnRemainingMs: Long = 0L,
    val lastDamagedEpochMs: Long = 0L,
    val eliminations: Int = 0,
    val deaths: Int = 0
) {
    val isSpawnShieldActive: Boolean get() = isAlive && spawnShieldRemainingMs > 0L
    val isLowHealth: Boolean get() = isAlive && health <= CombatDefaults.LOW_HP_THRESHOLD
}
