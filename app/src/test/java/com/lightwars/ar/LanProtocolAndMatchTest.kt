package com.lightwars.ar

import com.lightwars.ar.ar.Vec3
import com.lightwars.ar.network.ConnectionMode
import com.lightwars.ar.network.DiscoveredHost
import com.lightwars.ar.network.GameMode
import com.lightwars.ar.network.HybridLanEngine
import com.lightwars.ar.network.LanDiscoveryManager
import com.lightwars.ar.network.LanEvent
import com.lightwars.ar.network.LanProtocol
import com.lightwars.ar.network.LaserTracer
import com.lightwars.ar.network.LobbyPlayer
import com.lightwars.ar.network.MatchConfig
import com.lightwars.ar.network.MatchManager
import com.lightwars.ar.network.MatchPhase
import com.lightwars.ar.network.MatchSnapshot
import com.lightwars.ar.network.PlayerPosePacket
import com.lightwars.ar.network.PoseSynchronizer
import com.lightwars.ar.network.Team
import com.lightwars.ar.network.TransportKind
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanProtocolAndMatchTest {
    private val eps = 1e-4f

    @Test
    fun beaconCodec_roundTripsSpecialChars() {
        val host = DiscoveredHost(
            hostId = "h1",
            hostName = "Alex|Room,A;1",
            hostAddress = "192.168.43.1",
            tcpPort = 47776,
            udpPort = 47777,
            mode = GameMode.TEAM_DEATHMATCH,
            playerCount = 3,
            maxPlayers = 8
        )
        val decoded = LanProtocol.decodeBeacon(LanProtocol.encodeBeacon(host), "192.168.43.1", nowMs = 999L)
        assertNotNull(decoded)
        assertEquals(host.hostId, decoded!!.hostId)
        assertEquals(host.hostName, decoded.hostName)
        assertEquals(host.mode, decoded.mode)
        assertEquals(host.playerCount, decoded.playerCount)
        assertEquals(host.tcpPort, decoded.tcpPort)
        assertEquals(host.udpPort, decoded.udpPort)
    }

    @Test
    fun poseBinaryCodec_roundTripsWithAndWithoutTracer() {
        val withTracer = PlayerPosePacket(
            playerId = "p-alpha",
            position = Vec3(1.2f, 1.6f, -3.4f),
            yawRadians = 0.75f,
            pitchRadians = -0.15f,
            isFiring = true,
            tracer = LaserTracer(Vec3(1.2f, 1.5f, -3.4f), Vec3(4.0f, 1.4f, -9.0f)),
            sequence = 42,
            timestampMs = 123456L
        )
        val d1 = LanProtocol.decodePose(LanProtocol.encodePose(withTracer))
        assertNotNull(d1)
        assertEquals("p-alpha", d1!!.playerId)
        assertEquals(1.2f, d1.position.x, eps)
        assertEquals(true, d1.isFiring)
        assertEquals(42, d1.sequence)
        assertNotNull(d1.tracer)
        assertEquals(-9.0f, d1.tracer!!.end.z, eps)

        val noTracer = withTracer.copy(isFiring = false, tracer = null, sequence = 43)
        val d2 = LanProtocol.decodePose(LanProtocol.encodePose(noTracer))
        assertNotNull(d2)
        assertFalse(d2!!.isFiring)
        assertEquals(null, d2.tracer)
    }

    @Test
    fun lobbySyncCodec_preservesPlayersTeamsAndScores() {
        val snap = MatchSnapshot(
            phase = MatchPhase.IN_PROGRESS,
            config = MatchConfig(GameMode.TEAM_DEATHMATCH, 300, 25, 8),
            remainingSeconds = 215,
            redScore = 7,
            blueScore = 5,
            waveNumber = 1,
            winnerLabel = null,
            players = listOf(
                LobbyPlayer("p1", "Host|One", Team.RED, true, true, 80, 100, true, 7, 2, 12),
                LobbyPlayer("p2", "Guest,Two", Team.BLUE, true, false, 100, 100, true, 5, 7, 19)
            )
        )
        val decoded = LanProtocol.decodeEvent(LanProtocol.encodeEvent(LanEvent.LobbySync(snap))) as? LanEvent.LobbySync
        assertNotNull(decoded)
        assertEquals(MatchPhase.IN_PROGRESS, decoded!!.snapshot.phase)
        assertEquals(7, decoded.snapshot.redScore)
        assertEquals(5, decoded.snapshot.blueScore)
        assertEquals(2, decoded.snapshot.players.size)
        assertEquals("Host|One", decoded.snapshot.players[0].displayName)
        assertEquals("Guest,Two", decoded.snapshot.players[1].displayName)
        assertEquals(19L, decoded.snapshot.players[1].pingMs)
    }

    @Test
    fun ipv4Validator_acceptsValidAndRejectsInvalid() {
        assertTrue(LanDiscoveryManager.isValidIpv4("192.168.43.1"))
        assertTrue(LanDiscoveryManager.isValidIpv4("10.0.0.5"))
        assertFalse(LanDiscoveryManager.isValidIpv4("192.168.43.256"))
        assertFalse(LanDiscoveryManager.isValidIpv4("not-an-ip"))
        assertFalse(LanDiscoveryManager.isValidIpv4("192.168.01.1"))
    }

    @Test
    fun matchManager_enforcesFriendlyFireWinConditionAndRematch() {
        val mgr = MatchManager("h1", "Host")
        mgr.beginHosting("Host", "127.0.0.1", MatchConfig(GameMode.TEAM_DEATHMATCH, 300, killLimit = 2))
        mgr.joinOrUpdatePlayer("c1", "BlueOne")
        mgr.joinOrUpdatePlayer("c2", "RedTwo")
        mgr.startMatch()

        // Same team (Red -> Red) blocked
        assertFalse(mgr.processHitReport("h1", "c2", 100, isHeadshot = false))
        assertEquals(0, mgr.snapshot.value.redScore)

        // Enemy hit (Red -> Blue) kills and awards Red point
        assertTrue(mgr.processHitReport("h1", "c1", 100, isHeadshot = false))
        assertEquals(1, mgr.snapshot.value.redScore)
        assertFalse(mgr.snapshot.value.players.find { it.playerId == "c1" }!!.isAlive)

        // Rematch resets scores and revives players
        mgr.requestRematch()
        assertEquals(MatchPhase.LOBBY, mgr.snapshot.value.phase)
        assertEquals(0, mgr.snapshot.value.redScore)
        assertTrue(mgr.snapshot.value.players.all { it.isAlive })

        // Timeout cleanup evicts stale client
        mgr.updatePlayerPing("c1", 15L)
        val evicted = mgr.evictTimedOutPeers(nowMs = System.currentTimeMillis() + 20_000L, timeoutMs = 8_000L)
        assertTrue(evicted.contains("c1"))
        mgr.release()
    }

    @Test
    fun matchManager_soloDroneWavesAdvancesWaveEvery5Kills() {
        val mgr = MatchManager("solo", "Pilot")
        mgr.startSoloDroneWaves("Pilot", killLimit = 10)
        repeat(5) { idx ->
            assertTrue(mgr.processHitReport("solo", "drone-$idx", 100, false))
        }
        assertEquals(2, mgr.snapshot.value.waveNumber)
        assertEquals(5, mgr.snapshot.value.redScore)
        mgr.release()
    }

    @Test
    fun hybridLanEngine_loopbackTcpAndUdpSyncWorks() = runBlocking {
        val host = HybridLanEngine(localPlayerId = "host-1", localPlayerNameInitial = "Host")
        val client = HybridLanEngine(localPlayerId = "client-1", localPlayerNameInitial = "Client")
        try {
            val hostTcp = host.startHost(
                displayName = "Host",
                config = MatchConfig(GameMode.FREE_FOR_ALL, 300, killLimit = 2),
                tcpPort = 0,
                udpPort = 0
            ).getOrThrow()
            val hostUdp = host.boundUdpPort()

            val joined = client.joinHost(
                hostIp = "127.0.0.1",
                displayName = "Client",
                tcpPort = hostTcp,
                hostUdpPort = hostUdp,
                localUdpPort = 0
            )
            assertTrue(joined.isSuccess)

            // Wait briefly for JOIN + LobbySync over loopback TCP
            repeat(30) {
                if (client.matchManager.snapshot.value.players.size == 2) return@repeat
                delay(25)
            }
            assertEquals(2, host.matchManager.snapshot.value.players.size)
            assertEquals(2, client.matchManager.snapshot.value.players.size)

            host.startMatch()
            repeat(20) {
                if (client.matchManager.snapshot.value.phase == MatchPhase.IN_PROGRESS) return@repeat
                delay(25)
            }
            assertEquals(MatchPhase.IN_PROGRESS, client.matchManager.snapshot.value.phase)

            // Send binary UDP pose + laser tracer from client -> host
            client.sendPoseNow(
                PlayerPosePacket(
                    playerId = "client-1",
                    position = Vec3(0.5f, 1.5f, -2.0f),
                    yawRadians = 0.25f,
                    pitchRadians = 0.1f,
                    isFiring = true,
                    tracer = LaserTracer(Vec3(0.5f, 1.4f, -2.0f), Vec3(0.5f, 1.4f, -6.0f))
                )
            )
            repeat(20) {
                if (host.remotePoses.value.containsKey("client-1")) return@repeat
                delay(25)
            }
            assertNotNull(host.remotePoses.value["client-1"])
            assertTrue(host.remotePoses.value["client-1"]!!.isFiring)

            // Client reports hit over TCP -> host updates authoritative scoreboard
            client.reportHit(targetId = "host-1", damage = 60, isHeadshot = false)
            repeat(20) {
                val hp = client.matchManager.snapshot.value.players.find { it.playerId == "host-1" }?.health
                if (hp == 40) return@repeat
                delay(25)
            }
            assertEquals(40, host.matchManager.snapshot.value.players.find { it.playerId == "host-1" }?.health)
            assertEquals(40, client.matchManager.snapshot.value.players.find { it.playerId == "host-1" }?.health)
        } finally {
            client.stop()
            host.stop()
            client.matchManager.release()
            host.matchManager.release()
        }
    }

    @Test
    fun poseSynchronizer_dropsOutOfOrderSmoothsLerpSlerpAndFlagsResync() {
        val sync = PoseSynchronizer(interpRatePerSec = 14f)
        val p1 = PlayerPosePacket("r1", Vec3(0f, 1.5f, 0f), yawRadians = 3.0f, pitchRadians = 0f, isFiring = false, sequence = 10, timestampMs = 1_000L)
        assertTrue(sync.onPacketReceived(p1, nowLocalMs = 1_000L))

        // Out-of-order / duplicate sequence rejected
        assertFalse(sync.onPacketReceived(p1.copy(sequence = 9, position = Vec3(-5f, 1.5f, 0f)), nowLocalMs = 1_010L))
        assertFalse(sync.onPacketReceived(p1.copy(sequence = 10), nowLocalMs = 1_015L))

        // Forward packet crossing +pi -> -pi yaw wrap and moving +1.0m on X
        val p2 = p1.copy(position = Vec3(1.0f, 1.5f, 0f), yawRadians = -3.0f, sequence = 11, timestampMs = 1_050L)
        assertTrue(sync.onPacketReceived(p2, nowLocalMs = 1_050L))

        // Sample intermediate 60 FPS frame: should Lerp between 0..1 and Slerp across ±pi (not through 0!)
        val mid = sync.sampleSmoothedPoses(nowLocalMs = 1_066L)["r1"]!!
        assertTrue("Expected smoothed X between 0 and 1, got ${mid.position.x}", mid.position.x > 0.05f && mid.position.x < 1.2f)
        assertTrue("Expected Slerp to take short ±pi arc, got yaw=${mid.yawRadians}", kotlin.math.abs(mid.yawRadians) > 2.5f)

        // Large sequence gap flags peer for automatic re-sync
        val gapped = p2.copy(sequence = 30, timestampMs = 1_500L)
        assertTrue(sync.onPacketReceived(gapped, nowLocalMs = 1_500L))
        assertTrue(sync.consumeResyncRequests(nowLocalMs = 1_510L).contains("r1"))

        // Stalled peer triggers re-sync after stale timeout
        assertTrue(sync.consumeResyncRequests(nowLocalMs = 3_500L).contains("r1"))
    }

    @Test
    fun prsyncEventAndConnectionBadges_roundTripCleanly() {
        val decoded = LanProtocol.decodeEvent(LanProtocol.encodeEvent(LanEvent.PoseResyncRequest("p-drop")))
        assertTrue(decoded is LanEvent.PoseResyncRequest)
        assertEquals("p-drop", (decoded as LanEvent.PoseResyncRequest).requesterId)
        assertEquals("BT+WiFi", ConnectionMode.AUTO_HYBRID.badge)
        assertEquals("BT+WiFi", ConnectionMode.BLUETOOTH_WIFI_DIRECT.badge)
        assertEquals("LAN", ConnectionMode.LAN_HOTSPOT.badge)
        assertEquals("BT+WiFi", TransportKind.NEARBY_BT_WIFI.badge)
        assertEquals("LAN", TransportKind.LAN_UDP_TCP.badge)
    }
}
