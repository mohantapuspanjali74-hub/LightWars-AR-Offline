package com.lightwars.ar.combat

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Local player vitality & combat state machine:
 * - 100 HP + 50 Energy Shield
 * - Shield regenerates smoothly after 4.0s out of combat
 * - 5.0s respawn timer when eliminated
 * - 2.0s post-spawn invulnerability shield
 */
class CombatController(
    playerId: String = "local",
    callsign: String = "Pilot-01"
) {
    private var lastDamageMs: Long = 0L
    private var respawnEndMs: Long = 0L
    private var spawnShieldEndMs: Long = 0L

    private val _state = MutableStateFlow(PlayerCombatState(playerId = playerId, callsign = callsign))
    val state: StateFlow<PlayerCombatState> = _state.asStateFlow()

    fun spawn(nowMs: Long = System.currentTimeMillis()) {
        spawnShieldEndMs = nowMs + CombatDefaults.SPAWN_SHIELD_DURATION_MS
        respawnEndMs = 0L
        _state.value = _state.value.copy(
            health = CombatDefaults.MAX_HEALTH,
            shield = CombatDefaults.MAX_SHIELD.toFloat(),
            isAlive = true,
            spawnShieldRemainingMs = CombatDefaults.SPAWN_SHIELD_DURATION_MS,
            respawnRemainingMs = 0L
        )
    }

    fun applyDamage(amount: Int, nowMs: Long = System.currentTimeMillis()): DamageOutcome {
        val current = _state.value
        if (!current.isAlive || amount <= 0) {
            return DamageOutcome(applied = false)
        }
        if (nowMs < spawnShieldEndMs) {
            return DamageOutcome(applied = false, blockedBySpawnShield = true)
        }

        lastDamageMs = nowMs
        val incoming = amount.toFloat()
        val prevShield = current.shield
        val absorbed = incoming.coerceAtMost(prevShield)
        val remainingShield = (prevShield - absorbed).coerceAtLeast(0f)
        val shieldBroken = prevShield > 0f && remainingShield <= 0f
        val overflow = (incoming - absorbed).coerceAtLeast(0f).toInt()
        val nextHealth = (current.health - overflow).coerceAtLeast(0)
        val eliminated = nextHealth == 0

        if (eliminated) {
            respawnEndMs = nowMs + CombatDefaults.RESPAWN_DURATION_MS
            spawnShieldEndMs = 0L
        }

        _state.value = current.copy(
            health = nextHealth,
            shield = remainingShield,
            isAlive = !eliminated,
            lastDamagedEpochMs = nowMs,
            respawnRemainingMs = if (eliminated) CombatDefaults.RESPAWN_DURATION_MS else 0L,
            deaths = if (eliminated) current.deaths + 1 else current.deaths
        )

        return DamageOutcome(
            applied = true,
            shieldAbsorbed = absorbed.toInt(),
            healthDamage = overflow,
            shieldBroken = shieldBroken,
            eliminated = eliminated
        )
    }

    fun recordElimination() {
        val current = _state.value
        _state.value = current.copy(eliminations = current.eliminations + 1)
    }

    /**
     * Advances shield regeneration (after 4s out of combat), spawn shield timer,
     * and automatic 5s respawn transition. Returns true if the player just respawned.
     */
    fun tick(deltaSeconds: Float, nowMs: Long = System.currentTimeMillis()): Boolean {
        val dt = deltaSeconds.coerceIn(0f, 0.5f)
        val current = _state.value
        var justRespawned = false

        if (!current.isAlive) {
            val remaining = (respawnEndMs - nowMs).coerceAtLeast(0L)
            if (remaining == 0L && respawnEndMs > 0L) {
                spawn(nowMs)
                justRespawned = true
            } else {
                _state.value = current.copy(respawnRemainingMs = remaining)
            }
            return justRespawned
        }

        val spawnShieldLeft = (spawnShieldEndMs - nowMs).coerceAtLeast(0L)
        var nextShield = current.shield
        val timeOutOfCombat = nowMs - lastDamageMs
        if (nextShield < current.maxShield &&
            (lastDamageMs == 0L || timeOutOfCombat >= CombatDefaults.SHIELD_REGEN_DELAY_MS)
        ) {
            nextShield = (nextShield + CombatDefaults.SHIELD_REGEN_PER_SEC * dt)
                .coerceAtMost(current.maxShield.toFloat())
        }

        _state.value = current.copy(
            shield = nextShield,
            spawnShieldRemainingMs = spawnShieldLeft,
            respawnRemainingMs = 0L
        )
        return false
    }
}
