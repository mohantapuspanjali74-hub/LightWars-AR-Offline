package com.lightwars.ar.network

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

/**
 * Offline Bluetooth + Wi-Fi Direct hybrid engine powered by **Google Nearby Connections API**
 * (`Strategy.P2P_STAR`):
 * - Uses Bluetooth / BLE for zero-router, zero-hotspot peer discovery.
 * - Automatically upgrades connected peers to high-speed Wi-Fi Direct / LAN when available.
 * - Gracefully degrades without crashing when permissions or Google Play services are absent.
 */
class NearbyConnectionsEngine(context: Context) {
    private val appContext = context.applicationContext
    private val client: ConnectionsClient? = runCatching {
        val status = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(appContext)
        if (status == ConnectionResult.SUCCESS) Nearby.getConnectionsClient(appContext) else null
    }.getOrNull()

    private val _discoveredEndpoints = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredEndpoints: StateFlow<List<DiscoveredHost>> = _discoveredEndpoints.asStateFlow()

    private val _connectedEndpointIds = MutableStateFlow<Set<String>>(emptySet())
    val connectedEndpointIds: StateFlow<Set<String>> = _connectedEndpointIds.asStateFlow()

    private val _statusText = MutableStateFlow<String?>(null)
    val statusText: StateFlow<String?> = _statusText.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val endpointToName = ConcurrentHashMap<String, String>()
    private var isHostMode = false
    private var localEndpointName = "Pilot"

