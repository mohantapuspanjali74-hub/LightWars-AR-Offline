package com.lightwars.ar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.lightwars.ar.weapons.WeaponId
import com.lightwars.ar.weapons.WeaponRuntimeState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class LaserTrailVfx(
    val startNorm: Offset,
    val endNorm: Offset,
    val color: Color,
    val widthPx: Float,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 0.14f
)

data class SparkParticleVfx(
    val xNorm: Float,
    val yNorm: Float,
    val vxNorm: Float,
    val vyNorm: Float,
    val color: Color,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 0.36f
)

data class FloatingDamageVfx(
    val text: String,
    val xNorm: Float,
    val yNorm: Float,
    val color: Color,
    val isCrit: Boolean = false,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 0.85f
)

data class ProjectedTargetVfx(
    val id: String,
    val label: String,
    val xNorm: Float,
    val yNorm: Float,
    val radiusPx: Float,
    val healthFraction: Float,
    val color: Color,
    val isDrone: Boolean,
    val isHitFlashing: Boolean = false,
    val isFiringPulse: Boolean = false,
    val distanceMeters: Float
)

/**
 * Full-screen VFX canvas drawing projected drones/remote players (with team hologram
 * firing pulses), pooled neon laser trails, wall-impact sparks, and floating damage numbers.
 */
