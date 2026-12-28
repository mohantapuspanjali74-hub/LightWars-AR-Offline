package com.lightwars.ar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.ar.ArSupportStatus
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack

private data class ModuleStatus(
    val name: String,
    val detail: String,
    val ready: Boolean
)

@Composable
fun StarterHomeScreen(
    arStatus: ArSupportStatus,
    settings: GameSettings,
    versionName: String,
    cameraNotice: String? = null,
    onEnterLiveAr: () -> Unit,
    onEnterSimulation: () -> Unit,
    onOpenLobby: () -> Unit
) {
    val modules = listOf(
        ModuleStatus("ar/", "ARSession, marker origin, re-sync, 16-bit depth", true),
        ModuleStatus("network/", "UDP discovery, TCP events, 30Hz poses, MatchMgr", true),
        ModuleStatus("weapons/", "VX-9, M44, K-7 (2.5x ADS), Arc (overheat/vent)", true),
        ModuleStatus("combat/", "Head/Torso hitboxes, shield regen, haptics", true),
        ModuleStatus("ai/", "Escalating strafing target DroneWaveManager", true),
        ModuleStatus("ui/", "Blaster rig, laser VFX, sparks, damage popups", true),
        ModuleStatus("audio/", "Procedural WAV SynthSoundEngine (SoundPool)", true),
        ModuleStatus("settings/", "Local preferences (${settings.playerCallsign})", true)
    )

    val (arLabel, arColor) = when (arStatus) {
        ArSupportStatus.SUPPORTED_INSTALLED -> "ARCore Ready" to SignalGreen
        ArSupportStatus.SUPPORTED_NEEDS_INSTALL -> "ARCore Install Required" to AmberWarn
        ArSupportStatus.UNKNOWN_CHECKING -> "Checking ARCore..." to NeonCyan
        ArSupportStatus.UNSUPPORTED -> "ARCore Unsupported (Use Sim)" to PlasmaRose
        ArSupportStatus.ERROR -> "ARCore Unavailable (Use Sim)" to AmberWarn
    }

    val liveArAvailable = arStatus == ArSupportStatus.SUPPORTED_INSTALLED ||
        arStatus == ArSupportStatus.SUPPORTED_NEEDS_INSTALL

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(20.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Left column: Title, AR status, Launch actions
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(9.dp)
                        .clip(CircleShape)
                        .background(NeonCyan)
                )
                Text(
                    text = "OFFLINE LAN • LANDSCAPE • ZERO INTERNET",
                    color = NeonCyan,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "LIGHTWARS AR",
                color = TextPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            Text(
                text = "v$versionName • Shared marker origin + Offline LAN engine",
                color = TextMuted,
                fontSize = 12.sp
            )

            StatusCard(
                title = "DEVICE AR CAPABILITY",
                value = arLabel,
                accent = arColor,
                subtitle = "Marker: assets/calibration_marker.png (20 cm)"
            )

            if (cameraNotice != null) {
                Text(
                    text = cameraNotice,
                    color = AmberWarn,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            ActionButton(
                label = "MULTIPLAYER / LAN LOBBY",
                accent = AmberWarn,
                filled = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onOpenLobby
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionButton(
                    label = if (liveArAvailable) "ENTER LIVE AR" else "TRY LIVE AR",
                    accent = NeonCyan,
                    filled = false,
                    modifier = Modifier.weight(1f),
                    onClick = onEnterLiveAr
                )
                ActionButton(
                    label = "NO-AR SIM MODE",
                    accent = SignalGreen,
                    filled = false,
                    modifier = Modifier.weight(1f),
                    onClick = onEnterSimulation
                )
            }
        }

        // Right column: Module progress
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "MODULE SCAFFOLD",
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                fontFamily = FontFamily.Monospace
            )
            modules.forEach { module ->
                ModuleRow(module)
            }
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ActionButton(
    label: String,
    accent: Color,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (filled) accent.copy(alpha = 0.22f) else SlateSurface)
            .border(1.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (filled) TextPrimary else accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun StatusCard(
    title: String,
    value: String,
    accent: Color,
    subtitle: String
) {
    Surface(
        color = SlateSurface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                color = TextMuted,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = value,
                color = accent,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun ModuleRow(module: ModuleStatus) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurfaceRaised)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (module.ready) SignalGreen else AmberWarn)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = module.name,
                color = TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = module.detail,
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}
