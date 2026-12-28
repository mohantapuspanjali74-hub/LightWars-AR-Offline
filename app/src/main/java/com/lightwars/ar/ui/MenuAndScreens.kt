package com.lightwars.ar.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ar.ArSupportStatus
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.settings.GraphicsQuality
import com.lightwars.ar.settings.PreferredTeamColor
import com.lightwars.ar.settings.ScopeMode
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import com.lightwars.ar.weapons.WeaponId
import com.lightwars.ar.weapons.WeaponModelHooks
import com.lightwars.ar.weapons.WeaponRegistry
import com.lightwars.ar.weapons.WeaponRuntimeState
import kotlin.math.roundToInt

/**
 * Animated sci-fi Splash & Permissions screen guiding Camera / Wi-Fi / Nearby Devices setup.
 */
@Composable
fun SplashPermissionsScreen(
    cameraGranted: Boolean,
    wifiReady: Boolean,
    arStatus: ArSupportStatus,
    versionName: String,
    onRequestPermissions: () -> Unit,
    onContinue: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "splash")
    val spin by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(8000, easing = LinearEasing)),
        label = "spin"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(1100), RepeatMode.Reverse),
        label = "pulse"
    )

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Animated sci-fi emblem
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Canvas(modifier = Modifier.size(136.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                rotate(spin, c) {
                    drawCircle(NeonCyan.copy(alpha = pulse * 0.45f), radius = 62f, center = c, style = Stroke(3f))
                    drawLine(NeonCyan, Offset(c.x - 66f, c.y), Offset(c.x - 42f, c.y), strokeWidth = 4f)
                    drawLine(NeonCyan, Offset(c.x + 42f, c.y), Offset(c.x + 66f, c.y), strokeWidth = 4f)
                    drawLine(NeonCyan, Offset(c.x, c.y - 66f), Offset(c.x, c.y - 42f), strokeWidth = 4f)
                    drawLine(NeonCyan, Offset(c.x, c.y + 42f), Offset(c.x, c.y + 66f), strokeWidth = 4f)
                }
                rotate(-spin * 0.6f, c) {
                    drawCircle(PlasmaRose.copy(alpha = 0.85f), radius = 32f, center = c, style = Stroke(3f))
                }
                drawCircle(NeonCyan.copy(alpha = pulse), radius = 9f, center = c)
            }
            Text(
                text = "fps Ar offline",
                color = TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            Text(
                text = "ZERO-INTERNET LAN SHOOTER • v$versionName",
                color = NeonCyan,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
        }

        // Permissions checklist + CTA
        Column(
            modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(SlateSurface)
                .border(1.dp, NeonCyan.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "SYSTEM READINESS",
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                fontFamily = FontFamily.Monospace
            )
            PermissionPill("CAMERA (AR Tracking & Depth)", cameraGranted)
            PermissionPill("WI-FI / NEARBY DEVICES (Offline LAN)", wifiReady)
            PermissionPill(
                "ARCORE ENGINE (${arStatus.name})",
                arStatus == ArSupportStatus.SUPPORTED_INSTALLED
            )
            Spacer(modifier = Modifier.height(6.dp))
            if (!cameraGranted || !wifiReady) {
                MenuActionCard("GRANT PERMISSIONS & ENTER", "Required for Live AR & Hotspot discovery", NeonCyan, true) {
                    onRequestPermissions()
                }
            }
            MenuActionCard(
                title = if (cameraGranted) "LAUNCH MAIN MENU" else "CONTINUE (SIM MODE READY)",
                subtitle = "100% offline • No account or cloud servers",
                accent = SignalGreen,
                highlighted = cameraGranted
            ) {
                onContinue()
            }
        }
    }
}