@Composable
fun CombatVfxCanvas(
    targets: List<ProjectedTargetVfx>,
    trails: List<LaserTrailVfx>,
    sparks: List<SparkParticleVfx>,
    floatingNumbers: List<FloatingDamageVfx>,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Projected drones & remote player hitboxes/holograms
        targets.forEach { target ->
            val cx = target.xNorm * w
            val cy = target.yNorm * h
            val r = target.radiusPx
            val activeColor = if (target.isHitFlashing) Color.White else target.color

            if (target.isDrone) {
                // Neon floating target drone
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(activeColor.copy(alpha = 0.42f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r * 1.9f
                    ),
                    radius = r * 1.9f,
                    center = Offset(cx, cy)
                )
                // Side thruster wings
                drawLine(activeColor, Offset(cx - r * 1.35f, cy), Offset(cx - r * 0.65f, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(activeColor, Offset(cx + r * 0.65f, cy), Offset(cx + r * 1.35f, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                drawCircle(color = Color(0xFF0B1220), radius = r, center = Offset(cx, cy))
                drawCircle(color = activeColor, radius = r, center = Offset(cx, cy), style = Stroke(width = 4f))
                // Crit eye core near top of drone
                drawCircle(color = Color(0xFFFFF7ED), radius = r * 0.28f, center = Offset(cx, cy - r * 0.25f))
                drawCircle(color = activeColor, radius = r * 0.14f, center = Offset(cx, cy - r * 0.25f))
            } else {
                // Remote player silhouette with faint team hologram pulse when firing
                val alpha = if (target.isFiringPulse) 0.55f else 0.22f
                // Head sphere hitbox visual cue
                drawCircle(
                    color = activeColor.copy(alpha = alpha),
                    radius = r * 0.42f,
                    center = Offset(cx, cy - r * 0.85f)
                )
                drawCircle(
                    color = activeColor.copy(alpha = alpha + 0.2f),
                    radius = r * 0.42f,
                    center = Offset(cx, cy - r * 0.85f),
                    style = Stroke(width = if (target.isFiringPulse) 4f else 2f)
                )
                // Torso capsule cue
                drawRoundRect(
                    color = activeColor.copy(alpha = alpha * 0.85f),
                    topLeft = Offset(cx - r * 0.58f, cy - r * 0.35f),
                    size = Size(r * 1.16f, r * 1.55f),
                    cornerRadius = CornerRadius(r * 0.45f, r * 0.45f)
                )
                if (target.isFiringPulse) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(activeColor.copy(alpha = 0.6f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = r * 2.2f
                        ),
                        radius = r * 2.2f,
                        center = Offset(cx, cy)
                    )
                }
            }

            // Compact overhead HP bar + distance tag
            val barW = (r * 2.0f).coerceAtLeast(44f)
            val barH = 6f
            val barX = cx - barW / 2f
            val barY = cy - r - 18f
            drawRect(Color(0xAA090D16), Offset(barX, barY), Size(barW, barH))
            drawRect(activeColor, Offset(barX, barY), Size(barW * target.healthFraction.coerceIn(0f, 1f), barH))
            val tag = textMeasurer.measure(
                text = "${target.label} %.1fm".format(target.distanceMeters),
                style = TextStyle(color = Color(0xFFE2E8F0), fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            )
            drawText(tag, topLeft = Offset(cx - tag.size.width / 2f, barY - tag.size.height - 2f))
        }

        // Pooled neon laser trails (glow + white core)
        trails.forEach { trail ->
            val lifeAlpha = (1f - (trail.ageSec / trail.lifetimeSec)).coerceIn(0f, 1f)
            val p1 = Offset(trail.startNorm.x * w, trail.startNorm.y * h)
            val p2 = Offset(trail.endNorm.x * w, trail.endNorm.y * h)
            drawLine(
                color = trail.color.copy(alpha = lifeAlpha * 0.55f),
                start = p1,
                end = p2,
                strokeWidth = trail.widthPx * 3.2f * lifeAlpha,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = lifeAlpha),
                start = p1,
                end = p2,
                strokeWidth = (trail.widthPx * 0.9f).coerceAtLeast(1.5f),
                cap = StrokeCap.Round
            )
        }

        // Wall-impact spark burst particles
        sparks.forEach { sp ->
            val lifeAlpha = (1f - (sp.ageSec / sp.lifetimeSec)).coerceIn(0f, 1f)
            val px = sp.xNorm * w
            val py = sp.yNorm * h
            drawCircle(
                color = sp.color.copy(alpha = lifeAlpha),
                radius = 4.5f * lifeAlpha + 1.5f,
                center = Offset(px, py)
            )
            drawLine(
                color = Color.White.copy(alpha = lifeAlpha * 0.8f),
                start = Offset(px, py),
                end = Offset(px - sp.vxNorm * 32f, py - sp.vyNorm * 32f),
                strokeWidth = 2f * lifeAlpha,
                cap = StrokeCap.Round
            )
        }

        // Floating damage numbers
        floatingNumbers.forEach { dmg ->
            val lifeAlpha = (1f - (dmg.ageSec / dmg.lifetimeSec)).coerceIn(0f, 1f)
            val measured = textMeasurer.measure(
                text = dmg.text,
                style = TextStyle(
                    color = dmg.color.copy(alpha = lifeAlpha),
                    fontSize = if (dmg.isCrit) 16.sp else 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            )
            drawText(
                measured,
                topLeft = Offset(
                    dmg.xNorm * w - measured.size.width / 2f,
                    dmg.yNorm * h - measured.size.height / 2f
                )
            )
        }
    }
}

/**
 * Anchored bottom-right procedural sci-fi blaster model with:
 * - Distinct geometry for all 4 weapons
 * - Vertical recoil kick & kickback
 * - Walking/breathing sway
 * - Reload / vent tilt
 * - Dynamic muzzle flash glow
 */
@Composable
fun SciFiBlasterRig(
    weaponState: WeaponRuntimeState,
    swayTimeSec: Float,
    muzzleFlash: Float,
    modifier: Modifier = Modifier
) {
    val accent = Color(weaponState.spec.boltColorHex)
    val swayX = sin(swayTimeSec * 2.1f) * 6f
    val swayY = cos(swayTimeSec * 4.2f) * 4f
    val recoilPx = weaponState.recoilOffset * 28f
    val reloadTiltDeg = when {
        weaponState.isReloading -> sin(weaponState.reloadProgress * PI.toFloat()) * 22f
        weaponState.isVenting -> 12f
        else -> 0f
    }
    val reloadDropY = when {
        weaponState.isReloading -> sin(weaponState.reloadProgress * PI.toFloat()) * 42f
        weaponState.isVenting -> 18f
        else -> 0f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val anchorX = size.width * 0.78f + swayX + recoilPx * 0.35f
        val anchorY = size.height * 0.84f + swayY + recoilPx * 0.85f + reloadDropY

        // Muzzle flash glow when firing
        if (muzzleFlash > 0.04f) {
            val muzzleOffset = when (weaponState.spec.id) {
                WeaponId.PLASMA_SNIPER -> Offset(anchorX - 185f, anchorY - 120f)
                WeaponId.ION_SCATTER -> Offset(anchorX - 125f, anchorY - 96f)
                WeaponId.PULSE_PISTOL -> Offset(anchorX - 96f, anchorY - 82f)
                WeaponId.LIGHT_RIFLE -> Offset(anchorX - 140f, anchorY - 98f)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = muzzleFlash), accent.copy(alpha = muzzleFlash * 0.7f), Color.Transparent),
                    center = muzzleOffset,
                    radius = 78f * muzzleFlash + 18f
                ),
                radius = 78f * muzzleFlash + 18f,
                center = muzzleOffset
            )
        }

        translate(left = anchorX, top = anchorY) {
            rotate(degrees = reloadTiltDeg + weaponState.recoilOffset * 6f, pivot = Offset.Zero) {
                val hullDark = Color(0xFF0F172A)
                val hullMid = Color(0xFF1E293B)
                val glowColor = if (weaponState.isOverheated) Color(0xFFEF4444) else accent

                when (weaponState.spec.id) {
                    WeaponId.LIGHT_RIFLE -> {
                        // VX-9 Pulse Rifle: sleek cyan rail receiver + magazine
                        val body = Path().apply {
                            moveTo(45f, 38f)
                            lineTo(-150f, -84f)
                            lineTo(-132f, -108f)
                            lineTo(65f, -6f)
                            close()
                        }
                        drawPath(body, hullDark)
                        drawPath(body, glowColor.copy(alpha = 0.65f), style = Stroke(width = 2.5f))
                        drawLine(glowColor, Offset(-126f, -82f), Offset(18f, -10f), strokeWidth = 5f, cap = StrokeCap.Round)
                        drawRoundRect(hullMid, Offset(-30f, -38f), Size(42f, 22f), CornerRadius(6f, 6f))
                    }

                    WeaponId.ION_SCATTER -> {
                        // M44 Scatter Blaster: heavy twin-barrel orange plasma shotgun
                        val chassis = Path().apply {
                            moveTo(58f, 44f)
                            lineTo(-132f, -76f)
                            lineTo(-104f, -116f)
                            lineTo(84f, -12f)
                            close()
                        }
                        drawPath(chassis, hullDark)
                        drawPath(chassis, glowColor.copy(alpha = 0.8f), style = Stroke(width = 3f))
                        // Twin glowing barrel rails
                        drawLine(glowColor, Offset(-118f, -84f), Offset(22f, -8f), strokeWidth = 7f, cap = StrokeCap.Round)
                        drawLine(glowColor.copy(alpha = 0.7f), Offset(-106f, -102f), Offset(32f, -26f), strokeWidth = 6f, cap = StrokeCap.Round)
                    }

                    WeaponId.PLASMA_SNIPER -> {
                        // K-7 Rail Sniper: long precision barrel + white-cyan magnetic coils + optic
                        val rail = Path().apply {
                            moveTo(64f, 32f)
                            lineTo(-195f, -108f)
                            lineTo(-182f, -128f)
                            lineTo(78f, -4f)
                            close()
                        }
                        drawPath(rail, hullDark)
                        drawPath(rail, glowColor.copy(alpha = 0.9f), style = Stroke(width = 2.5f))
                        drawLine(glowColor, Offset(-185f, -112f), Offset(26f, -8f), strokeWidth = 4.5f, cap = StrokeCap.Round)
                        // Optic scope housing
                        drawRoundRect(hullMid, Offset(-55f, -64f), Size(68f, 24f), CornerRadius(8f, 8f))
                        drawCircle(glowColor, radius = 6f, center = Offset(-52f, -52f))
                    }

                    WeaponId.PULSE_PISTOL -> {
                        // Arc Plasma Pistol: compact magenta sidearm with glowing heat vents
                        val slide = Path().apply {
                            moveTo(32f, 30f)
                            lineTo(-102f, -66f)
                            lineTo(-82f, -92f)
                            lineTo(48f, -8f)
                            close()
                        }
                        drawPath(slide, hullDark)
                        drawPath(slide, glowColor.copy(alpha = 0.85f), style = Stroke(width = 2.5f))
                        drawLine(glowColor, Offset(-88f, -68f), Offset(8f, -12f), strokeWidth = 5f, cap = StrokeCap.Round)
                        // Heat vent stripes intensify with overheat
                        val ventAlpha = (0.3f + weaponState.heat * 0.7f).coerceIn(0.3f, 1f)
                        drawCircle(glowColor.copy(alpha = ventAlpha), radius = 8f, center = Offset(-36f, -38f))
                    }
                }
            }
        }
    }
}

/**
 * 2.5x digital ADS scope overlay rendered when aiming down sights with K-7 Rail Sniper.
 */
@Composable
fun SniperAdsScopeOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val scopeRadius = size.minDimension * 0.36f
        val ringColor = Color(0xFFE0F7FF)

        drawRect(Color(0x99030712))
        drawCircle(Color.Transparent, radius = scopeRadius, center = Offset(cx, cy))
        drawCircle(ringColor.copy(alpha = 0.85f), radius = scopeRadius, center = Offset(cx, cy), style = Stroke(width = 3f))
        drawLine(ringColor.copy(alpha = 0.65f), Offset(cx - scopeRadius, cy), Offset(cx + scopeRadius, cy), strokeWidth = 1.5f)
        drawLine(ringColor.copy(alpha = 0.65f), Offset(cx, cy - scopeRadius), Offset(cx, cy + scopeRadius), strokeWidth = 1.5f)
        // Mildot tick marks
        for (i in -3..3) {
            if (i == 0) continue
            val tx = cx + i * (scopeRadius * 0.22f)
            drawLine(ringColor, Offset(tx, cy - 8f), Offset(tx, cy + 8f), strokeWidth = 2f)
        }
    }
}
