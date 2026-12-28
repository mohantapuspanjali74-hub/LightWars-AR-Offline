package com.lightwars.ar

import com.lightwars.ar.ar.CalibrationState
import com.lightwars.ar.ar.DepthOcclusionChecker
import com.lightwars.ar.ar.DepthSource
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.ar.SharedOriginCalibrator
import com.lightwars.ar.ar.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedOriginAndOcclusionTest {
    private val eps = 1e-4f

    @Test
    fun markerOrigin_mapsToZeroAndForwardNegativeZ() {
        val calibrator = SharedOriginCalibrator()
        val markerPos = Vec3(2.0f, 0.5f, -3.0f)
        // Marker rotated 90 degrees left (facing -X in world space)
        val markerForward = Vec3(-1f, 0f, 0f)

        val transform = calibrator.applyMarkerTransform(markerPos, markerForward, nowEpochMs = 1000L)

        val mappedOrigin = transform.worldToShared(markerPos)
        assertEquals(0f, mappedOrigin.x, eps)
        assertEquals(0f, mappedOrigin.y, eps)
        assertEquals(0f, mappedOrigin.z, eps)

        val mappedForwardPoint = transform.worldToShared(markerPos + markerForward)
        assertEquals(0f, mappedForwardPoint.x, eps)
        assertEquals(0f, mappedForwardPoint.y, eps)
        assertEquals(-1f, mappedForwardPoint.z, eps)

        // Round-trip shared -> world -> shared stays exact
        val testShared = Vec3(1.25f, 0.75f, -4.5f)
        val roundTrip = transform.worldToShared(transform.sharedToWorld(testShared))
        assertEquals(testShared.x, roundTrip.x, eps)
        assertEquals(testShared.y, roundTrip.y, eps)
        assertEquals(testShared.z, roundTrip.z, eps)
    }

    @Test
    fun markerOrigin_ignoresVerticalPitchTilt() {
        val transform = SharedOriginCalibrator.computeOriginTransform(
            markerWorldPosition = Vec3(0f, 0f, 0f),
            markerWorldForward = Vec3(0f, 0.5f, -1f)
        )
        // Y axis remains gravity-level
        val up = transform.worldDirToShared(Vec3(0f, 1f, 0f))
        assertEquals(0f, up.x, eps)
        assertEquals(1f, up.y, eps)
        assertEquals(0f, up.z, eps)
    }

    @Test
    fun reSyncOrigin_keepsPreviousTransformAndMeasuresDrift() {
        val calibrator = SharedOriginCalibrator()
        calibrator.applyMarkerTransform(Vec3(1f, 0f, -2f), Vec3(0f, 0f, -1f), nowEpochMs = 100L)
        assertEquals(CalibrationState.CALIBRATED, calibrator.snapshot.value.state)
        assertEquals(1, calibrator.snapshot.value.syncCount)
        assertNull(calibrator.snapshot.value.lastSyncDriftMeters)

        calibrator.reSyncOrigin()
        assertEquals(CalibrationState.RE_SYNCING, calibrator.snapshot.value.state)
        assertNotNull(calibrator.currentTransform)

        // Marker detected 0.25m drifted along X
        calibrator.applyMarkerTransform(Vec3(1.25f, 0f, -2f), Vec3(0f, 0f, -1f), nowEpochMs = 200L)
        assertEquals(CalibrationState.CALIBRATED, calibrator.snapshot.value.state)
        assertEquals(2, calibrator.snapshot.value.syncCount)
        assertEquals(0.25f, calibrator.snapshot.value.lastSyncDriftMeters ?: -1f, eps)
    }

    @Test
    fun depth16Decode_masks13BitMillimeterRange() {
        assertEquals(0, DepthOcclusionChecker.decodeDepth16Mm(0.toShort()))
        assertEquals(2500, DepthOcclusionChecker.decodeDepth16Mm(2500.toShort()))
        // Upper 3 confidence bits (0xE000) are stripped by 0x1FFF mask
        assertEquals(2500, DepthOcclusionChecker.decodeDepth16Mm((2500 or 0xE000).toShort()))
        assertEquals(8191, DepthOcclusionChecker.decodeDepth16Mm(0xFFFF.toShort()))
    }

    @Test
    fun medianDepth_rejectsZeroNoiseAndFarOutliers() {
        // All zeros / close noise / >15m => null (no obstacle)
        assertNull(DepthOcclusionChecker.computeMedianDepthMeters(listOf(0, 120, 290, 16000)))
        // Mix of noise + valid readings => median of valid only: [1800, 2100, 2400] => 2.1m
        val median = DepthOcclusionChecker.computeMedianDepthMeters(listOf(0, 200, 1800, 2100, 2400, 15500))
        assertNotNull(median)
        assertEquals(2.1f, median!!, eps)
    }

    @Test
    fun evaluateOcclusion_respects045MeterToleranceAndIgnoresNoise() {
        val origin = Vec3(0f, 1.5f, 0f)
        val dir = Vec3(0f, 0f, -1f)

        // Cover at 2.0m blocks target at 3.5m (2.0 + 0.45 < 3.5)
        val blocked = DepthOcclusionChecker.evaluateOcclusion(
            wallDistanceMeters = 2.0f,
            rayOriginWorld = origin,
            rayDirectionWorld = dir,
            targetDistanceMeters = 3.5f
        )
        assertTrue(blocked.isBlocked)
        assertEquals(2.0f, blocked.hitPointWorld!!.distanceTo(origin), eps)
        assertEquals(-2.0f, blocked.hitPointWorld!!.z, eps)

        // Cover at 3.15m is within 0.45m tolerance of target at 3.50m => not blocked
        val withinTolerance = DepthOcclusionChecker.evaluateOcclusion(
            wallDistanceMeters = 3.15f,
            rayOriginWorld = origin,
            rayDirectionWorld = dir,
            targetDistanceMeters = 3.50f
        )
        assertFalse(withinTolerance.isBlocked)
        assertNull(withinTolerance.hitPointWorld)

        // Noise <= 0.30m or > 15.0m never blocks shots
        assertFalse(DepthOcclusionChecker.evaluateOcclusion(0f, origin, dir, 3.50f).isBlocked)
        assertFalse(DepthOcclusionChecker.evaluateOcclusion(0.25f, origin, dir, 3.50f).isBlocked)
        assertFalse(DepthOcclusionChecker.evaluateOcclusion(16.0f, origin, dir, 20.0f).isBlocked)
    }

    @Test
    fun noArSimulation_supportsScanWallOcclusionAndReSync() {
        val sim = NoArSimulationController()
        sim.simulateMarkerScan()
        assertEquals(CalibrationState.CALIBRATED, sim.uiState.value.calibration.state)

        sim.setSimulatedWallDistance(2.0f)
        val blocked = sim.testCenterShotOcclusion()
        assertTrue(blocked.isBlocked)
        assertEquals(DepthSource.SIMULATED, blocked.source)

        sim.setSimulatedWallDistance(4.5f)
        val clear = sim.testCenterShotOcclusion()
        assertFalse(clear.isBlocked)

        sim.reSyncOrigin()
        assertEquals(CalibrationState.RE_SYNCING, sim.uiState.value.calibration.state)
        sim.simulateMarkerScan()
        assertEquals(2, sim.uiState.value.calibration.syncCount)
    }
}
