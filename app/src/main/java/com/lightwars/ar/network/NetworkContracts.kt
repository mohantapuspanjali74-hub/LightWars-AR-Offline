package com.lightwars.ar.network

import kotlinx.coroutines.flow.Flow

/**
 * Contracts for zero-internet local LAN discovery (NsdManager mDNS)
 * and low-latency state sync (UDP DatagramSocket).
 */
object LanDefaults {
    const val SERVICE_TYPE = "_lightwars._udp."
    const val SERVICE_NAME_PREFIX = "LightWarsArena"
    const val DEFAULT_UDP_PORT = 47777
    const val MAX_PACKET_BYTES = 1200
}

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
