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
 * Unified offline multiplayer engine supporting:
 * - **Wi-Fi / Hotspot LAN** (Host-authoritative TCP `47776` + 30 Hz binary UDP `47777`)
 * - **Bluetooth + Wi-Fi Direct** via Google Nearby Connections (`Strategy.P2P_STAR`)
 * - **Auto Hybrid** mode running both discovery/transport paths simultaneously
 *
 * Includes strict packet sequencing + timestamp ordering (drops stale/out-of-order frames),
 * 60 FPS client-side position **Lerp** / orientation **Slerp** + dead-reckoning smoothing,
 * and automatic packet **re-sync** on gaps or frame drops.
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
    val poseSynchronizer = PoseSynchronizer()

    val matchManager: MatchManager = MatchManager(
        localPlayerId = localPlayerId,
        localPlayerName = localPlayerNameInitial,
        dispatcher = ioDispatcher,
        onHostBroadcast = { event -> broadcastEventToClients(event) }
    )

    private val _role = MutableStateFlow(NetworkRole.IDLE)
    val role: StateFlow<NetworkRole> = _role.asStateFlow()

    private val _connectionMode = MutableStateFlow(ConnectionMode.AUTO_HYBRID)
    val connectionMode: StateFlow<ConnectionMode> = _connectionMode.asStateFlow()

    private val _activeTransport = MutableStateFlow(TransportKind.NONE)
    val activeTransport: StateFlow<TransportKind> = _activeTransport.asStateFlow()

    private val _connectionError = MutableStateFlow<String?>(null)
    val connectionError: StateFlow<String?> = _connectionError.asStateFlow()

    private val _remotePoses = MutableStateFlow<Map<String, PlayerPosePacket>>(emptyMap())
    val remotePoses: StateFlow<Map<String, PlayerPosePacket>> = _remotePoses.asStateFlow()

    // Host-side TCP client registry
    private class ConnectedClient(
        val socket: Socket,
        val writer: BufferedWriter,
        var playerId: String? = null,
        var udpAddress: InetAddress? = null,
        var udpPort: Int = LanDefaults.DEFAULT_UDP_PORT
    )

    private val clients = ConcurrentHashMap<Socket, ConnectedClient>()
    private val nearbyEndpointToPlayerId = ConcurrentHashMap<String, String>()
    private var nearbyEngine: NearbyConnectionsEngine? = null
    private var nearbyHostEndpointId: String? = null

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

    fun setConnectionMode(mode: ConnectionMode) {
        _connectionMode.value = mode
    }

    /**
     * Connects a [NearbyConnectionsEngine] so Bluetooth/Wi-Fi Direct peers share the exact
     * same [MatchManager], [PoseSynchronizer], scoreboard, damage, ping, and rematch pipeline.
     */
    fun attachNearbyEngine(engine: NearbyConnectionsEngine) {
        nearbyEngine = engine
        engine.onPeerConnected = { endpointId, isHostSide ->
            if (isHostSide) {
                if (_role.value == NetworkRole.HOST && _activeTransport.value == TransportKind.NONE) {
                    _activeTransport.value = TransportKind.NEARBY_BT_WIFI
                }
            } else {
                nearbyHostEndpointId = endpointId
                _role.value = NetworkRole.CLIENT
                _activeTransport.value = TransportKind.NEARBY_BT_WIFI
                engine.sendControlEvent(
                    LanProtocol.encodeEvent(LanEvent.JoinRequest(localPlayerId, localDisplayName, 0)),
                    targetEndpointId = endpointId
                )
                startHeartbeatLoop()
                startPoseBroadcastLoop()
            }
        }
        engine.onPeerDisconnected = { endpointId ->
            val playerId = nearbyEndpointToPlayerId.remove(endpointId)
            if (playerId != null) {
                matchManager.removePlayer(playerId, reason = "disconnected")
                poseSynchronizer.removePeer(playerId)
                _remotePoses.value = _remotePoses.value - playerId
            }
            if (nearbyHostEndpointId == endpointId) {
                nearbyHostEndpointId = null
                if (_role.value == NetworkRole.CLIENT && _activeTransport.value == TransportKind.NEARBY_BT_WIFI) {
                    _connectionError.value = "Host disconnected (BT+WiFi)"
                    _activeTransport.value = TransportKind.NONE
                }
            }
        }
        engine.onControlEventReceived = { endpointId, encoded ->
            val event = LanProtocol.decodeEvent(encoded)
            if (event != null) {
                scope.launch {
                    if (_role.value == NetworkRole.HOST) {
                        handleNearbyEventOnHost(endpointId, event)
                    } else {
                        handleEventOnClient(event)
                    }
                }
            }
        }
        engine.onPoseBytesReceived = { endpointId, rawBytes ->
            val pose = LanProtocol.decodePose(rawBytes)
            if (pose != null && pose.playerId != localPlayerId) {
                if (ingestRemotePose(pose)) {
                    if (_role.value == NetworkRole.HOST) {
                        nearbyEngine?.sendPoseBytes(rawBytes, excludeEndpointId = endpointId)
                        relayPoseToOtherClients(pose.playerId, rawBytes)
                    }
                }
            }
        }
    }

    /**
     * Starts hosting over Wi-Fi/Hotspot LAN (TCP+UDP) and/or Bluetooth+Wi-Fi Direct based on [connectionMode].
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

        val mode = _connectionMode.value
        val useLan = mode == ConnectionMode.AUTO_HYBRID || mode == ConnectionMode.LAN_HOTSPOT
        val useNearby = mode == ConnectionMode.AUTO_HYBRID || mode == ConnectionMode.BLUETOOTH_WIFI_DIRECT

        var boundTcpPort = 0
        var lanStarted = false

        if (useLan) {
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
                boundTcpPort = server.localPort
                lanStarted = true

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
            } catch (t: Throwable) {
                if (mode == ConnectionMode.LAN_HOTSPOT) {
                    _connectionError.value = t.localizedMessage ?: "Failed to start LAN host"
                    stop()
                    return@withContext Result.failure(t)
                }
            }
        }

        val nearbyStarted = if (useNearby) {
            nearbyEngine?.startAdvertising(displayName, config.mode, 1, config.maxPlayers) ?: false
        } else {
            false
        }

        if (!lanStarted && !nearbyStarted) {
            val msg = if (useNearby) {
                nearbyEngine?.statusText?.value ?: "No Bluetooth/Wi-Fi transport available"
            } else {
                "Failed to start offline host"
            }
            _connectionError.value = msg
            return@withContext Result.failure(IllegalStateException(msg))
        }

        _role.value = NetworkRole.HOST
        _activeTransport.value = if (nearbyStarted && !lanStarted) {
            TransportKind.NEARBY_BT_WIFI
        } else if (nearbyStarted && mode == ConnectionMode.AUTO_HYBRID) {
            TransportKind.NEARBY_BT_WIFI
        } else {
            TransportKind.LAN_UDP_TCP
        }
        val labelAddr = when {
            lanStarted && nearbyStarted -> "${hostHostAddress ?: "LAN"} + BT+WiFi"
            nearbyStarted -> "BT+WiFi Direct (P2P_STAR)"
            else -> hostHostAddress
        }
        matchManager.beginHosting(displayName, hostAddress = labelAddr, config = config)
        startHeartbeatLoop()
        startPoseBroadcastLoop()
        Result.success(boundTcpPort)
    }

    /**
     * Joins a host discovered over Google Nearby Connections (`Strategy.P2P_STAR`).
     */
    fun joinNearbyHost(
        endpointId: String,
        displayName: String = localDisplayName,
        poseProvider: (() -> PlayerPosePacket)? = null
    ): Boolean {
        stop()
        localDisplayName = displayName
        latestLocalPoseProvider = poseProvider
        _connectionError.value = null
        val engine = nearbyEngine ?: run {
            _connectionError.value = "Bluetooth / Wi-Fi Direct engine unavailable"
            return false
        }
        val ok = engine.connectToHost(endpointId, displayName)
        if (!ok) {
            _connectionError.value = engine.statusText.value ?: "BT+WiFi connection failed"
        }
        return ok
    }

    /**
     * Joins an existing Wi-Fi/Hotspot LAN host over TCP + UDP (no internet required).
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
            _activeTransport.value = TransportKind.LAN_UDP_TCP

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
                    if (_role.value == NetworkRole.CLIENT && _activeTransport.value == TransportKind.LAN_UDP_TCP) {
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
        _activeTransport.value = TransportKind.NONE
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

    /**
     * Samples 60 FPS Lerp/Slerp-smoothed remote player poses with bounded dead-reckoning.
     */
    fun sampleSmoothedRemotePoses(nowMs: Long = System.currentTimeMillis()): Map<String, PlayerPosePacket> =
        poseSynchronizer.sampleSmoothedPoses(nowMs)

    fun selectTeam(team: Team) {
        if (_role.value == NetworkRole.HOST) {
            matchManager.setPlayerTeam(localPlayerId, team)
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendEventToHost(LanEvent.SelectTeam(localPlayerId, team)) }
        }
    }

    fun toggleReady() {
        val current = matchManager.snapshot.value.players
            .find { it.playerId == localPlayerId }?.isReady ?: false
        val next = !current
        if (_role.value == NetworkRole.HOST) {
            matchManager.setPlayerReady(localPlayerId, next)
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendEventToHost(LanEvent.SetReady(localPlayerId, next)) }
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
                    sendEventToHost(LanEvent.FireHitReport(localPlayerId, targetId, damage, isHeadshot))
                }
            NetworkRole.IDLE -> Unit
        }
    }

    fun requestRematch() {
        if (_role.value == NetworkRole.HOST || _role.value == NetworkRole.SOLO) {
            matchManager.requestRematch()
        } else if (_role.value == NetworkRole.CLIENT) {
            scope.launch { sendEventToHost(LanEvent.RematchRequest(localPlayerId)) }
        }
    }

    /**
     * Sends a sequenced, timestamped pose + laser tracer snapshot across active transports.
     */
    suspend fun sendPoseNow(pose: PlayerPosePacket) = withContext(ioDispatcher) {
        val sequenced = pose.copy(
            sequence = poseSequence.incrementAndGet(),
            timestampMs = System.currentTimeMillis()
        )
        val packetBytes = LanProtocol.encodePose(sequenced)

        // Nearby Connections (Bluetooth / Wi-Fi Direct P2P_STAR)
        nearbyEngine?.sendPoseBytes(packetBytes)

        // Wi-Fi / Hotspot UDP
        val socket = udpSocket ?: return@withContext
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
                if (_activeTransport.value == TransportKind.LAN_UDP_TCP) {
                    val hostIp = hostHostAddress ?: return@withContext
                    try {
                        val addr = InetAddress.getByName(hostIp)
                        socket.send(DatagramPacket(packetBytes, packetBytes.size, addr, hostUdpPort))
                    } catch (_: Throwable) {
                        // Drop unreliable UDP frame safely
                    }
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
        nearbyEndpointToPlayerId.clear()
        nearbyHostEndpointId = null
        nearbyEngine?.stopAll()

        runCatching { clientSocket?.close() }
        clientSocket = null
        clientWriter = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { udpSocket?.close() }
        udpSocket = null

        poseSynchronizer.clear()
        _remotePoses.value = emptyMap()
        _activeTransport.value = TransportKind.NONE
        _role.value = NetworkRole.IDLE
    }

    fun release() {
        stop()
        matchManager.release()
    }

    /**
     * Ingests a remote pose packet strictly through [poseSynchronizer] so out-of-order
     * or duplicate packets are dropped instead of snapping players backward.
     */
    private fun ingestRemotePose(pose: PlayerPosePacket): Boolean {
        val accepted = poseSynchronizer.onPacketReceived(pose)
        if (accepted) {
            _remotePoses.value = _remotePoses.value + (pose.playerId to pose)
        }
        return accepted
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
                    poseSynchronizer.removePeer(id)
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
                _activeTransport.value = TransportKind.LAN_UDP_TCP
                matchManager.joinOrUpdatePlayer(event.playerId, event.displayName)
                sendTcpToClient(client, LanEvent.Welcome(localPlayerId, event.playerId, matchManager.snapshot.value.config))
                sendTcpToClient(client, LanEvent.LobbySync(matchManager.snapshot.value))
            }
            is LanEvent.Leave -> {
                matchManager.removePlayer(event.playerId, reason = "left")
                poseSynchronizer.removePeer(event.playerId)
                _remotePoses.value = _remotePoses.value - event.playerId
            }
            is LanEvent.SelectTeam -> matchManager.setPlayerTeam(event.playerId, event.team)
            is LanEvent.SetReady -> matchManager.setPlayerReady(event.playerId, event.isReady)
            is LanEvent.FireHitReport ->
                matchManager.processHitReport(event.shooterId, event.targetId, event.damage, event.isHeadshot)
            is LanEvent.RematchRequest -> matchManager.requestRematch()
            is LanEvent.Ping -> sendTcpToClient(client, LanEvent.Pong(localPlayerId, event.nonceMs))
            is LanEvent.Pong -> {
                val rtt = (System.currentTimeMillis() - event.nonceMs).coerceAtLeast(0L)
                matchManager.updatePlayerPing(event.senderId, rtt)
            }
            is LanEvent.PoseResyncRequest -> {
                latestLocalPoseProvider?.invoke()?.let { sendPoseNow(it) }
            }
            else -> Unit
        }
    }

    private suspend fun handleNearbyEventOnHost(endpointId: String, event: LanEvent) {
        when (event) {
            is LanEvent.JoinRequest -> {
                nearbyEndpointToPlayerId[endpointId] = event.playerId
                _activeTransport.value = TransportKind.NEARBY_BT_WIFI
                matchManager.joinOrUpdatePlayer(event.playerId, event.displayName)
                nearbyEngine?.sendControlEvent(
                    LanProtocol.encodeEvent(LanEvent.Welcome(localPlayerId, event.playerId, matchManager.snapshot.value.config)),
                    targetEndpointId = endpointId
                )
                nearbyEngine?.sendControlEvent(
                    LanProtocol.encodeEvent(LanEvent.LobbySync(matchManager.snapshot.value)),
                    targetEndpointId = endpointId
                )
            }
            is LanEvent.Leave -> {
                nearbyEndpointToPlayerId.remove(endpointId)
                matchManager.removePlayer(event.playerId, reason = "left")
                poseSynchronizer.removePeer(event.playerId)
                _remotePoses.value = _remotePoses.value - event.playerId
            }
            is LanEvent.SelectTeam -> matchManager.setPlayerTeam(event.playerId, event.team)
            is LanEvent.SetReady -> matchManager.setPlayerReady(event.playerId, event.isReady)
            is LanEvent.FireHitReport ->
                matchManager.processHitReport(event.shooterId, event.targetId, event.damage, event.isHeadshot)
            is LanEvent.RematchRequest -> matchManager.requestRematch()
            is LanEvent.Ping -> {
                nearbyEngine?.sendControlEvent(
                    LanProtocol.encodeEvent(LanEvent.Pong(localPlayerId, event.nonceMs)),
                    targetEndpointId = endpointId
                )
            }
            is LanEvent.Pong -> {
                val rtt = (System.currentTimeMillis() - event.nonceMs).coerceAtLeast(0L)
                matchManager.updatePlayerPing(event.senderId, rtt)
            }
            is LanEvent.PoseResyncRequest -> {
                latestLocalPoseProvider?.invoke()?.let { sendPoseNow(it) }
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
            is LanEvent.Ping -> sendEventToHost(LanEvent.Pong(localPlayerId, event.nonceMs))
            is LanEvent.Pong -> {
                val rtt = (System.currentTimeMillis() - event.nonceMs).coerceAtLeast(0L)
                matchManager.updatePlayerPing(localPlayerId, rtt)
            }
            is LanEvent.PoseResyncRequest -> {
                latestLocalPoseProvider?.invoke()?.let { sendPoseNow(it) }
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
                    val raw = buffer.copyOf(packet.length)
                    val pose = LanProtocol.decodePose(raw) ?: continue
                    if (pose.playerId == localPlayerId) continue
                    if (ingestRemotePose(pose) && _role.value == NetworkRole.HOST) {
                        relayPoseToOtherClients(pose.playerId, raw)
                        nearbyEngine?.sendPoseBytes(raw)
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
        poseSendJob?.cancel()
        val clampedHz = stateTickRateHz.coerceIn(25, 30)
        val intervalMs = (1000L / clampedHz).coerceAtLeast(33L)
        poseSendJob = scope.launch {
            while (isActive) {
                val pose = latestLocalPoseProvider?.invoke()
                if (pose != null) {
                    sendPoseNow(pose)
                }
                // Automatic packet re-sync if a peer dropped frames or stalled briefly
                val resyncPeers = poseSynchronizer.consumeResyncRequests()
                if (resyncPeers.isNotEmpty()) {
                    val req = LanEvent.PoseResyncRequest(localPlayerId)
                    if (_role.value == NetworkRole.HOST) {
                        broadcastEventToClients(req)
                    } else if (_role.value == NetworkRole.CLIENT) {
                        sendEventToHost(req)
                    }
                }
                delay(intervalMs)
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive) {
                delay(LanDefaults.HEARTBEAT_INTERVAL_MS)
                val now = System.currentTimeMillis()
                when (_role.value) {
                    NetworkRole.HOST -> {
                        broadcastEventToClients(LanEvent.Ping(localPlayerId, now))
                        matchManager.evictTimedOutPeers(now)
                    }
                    NetworkRole.CLIENT -> sendEventToHost(LanEvent.Ping(localPlayerId, now))
                    else -> Unit
                }
            }
        }
    }

    private suspend fun broadcastEventToClients(event: LanEvent) {
        if (_role.value != NetworkRole.HOST) return
        val encoded = LanProtocol.encodeEvent(event)
        nearbyEngine?.sendControlEvent(encoded)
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

    private suspend fun sendEventToHost(event: LanEvent) {
        if (_activeTransport.value == TransportKind.NEARBY_BT_WIFI) {
            val hostEndpoint = nearbyHostEndpointId ?: return
            nearbyEngine?.sendControlEvent(LanProtocol.encodeEvent(event), targetEndpointId = hostEndpoint)
        } else {
            sendTcpToHost(event)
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
