package com.lightwars.ar.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VoidBlack = Color(0xFF090D16)
val SlateSurface = Color(0xFF111827)
val SlateSurfaceRaised = Color(0xFF1B2436)
val NeonCyan = Color(0xFF38BDF8)
val PlasmaRose = Color(0xFFF43F5E)
val SignalGreen = Color(0xFF34D399)
val AmberWarn = Color(0xFFFBBF24)
val TextPrimary = Color(0xFFF1F5F9)
val TextMuted = Color(0xFF94A3B8)

private val LightWarsColorScheme = darkColorScheme(
    primary = NeonCyan,
    secondary = PlasmaRose,
    tertiary = SignalGreen,
    background = VoidBlack,
    surface = SlateSurface,
    surfaceVariant = SlateSurfaceRaised,
    onPrimary = VoidBlack,
    onSecondary = TextPrimary,
    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextMuted
)

@Composable
fun LightWarsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightWarsColorScheme,
        content = content
    )
}
