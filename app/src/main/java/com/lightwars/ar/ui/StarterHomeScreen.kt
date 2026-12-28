package com.lightwars.ar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
    versionName: String
) {
    val modules = listOf(
        ModuleStatus("ar/", "ARCore 1.52 + SceneView 2.3.5 contracts", true),
        ModuleStatus("network/", "Offline NsdManager + UDP :${settings.lanDiscoveryPort}", true),
        ModuleStatus("weapons/", "Pulse, Rifle, Scatter, Sniper specs", true),
        ModuleStatus("combat/", "HitEvent & PlayerCombatState models", true),
        ModuleStatus("ai/", "Offline drone bot state contracts", true),
        ModuleStatus("ui/", "Jetpack Compose HUD & theme scaffold", true),
        ModuleStatus("audio/", "SoundPool / haptic feedback contracts", true),
        ModuleStatus("settings/", "Local preferences (${settings.playerCallsign})", true)
    )

    val (arLabel, arColor) = when (arStatus) {
        ArSupportStatus.SUPPORTED_INSTALLED -> "ARCore Ready" to SignalGreen
        ArSupportStatus.SUPPORTED_NEEDS_INSTALL -> "ARCore Install Required" to AmberWarn
        ArSupportStatus.UNKNOWN_CHECKING -> "Checking ARCore..." to NeonCyan
        ArSupportStatus.UNSUPPORTED -> "ARCore Unsupported" to PlasmaRose
        ArSupportStatus.ERROR -> "ARCore Check Unavailable" to AmberWarn
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(NeonCyan)
                )
                Text(
                    text = "OFFLINE LAN • ZERO INTERNET",
                    color = NeonCyan,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.6.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "LIGHTWARS AR",
                color = TextPrimary,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 2.sp
            )
            Text(
                text = "Starter build v$versionName • Kotlin + Compose + SceneView",
                color = TextMuted,
                fontSize = 13.sp
            )
        }

        StatusCard(
            title = "DEVICE AR CAPABILITY",
            value = arLabel,
            accent = arColor,
            subtitle = "Target SDK 35 • Min SDK 26 • Compile SDK 36 • 16 KB aligned"
        )

        Text(
            text = "MODULE SCAFFOLD",
            color = TextMuted,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.5.sp,
            fontFamily = FontFamily.Monospace
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            modules.forEach { module ->
                ModuleRow(module)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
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
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, accent.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                color = TextMuted,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = value,
                color = accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                color = TextMuted,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ModuleRow(module: ModuleStatus) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SlateSurfaceRaised)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (module.ready) SignalGreen else AmberWarn)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = module.name,
                color = TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = module.detail,
                color = TextMuted,
                fontSize = 12.sp
            )
        }
    }
}
