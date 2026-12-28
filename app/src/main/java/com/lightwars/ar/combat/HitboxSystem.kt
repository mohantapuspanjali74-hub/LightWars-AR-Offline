package com.lightwars.ar.combat

import com.lightwars.ar.ar.Vec3
import kotlin.math.sqrt

/**
 * Synced invisible 3D hitbox geometry attached beneath every remote player's calibrated position:
 * - Head sphere (radius 0.16m centered at head/eye position) => 2x crit
 * - Torso vertical capsule (below head from -0.18m to -0.88m, radius 0.24m) => 1x body
 */
object HitboxSystem {
    /**
     * Tests a ray against a remote player's calibrated head sphere and torso capsule.
     * Head is tested first so close edge shots reward precision.
     */
    fun raycastPlayer(
        rayOrigin: Vec3,
        rayDirection: Vec3,
        playerId: String,
        playerHeadWorldPos: Vec3,
        maxDistanceMeters: Float = 100f
    ): HitResult3D? {
        val dir = rayDirection.normalized()
        val headHit = raySphereDistance(
            origin = rayOrigin,
            dir = dir,
            center = playerHeadWorldPos,
            radius = CombatDefaults.HEAD_RADIUS_METERS
        )?.takeIf { it in 0.05f..maxDistanceMeters }

        val torsoBottom = Vec3(
            playerHeadWorldPos.x,
            playerHeadWorldPos.y + CombatDefaults.TORSO_BOTTOM_OFFSET_Y,
            playerHeadWorldPos.z
        )
        val torsoTop = Vec3(
            playerHeadWorldPos.x,
            playerHeadWorldPos.y + CombatDefaults.TORSO_TOP_OFFSET_Y,
            playerHeadWorldPos.z
        )
        val torsoHit = rayVerticalCapsuleDistance(
            origin = rayOrigin,
            dir = dir,
            segmentA = torsoBottom,
            segmentB = torsoTop,
            radius = CombatDefaults.TORSO_RADIUS_METERS
        )?.takeIf { it in 0.05f..maxDistanceMeters }

        return when {
            headHit != null && (torsoHit == null || headHit <= torsoHit + 0.05f) -> HitResult3D(
                targetId = playerId,
                zone = HitZone.HEAD,
                distanceMeters = headHit,
                impactPoint = rayOrigin + dir * headHit
            )
            torsoHit != null -> HitResult3D(
                targetId = playerId,
                zone = HitZone.TORSO,
                distanceMeters = torsoHit,
                impactPoint = rayOrigin + dir * torsoHit
            )
            else -> null
        }
    }

    /**
     * Tests a ray against a floating AI target drone sphere.
     */
    fun raycastSphereTarget(
        rayOrigin: Vec3,
        rayDirection: Vec3,
        targetId: String,
        center: Vec3,
        radius: Float,
        maxDistanceMeters: Float = 100f
    ): HitResult3D? {
        val dir = rayDirection.normalized()
        val dist = raySphereDistance(rayOrigin, dir, center, radius)
            ?.takeIf { it in 0.05f..maxDistanceMeters } ?: return null
        val impact = rayOrigin + dir * dist
        // Top 35% of drone sphere counts as glowing core crit (headshot)
        val zone = if (impact.y >= center.y + radius * 0.3f) HitZone.HEAD else HitZone.TORSO
        return HitResult3D(targetId, zone, dist, impact)
    }

    fun raySphereDistance(origin: Vec3, dir: Vec3, center: Vec3, radius: Float): Float? {
        val oc = origin - center
        val b = oc.dot(dir)
        val c = oc.dot(oc) - radius * radius
        val discriminant = b * b - c
        if (discriminant < 0f) return null
        val sqrtD = sqrt(discriminant)
        val t1 = -b - sqrtD
        if (t1 >= 0f) return t1
        val t2 = -b + sqrtD
        return if (t2 >= 0f) t2 else null
    }

    /**
     * Approximates ray vs vertical capsule using swept sphere checks along the torso segment
     * (fast, branch-light, exact enough for AR FPS hit detection with zero numerical instability).
     */
    private fun rayVerticalCapsuleDistance(
        origin: Vec3,
        dir: Vec3,
        segmentA: Vec3,
        segmentB: Vec3,
        radius: Float
    ): Float? {
        var closest: Float? = null
        val steps = 5
        for (i in 0..steps) {
            val t = i.toFloat() / steps.toFloat()
            val center = Vec3(
                segmentA.x + (segmentB.x - segmentA.x) * t,
                segmentA.y + (segmentB.y - segmentA.y) * t,
                segmentA.z + (segmentB.z - segmentA.z) * t
            )
            val hit = raySphereDistance(origin, dir, center, radius)
            if (hit != null && (closest == null || hit < closest)) {
                closest = hit
            }
        }
        return closest
    }
}
