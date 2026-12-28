package com.lightwars.ar.weapons

import com.lightwars.ar.ar.Vec3
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.random.Random

/**
 * Manages weapon switching, ammo/reload timers, overheat & manual venting,
 * ADS zoom toggle, recoil decay, and deterministic pellet cone spread generation.
 */
class WeaponController(
    initialWeapon: WeaponId = WeaponId.LIGHT_RIFLE,
    private val random: Random = Random.Default
) {
    private val ammoByWeapon = mutableMapOf<WeaponId, Int>().apply {
        WeaponRegistry.all.forEach { put(it.id, it.magazineSize) }
    }
    private val heatByWeapon = mutableMapOf<WeaponId, Float>().apply {
        WeaponRegistry.all.forEach { put(it.id, 0f) }
    }
    private val overheatedByWeapon = mutableMapOf<WeaponId, Boolean>().apply {
        WeaponRegistry.all.forEach { put(it.id, false) }
    }

    private var activeSpec: WeaponSpec = WeaponRegistry.byId(initialWeapon)
    private var reloadStartMs: Long = 0L
    private var lastShotMs: Long = 0L
    private var isReloading: Boolean = false
    private var isVenting: Boolean = false
    private var isAds: Boolean = false
    private var equipProgress: Float = 1f
    private var recoilOffset: Float = 0f

    private val _state = MutableStateFlow(buildSnapshot(nowMs = 0L))
    val state: StateFlow<WeaponRuntimeState> = _state.asStateFlow()

    val activeWeapon: WeaponSpec get() = activeSpec

    fun selectWeapon(id: WeaponId, nowMs: Long = System.currentTimeMillis()) {
        if (activeSpec.id == id) return
        activeSpec = WeaponRegistry.byId(id)
        isReloading = false
        isVenting = false
        isAds = false
        equipProgress = 0f
        recoilOffset = 0f
        _state.value = buildSnapshot(nowMs)
    }

    fun toggleAds(nowMs: Long = System.currentTimeMillis()) {
        isAds = !isAds
        _state.value = buildSnapshot(nowMs)
    }

    fun setAds(enabled: Boolean, nowMs: Long = System.currentTimeMillis()) {
        isAds = enabled
        _state.value = buildSnapshot(nowMs)
    }

    /**
     * Triggers reload for magazine weapons or manual cooling vent for overheat weapons.
     * Returns true if a reload/vent actually started.
     */
    fun triggerReloadOrVent(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (activeSpec.usesOverheat) {
            val heat = heatByWeapon[activeSpec.id] ?: 0f
            if (heat <= 0.02f || isVenting) return false
            isVenting = true
            isAds = false
            _state.value = buildSnapshot(nowMs)
            return true
        }
        val currentAmmo = ammoByWeapon[activeSpec.id] ?: 0
        if (isReloading || currentAmmo >= activeSpec.magazineSize) return false
        isReloading = true
        isAds = false
        reloadStartMs = nowMs
        _state.value = buildSnapshot(nowMs)
        return true
    }

    /**
     * Attempts to fire the active weapon along [forwardDirection].
     * Applies reduced bullet spread and lower recoil when ADS/scoped.
     */
    fun tryFire(
        forwardDirection: Vec3,
        nowMs: Long = System.currentTimeMillis()
    ): FiredShotResult? {
        if (isReloading || isVenting) return null
        if (lastShotMs > 0L && nowMs - lastShotMs < activeSpec.fireRateMs) return null

        if (activeSpec.usesOverheat) {
            if (overheatedByWeapon[activeSpec.id] == true) return null
            val nextHeat = ((heatByWeapon[activeSpec.id] ?: 0f) + activeSpec.heatPerShot).coerceAtMost(1f)
            heatByWeapon[activeSpec.id] = nextHeat
            if (nextHeat >= 1f) {
                overheatedByWeapon[activeSpec.id] = true
                isAds = false
            }
        } else {
            val ammo = ammoByWeapon[activeSpec.id] ?: 0
            if (ammo <= 0) {
                triggerReloadOrVent(nowMs)
                return null
            }
            ammoByWeapon[activeSpec.id] = ammo - 1
        }

        lastShotMs = nowMs
        val effectiveRecoil = if (isAds) activeSpec.recoilKick * activeSpec.adsRecoilMultiplier else activeSpec.recoilKick
        val effectiveSpread = if (isAds) activeSpec.spreadDegrees * activeSpec.adsSpreadMultiplier else activeSpec.spreadDegrees
        recoilOffset = (recoilOffset + effectiveRecoil).coerceAtMost(1.25f)
        val rays = buildShotRays(forwardDirection.normalized(), activeSpec.pelletCount, effectiveSpread, random)
        _state.value = buildSnapshot(nowMs)

        return FiredShotResult(
            weapon = activeSpec,
            rays = rays,
            muzzleFlashIntensity = if (activeSpec.id == WeaponId.ION_SCATTER) 1.0f else 0.85f,
            recoilKick = effectiveRecoil
        )
    }

    /**
     * Advances reload timers, equip draw animation, heat cooling / manual vent, and recoil recovery.
     */
    fun tick(deltaSeconds: Float, nowMs: Long = System.currentTimeMillis()) {
        val dt = deltaSeconds.coerceIn(0f, 0.25f)
        recoilOffset = (recoilOffset - dt * 3.8f).coerceAtLeast(0f)
        equipProgress = (equipProgress + dt * 4.5f).coerceAtMost(1f)

        // Complete reload when timer elapses
        if (isReloading) {
            val elapsed = (nowMs - reloadStartMs).coerceAtLeast(0L)
            if (elapsed >= activeSpec.reloadDurationMs) {
                isReloading = false
                ammoByWeapon[activeSpec.id] = activeSpec.magazineSize
            }
        }

        // Cool all overheat weapons passively; active venting cools much faster
        WeaponRegistry.all.filter { it.usesOverheat }.forEach { spec ->
            val currentHeat = heatByWeapon[spec.id] ?: 0f
            if (currentHeat > 0f) {
                val rate = if (spec.id == activeSpec.id && isVenting) {
                    spec.manualVentCoolRatePerSec
                } else {
                    spec.coolRatePerSec
                }
                val cooled = (currentHeat - rate * dt).coerceAtLeast(0f)
                heatByWeapon[spec.id] = cooled
                if (cooled <= 0.15f) {
                    overheatedByWeapon[spec.id] = false
                }
                if (spec.id == activeSpec.id && cooled == 0f) {
                    isVenting = false
                }
            }
        }

        _state.value = buildSnapshot(nowMs)
    }

    fun refillAll(nowMs: Long = System.currentTimeMillis()) {
        WeaponRegistry.all.forEach {
            ammoByWeapon[it.id] = it.magazineSize
            heatByWeapon[it.id] = 0f
            overheatedByWeapon[it.id] = false
        }
        isReloading = false
        isVenting = false
        equipProgress = 1f
        recoilOffset = 0f
        _state.value = buildSnapshot(nowMs)
    }

    private fun buildSnapshot(nowMs: Long): WeaponRuntimeState {
        val reloadProgress = if (isReloading && activeSpec.reloadDurationMs > 0L) {
            ((nowMs - reloadStartMs).toFloat() / activeSpec.reloadDurationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
        return WeaponRuntimeState(
            spec = activeSpec,
            ammoInMag = ammoByWeapon[activeSpec.id] ?: 0,
            isReloading = isReloading,
            reloadProgress = reloadProgress,
            equipProgress = equipProgress,
            heat = heatByWeapon[activeSpec.id] ?: 0f,
            isOverheated = overheatedByWeapon[activeSpec.id] == true,
            isVenting = isVenting,
            isAdsActive = isAds,
            recoilOffset = recoilOffset,
            lastFiredEpochMs = lastShotMs
        )
    }

    companion object {
        /**
         * Builds [pelletCount] unit direction vectors distributed inside a cone of [spreadDegrees].
         */
        fun buildShotRays(
            centerDir: Vec3,
            pelletCount: Int,
            spreadDegrees: Float,
            random: Random = Random.Default
        ): List<Vec3> {
            val fwd = centerDir.normalized()
            if (pelletCount <= 1 && spreadDegrees <= 0.01f) return listOf(fwd)
            val worldUp = if (kotlin.math.abs(fwd.y) < 0.95f) Vec3(0f, 1f, 0f) else Vec3(1f, 0f, 0f)
            val right = cross(fwd, worldUp).normalized()
            val up = cross(right, fwd).normalized()
            val maxTan = tan(spreadDegrees * PI.toFloat() / 180f)

            return List(pelletCount) {
                val r = maxTan * kotlin.math.sqrt(random.nextFloat())
                val theta = random.nextFloat() * 2f * PI.toFloat()
                (fwd + right * (r * cos(theta)) + up * (r * sin(theta))).normalized()
            }
        }

        private fun cross(a: Vec3, b: Vec3): Vec3 = Vec3(
            x = a.y * b.z - a.z * b.y,
            y = a.z * b.x - a.x * b.z,
            z = a.x * b.y - a.y * b.x
        )
    }
}
