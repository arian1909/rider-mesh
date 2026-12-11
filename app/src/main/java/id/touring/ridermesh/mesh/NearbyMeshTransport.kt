package id.touring.ridermesh.mesh

import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.DiscoveredConvoy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

/**
 * Masterless P2P_CLUSTER Offline Mesh Transport powered by Google Nearby Connections.
 *
 * Key engineering features for motorcycle convoys:
 * 1. Masterless Any-to-Any Topology: Every phone simultaneously advertises AND discovers with the
 *    convoy token. Even if the room creator leaves or lags behind, remaining riders stay connected
 *    and sub-clusters split & auto-merge automatically!
 * 2. Zero-Popup Silent Rejoin: Connection validation uses cryptographic [pinVerifier] inside the
 *    endpoint handshake and calls [acceptConnection] programmatically—0 OS confirmation dialogs!
 * 3. Deterministic Lexicographical Tie-Breaker: `localNodeId < peerNodeId` initiates immediately,
 *    while the higher ID waits 3.5s + jitter before fallback dialing—eliminating dual-dial collisions.
 */
class NearbyMeshTransport(
    context: Context,
    val localNodeId: String,
    private val onPeerConnected: (endpointId: String, peerNodeId: String, peerName: String) -> Unit,
    private val onPeerDisconnected: (endpointId: String) -> Unit,
    private val onPacketBytesReceived: (endpointId: String, bytes: ByteArray) -> Unit
) {
    companion object {
        const val SERVICE_ID = "id.touring.ridermesh.offline.v1"
        private const val ENDPOINT_PREFIX = "RM1"
    }

    private val appContext = context.applicationContext
    private val connectionsClient = Nearby.getConnectionsClient(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var activeConvoy: ConvoyConfig? = null
    private var localRiderName: String = "Rider"
    private var isAdvertising = false
    private var isDiscovering = false
    private var watchdogJob: Job? = null

    private data class EndpointMeta(
        val convoyId: String,
        val nodeId: String,
        val pinVerifier: String,
        val requiresPin: Boolean,
        val convoyName: String,
        val riderName: String
    )

    private val seenEndpoints = ConcurrentHashMap<String, EndpointMeta>()
    private val connectedEndpoints = ConcurrentHashMap<String, EndpointMeta>()
    private val pendingDialEndpoints = ConcurrentHashMap<String, Long>()

    private val _discoveredConvoys = MutableStateFlow<List<DiscoveredConvoy>>(emptyList())
    val discoveredConvoys: StateFlow<List<DiscoveredConvoy>> = _discoveredConvoys.asStateFlow()

    private val _transportStatusText = MutableStateFlow("Siap Memindai Rombongan")
    val transportStatusText: StateFlow<String> = _transportStatusText.asStateFlow()

    val hardwareMeshCapabilityLabel: String by lazy {
        val wifiMgr = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val has5Ghz = try {
            wifiMgr?.is5GHzBandSupported == true
        } catch (_: Exception) {
            false
        }
        val hasAware = appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_AWARE)
        when {
            has5Ghz && hasAware -> "Mesh 5GHz + Wi-Fi Aware (Optimal)"
            has5Ghz -> "Mesh Wi-Fi Direct 5GHz (Bebas Gangguan TWS)"
            else -> "Mesh P2P Cluster Standar (2.4GHz + BLE)"
        }
    }

    private val payloadCallback = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type == Payload.Type.BYTES) {
                val bytes = payload.asBytes() ?: return
                onPacketBytesReceived(endpointId, bytes)
            }
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            // Discrete BYTES payloads require no progress tracking
        }
    }

    private val connectionLifecycleCallback = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, connectionInfo: ConnectionInfo) {
            val active = activeConvoy
            val meta = parseEndpointName(connectionInfo.endpointName) ?: seenEndpoints[endpointId]

            if (active == null || meta == null) {
                connectionsClient.rejectConnection(endpointId)
                pendingDialEndpoints.remove(endpointId)
                return
            }

            // Silent cryptographic PIN verification: ZERO user popups while riding!
            if (!meta.convoyId.equals(active.convoyId, ignoreCase = true) ||
                meta.pinVerifier != active.pinVerifier
            ) {
                connectionsClient.rejectConnection(endpointId)
                pendingDialEndpoints.remove(endpointId)
                return
            }

            seenEndpoints[endpointId] = meta
            connectionsClient.acceptConnection(endpointId, payloadCallback)
                .addOnFailureListener {
                    pendingDialEndpoints.remove(endpointId)
                }
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            pendingDialEndpoints.remove(endpointId)
            val meta = seenEndpoints[endpointId]

            when (result.status.statusCode) {
                ConnectionsStatusCodes.STATUS_OK -> {
                    if (meta != null) {
                        // Prevent duplicate dual-endpoint link to exact same nodeId
                        val existingSameNode = connectedEndpoints.entries.firstOrNull {
                            it.key != endpointId && it.value.nodeId == meta.nodeId
                        }
                        if (existingSameNode != null) {
                            if (localNodeId < meta.nodeId) {
                                connectionsClient.disconnectFromEndpoint(existingSameNode.key)
                                connectedEndpoints.remove(existingSameNode.key)
                            }
                        }
                        connectedEndpoints[endpointId] = meta
                        onPeerConnected(endpointId, meta.nodeId, meta.riderName)
                        updateStatusLabel()
                    }
                }
                ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT -> {
                    if (meta != null) {
                        connectedEndpoints[endpointId] = meta
                        onPeerConnected(endpointId, meta.nodeId, meta.riderName)
                        updateStatusLabel()
                    }
                }
                else -> {
                    // Will auto-retry on next watchdog cycle if peer is still nearby
                }
            }
        }

        override fun onDisconnected(endpointId: String) {
            pendingDialEndpoints.remove(endpointId)
            connectedEndpoints.remove(endpointId)
            onPeerDisconnected(endpointId)
            updateStatusLabel()

            // Schedule fast background auto-rejoin attempt if peer is still visible
            val meta = seenEndpoints[endpointId]
            if (activeConvoy != null && meta != null) {
                scope.launch {
                    delay(1200L + Random.nextLong(200L, 700L))
                    considerDialingEndpoint(endpointId, meta)
                }
            }
        }
    }

    private val endpointDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val meta = parseEndpointName(info.endpointName) ?: return
            if (meta.nodeId == localNodeId) return

            seenEndpoints[endpointId] = meta
            refreshDiscoveredConvoysList()

            if (activeConvoy != null) {
                considerDialingEndpoint(endpointId, meta)
            }
        }

        override fun onEndpointLost(endpointId: String) {
            seenEndpoints.remove(endpointId)
            refreshDiscoveredConvoysList()
        }
    }

    /**
     * Starts passive lobby scan so friends at the rest area immediately see nearby convoys without typing!
     */
    fun startPassiveLobbyScan() {
        if (activeConvoy != null) return
        ensureDiscovering()
    }

    fun stopPassiveLobbyScan() {
        if (activeConvoy != null) return
        stopDiscoveryInternal()
    }

    /**
     * Joins or hosts a Masterless Convoy Mesh session.
     */
    fun startConvoyMesh(config: ConvoyConfig, riderDisplayName: String) {
        activeConvoy = config
        localRiderName = riderDisplayName.ifBlank { "Rider" }

        // Restart advertising & discovery cleanly with the convoy identity
        stopAdvertisingInternal()
        ensureAdvertising()
        ensureDiscovering()

        // Immediately connect to any matching convoy peers already discovered in the lobby!
        for ((epId, meta) in seenEndpoints) {
            considerDialingEndpoint(epId, meta)
        }

        startSelfHealingWatchdog()
        updateStatusLabel()
    }

    fun stopConvoyMesh() {
        activeConvoy = null
        watchdogJob?.cancel()
        watchdogJob = null
        pendingDialEndpoints.clear()
        connectedEndpoints.clear()
        seenEndpoints.clear()
        _discoveredConvoys.value = emptyList()

        stopAdvertisingInternal()
        stopDiscoveryInternal()
        try {
            connectionsClient.stopAllEndpoints()
        } catch (_: Exception) {
        }
        _transportStatusText.value = "Mesh Nonaktif"
    }

    fun sendBytesToEndpoints(endpointIds: Set<String>, bytes: ByteArray) {
        if (endpointIds.isEmpty()) return
        val activeTargets = endpointIds.filter { connectedEndpoints.containsKey(it) }
        if (activeTargets.isEmpty()) return

        val payload = Payload.fromBytes(bytes)
        connectionsClient.sendPayload(activeTargets, payload)
    }

    fun destroy() {
        stopConvoyMesh()
        scope.cancel()
    }

    private fun startSelfHealingWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && activeConvoy != null) {
                delay(4_500L)
                if (activeConvoy == null) break

                // 1. Ensure radios keep advertising & discovering even after screen-off / handover
                if (!isAdvertising) ensureAdvertising()
                if (!isDiscovering) ensureDiscovering()

                // 2. Clean stale pending dials (>8s) and heal missing peer links
                val now = System.currentTimeMillis()
                pendingDialEndpoints.entries.removeIf { now - it.value > 8_000L }

                for ((epId, meta) in seenEndpoints) {
                    considerDialingEndpoint(epId, meta)
                }
            }
        }
    }

    private fun considerDialingEndpoint(endpointId: String, meta: EndpointMeta) {
        val active = activeConvoy ?: return
        if (!meta.convoyId.equals(active.convoyId, ignoreCase = true)) return
        if (meta.pinVerifier != active.pinVerifier) return
        if (meta.nodeId == localNodeId) return

        // Already connected to this exact peer node?
        if (connectedEndpoints.values.any { it.nodeId == meta.nodeId }) return
        if (pendingDialEndpoints.containsKey(endpointId)) return

        // Deterministic Tie-Breaker: smaller nodeId dials immediately; larger waits 3.5s fallback
        if (localNodeId < meta.nodeId) {
            dialEndpointNow(endpointId)
        } else {
            scope.launch {
                delay(3_400L + Random.nextLong(150L, 850L))
                if (activeConvoy != null &&
                    !connectedEndpoints.values.any { it.nodeId == meta.nodeId } &&
                    !pendingDialEndpoints.containsKey(endpointId)
                ) {
                    dialEndpointNow(endpointId)
                }
            }
        }
    }

    private fun dialEndpointNow(endpointId: String) {
        val active = activeConvoy ?: return
        if (connectedEndpoints.containsKey(endpointId)) return
        pendingDialEndpoints[endpointId] = System.currentTimeMillis()

        val myEndpointHeader = buildEndpointName(active, localRiderName)
        connectionsClient.requestConnection(
            myEndpointHeader,
            endpointId,
            connectionLifecycleCallback
        ).addOnFailureListener { err ->
            pendingDialEndpoints.remove(endpointId)
            if (err.message?.contains("8003") == true) {
                // STATUS_ALREADY_CONNECTED_TO_ENDPOINT
                val meta = seenEndpoints[endpointId]
                if (meta != null) {
                    connectedEndpoints[endpointId] = meta
                    onPeerConnected(endpointId, meta.nodeId, meta.riderName)
                }
            }
        }
    }

    private fun ensureAdvertising() {
        val active = activeConvoy ?: return
        if (isAdvertising) return

        val endpointName = buildEndpointName(active, localRiderName)
        val options = AdvertisingOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        isAdvertising = true
        connectionsClient.startAdvertising(
            endpointName,
            SERVICE_ID,
            connectionLifecycleCallback,
            options
        ).addOnFailureListener {
            isAdvertising = false
        }
    }

    private fun stopAdvertisingInternal() {
        if (!isAdvertising) return
        try {
            connectionsClient.stopAdvertising()
        } catch (_: Exception) {
        }
        isAdvertising = false
    }

    private fun ensureDiscovering() {
        if (isDiscovering) return
        val options = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        isDiscovering = true
        connectionsClient.startDiscovery(
            SERVICE_ID,
            endpointDiscoveryCallback,
            options
        ).addOnFailureListener {
            isDiscovering = false
        }
    }

    private fun stopDiscoveryInternal() {
        if (!isDiscovering) return
        try {
            connectionsClient.stopDiscovery()
        } catch (_: Exception) {
        }
        isDiscovering = false
    }

    private fun refreshDiscoveredConvoysList() {
        val now = System.currentTimeMillis()
        val grouped = seenEndpoints.values
            .groupBy { it.convoyId.uppercase() }
            .map { (_, members) ->
                val first = members.first()
                DiscoveredConvoy(
                    convoyId = first.convoyId,
                    convoyName = first.convoyName,
                    sampleRiderName = members.joinToString(", ") { it.riderName }.take(36),
                    pinVerifier = first.pinVerifier,
                    requiresPin = first.requiresPin,
                    lastSeenMs = now
                )
            }
            .sortedBy { it.convoyName }

        _discoveredConvoys.value = grouped
    }

    private fun updateStatusLabel() {
        val directCount = connectedEndpoints.size
        _transportStatusText.value = when {
            activeConvoy == null -> "Siap Memindai"
            directCount == 0 -> "Mencari Teman Rombongan di Sekitar..."
            else -> "Offline Mesh Aktif • $directCount Koneksi Langsung"
        }
    }

    private fun buildEndpointName(config: ConvoyConfig, riderName: String): String {
        val safeConvoy = config.convoyName.replace("|", " ").trim().take(20).ifBlank { "Touring" }
        val safeRider = riderName.replace("|", " ").trim().take(18).ifBlank { "Rider" }
        val pinFlag = if (config.isPinProtected) "1" else "0"
        return "$ENDPOINT_PREFIX|${config.convoyId}|$localNodeId|${config.pinVerifier}|$pinFlag|$safeConvoy|$safeRider"
    }

    private fun parseEndpointName(raw: String): EndpointMeta? {
        val parts = raw.split("|")
        if (parts.size < 7 || parts[0] != ENDPOINT_PREFIX) return null
        return EndpointMeta(
            convoyId = parts[1],
            nodeId = MeshPacket.normalizeNodeId(parts[2]),
            pinVerifier = parts[3],
            requiresPin = parts[4] == "1",
            convoyName = parts[5].ifBlank { "Touring" },
            riderName = parts[6].ifBlank { "Rider" }
        )
    }
}
