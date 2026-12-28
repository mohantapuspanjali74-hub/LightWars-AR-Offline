package com.lightwars.ar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.network.Team
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import kotlin.math.roundToInt

data class PlayerMatchStats(
    val playerId: String,
    val callsign: String,
    val team: Team,
    val kills: Int,
    val deaths: Int,
    val headshots: Int,
    val shotsFired: Int,
    val shotsHit: Int
) {
    fun accuracyPercent(): Int {
        if (shotsFired <= 0) return 0
        return ((shotsHit.toFloat() / shotsFired.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }
}

/**
 * Selects match MVP by highest kills, breaking ties by headshots then fewest deaths.
 */
fun computeMvpPlayerId(stats: List<PlayerMatchStats>): String? {
    return stats.maxWithOrNull(
        compareBy<PlayerMatchStats> { it.kills }
            .thenBy { it.headshots }
            .thenByDescending { -it.deaths }
    )?.playerId
}

@Composable
fun MatchEndScoreboard(
    winnerLabel: String,
    stats: List<PlayerMatchStats>,
    onPlayAgain: () -> Unit,
    onReturnToLobby: () -> Unit
) {
    val mvpId = computeMvpPlayerId(stats)
    val sorted = stats.sortedByDescending { it.kills }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack.copy(alpha = 0.90f))
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(16.dp))
                .background(SlateSurface)
                .border(1.5.dp, AmberWarn.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "MATCH COMPLETE",
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 2.sp
                )
                Text(
                    text = winnerLabel.uppercase(),
                    color = AmberWarn,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.6.sp
                )
            }

            // Table Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("PLAYER", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(2.2f))
                Text("K", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                Text("D", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                Text("HS", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                Text("ACC%", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.9f))
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sorted.forEach { row ->
                    val isMvp = row.playerId == mvpId
                    val teamColor = when (row.team) {
                        Team.RED -> PlasmaRose
                        Team.BLUE -> NeonCyan
                        Team.NONE -> SignalGreen
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isMvp) AmberWarn.copy(alpha = 0.14f) else SlateSurfaceRaised)
                            .border(
                                width = 1.dp,
                                color = if (isMvp) AmberWarn.copy(alpha = 0.7f) else teamColor.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(modifier = Modifier.weight(2.2f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.callsign, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            if (isMvp) {
                                Text("MVP", color = VoidBlack, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace, modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(AmberWarn).padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                        }
                        Text("${row.kills}", color = SignalGreen, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                        Text("${row.deaths}", color = PlasmaRose, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                        Text("${row.headshots}", color = AmberWarn, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.7f))
                        Text("${row.accuracyPercent()}%", color = NeonCyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(0.9f))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SignalGreen.copy(alpha = 0.25f))
                        .border(1.5.dp, SignalGreen, RoundedCornerShape(10.dp))
                        .clickable(onClick = onPlayAgain)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("PLAY AGAIN", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, fontFamily = FontFamily.Monospace)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SlateSurfaceRaised)
                        .border(1.dp, NeonCyan.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onReturnToLobby)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("RETURN TO LOBBY", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}