@Composable
private fun PermissionPill(label: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurfaceRaised)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Text(
            text = if (ok) "OK" else "NEEDED",
            color = if (ok) SignalGreen else AmberWarn,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * Polished 2-column landscape Main Menu with all 6 requested destinations.
 */
@Composable
fun MainMenuScreen(
    arStatus: ArSupportStatus,
    settings: GameSettings,
    versionName: String,
    onHostLan: () -> Unit,
    onJoinLan: () -> Unit,
    onSoloWaves: () -> Unit,
    onOpenArmory: () -> Unit,
    onOpenCalibrateGuide: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val accent = Color(settings.preferredTeamColor.colorHex)
    val arBadge = when (arStatus) {
        ArSupportStatus.SUPPORTED_INSTALLED -> "ARCore Ready" to SignalGreen
        ArSupportStatus.SUPPORTED_NEEDS_INSTALL -> "ARCore Install Needed" to AmberWarn
        else -> "Sim Fallback Ready" to PlasmaRose
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left Hero Column
        Column(
            modifier = Modifier
                .weight(0.95f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(14.dp))
                .background(SlateSurface)
                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "CALLSIGN • ${settings.playerCallsign.uppercase()}",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.4.sp
                )
                Text(
                    text = "fps Ar offline",
                    color = TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    lineHeight = 36.sp,
                    letterSpacing = 1.2.sp
                )
                Text(
                    text = "Local Wi-Fi / Hotspot FPS • Zero Internet • v$versionName",
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(arBadge.second)
                    )
                    Text(arBadge.first, color = arBadge.second, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "${settings.targetFrameRate} FPS • Depth ${if (settings.depthOcclusionEnabled) "ON" else "OFF"} • ${settings.graphicsQuality.label} GFX",
                    color = TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Right 2x3 Action Grid
        Column(
            modifier = Modifier
                .weight(1.25f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    MenuActionCard("HOST LAN MATCH", "Start hotspot/Wi-Fi room", NeonCyan, true, onHostLan)
                }
                Box(Modifier.weight(1f)) {
                    MenuActionCard("JOIN LAN MATCH", "Scan radar or manual IP", SignalGreen, false, onJoinLan)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    MenuActionCard("SOLO DRONE WAVES", "Play offline vs AI drones", AmberWarn, true, onSoloWaves)
                }
                Box(Modifier.weight(1f)) {
                    MenuActionCard("ARMORY / LOADOUT", "Preview 4 sci-fi blasters", PlasmaRose, false, onOpenArmory)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.weight(1f)) {
                    MenuActionCard("HOW TO CALIBRATE", "Marker preview & setup", NeonCyan, false, onOpenCalibrateGuide)
                }
                Box(Modifier.weight(1f)) {
                    MenuActionCard("SETTINGS", "FPS, depth, HUD & audio", TextMuted, false, onOpenSettings)
                }
            }
        }
    }
}

@Composable
fun MenuActionCard(
    title: String,
    subtitle: String,
    accent: Color,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) accent.copy(alpha = 0.16f) else SlateSurface)
            .border(1.dp, accent.copy(alpha = if (highlighted) 0.85f else 0.4f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            color = if (highlighted) TextPrimary else accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            fontFamily = FontFamily.Monospace
        )
        Text(text = subtitle, color = TextMuted, fontSize = 11.sp)
    }
}

/**
 * Interactive Armory / Loadout preview rendering the 4 procedural sci-fi blasters.
 */
