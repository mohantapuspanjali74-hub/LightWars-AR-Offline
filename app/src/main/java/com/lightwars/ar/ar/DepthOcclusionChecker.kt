package com.lightwars.ar.ar

import android.media.Image
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.exceptions.NotYetAvailableException
import java.nio.ByteOrder

/**
 * Real-world wall/cover occlusion checker backed by ARCore's 16-bit depth image.
 *
 * Uses [Frame.acquireDepthImage16Bits] with 13-bit millimeter decoding (`rawSample and 0x1FFF`),
 * 3x3 median sampling at the properly rotated center UV coordinate, invalid/noise rejection
 * (`<= 0.30m` or `> 15.0m` ignored as "no obstacle"), and a generous `0.45m` cover tolerance
 * so shots against drones or players in front of walls are never falsely blocked.
 *
 * Always closes the native [Image] immediately in `finally` to avoid exhausting ARCore's pool.
 */
class DepthOcclusionChecker(
    private val defaultToleranceMeters: Float = DEFAULT_TOLERANCE_METERS
) {
    /**
     * Queries a 3x3 median real-world depth sample around normalized screen coordinate
     * ([normX], [normY]) — defaulting to screen center `(0.5f, 0.5f)` — and returns distance
     * in meters, or `null` if depth is unavailable, invalid, or outside `(0.30m, 15.0m]`.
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
            val width = depthImage.width
            val height = depthImage.height
            if (width <= 0 || height <= 0) return null

            val centerX = (texCoords[0] * width).toInt().coerceIn(0, width - 1)
            val centerY = (texCoords[1] * height).toInt().coerceIn(0, height - 1)
            val byteBuffer = plane.buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)

            val samplesMm = ArrayList<Int>(9)
            for (dy in -1..1) {
                val py = (centerY + dy).coerceIn(0, height - 1)
                for (dx in -1..1) {
                    val px = (centerX + dx).coerceIn(0, width - 1)
                    val byteOffset = py * plane.rowStride + px * plane.pixelStride
                    if (byteOffset < 0 || byteOffset + 1 >= byteBuffer.limit()) continue
                    val rawShort = byteBuffer.getShort(byteOffset)
                    samplesMm.add(decodeDepth16Mm(rawShort))
                }
            }
            computeMedianDepthMeters(samplesMm)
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
        const val DEFAULT_TOLERANCE_METERS = 0.45f
        const val MIN_VALID_DEPTH_METERS = 0.30f
        const val MAX_VALID_DEPTH_METERS = 15.0f

        /**
         * Extracts depth in millimeters using the 13-bit DEPTH16 mask (`rawSample and 0x1FFF`).
         * A value of `0` indicates no valid depth estimate.
         */
        fun decodeDepth16Mm(rawSample: Short): Int = rawSample.toInt() and 0x1FFF

        /**
         * Filters out invalid/noise samples (`<= 0.30m` or `> 15.0m`) and returns the median
         * distance in meters, or `null` when no valid readings remain (treated as "no obstacle").
         */
        fun computeMedianDepthMeters(samplesMm: List<Int>): Float? {
            val validMeters = samplesMm
                .asSequence()
                .filter { it > 0 }
                .map { it / 1000f }
                .filter { it.isFinite() && it > MIN_VALID_DEPTH_METERS && it <= MAX_VALID_DEPTH_METERS }
                .sorted()
                .toList()
            if (validMeters.isEmpty()) return null
            val mid = validMeters.size / 2
            return if (validMeters.size % 2 == 1) {
                validMeters[mid]
            } else {
                (validMeters[mid - 1] + validMeters[mid]) * 0.5f
            }
        }

        /**
         * Pure-Kotlin occlusion evaluator (unit-testable on JVM).
         * Never blocks on `null`, `0`, `<= 0.30m`, or `> 15.0m`.
         * Flags the shot as blocked only when a real wall is strictly closer than
         * `targetDistanceMeters - toleranceMeters` (default `0.45m` tolerance).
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
                wallDistanceMeters > MIN_VALID_DEPTH_METERS &&
                wallDistanceMeters <= MAX_VALID_DEPTH_METERS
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
