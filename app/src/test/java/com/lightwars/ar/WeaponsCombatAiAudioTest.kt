package com.lightwars.ar

import com.lightwars.ar.ai.DroneWaveManager
import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.audio.SoundEffect
import com.lightwars.ar.audio.WavSynth
import com.lightwars.ar.combat.CombatController
import com.lightwars.ar.combat.CombatDefaults
import com.lightwars.ar.combat.HitZone
import com.lightwars.ar.combat.HitboxSystem
import com.lightwars.ar.weapons.FireMode
import com.lightwars.ar.weapons.WeaponController
import com.lightwars.ar.weapons.WeaponId
import com.lightwars.ar.weapons.WeaponRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeaponsCombatAiAudioTest {

    @Test
    fun weaponRegistry_matchesMilestone4Specs() {
        assertEquals(4, WeaponRegistry.all.size)

        val vx9 = WeaponRegistry.VX9_PULSE_RIFLE
        assertEquals(FireMode.FULL_AUTO, vx9.fireMode)
        assertEquals(30, vx9.magazineSize)
        assertEquals(18, vx9.damage)
        assertEquals(1_600L, vx9.reloadDurationMs)
        assertEquals(1.6f, vx9.adsZoomFactor, 0.001f)
        assertEquals("vx9_pulse_rifle.glb", vx9.modelAssetSlug)

        val m44 = WeaponRegistry.M44_SCATTER_BLASTER
        assertEquals(FireMode.SEMI_AUTO, m44.fireMode)
        assertEquals(6, m44.magazineSize)
        assertEquals(8, m44.pelletCount)
        assertEquals(14, m44.damage)
        assertEquals(1.25f, m44.adsZoomFactor, 0.001f)
        assertEquals("m44_scatter_blaster.glb", m44.modelAssetSlug)

        val k7 = WeaponRegistry.K7_RAIL_SNIPER
        assertEquals(4, k7.magazineSize)
        assertEquals(75, k7.damage)
        assertEquals(150, k7.headshotDamage)
        assertEquals(1_200L, k7.fireRateMs)
        assertEquals(3.0f, k7.adsZoomFactor, 0.001f)
        assertEquals("k7_rail_sniper.glb", k7.modelAssetSlug)

        val arc = WeaponRegistry.ARC_PLASMA_PISTOL
        assertTrue(arc.usesOverheat)
        assertEquals(0, arc.magazineSize)
        assertEquals(22, arc.damage)
        assertEquals(1.3f, arc.adsZoomFactor, 0.001f)
        assertEquals("arc_plasma_pistol.glb", arc.modelAssetSlug)
    }

    @Test
    fun weaponController_adsReducesRecoilAndWeaponSwapResetsEquipProgress() {
        val hipCtrl = WeaponController(WeaponId.LIGHT_RIFLE)
        val hipShot = hipCtrl.tryFire(Vec3(0f, 0f, -1f), nowMs = 1_000L)
        assertNotNull(hipShot)

        val adsCtrl = WeaponController(WeaponId.LIGHT_RIFLE)
        adsCtrl.setAds(true, nowMs = 1_000L)
        val adsShot = adsCtrl.tryFire(Vec3(0f, 0f, -1f), nowMs = 1_000L)
        assertNotNull(adsShot)
        assertTrue(adsShot!!.recoilKick < hipShot!!.recoilKick)

        // Swapping weapon clears ADS and triggers equip animation reset
        adsCtrl.selectWeapon(WeaponId.PLASMA_SNIPER, nowMs = 1_200L)
        assertFalse(adsCtrl.state.value.isAdsActive)
        assertEquals(0f, adsCtrl.state.value.equipProgress, 0.001f)
        adsCtrl.tick(0.25f, nowMs = 1_450L)
        assertTrue(adsCtrl.state.value.equipProgress > 0.9f)
    }

    @Test
    fun weaponController_scatterProduces8PelletsAndPistolOverheatsAndVents() {
        val ctrl = WeaponController(WeaponId.ION_SCATTER)
        val scatterShot = ctrl.tryFire(Vec3(0f, 0f, -1f), nowMs = 1_000L)
        assertNotNull(scatterShot)
        assertEquals(8, scatterShot!!.rays.size)
        assertEquals(5, ctrl.state.value.ammoInMag)

        ctrl.selectWeapon(WeaponId.PULSE_PISTOL, nowMs = 2_000L)
        var time = 2_000L
        repeat(8) {
            ctrl.tryFire(Vec3(0f, 0f, -1f), nowMs = time)
            time += 220L
        }
        assertTrue(ctrl.state.value.isOverheated)
        assertNull(ctrl.tryFire(Vec3(0f, 0f, -1f), nowMs = time))

        // Manual vent cools rapidly and clears overheat
        assertTrue(ctrl.triggerReloadOrVent(time))
        repeat(15) {
            ctrl.tick(0.1f, nowMs = time + (it + 1) * 100L)
        }
        assertFalse(ctrl.state.value.isOverheated)
        assertEquals(0f, ctrl.state.value.heat, 0.001f)
    }

    @Test
    fun hitboxSystem_distinguishesHeadCritAndTorsoBody() {
        val headPos = Vec3(0f, 1.65f, -4.0f)

        val headHit = HitboxSystem.raycastPlayer(
            rayOrigin = Vec3(0f, 1.65f, 0f),
            rayDirection = Vec3(0f, 0f, -1f),
            playerId = "enemy-1",
            playerHeadWorldPos = headPos
        )
        assertNotNull(headHit)
        assertEquals(HitZone.HEAD, headHit!!.zone)

        val torsoHit = HitboxSystem.raycastPlayer(
            rayOrigin = Vec3(0f, 1.15f, 0f),
            rayDirection = Vec3(0f, 0f, -1f),
            playerId = "enemy-1",
            playerHeadWorldPos = headPos
        )
        assertNotNull(torsoHit)
        assertEquals(HitZone.TORSO, torsoHit!!.zone)

        val miss = HitboxSystem.raycastPlayer(
            rayOrigin = Vec3(2.0f, 1.65f, 0f),
            rayDirection = Vec3(0f, 0f, -1f),
            playerId = "enemy-1",
            playerHeadWorldPos = headPos
        )
        assertNull(miss)
    }

    @Test
    fun combatController_enforcesSpawnShieldRegenAndRespawn() {
        val combat = CombatController("p1", "Tester")
        combat.spawn(nowMs = 1_000L)

        // Blocked by 2.0s spawn shield
        val blocked = combat.applyDamage(60, nowMs = 2_000L)
        assertTrue(blocked.blockedBySpawnShield)
        assertEquals(100, combat.state.value.health)

        // After spawn shield expires, 70 damage breaks 50 shield and takes 20 HP
        val hit = combat.applyDamage(70, nowMs = 3_500L)
        assertTrue(hit.applied)
        assertTrue(hit.shieldBroken)
        assertEquals(0f, combat.state.value.shield, 0.001f)
        assertEquals(80, combat.state.value.health)

        // Still inside 4.0s delay => no regen
        combat.tick(0.5f, nowMs = 6_000L)
        assertEquals(0f, combat.state.value.shield, 0.001f)

        // After 4.0s out of combat => regenerates shield
        combat.tick(0.5f, nowMs = 8_000L)
        assertTrue(combat.state.value.shield > 0f)

        // Lethal hit triggers 5.0s respawn timer
        val lethal = combat.applyDamage(200, nowMs = 9_000L)
        assertTrue(lethal.eliminated)
        assertFalse(combat.state.value.isAlive)
        assertFalse(combat.tick(0.1f, nowMs = 12_000L))
        assertTrue(combat.tick(0.1f, nowMs = 14_100L))
        assertTrue(combat.state.value.isAlive)
        assertEquals(CombatDefaults.MAX_HEALTH, combat.state.value.health)
    }

    @Test
    fun droneWaveManager_advancesWavesAndStrafes() {
        val mgr = DroneWaveManager()
        mgr.startWaves(nearestWallDepthMeters = 2.5f, nowMs = 0L)
        assertEquals(1, mgr.state.value.waveNumber)
        val initialCount = mgr.state.value.drones.size
        assertTrue(initialCount >= 3)
        // Clamped 0.6m closer than 2.5m wall => |z| <= 1.9m (+0.05 float margin), enlarged hitbox >= 0.40m
        mgr.state.value.drones.forEach { d ->
            assertTrue("Drone spawned behind wall at z=${d.position.z}", kotlin.math.abs(d.position.z) <= 1.95f)
            assertTrue("Drone hitbox too small: ${d.radiusMeters}", d.radiusMeters >= 0.40f)
        }

        val before = mgr.state.value.drones.first().position
        mgr.tick(0.2f, nowMs = 200L)
        val after = mgr.state.value.drones.first().position
        assertTrue(before != after)

        // Destroy all drones in wave 1 => auto-spawns wave 2 with more drones
        val ids = mgr.state.value.drones.map { it.id }
        ids.forEach { mgr.damageDrone(it, damage = 999, nowMs = 300L) }
        assertEquals(2, mgr.state.value.waveNumber)
        assertTrue(mgr.state.value.drones.size > initialCount)
    }

    @Test
    fun wavSynth_generatesValidRiffWaveForEverySoundEffect() {
        SoundEffect.entries.forEach { effect ->
            val wav = WavSynth.synthesize(effect)
            assertTrue("WAV too small for $effect", wav.size > 500)
            assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        }
    }
}
