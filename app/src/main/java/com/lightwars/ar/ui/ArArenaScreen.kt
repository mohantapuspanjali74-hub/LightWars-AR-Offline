package com.lightwars.ar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ai.DroneWaveManager
import com.lightwars.ar.ar.ARSessionController
import com.lightwars.ar.ar.ArMode
import com.lightwars.ar.ar.ArSessionUiState
import com.lightwars.ar.ar.CalibrationState
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.audio.SoundEffect
import com.lightwars.ar.audio.SynthSoundEngine
import com.lightwars.ar.combat.CombatController
import com.lightwars.ar.combat.CombatDefaults
import com.lightwars.ar.combat.HapticsController
import com.lightwars.ar.combat.HitZone
import com.lightwars.ar.combat.HitboxSystem
import com.lightwars.ar.network.HybridLanEngine
import com.lightwars.ar.network.LaserTracer
import com.lightwars.ar.network.PlayerPosePacket
import com.lightwars.ar.network.Team
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import com.lightwars.ar.weapons.FireMode
import com.lightwars.ar.weapons.WeaponController
import com.lightwars.ar.weapons.WeaponId
import com.lightwars.ar.weapons.WeaponRegistry
import io.github.sceneview.ar.ARScene
import io.github.sceneview.rememberEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun ArArenaScreen(
    mode: ArMode,
    arController: ARSessionController,
    simController: NoArSimulationController,
    lanEngine: HybridLanEngine,
    weaponController: WeaponController,
    combatController: CombatController,
    droneManager: DroneWaveManager,
    soundEngine: SynthSoundEngine,
    haptics: HapticsController,
    onExit: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val arState by arController.uiState.collectAsState()
    val simState by simController.uiState.collectAsState()
    val weaponState by weaponController.state.collectAsState()
    val combatState by combatController.state.collectAsState()
    val droneState by droneManager.state.collectAsState()
    val remotePoses by lanEngine.remotePoses.collectAsState()
    val matchSnap by lanEngine.matchManager.snapshot.collectAsState()

    val uiState = if (mode == ArMode.LIVE_AR) arState else simState

    val trails = remember { mutableStateListOf<LaserTrailVfx>() }
    val sparks = remember { mutableStateListOf<SparkParticleVfx>() }
    val floatingNumbers = remember { mutableStateListOf<FloatingDamageVfx>() }
    var swayTime by remember { mutableFloatStateOf(0f) }
    var muzzleFlash by remember { mutableFloatStateOf(0f) }
    var triggerHeld by remember { mutableStateOf(false) }
    var muted by remember { mutableStateOf(false) }
    var lowHpWarnTimer by remember { mutableFloatStateOf(0f) }
    val rng = remember { Random(2026) }

    // Ensure waves and spawn shield start cleanly when entering arena
    LaunchedEffect(Unit) {
        combatController.spawn()
        if (droneState.drones.isEmpty()) {
            droneManager.startWaves()
        }
    }

    val fireActiveWeapon: () -> Unit = {
        if (combatState.isAlive) {
            val nowMs = System.currentTimeMillis()
            val pose = uiState.cameraPoseShared
            val shot = weaponController.tryFire(pose.forward, nowMs)
            if (shot != null) {
                muzzleFlash = shot.muzzleFlashIntensity
                val boltColor = Color(shot.weapon.boltColorHex)

                val sfx = when (shot.weapon.id) {
                    WeaponId.LIGHT_RIFLE -> SoundEffect.FIRE_RIFLE
                    WeaponId.ION_SCATTER -> SoundEffect.FIRE_SCATTER
                    WeaponId.PLASMA_SNIPER -> SoundEffect.FIRE_SNIPER
                    WeaponId.PULSE_PISTOL -> SoundEffect.FIRE_PULSE
                }
                soundEngine.play(sfx)

                // Check center-screen real-world depth cover occlusion
                val occl = if (mode == ArMode.LIVE_AR) {
                    arController.testCenterShotOcclusion(shot.weapon.maxRangeMeters.coerceAtMost(20f))
                } else {
                    simController.testCenterShotOcclusion()
                }
                val wallLimit = if (occl.isBlocked) occl.wallDistanceMeters ?: 99f else shot.weapon.maxRangeMeters

                var totalHitDamage = 0
                var anyHeadshot = false
                var anyElim = false
                var hitEndNorm = Offset(0.5f, 0.5f)
                var tracerEndWorld = pose.position + pose.forward * wallLimit.coerceAtMost(14f)

                shot.rays.forEach { rayDir ->
                    val rayOrigin = pose.position
                    val droneHit = droneState.drones.mapNotNull { drone ->
                        HitboxSystem.raycastSphereTarget(rayOrigin, rayDir, drone.id, drone.position, drone.radiusMeters, shot.weapon.maxRangeMeters)
                    }.minByOrNull { it.distanceMeters }

                    val playerHit = remotePoses.values.mapNotNull { remote ->
                        HitboxSystem.raycastPlayer(rayOrigin, rayDir, remote.playerId, remote.position, shot.weapon.maxRangeMeters)
                    }.minByOrNull { it.distanceMeters }

                    val bestHit = listOfNotNull(droneHit, playerHit).minByOrNull { it.distanceMeters }
                    val blockedByCover = bestHit != null && occl.wallDistanceMeters != null &&
                        (occl.wallDistanceMeters + 0.15f) < bestHit.distanceMeters

                    if (bestHit != null && !blockedByCover) {
                        val isCrit = bestHit.zone == HitZone.HEAD
                        val dmg = if (isCrit) shot.weapon.headshotDamage else shot.weapon.damage
                        totalHitDamage += dmg
                        if (isCrit) anyHeadshot = true
                        tracerEndWorld = bestHit.impactPoint

                        if (bestHit.targetId.startsWith("drone-")) {
                            val killed = droneManager.damageDrone(bestHit.targetId, dmg, nowMs)
                            if (killed) {
                                anyElim = true
                                combatController.recordElimination()
                                lanEngine.reportHit(bestHit.targetId, dmg, isCrit)
                            }
                        } else {
                            lanEngine.reportHit(bestHit.targetId, dmg, isCrit)
                        }
                    } else if (occl.isBlocked) {
                        // Spawn wall-impact sparks at center crosshair
                        repeat(if (shot.weapon.id == WeaponId.ION_SCATTER) 10 else 6) {
                            val ang = rng.nextFloat() * 2f * PI.toFloat()
                            val spd = 0.25f + rng.nextFloat() * 0.45f
                            sparks.add(
                                SparkParticleVfx(
                                    xNorm = 0.5f,
                                    yNorm = 0.5f,
                                    vxNorm = cos(ang) * spd,
                                    vyNorm = sin(ang) * spd - 0.12f,
                                    color = if (it % 2 == 0) AmberWarn else boltColor
                                )
                            )
                        }
                        if (totalHitDamage == 0 && floatingNumbers.size < 12) {
                            floatingNumbers.add(
                                FloatingDamageVfx(
                                    text = "BLOCKED",
                                    xNorm = 0.5f + (rng.nextFloat() - 0.5f) * 0.04f,
                                    yNorm = 0.44f,
                                    color = PlasmaRose
                                )
                            )
                        }
                    }

                    // Pooled neon laser trail from blaster muzzle area to center/spread point
                    val endX = (0.5f + (rng.nextFloat() - 0.5f) * (if (shot.weapon.pelletCount > 1) 0.09f else 0.008f))
                    val endY = (0.5f + (rng.nextFloat() - 0.5f) * (if (shot.weapon.pelletCount > 1) 0.09f else 0.008f))
                    hitEndNorm = Offset(endX, endY)
                    if (trails.size > 24) trails.removeAt(0)
                    trails.add(
                        LaserTrailVfx(
                            startNorm = Offset(0.73f, 0.72f),
                            endNorm = hitEndNorm,
                            color = boltColor,
                            widthPx = when (shot.weapon.id) {
                                WeaponId.PLASMA_SNIPER -> 6f
                                WeaponId.ION_SCATTER -> 3.5f
                                else -> 3f
                            }
                        )
                    )
                }

                if (totalHitDamage > 0) {
                    floatingNumbers.add(
                        FloatingDamageVfx(
                            text = if (anyHeadshot) "CRIT -$totalHitDamage!" else "-$totalHitDamage",
                            xNorm = 0.5f + (rng.nextFloat() - 0.5f) * 0.05f,
                            yNorm = 0.42f,
                            color = if (anyHeadshot) AmberWarn else boltColor,
                            isCrit = anyHeadshot
                        )
                    )
                    haptics.onHit(anyHeadshot)
                    soundEngine.play(if (anyHeadshot) SoundEffect.HEADSHOT_PING else SoundEffect.HIT_CONFIRM)
                    if (anyElim) {
                        haptics.onKill()
                        soundEngine.play(SoundEffect.ELIMINATION)
                    }
                }

                // Sync firing pose + laser tracer over UDP to LAN peers
                val yaw = atan2(-pose.forward.x, -pose.forward.z)
                val pitch = atan2(pose.forward.y, 1f)
                scope.launch {
                    lanEngine.sendPoseNow(
                        PlayerPosePacket(
                            playerId = lanEngine.localPlayerId,
                            position = pose.position,
                            yawRadians = yaw,
                            pitchRadians = pitch,
                            isFiring = true,
                            tracer = LaserTracer(pose.position, tracerEndWorld)
                        )
                    )
                }
            }
        }
    }

    val currentFire by rememberUpdatedState(fireActiveWeapon)

    // 60 FPS lightweight game loop driving weapon timers, full-auto, drones, shield regen, and VFX
    LaunchedEffect(triggerHeld, mode) {
        var lastTickMs = System.currentTimeMillis()
        while (true) {
            delay(16L)
            val nowMs = System.currentTimeMillis()
            val dt = ((nowMs - lastTickMs) / 1000f).coerceIn(0.005f, 0.08f)
            lastTickMs = nowMs
            swayTime += dt
            muzzleFlash = (muzzleFlash - dt * 8.5f).coerceAtLeast(0f)

            weaponController.tick(dt, nowMs)
            val respawned = combatController.tick(dt, nowMs)
            if (respawned) {
                weaponController.refillAll(nowMs)
            }

            // Advance solo drone waves and handle incoming drone fire
            val droneDmg = droneManager.tick(dt, nowMs)
            if (droneDmg > 0) {
                val outcome = combatController.applyDamage(droneDmg, nowMs)
                if (outcome.applied) {
                    haptics.onDamageTaken(outcome.shieldBroken)
                    if (outcome.shieldBroken) {
                        soundEngine.play(SoundEffect.SHIELD_BREAK)
                        floatingNumbers.add(FloatingDamageVfx("SHIELD BREAK!", 0.5f, 0.30f, PlasmaRose, isCrit = true))
                    }
                }
            }

            // Low-HP alarm beep pulse
            if (combatState.isLowHealth) {
                lowHpWarnTimer += dt
                if (lowHpWarnTimer >= 1.4f) {
                    lowHpWarnTimer = 0f
                    soundEngine.play(SoundEffect.LOW_HP_ALARM, volume = 0.6f)
                }
            } else {
                lowHpWarnTimer = 0f
            }

            if (triggerHeld && weaponState.spec.fireMode == FireMode.FULL_AUTO) {
                currentFire()
            }

            // Update VFX lifetimes
            for (i in trails.lastIndex downTo 0) {
                val next = trails[i].copy(ageSec = trails[i].ageSec + dt)
                if (next.ageSec >= next.lifetimeSec) trails.removeAt(i) else trails[i] = next
            }
            for (i in sparks.lastIndex downTo 0) {
                val s = sparks[i]
                val next = s.copy(
                    xNorm = s.xNorm + s.vxNorm * dt,
                    yNorm = s.yNorm + s.vyNorm * dt,
                    vyNorm = s.vyNorm + 0.9f * dt,
                    ageSec = s.ageSec + dt
                )
                if (next.ageSec >= next.lifetimeSec) sparks.removeAt(i) else sparks[i] = next
            }
            for (i in floatingNumbers.lastIndex downTo 0) {
                val f = floatingNumbers[i]
                val next = f.copy(yNorm = f.yNorm - 0.14f * dt, ageSec = f.ageSec + dt)
                if (next.ageSec >= next.lifetimeSec) floatingNumbers.removeAt(i) else floatingNumbers[i] = next
            }
        }
    }

    // Project drones + remote players into normalized screen coordinates
    val pose = uiState.cameraPoseShared
    val nowMs = System.currentTimeMillis()
    val projectedTargets = remember(droneState, remotePoses, pose, nowMs) {
        val list = mutableListOf<ProjectedTargetVfx>()
        droneState.drones.forEach { d ->
            val p = projectToScreen(pose.position, pose.forward, d.position) ?: return@forEach
            list.add(
                ProjectedTargetVfx(
                    id = d.id,
                    label = "W${d.wave} DRONE",
                    xNorm = p.first,
                    yNorm = p.second,
                    radiusPx = (140f / p.third).coerceIn(20f, 70f),
                    healthFraction = d.health.toFloat() / d.maxHealth.toFloat(),
                    color = if (d.wave % 2 == 1) NeonCyan else AmberWarn,
                    isDrone = true,
                    isHitFlashing = nowMs - d.lastHitEpochMs < 90L,
                    distanceMeters = p.third
                )
            )
        }
        remotePoses.values.forEach { r ->
            val p = projectToScreen(pose.position, pose.forward, r.position) ?: return@forEach
            val roster = matchSnap.players.find { it.playerId == r.playerId }
            val teamColor = when (roster?.team) {
                Team.RED -> PlasmaRose
                Team.BLUE -> NeonCyan
                else -> SignalGreen
            }
            list.add(
                ProjectedTargetVfx(
                    id = r.playerId,
                    label = roster?.displayName ?: r.playerId.take(6),
                    xNorm = p.first,
                    yNorm = p.second,
                    radiusPx = (170f / p.third).coerceIn(24f, 84f),
                    healthFraction = (roster?.health ?: 100) / 100f,
                    color = teamColor,
                    isDrone = false,
                    isFiringPulse = r.isFiring,
                    distanceMeters = p.third
                )
            )
        }
        list
    }

    val zoomScale = if (weaponState.isAdsActive) weaponState.spec.adsZoomFactor else 1.0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        // World Viewport (applies digital 2.5x ADS zoom when aiming K-7 Rail Sniper)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)
        ) {
            if (mode == ArMode.LIVE_AR) {
                LiveArViewport(controller = arController)
            } else {
                SimulationViewport(uiState = simState)
            }
            CombatVfxCanvas(
                targets = projectedTargets,
                trails = trails,
                sparks = sparks,
                floatingNumbers = floatingNumbers
            )
        }

        if (weaponState.isAdsActive && weaponState.spec.id == WeaponId.PLASMA_SNIPER) {
            SniperAdsScopeOverlay()
        }

        // Bottom-right procedural sci-fi blaster rig
        SciFiBlasterRig(
            weaponState = weaponState,
            swayTimeSec = swayTime,
            muzzleFlash = muzzleFlash
        )

        // Respawn / spawn-shield tint
        if (!combatState.isAlive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(PlasmaRose.copy(alpha = 0.25f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "RESPAWNING IN %.1fs".format(combatState.respawnRemainingMs / 1000f),
                    color = TextPrimary,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Center crosshair reticle
        val reticleColor = when {
            uiState.lastOcclusion?.isBlocked == true -> PlasmaRose
            combatState.isSpawnShieldActive -> NeonCyan
            uiState.calibration.state == CalibrationState.CALIBRATED -> Color(weaponState.spec.boltColorHex)
            else -> TextPrimary
        }
        CenterReticle(
            color = reticleColor,
            depthMeters = uiState.centerDepthMeters,
            modifier = Modifier.align(Alignment.Center)
        )

        // HUD Overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(12.dp)
        ) {
            // Top-left telemetry + Vitality (HP 100 + Shield 50)
            Column(
                modifier = Modifier.align(Alignment.TopStart),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TelemetryPanel(uiState = uiState)
                VitalityBarPanel(
                    health = combatState.health,
                    maxHealth = combatState.maxHealth,
                    shield = combatState.shield,
                    maxShield = combatState.maxShield,
                    spawnShieldActive = combatState.isSpawnShieldActive,
                    wave = droneState.waveNumber,
                    destroyed = droneState.totalDestroyed
                )
            }

            // Top-right quick controls (RE-SYNC, Mute, Menu)
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudButton(
                    label = if (muted) "SFX OFF" else "SFX ON",
                    accent = if (muted) TextMuted else SignalGreen,
                    onClick = {
                        muted = !muted
                        soundEngine.setMuted(muted)
                    }
                )
                HudButton(
                    label = if (uiState.calibration.state == CalibrationState.RE_SYNCING) "CANCEL SYNC" else "RE-SYNC",
                    accent = AmberWarn,
                    onClick = {
                        if (mode == ArMode.LIVE_AR) {
                            if (uiState.calibration.state == CalibrationState.RE_SYNCING) arController.cancelReSync()
                            else arController.reSyncOrigin()
                        } else {
                            simController.reSyncOrigin()
                        }
                    }
                )
                HudButton(label = "MENU", accent = TextMuted, onClick = onExit)
            }

            // Bottom-left simulation controls (No-AR mode)
            if (mode == ArMode.SIMULATION_NO_AR) {
                SimulationControlBar(
                    uiState = simState,
                    onScanMarker = { simController.simulateMarkerScan() },
                    onSelectWall = { simController.setSimulatedWallDistance(it) },
                    onTurnLeft = { simController.rotateViewBy(-15f) },
                    onTurnRight = { simController.rotateViewBy(15f) },
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }

            // Bottom-center 4-weapon quick-swap selector + ammo/overheat gauge
            Column(
                modifier = Modifier.align(Alignment.BottomCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val ammoText = when {
                    weaponState.isReloading -> "RELOADING ${(weaponState.reloadProgress * 100).toInt()}%"
                    weaponState.isVenting -> "VENTING..."
                    weaponState.isOverheated -> "OVERHEATED!"
                    weaponState.spec.usesOverheat -> "HEAT ${(weaponState.heat * 100).toInt()}% • ∞"
                    else -> "${weaponState.ammoInMag} / ${weaponState.spec.magazineSize}"
                }
                Text(
                    text = "${weaponState.spec.displayName.uppercase()} • $ammoText",
                    color = if (weaponState.isOverheated) PlasmaRose else Color(weaponState.spec.boltColorHex),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WeaponRegistry.all.forEach { spec ->
                        val active = spec.id == weaponState.spec.id
                        HudButton(
                            label = spec.shortName,
                            accent = Color(spec.boltColorHex),
                            filled = active,
                            onClick = { weaponController.selectWeapon(spec.id) }
                        )
                    }
                }
            }

            // Bottom-right FPS Fire / Reload-Vent / ADS cluster
            Column(
                modifier = Modifier.align(Alignment.BottomEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (weaponState.spec.id == WeaponId.PLASMA_SNIPER) {
                        HudButton(
                            label = if (weaponState.isAdsActive) "ADS 2.5x" else "ADS",
                            accent = NeonCyan,
                            filled = weaponState.isAdsActive,
                            onClick = { weaponController.toggleAds() }
                        )
                    }
                    HudButton(
                        label = if (weaponState.spec.usesOverheat) "VENT" else "RELOAD",
                        accent = AmberWarn,
                        onClick = {
                            if (weaponController.triggerReloadOrVent()) {
                                soundEngine.play(SoundEffect.RELOAD)
                            }
                        }
                    )
                }

                // Hold-to-fire button supports both full-auto VX-9 and crisp semi-auto taps
                Box(
                    modifier = Modifier
                        .size(width = 116.dp, height = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PlasmaRose.copy(alpha = if (triggerHeld) 0.55f else 0.28f))
                        .border(2.dp, PlasmaRose, RoundedCornerShape(12.dp))
                        .pointerInput(weaponState.spec.id) {
                            detectTapGestures(
                                onPress = {
                                    triggerHeld = true
                                    fireActiveWeapon()
                                    tryAwaitRelease()
                                    triggerHeld = false
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "FIRE",
                        color = TextPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

private fun projectToScreen(camPos: Vec3, camFwd: Vec3, targetPos: Vec3): Triple<Float, Float, Float>? {
    val fwd = camFwd.normalized()
    val worldUp = Vec3(0f, 1f, 0f)
    val right = Vec3(fwd.y * worldUp.z - fwd.z * worldUp.y, fwd.z * worldUp.x - fwd.x * worldUp.z, fwd.x * worldUp.y - fwd.y * worldUp.x).normalized()
    val up = Vec3(right.y * fwd.z - right.z * fwd.y, right.z * fwd.x - right.x * fwd.z, right.x * fwd.y - right.y * fwd.x).normalized()

    val delta = targetPos - camPos
    val z = delta.dot(fwd)
    if (z <= 0.35f) return null
    val x = delta.dot(right)
    val y = delta.dot(up)
    val normX = 0.5f + (x / (z * 0.95f))
    val normY = 0.5f - (y / (z * 0.58f))
    if (normX !in -0.15f..1.15f || normY !in -0.15f..1.15f) return null
    return Triple(normX, normY, z)
}

@Composable
private fun VitalityBarPanel(
    health: Int,
    maxHealth: Int,
    shield: Float,
    maxShield: Int,
    spawnShieldActive: Boolean,
    wave: Int,
    destroyed: Int
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurface.copy(alpha = 0.84f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "HP $health/$maxHealth  •  SHD ${shield.toInt()}/$maxShield  •  WAVE $wave ($destroyed)" +
                if (spawnShieldActive) " [SHIELD]" else "",
            color = if (health <= CombatDefaults.LOW_HP_THRESHOLD) PlasmaRose else TextPrimary,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(5.dp)
                    .background(Color(0xFF1F2937))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (health.toFloat() / maxHealth).coerceIn(0f, 1f))
                        .height(5.dp)
                        .background(if (health <= CombatDefaults.LOW_HP_THRESHOLD) PlasmaRose else SignalGreen)
                )
            }
            Box(
                modifier = Modifier
                    .width(56.dp)
                    .height(5.dp)
                    .background(Color(0xFF1F2937))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = (shield / maxShield).coerceIn(0f, 1f))
                        .height(5.dp)
                        .background(NeonCyan)
                )
            }
        }
    }
}

@Composable
private fun LiveArViewport(controller: ARSessionController) {
    val engine = rememberEngine()
    ARScene(
        modifier = Modifier.fillMaxSize(),
        engine = engine,
        planeRenderer = true,
        sessionConfiguration = { session, config -> controller.configureSession(session, config) },
        onSessionUpdated = { session, frame -> controller.onFrameUpdated(session, frame) },
        onTrackingFailureChanged = { reason -> controller.onTrackingFailureChanged(reason) },
        onSessionFailed = { exception -> controller.onSessionFailed(exception) }
    )
}

@Composable
private fun SimulationViewport(uiState: ArSessionUiState) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val step = 64f
        val gridColor = NeonCyan.copy(alpha = 0.08f)
        var x = 0f
        while (x < size.width) {
            drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += step
        }

        val cx = size.width / 2f
        val cy = size.height / 2f
        val wallDist = uiState.simulatedWallDistanceMeters
        if (wallDist != null && wallDist < uiState.simulatedTargetDistanceMeters) {
            val wallW = size.width * 0.28f
            val wallH = size.height * 0.42f
            drawRect(
                color = PlasmaRose.copy(alpha = 0.18f),
                topLeft = Offset(cx - wallW / 2f, cy - wallH / 2f),
                size = androidx.compose.ui.geometry.Size(wallW, wallH)
            )
            drawRect(
                color = PlasmaRose,
                topLeft = Offset(cx - wallW / 2f, cy - wallH / 2f),
                size = androidx.compose.ui.geometry.Size(wallW, wallH),
                style = Stroke(width = 3f)
            )
        }
    }
}

@Composable
private fun CenterReticle(
    color: Color,
    depthMeters: Float?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(40.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color, radius = 12f, center = c, style = Stroke(width = 2.2f))
            drawLine(color, Offset(c.x - 20f, c.y), Offset(c.x - 8f, c.y), strokeWidth = 2.2f)
            drawLine(color, Offset(c.x + 8f, c.y), Offset(c.x + 20f, c.y), strokeWidth = 2.2f)
            drawLine(color, Offset(c.x, c.y - 20f), Offset(c.x, c.y - 8f), strokeWidth = 2.2f)
            drawLine(color, Offset(c.x, c.y + 8f), Offset(c.x, c.y + 20f), strokeWidth = 2.2f)
            drawCircle(color, radius = 2.5f, center = c)
        }
        val depthLabel = if (depthMeters != null) "%.2fm".format(depthMeters) else "--"
        Text(
            text = depthLabel,
            color = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun TelemetryPanel(
    uiState: ArSessionUiState,
    modifier: Modifier = Modifier
) {
    val calColor = when (uiState.calibration.state) {
        CalibrationState.CALIBRATED -> SignalGreen
        CalibrationState.RE_SYNCING -> AmberWarn
        CalibrationState.UNSCANNED -> PlasmaRose
    }
    val pos = uiState.cameraPoseShared.position

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurface.copy(alpha = 0.84f))
            .border(1.dp, calColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(calColor)
            )
            Text(
                text = "${uiState.mode.name} • ${uiState.calibration.state.name} • SYNC #${uiState.calibration.syncCount}",
                color = calColor,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = "POS (%.2f, %.2f, %.2f) • DEPTH: %s".format(pos.x, pos.y, pos.z, uiState.depthModeLabel),
            color = TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun SimulationControlBar(
    uiState: ArSessionUiState,
    onScanMarker: () -> Unit,
    onSelectWall: (Float?) -> Unit,
    onTurnLeft: () -> Unit,
    onTurnRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            HudButton(label = "SCAN", accent = SignalGreen, onClick = onScanMarker)
            HudButton(label = "◀", accent = NeonCyan, onClick = onTurnLeft)
            HudButton(label = "▶", accent = NeonCyan, onClick = onTurnRight)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val activeWall = uiState.simulatedWallDistanceMeters
            HudButton("CLEAR", if (activeWall == null) NeonCyan else TextMuted, activeWall == null) { onSelectWall(null) }
            HudButton("WALL 2m", if (activeWall == 2.0f) PlasmaRose else TextMuted, activeWall == 2.0f) { onSelectWall(2.0f) }
            HudButton("WALL 4.5m", if (activeWall == 4.5f) SignalGreen else TextMuted, activeWall == 4.5f) { onSelectWall(4.5f) }
        }
    }
}

@Composable
private fun HudButton(
    label: String,
    accent: Color,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (filled) accent.copy(alpha = 0.28f) else SlateSurface.copy(alpha = 0.85f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.72f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (filled) TextPrimary else accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
