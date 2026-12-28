package com.lightwars.ar.network

import com.lightwars.ar.ar.Vec3
import kotlinx.coroutines.flow.Flow

/**
 * Defaults and data contracts for LightWars AR 100% offline LAN multiplayer.
 *
 * Ports:
 * - [DISCOVERY_UDP_PORT]: zero-config UDP broadcast beacons (hotspot + router)
 * - [GAME_TCP_PORT]: host-authoritative reliable TCP events (lobby, hits, kills, scoreboard)
 * - [DEFAULT_UDP_PORT]: 25-30 Hz low-latency player pose & laser tracer sync
 */
object LanDefaults {
    const val SERVICE_TYPE = "_lightwars._tcp."
    const val SERVICE_NAME_PREFIX = "LightWarsArena"
    const val DISCOVERY_UDP_PORT = 47775
    const val GAME_TCP_PORT = 47776
    const val DEFAULT_UDP_PORT = 47777
    const val MAX_PACKET_BYTES = 1200
    const val MAX_PLAYERS = 8
    const val DEFAULT_TICK_RATE_HZ = 30
    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val PEER_TIMEOUT_MS = 8_000L
    const val DEFAULT_MATCH_DURATION_SECONDS = 300
    const val DEFAULT_KILL_LIMIT = 25
    const val RESPAWN_DELAY_MS = 5_000L
}

enum class GameMode(val label: String) {
    TEAM_DEATHMATCH("Team Deathmatch"),
    FREE_FOR_ALL("Free-For-All"),
    SOLO_DRONE_WAVES("Solo Drone Waves")
}

enum class Team(val label: String) {
    NONE("Free"),
    RED("Red"),
    BLUE("Blue")
}

enum class MatchPhase {
    LOBBY,
    IN_PROGRESS,
    MATCH_ENDED
}

data class MatchConfig(
    val mode: GameMode = GameMode.TEAM_DEATHMATCH,
    val durationSeconds: Int = LanDefaults.DEFAULT_MATCH_DURATION_SECONDS,
    val killLimit: Int = LanDefaults.DEFAULT_KILL_LIMIT,
    val maxPlayers: Int = LanDefaults.MAX_PLAYERS
)

data class DiscoveredHost(
    val hostId: String,
    val hostName: String,
    val hostAddress: String,
    val tcpPort: Int,
    val udpPort: Int,
    val mode: GameMode,
    val playerCount: Int,
    val maxPlayers: Int,
    val source: DiscoverySource = DiscoverySource.UDP_BROADCAST,
    val lastSeenEpochMs: Long = System.currentTimeMillis()
)

enum class ConnectionMode(val label: String, val badge: String) {
    AUTO_HYBRID("Auto (Bluetooth + Wi-Fi)", "BT+WiFi"),
    BLUETOOTH_WIFI_DIRECT("Bluetooth / Wi-Fi Direct", "BT+WiFi"),
    LAN_HOTSPOT("Wi-Fi / Hotspot LAN", "LAN")
}

enum class TransportKind(val badge: String) {
    NONE("OFFLINE"),
    LAN_UDP_TCP("LAN"),
    NEARBY_BT_WIFI("BT+WiFi")
}

enum class DiscoverySource(val badge: String) {
    UDP_BROADCAST("LAN"),
    NSD_MDNS("LAN"),
    MANUAL_IP("LAN"),
    NEARBY_BT_WIFI("BT+WiFi")
}

data class LobbyPlayer(
    val playerId: String,
    val displayName: String,
    val team: Team = Team.NONE,
    val isReady: Boolean = false,
    val isHost: Boolean = false,
    val health: Int = 100,
    val maxHealth: Int = 100,
    val isAlive: Boolean = true,
    val kills: Int = 0,
    val deaths: Int = 0,
    val pingMs: Long = 0L,
    val lastHeartbeatMs: Long = System.currentTimeMillis()
)

data class LaserTracer(
    val start: Vec3 = Vec3(),
    val end: Vec3 = Vec3()
)

/**
 * High-frequency (25-30 Hz) unreliable UDP state packet in shared marker coordinate space.
 */
data class PlayerPosePacket(
    val playerId: String,
    val position: Vec3,
    val yawRadians: Float,
    val pitchRadians: Float,
    val isFiring: Boolean,
    val tracer: LaserTracer? = null,
    val sequence: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

data class MatchSnapshot(
    val phase: MatchPhase = MatchPhase.LOBBY,
    val config: MatchConfig = MatchConfig(),
    val remainingSeconds: Int = LanDefaults.DEFAULT_MATCH_DURATION_SECONDS,
    val redScore: Int = 0,
    val blueScore: Int = 0,
    val waveNumber: Int = 1,
    val winnerLabel: String? = null,
    val players: List<LobbyPlayer> = emptyList(),
    val localPlayerId: String = "",
    val isHost: Boolean = false,
    val hostAddress: String? = null,
    val statusMessage: String = "Offline — ready to host, join, or play solo"
)

data class LanPeer(
    val id: String,
    val displayName: String,
    val hostAddress: String,
    val port: Int,
    val lastSeenEpochMs: Long
)

data class LanPacket(
    val senderAddress: String,
    val senderPort: Int,
    val payload: ByteArray,
    val receivedAtMs: Long
)

interface LanTransport {
    val incomingPackets: Flow<LanPacket>
    suspend fun start(listenPort: Int = LanDefaults.DEFAULT_UDP_PORT)
    suspend fun send(hostAddress: String, port: Int, payload: ByteArray)
    fun stop()
}
