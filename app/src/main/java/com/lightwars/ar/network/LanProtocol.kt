package com.lightwars.ar.network

import com.lightwars.ar.ar.Vec3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Reliable TCP control/gameplay events sent as newline-delimited frames.
 */
sealed class LanEvent {
    data class JoinRequest(val playerId: String, val displayName: String, val udpPort: Int) : LanEvent()
    data class Welcome(val hostId: String, val acceptedPlayerId: String, val config: MatchConfig) : LanEvent()
    data class Leave(val playerId: String) : LanEvent()
    data class SelectTeam(val playerId: String, val team: Team) : LanEvent()
    data class SetReady(val playerId: String, val isReady: Boolean) : LanEvent()
    data class UpdateConfig(val config: MatchConfig) : LanEvent()
    data class StartMatch(val config: MatchConfig, val startedAtEpochMs: Long) : LanEvent()
    data class FireHitReport(val shooterId: String, val targetId: String, val damage: Int, val isHeadshot: Boolean) : LanEvent()
    data class DamageApplied(val shooterId: String, val targetId: String, val damage: Int, val remainingHealth: Int) : LanEvent()
    data class KillEvent(val shooterId: String, val targetId: String, val redScore: Int, val blueScore: Int) : LanEvent()
    data class RespawnEvent(val playerId: String, val health: Int) : LanEvent()
    data class MatchEnded(val winnerLabel: String, val redScore: Int, val blueScore: Int) : LanEvent()
    data class RematchRequest(val requesterId: String) : LanEvent()
    data class LobbySync(val snapshot: MatchSnapshot) : LanEvent()
    data class Ping(val senderId: String, val nonceMs: Long) : LanEvent()
    data class Pong(val senderId: String, val nonceMs: Long) : LanEvent()
    data class PoseResyncRequest(val requesterId: String) : LanEvent()
}

/**
 * Zero-dependency wire codec for:
 * - UDP Discovery beacons (ASCII pipe-delimited)
 * - UDP 25-30 Hz pose/laser tracer packets (compact big-endian binary)
 * - TCP reliable events (newline-delimited escaped pipe frames)
 */
object LanProtocol {
    private const val BEACON_PREFIX = "LW1D"
    private const val POSE_MAGIC = 0x4C575031 // "LWP1"

    // --- Discovery Beacon ---

    fun encodeBeacon(host: DiscoveredHost): ByteArray {
        val parts = listOf(
            BEACON_PREFIX,
            esc(host.hostId),
            esc(host.hostName),
            host.mode.name,
            host.playerCount.toString(),
            host.maxPlayers.toString(),
            host.tcpPort.toString(),
            host.udpPort.toString()
        )
        return parts.joinToString("|").toByteArray(StandardCharsets.UTF_8)
    }

    fun decodeBeacon(payload: ByteArray, senderIp: String, nowMs: Long = System.currentTimeMillis()): DiscoveredHost? {
        return try {
            val text = String(payload, StandardCharsets.UTF_8)
            val p = text.split("|")
            if (p.size < 8 || p[0] != BEACON_PREFIX) return null
            DiscoveredHost(
                hostId = unesc(p[1]),
                hostName = unesc(p[2]),
                hostAddress = senderIp,
                tcpPort = p[6].toInt(),
                udpPort = p[7].toInt(),
                mode = GameMode.entries.firstOrNull { it.name == p[3] } ?: GameMode.TEAM_DEATHMATCH,
                playerCount = p[4].toInt().coerceAtLeast(1),
                maxPlayers = p[5].toInt().coerceAtLeast(1),
                source = DiscoverySource.UDP_BROADCAST,
                lastSeenEpochMs = nowMs
            )
        } catch (_: Throwable) {
            null
        }
    }

    // --- Binary UDP Pose + Laser Tracer Packet (25-30 Hz) ---

