package com.lightwars.ar.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.util.concurrent.Executors

/**
 * Zero-config offline LAN / Mobile Hotspot host discovery:
 * 1. UDP broadcast beacons on [LanDefaults.DISCOVERY_UDP_PORT] to both 255.255.255.255
 *    and every active subnet broadcast address (critical on Android Mobile Hotspots).
 * 2. Holds a [WifiManager.MulticastLock] while advertising or listening.
 * 3. Runs [NsdManager] (mDNS) as a secondary fallback (API 34+ callback + legacy resolve).
 * 4. Supports manual IPv4 entry when a phone or router blocks all broadcasts.
 */
class LanDiscoveryManager(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val nsdExecutor = Executors.newSingleThreadExecutor()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var broadcastJob: Job? = null
    private var listenJob: Job? = null
    private var pruneJob: Job? = null
    private var listenSocket: DatagramSocket? = null

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var serviceInfoCallback: NsdManager.ServiceInfoCallback? = null

    private val hostMap = LinkedHashMap<String, DiscoveredHost>()
    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts.asStateFlow()

    /**
     * Starts advertising this device as a LAN host via UDP broadcast beacons + NSD fallback.
     */
    fun startAdvertising(
        hostProvider: () -> DiscoveredHost,
        discoveryPort: Int = LanDefaults.DISCOVERY_UDP_PORT
    ) {
        stopAdvertising()
        acquireMulticastLock()

        val initialHost = hostProvider()
        registerNsdService(initialHost)

        broadcastJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket().apply {
                    broadcast = true
                    reuseAddress = true
                }
                while (isActive) {
                    val host = hostProvider()
                    val payload = LanProtocol.encodeBeacon(host)
                    val targets = collectBroadcastAddresses()
                    for (target in targets) {
                        try {
                            socket.send(DatagramPacket(payload, payload.size, target, discoveryPort))
                        } catch (_: Throwable) {
                            // Best-effort across interfaces
                        }
                    }
                    delay(BEACON_INTERVAL_MS)
                }
            } catch (_: Throwable) {
                // Socket cancelled or closed
            } finally {
                socket?.close()
            }
        }
    }

    fun stopAdvertising() {
        broadcastJob?.cancel()
        broadcastJob = null
        unregisterNsdService()
        if (listenJob == null) releaseMulticastLock()
    }

    /**
     * Starts listening for active hosts via UDP broadcast beacons + NSD fallback.
     */
    fun startListening(discoveryPort: Int = LanDefaults.DISCOVERY_UDP_PORT) {
        stopListening()
        acquireMulticastLock()
        startNsdDiscovery()

        listenJob = scope.launch {
            try {
                val socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(discoveryPort))
                }
                listenSocket = socket
                val buffer = ByteArray(LanDefaults.MAX_PACKET_BYTES)
                while (isActive && !socket.isClosed) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                        val senderIp = packet.address?.hostAddress ?: continue
                        val payload = buffer.copyOf(packet.length)
                        val host = LanProtocol.decodeBeacon(payload, senderIp) ?: continue
                        upsertHost(host)
                    } catch (_: Throwable) {
                        if (socket.isClosed) break
                    }
                }
            } catch (_: Throwable) {
                // Port unavailable or stopped
            } finally {
                listenSocket?.close()
                listenSocket = null
            }
        }

        pruneJob = scope.launch {
            while (isActive) {
                delay(2_000L)
                pruneStaleHosts()
            }
        }
    }

    fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        pruneJob?.cancel()
        pruneJob = null
        listenSocket?.close()
        listenSocket = null
        stopNsdDiscovery()
        if (broadcastJob == null) releaseMulticastLock()
    }

    /**
     * Manual IP fallback when a router or phone hotspot blocks UDP broadcast & mDNS.
     */
    fun addManualHost(
        ipAddress: String,
        tcpPort: Int = LanDefaults.GAME_TCP_PORT,
        udpPort: Int = LanDefaults.DEFAULT_UDP_PORT,
        displayName: String = "Host ($ipAddress)"
    ): DiscoveredHost? {
        val trimmed = ipAddress.trim()
        if (!isValidIpv4(trimmed)) return null
        val host = DiscoveredHost(
            hostId = "manual:$trimmed:$tcpPort",
            hostName = displayName,
            hostAddress = trimmed,
            tcpPort = tcpPort,
            udpPort = udpPort,
            mode = GameMode.TEAM_DEATHMATCH,
            playerCount = 1,
            maxPlayers = LanDefaults.MAX_PLAYERS,
            source = DiscoverySource.MANUAL_IP,
            lastSeenEpochMs = Long.MAX_VALUE / 2
        )
        upsertHost(host)
        return host
    }

    fun clearHosts() {
        synchronized(hostMap) {
            hostMap.clear()
            _discoveredHosts.value = emptyList()
        }
    }

    fun stopAll() {
        stopAdvertising()
        stopListening()
        releaseMulticastLock()
    }

    fun release() {
        stopAll()
        nsdExecutor.shutdownNow()
    }

    private fun upsertHost(host: DiscoveredHost) {
        synchronized(hostMap) {
            hostMap[host.hostId] = host
            _discoveredHosts.value = hostMap.values.toList()
        }
    }

    private fun pruneStaleHosts(nowMs: Long = System.currentTimeMillis()) {
        synchronized(hostMap) {
            val iterator = hostMap.entries.iterator()
            var changed = false
            while (iterator.hasNext()) {
                val entry = iterator.next()
                val host = entry.value
                if (host.source != DiscoverySource.MANUAL_IP && nowMs - host.lastSeenEpochMs > HOST_STALE_MS) {
                    iterator.remove()
                    changed = true
                }
            }
            if (changed) {
                _discoveredHosts.value = hostMap.values.toList()
            }
        }
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("LightWarsLanLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Throwable) {
            // Safe no-op on emulators without Wi-Fi lock support
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        } catch (_: Throwable) {
            // Ignore
        }
    }

    private fun registerNsdService(host: DiscoveredHost) {
        val manager = nsdManager ?: return
        try {
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "${LanDefaults.SERVICE_NAME_PREFIX}-${host.hostName.take(12)}"
                serviceType = LanDefaults.SERVICE_TYPE
                port = host.tcpPort
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            }
            registrationListener = listener
            manager.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
            // Fallback silently; UDP broadcast remains active
        }
    }

    private fun unregisterNsdService() {
        val listener = registrationListener ?: return
        registrationListener = null
        try {
            nsdManager?.unregisterService(listener)
        } catch (_: Throwable) {
            // Ignore
        }
    }

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        try {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onServiceFound(service: NsdServiceInfo) {
                    if (!service.serviceType.contains("lightwars")) return
                    resolveNsdService(service)
                }
                override fun onServiceLost(service: NsdServiceInfo) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            }
            discoveryListener = listener
            manager.discoverServices(LanDefaults.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Throwable) {
            // Safe fallback
        }
    }

    private fun resolveNsdService(service: NsdServiceInfo) {
        val manager = nsdManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val cb = object : NsdManager.ServiceInfoCallback {
                    override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                    override fun onServiceUpdated(info: NsdServiceInfo) {
                        val ip = info.hostAddresses.firstOrNull { it is Inet4Address }?.hostAddress
                            ?: return
                        upsertHost(
                            DiscoveredHost(
                                hostId = "nsd:$ip:${info.port}",
                                hostName = info.serviceName,
                                hostAddress = ip,
                                tcpPort = info.port,
                                udpPort = LanDefaults.DEFAULT_UDP_PORT,
                                mode = GameMode.TEAM_DEATHMATCH,
                                playerCount = 1,
                                maxPlayers = LanDefaults.MAX_PLAYERS,
                                source = DiscoverySource.NSD_MDNS
                            )
                        )
                    }
                    override fun onServiceLost() = Unit
                    override fun onServiceInfoCallbackUnregistered() = Unit
                }
                serviceInfoCallback = cb
                manager.registerServiceInfoCallback(service, nsdExecutor, cb)
            } catch (_: Throwable) {
                // Ignore
            }
        } else {
            @Suppress("DEPRECATION")
            try {
                manager.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val ip = info.host?.hostAddress ?: return
                        upsertHost(
                            DiscoveredHost(
                                hostId = "nsd:$ip:${info.port}",
                                hostName = info.serviceName,
                                hostAddress = ip,
                                tcpPort = info.port,
                                udpPort = LanDefaults.DEFAULT_UDP_PORT,
                                mode = GameMode.TEAM_DEATHMATCH,
                                playerCount = 1,
                                maxPlayers = LanDefaults.MAX_PLAYERS,
                                source = DiscoverySource.NSD_MDNS
                            )
                        )
                    }
                })
            } catch (_: Throwable) {
                // Ignore
            }
        }
    }

    private fun stopNsdDiscovery() {
        val manager = nsdManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            serviceInfoCallback?.let { cb ->
                try {
                    manager.unregisterServiceInfoCallback(cb)
                } catch (_: Throwable) {
                    // Ignore
                }
            }
            serviceInfoCallback = null
        }
        discoveryListener?.let { listener ->
            try {
                manager.stopServiceDiscovery(listener)
            } catch (_: Throwable) {
                // Ignore
            }
        }
        discoveryListener = null
    }

    companion object {
        const val BEACON_INTERVAL_MS = 1_000L
        const val HOST_STALE_MS = 7_000L

        fun isValidIpv4(ip: String): Boolean {
            val parts = ip.split(".")
            if (parts.size != 4) return false
            return parts.all { part ->
                val num = part.toIntOrNull() ?: return false
                num in 0..255 && part == num.toString()
            }
        }

        fun collectBroadcastAddresses(): List<InetAddress> {
            val targets = LinkedHashSet<InetAddress>()
            try {
                targets.add(InetAddress.getByName("255.255.255.255"))
            } catch (_: Throwable) {
                // Ignore
            }
            try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.interfaceAddresses) {
                        val bcast = addr.broadcast
                        if (bcast is Inet4Address) targets.add(bcast)
                    }
                }
            } catch (_: Throwable) {
                // Ignore
            }
            return targets.toList()
        }

        fun localIpv4Address(): String? {
            return try {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    for (addr in iface.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return addr.hostAddress
                        }
                    }
                }
                null
            } catch (_: Throwable) {
                null
            }
        }
    }
}