@Composable
fun ArmoryScreen(
    defaultWeapon: WeaponId,
    onSelectDefault: (WeaponId) -> Unit,
    onBack: () -> Unit
) {
    var previewId by remember { mutableStateOf(defaultWeapon) }
    val spec = WeaponRegistry.byId(previewId)
    val accent = Color(spec.boltColorHex)
    val transition = rememberInfiniteTransition(label = "armory")
    val sway by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "sway"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader("ARMORY / LOADOUT PREVIEW", "Select your starting sci-fi blaster", onBack)

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left: weapon selector + stats
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WeaponRegistry.all.forEach { w ->
                        CompactPill(w.shortName, Color(w.boltColorHex), w.id == previewId) {
                            previewId = w.id
                        }
                    }
                }
                Text(spec.displayName.uppercase(), color = accent, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    text = "${spec.fireMode.name.replace('_', '-')} • ${if (spec.usesOverheat) "∞ Overheat/Vent" else "${spec.magazineSize} Mag"} • ${spec.pelletCount}×${spec.damage} dmg",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
                StatMeter("DAMAGE", ((spec.damage * spec.pelletCount) / 112f).coerceIn(0f, 1f), accent)
                StatMeter("CRIT / HS", (spec.headshotDamage / 150f).coerceIn(0f, 1f), AmberWarn)
                StatMeter("RANGE", (spec.maxRangeMeters / 90f).coerceIn(0f, 1f), SignalGreen)
                StatMeter("ZOOM", (spec.adsZoomFactor / 3.0f).coerceIn(0f, 1f), NeonCyan)
                Spacer(Modifier.weight(1f))
                MenuActionCard(
                    title = if (defaultWeapon == previewId) "EQUIPPED AS DEFAULT" else "EQUIP AS DEFAULT",
                    subtitle = "Used immediately on arena deploy",
                    accent = if (defaultWeapon == previewId) SignalGreen else accent,
                    highlighted = true
                ) { onSelectDefault(previewId) }
            }

            // Right: Live procedural blaster preview
            val context = LocalContext.current
            val glbOverride = remember(spec.id) { WeaponModelHooks.resolveOverrideAsset(context, spec) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurfaceRaised)
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
            ) {
                SciFiBlasterRig(
                    weaponState = WeaponRuntimeState(spec = spec, ammoInMag = spec.magazineSize),
                    swayTimeSec = sway,
                    muzzleFlash = 0f
                )
                Text(
                    text = if (glbOverride != null) {
                        "3D OVERRIDE • $glbOverride"
                    } else {
                        "PROCEDURAL PBR • ${spec.shortName} • ${WeaponModelHooks.assetPathFor(spec)}"
                    },
                    color = accent,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                )
            }
        }
    }
}

@Composable
private fun StatMeter(label: String, fraction: Float, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = TextMuted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(VoidBlack)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(color)
            )
        }
    }
}

/**
 * How-to-Calibrate guide showing the actual printable calibration marker PNG from assets.
 */
@Composable
fun HowToCalibrateScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val markerBitmap = remember {
        runCatching {
            context.assets.open("calibration_marker.png").use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenHeader("HOW TO CALIBRATE", "Zero-cloud shared origin setup (no internet)", onBack)

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Printable marker preview (also scannable directly from another phone screen!)
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .padding(10.dp),
                contentAlignment = Alignment.Center
            ) {
                if (markerBitmap != null) {
                    Image(
                        bitmap = markerBitmap.asImageBitmap(),
                        contentDescription = "Printable calibration marker",
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text("calibration_marker.png", color = Color.Black, fontSize = 12.sp)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StepCard("1. PLACE MARKER FLAT", "Print calibration_marker.png at 20 cm × 20 cm (or display this screen flat on another phone/tablet) in the center of your play area.", NeonCyan)
                StepCard("2. ALIGN FORWARD ARROW", "Point the bold FORWARD -Z arrow down the center lane of the arena. Every player scans this same marker so all phones share (0, 0, 0).", SignalGreen)
                StepCard("3. RE-SYNC MID-MATCH", "If tracking drifts, tap the top-right RE-SYNC button and glance back at the marker for 1 second—no disconnect needed.", AmberWarn)
            }
        }
    }
}

@Composable
private fun StepCard(title: String, body: String, accent: Color) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SlateSurface)
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text(body, color = TextPrimary, fontSize = 12.sp)
    }
}

/**
 * Full persistent Settings screen (Performance, Controls, Audio & Profile).
 */
