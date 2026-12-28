package com.lightwars.ar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ar.ARSessionController
import com.lightwars.ar.ar.ArMode
import com.lightwars.ar.ar.ArSessionUiState
import com.lightwars.ar.ar.CalibrationState
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import io.github.sceneview.ar.ARScene
import io.github.sceneview.rememberEngine

@Composable
fun ArArenaScreen(
    mode: ArMode,
    arController: ARSessionController,
    simController: NoArSimulationController,
    onExit: () -> Unit
) {
    val arState by arController.uiState.collectAsState()
    val simState by simController.uiState.collectAsState()
    val uiState = if (mode == ArMode.LIVE_AR) arState else simState

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        if (mode == ArMode.LIVE_AR) {
            LiveArViewport(controller = arController)
        } else {
            SimulationViewport(uiState = simState)
        }

        // Center screen reticle at (0.5, 0.5) matching DepthOcclusionChecker aim ray
        val reticleColor = when {
            uiState.lastOcclusion?.isBlocked == true -> PlasmaRose
            uiState.calibration.state == CalibrationState.CALIBRATED -> NeonCyan
            uiState.calibration.state == CalibrationState.RE_SYNCING -> AmberWarn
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
                .padding(14.dp)
        ) {
            // Top-left telemetry strip
            TelemetryPanel(
                uiState = uiState,
                modifier = Modifier.align(Alignment.TopStart)
            )

            // Top-right one-tap drift re-sync & exit buttons
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.calibration.state == CalibrationState.RE_SYNCING) {
                    HudButton(
                        label = "CANCEL SYNC",
                        accent = AmberWarn,
                        onClick = {
                            if (mode == ArMode.LIVE_AR) arController.cancelReSync()
                            else simController.simulateMarkerScan()
                        }
                    )
                } else {
                    HudButton(
                        label = "RE-SYNC",
                        accent = AmberWarn,
                        onClick = {
                            if (mode == ArMode.LIVE_AR) arController.reSyncOrigin()
                            else simController.reSyncOrigin()
                        }
                    )
                }
                HudButton(
                    label = "MENU",
                    accent = TextMuted,
                    onClick = onExit
                )
            }

            // Bottom-left simulation controls (only visible in No-AR fallback)
            if (mode == ArMode.SIMULATION_NO_AR) {
                SimulationControlBar(
                    uiState = simState,
                    onScanMarker = { simController.simulateMarkerScan() },
                    onSelectWall = { simController.setSimulatedWallDistance(it) },
                    onTurnLeft = { simController.rotateViewBy(-15f) },
                    onTurnRight = { simController.rotateViewBy(15f) },
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            } else {
                StatusBanner(
                    message = uiState.errorMessage ?: uiState.trackingFailureReason ?: uiState.statusMessage,
                    accent = if (uiState.errorMessage != null) PlasmaRose else NeonCyan,
                    modifier = Modifier.align(Alignment.BottomStart)
                )
            }

            // Bottom-right occlusion test trigger
            Column(
                modifier = Modifier.align(Alignment.BottomEnd),
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                uiState.lastOcclusion?.let { result ->
                    val label = if (result.isBlocked) {
                        "BLOCKED @ %.2fm".format(result.wallDistanceMeters ?: 0f)
                    } else {
                        "CLEAR (target %.1fm)".format(result.targetDistanceMeters)
                    }
                    StatusBanner(
                        message = label,
                        accent = if (result.isBlocked) PlasmaRose else SignalGreen
                    )
                }
                HudButton(
                    label = "TEST SHOT (3.5m)",
                    accent = PlasmaRose,
                    filled = true,
                    onClick = {
                        if (mode == ArMode.LIVE_AR) arController.testCenterShotOcclusion(3.5f)
                        else simController.testCenterShotOcclusion()
                    }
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
        sessionConfiguration = { session, config ->
            controller.configureSession(session, config)
        },
        onSessionUpdated = { session, frame ->
            controller.onFrameUpdated(session, frame)
        },
        onTrackingFailureChanged = { reason ->
            controller.onTrackingFailureChanged(reason)
        },
        onSessionFailed = { exception ->
            controller.onSessionFailed(exception)
        }
    )
}

@Composable
private fun SimulationViewport(uiState: ArSessionUiState) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        // Subtle tactical grid simulating an arena view for non-ARCore testing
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

        // Simulated target drone at 3.5m
        drawCircle(
            color = SignalGreen.copy(alpha = 0.25f),
            radius = 52f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = SignalGreen,
            radius = 30f,
            center = Offset(cx, cy),
            style = Stroke(width = 3f)
        )

        // Draw translucent cover barrier if simulated wall is closer than target
        val wallDist = uiState.simulatedWallDistanceMeters
        if (wallDist != null && wallDist < uiState.simulatedTargetDistanceMeters) {
            val wallW = size.width * 0.28f
            val wallH = size.height * 0.42f
            drawRect(
                color = PlasmaRose.copy(alpha = 0.22f),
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Canvas(modifier = Modifier.size(44.dp)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(color, radius = 14f, center = c, style = Stroke(width = 2.5f))
            drawLine(color, Offset(c.x - 22f, c.y), Offset(c.x - 9f, c.y), strokeWidth = 2.5f)
            drawLine(color, Offset(c.x + 9f, c.y), Offset(c.x + 22f, c.y), strokeWidth = 2.5f)
            drawLine(color, Offset(c.x, c.y - 22f), Offset(c.x, c.y - 9f), strokeWidth = 2.5f)
            drawLine(color, Offset(c.x, c.y + 9f), Offset(c.x, c.y + 22f), strokeWidth = 2.5f)
            drawCircle(color, radius = 2.5f, center = c)
        }
        val depthLabel = if (depthMeters != null) "%.2fm".format(depthMeters) else "--"
        Text(
            text = depthLabel,
            color = color,
            fontSize = 11.sp,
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
            .clip(RoundedCornerShape(10.dp))
            .background(SlateSurface.copy(alpha = 0.86f))
            .border(1.dp, calColor.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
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
                text = "${uiState.mode.name} • ${uiState.calibration.state.name}",
                color = calColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = "POS (%.2f, %.2f, %.2f) • DEPTH: %s".format(
                pos.x,
                pos.y,
                pos.z,
                uiState.depthModeLabel
            ),
            color = TextPrimary,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = "SYNC #${uiState.calibration.syncCount} • ${uiState.statusMessage}",
            color = TextMuted,
            fontSize = 10.sp,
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
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            HudButton(label = "SCAN MARKER", accent = SignalGreen, onClick = onScanMarker)
            HudButton(label = "◀", accent = NeonCyan, onClick = onTurnLeft)
            HudButton(label = "▶", accent = NeonCyan, onClick = onTurnRight)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val activeWall = uiState.simulatedWallDistanceMeters
            HudButton(
                label = "NO WALL",
                accent = if (activeWall == null) NeonCyan else TextMuted,
                filled = activeWall == null,
                onClick = { onSelectWall(null) }
            )
            HudButton(
                label = "WALL 2.0m",
                accent = if (activeWall == 2.0f) PlasmaRose else TextMuted,
                filled = activeWall == 2.0f,
                onClick = { onSelectWall(2.0f) }
            )
            HudButton(
                label = "WALL 4.5m",
                accent = if (activeWall == 4.5f) SignalGreen else TextMuted,
                filled = activeWall == 4.5f,
                onClick = { onSelectWall(4.5f) }
            )
        }
    }
}

@Composable
private fun StatusBanner(
    message: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurfaceRaised.copy(alpha = 0.9f))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = message,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun HudButton(
    label: String,
    accent: Color,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val bg = if (filled) accent.copy(alpha = 0.25f) else SlateSurface.copy(alpha = 0.85f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (filled) TextPrimary else accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
