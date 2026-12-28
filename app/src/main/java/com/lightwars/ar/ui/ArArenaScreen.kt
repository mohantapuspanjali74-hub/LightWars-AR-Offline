package com.lightwars.ar.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ai.DroneWaveManager
import com.lightwars.ar.ar.ARSessionController
import com.lightwars.ar.ar.ArMode
import com.lightwars.ar.ar.ArSessionUiState
import com.lightwars.ar.ar.CalibrationState
import com.lightwars.ar.ar.DepthOcclusionChecker
import com.lightwars.ar.ar.DepthSource
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.audio.SoundEffect
import com.lightwars.ar.audio.SynthSoundEngine
import com.lightwars.ar.combat.CombatController
import com.lightwars.ar.combat.CombatDefaults
import com.lightwars.ar.combat.HapticsController
import com.lightwars.ar.combat.HitZone
import com.lightwars.ar.combat.HitboxSystem
import com.lightwars.ar.network.GameMode
import com.lightwars.ar.network.HybridLanEngine
import com.lightwars.ar.network.LanEvent
import com.lightwars.ar.network.LaserTracer
import com.lightwars.ar.network.MatchPhase
import com.lightwars.ar.network.PlayerPosePacket
import com.lightwars.ar.network.Team
import com.lightwars.ar.network.TransportKind
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.settings.HudElementId
import com.lightwars.ar.settings.ScopeMode
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import com.lightwars.ar.weapons.FireMode
import com.lightwars.ar.weapons.WeaponController
import com.lightwars.ar.weapons.WeaponId
import com.lightwars.ar.weapons.WeaponModelHooks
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

/**
 * Complete Tactical AR Arena HUD (75%+ camera view unobstructed, notch/safe-area aware):
 * - Center dynamic crosshair + hitmarkers (white hit, gold headshot, red kill)
 * - Directional curved red damage arc + low-HP edge vignette
 * - Top bar: Match timer, team scores / Wave #, LAN ping badge, Pause
 * - Independently customizable layout (position, size, opacity, visibility) via HudLayoutEditorScreen:
 *   FIRE, SCOPE, RELOAD, SWAP WEAPON, RE-SYNC, MOTION RADAR, HP/SHIELD BAR, AMMO/HEAT PANEL, KILLFEED
 * - AR Calibration Overlay, Pause Overlay, and End-of-Match Scoreboard
 */
