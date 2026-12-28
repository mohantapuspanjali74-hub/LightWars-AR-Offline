package com.lightwars.ar.ar

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared spatial types and contracts for ARCore session management,
 * offline marker-based shared-space calibration, and depth-based cover occlusion.
 */
data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

    fun length(): Float = sqrt(x * x + y * y + z * z)

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, -1f)
    }

    fun distanceTo(other: Vec3): Float = (this - other).length()
}

data class PoseSnapshot(
    val position: Vec3 = Vec3(),
    val forward: Vec3 = Vec3(0f, 0f, -1f),
    val timestampNanos: Long = 0L
)

enum class ArSupportStatus {
    SUPPORTED_INSTALLED,
    SUPPORTED_NEEDS_INSTALL,
    UNKNOWN_CHECKING,
    UNSUPPORTED,
    ERROR
}

enum class ArMode {
    MENU,
    LIVE_AR,
    SIMULATION_NO_AR
}

enum class CalibrationState {
    UNSCANNED,
    CALIBRATED,
    RE_SYNCING
}

/**
 * Gravity-leveled rigid transform between ARCore world space and shared arena space
 * where the physical calibration marker defines origin (0, 0, 0) and forward (0, 0, -1).
 *
 * Right-handed convention (+X right, +Y up, -Z forward):
 *   worldForward = (-sin(yawRadians), 0, -cos(yawRadians))
 *   shared = R_y(-yawRadians) * (world - originWorld)
 *   world  = R_y(+yawRadians) * shared + originWorld
 */
data class OriginTransform(
    val originWorld: Vec3 = Vec3(),
    val yawRadians: Float = 0f,
    val worldToShared4x4: FloatArray = identity4x4(),
    val sharedToWorld4x4: FloatArray = identity4x4()
) {
    fun worldToShared(worldPoint: Vec3): Vec3 {
        val dx = worldPoint.x - originWorld.x
        val dy = worldPoint.y - originWorld.y
        val dz = worldPoint.z - originWorld.z
        val c = cos(-yawRadians)
        val s = sin(-yawRadians)
        return Vec3(
            x = dx * c + dz * s,
            y = dy,
            z = -dx * s + dz * c
        )
    }

    fun sharedToWorld(sharedPoint: Vec3): Vec3 {
        val c = cos(yawRadians)
        val s = sin(yawRadians)
        return Vec3(
            x = sharedPoint.x * c + sharedPoint.z * s + originWorld.x,
            y = sharedPoint.y + originWorld.y,
            z = -sharedPoint.x * s + sharedPoint.z * c + originWorld.z
        )
    }

    fun worldDirToShared(worldDir: Vec3): Vec3 {
        val c = cos(-yawRadians)
        val s = sin(-yawRadians)
        return Vec3(
            x = worldDir.x * c + worldDir.z * s,
            y = worldDir.y,
            z = -worldDir.x * s + worldDir.z * c
        ).normalized()
    }

    fun sharedDirToWorld(sharedDir: Vec3): Vec3 {
        val c = cos(yawRadians)
        val s = sin(yawRadians)
        return Vec3(
            x = sharedDir.x * c + sharedDir.z * s,
            y = sharedDir.y,
            z = -sharedDir.x * s + sharedDir.z * c
        ).normalized()
    }

    fun worldPoseToShared(pose: PoseSnapshot): PoseSnapshot = PoseSnapshot(
        position = worldToShared(pose.position),
        forward = worldDirToShared(pose.forward),
        timestampNanos = pose.timestampNanos
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OriginTransform) return false
        return originWorld == other.originWorld &&
            yawRadians == other.yawRadians &&
            worldToShared4x4.contentEquals(other.worldToShared4x4) &&
            sharedToWorld4x4.contentEquals(other.sharedToWorld4x4)
    }

    override fun hashCode(): Int {
        var result = originWorld.hashCode()
        result = 31 * result + yawRadians.hashCode()
        result = 31 * result + worldToShared4x4.contentHashCode()
        result = 31 * result + sharedToWorld4x4.contentHashCode()
        return result
    }

    companion object {
        val IDENTITY = OriginTransform()

        fun identity4x4(): FloatArray = floatArrayOf(
            1f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f,
            0f, 0f, 1f, 0f,
            0f, 0f, 0f, 1f
        )
    }
}

data class CalibrationSnapshot(
    val state: CalibrationState = CalibrationState.UNSCANNED,
    val transform: OriginTransform? = null,
    val syncCount: Int = 0,
    val lastSyncDriftMeters: Float? = null,
    val lastSyncEpochMs: Long = 0L,
    val markerName: String = "lightwars_origin_marker"
)

enum class DepthSource {
    ARCORE_DEPTH_16,
    SIMULATED,
    UNAVAILABLE
}

data class OcclusionResult(
    val isBlocked: Boolean,
    val wallDistanceMeters: Float?,
    val targetDistanceMeters: Float,
    val toleranceMeters: Float,
    val hitPointWorld: Vec3?,
    val hitPointShared: Vec3?,
    val source: DepthSource
)

data class ArSessionUiState(
    val mode: ArMode = ArMode.MENU,
    val isSessionActive: Boolean = false,
    val depthSupported: Boolean = false,
    val depthModeLabel: String = "Unknown",
    val cameraPermissionGranted: Boolean = false,
    val trackingStateLabel: String = "Waiting",
    val trackingFailureReason: String? = null,
    val calibration: CalibrationSnapshot = CalibrationSnapshot(),
    val cameraPoseWorld: PoseSnapshot = PoseSnapshot(),
    val cameraPoseShared: PoseSnapshot = PoseSnapshot(),
    val centerDepthMeters: Float? = null,
    val depthSource: DepthSource = DepthSource.UNAVAILABLE,
    val lastOcclusion: OcclusionResult? = null,
    val simulatedWallDistanceMeters: Float? = null,
    val simulatedTargetDistanceMeters: Float = 3.5f,
    val lightIntensity: Float = 0.85f,
    val statusMessage: String = "Ready",
    val errorMessage: String? = null
)
