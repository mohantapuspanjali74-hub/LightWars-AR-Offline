package com.lightwars.ar.ai

import com.lightwars.ar.ar.DepthOcclusionChecker
import com.lightwars.ar.ar.Vec3
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class TargetDrone(
    val id: String,
    val wave: Int,
    val anchorCenter: Vec3,
    val position: Vec3,
    val radiusMeters: Float = 0.42f,
    val health: Int,
    val maxHealth: Int,
    val strafeSpeed: Float,
    val strafeAmplitude: Float,
    val bobAmplitude: Float,
    val phaseOffsetRad: Float,
    val lastHitEpochMs: Long = 0L,
    val nextFireEpochMs: Long = 0L
)

data class DroneWaveState(
    val waveNumber: Int = 1,
    val totalDestroyed: Int = 0,
    val drones: List<TargetDrone> = emptyList()
)

/**
 * Offline Solo AI drone wave manager spawning floating, strafing neon target drones
 * around the player's calibrated AR space in escalating waves.
 *
 * Always spawns drones in front of the nearest measured depth surface (clamped `0.6m`
 * closer than any wall) with generous hit-sphere radii for fair mobile aim.
 */
class DroneWaveManager(
    private val random: Random = Random.Default
) {
    private var elapsedSec: Float = 0f
    private var waveCenter: Vec3 = Vec3(0f, 1.45f, -3.5f)
    private var lastKnownWallDepthMeters: Float? = null
    private var nextDroneUid: Int = 1

    private val _state = MutableStateFlow(DroneWaveState())
    val state: StateFlow<DroneWaveState> = _state.asStateFlow()

    fun updateNearestWallDepth(meters: Float?) {
        lastKnownWallDepthMeters = meters?.takeIf {
            it.isFinite() &&
                it > DepthOcclusionChecker.MIN_VALID_DEPTH_METERS &&
                it <= DepthOcclusionChecker.MAX_VALID_DEPTH_METERS
        }
    }

    fun startWaves(
        playerForwardPos: Vec3 = Vec3(0f, 1.45f, -3.5f),
        nearestWallDepthMeters: Float? = lastKnownWallDepthMeters,
        nowMs: Long = System.currentTimeMillis()
    ) {
        waveCenter = playerForwardPos
        updateNearestWallDepth(nearestWallDepthMeters)
        elapsedSec = 0f
        nextDroneUid = 1
        spawnWave(waveNumber = 1, totalDestroyed = 0, nowMs = nowMs)
    }

    /**
     * Advances drone sinusoidal strafing, bobbing, and returns incoming damage if any drone fires.
     */
    fun tick(deltaSeconds: Float, nowMs: Long = System.currentTimeMillis()): Int {
        val dt = deltaSeconds.coerceIn(0f, 0.2f)
        elapsedSec += dt
        val current = _state.value
        if (current.drones.isEmpty()) return 0

        val maxDepthZ = computeMaxSpawnDistance(lastKnownWallDepthMeters)
        var incomingDamage = 0
        val updated = current.drones.map { drone ->
            val t = elapsedSec * drone.strafeSpeed + drone.phaseOffsetRad
            val rawZ = drone.anchorCenter.z + cos(t * 0.55f) * 0.35f
            val clampedZ = rawZ.coerceIn(-maxDepthZ, -MIN_SPAWN_DISTANCE_METERS)
            val pos = Vec3(
                x = drone.anchorCenter.x + sin(t) * drone.strafeAmplitude,
                y = drone.anchorCenter.y + cos(t * 1.4f) * drone.bobAmplitude,
                z = clampedZ
            )
            var nextFire = drone.nextFireEpochMs
            if (nextFire > 0L && nowMs >= nextFire) {
                incomingDamage += (8 + drone.wave * 2).coerceAtMost(24)
                val cooldownMs = (4_200L - drone.wave * 320L).coerceAtLeast(1_800L)
                nextFire = nowMs + cooldownMs + random.nextLong(0L, 900L)
            }
            drone.copy(position = pos, nextFireEpochMs = nextFire)
        }
        _state.value = current.copy(drones = updated)
        return incomingDamage
    }

    /**
     * Applies damage to a drone. Returns true if the drone was destroyed (and auto-spawns next wave when cleared).
     */
    fun damageDrone(droneId: String, damage: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        val current = _state.value
        val target = current.drones.find { it.id == droneId } ?: return false
        val remainingHp = (target.health - damage.coerceAtLeast(1)).coerceAtLeast(0)
        return if (remainingHp == 0) {
            val remaining = current.drones.filterNot { it.id == droneId }
            val destroyed = current.totalDestroyed + 1
            if (remaining.isEmpty()) {
                spawnWave(waveNumber = current.waveNumber + 1, totalDestroyed = destroyed, nowMs = nowMs)
            } else {
                _state.value = current.copy(drones = remaining, totalDestroyed = destroyed)
            }
            true
        } else {
            val updated = current.drones.map {
                if (it.id == droneId) it.copy(health = remainingHp, lastHitEpochMs = nowMs) else it
            }
            _state.value = current.copy(drones = updated)
            false
        }
    }

    fun clear() {
        _state.value = DroneWaveState()
    }

    private fun spawnWave(waveNumber: Int, totalDestroyed: Int, nowMs: Long) {
        val count = (2 + waveNumber).coerceAtMost(8)
        val hp = 45 + (waveNumber - 1) * 18
        val speed = 0.85f + (waveNumber - 1) * 0.22f
        val maxDist = computeMaxSpawnDistance(lastKnownWallDepthMeters)
        val drones = List(count) { i ->
            // Fan drones gracefully in front of player inside [-55 deg .. +55 deg] arc
            val spreadNorm = if (count == 1) 0f else (i.toFloat() / (count - 1).toFloat()) * 2f - 1f
            val angle = spreadNorm * (PI.toFloat() * 0.30f)
            val baseDist = 2.6f + (i % 3) * 0.85f
            val dist = baseDist.coerceAtMost(maxDist).coerceAtLeast(MIN_SPAWN_DISTANCE_METERS)
            val anchor = Vec3(
                x = waveCenter.x + sin(angle) * dist,
                y = waveCenter.y + (if (i % 2 == 0) 0.14f else -0.16f),
                z = -dist * cos(angle)
            )
            val firstFireDelay = 3_200L + random.nextLong(600L, 2_800L)
            TargetDrone(
                id = "drone-${nextDroneUid++}",
                wave = waveNumber,
                anchorCenter = anchor,
                position = anchor,
                radiusMeters = (0.42f - (waveNumber - 1) * 0.01f).coerceAtLeast(0.34f),
                health = hp,
                maxHealth = hp,
                strafeSpeed = speed + (i % 2) * 0.18f,
                strafeAmplitude = (0.48f + (i % 3) * 0.18f).coerceAtMost(maxDist * 0.32f),
                bobAmplitude = 0.15f + (i % 2) * 0.07f,
                phaseOffsetRad = i * 1.3f,
                nextFireEpochMs = nowMs + firstFireDelay
            )
        }
        _state.value = DroneWaveState(
            waveNumber = waveNumber,
            totalDestroyed = totalDestroyed,
            drones = drones
        )
    }

    companion object {
        const val WALL_CLEARANCE_METERS = 0.60f
        const val MIN_SPAWN_DISTANCE_METERS = 1.20f
        const val DEFAULT_MAX_SPAWN_DISTANCE_METERS = 5.20f

        /**
         * Clamps drone spawn distance to at least `0.60m` closer than the nearest valid wall depth.
         */
        fun computeMaxSpawnDistance(nearestWallDepthMeters: Float?): Float {
            if (nearestWallDepthMeters == null ||
                !nearestWallDepthMeters.isFinite() ||
                nearestWallDepthMeters <= DepthOcclusionChecker.MIN_VALID_DEPTH_METERS ||
                nearestWallDepthMeters > DepthOcclusionChecker.MAX_VALID_DEPTH_METERS
            ) {
                return DEFAULT_MAX_SPAWN_DISTANCE_METERS
            }
            return (nearestWallDepthMeters - WALL_CLEARANCE_METERS)
                .coerceIn(MIN_SPAWN_DISTANCE_METERS, DEFAULT_MAX_SPAWN_DISTANCE_METERS)
        }
    }
}