    var onControlEventReceived: ((endpointId: String, encodedEvent: String) -> Unit)? = null
    var onPoseBytesReceived: ((endpointId: String, rawBytes: ByteArray) -> Unit)? = null
    var onPeerConnected: ((endpointId: String, isHostSide: Boolean) -> Unit)? = null
    var onPeerDisconnected: ((endpointId: String) -> Unit)? = null

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            val bytes = payload.asBytes() ?: return
            if (bytes.size >= 5 && String(bytes, 0, 5, StandardCharsets.UTF_8) == CTRL_PREFIX) {
                val text = String(bytes, 5, bytes.size - 5, StandardCharsets.UTF_8)
                onControlEventReceived?.invoke(endpointId, text)
            } else {
                onPoseBytesReceived?.invoke(endpointId, bytes)
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) = Unit
    }

    private val lifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            endpointToName[endpointId] = info.endpointName
            val c = client ?: return
            if (!NearbyPermissions.hasAllConnectionPermissions(appContext)) {
                runCatching { c.rejectConnection(endpointId) }
                return
            }
            try {
                // Zero-PIN auto-accept for instant offline LAN arena setup
                c.acceptConnection(endpointId, payloadCallback)
            } catch (se: SecurityException) {
                _statusText.value = "Missing Bluetooth/Wi-Fi permission: ${se.localizedMessage}"
            } catch (_: Throwable) {
                _statusText.value = "Nearby accept failed"
            }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            if (result.status.isSuccess) {
                _connectedEndpointIds.value = _connectedEndpointIds.value + endpointId
                _statusText.value = "Connected via BT+WiFi (${_connectedEndpointIds.value.size} peer(s))"
                onPeerConnected?.invoke(endpointId, isHostMode)
            } else {
                _statusText.value = "BT+WiFi connect failed (${result.status.statusCode})"
            }
        }

        override fun onDisconnected(endpointId: String) {
            _connectedEndpointIds.value = _connectedEndpointIds.value - endpointId
            onPeerDisconnected?.invoke(endpointId)
        }
    }

    private val discoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val host = decodeEndpointName(endpointId, info.endpointName)
            val current = _discoveredEndpoints.value.filterNot { it.hostId == endpointId }
            _discoveredEndpoints.value = current + host
        }

        override fun onEndpointLost(endpointId: String) {
            _discoveredEndpoints.value = _discoveredEndpoints.value.filterNot { it.hostId == endpointId }
        }
    }

    fun isAvailable(): Boolean = client != null

    fun startAdvertising(displayName: String, mode: GameMode, playerCount: Int, maxPlayers: Int): Boolean {
        val c = client ?: run {
            _statusText.value = "Google Play Services unavailable — use Wi-Fi/Hotspot LAN"
            return false
        }
        if (!NearbyPermissions.hasAllConnectionPermissions(appContext)) {
            _statusText.value = "Grant Bluetooth & Nearby Wi-Fi permissions first"
            return false
        }
        stopDiscovery()
        isHostMode = true
        localEndpointName = displayName
        val advName = encodeEndpointName(displayName, mode, playerCount, maxPlayers)
        val options = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
        return try {
            c.startAdvertising(advName, SERVICE_ID, lifecycleCallback, options)
                .addOnSuccessListener {
                    _isAdvertising.value = true
                    _statusText.value = "Advertising via BT+WiFi Direct (P2P_STAR)"
                }
                .addOnFailureListener { e ->
                    _isAdvertising.value = false
                    _statusText.value = "BT+WiFi advertise failed: ${e.localizedMessage}"
                }
            true
        } catch (se: SecurityException) {
            _statusText.value = "Permission denied for BT+WiFi advertising"
            false
        } catch (t: Throwable) {
            _statusText.value = "BT+WiFi error: ${t.localizedMessage}"
            false
        }
    }

    fun startDiscovery(): Boolean {
        val c = client ?: run {
            _statusText.value = "Google Play Services unavailable — use Wi-Fi/Hotspot LAN"
            return false
        }
        if (!NearbyPermissions.hasAllConnectionPermissions(appContext)) {
            _statusText.value = "Grant Bluetooth & Nearby Wi-Fi permissions first"
            return false
        }
        isHostMode = false
        val options = DiscoveryOptions.Builder().setStrategy(Strategy.P2P_STAR).build()
        return try {
            c.startDiscovery(SERVICE_ID, discoveryCallback, options)
                .addOnSuccessListener {
                    _isDiscovering.value = true
                    _statusText.value = "Scanning nearby Bluetooth / Wi-Fi Direct..."
                }
                .addOnFailureListener { e ->
                    _isDiscovering.value = false
                    _statusText.value = "BT+WiFi scan failed: ${e.localizedMessage}"
                }
            true
        } catch (se: SecurityException) {
            _statusText.value = "Permission denied for BT+WiFi scanning"
            false
        } catch (t: Throwable) {
            _statusText.value = "BT+WiFi error: ${t.localizedMessage}"
            false
        }
    }

    fun connectToHost(endpointId: String, displayName: String): Boolean {
        val c = client ?: return false
        if (!NearbyPermissions.hasAllConnectionPermissions(appContext)) {
            _statusText.value = "Grant Bluetooth & Nearby Wi-Fi permissions first"
            return false
        }
        isHostMode = false
        localEndpointName = displayName
        return try {
            _statusText.value = "Requesting BT+WiFi connection..."
            c.requestConnection(displayName, endpointId, lifecycleCallback)
                .addOnFailureListener { e ->
                    _statusText.value = "BT+WiFi request failed: ${e.localizedMessage}"
                }
            true
        } catch (se: SecurityException) {
            _statusText.value = "Permission denied connecting via BT+WiFi"
            false
        } catch (t: Throwable) {
            _statusText.value = "BT+WiFi connect error: ${t.localizedMessage}"
            false
        }
    }

    fun sendControlEvent(encodedEvent: String, targetEndpointId: String? = null) {
        val c = client ?: return
        val targets = if (targetEndpointId != null) {
            listOf(targetEndpointId)
        } else {
            _connectedEndpointIds.value.toList()
        }
        if (targets.isEmpty()) return
        val payloadBytes = (CTRL_PREFIX + encodedEvent).toByteArray(StandardCharsets.UTF_8)
        runCatching {
            c.sendPayload(targets, Payload.fromBytes(payloadBytes))
        }
    }

    fun sendPoseBytes(rawBytes: ByteArray, excludeEndpointId: String? = null) {
        val c = client ?: return
        val targets = _connectedEndpointIds.value.filter { it != excludeEndpointId }
        if (targets.isEmpty()) return
        runCatching {
            c.sendPayload(targets, Payload.fromBytes(rawBytes))
        }
    }

    fun stopAdvertising() {
        runCatching { client?.stopAdvertising() }
        _isAdvertising.value = false
    }

    fun stopDiscovery() {
        runCatching { client?.stopDiscovery() }
        _isDiscovering.value = false
        _discoveredEndpoints.value = emptyList()
    }

    fun stopAll() {
        stopAdvertising()
        stopDiscovery()
        runCatching { client?.stopAllEndpoints() }
        _connectedEndpointIds.value = emptySet()
        endpointToName.clear()
    }

    fun release() {
        onControlEventReceived = null
        onPoseBytesReceived = null
        onPeerConnected = null
        onPeerDisconnected = null
        stopAll()
    }

    companion object {
        const val SERVICE_ID = "com.lightwars.ar.nearby"
        private const val CTRL_PREFIX = "CTRL|"

        private fun encodeEndpointName(
            hostName: String,
            mode: GameMode,
            playerCount: Int,
            maxPlayers: Int
        ): String {
            val safeName = hostName.replace("|", " ").take(18)
            return "LW|$safeName|${mode.name}|$playerCount|$maxPlayers"
        }

        private fun decodeEndpointName(endpointId: String, raw: String): DiscoveredHost {
            val p = raw.split("|")
            return if (p.size >= 5 && p[0] == "LW") {
                DiscoveredHost(
                    hostId = endpointId,
                    hostName = p[1],
                    hostAddress = endpointId,
                    tcpPort = 0,
                    udpPort = 0,
                    mode = GameMode.entries.firstOrNull { it.name == p[2] } ?: GameMode.TEAM_DEATHMATCH,
                    playerCount = p[3].toIntOrNull()?.coerceAtLeast(1) ?: 1,
                    maxPlayers = p[4].toIntOrNull()?.coerceAtLeast(2) ?: LanDefaults.MAX_PLAYERS,
                    source = DiscoverySource.NEARBY_BT_WIFI
                )
            } else {
                DiscoveredHost(
                    hostId = endpointId,
                    hostName = raw.ifBlank { "BT Arena" },
                    hostAddress = endpointId,
                    tcpPort = 0,
                    udpPort = 0,
                    mode = GameMode.TEAM_DEATHMATCH,
                    playerCount = 1,
                    maxPlayers = LanDefaults.MAX_PLAYERS,
                    source = DiscoverySource.NEARBY_BT_WIFI
                )
            }
        }
    }
}
