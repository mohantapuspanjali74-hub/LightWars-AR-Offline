package com.lightwars.ar.network

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Coroutine-backed UDP DatagramSocket transport for offline LAN matches.
 * Operates completely without internet access over Wi-Fi routers or phone hotspots.
 */
class UdpLanTransport(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : LanTransport {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _incomingPackets = MutableSharedFlow<LanPacket>(extraBufferCapacity = 64)
    override val incomingPackets: Flow<LanPacket> = _incomingPackets.asSharedFlow()

    @Volatile
    private var socket: DatagramSocket? = null
    private var receiveJob: Job? = null

    override suspend fun start(listenPort: Int) = withContext(ioDispatcher) {
        stop()
        val udpSocket = DatagramSocket(listenPort).apply {
            broadcast = true
            reuseAddress = true
        }
        socket = udpSocket
        receiveJob = scope.launch {
            val buffer = ByteArray(LanDefaults.MAX_PACKET_BYTES)
            while (isActive && !udpSocket.isClosed) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    udpSocket.receive(packet)
                    val copy = buffer.copyOf(packet.length)
                    _incomingPackets.tryEmit(
                        LanPacket(
                            senderAddress = packet.address.hostAddress.orEmpty(),
                            senderPort = packet.port,
                            payload = copy,
                            receivedAtMs = System.currentTimeMillis()
                        )
                    )
                } catch (_: Exception) {
                    if (udpSocket.isClosed) break
                }
            }
        }
    }

    override suspend fun send(hostAddress: String, port: Int, payload: ByteArray) =
        withContext(ioDispatcher) {
            val activeSocket = socket ?: return@withContext
            val address = InetAddress.getByName(hostAddress)
            activeSocket.send(DatagramPacket(payload, payload.size, address, port))
        }

    override fun stop() {
        receiveJob?.cancel()
        receiveJob = null
        socket?.close()
        socket = null
    }
}
