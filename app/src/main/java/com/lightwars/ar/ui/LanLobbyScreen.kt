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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lightwars.ar.network.ConnectionMode
import com.lightwars.ar.network.DiscoveredHost
import com.lightwars.ar.network.DiscoverySource
import com.lightwars.ar.network.GameMode
import com.lightwars.ar.network.HybridLanEngine
import com.lightwars.ar.network.LanDiscoveryManager
import com.lightwars.ar.network.LobbyPlayer
import com.lightwars.ar.network.MatchConfig
import com.lightwars.ar.network.MatchPhase
import com.lightwars.ar.network.NearbyConnectionsEngine
import com.lightwars.ar.network.NetworkRole
import com.lightwars.ar.network.Team
import com.lightwars.ar.network.TransportKind
import com.lightwars.ar.ui.theme.AmberWarn
import com.lightwars.ar.ui.theme.NeonCyan
import com.lightwars.ar.ui.theme.PlasmaRose
import com.lightwars.ar.ui.theme.SignalGreen
import com.lightwars.ar.ui.theme.SlateSurface
import com.lightwars.ar.ui.theme.SlateSurfaceRaised
import com.lightwars.ar.ui.theme.TextMuted
import com.lightwars.ar.ui.theme.TextPrimary
import com.lightwars.ar.ui.theme.VoidBlack
import kotlinx.coroutines.launch

private enum class LobbyTab { HOST, JOIN, SOLO }

enum class LobbyInitialTab { HOST, JOIN, SOLO }