    fun encodePose(pose: PlayerPosePacket): ByteArray {
        val idBytes = pose.playerId.toByteArray(StandardCharsets.UTF_8)
        require(idBytes.size <= 64) { "playerId too long for UDP pose packet" }
        val hasTracer = pose.tracer != null
        val size = 4 + 1 + 1 + idBytes.size + 4 * 5 + 4 + 8 + (if (hasTracer) 4 * 6 else 0)
        val buf = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)
        buf.putInt(POSE_MAGIC)
        val flags = (if (pose.isFiring) 1 else 0) or (if (hasTracer) 2 else 0)
        buf.put(flags.toByte())
        buf.put(idBytes.size.toByte())
        buf.put(idBytes)
        buf.putFloat(pose.position.x)
        buf.putFloat(pose.position.y)
        buf.putFloat(pose.position.z)
        buf.putFloat(pose.yawRadians)
        buf.putFloat(pose.pitchRadians)
        buf.putInt(pose.sequence)
        buf.putLong(pose.timestampMs)
        pose.tracer?.let { tr ->
            buf.putFloat(tr.start.x)
            buf.putFloat(tr.start.y)
            buf.putFloat(tr.start.z)
            buf.putFloat(tr.end.x)
            buf.putFloat(tr.end.y)
            buf.putFloat(tr.end.z)
        }
        return buf.array()
    }

    fun decodePose(bytes: ByteArray): PlayerPosePacket? {
        return try {
            if (bytes.size < 38) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (buf.int != POSE_MAGIC) return null
            val flags = buf.get().toInt() and 0xFF
            val isFiring = (flags and 1) != 0
            val hasTracer = (flags and 2) != 0
            val idLen = buf.get().toInt() and 0xFF
            if (idLen == 0 || idLen > 64 || buf.remaining() < idLen + 32) return null
            val idBytes = ByteArray(idLen)
            buf.get(idBytes)
            val playerId = String(idBytes, StandardCharsets.UTF_8)
            val x = buf.float
            val y = buf.float
            val z = buf.float
            val yaw = buf.float
            val pitch = buf.float
            val seq = buf.int
            val ts = buf.long
            val tracer = if (hasTracer && buf.remaining() >= 24) {
                LaserTracer(
                    start = Vec3(buf.float, buf.float, buf.float),
                    end = Vec3(buf.float, buf.float, buf.float)
                )
            } else {
                null
            }
            PlayerPosePacket(
                playerId = playerId,
                position = Vec3(x, y, z),
                yawRadians = yaw,
                pitchRadians = pitch,
                isFiring = isFiring,
                tracer = tracer,
                sequence = seq,
                timestampMs = ts
            )
        } catch (_: Throwable) {
            null
        }
    }

    // --- Reliable TCP Events ---

    fun encodeEvent(event: LanEvent): String = when (event) {
        is LanEvent.JoinRequest ->
            "JOIN|${esc(event.playerId)}|${esc(event.displayName)}|${event.udpPort}"
        is LanEvent.Welcome ->
            "WELCOME|${esc(event.hostId)}|${esc(event.acceptedPlayerId)}|${encodeConfig(event.config)}"
        is LanEvent.Leave ->
            "LEAVE|${esc(event.playerId)}"
        is LanEvent.SelectTeam ->
            "TEAM|${esc(event.playerId)}|${event.team.name}"
        is LanEvent.SetReady ->
            "READY|${esc(event.playerId)}|${if (event.isReady) 1 else 0}"
        is LanEvent.UpdateConfig ->
            "CONFIG|${encodeConfig(event.config)}"
        is LanEvent.StartMatch ->
            "START|${encodeConfig(event.config)}|${event.startedAtEpochMs}"
        is LanEvent.FireHitReport ->
            "HIT|${esc(event.shooterId)}|${esc(event.targetId)}|${event.damage}|${if (event.isHeadshot) 1 else 0}"
        is LanEvent.DamageApplied ->
            "DMG|${esc(event.shooterId)}|${esc(event.targetId)}|${event.damage}|${event.remainingHealth}"
        is LanEvent.KillEvent ->
            "KILL|${esc(event.shooterId)}|${esc(event.targetId)}|${event.redScore}|${event.blueScore}"
        is LanEvent.RespawnEvent ->
            "RESPAWN|${esc(event.playerId)}|${event.health}"
        is LanEvent.MatchEnded ->
            "END|${esc(event.winnerLabel)}|${event.redScore}|${event.blueScore}"
        is LanEvent.RematchRequest ->
            "REMATCH|${esc(event.requesterId)}"
        is LanEvent.Ping ->
            "PING|${esc(event.senderId)}|${event.nonceMs}"
        is LanEvent.Pong ->
            "PONG|${esc(event.senderId)}|${event.nonceMs}"
        is LanEvent.PoseResyncRequest ->
            "PRSYNC|${esc(event.requesterId)}"
        is LanEvent.LobbySync -> encodeLobbySync(event.snapshot)
    }

    fun decodeEvent(line: String): LanEvent? {
        return try {
            val p = line.trim().split("|")
            if (p.isEmpty()) return null
            when (p[0]) {
                "JOIN" -> LanEvent.JoinRequest(unesc(p[1]), unesc(p[2]), p[3].toInt())
                "WELCOME" -> LanEvent.Welcome(unesc(p[1]), unesc(p[2]), decodeConfig(p[3]))
                "LEAVE" -> LanEvent.Leave(unesc(p[1]))
                "TEAM" -> LanEvent.SelectTeam(unesc(p[1]), Team.valueOf(p[2]))
                "READY" -> LanEvent.SetReady(unesc(p[1]), p[2] == "1")
                "CONFIG" -> LanEvent.UpdateConfig(decodeConfig(p[1]))
                "START" -> LanEvent.StartMatch(decodeConfig(p[1]), p[2].toLong())
                "HIT" -> LanEvent.FireHitReport(unesc(p[1]), unesc(p[2]), p[3].toInt(), p[4] == "1")
                "DMG" -> LanEvent.DamageApplied(unesc(p[1]), unesc(p[2]), p[3].toInt(), p[4].toInt())
                "KILL" -> LanEvent.KillEvent(unesc(p[1]), unesc(p[2]), p[3].toInt(), p[4].toInt())
                "RESPAWN" -> LanEvent.RespawnEvent(unesc(p[1]), p[2].toInt())
                "END" -> LanEvent.MatchEnded(unesc(p[1]), p[2].toInt(), p[3].toInt())
                "REMATCH" -> LanEvent.RematchRequest(unesc(p[1]))
                "PING" -> LanEvent.Ping(unesc(p[1]), p[2].toLong())
                "PONG" -> LanEvent.Pong(unesc(p[1]), p[2].toLong())
                "PRSYNC" -> LanEvent.PoseResyncRequest(unesc(p[1]))
                "SYNC" -> decodeLobbySync(p)
                else -> null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun encodeConfig(config: MatchConfig): String =
        "${config.mode.name},${config.durationSeconds},${config.killLimit},${config.maxPlayers}"

    private fun decodeConfig(raw: String): MatchConfig {
        val c = raw.split(",")
        return MatchConfig(
            mode = GameMode.entries.firstOrNull { it.name == c[0] } ?: GameMode.TEAM_DEATHMATCH,
            durationSeconds = c[1].toInt(),
            killLimit = c[2].toInt(),
            maxPlayers = c[3].toInt()
        )
    }

    private fun encodeLobbySync(s: MatchSnapshot): String {
        val playersEncoded = s.players.joinToString(";") { pl ->
            listOf(
                esc(pl.playerId),
                esc(pl.displayName),
                pl.team.name,
                if (pl.isReady) "1" else "0",
                if (pl.isHost) "1" else "0",
                pl.health.toString(),
                if (pl.isAlive) "1" else "0",
                pl.kills.toString(),
                pl.deaths.toString(),
                pl.pingMs.toString()
            ).joinToString(",")
        }
        return listOf(
            "SYNC",
            s.phase.name,
            encodeConfig(s.config),
            s.remainingSeconds.toString(),
            s.redScore.toString(),
            s.blueScore.toString(),
            s.waveNumber.toString(),
            esc(s.winnerLabel.orEmpty()),
            playersEncoded
        ).joinToString("|")
    }

    private fun decodeLobbySync(p: List<String>): LanEvent.LobbySync {
        val phase = MatchPhase.valueOf(p[1])
        val config = decodeConfig(p[2])
        val remaining = p[3].toInt()
        val red = p[4].toInt()
        val blue = p[5].toInt()
        val wave = p[6].toInt()
        val winner = unesc(p[7]).ifEmpty { null }
        val playersRaw = if (p.size > 8 && p[8].isNotEmpty()) p[8].split(";") else emptyList()
        val players = playersRaw.mapNotNull { entry ->
            val f = entry.split(",")
            if (f.size < 10) return@mapNotNull null
            LobbyPlayer(
                playerId = unesc(f[0]),
                displayName = unesc(f[1]),
                team = Team.valueOf(f[2]),
                isReady = f[3] == "1",
                isHost = f[4] == "1",
                health = f[5].toInt(),
                isAlive = f[6] == "1",
                kills = f[7].toInt(),
                deaths = f[8].toInt(),
                pingMs = f[9].toLong()
            )
        }
        return LanEvent.LobbySync(
            MatchSnapshot(
                phase = phase,
                config = config,
                remainingSeconds = remaining,
                redScore = red,
                blueScore = blue,
                waveNumber = wave,
                winnerLabel = winner,
                players = players
            )
        )
    }

    private fun esc(value: String): String =
        value.replace("%", "%25")
            .replace("|", "%7C")
            .replace(";", "%3B")
            .replace(",", "%2C")
            .replace("\n", "")
            .replace("\r", "")

    private fun unesc(value: String): String =
        value.replace("%2C", ",")
            .replace("%3B", ";")
            .replace("%7C", "|")
            .replace("%25", "%")
}
