package com.lightwars.ar.ar

import android.content.Context
import com.google.ar.core.AugmentedImage
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Central controller coordinating SceneView/ARCore session config,
 * offline marker calibration ([SharedOriginCalibrator]), drift re-sync,
 * and center-screen cover occlusion ([DepthOcclusionChecker]).
 */
class ARSessionController(
    private val context: Context,
    val calibrator: SharedOriginCalibrator = SharedOriginCalibrator(),
    val occlusionChecker: DepthOcclusionChecker = DepthOcclusionChecker()
) {
    private val _uiState = MutableStateFlow(ArSessionUiState())
    val uiState: StateFlow<ArSessionUiState> = _uiState.asStateFlow()

    @Volatile
    private var latestFrame: Frame? = null

    @Volatile
    private var depthEnabled: Boolean = false

    private var lastDepthSampleMs: Long = 0L

    /**
     * Configures the ARCore [Session] with:
     * - [Config.DepthMode.AUTOMATIC] when supported by the device (safe fallback to DISABLED)
     * - [Config.FocusMode.AUTO]
     * - [Config.UpdateMode.LATEST_CAMERA_IMAGE]
     * - Offline [com.google.ar.core.AugmentedImageDatabase] built from assets/calibration_marker.png
     */
    fun configureSession(session: Session, config: Config) {
        val automaticDepthSupported = try {
            session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
        } catch (_: Throwable) {
            false
        }
        depthEnabled = automaticDepthSupported
        config.depthMode = if (automaticDepthSupported) {
            Config.DepthMode.AUTOMATIC
        } else {
            Config.DepthMode.DISABLED
        }
        config.focusMode = Config.FocusMode.AUTO
        config.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
        config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
        config.lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY

        val database = calibrator.buildImageDatabase(context, session)
        if (database != null) {
            config.augmentedImageDatabase = database
        }

        _uiState.update { state ->
            state.copy(
                mode = ArMode.LIVE_AR,
                isSessionActive = true,
                depthSupported = automaticDepthSupported,
                depthModeLabel = if (automaticDepthSupported) "AUTOMATIC (16-bit)" else "Unsupported",
                calibration = calibrator.snapshot.value,
                statusMessage = if (database != null) {
                    "Aim at calibration marker to set (0,0,0)"
                } else {
                    "Marker asset missing — check calibration_marker.png"
                },
                errorMessage = null
            )
        }
    }

    /**
     * Called on every ARCore frame from SceneView's `onSessionUpdated` callback.
     */
    fun onFrameUpdated(session: Session, frame: Frame) {
        latestFrame = frame
        val camera = frame.camera
        val trackingState = camera.trackingState
        val pose = camera.pose

        val worldPos = Vec3(pose.tx(), pose.ty(), pose.tz())
        val forwardPoint = pose.transformPoint(floatArrayOf(0f, 0f, -1f))
        val worldFwd = Vec3(
            forwardPoint[0] - worldPos.x,
            forwardPoint[1] - worldPos.y,
            forwardPoint[2] - worldPos.z
        ).normalized()
        val worldPose = PoseSnapshot(worldPos, worldFwd, frame.timestamp)

        val updatedImages = frame.getUpdatedTrackables(AugmentedImage::class.java)
        val justCalibrated = calibrator.processAugmentedImages(updatedImages)
        val calSnapshot = calibrator.snapshot.value
        val sharedPose = calSnapshot.transform?.worldPoseToShared(worldPose) ?: worldPose

        // Sample center depth at ~15 Hz to keep CPU overhead light while staying responsive.
        val nowMs = System.currentTimeMillis()
        var centerDepth = _uiState.value.centerDepthMeters
        var depthSource = _uiState.value.depthSource
        if (depthEnabled && trackingState == TrackingState.TRACKING && nowMs - lastDepthSampleMs >= 66L) {
            lastDepthSampleMs = nowMs
            centerDepth = occlusionChecker.sampleDepthMeters(frame)
            depthSource = if (centerDepth != null) DepthSource.ARCORE_DEPTH_16 else DepthSource.UNAVAILABLE
        } else if (!depthEnabled) {
            centerDepth = null
            depthSource = DepthSource.UNAVAILABLE
        }

        val statusMsg = when {
            justCalibrated && calSnapshot.syncCount > 1 -> {
                val driftCm = ((calSnapshot.lastSyncDriftMeters ?: 0f) * 100f).toInt()
                "Origin re-synced • drift corrected ${driftCm}cm"
            }
            justCalibrated -> "Origin locked at (0, 0, 0)"
            calSnapshot.state == CalibrationState.RE_SYNCING -> "Point camera at marker to re-sync..."
            calSnapshot.state == CalibrationState.UNSCANNED -> "Scan calibration marker to lock origin"
            else -> "Shared origin active • Sync #${calSnapshot.syncCount}"
        }

        val lightIntensity = try {
            val est = frame.lightEstimate
            if (est.state == com.google.ar.core.LightEstimate.State.VALID) {
                est.pixelIntensity.coerceIn(0.35f, 1.35f)
            } else {
                0.85f
            }
        } catch (_: Throwable) {
            0.85f
        }

        _uiState.update { state ->
            state.copy(
                trackingStateLabel = trackingState.name,
                calibration = calSnapshot,
                cameraPoseWorld = worldPose,
                cameraPoseShared = sharedPose,
                centerDepthMeters = centerDepth,
                depthSource = depthSource,
                lightIntensity = lightIntensity,
                statusMessage = statusMsg
            )
        }
    }

    /**
     * One-tap drift re-sync without resetting the ARCore session or disconnecting peers.
     */
    fun reSyncOrigin() {
        calibrator.reSyncOrigin()
        _uiState.update { state ->
            state.copy(
                calibration = calibrator.snapshot.value,
                statusMessage = "Re-sync active: look back at the marker"
            )
        }
    }

    fun cancelReSync() {
        calibrator.cancelReSync()
        _uiState.update { state ->
            state.copy(
                calibration = calibrator.snapshot.value,
                statusMessage = "Re-sync cancelled — previous origin kept"
            )
        }
    }

    /**
     * Performs a real-world cover occlusion check along the player's center aim ray.
     */
    fun testCenterShotOcclusion(
        targetDistanceMeters: Float = _uiState.value.simulatedTargetDistanceMeters
    ): OcclusionResult {
        val state = _uiState.value
        val frame = latestFrame
        val result = if (frame != null && depthEnabled) {
            occlusionChecker.checkShotOcclusion(
                frame = frame,
                rayOriginWorld = state.cameraPoseWorld.position,
                rayDirectionWorld = state.cameraPoseWorld.forward,
                targetDistanceMeters = targetDistanceMeters,
                originTransform = calibrator.currentTransform
            )
        } else {
            DepthOcclusionChecker.evaluateOcclusion(
                wallDistanceMeters = null,
                rayOriginWorld = state.cameraPoseWorld.position,
                rayDirectionWorld = state.cameraPoseWorld.forward,
                targetDistanceMeters = targetDistanceMeters,
                originTransform = calibrator.currentTransform,
                source = DepthSource.UNAVAILABLE
            )
        }
        _uiState.update { it.copy(lastOcclusion = result) }
        return result
    }

    fun onTrackingFailureChanged(reason: TrackingFailureReason?) {
        _uiState.update { state ->
            state.copy(trackingFailureReason = reason?.takeIf { it != TrackingFailureReason.NONE }?.name)
        }
    }

    fun onSessionFailed(exception: Exception) {
        _uiState.update { state ->
            state.copy(
                isSessionActive = false,
                errorMessage = exception.localizedMessage ?: "ARCore session failed to start"
            )
        }
    }

    fun onCameraPermissionChanged(granted: Boolean) {
        _uiState.update { it.copy(cameraPermissionGranted = granted) }
    }

    fun setDepthOcclusionEnabled(enabled: Boolean) {
        depthEnabled = enabled && _uiState.value.depthSupported
        if (!depthEnabled) {
            _uiState.update { it.copy(centerDepthMeters = null, depthSource = DepthSource.UNAVAILABLE) }
        }
    }
}
