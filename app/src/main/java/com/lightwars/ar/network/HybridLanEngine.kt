package com.lightwars.ar.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

enum class NetworkRole {
    IDLE,
    HOST,
    CLIENT,
    SOLO
}

/**
 * Host-authoritative hybrid LAN multiplayer engine:
 * - **TCP (`ServerSocket`/`Socket`)**: Reliable lobby, team, ready, start/end, hits, damage,
 *   kills, respawns, scoreboard sync, and ping/latency heartbeats.
 * - **UDP (`DatagramSocket` at 25-30 Hz)**: Low-latency player poses `(x, y, z)`, camera yaw/pitch,
 *   firing state, and laser tracer coordinates in shared marker space.
 */
class HybridLanEngine(
    val localPlayerId: String = "p-${UUID.randomUUID().toString().take(8)}",
    private val localPlayerNameInitial: String = "Pilot-01",
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val stateTickRateHz: Int = LanDefaults.DEFAULT_TICK_RATE_HZ
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val writeMutex = Mutex()
    private val poseSequence = AtomicInteger(0)

    val matchManager: MatchManager = MatchManager(
        localPlayerId = localPlayerId,
        localPlayerName = localPlayerNameInitial,
        dispatcher = ioDispatcher,
        onHostBroadcast = { event -> broadcastTcpToClients(event) }
    )

    private val _role = MutableStateFlow(NetworkRole.IDLE)
    val role: StateFlow<NetworkRole> = _role.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _remotePoses = MutableStateFlow<Map<String, PlayerPosePacket>>(emptyMap())
    val remotePoses: StateFlow<Map<String, PlayerPosePacket>> = _remotePoses.asStateFlow()

    // Host-side client registry
    private class ConnectedClient(
        val socket: Socket,
        val writer: BufferedWriter,
        var playerId: String? = null,
        var udpAddress: InetAddress? = null,
        var udpPort: Int = LanDefaults.DEFAULT_UDP_PORT
    )

    private val clients = ConcurrentHashMap<Socket, ConnectedClient>()
    private var serverSocket: ServerSocket? = null
    private var clientSocket: Socket? = null
    private var clientWriter: BufferedWriter? = null
    private var udpSocket: DatagramSocket? = null

    private var hostHostAddress: String? = null
    private var hostUdpPort: Int = LanDefaults.DEFAULT_UDP_PORT

    private var acceptJob: Job? = null
    private var clientReadJob: Job? = null
    private var udpReceiveJob: Job? = null
    private var poseSendJob: Job? = null
    private var heartbeatJob: Job? = null

    private var latestLocalPoseProvider: (() -> PlayerPosePacket)? = null
    private var localDisplayName: String = localPlayerNameInitial

    /**
     * Starts hosting an authoritative LAN match (TCP ServerSocket + UDP state socket + heartbeat).
     */
    suspend fun startHost(
        displayName: String = localDisplayName,
        config: MatchConfig = MatchConfig(),
        tcpPort: Int = LanDefaults.GAME_TCP_PORT,
        udpPort: Int = LanDefaults.DEFAULT_UDP_PORT,
        poseProvider: (() -> PlayerPosePacket)? = null
    ): Result<Int> = withContext(ioDispatcher) {
        stop()
        localDisplayName = displayName
        latestLocalPoseProvider = poseProvider
        _connectionError.value = null
        try {
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(tcpPort))
            }
            serverSocket = server
            hostUdpPort = udpPort
            startUdpSocket(udpPort)
            val ip = LanDiscoveryManager.localIpv4Address() ?: "127.0.0.1"
            hostHostAddress = ip
            _role.value = NetworkRole.HOST
            matchManager.beginHosting(displayName, hostAddress = ip, config = config)

            acceptJob = scope.launch {
                while (isActive && !server.isClosed) {
                    try {
                        val socket = server.accept()
                        socket.tcpNoDelay = true
                        handleAcceptedClient(socket)
                    } catch (_: Throwable) {
                        if (server.isClosed) break
                    }
                }
            }
            startHeartbeatLoop()
            startPoseBroadcastLoop()
            Result.success(server.localPort)
        } catch (t: Throwable) {
            _connectionError.value = t.localizedMessage ?: "Failed to start LAN host"
            stop()
            Result.failure(t)
        }
    }

    /**
     * Joins an existing LAN host over TCP + UDP (no internet required).
     */
    suspend fun joinHost(
        hostIp: String,
        displayName: String = localDisplayName,
        tcpPort: Int = LanDefaults.GAME_TCP_PORT,
        hostUdpPort: Int = LanDefaults.DEFAULT_UDP_PORT,
        localUdpPort: Int = 0,
        poseProvider: (() -> PlayerPosePacket)? = null
    ): Result<Unit> = withContext(ioDispatcher) {
        stop()
        localDisplayName = displayName
        latestLocalPoseProvider = poseProvider
        _connectionError.value = null
        try {
            val socket = Socket()
            socket.connect(InetSocketAddress(hostIp, tcpPort), 5_000)
            socket.tcpNoDelay = true
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))

            clientSocket = socket
            clientWriter = writer
            hostHostAddress = hostIp
            this@HybridLanEngine.hostUdpPort = hostUdpPort

            val boundUdpPort = startUdpSocket(localUdpPort)
            _role.value = NetworkRole.CLIENT

            sendTcpToHost(LanEvent.JoinRequest(localPlayerId, displayName, boundUdpPort))

            clientReadJob = scope.launch {
                try {
                    while (isActive && !socket.isClosed) {
                        val line = reader.readLine() ?: break
                        val event = LanProtocol.decodeEvent(line) ?: continue
                        handleEventOnClient(event)
                    }
                } catch (_: Throwable) {
                    if (!socket.isClosed) {
                        _connectionError.value = "Disconnected from host"
                    }
                } finally {
                    if (_role.value == NetworkRole.CLIENT) {
                        _connectionError.value = _connectionError.value ?: "Host closed match"
                    }
                }
            }

            startHeartbeatLoop()
            startPoseBroadcastLoop()
            Result.success(Unit)
        } catch (t: Throwable) {
            _connectionError.value = t.localizedMessage ?: "Failed to connect to $hostIp:$tcpPort"
            stop()
            Result.failure(t)
        }
    }

    /**
     * Starts single-phone offline Solo Drone Waves with zero sockets.
     */
    fun startSoloDroneWaves(displayName: String = localDisplayName) {
        stop()
        localDisplayName = displayName
        _role.value = NetworkRole.SOLO
        matchManager.startSoloDroneWaves(displayName)
    }

    fun buildDiscoveryBeacon(): DiscoveredHost {
        val snap = matchManager.snapshot.value
        return DiscoveredHost(
            hostId = localPlayerId,
            hostName = localDisplayName,
            hostAddress = hostHostAddress ?: LanDiscoveryManager.localIpv4Address().orEmpty(),
            tcpPort = serverSocket?.localPort ?: LanDefaults.GAME_TCP_PORT,
            udpPort = udpSocket?.localPort ?: LanDefaults.DEFAULT_UDP_PORT,
            mode = snap.config.mode,
            playerCount = snap.players.size,
            maxPlayers = snap.config.maxPlayers
        )
    }

    fun boundUdpPort(): Int = udpSocket?.localPort ?: 0

    fun setPoseProvider(provider: (() -> PlayerPosePacket)?) {
        latestLocalPoseProvider = provider
    }

    fun selectTeam(team: Team) {
        if (_role.value == NetworkRole.HOST) {
            matchManager.setPlayerTeam(localPlayerId, team)
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendTcpToHost(LanEvent.SelectTeam(localPlayerId, team)) }
        }
    }

    fun toggleReady() {
        val current = matchManager.snapshot.value.players
            .find { it.playerId == localPlayerId }?.isReady ?: false
        val next = !current
        if (_role.value == NetworkRole.HOST) {
            matchManager.setPlayerReady(localPlayerId, next)
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendTcpToHost(LanEvent.SetReady(localPlayerId, next)) }
        }
    }

    fun updateConfig(config: MatchConfig) {
        if (_role.value == NetworkRole.HOST) {
            matchManager.updateConfig(config)
        }
    }

    fun startMatch() {
        if (_role.value == NetworkRole.HOST || _role.value == NetworkRole.SOLO) {
            matchManager.startMatch()
        }
    }

    fun reportHit(targetId: String, damage: Int, isHeadshot: Boolean = false) {
        when (_role.value) {
            NetworkRole.HOST, NetworkRole.SOLO ->
                matchManager.processHitReport(localPlayerId, targetId, damage, isHeadshot)
            NetworkRole.CLIENT ->
                scope.launch {
                    sendTcpToHost(LanEvent.FireHitReport(localPlayerId, targetId, damage, isHeadshot))
                }
            NetworkRole.IDLE -> Unit
        }
    }

    fun requestRematch() {
        if (_role.value == NetworkRole.HOST || _role.value == NetworkRole.SOLO) {
            matchManager.requestRematch()
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendTcpToHost(LanEvent.RematchRequest(localPlayerId)) }
        }
    }

    /**
     * Sends a single UDP pose/laser tracer snapshot immediately (in addition to 25-30 Hz loop).
     */
    suspend fun sendPoseNow(pose: PlayerPosePacket) = withContext(ioDispatcher) {
        val socket = udpSocket ?: return@withContext
        val packetBytes = LanProtocol.encodePose(pose.copy(sequence = poseSequence.incrementAndGet()))
        when (_role.value) {
            NetworkRole.HOST -> {
                clients.values.forEach { client ->
                    val addr = client.udpAddress ?: return@forEach
                    try {
                        socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, client.udpPort))
                    } catch (_: Throwable) {
                        // Drop unreliable UDP frame safely
                    }
                }
            }
            NetworkRole.CLIENT -> {
                val hostIp = hostHostAddress ?: return@withContext
                try {
                    val addr = InetAddress.getByName(hostIp)
                    socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, hostUdpPort))
                } catch (_: Throwable) {
                    // Drop unreliable UDP frame safely
                }
            }
            else -> Unit
        }
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        clientReadJob?.cancel()
        clientReadJob = null
        udpReceiveJob?.cancel()
        udpReceiveJob = null
        poseSendJob?.cancel()
        poseSendJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null

        clients.values.forEach { runCatching { it.socket.close() } }
        clients.clear()
        runCatching { clientSocket?.close() }
        clientSocket = null
        clientWriter = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { udpSocket?.close() }
        udpSocket = null

        _remotePoses.value = emptyMap()
        _role.value = NetworkRole.IDLE
    }

    fun release() {
        stop()
        matchManager.release()
    }

    private fun handleAcceptedClient(socket: Socket) {
        val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
        val client = ConnectedClient(socket, writer, udpAddress = socket.inetAddress)
        clients[socket] = client

        scope.launch {
            try {
                while (isActive && !socket.isClosed) {
                    val line = reader.readLine() ?: break
                    val event = LanProtocol.decodeEvent(line) ?: continue
                    handleEventOnHost(client, event)
                }
            } catch (_: Throwable) {
                // Client disconnected abruptly
            } finally {
                clients.remove(socket)
                runCatching { socket.close() }
                client.playerId?.let { id ->
                    matchManager.removePlayer(id, reason = "disconnected")
                    _remotePoses.value = _remotePoses.value - id
                }
            }
        }
    }

    private suspend fun handleEventOnHost(client: ConnectedClient, event: LanEvent) {
        when (event) {
            is LanEvent.JoinRequest -> {
                client.playerId = event.playerId
                client.udpPort = event.udpPort
                client.udpAddress = client.socket.inetAddress
                matchManager.joinOrUpdatePlayer(event.playerId, event.displayName)
                sendTcpToClient(client, LanEvent.Welcome(localPlayerId, event.playerId, matchManager.snapshot.value.config))
                sendTcpToClient(client, LanEvent.LobbySync(matchManager.snapshot.value))
            }
            is LanEvent.Leave -> {
                matchManager.removePlayer(event.playerId, reason = "left")
                _remotePoses.value = _remotePoses.value - event.playerId
            }
            is LanEvent.SelectTeam -> matchManager.setPlayerTeam(event.playerId, event.team)
            is LanEvent.SetReady -> matchManager.setPlayerReady(event.playerId, event.isReady)
            is LanEvent.FireHitReport ->
                matchManager.processHitReport(event.shooterId, event.targetId, event.damage, event.isHeadshot)
            is LanEvent.RematchRequest -> matchManager.requestRematch()
            is LanEvent.Ping -> {
                sendTcpToClient(client, LanEvent.Pong(localPlayerId, event.nonceMs))
            }
            is LanEvent.Pong -> {
                val rtt = (System.currentTimeMillis() - event.nonceMs).coerceAtLeast(0L)
                matchManager.updatePlayerPing(event.senderId, rtt)
            }
            else -> Unit
        }
    }

    private suspend fun handleEventOnClient(event: LanEvent) {
        when (event) {
            is LanEvent.LobbySync -> matchManager.applyRemoteSnapshot(event.snapshot, hostHostAddress)
            is LanEvent.DamageApplied,
            is LanEvent.KillEvent,
            is LanEvent.RespawnEvent,
            is LanEvent.MatchEnded,
            is LanEvent.StartMatch -> matchManager.emitRemoteEvent(event)
            is LanEvent.Ping -> sendTcpToHost(LanEvent.Pong(localPlayerId, event.nonceMs))
            is LanEvent.Pong -> {
                val rtt = (System.currentTimeMillis() - event.nonceMs).coerceAtLeast(0L)
                matchManager.updatePlayerPing(localPlayerId, rtt)
            }
            else -> Unit
        }
    }

    private fun startUdpSocket(port: Int): Int {
        val socket = DatagramSocket(null).apply {
            reuseAddress = true
            broadcast = true
            bind(InetSocketAddress(port))
        }
        udpSocket = socket
        udpReceiveJob = scope.launch {
            val buffer = ByteArray(LanDefaults.MAX_PACKET_BYTES)
            while (isActive && !socket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                    val pose = LanProtocol.decodePose(buffer.copyOf(packet.length)) ?: continue
                    if (pose.playerId == localPlayerId) continue
                    _remotePoses.value = _remotePoses.value + (pose.playerId to pose)
                    // Host relays client pose packets to all other clients over UDP
                    if (_role.value == NetworkRole.HOST) {
                        relayPoseToOtherClients(pose.playerId, buffer.copyOf(packet.length))
                    }
                } catch (_: Throwable) {
                    if (socket.isClosed) break
                }
            }
        }
        return socket.localPort
    }

    private fun relayPoseToOtherClients(senderId: String, rawBytes: ByteArray) {
        val socket = udpSocket ?: return
        clients.values.forEach { client ->
            if (client.playerId == senderId) return@forEach
            val addr = client.udpAddress ?: return@forEach
            try {
                socket.send(DatagramPacket(rawBytes, rawBytes.size, addr, client.udpPort))
            } catch (_: Throwable) {
                // Drop unreliable frame
            }
        }
    }

    private fun startPoseBroadcastLoop() {
        val clampedHz = stateTickRateHz.coerceIn(25, 30)
        val intervalMs = (1000L / clampedHz).coerceAtLeast(33L)
        poseSendJob = scope.launch {
            while (isActive) {
                val pose = latestLocalPoseProvider?.invoke()
                if (pose != null) {
                    sendPoseNow(pose)
                }
                delay(intervalMs)
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(LanDefaults.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                when (_role.value) {
                    NetworkRole.HOST -> {
                        broadcastTcpToClients(LanEvent.Ping(localPlayerId, now))
                        matchManager.evictTimedOutPeers(now)
                    }
                    NetworkRole.CLIENT -> sendTcpToHost(LanEvent.Ping(localPlayerId, now))
                    else -> Unit
                }
            }
        }
    }

    private suspend fun broadcastTcpToClients(event: LanEvent) {
        if (_role.value != NetworkRole.HOST) return
        val encoded = LanProtocol.encodeEvent(event)
        writeMutex.withLock {
            clients.values.forEach { client ->
                runCatching {
                    client.writer.write(encoded)
                    client.writer.newLine()
                    client.writer.flush()
                }
            }
        }
    }

    private suspend fun sendTcpToClient(client: ConnectedClient, event: LanEvent) {
        val encoded = LanProtocol.encodeEvent(event)
        writeMutex.withLock {
            runCatching {
                client.writer.write(encoded)
                client.writer.newLine()
                client.writer.flush()
            }
        }
    }

    private suspend fun sendTcpToHost(event: LanEvent) {
        val writer = clientWriter ?: return
        val encoded = LanProtocol.encodeEvent(event)
        writeMutex.withLock {
            runCatching {
                writer.write(encoded)
                writer.newLine()
                writer.flush()
            }
        }
    }
}