@Composable
fun SettingsScreen(
    settings: GameSettings,
    onUpdate: ((GameSettings) -> GameSettings) -> Unit,
    onOpenHudEditor: () -> Unit = {},
    onReset: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ScreenHeader("SETTINGS", "Saved offline via SharedPreferences", onBack) {
            CompactPill("RESET", PlasmaRose, false, onReset)
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Left: Performance + Audio/Profile
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionLabel("PERFORMANCE")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactPill("30 FPS (COOL)", SignalGreen, settings.targetFrameRate == 30) {
                        onUpdate { it.copy(targetFrameRate = 30) }
                    }
                    CompactPill("60 FPS", NeonCyan, settings.targetFrameRate == 60) {
                        onUpdate { it.copy(targetFrameRate = 60) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GraphicsQuality.entries.forEach { q ->
                        CompactPill("GFX: ${q.label.uppercase()}", AmberWarn, settings.graphicsQuality == q) {
                            onUpdate { it.copy(graphicsQuality = q) }
                        }
                    }
                }
                ToggleRow("AR Depth Occlusion", settings.depthOcclusionEnabled) { enabled ->
                    onUpdate { it.copy(depthOcclusionEnabled = enabled) }
                }

                SectionLabel("AUDIO & PROFILE")
                OutlinedTextField(
                    value = settings.playerCallsign,
                    onValueChange = { v -> onUpdate { it.copy(playerCallsign = v.take(16)) } },
                    label = { Text("Player Callsign", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = TextMuted.copy(alpha = 0.4f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                SliderRow("Master Volume", settings.masterVolume, 0f..1f, "${(settings.masterVolume * 100).roundToInt()}%") { v ->
                    onUpdate { it.copy(masterVolume = v) }
                }
                SliderRow("SFX Volume", settings.sfxVolume, 0f..1f, "${(settings.sfxVolume * 100).roundToInt()}%") { v ->
                    onUpdate { it.copy(sfxVolume = v) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PreferredTeamColor.entries.forEach { c ->
                        CompactPill(c.label.uppercase(), Color(c.colorHex), settings.preferredTeamColor == c) {
                            onUpdate { it.copy(preferredTeamColor = c) }
                        }
                    }
                }
            }

            // Right: Controls
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SectionLabel("CONTROLS & HUD")
                MenuActionCard(
                    title = "CUSTOMIZE HUD",
                    subtitle = "Drag, resize, opacity & claw presets",
                    accent = NeonCyan,
                    highlighted = true,
                    onClick = onOpenHudEditor
                )
                Text("Scope Button Mode", color = TextPrimary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScopeMode.entries.forEach { m ->
                        CompactPill("SCOPE: ${m.label.uppercase()}", NeonCyan, settings.scopeMode == m) {
                            onUpdate { it.copy(scopeMode = m) }
                        }
                    }
                }
                SliderRow(
                    "Aim / Gyro Sensitivity",
                    settings.aimSensitivity,
                    0.4f..2.0f,
                    "%.1fx".format(settings.aimSensitivity)
                ) { v -> onUpdate { it.copy(aimSensitivity = v) } }
                SliderRow(
                    "HUD Opacity",
                    settings.hudOpacity,
                    0.35f..1.0f,
                    "${(settings.hudOpacity * 100).roundToInt()}%"
                ) { v -> onUpdate { it.copy(hudOpacity = v) } }
                ToggleRow("Left-Handed HUD Swap", settings.leftHandedHud) { enabled ->
                    onUpdate { it.copy(leftHandedHud = enabled) }
                }
                ToggleRow("Vibration / Haptics", settings.hapticsEnabled) { enabled ->
                    onUpdate { it.copy(hapticsEnabled = enabled) }
                }
            }
        }
    }
}

@Composable
private fun ScreenHeader(
    title: String,
    subtitle: String,
    onBack: () -> Unit,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CompactPill("◀ BACK", TextMuted, false, onBack)
            Column {
                Text(title, color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.4.sp)
                Text(subtitle, color = TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = NeonCyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, fontFamily = FontFamily.Monospace)
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = TextPrimary, fontSize = 12.sp)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = VoidBlack, checkedTrackColor = NeonCyan)
        )
    }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TextPrimary, fontSize = 11.sp)
            Text(valueText, color = NeonCyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
        )
    }
}

@Composable
fun CompactPill(
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accent.copy(alpha = 0.25f) else SlateSurfaceRaised)
            .border(1.dp, accent.copy(alpha = if (active) 0.9f else 0.45f), RoundedCornerShape(7.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) TextPrimary else accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