@Composable
fun LanLobbyScreen(
    lanEngine: HybridLanEngine,
    discoveryManager: LanDiscoveryManager,
    nearbyEngine: NearbyConnectionsEngine? = null,
    hasBtWifiPermissions: Boolean = true,
    onRequestBtWifiPermissions: () -> Unit = {},
    defaultPlayerName: String,
    initialTab: LobbyInitialTab = LobbyInitialTab.HOST,
    onBack: () -> Unit,
    onEnterArena: (useSimulation: Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    val role by lanEngine.role.collectAsState()
    val snapshot by lanEngine.matchManager.snapshot.collectAsState()
    val connectionMode by lanEngine.connectionMode.collectAsState()
    val activeTransport by lanEngine.activeTransport.collectAsState()
    val lanHosts by discoveryManager.discoveredHosts.collectAsState()
    val nearbyHosts = if (nearbyEngine != null) {
        nearbyEngine.discoveredEndpoints.collectAsState().value
    } else {
        emptyList()
    }
    val nearbyStatus = if (nearbyEngine != null) {
        nearbyEngine.statusText.collectAsState().value
    } else {
        null
    }
    val connError by lanEngine.connectionError.collectAsState()

    val hosts = remember(lanHosts, nearbyHosts, connectionMode) {
        when (connectionMode) {
            ConnectionMode.AUTO_HYBRID -> nearbyHosts + lanHosts
            ConnectionMode.BLUETOOTH_WIFI_DIRECT -> nearbyHosts
            ConnectionMode.LAN_HOTSPOT -> lanHosts
        }
    }

    var activeTab by remember(initialTab) {
        mutableStateOf(
            when (initialTab) {
                LobbyInitialTab.HOST -> LobbyTab.HOST
                LobbyInitialTab.JOIN -> LobbyTab.JOIN
                LobbyInitialTab.SOLO -> LobbyTab.SOLO
            }
        )
    }
    var playerName by remember { mutableStateOf(defaultPlayerName) }
    var manualIp by remember { mutableStateOf("") }
    var manualNotice by remember { mutableStateOf<String?>(null) }
    var selectedMode by remember { mutableStateOf(GameMode.TEAM_DEATHMATCH) }
    var selectedMinutes by remember { mutableStateOf(5) }
    var selectedKillLimit by remember { mutableStateOf(25) }

    val localIp = remember { LanDiscoveryManager.localIpv4Address() ?: "No Wi-Fi/Hotspot IP" }
    val needsNearbyPerms = connectionMode != ConnectionMode.LAN_HOTSPOT && !hasBtWifiPermissions

    // Automatically manage LAN + Nearby BT/Wi-Fi discovery when switching to Join tab
    DisposableEffect(activeTab, role, connectionMode, hasBtWifiPermissions) {
        val canScanLan = connectionMode != ConnectionMode.BLUETOOTH_WIFI_DIRECT
        val canScanNearby = connectionMode != ConnectionMode.LAN_HOTSPOT && hasBtWifiPermissions
        if (activeTab == LobbyTab.JOIN && role == NetworkRole.IDLE) {
            if (canScanLan) discoveryManager.startListening() else discoveryManager.stopListening()
            if (canScanNearby) nearbyEngine?.startDiscovery() else nearbyEngine?.stopDiscovery()
        } else if (activeTab != LobbyTab.JOIN) {
            discoveryManager.stopListening()
            nearbyEngine?.stopDiscovery()
        }
        onDispose {
            discoveryManager.stopListening()
            nearbyEngine?.stopDiscovery()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LobbyChip("◀ MENU", TextMuted, false) {
                    discoveryManager.stopAll()
                    nearbyEngine?.stopDiscovery()
                    onBack()
                }
                Column {
                    Text(
                        text = "OFFLINE MULTIPLAYER LOBBY",
                        color = TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.4.sp
                    )
                    Text(
                        text = "IP: $localIp • Mode: ${connectionMode.badge} • Zero Internet",
                        color = NeonCyan,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LobbyChip("HOST", NeonCyan, activeTab == LobbyTab.HOST) { activeTab = LobbyTab.HOST }
                LobbyChip("JOIN", SignalGreen, activeTab == LobbyTab.JOIN) { activeTab = LobbyTab.JOIN }
                LobbyChip("SOLO WAVES", AmberWarn, activeTab == LobbyTab.SOLO) { activeTab = LobbyTab.SOLO }
            }
        }

        // Main 2-column landscape body
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left panel: Host config / Discovery / Solo
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, NeonCyan.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = playerName,
                    onValueChange = { playerName = it.take(16) },
                    label = { Text("Callsign", fontSize = 11.sp) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = NeonCyan,
                        unfocusedBorderColor = TextMuted.copy(alpha = 0.4f),
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedLabelColor = NeonCyan,
                        unfocusedLabelColor = TextMuted
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // 3-Mode Offline Connection Selector
                Text("CONNECTION MODE", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ConnectionMode.entries.forEach { mode ->
                        LobbyChip(
                            label = when (mode) {
                                ConnectionMode.AUTO_HYBRID -> "Auto (BT+WiFi)"
                                ConnectionMode.BLUETOOTH_WIFI_DIRECT -> "BT / Wi-Fi Direct"
                                ConnectionMode.LAN_HOTSPOT -> "Hotspot LAN"
                            },
                            accent = when (mode) {
                                ConnectionMode.AUTO_HYBRID -> SignalGreen
                                ConnectionMode.BLUETOOTH_WIFI_DIRECT -> NeonCyan
                                ConnectionMode.LAN_HOTSPOT -> AmberWarn
                            },
                            active = connectionMode == mode
                        ) {
                            lanEngine.setConnectionMode(mode)
                        }
                    }
                }

                if (needsNearbyPerms) {
                    LobbyButton("GRANT BLUETOOTH & WI-FI PERMISSIONS", AmberWarn, filled = true) {
                        onRequestBtWifiPermissions()
                    }
                }
                if (nearbyStatus != null && connectionMode != ConnectionMode.LAN_HOTSPOT) {
                    Text(
                        text = nearbyStatus,
                        color = NeonCyan,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                when (activeTab) {
                    LobbyTab.HOST -> {
                        Text("GAME MODE", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LobbyChip("TDM (Red/Blue)", PlasmaRose, selectedMode == GameMode.TEAM_DEATHMATCH) {
                                selectedMode = GameMode.TEAM_DEATHMATCH
                                if (role == NetworkRole.HOST) {
                                    lanEngine.updateConfig(MatchConfig(selectedMode, selectedMinutes * 60, selectedKillLimit))
                                }
                            }
                            LobbyChip("Free-For-All", NeonCyan, selectedMode == GameMode.FREE_FOR_ALL) {
                                selectedMode = GameMode.FREE_FOR_ALL
                                if (role == NetworkRole.HOST) {
                                    lanEngine.updateConfig(MatchConfig(selectedMode, selectedMinutes * 60, selectedKillLimit))
                                }
                            }
                        }

                        Text("TIMER & KILL LIMIT", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(3, 5, 10).forEach { mins ->
                                LobbyChip("${mins}m", NeonCyan, selectedMinutes == mins) {
                                    selectedMinutes = mins
                                    if (role == NetworkRole.HOST) {
                                        lanEngine.updateConfig(MatchConfig(selectedMode, mins * 60, selectedKillLimit))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            listOf(15, 25, 40).forEach { limit ->
                                LobbyChip("${limit}K", AmberWarn, selectedKillLimit == limit) {
                                    selectedKillLimit = limit
                                    if (role == NetworkRole.HOST) {
                                        lanEngine.updateConfig(MatchConfig(selectedMode, selectedMinutes * 60, limit))
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        if (role != NetworkRole.HOST) {
                            LobbyButton("START HOSTING (${connectionMode.badge})", NeonCyan, filled = true) {
                                scope.launch {
                                    val cfg = MatchConfig(selectedMode, selectedMinutes * 60, selectedKillLimit)
                                    val result = lanEngine.startHost(playerName.ifBlank { "Host" }, cfg)
                                    if (result.isSuccess && connectionMode != ConnectionMode.BLUETOOTH_WIFI_DIRECT) {
                                        discoveryManager.startAdvertising(hostProvider = { lanEngine.buildDiscoveryBeacon() })
                                    }
                                }
                            }
                        } else {
                            LobbyButton("STOP HOSTING", PlasmaRose, filled = false) {
                                discoveryManager.stopAdvertising()
                                lanEngine.stop()
                            }
                        }
                    }

                    LobbyTab.JOIN -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LanScanningRadar()
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("SERVER BROWSER (${connectionMode.badge})", color = SignalGreen, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
                                Text(
                                    text = if (hosts.isEmpty()) "Scanning nearby Bluetooth / Wi-Fi / LAN..." else "${hosts.size} active room(s) found",
                                    color = TextMuted,
                                    fontSize = 11.sp
                                )
                            }
                        }
                        if (hosts.isNotEmpty()) {
                            hosts.forEach { host ->
                                HostRow(host = host) {
                                    if (host.source == DiscoverySource.NEARBY_BT_WIFI) {
                                        lanEngine.joinNearbyHost(
                                            endpointId = host.hostId,
                                            displayName = playerName.ifBlank { "Player" }
                                        )
                                    } else {
                                        scope.launch {
                                            lanEngine.joinHost(
                                                hostIp = host.hostAddress,
                                                displayName = playerName.ifBlank { "Player" },
                                                tcpPort = host.tcpPort,
                                                hostUdpPort = host.udpPort
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (connectionMode != ConnectionMode.BLUETOOTH_WIFI_DIRECT) {
                            Text("MANUAL IP FALLBACK", color = TextMuted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = manualIp,
                                    onValueChange = {
                                        manualIp = it.trim()
                                        manualNotice = null
                                    },
                                    placeholder = { Text("192.168.43.1", fontSize = 12.sp) },
                                    singleLine = true,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = SignalGreen,
                                        unfocusedBorderColor = TextMuted.copy(alpha = 0.4f),
                                        focusedTextColor = TextPrimary,
                                        unfocusedTextColor = TextPrimary
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                LobbyChip("JOIN IP", SignalGreen, true) {
                                    val added = discoveryManager.addManualHost(manualIp)
                                    if (added == null) {
                                        manualNotice = "Enter valid IPv4 (e.g. 192.168.43.1)"
                                    } else {
                                        manualNotice = "Connecting to ${added.hostAddress}..."
                                        scope.launch {
                                            lanEngine.joinHost(
                                                hostIp = added.hostAddress,
                                                displayName = playerName.ifBlank { "Player" },
                                                tcpPort = added.tcpPort,
                                                hostUdpPort = added.udpPort
                                            )
                                        }
                                    }
                                }
                            }
                            if (manualNotice != null) {
                                Text(manualNotice!!, color = AmberWarn, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }

                    LobbyTab.SOLO -> {
                        Text(
                            text = "Single-phone offline mode. Survive escalating drone waves with zero Wi-Fi, Bluetooth, or hotspot required.",
                            color = TextMuted,
                            fontSize = 12.sp
                        )
                        LobbyButton("LAUNCH SOLO DRONE WAVES", AmberWarn, filled = true) {
                            discoveryManager.stopAll()
                            nearbyEngine?.stopAll()
                            lanEngine.startSoloDroneWaves(playerName.ifBlank { "Solo-01" })
                        }
                    }
                }

                if (connError != null) {
                    Text(
                        text = connError!!,
                        color = PlasmaRose,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Right panel: Live Roster, Teams, Connection Badge, Ping & Match Actions
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SlateSurface)
                    .border(1.dp, SignalGreen.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${snapshot.config.mode.label.uppercase()} • ${snapshot.phase.name}",
                        color = SignalGreen,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    val localPing = snapshot.players.find { it.playerId == lanEngine.localPlayerId }?.pingMs ?: 0L
                    val badgeColor = when (activeTransport) {
                        TransportKind.NEARBY_BT_WIFI -> SignalGreen
                        TransportKind.LAN_UDP_TCP -> NeonCyan
                        TransportKind.NONE -> TextMuted
                    }
                    Text(
                        text = "${activeTransport.badge} • ${localPing}ms • ${role.name}",
                        color = badgeColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Text(
                    text = snapshot.statusMessage,
                    color = TextMuted,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    snapshot.players.forEach { player ->
                        PlayerRosterRow(player)
                    }
                }

                // Team / Ready / Start / Arena Controls
                if (role != NetworkRole.IDLE && role != NetworkRole.SOLO) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (snapshot.config.mode == GameMode.TEAM_DEATHMATCH) {
                            LobbyChip("TEAM RED", PlasmaRose, false) { lanEngine.selectTeam(Team.RED) }
                            LobbyChip("TEAM BLUE", NeonCyan, false) { lanEngine.selectTeam(Team.BLUE) }
                        }
                        LobbyChip("TOGGLE READY", SignalGreen, false) { lanEngine.toggleReady() }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (snapshot.phase == MatchPhase.MATCH_ENDED) {
                        LobbyChip("REMATCH", AmberWarn, true) { lanEngine.requestRematch() }
                    } else if (role == NetworkRole.HOST && snapshot.phase == MatchPhase.LOBBY) {
                        LobbyChip("START MATCH", SignalGreen, true) { lanEngine.startMatch() }
                    }
                    LobbyChip("LIVE AR ARENA", NeonCyan, true) { onEnterArena(false) }
                    LobbyChip("SIM ARENA", AmberWarn, false) { onEnterArena(true) }
                }
            }
        }
    }
}

@Composable
private fun HostRow(host: DiscoveredHost, onClick: () -> Unit) {
    val sourceColor = if (host.source == DiscoverySource.NEARBY_BT_WIFI) SignalGreen else NeonCyan
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurfaceRaised)
            .border(1.dp, sourceColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(host.hostName, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = host.source.badge,
                    color = sourceColor,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                "${if (host.source == DiscoverySource.NEARBY_BT_WIFI) "Direct P2P" else host.hostAddress} • ${host.mode.label} • ${host.playerCount}/${host.maxPlayers}",
                color = TextMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
        Text("JOIN", color = sourceColor, fontSize = 11.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
    }
}

@Composable
private fun PlayerRosterRow(player: LobbyPlayer) {
    val teamColor = when (player.team) {
        Team.RED -> PlasmaRose
        Team.BLUE -> NeonCyan
        Team.NONE -> AmberWarn
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SlateSurfaceRaised)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (player.isReady) SignalGreen else TextMuted)
            )
            Text(
                text = player.displayName + if (player.isHost) " [HOST]" else "",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = player.team.label.uppercase(),
                color = teamColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
        Text(
            text = "${player.kills}/${player.deaths} • ${player.pingMs}ms",
            color = TextMuted,
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun LobbyChip(
    label: String,
    accent: Color,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) accent.copy(alpha = 0.25f) else SlateSurfaceRaised)
            .border(1.dp, accent.copy(alpha = if (active) 0.9f else 0.45f), RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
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

@Composable
private fun LobbyButton(
    label: String,
    accent: Color,
    filled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (filled) accent.copy(alpha = 0.22f) else SlateSurfaceRaised)
            .border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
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
