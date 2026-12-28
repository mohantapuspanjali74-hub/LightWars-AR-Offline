package com.lightwars.ar.ar

/**
 * Shared spatial types and contracts for ARCore session management,
 * local anchor calibration, and depth-aware rendering via SceneView/Filament.
 */
data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f
)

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
