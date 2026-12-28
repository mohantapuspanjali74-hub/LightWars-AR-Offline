package com.lightwars.ar.combat

import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.weapons.WeaponId

/**
 * Combat state, hit registration, and match scoring contracts.
 */
data class HitEvent(
    val shooterId: String,
    val targetId: String,
    val weaponId: WeaponId,
    val impactPoint: Vec3,
    val damage: Int,
    val isHeadshot: Boolean,
    val timestampMs: Long
)

data class PlayerCombatState(
    val playerId: String,
    val callsign: String,
    val health: Int = 100,
    val maxHealth: Int = 100,
    val shield: Int = 50,
    val eliminations: Int = 0,
    val deaths: Int = 0
)
