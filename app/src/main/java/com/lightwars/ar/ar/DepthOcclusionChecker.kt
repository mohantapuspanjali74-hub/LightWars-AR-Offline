package com.lightwars.ar.ar

import android.media.Image
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.ByteOrder

/**
 * Real-world wall/cover occlusion checker backed by ARCore's 16-bit depth image.
 *
 * Uses [Frame.acquireDepthImage16Bits] (full unsigned uint16 millimeters, 0..65535 mm)
 * and always closes the native [Image] immediately to avoid exhausting ARCore's image pool.
 */
class DepthOcclusionChecker(
    private val defaultToleranceMeters: Float = DEFAULT_TOLERANCE_METERS
) {
    /**
     * Queries the real-world depth at normalized screen coordinate ([normX], [normY])
     * — defaulting to screen center `(0.5f, 0.5f)` — and returns distance in meters, or
     * null if depth is unavailable, invalid (`0`), or out of range.
     */
    fun sampleDepthMeters(
        frame: Frame,
        normX: Float = CENTER_X,
        normY: Float = CENTER_Y
    ): Float? {
        val depthImage: Image = try {
            frame.acquireDepthImage16Bits()
        } catch (_: NotYetAvailableException) {
            return null
        } catch (_: Throwable) {
            return null
        }

        return try {
            val viewCoords = floatArrayOf(normX.coerceIn(0f, 1f), normY.coerceIn(0f, 1f))
            val texCoords = FloatArray(2)
            frame.transformCoordinates2d(
                Coordinates2d.VIEW_NORMALIZED,
                viewCoords,
                Coordinates2d.TEXTURE_NORMALIZED,
                texCoords
            )

            val plane = depthImage.planes.firstOrNull() ?: return null
            val px = (texCoords[0] * depthImage.width).toInt().coerceIn(0, depthImage.width - 1)
            val py = (texCoords[1] * depthImage.height).toInt().coerceIn(0, depthImage.height - 1)

            val byteBuffer = plane.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            val byteOffset = py * plane.rowStride + px * plane.pixelStride
            if (byteOffset < 0 || byteOffset + 1 >= byteBuffer.limit()) return null

            val rawShort = byteBuffer.getShort(byteOffset)
            val mm = decodeDepth16Mm(rawShort)
            if (mm <= 0) null else mm / 1000f
        } catch (_: Throwable) {
            null
        } finally {
            depthImage.close()
        }
    }

    /**
     * Checks whether real-world cover between the shooter and a target blocks a center-screen shot.
     */
    fun checkShotOcclusion(
        frame: Frame,
        rayOriginWorld: Vec3,
        rayDirectionWorld: Vec3,
        targetDistanceMeters: Float,
        originTransform: OriginTransform?,
        toleranceMeters: Float = defaultToleranceMeters
    ): OcclusionResult {
        val wallDist = sampleDepthMeters(frame, CENTER_X, CENTER_Y)
        return evaluateOcclusion(
            wallDistanceMeters = wallDist,
            rayOriginWorld = rayOriginWorld,
            rayDirectionWorld = rayDirectionWorld,
            targetDistanceMeters = targetDistanceMeters,
            originTransform = originTransform,
            toleranceMeters = toleranceMeters,
            source = if (wallDist != null) DepthSource.ARCORE_DEPTH_16 else DepthSource.UNAVAILABLE
        )
    }

    companion object {
        const val CENTER_X = 0.5f
        const val CENTER_Y = 0.5f
        const val DEFAULT_TOLERANCE_METERS = 0.15f
        const val MIN_VALID_DEPTH_METERS = 0.05f

        /**
         * Decodes an unsigned 16-bit little-endian ARCore `acquireDepthImage16Bits()` pixel
         * into millimeters (`0..65535`). A value of `0` indicates no valid depth estimate.
         */
        fun decodeDepth16Mm(rawSample: Short): Int = rawSample.toInt() and 0xFFFF

        /**
         * Pure-Kotlin occlusion evaluator (unit-testable on JVM).
         * Flags the shot as blocked when real-world cover is strictly closer than
         * `targetDistanceMeters - toleranceMeters` (default `0.15m` tolerance).
         */
        fun evaluateOcclusion(
            wallDistanceMeters: Float?,
            rayOriginWorld: Vec3,
            rayDirectionWorld: Vec3,
            targetDistanceMeters: Float,
            originTransform: OriginTransform? = null,
            toleranceMeters: Float = DEFAULT_TOLERANCE_METERS,
            source: DepthSource = DepthSource.ARCORE_DEPTH_16
        ): OcclusionResult {
            val safeTargetDist = targetDistanceMeters.coerceAtLeast(0f)
            val isValidWall = wallDistanceMeters != null &&
                wallDistanceMeters.isFinite() &&
                wallDistanceMeters >= MIN_VALID_DEPTH_METERS
            val isBlocked = isValidWall && (wallDistanceMeters!! + toleranceMeters) < safeTargetDist

            return if (isBlocked) {
                val hitWorld = rayOriginWorld + rayDirectionWorld.normalized() * wallDistanceMeters!!
                val hitShared = originTransform?.worldToShared(hitWorld) ?: hitWorld
                OcclusionResult(
                    isBlocked = true,
                    wallDistanceMeters = wallDistanceMeters,
                    targetDistanceMeters = safeTargetDist,
                    toleranceMeters = toleranceMeters,
                    hitPointWorld = hitWorld,
                    hitPointShared = hitShared,
                    source = source
                )
            } else {
                OcclusionResult(
                    isBlocked = false,
                    wallDistanceMeters = if (isValidWall) wallDistanceMeters else null,
                    targetDistanceMeters = safeTargetDist,
                    toleranceMeters = toleranceMeters,
                    hitPointWorld = null,
                    hitPointShared = null,
                    source = source
                )
            }
        }
    }
}
