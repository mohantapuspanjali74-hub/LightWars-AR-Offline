package com.lightwars.ar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.settings.HudElementId
import com.lightwars.ar.settings.HudElementPlacement
import com.lightwars.ar.settings.HudLayoutConfig
import com.lightwars.ar.settings.HudPreset
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import com.lightwars.ar.weapons.WeaponRegistry
import com.lightwars.ar.weapons.WeaponRuntimeState
import kotlin.math.roundToInt

/**
 * Centers any HUD composable on its normalized (xNorm, yNorm) coordinate inside the safe-area box
 * and applies its custom scale. Shared between HudLayoutEditorScreen and ArArenaScreen so layouts
 * match pixel-for-pixel.
 */
fun Modifier.placeHudElement(
    placement: HudElementPlacement,
    containerWidthPx: Float,
    containerHeightPx: Float
): Modifier = this
    .layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val cx = (placement.xNorm * containerWidthPx).roundToInt()
        val cy = (placement.yNorm * containerHeightPx).roundToInt()
        layout(placeable.width, placeable.height) {
            placeable.placeRelative(
                x = cx - placeable.width / 2,
                y = cy - placeable.height / 2
            )
        }
    }
    .graphicsLayer(
        scaleX = placement.scale,
        scaleY = placement.scale
    )

/**
 * Full-screen interactive HUD Layout Editor rendered over a live combat preview background.
 * Supports free drag & drop inside the safe area, 60%-160% size slider, 20%-100% opacity slider,
 * visibility toggles for optional widgets, and 4 quick presets.
 */
