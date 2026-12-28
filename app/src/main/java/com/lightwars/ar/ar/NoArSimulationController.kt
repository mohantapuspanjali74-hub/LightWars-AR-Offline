package com.lightwars.ar.ar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.cos
import kotlin.math.sin

/**
 * Debug / No-AR simulation fallback controller so menus, calibration flow,
 * drift re-sync, and cover occlusion logic can be tested on non-ARCore devices.
 */
class NoArSimulationController(
    private val calibrator: SharedOriginCalibrator = SharedOriginCalibrator()
) {
    private var yawDegrees: Float = 0f
    private var simulatedDriftOffset: Float = 0f

    private val _uiState = MutableStateFlow(
        ArSessionUiState(
            mode = ArMode.SIMULATION_NO_AR,
            isSessionActive = true,
            depthSupported = true,
            depthModeLabel = "SIMULATED",
            trackingStateLabel = "SIM_TRACKING",
            depthSource = DepthSource.SIMULATED,
            simulatedWallDistanceMeters = null,
            simulatedTargetDistanceMeters = 3.5f,
            statusMessage = "No-AR Simulation Mode • Tap Scan Marker"
        )
    )
    val uiState: StateFlow<ArSessionUiState> = _uiState.asStateFlow()

    fun simulateMarkerScan() {
        val markerPos = Vec3(simulatedDriftOffset, 0f, -1.5f)
        val markerFwd = Vec3(0f, 0f, -1f)
        calibrator.applyMarkerTransform(markerPos, markerFwd)
        simulatedDriftOffset = 0f
        updatePoseState(
            statusMessage = if (calibrator.snapshot.value.syncCount > 1) {
                "SIM: Origin re-synced • drift cleared"
            } else {
                "SIM: Shared origin locked at (0, 0, 0)"
            }
        )
    }

    fun reSyncOrigin() {
        simulatedDriftOffset += 0.12f
        calibrator.reSyncOrigin()
        updatePoseState("SIM: Re-syncing — tap Scan Marker to lock drift fix")
    }

    fun rotateViewBy(deltaDegrees: Float) {
        yawDegrees = (yawDegrees + deltaDegrees) % 360f
        updatePoseState(_uiState.value.statusMessage)
    }

    fun setSimulatedWallDistance(meters: Float?) {
        _uiState.update { state ->
            state.copy(
                simulatedWallDistanceMeters = meters,
                centerDepthMeters = meters,
                depthSource = DepthSource.SIMULATED
            )
        }
    }

    fun testCenterShotOcclusion(): OcclusionResult {
        val state = _uiState.value
        val result = DepthOcclusionChecker.evaluateOcclusion(
            wallDistanceMeters = state.simulatedWallDistanceMeters,
            rayOriginWorld = state.cameraPoseWorld.position,
            rayDirectionWorld = state.cameraPoseWorld.forward,
            targetDistanceMeters = state.simulatedTargetDistanceMeters,
            originTransform = calibrator.currentTransform,
            source = DepthSource.SIMULATED
        )
        _uiState.update { stateNow ->
            stateNow.copy(
                lastOcclusion = result,
                statusMessage = if (result.isBlocked) {
                    "SIM SHOT BLOCKED by cover @ %.2fm".format(result.wallDistanceMeters ?: 0f)
                } else {
                    "SIM SHOT CLEAR to target @ %.2fm".format(result.targetDistanceMeters)
                }
            )
        }
        return result
    }

    private fun updatePoseState(statusMessage: String) {
        val yawRad = Math.toRadians(yawDegrees.toDouble()).toFloat()
        val worldPose = PoseSnapshot(
            position = Vec3(0f, 1.55f, 0.5f),
            forward = Vec3(-sin(yawRad), 0f, -cos(yawRad)).normalized(),
            timestampNanos = System.nanoTime()
        )
        val cal = calibrator.snapshot.value
        val sharedPose = cal.transform?.worldPoseToShared(worldPose) ?: worldPose
        _uiState.update { state ->
            state.copy(
                calibration = cal,
                cameraPoseWorld = worldPose,
                cameraPoseShared = sharedPose,
                statusMessage = statusMessage
            )
        }
    }
}
