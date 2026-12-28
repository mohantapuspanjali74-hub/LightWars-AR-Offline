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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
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
    val lifetimeSec: Float = 0.17f
)

data class SparkParticleVfx(
    val xNorm: Float,
    val yNorm: Float,
    val vxNorm: Float,
    val vyNorm: Float,
    val color: Color,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 0.38f
)

data class CasingParticleVfx(
    val xNorm: Float,
    val yNorm: Float,
    val vxNorm: Float,
    val vyNorm: Float,
    val spinDeg: Float,
    val color: Color,
    val ageSec: Float = 0f,
    val lifetimeSec: Float = 0.55f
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
 * Full-screen VFX canvas drawing projected drones/remote players, thick 3-layer neon-core
 * plasma beams with glow falloff, wall-impact sparks, ejecting energy casings, and damage popups.
 */
@Composable
fun CombatVfxCanvas(
    targets: List<ProjectedTargetVfx>,
    trails: List<LaserTrailVfx>,
    sparks: List<SparkParticleVfx>,
    casings: List<CasingParticleVfx>,
    floatingNumbers: List<FloatingDamageVfx>,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        targets.forEach { target ->
            val cx = target.xNorm * w
            val cy = target.yNorm * h
            val r = target.radiusPx
            val activeColor = if (target.isHitFlashing) Color.White else target.color

            if (target.isDrone) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(activeColor.copy(alpha = 0.44f), Color.Transparent),
                        center = Offset(cx, cy),
                        radius = r * 2.0f
                    ),
                    radius = r * 2.0f,
                    center = Offset(cx, cy)
                )
                drawLine(activeColor, Offset(cx - r * 1.35f, cy), Offset(cx - r * 0.65f, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                drawLine(activeColor, Offset(cx + r * 0.65f, cy), Offset(cx + r * 1.35f, cy), strokeWidth = 5f, cap = StrokeCap.Round)
                drawCircle(color = Color(0xFF0B1220), radius = r, center = Offset(cx, cy))
                drawCircle(color = activeColor, radius = r, center = Offset(cx, cy), style = Stroke(width = 4f))
                drawCircle(color = Color(0xFFFFF7ED), radius = r * 0.28f, center = Offset(cx, cy - r * 0.25f))
                drawCircle(color = activeColor, radius = r * 0.14f, center = Offset(cx, cy - r * 0.25f))
            } else {
                val alpha = if (target.isFiringPulse) 0.58f else 0.24f
                drawCircle(activeColor.copy(alpha = alpha), radius = r * 0.42f, center = Offset(cx, cy - r * 0.85f))
                drawCircle(activeColor.copy(alpha = alpha + 0.2f), radius = r * 0.42f, center = Offset(cx, cy - r * 0.85f), style = Stroke(if (target.isFiringPulse) 4f else 2f))
                drawRoundRect(
                    color = activeColor.copy(alpha = alpha * 0.85f),
                    topLeft = Offset(cx - r * 0.58f, cy - r * 0.35f),
                    size = Size(r * 1.16f, r * 1.55f),
                    cornerRadius = CornerRadius(r * 0.45f, r * 0.45f)
                )
                if (target.isFiringPulse) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(activeColor.copy(alpha = 0.62f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = r * 2.3f
                        ),
                        radius = r * 2.3f,
                        center = Offset(cx, cy)
                    )
                }
            }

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

        // Thicker 3-layer neon-core plasma beams with smooth glow falloff
        trails.forEach { trail ->
            val lifeAlpha = (1f - (trail.ageSec / trail.lifetimeSec)).coerceIn(0f, 1f)
            val p1 = Offset(trail.startNorm.x * w, trail.startNorm.y * h)
            val p2 = Offset(trail.endNorm.x * w, trail.endNorm.y * h)
            drawLine(trail.color.copy(alpha = lifeAlpha * 0.25f), p1, p2, strokeWidth = trail.widthPx * 5.8f * lifeAlpha, cap = StrokeCap.Round)
            drawLine(trail.color.copy(alpha = lifeAlpha * 0.68f), p1, p2, strokeWidth = trail.widthPx * 2.7f * lifeAlpha, cap = StrokeCap.Round)
            drawLine(Color.White.copy(alpha = lifeAlpha), p1, p2, strokeWidth = (trail.widthPx * 1.05f).coerceAtLeast(2f), cap = StrokeCap.Round)
        }

        // Ejecting energy casings / spent plasma cells
        casings.forEach { c ->
            val a = (1f - (c.ageSec / c.lifetimeSec)).coerceIn(0f, 1f)
            val px = c.xNorm * w
            val py = c.yNorm * h
            rotate(degrees = c.spinDeg, pivot = Offset(px, py)) {
                drawRoundRect(
                    color = c.color.copy(alpha = a * 0.9f),
                    topLeft = Offset(px - 6f, py - 2.5f),
                    size = Size(12f, 5f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRect(Color.White.copy(alpha = a * 0.55f), Offset(px - 4f, py - 1f), Size(8f, 2f))
            }
        }

        // Wall-impact sparks
        sparks.forEach { sp ->
            val lifeAlpha = (1f - (sp.ageSec / sp.lifetimeSec)).coerceIn(0f, 1f)
            val px = sp.xNorm * w
            val py = sp.yNorm * h
            drawCircle(sp.color.copy(alpha = lifeAlpha), radius = 4.8f * lifeAlpha + 1.5f, center = Offset(px, py))
            drawLine(Color.White.copy(alpha = lifeAlpha * 0.85f), Offset(px, py), Offset(px - sp.vxNorm * 36f, py - sp.vyNorm * 36f), strokeWidth = 2.2f * lifeAlpha, cap = StrokeCap.Round)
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
            drawText(measured, topLeft = Offset(dmg.xNorm * w - measured.size.width / 2f, dmg.yNorm * h - measured.size.height / 2f))
        }
    }
}

/**
 * Multi-part detailed procedural sci-fi blaster rig featuring:
 * - Brushed gunmetal PBR-style metallic/specular gradients tinted by AR Light Estimation
 * - Picatinny rails, barrel shrouds, glowing energy coils, animated heat vents
 * - Live glowing mini ammo / charge LED strip built directly onto the receiver body
 * - Smooth ADS centering, equip draw-in tilt, reload tilt, recoil kick, and intense muzzle flash flares
 */
@Composable
fun SciFiBlasterRig(
    weaponState: WeaponRuntimeState,
    swayTimeSec: Float,
    muzzleFlash: Float,
    adsProgress: Float = 0f,
    lightIntensity: Float = 0.85f,
    leftHanded: Boolean = false,
    modifier: Modifier = Modifier
) {
    // Hide hip/centered blaster model only when fully zoomed inside K-7 sniper full-screen scope
    if (weaponState.spec.id == WeaponId.PLASMA_SNIPER && adsProgress > 0.72f) return

    val accent = Color(weaponState.spec.boltColorHex)
    val heatRatio = when {
        weaponState.spec.usesOverheat -> weaponState.heat.coerceIn(0f, 1f)
        else -> (weaponState.recoilOffset * 0.75f).coerceIn(0f, 1f)
    }
    val ammoFraction = if (weaponState.spec.usesOverheat) {
        (1f - weaponState.heat).coerceIn(0f, 1f)
    } else if (weaponState.spec.magazineSize > 0) {
        (weaponState.ammoInMag.toFloat() / weaponState.spec.magazineSize.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }

    val lightScale = lightIntensity.coerceIn(0.45f, 1.3f)
    val metalDark = Color(
        red = (0.07f * lightScale).coerceIn(0f, 1f),
        green = (0.09f * lightScale).coerceIn(0f, 1f),
        blue = (0.14f * lightScale).coerceIn(0f, 1f)
    )
    val metalMid = Color(
        red = (0.19f * lightScale).coerceIn(0f, 1f),
        green = (0.24f * lightScale).coerceIn(0f, 1f),
        blue = (0.31f * lightScale).coerceIn(0f, 1f)
    )
    val metalSpec = Color(
        red = (0.48f * lightScale).coerceIn(0f, 1f),
        green = (0.55f * lightScale).coerceIn(0f, 1f),
        blue = (0.64f * lightScale).coerceIn(0f, 1f)
    )
    val metalBrush = Brush.linearGradient(
        colors = listOf(metalSpec, metalMid, metalDark, metalMid),
        start = Offset(-160f, -120f),
        end = Offset(80f, 50f)
    )
    val heatColor = lerp(accent, Color(0xFFFF3B30), heatRatio)

    val swayScale = 1f - adsProgress * 0.7f
    val swayX = sin(swayTimeSec * 2.1f) * 6f * swayScale
    val swayY = cos(swayTimeSec * 4.2f) * 4f * swayScale
    val recoilPx = weaponState.recoilOffset * 28f
    val equipDrop = (1f - weaponState.equipProgress) * 90f
    val reloadTiltDeg = when {
        weaponState.isReloading -> sin(weaponState.reloadProgress * PI.toFloat()) * 22f
        weaponState.isVenting -> 13f
        else -> (1f - weaponState.equipProgress) * -18f
    }
    val reloadDropY = when {
        weaponState.isReloading -> sin(weaponState.reloadProgress * PI.toFloat()) * 42f
        weaponState.isVenting -> 18f
        else -> equipDrop
    }

    val hipAnchorXFrac = if (leftHanded) 0.22f else 0.78f
    val anchorXFrac = hipAnchorXFrac + (0.50f - hipAnchorXFrac) * adsProgress
    val anchorYFrac = 0.84f + (0.81f - 0.84f) * adsProgress
    val mirrorX = if (leftHanded) -1f else 1f

    Canvas(modifier = modifier.fillMaxSize()) {
        val anchorX = size.width * anchorXFrac + swayX + recoilPx * 0.3f * mirrorX
        val anchorY = size.height * anchorYFrac + swayY + recoilPx * 0.82f + reloadDropY

        // Intense layered dynamic muzzle flash flare
        if (muzzleFlash > 0.04f) {
            val muzzleLocal = when (weaponState.spec.id) {
                WeaponId.PLASMA_SNIPER -> Offset(-210f * mirrorX, -130f)
                WeaponId.ION_SCATTER -> Offset(-148f * mirrorX, -104f)
                WeaponId.PULSE_PISTOL -> Offset(-112f * mirrorX, -88f)
                WeaponId.LIGHT_RIFLE -> Offset(-168f * mirrorX, -108f)
            }
            val mc = Offset(anchorX + muzzleLocal.x, anchorY + muzzleLocal.y)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White.copy(alpha = muzzleFlash), accent.copy(alpha = muzzleFlash * 0.8f), Color.Transparent),
                    center = mc,
                    radius = 96f * muzzleFlash + 22f
                ),
                radius = 96f * muzzleFlash + 22f,
                center = mc
            )
            // Horizontal lens flare streak + shock ring
            drawLine(
                color = accent.copy(alpha = muzzleFlash * 0.75f),
                start = Offset(mc.x - 115f * muzzleFlash, mc.y),
                end = Offset(mc.x + 115f * muzzleFlash, mc.y),
                strokeWidth = 3.5f * muzzleFlash,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White.copy(alpha = muzzleFlash * 0.55f),
                radius = 28f + (1f - muzzleFlash) * 42f,
                center = mc,
                style = Stroke(width = 2.5f * muzzleFlash)
            )
        }

        translate(left = anchorX, top = anchorY) {
            scale(scaleX = mirrorX * (1f + adsProgress * 0.08f), scaleY = 1f + adsProgress * 0.08f, pivot = Offset.Zero) {
                rotate(degrees = reloadTiltDeg + weaponState.recoilOffset * 5.5f, pivot = Offset.Zero) {
                    val glowColor = if (weaponState.isOverheated) Color(0xFFEF4444) else accent
                    when (weaponState.spec.id) {
                        WeaponId.LIGHT_RIFLE -> drawVx9PulseRifle(metalBrush, metalDark, metalSpec, glowColor, heatColor, ammoFraction)
                        WeaponId.ION_SCATTER -> drawM44ScatterBlaster(metalBrush, metalDark, metalSpec, glowColor, heatColor, ammoFraction)
                        WeaponId.PLASMA_SNIPER -> drawK7RailSniper(metalBrush, metalDark, metalSpec, glowColor, heatColor, ammoFraction)
                        WeaponId.PULSE_PISTOL -> drawArcPlasmaPistol(metalBrush, metalDark, metalSpec, glowColor, heatColor, ammoFraction)
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawPicatinnyRail(start: Offset, end: Offset, teeth: Int, color: Color) {
    for (i in 0 until teeth) {
        val t = i.toFloat() / teeth.toFloat()
        val x = start.x + (end.x - start.x) * t
        val y = start.y + (end.y - start.y) * t
        drawRect(color = color, topLeft = Offset(x - 3f, y - 6f), size = Size(6f, 5f))
    }
}

private fun DrawScope.drawAmmoStrip(start: Offset, end: Offset, segments: Int, fraction: Float, color: Color) {
    val active = (fraction * segments).toInt().coerceIn(0, segments)
    for (i in 0 until segments) {
        val t = i.toFloat() / segments.toFloat()
        val x = start.x + (end.x - start.x) * t
        val y = start.y + (end.y - start.y) * t
        val c = if (i < active) color else Color(0xFF1F2937)
        drawCircle(c, radius = 3.2f, center = Offset(x, y))
    }
}

private fun DrawScope.drawVx9PulseRifle(
    metalBrush: Brush,
    dark: Color,
    spec: Color,
    glow: Color,
    heatColor: Color,
    ammoFraction: Float
) {
    // Stock & lower grip
    drawPath(Path().apply {
        moveTo(10f, 10f); lineTo(92f, 58f); lineTo(76f, 78f); lineTo(-8f, 28f); close()
    }, dark)
    // Main brushed gunmetal receiver
    val body = Path().apply {
        moveTo(52f, 34f); lineTo(-152f, -86f); lineTo(-132f, -114f); lineTo(72f, -4f); close()
    }
    drawPath(body, metalBrush)
    drawPath(body, spec.copy(alpha = 0.7f), style = Stroke(width = 2.2f))
    // Slotted barrel shroud
    drawLine(dark, Offset(-168f, -106f), Offset(-112f, -72f), strokeWidth = 14f, cap = StrokeCap.Round)
    drawLine(glow, Offset(-162f, -102f), Offset(20f, -10f), strokeWidth = 5f, cap = StrokeCap.Round)
    // Energy coil rings
    listOf(0.25f, 0.50f, 0.72f).forEach { t ->
        val cx = -150f + 160f * t
        val cy = -96f + 84f * t
        drawCircle(heatColor.copy(alpha = 0.9f), radius = 4.5f, center = Offset(cx, cy))
    }
    // Top picatinny rail + holographic sight housing
    drawPicatinnyRail(Offset(-110f, -100f), Offset(22f, -26f), teeth = 8, color = dark)
    drawRoundRect(dark, Offset(-36f, -66f), Size(48f, 24f), CornerRadius(5f, 5f))
    drawRoundRect(glow.copy(alpha = 0.65f), Offset(-36f, -66f), Size(48f, 24f), CornerRadius(5f, 5f), style = Stroke(1.8f))
    // Live ammo LED strip on receiver body
    drawAmmoStrip(Offset(-96f, -54f), Offset(10f, 8f), segments = 6, fraction = ammoFraction, color = glow)
}

private fun DrawScope.drawM44ScatterBlaster(
    metalBrush: Brush,
    dark: Color,
    spec: Color,
    glow: Color,
    heatColor: Color,
    ammoFraction: Float
) {
    val chassis = Path().apply {
        moveTo(64f, 44f); lineTo(-144f, -78f); lineTo(-110f, -124f); lineTo(92f, -10f); close()
    }
    drawPath(chassis, metalBrush)
    drawPath(chassis, spec.copy(alpha = 0.8f), style = Stroke(width = 2.6f))
    // Twin heavy barrel shrouds & orange plasma core
    drawLine(dark, Offset(-152f, -94f), Offset(-68f, -44f), strokeWidth = 20f, cap = StrokeCap.Round)
    drawLine(glow, Offset(-144f, -88f), Offset(24f, -8f), strokeWidth = 7.5f, cap = StrokeCap.Round)
    drawLine(heatColor.copy(alpha = 0.85f), Offset(-128f, -108f), Offset(32f, -26f), strokeWidth = 6f, cap = StrokeCap.Round)
    // Heavy pump heat vents
    drawPicatinnyRail(Offset(-96f, -110f), Offset(22f, -42f), teeth = 6, color = dark)
    drawAmmoStrip(Offset(-82f, -46f), Offset(14f, 12f), segments = 6, fraction = ammoFraction, color = glow)
}

private fun DrawScope.drawK7RailSniper(
    metalBrush: Brush,
    dark: Color,
    spec: Color,
    glow: Color,
    heatColor: Color,
    ammoFraction: Float
) {
    val rail = Path().apply {
        moveTo(72f, 34f); lineTo(-210f, -120f); lineTo(-194f, -144f); lineTo(88f, -2f); close()
    }
    drawPath(rail, metalBrush)
    drawPath(rail, spec.copy(alpha = 0.85f), style = Stroke(width = 2.4f))
    // Twin electromagnetic acceleration rails
    drawLine(glow, Offset(-204f, -128f), Offset(24f, -8f), strokeWidth = 5f, cap = StrokeCap.Round)
    drawLine(glow.copy(alpha = 0.6f), Offset(-196f, -140f), Offset(28f, -24f), strokeWidth = 3f, cap = StrokeCap.Round)
    // Magnetic coils along long barrel
    listOf(0.18f, 0.36f, 0.54f, 0.72f).forEach { t ->
        val cx = -196f + 204f * t
        val cy = -126f + 112f * t
        drawLine(heatColor, Offset(cx - 4f, cy - 10f), Offset(cx + 4f, cy + 10f), strokeWidth = 3.5f, cap = StrokeCap.Round)
    }
    // Elevated long-range digital optic scope
    drawRoundRect(dark, Offset(-68f, -82f), Size(86f, 28f), CornerRadius(9f, 9f))
    drawRoundRect(glow.copy(alpha = 0.85f), Offset(-68f, -82f), Size(86f, 28f), CornerRadius(9f, 9f), style = Stroke(2f))
    drawCircle(glow, radius = 8f, center = Offset(-64f, -68f))
    // 4-cell charge strip
    drawAmmoStrip(Offset(-88f, -50f), Offset(-4f, -2f), segments = 4, fraction = ammoFraction, color = glow)
}

private fun DrawScope.drawArcPlasmaPistol(
    metalBrush: Brush,
    dark: Color,
    spec: Color,
    glow: Color,
    heatColor: Color,
    chargeFraction: Float
) {
    val slide = Path().apply {
        moveTo(34f, 34f); lineTo(-112f, -72f); lineTo(-88f, -100f); lineTo(54f, -8f); close()
    }
    drawPath(slide, metalBrush)
    drawPath(slide, spec.copy(alpha = 0.85f), style = Stroke(width = 2.4f))
    drawLine(glow, Offset(-102f, -76f), Offset(8f, -12f), strokeWidth = 5.5f, cap = StrokeCap.Round)
    drawPicatinnyRail(Offset(-72f, -86f), Offset(8f, -34f), teeth = 5, color = dark)
    // Animated glowing heat vents pulsing with plasma charge
    drawCircle(heatColor.copy(alpha = 0.9f), radius = 8f, center = Offset(-36f, -38f))
    drawCircle(Color.White.copy(alpha = 0.65f), radius = 3.5f, center = Offset(-36f, -38f))
    drawAmmoStrip(Offset(-70f, -44f), Offset(2f, 2f), segments = 5, fraction = chargeFraction, color = heatColor)
}

/**
 * Per-weapon ADS & Scope overlay:
 * - K-7 Rail Sniper (3.0x): full-screen sci-fi sniper scope, illuminated mil-dots, live rangefinder, breath sway, dark vignette
 * - VX-9 Pulse Rifle (1.6x): holographic tactical red-dot reticle that illuminates on target lock
 * - M44 Scatter Blaster (1.25x): tight-choke ADS sight brackets
 * - Arc Plasma Pistol (1.3x): glowing iron/holo sight
 */
@Composable
fun WeaponScopeOverlay(
    weaponId: WeaponId,
    adsProgress: Float,
    targetLocked: Boolean,
    rangeMeters: Float?,
    breathTimeSec: Float,
    modifier: Modifier = Modifier
) {
    if (adsProgress <= 0.08f) return
    val textMeasurer = rememberTextMeasurer()

    Canvas(modifier = modifier.fillMaxSize()) {
        val alpha = adsProgress.coerceIn(0f, 1f)
        val breathX = if (weaponId == WeaponId.PLASMA_SNIPER) sin(breathTimeSec * 1.6f) * 5f else 0f
        val breathY = if (weaponId == WeaponId.PLASMA_SNIPER) cos(breathTimeSec * 0.9f) * 4f else 0f
        val cx = size.width / 2f + breathX
        val cy = size.height / 2f + breathY

        when (weaponId) {
            WeaponId.PLASMA_SNIPER -> {
                val scopeR = size.minDimension * 0.39f
                val ring = Color(0xFFE0F7FF)
                // Dark vignette border outside scope
                drawRect(
                    brush = Brush.radialGradient(
                        0.0f to Color.Transparent,
                        0.55f to Color.Transparent,
                        0.72f to Color(0xEE020617).copy(alpha = alpha),
                        1.0f to Color(0xFF010409).copy(alpha = alpha),
                        center = Offset(cx, cy),
                        radius = size.minDimension * 0.68f
                    )
                )
                drawCircle(ring.copy(alpha = 0.9f * alpha), radius = scopeR, center = Offset(cx, cy), style = Stroke(3.5f))
                drawCircle(Color(0xFF38BDF8).copy(alpha = 0.45f * alpha), radius = scopeR + 10f, center = Offset(cx, cy), style = Stroke(1.5f))
                drawLine(ring.copy(alpha = 0.6f * alpha), Offset(cx - scopeR, cy), Offset(cx + scopeR, cy), strokeWidth = 1.6f)
                drawLine(ring.copy(alpha = 0.6f * alpha), Offset(cx, cy - scopeR), Offset(cx, cy + scopeR), strokeWidth = 1.6f)
                // Illuminated mil-dots
                for (i in -4..4) {
                    if (i == 0) continue
                    val step = i * (scopeR * 0.16f)
                    val dotColor = (if (targetLocked) Color(0xFFF43F5E) else Color(0xFF38BDF8)).copy(alpha = alpha)
                    drawCircle(dotColor, radius = 3f, center = Offset(cx + step, cy))
                    drawCircle(dotColor, radius = 2.5f, center = Offset(cx, cy + step))
                }
                // Live target distance rangefinder
                val rngText = rangeMeters?.let { "RNG %.1fm".format(it) } ?: "RNG ---.-m"
                val label = textMeasurer.measure(
                    text = "3.0× RAIL • $rngText",
                    style = TextStyle(
                        color = (if (targetLocked) Color(0xFFF43F5E) else ring).copy(alpha = alpha),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                )
                drawText(label, topLeft = Offset(cx - label.size.width / 2f, cy + scopeR * 0.42f))
            }

            WeaponId.LIGHT_RIFLE -> {
                // 1.6x holographic tactical red-dot reticle illuminating on target lock
                val frameColor = Color(0xFF38BDF8).copy(alpha = alpha * 0.7f)
                val dotColor = (if (targetLocked) Color(0xFFFF2D55) else Color(0xFF38BDF8)).copy(alpha = alpha)
                val boxSize = 116f
                drawRoundRect(frameColor, Offset(cx - boxSize / 2f, cy - boxSize / 2f), Size(boxSize, boxSize), CornerRadius(14f, 14f), style = Stroke(2.5f))
                drawCircle(dotColor, radius = 22f, center = Offset(cx, cy), style = Stroke(2f))
                drawCircle(dotColor, radius = if (targetLocked) 6f else 4f, center = Offset(cx, cy))
                drawLine(dotColor, Offset(cx - 34f, cy), Offset(cx - 18f, cy), strokeWidth = 2f)
                drawLine(dotColor, Offset(cx + 18f, cy), Offset(cx + 34f, cy), strokeWidth = 2f)
            }

            WeaponId.ION_SCATTER -> {
                // 1.25x tight-choke circular scatter ADS sight
                val chokeColor = (if (targetLocked) Color(0xFFF43F5E) else Color(0xFFFF8C24)).copy(alpha = alpha * 0.9f)
                drawCircle(chokeColor, radius = 44f, center = Offset(cx, cy), style = Stroke(3f))
                drawLine(chokeColor, Offset(cx - 56f, cy - 16f), Offset(cx - 56f, cy + 16f), strokeWidth = 3f)
                drawLine(chokeColor, Offset(cx + 56f, cy - 16f), Offset(cx + 56f, cy + 16f), strokeWidth = 3f)
            }

            WeaponId.PULSE_PISTOL -> {
                // 1.3x glowing iron/holo sight
                val pColor = (if (targetLocked) Color(0xFFFBBF24) else Color(0xFFF43F5E)).copy(alpha = alpha * 0.92f)
                drawLine(pColor, Offset(cx - 34f, cy + 6f), Offset(cx - 12f, cy + 6f), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(pColor, Offset(cx + 12f, cy + 6f), Offset(cx + 34f, cy + 6f), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(pColor, Offset(cx, cy - 8f), Offset(cx, cy + 10f), strokeWidth = 4f, cap = StrokeCap.Round)
                drawCircle(pColor, radius = 3.5f, center = Offset(cx, cy - 12f))
            }
        }
    }
}