@Composable
fun ArArenaScreen(
    mode: ArMode,
    settings: GameSettings,
    arController: ARSessionController,
    simController: NoArSimulationController,
    lanEngine: HybridLanEngine,
    weaponController: WeaponController,
    combatController: CombatController,
    droneManager: DroneWaveManager,
    soundEngine: SynthSoundEngine,
    haptics: HapticsController,
    onOpenSettings: () -> Unit,
    onOpenHudEditor: () -> Unit = {},
    onReturnToLobby: () -> Unit,
    onExitToMenu: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val arState by arController.uiState.collectAsState()
    val simState by simController.uiState.collectAsState()
    val weaponState by weaponController.state.collectAsState()
    val combatState by combatController.state.collectAsState()
    val droneState by droneManager.state.collectAsState()
    val rawRemotePoses by lanEngine.remotePoses.collectAsState()
    val activeTransport by lanEngine.activeTransport.collectAsState()
    val matchSnap by lanEngine.matchManager.snapshot.collectAsState()

    val uiState = if (mode == ArMode.LIVE_AR) arState else simState
    val hudOpacity = settings.clampedHudOpacity()
    val maxParticles = settings.graphicsQuality.maxParticles

    val context = LocalContext.current
    val trails = remember { mutableStateListOf<LaserTrailVfx>() }
    val sparks = remember { mutableStateListOf<SparkParticleVfx>() }
    val casings = remember { mutableStateListOf<CasingParticleVfx>() }
    val floatingNumbers = remember { mutableStateListOf<FloatingDamageVfx>() }
    val killfeed = remember { mutableStateListOf<KillfeedEntry>() }
    var smoothedRemotePoses by remember { mutableStateOf<Map<String, PlayerPosePacket>>(emptyMap()) }
    val remotePoses = if (smoothedRemotePoses.isNotEmpty()) smoothedRemotePoses else rawRemotePoses
    val glbOverridePath = remember(weaponState.spec.id) {
        WeaponModelHooks.resolveOverrideAsset(context, weaponState.spec)
    }

    var nextKillId by remember { mutableLongStateOf(1L) }
    var swayTime by remember { mutableFloatStateOf(0f) }
    var muzzleFlash by remember { mutableFloatStateOf(0f) }
    var triggerHeld by remember { mutableStateOf(false) }
    var lowHpWarnTimer by remember { mutableFloatStateOf(0f) }

    var hitMarkerKind by remember { mutableStateOf(HitMarkerKind.NONE) }
    var hitMarkerAlpha by remember { mutableFloatStateOf(0f) }
    var damageArcAngle by remember { mutableStateOf<Float?>(null) }
    var damageArcAlpha by remember { mutableFloatStateOf(0f) }

    var paused by remember { mutableStateOf(false) }
    var showScoreboard by remember { mutableStateOf(false) }
    var calibrationOverlayHidden by remember { mutableStateOf(false) }

    var shotsFired by remember { mutableIntStateOf(0) }
    var shotsHit by remember { mutableIntStateOf(0) }
    var headshotsCount by remember { mutableIntStateOf(0) }

    var wallBlockWarning by remember { mutableStateOf<String?>(null) }
    var wallBlockWarningUntilMs by remember { mutableLongStateOf(0L) }

    val rng = remember { Random(2026) }

    LaunchedEffect(settings.hapticsEnabled, settings.depthOcclusionEnabled) {
        haptics.enabled = settings.hapticsEnabled
        arController.setDepthOcclusionEnabled(settings.depthOcclusionEnabled)
    }

    LaunchedEffect(uiState.centerDepthMeters, settings.depthOcclusionEnabled) {
        droneManager.updateNearestWallDepth(
            if (settings.depthOcclusionEnabled) uiState.centerDepthMeters else null
        )
    }

    LaunchedEffect(matchSnap.config.mode, matchSnap.players.size) {
        combatController.spawn()
        val isActivePvp = matchSnap.players.size > 1 && matchSnap.config.mode != GameMode.SOLO_DRONE_WAVES
        if (isActivePvp) {
            droneManager.clear()
        } else if (droneState.drones.isEmpty()) {
            droneManager.startWaves(
                nearestWallDepthMeters = if (settings.depthOcclusionEnabled) uiState.centerDepthMeters else null
            )
        }
    }

    LaunchedEffect(lanEngine) {
        lanEngine.matchManager.events.collect { event ->
            when (event) {
                is LanEvent.DamageApplied -> {
                    if (event.targetId == lanEngine.localPlayerId) {
                        val outcome = combatController.applyDamage(event.damage)
                        if (outcome.applied) {
                            val shooterPose = remotePoses[event.shooterId]
                            if (shooterPose != null) {
                                val rel = shooterPose.position - uiState.cameraPoseShared.position
                                damageArcAngle = atan2(rel.z, rel.x) * 180f / PI.toFloat()
                                damageArcAlpha = 1.0f
                            }
                            haptics.onDamageTaken(outcome.shieldBroken)
                            if (outcome.shieldBroken) {
                                soundEngine.play(SoundEffect.SHIELD_BREAK, settings.effectiveSfxVolume())
                                floatingNumbers.add(FloatingDamageVfx("SHIELD BREAK!", 0.5f, 0.30f, PlasmaRose, isCrit = true))
                            }
                        }
                    }
                }
                is LanEvent.KillEvent -> {
                    if (!event.targetId.startsWith("drone-")) {
                        val shooterName = matchSnap.players.find { it.playerId == event.shooterId }?.displayName ?: event.shooterId.take(6)
                        val targetName = matchSnap.players.find { it.playerId == event.targetId }?.displayName ?: event.targetId.take(6)
                        killfeed.add(
                            KillfeedEntry(
                                id = nextKillId++,
                                text = "$shooterName ▸ $targetName",
                                accent = if (event.shooterId == lanEngine.localPlayerId) SignalGreen else PlasmaRose
                            )
                        )
                    }
                }
                is LanEvent.RespawnEvent -> {
                    if (event.playerId == lanEngine.localPlayerId) {
                        combatController.spawn()
                        weaponController.refillAll()
                    }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(matchSnap.phase) {
        if (matchSnap.phase == MatchPhase.MATCH_ENDED) {
            showScoreboard = true
        }
    }

    val cycleWeapon: () -> Unit = {
        if (weaponState.isAdsActive) {
            soundEngine.play(SoundEffect.OPTIC_ZOOM_OUT, settings.effectiveSfxVolume() * 0.85f)
        }
        val list = WeaponRegistry.all
        val idx = list.indexOfFirst { it.id == weaponState.spec.id }
        val next = list[(idx + 1) % list.size]
        weaponController.selectWeapon(next.id)
    }

    val fireActiveWeapon: () -> Unit = {
        if (combatState.isAlive && !paused && !showScoreboard) {
            val nowMs = System.currentTimeMillis()
            val pose = uiState.cameraPoseShared
            val shot = weaponController.tryFire(pose.forward, nowMs)
            if (shot != null) {
                shotsFired += 1
                muzzleFlash = shot.muzzleFlashIntensity
                val boltColor = Color(shot.weapon.boltColorHex)
                val vol = settings.effectiveSfxVolume()

                // Eject glowing spent energy casings / plasma cells from weapon breech
                if (casings.size < maxParticles) {
                    val dirSign = if (settings.leftHandedHud) -1f else 1f
                    val breechX = if (settings.leftHandedHud) 0.28f else 0.72f
                    val breechY = 0.76f
                    val count = if (shot.weapon.id == WeaponId.ION_SCATTER) 2 else 1
                    repeat(count) {
                        casings.add(
                            CasingParticleVfx(
                                xNorm = breechX,
                                yNorm = breechY,
                                vxNorm = dirSign * (0.18f + rng.nextFloat() * 0.16f),
                                vyNorm = -(0.22f + rng.nextFloat() * 0.16f),
                                spinDeg = rng.nextFloat() * 360f,
                                color = if (shot.weapon.usesOverheat) boltColor else AmberWarn
                            )
                        )
                    }
                }

                val sfx = when (shot.weapon.id) {
                    WeaponId.LIGHT_RIFLE -> SoundEffect.FIRE_RIFLE
                    WeaponId.ION_SCATTER -> SoundEffect.FIRE_SCATTER
                    WeaponId.PLASMA_SNIPER -> SoundEffect.FIRE_SNIPER
                    WeaponId.PULSE_PISTOL -> SoundEffect.FIRE_PULSE
                }
                soundEngine.play(sfx, vol)

                val occl = if (!settings.depthOcclusionEnabled) {
                    null
                } else if (mode == ArMode.LIVE_AR) {
                    arController.testCenterShotOcclusion(shot.weapon.maxRangeMeters.coerceAtMost(15f))
                } else {
                    simController.testCenterShotOcclusion()
                }
                val validWallDepth = occl
                    ?.takeIf { it.source != DepthSource.UNAVAILABLE }
                    ?.wallDistanceMeters
                    ?.takeIf { it > DepthOcclusionChecker.MIN_VALID_DEPTH_METERS && it <= DepthOcclusionChecker.MAX_VALID_DEPTH_METERS }
                val wallLimit = if (occl?.isBlocked == true && validWallDepth != null) validWallDepth else shot.weapon.maxRangeMeters

                var totalHitDamage = 0
                var anyHeadshot = false
                var anyElim = false
                var blockedRealWallDist: Float? = null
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
                    val blockedByCover = bestHit != null && validWallDepth != null &&
                        (validWallDepth + DepthOcclusionChecker.DEFAULT_TOLERANCE_METERS) < bestHit.distanceMeters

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
                                killfeed.add(
                                    KillfeedEntry(
                                        id = nextKillId++,
                                        text = "${settings.playerCallsign} ▸ ${bestHit.targetId.uppercase()}" + if (isCrit) " [HS]" else "",
                                        accent = if (isCrit) AmberWarn else SignalGreen
                                    )
                                )
                            }
                        } else {
                            lanEngine.reportHit(bestHit.targetId, dmg, isCrit)
                        }
                    } else if (blockedByCover) {
                        blockedRealWallDist = validWallDepth
                        if (sparks.size < maxParticles) {
                            repeat(if (shot.weapon.id == WeaponId.ION_SCATTER) 8 else 4) {
                                val ang = rng.nextFloat() * 2f * PI.toFloat()
                                val spd = 0.25f + rng.nextFloat() * 0.42f
                                sparks.add(
                                    SparkParticleVfx(0.5f, 0.5f, cos(ang) * spd, sin(ang) * spd - 0.1f, if (it % 2 == 0) AmberWarn else boltColor)
                                )
                            }
                        }
                        if (totalHitDamage == 0 && floatingNumbers.size < 10) {
                            floatingNumbers.add(FloatingDamageVfx("WALL COVER", 0.5f, 0.44f, PlasmaRose))
                        }
                    }

                    val endX = 0.5f + (rng.nextFloat() - 0.5f) * (if (shot.weapon.pelletCount > 1) 0.09f else 0.008f)
                    val endY = 0.5f + (rng.nextFloat() - 0.5f) * (if (shot.weapon.pelletCount > 1) 0.09f else 0.008f)
                    if (trails.size > maxParticles) trails.removeAt(0)
                    trails.add(
                        LaserTrailVfx(
                            startNorm = Offset(if (settings.leftHandedHud) 0.27f else 0.73f, 0.74f),
                            endNorm = Offset(endX, endY),
                            color = boltColor,
                            widthPx = if (shot.weapon.id == WeaponId.PLASMA_SNIPER) 6.5f else 3.2f
                        )
                    )
                }

                if (blockedRealWallDist != null && totalHitDamage == 0) {
                    wallBlockWarning = "SHOT BLOCKED BY WALL (%.1fm)".format(blockedRealWallDist)
                    wallBlockWarningUntilMs = nowMs + 1_600L
                }

                if (totalHitDamage > 0) {
                    shotsHit += 1
                    if (anyHeadshot) headshotsCount += 1
                    hitMarkerKind = when {
                        anyElim -> HitMarkerKind.KILL_RED
                        anyHeadshot -> HitMarkerKind.HEADSHOT_GOLD
                        else -> HitMarkerKind.HIT_WHITE
                    }
                    hitMarkerAlpha = 1.0f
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
                    soundEngine.play(if (anyHeadshot) SoundEffect.HEADSHOT_PING else SoundEffect.HIT_CONFIRM, vol)
                    if (anyElim) {
                        haptics.onKill()
                        soundEngine.play(SoundEffect.ELIMINATION, vol)
                    }
                }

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
    val frameDelayMs = if (settings.normalizedFps() <= 30) 33L else 16L

    LaunchedEffect(triggerHeld, mode, paused, showScoreboard, frameDelayMs) {
        var lastTickMs = System.currentTimeMillis()
        while (true) {
            delay(frameDelayMs)
            val nowMs = System.currentTimeMillis()
            val dt = ((nowMs - lastTickMs) / 1000f).coerceIn(0.005f, 0.08f)
            lastTickMs = nowMs
            if (paused || showScoreboard) continue

            swayTime += dt
            muzzleFlash = (muzzleFlash - dt * 8.5f).coerceAtLeast(0f)
            hitMarkerAlpha = (hitMarkerAlpha - dt * 4.2f).coerceAtLeast(0f)
            damageArcAlpha = (damageArcAlpha - dt * 1.4f).coerceAtLeast(0f)

            smoothedRemotePoses = lanEngine.sampleSmoothedRemotePoses(nowMs)
            weaponController.tick(dt, nowMs)
            val respawned = combatController.tick(dt, nowMs)
            if (respawned) weaponController.refillAll(nowMs)

            val droneDmg = droneManager.tick(dt, nowMs)
            if (droneDmg > 0) {
                val outcome = combatController.applyDamage(droneDmg, nowMs)
                if (outcome.applied) {
                    // Point curved directional red damage arc toward nearest drone
                    val attacker = droneState.drones.firstOrNull()
                    if (attacker != null) {
                        val rel = attacker.position - uiState.cameraPoseShared.position
                        val angleDeg = atan2(rel.z, rel.x) * 180f / PI.toFloat()
                        damageArcAngle = angleDeg
                        damageArcAlpha = 1.0f
                    }
                    haptics.onDamageTaken(outcome.shieldBroken)
                    if (outcome.shieldBroken) {
                        soundEngine.play(SoundEffect.SHIELD_BREAK, settings.effectiveSfxVolume())
                        floatingNumbers.add(FloatingDamageVfx("SHIELD BREAK!", 0.5f, 0.30f, PlasmaRose, isCrit = true))
                    }
                }
            }

            if (combatState.isLowHealth) {
                lowHpWarnTimer += dt
                if (lowHpWarnTimer >= 1.4f) {
                    lowHpWarnTimer = 0f
                    soundEngine.play(SoundEffect.LOW_HP_ALARM, settings.effectiveSfxVolume() * 0.6f)
                }
            } else {
                lowHpWarnTimer = 0f
            }

            if (triggerHeld && weaponState.spec.fireMode == FireMode.FULL_AUTO) {
                currentFire()
            }

            for (i in trails.lastIndex downTo 0) {
                val next = trails[i].copy(ageSec = trails[i].ageSec + dt)
                if (next.ageSec >= next.lifetimeSec) trails.removeAt(i) else trails[i] = next
            }
            for (i in sparks.lastIndex downTo 0) {
                val s = sparks[i]
                val next = s.copy(xNorm = s.xNorm + s.vxNorm * dt, yNorm = s.yNorm + s.vyNorm * dt, vyNorm = s.vyNorm + 0.9f * dt, ageSec = s.ageSec + dt)
                if (next.ageSec >= next.lifetimeSec) sparks.removeAt(i) else sparks[i] = next
            }
            for (i in casings.lastIndex downTo 0) {
                val c = casings[i]
                val next = c.copy(
                    xNorm = c.xNorm + c.vxNorm * dt,
                    yNorm = c.yNorm + c.vyNorm * dt,
                    vyNorm = c.vyNorm + 1.45f * dt,
                    spinDeg = c.spinDeg + 520f * dt,
                    ageSec = c.ageSec + dt
                )
                if (next.ageSec >= next.lifetimeSec) casings.removeAt(i) else casings[i] = next
            }
            for (i in floatingNumbers.lastIndex downTo 0) {
                val f = floatingNumbers[i]
                val next = f.copy(yNorm = f.yNorm - 0.14f * dt, ageSec = f.ageSec + dt)
                if (next.ageSec >= next.lifetimeSec) floatingNumbers.removeAt(i) else floatingNumbers[i] = next
            }
            for (i in killfeed.lastIndex downTo 0) {
                val k = killfeed[i].copy(ageSec = killfeed[i].ageSec + dt)
                if (k.ageSec >= k.lifetimeSec) killfeed.removeAt(i) else killfeed[i] = k
            }
        }
    }

    val pose = uiState.cameraPoseShared
    val nowMs = System.currentTimeMillis()
    val projectedTargets = remember(droneState, remotePoses, pose, nowMs) {
        val list = mutableListOf<ProjectedTargetVfx>()
        droneState.drones.forEach { d ->
            val p = projectToScreen(pose.position, pose.forward, d.position) ?: return@forEach
            list.add(
                ProjectedTargetVfx(
                    id = d.id, label = "W${d.wave} DRONE", xNorm = p.first, yNorm = p.second,
                    radiusPx = (140f / p.third).coerceIn(20f, 70f),
                    healthFraction = d.health.toFloat() / d.maxHealth.toFloat(),
                    color = if (d.wave % 2 == 1) NeonCyan else AmberWarn,
                    isDrone = true, isHitFlashing = nowMs - d.lastHitEpochMs < 90L, distanceMeters = p.third
                )
            )
        }
        remotePoses.values.forEach { r ->
            val p = projectToScreen(pose.position, pose.forward, r.position) ?: return@forEach
            val roster = matchSnap.players.find { it.playerId == r.playerId }
            val teamColor = when (roster?.team) { Team.RED -> PlasmaRose; Team.BLUE -> NeonCyan; else -> SignalGreen }
            list.add(
                ProjectedTargetVfx(
                    id = r.playerId, label = roster?.displayName ?: r.playerId.take(6),
                    xNorm = p.first, yNorm = p.second, radiusPx = (170f / p.third).coerceIn(24f, 84f),
                    healthFraction = (roster?.health ?: 100) / 100f, color = teamColor,
                    isDrone = false, isFiringPulse = r.isFiring, distanceMeters = p.third
                )
            )
        }
        list
    }

    val radarBlips = remember(droneState, remotePoses, pose) {
        val list = mutableListOf<RadarBlip>()
        droneState.drones.forEach { d ->
            list.add(RadarBlip(d.position - pose.position, AmberWarn, isFiring = false))
        }
        remotePoses.values.forEach { r ->
            list.add(RadarBlip(r.position - pose.position, PlasmaRose, isFiring = r.isFiring))
        }
        list
    }

    val centerTarget = remember(projectedTargets) {
        projectedTargets.minByOrNull { t ->
            val dx = t.xNorm - 0.5f
            val dy = t.yNorm - 0.5f
            dx * dx + dy * dy
        }?.takeIf { t ->
            val dx = t.xNorm - 0.5f
            val dy = t.yNorm - 0.5f
            (dx * dx + dy * dy) <= (0.085f * 0.085f)
        }
    }
    val targetLocked = centerTarget != null
    val scopeRangeMeters = centerTarget?.distanceMeters
        ?: if (settings.depthOcclusionEnabled) uiState.centerDepthMeters else null

    val adsProgress by animateFloatAsState(
        targetValue = if (weaponState.isAdsActive) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "adsProgress"
    )
    val zoomScale = 1f + (weaponState.spec.adsZoomFactor - 1f) * adsProgress
    val effectiveSensitivity = settings.clampedSensitivity() * (1f - adsProgress * 0.48f)
    val isFullSniperScope = weaponState.spec.id == WeaponId.PLASMA_SNIPER && adsProgress > 0.72f
    val localPing = matchSnap.players.find { it.playerId == lanEngine.localPlayerId }?.pingMs ?: 0L

    Box(modifier = Modifier.fillMaxSize().background(VoidBlack)) {
        // World Viewport (75%+ camera view unobstructed)
        Box(modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = zoomScale, scaleY = zoomScale)) {
            if (mode == ArMode.LIVE_AR) {
                LiveArViewport(arController)
            } else {
                SimulationViewport(simState)
            }
            CombatVfxCanvas(projectedTargets, trails, sparks, casings, floatingNumbers)
        }

        // Per-weapon optical / holographic ADS scope overlay
        WeaponScopeOverlay(
            weaponId = weaponState.spec.id,
            adsProgress = adsProgress,
            targetLocked = targetLocked,
            rangeMeters = scopeRangeMeters,
            breathTimeSec = swayTime
        )

        // Detailed PBR-style procedural sci-fi blaster rig with AR light estimation
        SciFiBlasterRig(
            weaponState = weaponState,
            swayTimeSec = swayTime,
            muzzleFlash = muzzleFlash,
            adsProgress = adsProgress,
            lightIntensity = uiState.lightIntensity,
            leftHanded = settings.leftHandedHud
        )

        // Directional curved red damage arc + pulsing low-HP edge vignette
        DamageFeedbackOverlay(
            damageArcAngleDeg = damageArcAngle,
            damageArcAlpha = damageArcAlpha,
            lowHpIntensity = if (combatState.isLowHealth) (0.55f + sin(swayTime * 6f) * 0.35f) else 0f
        )

        // Calibration targeting overlay when unscanned or re-syncing
        if (!calibrationOverlayHidden && !paused && !showScoreboard) {
            CalibrationOverlay(
                calibrationState = uiState.calibration.state,
                markerDistanceMeters = uiState.calibration.transform?.originWorld?.distanceTo(uiState.cameraPoseWorld.position),
                syncCount = uiState.calibration.syncCount,
                lastDriftCm = uiState.calibration.lastSyncDriftMeters?.let { (it * 100f).toInt() },
                onDismiss = { calibrationOverlayHidden = true }
            )
        }

        // Dynamic center crosshair + hitmarkers (suppressed inside full-screen sniper scope)
        val wallWarningActive = wallBlockWarning != null && nowMs < wallBlockWarningUntilMs
        val reticleColor = when {
            wallWarningActive -> PlasmaRose
            combatState.isSpawnShieldActive -> NeonCyan
            else -> Color(weaponState.spec.boltColorHex)
        }
        if (!isFullSniperScope) {
            DynamicCrosshair(
                color = reticleColor,
                spreadFactor = (weaponState.recoilOffset + (weaponState.spec.spreadDegrees / 10f)) * (1f - adsProgress * 0.55f),
                isAds = weaponState.isAdsActive,
                hitMarker = hitMarkerKind,
                hitMarkerAlpha = hitMarkerAlpha,
                depthMeters = if (settings.depthOcclusionEnabled) uiState.centerDepthMeters else null,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (wallWarningActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 92.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(VoidBlack.copy(alpha = 0.85f))
                    .border(1.dp, PlasmaRose, RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = wallBlockWarning.orEmpty(),
                    color = PlasmaRose,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Respawn countdown banner
        if (!combatState.isAlive && !showScoreboard) {
            Box(modifier = Modifier.fillMaxSize().background(PlasmaRose.copy(alpha = 0.24f)), contentAlignment = Alignment.Center) {
                Text(
                    text = "RESPAWNING %.1fs".format(combatState.respawnRemainingMs / 1000f),
                    color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace
                )
            }
        }

        // Customizable edge-aware Tactical AR HUD (position, scale, opacity, visibility from HudLayoutConfig)
        val density = LocalDensity.current
        val hudLayout = settings.hudLayout
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(8.dp)
        ) {
            val safeWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val safeHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            // Slim top match-status pill: timer, scores/wave, LAN ping, Pause
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .alpha(hudOpacity)
                    .clip(RoundedCornerShape(10.dp))
                    .background(SlateSurface.copy(alpha = 0.72f))
                    .border(1.dp, NeonCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (matchSnap.config.mode == GameMode.TEAM_DEATHMATCH) {
                    Text("RED ${matchSnap.redScore}", color = PlasmaRose, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    Text(formatMatchTimer(matchSnap.remainingSeconds), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    Text("BLU ${matchSnap.blueScore}", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                } else {
                    Text("WAVE ${droneState.waveNumber}", color = AmberWarn, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    Text(formatMatchTimer(matchSnap.remainingSeconds), color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                    Text("${droneState.totalDestroyed} KO", color = SignalGreen, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                }
                val transportBadge = when {
                    matchSnap.config.mode == GameMode.SOLO_DRONE_WAVES -> "SOLO"
                    activeTransport == TransportKind.NEARBY_BT_WIFI -> "BT+WiFi"
                    activeTransport == TransportKind.LAN_UDP_TCP -> "LAN"
                    else -> "OFFLINE"
                }
                val transportColor = when (transportBadge) {
                    "BT+WiFi" -> SignalGreen
                    "LAN" -> NeonCyan
                    "SOLO" -> AmberWarn
                    else -> TextMuted
                }
                Text(
                    text = transportBadge,
                    color = transportColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
                Text("${localPing}ms", color = if (localPing < 60) SignalGreen else AmberWarn, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
                HudPill("PAUSE", TextMuted) { paused = true }
            }

            // 1. RE-SYNC button (movable & toggleable)
            val reSyncP = hudLayout.placementFor(HudElementId.RE_SYNC)
            if (reSyncP.visible) {
                Box(
                    modifier = Modifier
                        .placeHudElement(reSyncP, safeWidthPx, safeHeightPx)
                        .alpha((reSyncP.opacity * hudOpacity).coerceIn(0.15f, 1f))
                ) {
                    HudPill("RE-SYNC", AmberWarn) {
                        calibrationOverlayHidden = false
                        if (mode == ArMode.LIVE_AR) arController.reSyncOrigin() else simController.reSyncOrigin()
                    }
                }
            }

            // 2. Killfeed (movable & toggleable)
            val killfeedP = hudLayout.placementFor(HudElementId.KILLFEED)
            if (killfeedP.visible) {
                KillfeedPanel(
                    entries = killfeed,
                    opacity = (killfeedP.opacity * hudOpacity).coerceIn(0.15f, 1f),
                    modifier = Modifier.placeHudElement(killfeedP, safeWidthPx, safeHeightPx)
                )
            }

            // 3. Motion Radar (movable & toggleable)
            val radarP = hudLayout.placementFor(HudElementId.MOTION_RADAR)
            if (radarP.visible) {
                ArMotionRadar(
                    playerForward = pose.forward,
                    blips = radarBlips,
                    opacity = (radarP.opacity * hudOpacity).coerceIn(0.15f, 1f),
                    modifier = Modifier.placeHudElement(radarP, safeWidthPx, safeHeightPx)
                )
            }

            // 4. HP / Shield Bar (movable & toggleable)
            val hpP = hudLayout.placementFor(HudElementId.HP_SHIELD_BAR)
            if (hpP.visible) {
                SegmentedVitalityBars(
                    health = combatState.health,
                    maxHealth = CombatDefaults.MAX_HEALTH,
                    shield = combatState.shield,
                    maxShield = CombatDefaults.MAX_SHIELD,
                    spawnShieldActive = combatState.isSpawnShieldActive,
                    opacity = (hpP.opacity * hudOpacity).coerceIn(0.15f, 1f),
                    modifier = Modifier.placeHudElement(hpP, safeWidthPx, safeHeightPx)
                )
            }

            // 5. Ammo / Heat Panel (movable & toggleable)
            val ammoP = hudLayout.placementFor(HudElementId.AMMO_HEAT_PANEL)
            if (ammoP.visible) {
                val ammoLabel = when {
                    weaponState.isReloading -> "RELOAD ${(weaponState.reloadProgress * 100).toInt()}%"
                    weaponState.isVenting -> "VENTING..."
                    weaponState.isOverheated -> "OVERHEAT!"
                    weaponState.spec.usesOverheat -> "HEAT ${(weaponState.heat * 100).toInt()}% ∞"
                    else -> "${weaponState.ammoInMag}/${weaponState.spec.magazineSize}"
                }
                Box(
                    modifier = Modifier
                        .placeHudElement(ammoP, safeWidthPx, safeHeightPx)
                        .alpha((ammoP.opacity * hudOpacity).coerceIn(0.15f, 1f))
                        .clip(RoundedCornerShape(6.dp))
                        .background(VoidBlack.copy(alpha = 0.60f))
                        .border(1.dp, Color(weaponState.spec.boltColorHex).copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${weaponState.spec.shortName}${if (glbOverridePath != null) " [3D]" else ""} • $ammoLabel",
                        color = if (weaponState.isOverheated) PlasmaRose else Color(weaponState.spec.boltColorHex),
                        fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace
                    )
                }
            }

            // 6. SWAP WEAPON button (movable & resizable)
            val swapP = hudLayout.placementFor(HudElementId.SWAP_WEAPON)
            Box(
                modifier = Modifier
                    .placeHudElement(swapP, safeWidthPx, safeHeightPx)
                    .alpha((swapP.opacity * hudOpacity).coerceIn(0.15f, 1f))
            ) {
                HudPill("SWAP", NeonCyan, onClick = cycleWeapon)
            }

            // 7. RELOAD / VENT button (movable & resizable)
            val reloadP = hudLayout.placementFor(HudElementId.RELOAD)
            Box(
                modifier = Modifier
                    .placeHudElement(reloadP, safeWidthPx, safeHeightPx)
                    .alpha((reloadP.opacity * hudOpacity).coerceIn(0.15f, 1f))
            ) {
                HudPill(if (weaponState.spec.usesOverheat) "VENT" else "RELOAD", AmberWarn) {
                    val wasScoped = weaponState.isAdsActive
                    if (weaponController.triggerReloadOrVent()) {
                        if (wasScoped) {
                            soundEngine.play(SoundEffect.OPTIC_ZOOM_OUT, settings.effectiveSfxVolume() * 0.85f)
                        }
                        soundEngine.play(SoundEffect.RELOAD, settings.effectiveSfxVolume())
                    }
                }
            }

            // 8. SCOPE button (movable & resizable, Toggle or Hold mode)
            val scopeP = hudLayout.placementFor(HudElementId.SCOPE)
            val scopeLabel = if (weaponState.isAdsActive) "%.2f×".format(weaponState.spec.adsZoomFactor) else "SCOPE"
            val scopeAccent = Color(weaponState.spec.boltColorHex)
            Box(
                modifier = Modifier
                    .placeHudElement(scopeP, safeWidthPx, safeHeightPx)
                    .alpha((scopeP.opacity * hudOpacity).coerceIn(0.15f, 1f))
            ) {
                if (settings.scopeMode == ScopeMode.TOGGLE) {
                    HudPill(scopeLabel, scopeAccent) {
                        val next = !weaponState.isAdsActive
                        weaponController.setAds(next)
                        soundEngine.play(
                            if (next) SoundEffect.OPTIC_ZOOM_IN else SoundEffect.OPTIC_ZOOM_OUT,
                            settings.effectiveSfxVolume() * 0.85f
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (weaponState.isAdsActive) scopeAccent.copy(alpha = 0.28f) else VoidBlack.copy(alpha = 0.55f))
                            .border(1.dp, scopeAccent.copy(alpha = if (weaponState.isAdsActive) 0.95f else 0.65f), RoundedCornerShape(6.dp))
                            .pointerInput(weaponState.spec.id, settings.scopeMode) {
                                detectTapGestures(
                                    onPress = {
                                        weaponController.setAds(true)
                                        soundEngine.play(SoundEffect.OPTIC_ZOOM_IN, settings.effectiveSfxVolume() * 0.85f)
                                        tryAwaitRelease()
                                        weaponController.setAds(false)
                                        soundEngine.play(SoundEffect.OPTIC_ZOOM_OUT, settings.effectiveSfxVolume() * 0.85f)
                                    }
                                )
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(scopeLabel, color = scopeAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            // 9. FIRE button (movable & resizable)
            val fireP = hudLayout.placementFor(HudElementId.FIRE)
            Box(
                modifier = Modifier
                    .placeHudElement(fireP, safeWidthPx, safeHeightPx)
                    .alpha((fireP.opacity * hudOpacity).coerceIn(0.15f, 1f))
                    .size(width = 118.dp, height = 56.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlasmaRose.copy(alpha = if (triggerHeld) 0.60f else 0.28f))
                    .border(2.dp, PlasmaRose, RoundedCornerShape(14.dp))
                    .pointerInput(weaponState.spec.id, settings.hudLayout) {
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
                Text("FIRE", color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp, fontFamily = FontFamily.Monospace)
            }

            // Simulation debug controls anchored discreetly at BottomCenter so they don't collide with custom HUD slots
            if (mode == ArMode.SIMULATION_NO_AR) {
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    HudPill("SCAN", SignalGreen) { simController.simulateMarkerScan() }
                    val turnStep = 15f * effectiveSensitivity
                    HudPill("◀", NeonCyan) { simController.rotateViewBy(-turnStep) }
                    HudPill("▶", NeonCyan) { simController.rotateViewBy(turnStep) }
                    val w = simState.simulatedWallDistanceMeters
                    HudPill(if (w == 2.0f) "W:2m" else "WALL", if (w == 2.0f) PlasmaRose else TextMuted) {
                        simController.setSimulatedWallDistance(if (w == 2.0f) null else 2.0f)
                    }
                }
            }
        }

        // Pause Overlay
        if (paused) {
            PauseOverlay(
                onResume = { paused = false },
                onReSync = {
                    paused = false
                    calibrationOverlayHidden = false
                    if (mode == ArMode.LIVE_AR) arController.reSyncOrigin() else simController.reSyncOrigin()
                },
                onOpenHudEditor = {
                    paused = false
                    onOpenHudEditor()
                },
                onOpenSettings = {
                    paused = false
                    onOpenSettings()
                },
                onEndAndScoreboard = {
                    paused = false
                    showScoreboard = true
                },
                onQuitToMenu = {
                    paused = false
                    onExitToMenu()
                }
            )
        }

        // End-of-Match Scoreboard
        if (showScoreboard) {
            val boardStats = if (matchSnap.players.size > 1) {
                matchSnap.players.map { p ->
                    val isLocal = p.playerId == lanEngine.localPlayerId
                    PlayerMatchStats(
                        playerId = p.playerId,
                        callsign = p.displayName,
                        team = p.team,
                        kills = if (isLocal) maxOf(p.kills, combatState.eliminations) else p.kills,
                        deaths = if (isLocal) maxOf(p.deaths, combatState.deaths) else p.deaths,
                        headshots = if (isLocal) headshotsCount else 0,
                        shotsFired = if (isLocal) shotsFired else 0,
                        shotsHit = if (isLocal) shotsHit else 0
                    )
                }
            } else {
                listOf(
                    PlayerMatchStats(
                        playerId = lanEngine.localPlayerId,
                        callsign = settings.playerCallsign,
                        team = Team.RED,
                        kills = combatState.eliminations,
                        deaths = combatState.deaths,
                        headshots = headshotsCount,
                        shotsFired = shotsFired,
                        shotsHit = shotsHit
                    )
                )
            }
            MatchEndScoreboard(
                winnerLabel = matchSnap.winnerLabel ?: "Wave ${droneState.waveNumber} Complete",
                stats = boardStats,
                onPlayAgain = {
                    showScoreboard = false
                    shotsFired = 0; shotsHit = 0; headshotsCount = 0
                    killfeed.clear()
                    combatController.spawn()
                    weaponController.refillAll()
                    droneManager.startWaves()
                    lanEngine.requestRematch()
                },
                onReturnToLobby = {
                    showScoreboard = false
                    onReturnToLobby()
                }
            )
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
        while (x < size.width) { drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f); x += step }
        var y = 0f
        while (y < size.height) { drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f); y += step }
        val wallDist = uiState.simulatedWallDistanceMeters
        if (wallDist != null && wallDist < uiState.simulatedTargetDistanceMeters) {
            val cx = size.width / 2f; val cy = size.height / 2f
            val wallW = size.width * 0.28f; val wallH = size.height * 0.42f
            drawRect(PlasmaRose.copy(alpha = 0.18f), Offset(cx - wallW / 2f, cy - wallH / 2f), androidx.compose.ui.geometry.Size(wallW, wallH))
            drawRect(PlasmaRose, Offset(cx - wallW / 2f, cy - wallH / 2f), androidx.compose.ui.geometry.Size(wallW, wallH), style = Stroke(3f))
        }
    }
}

@Composable
private fun HudPill(label: String, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(VoidBlack.copy(alpha = 0.55f))
            .border(1.dp, accent.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}
