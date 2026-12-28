package com.lightwars.ar.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ar.CalibrationState
import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class HitMarkerKind {
    NONE,
    HIT_WHITE,
    HEADSHOT_GOLD,
    KILL_RED
}

data class KillfeedEntry(
    val id: Long,
    val text: String,
    val accent: Color,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 4.5f
)

data class RadarBlip(
    val relPos: Vec3,
    val color: Color,
    val isFiring: Boolean = false
)

/**
 * Dynamic center crosshair reacting to spread, recoil, and ADS zoom,
 * plus crisp X-shaped hitmarkers (white hit, gold headshot, red kill).
 */
@Composable
fun DynamicCrosshair(
    color: Color,
    spreadFactor: Float,
    isAds: Boolean,
    hitMarker: HitMarkerKind,
    hitMarkerAlpha: Float,
    depthMeters: Float?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Canvas(modifier = Modifier.size(64.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val gap = if (isAds) 4f else (9f + spreadFactor * 16f).coerceIn(7f, 26f)
            val arm = if (isAds) 10f else 9f
            drawLine(color, Offset(c.x - gap - arm, c.y), Offset(c.x - gap, c.y), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x + gap, c.y), Offset(c.x + gap + arm, c.y), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x, c.y - gap - arm), Offset(c.x, c.y - gap), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawLine(color, Offset(c.x, c.y + gap), Offset(c.x, c.y + gap + arm), strokeWidth = 2.4f, cap = StrokeCap.Round)
            drawCircle(color, radius = 2.2f, center = c)

            if (hitMarker != HitMarkerKind.NONE && hitMarkerAlpha > 0.05f) {
                val hmColor = when (hitMarker) {
                    HitMarkerKind.HIT_WHITE -> Color.White
                    HitMarkerKind.HEADSHOT_GOLD -> AmberWarn
                    HitMarkerKind.KILL_RED -> PlasmaRose
                    HitMarkerKind.NONE -> Color.Transparent
                }.copy(alpha = hitMarkerAlpha.coerceIn(0f, 1f))
                val d1 = 6f
                val d2 = if (hitMarker == HitMarkerKind.KILL_RED) 18f else 14f
                val sw = if (hitMarker == HitMarkerKind.HIT_WHITE) 2.5f else 3.4f
                drawLine(hmColor, Offset(c.x - d2, c.y - d2), Offset(c.x - d1, c.y - d1), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(hmColor, Offset(c.x + d1, c.y - d1), Offset(c.x + d2, c.y - d2), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(hmColor, Offset(c.x - d2, c.y + d2), Offset(c.x - d1, c.y + d1), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(hmColor, Offset(c.x + d1, c.y + d1), Offset(c.x + d2, c.y + d2), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
        if (depthMeters != null) {
            Text(
                text = "%.1fm".format(depthMeters),
                color = color.copy(alpha = 0.85f),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Curved red directional damage indicator arc pointing toward the attacker's world angle,
 * plus pulsing red low-HP edge vignette.
 */
@Composable
fun DamageFeedbackOverlay(
    damageArcAngleDeg: Float?,
    damageArcAlpha: Float,
    lowHpIntensity: Float,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f

        if (lowHpIntensity > 0.02f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, PlasmaRose.copy(alpha = lowHpIntensity * 0.42f)),
                    center = Offset(cx, cy),
                    radius = size.maxDimension * 0.62f
                )
            )
        }

        if (damageArcAngleDeg != null && damageArcAlpha > 0.04f) {
            val radius = size.minDimension * 0.25f
            drawArc(
                color = PlasmaRose.copy(alpha = damageArcAlpha.coerceIn(0f, 0.95f)),
                startAngle = damageArcAngleDeg - 28f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = Offset(cx - radius, cy - radius),
                size = Size(radius * 2f, radius * 2f),
                style = Stroke(width = 8f, cap = StrokeCap.Round)
            )
        }
    }
}

/**
 * Rotating circular AR Motion Radar aligned with player's forward yaw,
 * pinging drones and firing enemies.
 */
@Composable
fun ArMotionRadar(
    playerForward: Vec3,
    blips: List<RadarBlip>,
    opacity: Float,
    rangeMeters: Float = 8f,
    modifier: Modifier = Modifier
) {
    val playerYaw = atan2(-playerForward.x, -playerForward.z)
    Canvas(
        modifier = modifier
            .size(84.dp)
            .alpha(opacity)
            .clip(RoundedCornerShape(42.dp))
            .background(VoidBlack.copy(alpha = 0.72f))
            .border(1.2.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(42.dp))
    ) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f - 6f
        drawCircle(NeonCyan.copy(alpha = 0.22f), radius = r * 0.5f, center = c, style = Stroke(1f))
        drawCircle(NeonCyan.copy(alpha = 0.22f), radius = r, center = c, style = Stroke(1f))
        // Forward FOV cone
        drawLine(NeonCyan.copy(alpha = 0.35f), c, Offset(c.x - r * 0.5f, c.y - r * 0.85f), strokeWidth = 1f)
        drawLine(NeonCyan.copy(alpha = 0.35f), c, Offset(c.x + r * 0.5f, c.y - r * 0.85f), strokeWidth = 1f)
        // Center player arrow
        drawCircle(SignalGreen, radius = 3.5f, center = c)

        val cosY = cos(-playerYaw)
        val sinY = sin(-playerYaw)
        blips.forEach { blip ->
            val rx = blip.relPos.x * cosY + blip.relPos.z * sinY
            val rz = -blip.relPos.x * sinY + blip.relPos.z * cosY
            val nx = (rx / rangeMeters).coerceIn(-0.92f, 0.92f)
            val nz = (rz / rangeMeters).coerceIn(-0.92f, 0.92f)
            val pt = Offset(c.x + nx * r, c.y + nz * r)
            if (blip.isFiring) {
                drawCircle(blip.color.copy(alpha = 0.45f), radius = 7.5f, center = pt)
            }
            drawCircle(blip.color, radius = if (blip.isFiring) 4f else 3f, center = pt)
        }
    }
}

/**
 * Segmented glowing HP (100) + Shield (50) bars.
 */
@Composable
fun SegmentedVitalityBars(
    health: Int,
    maxHealth: Int,
    shield: Float,
    maxShield: Int,
    spawnShieldActive: Boolean,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .alpha(opacity)
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurface.copy(alpha = 0.72f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = "HP $health  SHD ${shield.toInt()}" + if (spawnShieldActive) " • SHIELD" else "",
            color = if (health <= 30) PlasmaRose else TextPrimary,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        // Segmented 10-block HP bar
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val activeHpBlocks = ((health.toFloat() / maxHealth) * 10f).toInt().coerceIn(0, 10)
            repeat(10) { i ->
                val c = when {
                    i >= activeHpBlocks -> Color(0xFF1F2937)
                    health <= 30 -> PlasmaRose
                    else -> SignalGreen
                }
                Box(modifier = Modifier.size(width = 10.dp, height = 5.dp).background(c))
            }
        }
        // Segmented 5-block Energy Shield bar
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val activeShdBlocks = ((shield / maxShield) * 5f).toInt().coerceIn(0, 5)
            repeat(5) { i ->
                Box(
                    modifier = Modifier
                        .size(width = 22.dp, height = 4.dp)
                        .background(if (i < activeShdBlocks) NeonCyan else Color(0xFF1F2937))
                )
            }
        }
    }
}

/**
 * Auto-fading 4-line top-right killfeed.
 */
@Composable
fun KillfeedPanel(
    entries: List<KillfeedEntry>,
    opacity: Float,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.alpha(opacity),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        entries.takeLast(4).forEach { entry ->
            val a = (1f - (entry.ageSec / entry.lifetimeSec)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .alpha(a)
                    .clip(RoundedCornerShape(5.dp))
                    .background(VoidBlack.copy(alpha = 0.72f))
                    .border(1.dp, entry.accent.copy(alpha = 0.45f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(entry.text, color = entry.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/**
 * Sci-fi corner-bracket AR Calibration Overlay guiding players to scan the marker.
 */
@Composable
fun CalibrationOverlay(
    calibrationState: CalibrationState,
    markerDistanceMeters: Float?,
    syncCount: Int,
    lastDriftCm: Int?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (calibrationState == CalibrationState.CALIBRATED) return
    val accent = if (calibrationState == CalibrationState.RE_SYNCING) AmberWarn else NeonCyan

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(190.dp)) {
            val len = 34f
            val w = size.width
            val h = size.height
            val sw = 5f
            drawLine(accent, Offset(0f, 0f), Offset(len, 0f), strokeWidth = sw)
            drawLine(accent, Offset(0f, 0f), Offset(0f, len), strokeWidth = sw)
            drawLine(accent, Offset(w, 0f), Offset(w - len, 0f), strokeWidth = sw)
            drawLine(accent, Offset(w, 0f), Offset(w, len), strokeWidth = sw)
            drawLine(accent, Offset(0f, h), Offset(len, h), strokeWidth = sw)
            drawLine(accent, Offset(0f, h), Offset(0f, h - len), strokeWidth = sw)
            drawLine(accent, Offset(w, h), Offset(w - len, h), strokeWidth = sw)
            drawLine(accent, Offset(w, h), Offset(w, h - len), strokeWidth = sw)
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 220.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(VoidBlack.copy(alpha = 0.80f))
                .border(1.dp, accent.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val distText = markerDistanceMeters?.let { " • %.2fm".format(it) } ?: ""
            Text(
                text = if (calibrationState == CalibrationState.RE_SYNCING) {
                    "RE-SYNC: LOOK AT MARKER$distText"
                } else {
                    "ALIGN FLOOR/WALL MARKER$distText"
                },
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            val driftText = lastDriftCm?.let { "Last drift: ${it}cm • " } ?: ""
            Text(
                text = "${driftText}Sync #$syncCount • Tap to hide",
                color = TextMuted,
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Translucent pause menu overlay inside the arena.
 */
@Composable
fun PauseOverlay(
    onResume: () -> Unit,
    onReSync: () -> Unit,
    onOpenHudEditor: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onEndAndScoreboard: () -> Unit,
    onQuitToMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack.copy(alpha = 0.78f)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(280.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(SlateSurface)
                .border(1.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("PAUSED", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 2.sp)
            MenuActionCard("RESUME", "Back to action", SignalGreen, true, onResume)
            MenuActionCard("RE-SYNC ORIGIN", "Fix AR drift mid-match", AmberWarn, false, onReSync)
            MenuActionCard("CUSTOMIZE HUD", "Drag, resize & presets", NeonCyan, false, onOpenHudEditor)
            MenuActionCard("SETTINGS", "FPS, depth, HUD & audio", NeonCyan, false, onOpenSettings)
            MenuActionCard("END / SCOREBOARD", "Show match summary", PlasmaRose, false, onEndAndScoreboard)
            MenuActionCard("QUIT TO MENU", "Leave current session", TextMuted, false, onQuitToMenu)
        }
    }
}

/**
 * Animated radar sweep widget used in the LAN Server Browser.
 */
@Composable
fun LanScanningRadar(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "lan_radar")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
        label = "sweep"
    )
    Canvas(modifier = modifier.size(64.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f - 4f
        drawCircle(SignalGreen.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(1.5f))
        drawCircle(SignalGreen.copy(alpha = 0.2f), radius = r * 0.55f, center = c, style = Stroke(1f))
        val rad = angle * PI.toFloat() / 180f
        drawLine(SignalGreen, c, Offset(c.x + cos(rad) * r, c.y + sin(rad) * r), strokeWidth = 2.5f)
        drawCircle(SignalGreen, radius = 3.5f, center = c)
    }
}

fun formatMatchTimer(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val m = safe / 60
    val s = safe % 60
    return "%02d:%02d".format(m, s)
}
