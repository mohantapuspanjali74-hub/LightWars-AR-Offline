package com.lightwars.ar.network

import com.lightwars.ar.ar.Vec3
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin multiplayer pose synchronization engine:
 * - Drops out-of-order / duplicate packets using per-peer sequence numbers + timestamps.
 * - Smooths remote player movement at 60 FPS between 30 Hz network ticks via position **Lerp**
 *   and orientation **Slerp** (unit-quaternion spherical interpolation, zero ±π wrap snapping).
 * - Applies velocity-based **dead-reckoning** (bounded to [MAX_DEAD_RECKON_MS]) on dropped frames.
 * - Detects sequence gaps and stalled peers to trigger automatic packet **re-sync** requests.
 */
class PoseSynchronizer(
    private val interpRatePerSec: Float = 14f,
    private val maxDeadReckonMs: Long = MAX_DEAD_RECKON_MS,
    private val maxSpeedMps: Float = MAX_PLAYER_SPEED_MPS,
    private val teleportSnapMeters: Float = TELEPORT_SNAP_METERS,
    private val resyncGapThreshold: Int = RESYNC_GAP_THRESHOLD,
    private val resyncStaleMs: Long = RESYNC_STALE_MS
) {
    private data class PeerTrack(
        var lastSequence: Int,
        var lastTimestampMs: Long,
        var lastReceivedLocalMs: Long,
        var lastSampleLocalMs: Long,
        var displayPos: Vec3,
        var displayYaw: Float,
        var displayPitch: Float,
        var targetPos: Vec3,
        var targetYaw: Float,
        var targetPitch: Float,
        var velocity: Vec3,
        var isFiring: Boolean,
        var tracer: LaserTracer?,
        var pendingResync: Boolean = false,
        var lastResyncRequestedMs: Long = 0L
    )

    private val tracks = mutableMapOf<String, PeerTrack>()

    @Synchronized
    fun onPacketReceived(packet: PlayerPosePacket, nowLocalMs: Long = System.currentTimeMillis()): Boolean {
        val existing = tracks[packet.playerId]
        if (existing == null) {
            tracks[packet.playerId] = PeerTrack(
                lastSequence = packet.sequence,
                lastTimestampMs = packet.timestampMs,
                lastReceivedLocalMs = nowLocalMs,
                lastSampleLocalMs = nowLocalMs,
                displayPos = packet.position,
                displayYaw = packet.yawRadians,
                displayPitch = packet.pitchRadians,
                targetPos = packet.position,
                targetYaw = packet.yawRadians,
                targetPitch = packet.pitchRadians,
                velocity = Vec3(),
                isFiring = packet.isFiring,
                tracer = packet.tracer
            )
            return true
        }

        // Strict ordering gate: drop out-of-order or duplicate packets
        if (packet.sequence > 0 && existing.lastSequence > 0) {
            if (packet.sequence <= existing.lastSequence) {
                return false
            }
            if (packet.sequence - existing.lastSequence > resyncGapThreshold) {
                existing.pendingResync = true
            }
        } else if (packet.timestampMs < existing.lastTimestampMs) {
            return false
        }

        val dtSec = ((packet.timestampMs - existing.lastTimestampMs) / 1000f)
            .takeIf { it > 0.005f && it < 1.0f }
            ?: ((nowLocalMs - existing.lastReceivedLocalMs) / 1000f).coerceIn(0.016f, 0.5f)

        val rawDelta = packet.position - existing.targetPos
        val dist = rawDelta.length()
        val estVel = if (dist > teleportSnapMeters) {
            // Hard snap on respawn / origin re-sync rather than smearing across the room
            existing.displayPos = packet.position
            existing.displayYaw = packet.yawRadians
            existing.displayPitch = packet.pitchRadians
            Vec3()
        } else {
            val speed = dist / dtSec
            if (speed > maxSpeedMps && speed > 0.001f) {
                rawDelta * (maxSpeedMps / (speed * dtSec))
            } else {
                rawDelta * (1f / dtSec)
            }
        }

        existing.lastSequence = packet.sequence
        existing.lastTimestampMs = packet.timestampMs
        existing.lastReceivedLocalMs = nowLocalMs
        existing.targetPos = packet.position
        existing.targetYaw = packet.yawRadians
        existing.targetPitch = packet.pitchRadians
        existing.velocity = estVel
        existing.isFiring = packet.isFiring
        existing.tracer = packet.tracer
        return true
    }

    /**
     * Advances every tracked peer with smooth 60 FPS Lerp (position) + Slerp (orientation)
     * and bounded dead-reckoning extrapolation between 30 Hz network ticks.
     */
    @Synchronized
    fun sampleSmoothedPoses(nowLocalMs: Long = System.currentTimeMillis()): Map<String, PlayerPosePacket> {
        if (tracks.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, PlayerPosePacket>(tracks.size)
        for ((playerId, t) in tracks) {
            val dtSec = ((nowLocalMs - t.lastSampleLocalMs) / 1000f).coerceIn(0f, 0.1f)
            t.lastSampleLocalMs = nowLocalMs

            // Bounded dead-reckoning when frames are momentarily delayed
            val sinceRecvMs = (nowLocalMs - t.lastReceivedLocalMs).coerceAtLeast(0L)
            val deadReckonSec = (sinceRecvMs.coerceAtMost(maxDeadReckonMs)) / 1000f
            val predictedTarget = t.targetPos + (t.velocity * deadReckonSec)

            val alpha = (1f - kotlin.math.exp((-interpRatePerSec * dtSec).toDouble()).toFloat()).coerceIn(0f, 1f)
            t.displayPos = lerpVec3(t.displayPos, predictedTarget, alpha)

            val (yaw, pitch) = slerpYawPitch(
                t.displayYaw,
                t.displayPitch,
                t.targetYaw,
                t.targetPitch,
                alpha
            )
            t.displayYaw = yaw
            t.displayPitch = pitch

            result[playerId] = PlayerPosePacket(
                playerId = playerId,
                position = t.displayPos,
                yawRadians = t.displayYaw,
                pitchRadians = t.displayPitch,
                isFiring = t.isFiring,
                tracer = t.tracer,
                sequence = t.lastSequence,
                timestampMs = t.lastTimestampMs
            )
        }
        return result
    }

    /**
     * Returns peer IDs needing a pose re-sync (large sequence gap or temporarily stalled stream).
     */
    @Synchronized
    fun consumeResyncRequests(nowLocalMs: Long = System.currentTimeMillis()): List<String> {
        val out = mutableListOf<String>()
        tracks.forEach { (id, t) ->
            val stale = (nowLocalMs - t.lastReceivedLocalMs) >= resyncStaleMs
            val cooldownOk = (nowLocalMs - t.lastResyncRequestedMs) >= 1_500L
            if ((t.pendingResync || stale) && cooldownOk) {
                t.pendingResync = false
                t.lastResyncRequestedMs = nowLocalMs
                out.add(id)
            }
        }
        return out
    }

    @Synchronized
    fun removePeer(playerId: String) {
        tracks.remove(playerId)
    }

    @Synchronized
    fun clear() {
        tracks.clear()
    }

    companion object {
        const val MAX_DEAD_RECKON_MS = 220L
        const val MAX_PLAYER_SPEED_MPS = 4.5f
        const val TELEPORT_SNAP_METERS = 3.0f
        const val RESYNC_GAP_THRESHOLD = 10
        const val RESYNC_STALE_MS = 1_200L

        fun lerpVec3(a: Vec3, b: Vec3, t: Float): Vec3 {
            val k = t.coerceIn(0f, 1f)
            return Vec3(
                x = a.x + (b.x - a.x) * k,
                y = a.y + (b.y - a.y) * k,
                z = a.z + (b.z - a.z) * k
            )
        }

        /**
         * Quaternion **Slerp** for yaw/pitch angles (prevents ±π wraparound snapping).
         */
        fun slerpYawPitch(
            yawA: Float,
            pitchA: Float,
            yawB: Float,
            pitchB: Float,
            t: Float
        ): Pair<Float, Float> {
            val k = t.coerceIn(0f, 1f)
            val qa = Quat.fromYawPitch(yawA, pitchA)
            val qb = Quat.fromYawPitch(yawB, pitchB)
            val q = Quat.slerp(qa, qb, k)
            return q.toYawPitch()
        }

        fun normalizeAngleRad(rad: Float): Float {
            var a = rad
            while (a > PI.toFloat()) a -= (2.0 * PI).toFloat()
            while (a < -PI.toFloat()) a += (2.0 * PI).toFloat()
            return a
        }
    }
}

private data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    fun normalized(): Quat {
        val len = sqrt(w * w + x * x + y * y + z * z)
        return if (len > 1e-6f) Quat(w / len, x / len, y / len, z / len) else Quat(1f, 0f, 0f, 0f)
    }

    fun toYawPitch(): Pair<Float, Float> {
        // Reconstruct forward vector from yaw-then-pitch quaternion
        val sinPitch = (2f * (w * x - y * z)).coerceIn(-1f, 1f)
        val pitch = kotlin.math.asin(sinPitch)
        val yaw = kotlin.math.atan2(2f * (w * y + x * z), 1f - 2f * (x * x + y * y))
        return yaw to pitch
    }

    companion object {
        fun fromYawPitch(yaw: Float, pitch: Float): Quat {
            val hy = yaw * 0.5f
            val hp = pitch * 0.5f
            val cy = cos(hy); val sy = sin(hy)
            val cp = cos(hp); val sp = sin(hp)
            // q = qYaw(Y) * qPitch(X)
            return Quat(
                w = cy * cp,
                x = cy * sp,
                y = sy * cp,
                z = -sy * sp
            ).normalized()
        }

        fun slerp(a: Quat, b: Quat, t: Float): Quat {
            var dot = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            val target = if (dot < 0f) {
                dot = -dot
                Quat(-b.w, -b.x, -b.y, -b.z)
            } else {
                b
            }
            if (dot > 0.9995f) {
                return Quat(
                    w = a.w + (target.w - a.w) * t,
                    x = a.x + (target.x - a.x) * t,
                    y = a.y + (target.y - a.y) * t,
                    z = a.z + (target.z - a.z) * t
                ).normalized()
            }
            val theta0 = acos(dot.coerceIn(-1f, 1f))
            val theta = theta0 * t
            val sinTheta0 = sin(theta0)
            val s0 = cos(theta) - dot * sin(theta) / sinTheta0
            val s1 = sin(theta) / sinTheta0
            return Quat(
                w = a.w * s0 + target.w * s1,
                x = a.x * s0 + target.x * s1,
                y = a.y * s0 + target.y * s1,
                z = a.z * s0 + target.z * s1
            ).normalized()
        }
    }
}