@Composable
fun HudLayoutEditorScreen(
    initialLayout: HudLayoutConfig,
    initialLeftHanded: Boolean,
    globalHudOpacity: Float,
    onSave: (HudLayoutConfig, Boolean) -> Unit,
    onCancel: () -> Unit
) {
    var draftLayout by remember(initialLayout) { mutableStateOf(initialLayout) }
    var draftLeftHanded by remember(initialLeftHanded) { mutableStateOf(initialLeftHanded) }
    var selectedId by remember { mutableStateOf(HudElementId.FIRE) }
    var panelExpanded by remember { mutableStateOf(true) }

    val selectedPlacement = draftLayout.placementFor(selectedId)
    val density = LocalDensity.current

    val previewBlips = remember {
        listOf(
            RadarBlip(Vec3(2.4f, 0f, -3.5f), AmberWarn, isFiring = false),
            RadarBlip(Vec3(-3.2f, 0f, -2.0f), PlasmaRose, isFiring = true)
        )
    }
    val previewKillfeed = remember {
        listOf(
            KillfeedEntry(1L, "Pilot-01 ▸ DRONE-2 [HS]", AmberWarn),
            KillfeedEntry(2L, "Valkyrie ▸ Raven", SignalGreen)
        )
    }
    val previewWeapon = remember {
        WeaponRuntimeState(spec = WeaponRegistry.VX9_PULSE_RIFLE, ammoInMag = 24)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        // Live arena preview backdrop (grid + center reticle + PBR blaster silhouette)
        HudEditorPreviewBackdrop(
            weaponState = previewWeapon,
            leftHanded = draftLeftHanded
        )

        // Safe-area drag canvas containing every customizable HUD element
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(8.dp)
        ) {
            val safeWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val safeHeightPx = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            // Subtle dashed safe-area frame + center alignment lines
            Canvas(modifier = Modifier.fillMaxSize()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                drawRect(
                    color = NeonCyan.copy(alpha = 0.20f),
                    style = Stroke(width = 2f, pathEffect = dash)
                )
                drawLine(
                    color = NeonCyan.copy(alpha = 0.14f),
                    start = Offset(size.width / 2f, 0f),
                    end = Offset(size.width / 2f, size.height),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
                drawLine(
                    color = NeonCyan.copy(alpha = 0.14f),
                    start = Offset(0f, size.height / 2f),
                    end = Offset(size.width, size.height / 2f),
                    strokeWidth = 1.5f,
                    pathEffect = dash
                )
            }

            // Render every independently draggable/resizable HUD element
            HudElementId.entries.forEach { id ->
                val p = draftLayout.placementFor(id)
                val isSelected = id == selectedId
                val effectiveAlpha = if (p.visible) {
                    (p.opacity * globalHudOpacity).coerceIn(0.20f, 1.0f)
                } else {
                    0.26f
                }

                Box(
                    modifier = Modifier
                        .placeHudElement(p, safeWidthPx, safeHeightPx)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = when {
                                isSelected -> NeonCyan
                                !p.visible -> PlasmaRose.copy(alpha = 0.65f)
                                else -> Color.White.copy(alpha = 0.25f)
                            },
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(2.dp)
                        .pointerInput(id, safeWidthPx, safeHeightPx) {
                            detectTapGestures {
                                selectedId = id
                            }
                        }
                        .pointerInput(id, safeWidthPx, safeHeightPx) {
                            detectDragGestures(
                                onDragStart = { selectedId = id },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val dxNorm = dragAmount.x / safeWidthPx
                                    val dyNorm = dragAmount.y / safeHeightPx
                                    draftLayout = draftLayout.withElement(id) { cur ->
                                        cur.copy(
                                            xNorm = cur.xNorm + dxNorm,
                                            yNorm = cur.yNorm + dyNorm
                                        )
                                    }
                                }
                            )
                        }
                        .alpha(effectiveAlpha)
                ) {
                    EditorHudElementPreview(
                        id = id,
                        visible = p.visible,
                        previewBlips = previewBlips,
                        previewKillfeed = previewKillfeed
                    )
                }
            }

            // Collapsible floating Inspector Dock (centered horizontally so corners stay open for dragging)
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(top = 56.dp)
                    .widthIn(max = 460.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface.copy(alpha = 0.90f))
                    .border(1.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Header row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "HUD EDITOR • ${selectedId.label}",
                            color = NeonCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "X:${(selectedPlacement.xNorm * 100).roundToInt()}%  Y:${(selectedPlacement.yNorm * 100).roundToInt()}%  •  Drag any element",
                            color = TextMuted,
                            fontSize = 9.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CompactPill(
                            label = if (panelExpanded) "HIDE" else "TOOLS",
                            accent = AmberWarn,
                            active = !panelExpanded
                        ) { panelExpanded = !panelExpanded }
                        CompactPill("CANCEL", PlasmaRose, false, onCancel)
                        CompactPill("SAVE", SignalGreen, true) {
                            onSave(draftLayout, draftLeftHanded)
                        }
                    }
                }

                if (panelExpanded) {
                    // Size (60% - 160%) & Opacity (20% - 100%) sliders side-by-side
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EditorCompactSlider(
                            label = "SIZE",
                            value = selectedPlacement.scale,
                            range = HudLayoutConfig.MIN_SCALE..HudLayoutConfig.MAX_SCALE,
                            valueText = "${(selectedPlacement.scale * 100).roundToInt()}%",
                            modifier = Modifier.weight(1f)
                        ) { v ->
                            draftLayout = draftLayout.withElement(selectedId) { it.copy(scale = v) }
                        }
                        EditorCompactSlider(
                            label = "OPACITY",
                            value = selectedPlacement.opacity,
                            range = HudLayoutConfig.MIN_OPACITY..HudLayoutConfig.MAX_OPACITY,
                            valueText = "${(selectedPlacement.opacity * 100).roundToInt()}%",
                            modifier = Modifier.weight(1f)
                        ) { v ->
                            draftLayout = draftLayout.withElement(selectedId) { it.copy(opacity = v) }
                        }
                    }

                    // Visibility toggle row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (selectedId.optional) {
                                "Widget Visibility (${if (selectedPlacement.visible) "Shown" else "Hidden"})"
                            } else {
                                "Core Combat Control (Always Visible)"
                            },
                            color = if (selectedId.optional) TextPrimary else TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (selectedId.optional) {
                            Switch(
                                checked = selectedPlacement.visible,
                                onCheckedChange = { vis ->
                                    draftLayout = draftLayout.withElement(selectedId) { it.copy(visible = vis) }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VoidBlack,
                                    checkedTrackColor = SignalGreen
                                )
                            )
                        } else {
                            Text(
                                text = "LOCKED ON",
                                color = SignalGreen,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }

                    // Quick Presets row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        HudPreset.entries.forEach { preset ->
                            Box(modifier = Modifier.weight(1f)) {
                                CompactPill(
                                    label = when (preset) {
                                        HudPreset.TWO_FINGER_THUMB -> "2-THUMB"
                                        HudPreset.FOUR_FINGER_CLAW -> "4-CLAW"
                                        HudPreset.LEFT_HANDED -> "LEFTY"
                                        HudPreset.DEFAULT -> "RESET"
                                    },
                                    accent = if (preset == HudPreset.DEFAULT) AmberWarn else NeonCyan,
                                    active = preset == HudPreset.LEFT_HANDED && draftLeftHanded
                                ) {
                                    draftLayout = HudLayoutConfig.preset(preset)
                                    draftLeftHanded = (preset == HudPreset.LEFT_HANDED)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudEditorPreviewBackdrop(
    weaponState: WeaponRuntimeState,
    leftHanded: Boolean
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 56f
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
            // Faint mock target drone silhouette in center lane
            val cx = size.width / 2f
            val cy = size.height * 0.34f
            drawCircle(NeonCyan.copy(alpha = 0.22f), radius = 34f, center = Offset(cx, cy), style = Stroke(3f))
            drawCircle(AmberWarn.copy(alpha = 0.30f), radius = 10f, center = Offset(cx, cy))
        }
        SciFiBlasterRig(
            weaponState = weaponState,
            swayTimeSec = 0.4f,
            muzzleFlash = 0f,
            adsProgress = 0f,
            lightIntensity = 0.85f,
            leftHanded = leftHanded,
            modifier = Modifier.alpha(0.55f)
        )
        DynamicCrosshair(
            color = NeonCyan.copy(alpha = 0.5f),
            spreadFactor = 0.25f,
            isAds = false,
            hitMarker = HitMarkerKind.NONE,
            hitMarkerAlpha = 0f,
            depthMeters = 3.2f,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
private fun EditorHudElementPreview(
    id: HudElementId,
    visible: Boolean,
    previewBlips: List<RadarBlip>,
    previewKillfeed: List<KillfeedEntry>
) {
    Box(contentAlignment = Alignment.Center) {
        when (id) {
            HudElementId.FIRE -> Box(
                modifier = Modifier
                    .size(width = 110.dp, height = 52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(PlasmaRose.copy(alpha = 0.30f))
                    .border(2.dp, PlasmaRose, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("FIRE", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
            }

            HudElementId.SCOPE -> PreviewPill("SCOPE", NeonCyan)
            HudElementId.RELOAD -> PreviewPill("RELOAD", AmberWarn)
            HudElementId.SWAP_WEAPON -> PreviewPill("SWAP", NeonCyan)
            HudElementId.RE_SYNC -> PreviewPill("RE-SYNC", AmberWarn)

            HudElementId.MOTION_RADAR -> ArMotionRadar(
                playerForward = Vec3(0f, 0f, -1f),
                blips = previewBlips,
                opacity = 1f
            )

            HudElementId.HP_SHIELD_BAR -> SegmentedVitalityBars(
                health = 85,
                maxHealth = 100,
                shield = 40f,
                maxShield = 50,
                spawnShieldActive = false,
                opacity = 1f
            )

            HudElementId.AMMO_HEAT_PANEL -> Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SlateSurfaceRaised.copy(alpha = 0.85f))
                    .border(1.dp, NeonCyan.copy(alpha = 0.45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "VX-9 • 24/30",
                    color = NeonCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }

            HudElementId.KILLFEED -> KillfeedPanel(entries = previewKillfeed, opacity = 1f)
        }

        if (!visible) {
            Text(
                text = "HIDDEN",
                color = PlasmaRose,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(VoidBlack.copy(alpha = 0.85f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
private fun PreviewPill(label: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(VoidBlack.copy(alpha = 0.65f))
            .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun EditorCompactSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    modifier: Modifier = Modifier,
    onChange: (Float) -> Unit
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = TextPrimary, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            Text(valueText, color = NeonCyan, fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
        )
    }
}
