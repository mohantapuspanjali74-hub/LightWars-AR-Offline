package com.lightwars.ar.ar

import android.content.Context
import android.graphics.BitmapFactory
import com.google.ar.core.AugmentedImage
import com.google.ar.core.AugmentedImageDatabase
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Offline shared-space calibrator backed by ARCore AugmentedImageDatabase (no Cloud Anchors).
 *
 * When any player scans assets/calibration_marker.png, computes a gravity-aligned
 * world-to-marker transform so the marker becomes (0, 0, 0) with shared forward (0, 0, -1).
 *
 * Calling [reSyncOrigin] keeps the current transform live until the marker is spotted again,
 * letting players fix AR drift mid-match without disconnecting or resetting their session.
 */
class SharedOriginCalibrator(
    private val markerAssetPath: String = DEFAULT_MARKER_ASSET,
    private val markerName: String = DEFAULT_MARKER_NAME,
    private val markerWidthMeters: Float = DEFAULT_MARKER_WIDTH_METERS
) {
    private val _snapshot = MutableStateFlow(CalibrationSnapshot(markerName = markerName))
    val snapshot: StateFlow<CalibrationSnapshot> = _snapshot.asStateFlow()

    val currentTransform: OriginTransform?
        get() = _snapshot.value.transform

    /**
     * Builds an ARCore [AugmentedImageDatabase] from the bundled high-contrast marker PNG.
     * Returns null safely if the asset cannot be decoded on a malformed build.
     */
    fun buildImageDatabase(context: Context, session: Session): AugmentedImageDatabase? {
        return try {
            val bitmap = context.assets.open(markerAssetPath).use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return null
            AugmentedImageDatabase(session).apply {
                addImage(markerName, bitmap, markerWidthMeters)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Inspects updated [AugmentedImage] trackables from the latest ARCore frame.
     * Only locks when tracking state is [TrackingState.TRACKING] and method is [AugmentedImage.TrackingMethod.FULL_TRACKING]
     * (so estimated/last-known poses never corrupt the shared origin).
     */
    fun processAugmentedImages(
        images: Collection<AugmentedImage>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): Boolean {
        val current = _snapshot.value
        val shouldCapture = current.state == CalibrationState.UNSCANNED ||
            current.state == CalibrationState.RE_SYNCING
        if (!shouldCapture) return false

        val match = images.firstOrNull { image ->
            image.name == markerName &&
                image.trackingState == TrackingState.TRACKING &&
                image.trackingMethod == AugmentedImage.TrackingMethod.FULL_TRACKING
        } ?: return false

        applyMarkerPose(match.centerPose, nowEpochMs)
        return true
    }

    /**
     * Applies an ARCore [Pose] from the calibration marker as the shared world origin.
     */
    fun applyMarkerPose(
        markerPose: Pose,
        nowEpochMs: Long = System.currentTimeMillis()
    ) {
        val position = Vec3(markerPose.tx(), markerPose.ty(), markerPose.tz())
        // ARCore AugmentedImage local -Z points toward the top/FORWARD arrow of the marker PNG.
        val forwardArray = markerPose.transformPoint(floatArrayOf(0f, 0f, -1f))
        val forward = Vec3(
            forwardArray[0] - position.x,
            forwardArray[1] - position.y,
            forwardArray[2] - position.z
        )
        applyMarkerTransform(position, forward, nowEpochMs)
    }

    /**
     * Pure-Kotlin calibration entry point (also directly unit-testable on JVM without ARCore).
     */
    fun applyMarkerTransform(
        markerWorldPosition: Vec3,
        markerWorldForward: Vec3,
        nowEpochMs: Long = System.currentTimeMillis()
    ): OriginTransform {
        val previous = _snapshot.value
        val newTransform = computeOriginTransform(markerWorldPosition, markerWorldForward)
        val driftMeters = previous.transform?.originWorld?.distanceTo(markerWorldPosition)

        _snapshot.value = CalibrationSnapshot(
            state = CalibrationState.CALIBRATED,
            transform = newTransform,
            syncCount = previous.syncCount + 1,
            lastSyncDriftMeters = driftMeters,
            lastSyncEpochMs = nowEpochMs,
            markerName = markerName
        )
        return newTransform
    }

    /**
     * Enters one-tap drift re-sync without dropping the existing transform or LAN connection.
     * The next valid marker sighting atomically replaces the origin and records drift delta.
     */
    fun reSyncOrigin() {
        val current = _snapshot.value
        _snapshot.value = current.copy(
            state = if (current.transform != null) {
                CalibrationState.RE_SYNCING
            } else {
                CalibrationState.UNSCANNED
            }
        )
    }

    /**
     * Cancels an active re-sync and keeps the previous calibrated transform intact.
     */
    fun cancelReSync() {
        val current = _snapshot.value
        if (current.state == CalibrationState.RE_SYNCING && current.transform != null) {
            _snapshot.value = current.copy(state = CalibrationState.CALIBRATED)
        }
    }

    fun reset() {
        _snapshot.value = CalibrationSnapshot(markerName = markerName)
    }

    companion object {
        const val DEFAULT_MARKER_ASSET = "calibration_marker.png"
        const val DEFAULT_MARKER_NAME = "lightwars_origin_marker"
        const val DEFAULT_MARKER_WIDTH_METERS = 0.20f

        /**
         * Computes a gravity-leveled rigid [OriginTransform] from a marker's world position
         * and forward vector (local -Z axis). Pitch and roll are projected out onto the XZ
         * plane so minor table slant does not tilt the entire room arena.
         */
        fun computeOriginTransform(
            markerWorldPosition: Vec3,
            markerWorldForward: Vec3
        ): OriginTransform {
            val horizLen = kotlin.math.sqrt(
                markerWorldForward.x * markerWorldForward.x +
                    markerWorldForward.z * markerWorldForward.z
            )
            // worldForward = (-sin(yaw), 0, -cos(yaw)) => yaw = atan2(-fx, -fz)
            val yaw = if (horizLen > 1e-5f) {
                atan2(-markerWorldForward.x, -markerWorldForward.z)
            } else {
                0f
            }

            val worldToShared = buildWorldToSharedMatrix(markerWorldPosition, yaw)
            val sharedToWorld = buildSharedToWorldMatrix(markerWorldPosition, yaw)
            return OriginTransform(
                originWorld = markerWorldPosition,
                yawRadians = yaw,
                worldToShared4x4 = worldToShared,
                sharedToWorld4x4 = sharedToWorld
            )
        }

        /**
         * Column-major 4x4 matrix computing p_s = R_y(-yaw) * (p_w - t).
         */
        internal fun buildWorldToSharedMatrix(origin: Vec3, yawRadians: Float): FloatArray {
            val c = cos(-yawRadians)
            val s = sin(-yawRadians)
            val tx = -(origin.x * c + origin.z * s)
            val ty = -origin.y
            val tz = -(-origin.x * s + origin.z * c)
            return floatArrayOf(
                c, 0f, -s, 0f,
                0f, 1f, 0f, 0f,
                s, 0f, c, 0f,
                tx, ty, tz, 1f
            )
        }

        /**
         * Column-major 4x4 matrix computing p_w = R_y(+yaw) * p_s + t.
         */
        internal fun buildSharedToWorldMatrix(origin: Vec3, yawRadians: Float): FloatArray {
            val c = cos(yawRadians)
            val s = sin(yawRadians)
            return floatArrayOf(
                c, 0f, -s, 0f,
                0f, 1f, 0f, 0f,
                s, 0f, c, 0f,
                origin.x, origin.y, origin.z, 1f
            )
        }
    }
}
