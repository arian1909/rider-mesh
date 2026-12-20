package id.touring.ridermesh.mesh

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pGroup
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceInfo
import android.net.wifi.p2p.nsd.WifiP2pDnsSdServiceRequest
import android.os.Build
import android.os.Looper
import android.os.Process
import androidx.core.content.ContextCompat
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
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * Pure Wi-Fi Direct 5 GHz + UDP Unicast Relay Transport for Android <-> Android offline voice & mesh.
 *
 * Key engineering guarantees:
 * 1. Zero Bluetooth between Android phones: Android <-> Android discovery uses Wi-Fi P2P DNS-SD
 *    (`_konvox._tcp`), and voice/control packets flow strictly over the `p2p0` Wi-Fi Direct
 *    interface via UDP sockets (`192.168.49.x`). Bluetooth radio on Android stays completely free
 *    for the rider's TWS/helmet headset and the iPhone BLE L2CAP bridge (`BleL2capBridge`).
 * 2. Zero-Popup Auto-Join on Android 10+ (API 29+): Uses deterministic `DIRECT-KV-...` network
 *    names and WPA2 passphrases derived from `(convoyId, pinCode)` with `WifiP2pConfig.Builder`,
 *    preferring 5 GHz (`GROUP_OWNER_BAND_5GHZ`) with safe fallback to auto band if hardware lacks
 *    5 GHz Group Owner support.
 * 3. Automatic Backup Group Owner Failover: If the Road Captain uses an iPhone or rides out of
 *    range, the remaining Android devices automatically elect a deterministic backup Group Owner
 *    so the Android 5 GHz Wi-Fi Direct voice mesh stays connected.
 */
class WifiDirectMeshTransport(
    context: Context,
    rawLocalNodeId: String,
    private val onPeerConnected: (endpointId: String, peerNodeId: String, peerName: String) -> Unit = { _, _, _ -> },
    private val onPeerDisconnected: (endpointId: String) -> Unit = {},
    private val onPacketBytesReceived: (endpointId: String, bytes: ByteArray) -> Unit = { _, _ -> }
) {
    companion object {
        const val ENDPOINT_PREFIX = "wfd:"
        const val DNS_SD_SERVICE_TYPE = "_konvox._tcp"
        const val UDP_MESH_PORT = 39455

        private val CONTROL_MAGIC = byteArrayOf(0x57, 0x46, 0x44, 0x31) // "WFD1"
        internal const val CTRL_HELLO: Byte = 0x01
        internal const val CTRL_HELLO_ACK: Byte = 0x02
        internal const val CTRL_BYE: Byte = 0x03
        internal const val CTRL_SWITCH_BAND: Byte = 0x04

        enum class ActiveRadioBand {
            BAND_5_GHZ,
            BAND_24_GHZ
        }

        private const val UDP_KEEPALIVE_INTERVAL_MS = 1_400L
        private const val UDP_PEER_TIMEOUT_MS = 5_500L
        private const val BACKUP_HOST_BASE_WAIT_MS = 9_000L
        internal const val BAND_SWITCH_COOLDOWN_MS = 180_000L // 3 minutes anti-ping-pong dwell
        internal const val BAND_5G_DOWNGRADE_SUSTAIN_MS = 12_000L
        internal const val BAND_24G_UPGRADE_SUSTAIN_MS = 14_000L
        private const val BAND_SWITCH_GRACE_MS = 14_000L

        /**
         * Pure state-machine rule check for Adaptive Band Failover ("Don't break what works").
         */
        internal fun decideAdaptiveBandSwitch(
            currentBand: ActiveRadioBand,
            metrics: MeshRouter.BandQualityMetrics,
            nowMs: Long,
            lastSwitchMs: Long,
            sustainedDegradedSinceMs: Long
        ): ActiveRadioBand? {
            if (metrics.totalPeers <= 0) return null
            if (nowMs - lastSwitchMs < BAND_SWITCH_COOLDOWN_MS) return null
            // Majority vote (> 50% of active Wi-Fi Direct peers degraded) prevents 1 outlier breaking the pack
            if (metrics.degradedPeers * 2 <= metrics.totalPeers) return null

            val badDuration = if (sustainedDegradedSinceMs > 0L) (nowMs - sustainedDegradedSinceMs) else 0L
            return when (currentBand) {
                ActiveRadioBand.BAND_5_GHZ -> {
                    if (badDuration >= BAND_5G_DOWNGRADE_SUSTAIN_MS &&
                        (metrics.maxAudioLossPct >= 22 || metrics.avgRttMs >= 160)
                    ) {
                        ActiveRadioBand.BAND_24_GHZ
                    } else null
                }

                ActiveRadioBand.BAND_24_GHZ -> {
                    // Asymmetric rule: stay on 2.4 GHz if audio is already clean; only return to 5 GHz on heavy 2.4 GHz interference
                    if (badDuration >= BAND_24G_UPGRADE_SUSTAIN_MS &&
                        (metrics.avgRttMs >= 160 || metrics.maxAudioLossPct >= 22)
                    ) {
                        ActiveRadioBand.BAND_5_GHZ
                    } else null
                }
            }
        }

        /**
         * Generates an AOSP-valid Wi-Fi Direct SSID (`^DIRECT-[A-Za-z0-9]{2}.*`, <= 32 chars).
         */
        fun deriveNetworkName(convoyId: String): String {
            val upper = convoyId.trim().uppercase(Locale.US)
            val clean = upper.replace(Regex("[^A-Z0-9]"), "").ifBlank { "TR01" }.take(10)
            val hash4 = sha256Hex("KV-WFD-NET:$upper").take(4).uppercase(Locale.US)
            return "DIRECT-KV-$clean-$hash4"
        }

        /**
         * Derives a 16-character WPA2 passphrase (valid length 8..63) shared only by room members.
         */
        fun derivePassphrase(convoyId: String, pinCode: String): String {
            val upper = convoyId.trim().uppercase(Locale.US)
            val digest = sha256Hex("KV-WFD-PSK:$upper:${pinCode.trim()}")
            return "KV${digest.take(14)}"
        }

        /**
         * Standard Wi-Fi QR payload (`WIFI:T:WPA;S:...;P:...;;`) allowing an iPhone Camera
         * to optionally join this Android 5 GHz Wi-Fi Direct group directly over UDP.
         */
        fun wifiJoinQrPayload(config: ConvoyConfig): String {
            val ssid = deriveNetworkName(config.convoyId)
            val psk = derivePassphrase(config.convoyId, config.pinCode)
            return "WIFI:T:WPA;S:$ssid;P:$psk;;"
        }

        internal fun encodeControlFrame(
            kind: Byte,
            convoyId: String,
            pinVerifier: String,
            nodeId: String,
            riderName: String,
            frequencyMhz: Int = 0
        ): ByteArray {
            val safeName = riderName.replace("|", " ").trim().take(28)
            val body = "$convoyId|$pinVerifier|$nodeId|$safeName|$frequencyMhz".toByteArray(Charsets.UTF_8)
            return ByteArray(CONTROL_MAGIC.size + 1 + body.size).apply {
                System.arraycopy(CONTROL_MAGIC, 0, this, 0, CONTROL_MAGIC.size)
                this[CONTROL_MAGIC.size] = kind
                System.arraycopy(body, 0, this, CONTROL_MAGIC.size + 1, body.size)
            }
        }

        internal data class ControlFrame(
            val kind: Byte,
            val convoyId: String,
            val pinVerifier: String,
            val nodeId: String,
            val riderName: String,
            val frequencyMhz: Int
        )

        internal fun decodeControlFrame(bytes: ByteArray): ControlFrame? {
            if (bytes.size <= CONTROL_MAGIC.size + 1) return null
            for (i in CONTROL_MAGIC.indices) {
                if (bytes[i] != CONTROL_MAGIC[i]) return null
            }
            val kind = bytes[CONTROL_MAGIC.size]
            val text = String(bytes, CONTROL_MAGIC.size + 1, bytes.size - CONTROL_MAGIC.size - 1, Charsets.UTF_8)
            val parts = text.split("|")
            if (parts.size < 4) return null
            return ControlFrame(
                kind = kind,
                convoyId = parts[0],
                pinVerifier = parts[1],
                nodeId = MeshPacket.normalizeNodeId(parts[2]),
                riderName = parts[3].ifBlank { "Rider" },
                frequencyMhz = parts.getOrNull(4)?.toIntOrNull() ?: 0
            )
        }

        internal fun isControlFrame(bytes: ByteArray): Boolean {
            if (bytes.size < CONTROL_MAGIC.size) return false
            for (i in CONTROL_MAGIC.indices) {
                if (bytes[i] != CONTROL_MAGIC[i]) return false
            }
            return true
        }

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }

    val localNodeId: String = MeshPacket.normalizeNodeId(rawLocalNodeId)
    private val appContext = context.applicationContext
    private val wifiP2pManager = appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val udpSendExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Exception) {
            }
            r.run()
        }, "konvox-udp-tx").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }

    fun currentGroupFrequencyMhz(): Int = groupFrequencyMhz

    private data class UdpPeerState(
        val endpointId: String,
        val nodeId: String,
        var riderName: String,
        var address: InetAddress,
        var port: Int,
        var lastSeenMs: Long
    )

    private data class DiscoveredServiceRecord(
        val convoy: DiscoveredConvoy,
        val deviceAddress: String,
        val hostNodeId: String,
        val isCreatorHost: Boolean,
        val peerCount: Int
    )

    private val udpPeers = ConcurrentHashMap<String, UdpPeerState>() // endpointId -> state
    private val discoveredServices = ConcurrentHashMap<String, DiscoveredServiceRecord>() // deviceAddress -> record

    private val _discoveredConvoys = MutableStateFlow<List<DiscoveredConvoy>>(emptyList())
    val discoveredConvoys: StateFlow<List<DiscoveredConvoy>> = _discoveredConvoys.asStateFlow()

    private val _transportStatusText = MutableStateFlow("Siap Memindai Wi-Fi Direct 5GHz")
    val transportStatusText: StateFlow<String> = _transportStatusText.asStateFlow()

    val hardwareMeshCapabilityLabel: String by lazy {
        val wifiMgr = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val has5Ghz = try {
            wifiMgr?.is5GHzBandSupported == true
        } catch (_: Exception) {
            false
        }
        if (has5Ghz) {
            "Wi-Fi Direct 5 GHz + UDP (0% Bluetooth Antar-Android)"
        } else {
            "Wi-Fi Direct 2.4 GHz + UDP (0% Bluetooth Antar-Android)"
        }
    }

    @Volatile
    private var activeConvoy: ConvoyConfig? = null

    @Volatile
    private var localRiderName: String = "Rider"

    @Volatile
    private var actingAsHost: Boolean = false

    @Volatile
    private var isP2pEnabled: Boolean = true

    @Volatile
    private var isReceiverRegistered: Boolean = false

    @Volatile
    private var isLobbyScanning: Boolean = false

    @Volatile
    private var p2pConnected: Boolean = false

    @Volatile
    private var isGroupOwnerNow: Boolean = false

    @Volatile
    private var groupOwnerAddress: InetAddress? = null

    @Volatile
    private var groupFrequencyMhz: Int = 0

    @Volatile
    private var activeGroupNetworkName: String? = null

    @Volatile
    private var udpSocket: DatagramSocket? = null

    private var activeLocalService: WifiP2pDnsSdServiceInfo? = null
    private var activeServiceRequest: WifiP2pDnsSdServiceRequest? = null
    private var udpReceiveJob: Job? = null
    private var watchdogJob: Job? = null
    private var lobbyScanJob: Job? = null

    private var lastActionAttemptMs: Long = 0L
    private var lastBackupDnsProbeMs: Long = 0L
    private var lastHostMergeCheckMs: Long = 0L
    private var lastAdvertisedPeerCount: Int = -1
    private var hadGroupConnectionThisSession: Boolean = false
    private var lastDisconnectedMs: Long = 0L
    private var sessionStartMs: Long = 0L
    private var activeBand: ActiveRadioBand = ActiveRadioBand.BAND_5_GHZ
    private var hostBandStage: Int = 0 // 0 = 5745 MHz UNII-3, 1 = 5 GHz Band, 2 = 2.4 GHz Band, 3 = Auto
    private var lastBandSwitchMs: Long = 0L
    private var sustainedDegradedSinceMs: Long = 0L
    private var bandSwitchGraceUntilMs: Long = 0L
    private var bandSwitchingNoticeUntilMs: Long = 0L
    private var legacyConnectingAddress: String? = null

    private val p2pReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    isP2pEnabled = (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED)
                    updateStatusLabel()
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val p2pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_INFO, WifiP2pInfo::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_INFO)
                    }
                    if (p2pInfo?.groupFormed == true) {
                        queryConnectionAndGroupInfo()
                    } else {
                        handleGroupLost()
                    }
                }
            }
        }
    }

    fun startPassiveLobbyScan() {
        if (activeConvoy != null || isLobbyScanning) return
        if (!hasWifiDirectPermission()) return
        ensureInitialized()
        isLobbyScanning = true
        lobbyScanJob?.cancel()
        lobbyScanJob = scope.launch {
            while (isActive && isLobbyScanning && activeConvoy == null) {
                triggerDnsSdDiscoveryOnce()
                pruneStaleServices()
                delay(11_000L)
            }
        }
    }

    fun refreshLobbyScan() {
        if (activeConvoy != null) return
        if (!hasWifiDirectPermission()) return
        ensureInitialized()
        if (!isLobbyScanning) {
            startPassiveLobbyScan()
            return
        }
        pruneStaleServices()
        triggerDnsSdDiscoveryOnce()
    }

    fun stopPassiveLobbyScan() {
        isLobbyScanning = false
        lobbyScanJob?.cancel()
        lobbyScanJob = null
        clearServiceDiscoveryRequests()
        discoveredServices.clear()
        _discoveredConvoys.value = emptyList()
        if (activeConvoy == null) {
            unregisterReceiverSafe()
        }
    }

    @SuppressLint("MissingPermission")
    fun startConvoyMesh(config: ConvoyConfig, riderName: String) {
        stopConvoyMesh()
        activeConvoy = config
        localRiderName = riderName.ifBlank { "Rider" }
        actingAsHost = config.isCreator && !config.preferJoinExistingFirst
        activeBand = ActiveRadioBand.BAND_5_GHZ
        hostBandStage = 0
        hadGroupConnectionThisSession = false
        lastDisconnectedMs = 0L
        lastAdvertisedPeerCount = -1
        lastBandSwitchMs = 0L
        sustainedDegradedSinceMs = 0L
        bandSwitchGraceUntilMs = 0L
        bandSwitchingNoticeUntilMs = 0L
        sessionStartMs = System.currentTimeMillis()
        lastActionAttemptMs = 0L

        if (!hasWifiDirectPermission()) {
            _transportStatusText.value = "Izin Wi-Fi Direct belum aktif"
            return
        }

        ensureInitialized()
        registerReceiverSafe()
        setupDnsSdListeners()

        // Clear any leftover group from previous rides so we start fresh on target SSID/band
        val mgr = wifiP2pManager
        val ch = channel
        if (mgr == null || ch == null) {
            _transportStatusText.value = "Perangkat tidak mendukung Wi-Fi Direct"
            return
        }

        try {
            mgr.requestGroupInfo(ch) { existingGroup ->
                val expectedNet = deriveNetworkName(config.convoyId)
                if (existingGroup != null && existingGroup.networkName != expectedNet) {
                    try {
                        mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                            override fun onSuccess() = startRoleWorkflow(config)
                            override fun onFailure(reason: Int) = startRoleWorkflow(config)
                        })
                    } catch (_: SecurityException) {
                        startRoleWorkflow(config)
                    }
                } else if (existingGroup != null && existingGroup.networkName == expectedNet) {
                    queryConnectionAndGroupInfo()
                    startWatchdog()
                } else {
                    startRoleWorkflow(config)
                }
            }
        } catch (_: SecurityException) {
            _transportStatusText.value = "Izin Wi-Fi Direct ditolak"
        }
    }

    private fun startRoleWorkflow(config: ConvoyConfig) {
        if (activeConvoy?.convoyId != config.convoyId) return
        if (actingAsHost) {
            createHostGroup(config, bandStage = hostBandStage)
        } else {
            connectClientToHost(config)
        }
        startWatchdog()
    }

    fun sendBytesToEndpoints(endpointIds: Set<String>, bytes: ByteArray) {
        if (endpointIds.isEmpty()) return
        val sock = udpSocket ?: return
        val payloadCopy = bytes.copyOf()

        val targets: List<Pair<InetAddress, Int>> = if (isGroupOwnerNow) {
            endpointIds.mapNotNull { epId ->
                udpPeers[epId]?.let { it.address to it.port }
            }
        } else {
            val goAddr = groupOwnerAddress ?: return
            // Client sends all Wi-Fi Direct traffic straight to GO (192.168.49.1:UDP_MESH_PORT)
            if (endpointIds.any { it.startsWith(ENDPOINT_PREFIX) }) {
                listOf(goAddr to UDP_MESH_PORT)
            } else {
                emptyList()
            }
        }

        if (targets.isEmpty()) return
        val enqueuedMs = System.currentTimeMillis()
        val isAudioPacket = payloadCopy.size >= 3 && payloadCopy[2] == MeshPacket.TYPE_AUDIO_OPUS
        udpSendExecutor.execute {
            if (isAudioPacket && (System.currentTimeMillis() - enqueuedMs) > 120L) {
                return@execute
            }
            for ((addr, port) in targets) {
                try {
                    val pkt = DatagramPacket(payloadCopy, payloadCopy.size, addr, port)
                    sock.send(pkt)
                } catch (_: Exception) {
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    fun stopConvoyMesh() {
        val active = activeConvoy
        activeConvoy = null
        watchdogJob?.cancel()
        watchdogJob = null

        // Best-effort BYE notification over UDP before tearing down socket
        val sock = udpSocket
        if (active != null && sock != null) {
            val bye = encodeControlFrame(CTRL_BYE, active.convoyId, active.pinVerifier, localNodeId, localRiderName)
            val targets = if (isGroupOwnerNow) {
                udpPeers.values.map { it.address to it.port }
            } else {
                listOfNotNull(groupOwnerAddress?.let { it to UDP_MESH_PORT })
            }
            if (targets.isNotEmpty()) {
                udpSendExecutor.execute {
                    for ((addr, port) in targets) {
                        try {
                            sock.send(DatagramPacket(bye, bye.size, addr, port))
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }

        closeUdpLayerAndNotifyPeers()
        clearLocalDnsSdService()
        clearServiceDiscoveryRequests()

        val mgr = wifiP2pManager
        val ch = channel
        if (mgr != null && ch != null && hasWifiDirectPermission()) {
            try {
                mgr.cancelConnect(ch, null)
            } catch (_: Exception) {
            }
            try {
                mgr.removeGroup(ch, null)
            } catch (_: Exception) {
            }
        }

        p2pConnected = false
        isGroupOwnerNow = false
        groupOwnerAddress = null
        groupFrequencyMhz = 0
        activeGroupNetworkName = null
        legacyConnectingAddress = null
        discoveredServices.clear()
        if (!isLobbyScanning) {
            unregisterReceiverSafe()
        }
        updateStatusLabel()
    }

    fun destroy() {
        stopPassiveLobbyScan()
        stopConvoyMesh()
        unregisterReceiverSafe()
        udpSendExecutor.shutdownNow()
        scope.cancel()
    }

    private fun ensureInitialized() {
        val mgr = wifiP2pManager ?: return
        if (channel == null) {
            channel = mgr.initialize(appContext, Looper.getMainLooper()) {
                channel = null
            }
        }
        registerReceiverSafe()
        setupDnsSdListeners()
    }

    private fun registerReceiverSafe() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_DISCOVERY_CHANGED_ACTION)
        }
        try {
            ContextCompat.registerReceiver(appContext, p2pReceiver, filter, ContextCompat.RECEIVER_EXPORTED)
            isReceiverRegistered = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterReceiverSafe() {
        if (!isReceiverRegistered) return
        try {
            appContext.unregisterReceiver(p2pReceiver)
        } catch (_: Exception) {
        }
        isReceiverRegistered = false
    }

    @SuppressLint("MissingPermission")
    private fun setupDnsSdListeners() {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        try {
            mgr.setDnsSdResponseListeners(
                ch,
                { _, _, _ -> },
                { fullDomain, txtMap, srcDevice ->
                    if (!fullDomain.contains(DNS_SD_SERVICE_TYPE, ignoreCase = true)) return@setDnsSdResponseListeners
                    val convoyId = txtMap["id"]?.trim()?.uppercase(Locale.US) ?: return@setDnsSdResponseListeners
                    val peerNodeId = txtMap["nd"]?.trim()?.let { MeshPacket.normalizeNodeId(it) } ?: return@setDnsSdResponseListeners
                    if (peerNodeId == localNodeId) return@setDnsSdResponseListeners

                    val convoyName = txtMap["nm"]?.trim()?.ifBlank { "Touring" } ?: "Touring"
                    val pinVerifier = txtMap["pv"]?.trim() ?: ""
                    val requiresPin = txtMap["rq"] == "1"
                    val riderName = txtMap["rn"]?.trim()?.ifBlank { "Rider" } ?: "Rider"
                    val isCreatorHost = txtMap["cr"] == "1"
                    val peerCount = txtMap["pc"]?.toIntOrNull() ?: 0

                    val record = DiscoveredServiceRecord(
                        convoy = DiscoveredConvoy(
                            convoyId = convoyId,
                            convoyName = convoyName,
                            sampleRiderName = riderName,
                            pinVerifier = pinVerifier,
                            requiresPin = requiresPin,
                            lastSeenMs = System.currentTimeMillis()
                        ),
                        deviceAddress = srcDevice.deviceAddress ?: return@setDnsSdResponseListeners,
                        hostNodeId = peerNodeId,
                        isCreatorHost = isCreatorHost,
                        peerCount = peerCount
                    )
                    discoveredServices[record.deviceAddress] = record
                    publishDiscoveredConvoys()

                    // Android 8/9 fallback: connect using discovered MAC when API < 29
                    val active = activeConvoy
                    if (active != null &&
                        !actingAsHost &&
                        !p2pConnected &&
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        convoyId.equals(active.convoyId, ignoreCase = true) &&
                        pinVerifier == active.pinVerifier
                    ) {
                        connectLegacyDeviceAddress(record.deviceAddress)
                    }
                }
            )
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun createHostGroup(config: ConvoyConfig, bandStage: Int) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        if (!hasWifiDirectPermission()) return

        lastActionAttemptMs = System.currentTimeMillis()
        updateStatusLabel()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val cfgBuilder = WifiP2pConfig.Builder()
                    .setNetworkName(deriveNetworkName(config.convoyId))
                    .setPassphrase(derivePassphrase(config.convoyId, config.pinCode))
                    .enablePersistentMode(false)
                when (bandStage) {
                    0 -> cfgBuilder.setGroupOperatingFrequency(5745) // Long-range UNII-3 5 GHz channel 149
                    1 -> cfgBuilder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ)
                    2 -> {
                        activeBand = ActiveRadioBand.BAND_24_GHZ
                        cfgBuilder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_2GHZ)
                    }
                    else -> cfgBuilder.setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                }
                val p2pCfg = cfgBuilder.build()

                mgr.createGroup(ch, p2pCfg, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        if (bandStage <= 1) activeBand = ActiveRadioBand.BAND_5_GHZ
                        registerLocalDnsSdService(config)
                        scope.launch {
                            delay(450L)
                            queryConnectionAndGroupInfo()
                        }
                    }

                    override fun onFailure(reason: Int) {
                        if (bandStage < 3) {
                            val nextStage = bandStage + 1
                            hostBandStage = nextStage
                            scope.launch {
                                delay(350L)
                                if (activeConvoy?.convoyId == config.convoyId && actingAsHost) {
                                    createHostGroup(config, bandStage = nextStage)
                                }
                            }
                        }
                    }
                })
            } else {
                mgr.createGroup(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        registerLocalDnsSdService(config)
                        scope.launch {
                            delay(450L)
                            queryConnectionAndGroupInfo()
                        }
                    }

                    override fun onFailure(reason: Int) {
                    }
                })
            }
        } catch (_: SecurityException) {
        } catch (_: IllegalArgumentException) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectClientToHost(config: ConvoyConfig) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        if (!hasWifiDirectPermission()) return

        lastActionAttemptMs = System.currentTimeMillis()
        updateStatusLabel()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val p2pCfg = WifiP2pConfig.Builder()
                    .setNetworkName(deriveNetworkName(config.convoyId))
                    .setPassphrase(derivePassphrase(config.convoyId, config.pinCode))
                    .enablePersistentMode(false)
                    .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_AUTO)
                    .build()

                mgr.connect(ch, p2pCfg, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        updateStatusLabel()
                    }

                    override fun onFailure(reason: Int) {
                    }
                })
            } catch (_: SecurityException) {
            } catch (_: IllegalArgumentException) {
            }
        } else {
            // Android 8-9: trigger DNS-SD scan to locate GO deviceAddress
            val match = discoveredServices.values.firstOrNull {
                it.convoy.convoyId.equals(config.convoyId, ignoreCase = true) &&
                    it.convoy.pinVerifier == config.pinVerifier
            }
            if (match != null) {
                connectLegacyDeviceAddress(match.deviceAddress)
            } else {
                triggerDnsSdDiscoveryOnce()
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectLegacyDeviceAddress(deviceAddress: String) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        if (legacyConnectingAddress == deviceAddress) return
        legacyConnectingAddress = deviceAddress

        val cfg = WifiP2pConfig().apply {
            this.deviceAddress = deviceAddress
            wps.setup = WpsInfo.PBC
        }
        try {
            mgr.connect(ch, cfg, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    legacyConnectingAddress = null
                }

                override fun onFailure(reason: Int) {
                    legacyConnectingAddress = null
                }
            })
        } catch (_: SecurityException) {
            legacyConnectingAddress = null
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerLocalDnsSdService(config: ConvoyConfig) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        if (!hasWifiDirectPermission()) return

        clearLocalDnsSdService()
        val currentPeerCount = udpPeers.size
        lastAdvertisedPeerCount = currentPeerCount
        val txtRecord = mapOf(
            "id" to config.convoyId.uppercase(Locale.US).take(12),
            "nm" to config.convoyName.take(22),
            "pv" to config.pinVerifier.take(12),
            "rq" to if (config.isPinProtected) "1" else "0",
            "rn" to localRiderName.take(16),
            "nd" to localNodeId,
            "cr" to if (config.isCreator) "1" else "0",
            "pc" to currentPeerCount.toString()
        )
        val serviceInfo = WifiP2pDnsSdServiceInfo.newInstance(
            "kv_${localNodeId.take(4)}",
            DNS_SD_SERVICE_TYPE,
            txtRecord
        )
        activeLocalService = serviceInfo
        try {
            mgr.addLocalService(ch, serviceInfo, null)
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun clearLocalDnsSdService() {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        val existing = activeLocalService ?: return
        activeLocalService = null
        try {
            mgr.removeLocalService(ch, existing, null)
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun triggerDnsSdDiscoveryOnce() {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        if (!hasWifiDirectPermission()) return
        setupDnsSdListeners()
        clearServiceDiscoveryRequests()
        val req = WifiP2pDnsSdServiceRequest.newInstance()
        activeServiceRequest = req
        try {
            mgr.addServiceRequest(ch, req, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    try {
                        mgr.discoverServices(ch, null)
                    } catch (_: SecurityException) {
                    }
                }

                override fun onFailure(reason: Int) {
                }
            })
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun clearServiceDiscoveryRequests() {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        val existing = activeServiceRequest
        activeServiceRequest = null
        try {
            if (existing != null) {
                mgr.removeServiceRequest(ch, existing, null)
            } else {
                mgr.clearServiceRequests(ch, null)
            }
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun queryConnectionAndGroupInfo() {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        val active = activeConvoy ?: return
        if (!hasWifiDirectPermission()) return

        try {
            mgr.requestConnectionInfo(ch) { connInfo: WifiP2pInfo? ->
                if (connInfo == null || !connInfo.groupFormed) {
                    handleGroupLost()
                    return@requestConnectionInfo
                }
                val goAddr = connInfo.groupOwnerAddress
                val goFlag = connInfo.isGroupOwner

                try {
                    mgr.requestGroupInfo(ch) { group: WifiP2pGroup? ->
                        if (activeConvoy?.convoyId != active.convoyId) return@requestGroupInfo
                        val expectedNet = deriveNetworkName(active.convoyId)
                        // On API 29+, ignore foreign Wi-Fi Direct groups that don't match our room
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                            group != null &&
                            group.networkName != expectedNet
                        ) {
                            return@requestGroupInfo
                        }
                        if (group != null) {
                            activeGroupNetworkName = group.networkName
                            groupFrequencyMhz = readGroupFrequencyMhz(group)
                        }
                        if (goFlag && activeLocalService == null) {
                            registerLocalDnsSdService(active)
                        }
                        activateGroupAndUdpLayer(isGo = goFlag, goAddr = goAddr)
                    }
                } catch (_: SecurityException) {
                    activateGroupAndUdpLayer(isGo = goFlag, goAddr = goAddr)
                }
            }
        } catch (_: SecurityException) {
        }
    }

    private fun readGroupFrequencyMhz(group: WifiP2pGroup): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                group.frequency
            } catch (_: Exception) {
                0
            }
        } else {
            0
        }
    }

    private fun activateGroupAndUdpLayer(isGo: Boolean, goAddr: InetAddress?) {
        if (goAddr == null) return
        val changed = !p2pConnected || isGroupOwnerNow != isGo || groupOwnerAddress != goAddr
        p2pConnected = true
        hadGroupConnectionThisSession = true
        isGroupOwnerNow = isGo
        groupOwnerAddress = goAddr
        actingAsHost = isGo

        if (changed || udpSocket == null || udpSocket?.isClosed == true) {
            startUdpSocketLoop(isGo = isGo, goAddr = goAddr)
        }
        updateStatusLabel()
    }

    private fun handleGroupLost() {
        val wasConnected = p2pConnected
        p2pConnected = false
        isGroupOwnerNow = false
        groupOwnerAddress = null
        groupFrequencyMhz = 0
        activeGroupNetworkName = null
        if (wasConnected) {
            lastDisconnectedMs = System.currentTimeMillis()
            closeUdpLayerAndNotifyPeers()
        }
        updateStatusLabel()
    }

    private fun startUdpSocketLoop(isGo: Boolean, goAddr: InetAddress) {
        closeUdpLayerAndNotifyPeers()
        val active = activeConvoy ?: return

        udpReceiveJob = scope.launch(Dispatchers.IO) {
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            var localP2pAddr: Inet4Address? = null
            // Wait briefly for DHCP / P2P interface IPv4 to appear
            repeat(if (isGo) 6 else 16) {
                localP2pAddr = findLocalP2pIpv4()
                if (localP2pAddr != null) return@repeat
                delay(180L)
            }

            val socket = try {
                val bindAddr = localP2pAddr
                val sock = if (isGo) {
                    DatagramSocket(null).apply {
                        reuseAddress = true
                        if (bindAddr != null) {
                            bind(InetSocketAddress(bindAddr, UDP_MESH_PORT))
                        } else {
                            bind(InetSocketAddress(UDP_MESH_PORT))
                        }
                    }
                } else {
                    if (bindAddr != null) {
                        DatagramSocket(null).apply {
                            reuseAddress = true
                            bind(InetSocketAddress(bindAddr, 0))
                        }
                    } else {
                        DatagramSocket()
                    }
                }
                sock.receiveBufferSize = 262_144
                sock.sendBufferSize = 262_144
                // Mark packets with DSCP EF / IPTOS_LOWDELAY (0xB8) for Wi-Fi WMM AC_VO voice queue
                try {
                    sock.trafficClass = 0xB8
                } catch (_: Exception) {
                }
                sock
            } catch (_: Exception) {
                return@launch
            }

            udpSocket = socket

            // Kick off immediate HELLO from Client -> GO
            if (!isGo) {
                sendControlFrameNow(
                    socket = socket,
                    kind = CTRL_HELLO,
                    config = active,
                    targetAddr = goAddr,
                    targetPort = UDP_MESH_PORT
                )
            }

            val buf = ByteArray(4096)
            while (isActive && !socket.isClosed) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    socket.receive(packet)
                } catch (_: Exception) {
                    break
                }
                val len = packet.length
                if (len <= 0) continue
                val data = packet.data.copyOfRange(0, len)
                val senderAddr = packet.address ?: continue
                val senderPort = packet.port

                if (isControlFrame(data)) {
                    val ctrl = decodeControlFrame(data) ?: continue
                    if (ctrl.nodeId == localNodeId) continue
                    if (!ctrl.convoyId.equals(active.convoyId, ignoreCase = true) ||
                        ctrl.pinVerifier != active.pinVerifier
                    ) {
                        continue
                    }

                    val epId = "$ENDPOINT_PREFIX${ctrl.nodeId}"
                    when (ctrl.kind) {
                        CTRL_HELLO, CTRL_HELLO_ACK -> {
                            val now = System.currentTimeMillis()
                            val isNew = !udpPeers.containsKey(epId)
                            udpPeers[epId] = UdpPeerState(
                                endpointId = epId,
                                nodeId = ctrl.nodeId,
                                riderName = ctrl.riderName,
                                address = senderAddr,
                                port = senderPort,
                                lastSeenMs = now
                            )
                            if (ctrl.frequencyMhz > 0 && groupFrequencyMhz <= 0) {
                                groupFrequencyMhz = ctrl.frequencyMhz
                            }
                            if (isNew) {
                                scope.launch(Dispatchers.Main.immediate) {
                                    onPeerConnected(epId, ctrl.nodeId, ctrl.riderName)
                                    updateStatusLabel()
                                }
                            }
                            if (isGo && ctrl.kind == CTRL_HELLO) {
                                sendControlFrameNow(
                                    socket = socket,
                                    kind = CTRL_HELLO_ACK,
                                    config = active,
                                    targetAddr = senderAddr,
                                    targetPort = senderPort
                                )
                            }
                        }

                        CTRL_BYE -> {
                            if (udpPeers.remove(epId) != null) {
                                scope.launch(Dispatchers.Main.immediate) {
                                    onPeerDisconnected(epId)
                                    updateStatusLabel()
                                }
                            }
                        }

                        CTRL_SWITCH_BAND -> {
                            // GO is moving between 5 GHz <-> 2.4 GHz; pause backup failover so client tracks seamlessly
                            val now = System.currentTimeMillis()
                            val targetBand = if (ctrl.frequencyMhz in 2400..2500) {
                                ActiveRadioBand.BAND_24_GHZ
                            } else {
                                ActiveRadioBand.BAND_5_GHZ
                            }
                            activeBand = targetBand
                            bandSwitchGraceUntilMs = now + BAND_SWITCH_GRACE_MS
                            bandSwitchingNoticeUntilMs = now + 6_000L
                            sustainedDegradedSinceMs = 0L
                            scope.launch(Dispatchers.Main.immediate) {
                                updateStatusLabel()
                            }
                        }
                    }
                } else {
                    val matchedPeer = udpPeers.values.firstOrNull {
                        it.address == senderAddr && it.port == senderPort
                    } ?: udpPeers.values.firstOrNull {
                        it.address == senderAddr
                    }
                    if (matchedPeer != null) {
                        matchedPeer.lastSeenMs = System.currentTimeMillis()
                        onPacketBytesReceived(matchedPeer.endpointId, data)
                    } else if (!isGo && senderAddr == goAddr) {
                        // Even before HELLO_ACK arrives, forward valid room data via virtual GO endpoint if known
                        val goPeer = udpPeers.values.firstOrNull()
                        if (goPeer != null) {
                            goPeer.lastSeenMs = System.currentTimeMillis()
                            onPacketBytesReceived(goPeer.endpointId, data)
                        }
                    }
                }
            }
        }
    }

    private fun sendControlFrameNow(
        socket: DatagramSocket,
        kind: Byte,
        config: ConvoyConfig,
        targetAddr: InetAddress,
        targetPort: Int
    ) {
        val frame = encodeControlFrame(
            kind = kind,
            convoyId = config.convoyId,
            pinVerifier = config.pinVerifier,
            nodeId = localNodeId,
            riderName = localRiderName,
            frequencyMhz = groupFrequencyMhz
        )
        udpSendExecutor.execute {
            try {
                socket.send(DatagramPacket(frame, frame.size, targetAddr, targetPort))
            } catch (_: Exception) {
            }
        }
    }

    private fun closeUdpLayerAndNotifyPeers() {
        udpReceiveJob?.cancel()
        udpReceiveJob = null
        try {
            udpSocket?.close()
        } catch (_: Exception) {
        }
        udpSocket = null

        val disconnectedIds = udpPeers.keys.toList()
        udpPeers.clear()
        for (epId in disconnectedIds) {
            onPeerDisconnected(epId)
        }
    }

    private fun findLocalP2pIpv4(): Inet4Address? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback19249: Inet4Address? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val isP2pName = iface.name.startsWith("p2p", ignoreCase = true)
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val hostAddr = addr.hostAddress ?: ""
                        if (isP2pName && hostAddr.startsWith("192.168.49.")) {
                            return addr
                        }
                        if (isP2pName) {
                            return addr
                        }
                        if (hostAddr.startsWith("192.168.49.")) {
                            fallback19249 = addr
                        }
                    }
                }
            }
            fallback19249
        } catch (_: Exception) {
            null
        }
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && activeConvoy != null) {
                delay(1_400L)
                val active = activeConvoy ?: break
                val now = System.currentTimeMillis()

                // 1. Prune silent UDP peers cleanly
                val expired = udpPeers.values.filter { now - it.lastSeenMs > UDP_PEER_TIMEOUT_MS }
                for (peer in expired) {
                    if (udpPeers.remove(peer.endpointId) != null) {
                        onPeerDisconnected(peer.endpointId)
                        updateStatusLabel()
                    }
                }

                // 2. Keep Client -> GO UDP keepalive flowing over p2p0
                val sock = udpSocket
                val goAddr = groupOwnerAddress
                if (p2pConnected && !isGroupOwnerNow && sock != null && goAddr != null) {
                    sendControlFrameNow(
                        socket = sock,
                        kind = CTRL_HELLO,
                        config = active,
                        targetAddr = goAddr,
                        targetPort = UDP_MESH_PORT
                    )
                }

                // 3. Reconnect / Maintain P2P Group if not yet formed
                if (!p2pConnected) {
                    if (!actingAsHost &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        now - sessionStartMs >= 2_800L &&
                        now - lastBackupDnsProbeMs >= 6_000L &&
                        now - lastActionAttemptMs >= 2_000L
                    ) {
                        lastBackupDnsProbeMs = now
                        triggerDnsSdDiscoveryOnce()
                    }
                    if (!actingAsHost && shouldPromoteToBackupHost(active, now)) {
                        actingAsHost = true
                        clearServiceDiscoveryRequests()
                        createHostGroup(active, bandStage = hostBandStage)
                    } else if (now - lastActionAttemptMs >= 4_500L) {
                        if (actingAsHost) {
                            createHostGroup(active, bandStage = hostBandStage)
                        } else {
                            connectClientToHost(active)
                        }
                    }
                } else {
                    // 4. Refresh connection info periodically in case OS re-established silently
                    if (sock == null || sock.isClosed) {
                        queryConnectionAndGroupInfo()
                    }
                    // Keep advertised peerCount fresh so merging prefers the group with active riders
                    if (isGroupOwnerNow && udpPeers.size != lastAdvertisedPeerCount) {
                        registerLocalDnsSdService(active)
                    }
                    // 5. Split-brain auto-merge: throttle off-channel DNS-SD probes heavily while active voice peers are connected
                    val myCount = udpPeers.size
                    val probeInterval = if (myCount == 0) 5_500L else 45_000L
                    if (isGroupOwnerNow && (myCount == 0 || !active.isCreator) && now - lastHostMergeCheckMs >= probeInterval) {
                        lastHostMergeCheckMs = now
                        val superiorHost = discoveredServices.values.firstOrNull { other ->
                            other.convoy.convoyId.equals(active.convoyId, ignoreCase = true) &&
                                other.convoy.pinVerifier == active.pinVerifier &&
                                (now - other.convoy.lastSeenMs <= 22_000L) &&
                                (
                                    other.peerCount > myCount ||
                                        (other.peerCount == myCount && (
                                            (other.isCreatorHost && !active.isCreator) ||
                                                (other.isCreatorHost == active.isCreator && other.hostNodeId < localNodeId)
                                            ))
                                    )
                        }
                        if (superiorHost != null) {
                            stepDownBackupHostToClient(active)
                        } else {
                            triggerDnsSdDiscoveryOnce()
                        }
                    }
                }
            }
        }
    }

    /**
     * Evaluates adaptive Wi-Fi Direct band steering (5 GHz <-> 2.4 GHz) from live MeshRouter metrics.
     */
    fun evaluateSmartBandFailover(metrics: MeshRouter.BandQualityMetrics) {
        val active = activeConvoy ?: return
        if (!p2pConnected || !isGroupOwnerNow) {
            sustainedDegradedSinceMs = 0L
            return
        }
        val now = System.currentTimeMillis()
        val majorityDegraded = metrics.totalPeers > 0 &&
            (metrics.degradedPeers * 2 > metrics.totalPeers) &&
            (metrics.maxAudioLossPct >= 22 || metrics.avgRttMs >= 160)

        if (!majorityDegraded) {
            sustainedDegradedSinceMs = 0L
            return
        }
        if (sustainedDegradedSinceMs == 0L) {
            sustainedDegradedSinceMs = now
        }

        val nextBand = decideAdaptiveBandSwitch(
            currentBand = activeBand,
            metrics = metrics,
            nowMs = now,
            lastSwitchMs = lastBandSwitchMs,
            sustainedDegradedSinceMs = sustainedDegradedSinceMs
        ) ?: return

        triggerCoordinatedBandSwitch(active, nextBand)
    }

    @SuppressLint("MissingPermission")
    private fun triggerCoordinatedBandSwitch(active: ConvoyConfig, nextBand: ActiveRadioBand) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        val sock = udpSocket
        val now = System.currentTimeMillis()

        lastBandSwitchMs = now
        sustainedDegradedSinceMs = 0L
        activeBand = nextBand
        hostBandStage = if (nextBand == ActiveRadioBand.BAND_24_GHZ) 2 else 0
        bandSwitchingNoticeUntilMs = now + 6_000L
        updateStatusLabel()

        val freqHint = if (nextBand == ActiveRadioBand.BAND_24_GHZ) 2437 else 5745
        val switchFrame = encodeControlFrame(
            kind = CTRL_SWITCH_BAND,
            convoyId = active.convoyId,
            pinVerifier = active.pinVerifier,
            nodeId = localNodeId,
            riderName = localRiderName,
            frequencyMhz = freqHint
        )
        val targets = udpPeers.values.map { it.address to it.port }

        scope.launch {
            // Burst CTRL_SWITCH_BAND 3x so all clients hold off backup election and jump smoothly
            if (sock != null && targets.isNotEmpty()) {
                repeat(3) {
                    udpSendExecutor.execute {
                        for ((addr, port) in targets) {
                            try {
                                sock.send(DatagramPacket(switchFrame, switchFrame.size, addr, port))
                            } catch (_: Exception) {
                            }
                        }
                    }
                    delay(50L)
                }
            }
            delay(200L)
            if (activeConvoy?.convoyId != active.convoyId) return@launch

            clearLocalDnsSdService()
            handleGroupLost()
            try {
                mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                    override fun onSuccess() {
                        if (activeConvoy?.convoyId == active.convoyId) {
                            createHostGroup(active, bandStage = hostBandStage)
                        }
                    }

                    override fun onFailure(reason: Int) {
                        if (activeConvoy?.convoyId == active.convoyId) {
                            createHostGroup(active, bandStage = hostBandStage)
                        }
                    }
                })
            } catch (_: SecurityException) {
            }
        }
    }

    /**
     * Promotes a client to Wi-Fi Direct Group Owner cleanly:
     * - If rejoining an existing room as returning creator (`preferJoinExistingFirst`), wait 5s first
     *   to connect straight to a remaining backup host before spinning up a new group.
     * - If an active host dropped mid-ride (`hadGroupConnectionThisSession`), fail over fast (~3-5s)
     *   so remaining riders stay connected and visible in Lobby scans.
     */
    private fun shouldPromoteToBackupHost(active: ConvoyConfig, now: Long): Boolean {
        if (now < bandSwitchGraceUntilMs) return false
        if (active.isCreator && !active.preferJoinExistingFirst) return true

        val refStart = maxOf(sessionStartMs, lastDisconnectedMs)
        val requiredWaitMs = when {
            active.isCreator -> 5_000L
            hadGroupConnectionThisSession -> 3_000L + (abs(localNodeId.hashCode()) % 4) * 750L
            else -> BACKUP_HOST_BASE_WAIT_MS + (abs(localNodeId.hashCode()) % 5) * 1_500L
        }
        if (now - refStart < requiredWaitMs) return false

        val matchingHost = discoveredServices.values.firstOrNull {
            it.convoy.convoyId.equals(active.convoyId, ignoreCase = true) &&
                it.convoy.pinVerifier == active.pinVerifier &&
                (now - it.convoy.lastSeenMs <= 22_000L) &&
                (it.peerCount > 0 || it.isCreatorHost || it.hostNodeId < localNodeId)
        }
        return matchingHost == null
    }

    @SuppressLint("MissingPermission")
    private fun stepDownBackupHostToClient(active: ConvoyConfig) {
        val mgr = wifiP2pManager ?: return
        val ch = channel ?: return
        actingAsHost = false
        lastDisconnectedMs = System.currentTimeMillis()
        clearLocalDnsSdService()
        handleGroupLost()
        try {
            mgr.removeGroup(ch, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    if (activeConvoy?.convoyId == active.convoyId) {
                        connectClientToHost(active)
                    }
                }

                override fun onFailure(reason: Int) {
                    if (activeConvoy?.convoyId == active.convoyId) {
                        connectClientToHost(active)
                    }
                }
            })
        } catch (_: SecurityException) {
        }
    }

    private fun pruneStaleServices() {
        val now = System.currentTimeMillis()
        discoveredServices.entries.removeIf { now - it.value.convoy.lastSeenMs > 35_000L }
        publishDiscoveredConvoys()
    }

    private fun publishDiscoveredConvoys() {
        val grouped = discoveredServices.values
            .map { it.convoy }
            .groupBy { it.convoyId.uppercase(Locale.US) }
            .map { (_, items) ->
                val head = items.first()
                head.copy(sampleRiderName = items.joinToString(", ") { it.sampleRiderName }.take(36))
            }
            .sortedBy { it.convoyName }
        _discoveredConvoys.value = grouped
    }

    private fun hasWifiDirectPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val nearbyWifi = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.NEARBY_WIFI_DEVICES
            ) == PackageManager.PERMISSION_GRANTED
            if (nearbyWifi) return true
        }
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun updateStatusLabel() {
        val active = activeConvoy
        if (active == null) {
            _transportStatusText.value = "Wi-Fi Direct Nonaktif"
            return
        }
        if (!isP2pEnabled) {
            _transportStatusText.value = "Menunggu Wi-Fi Aktif..."
            return
        }
        val count = udpPeers.size
        val bandLabel = when {
            groupFrequencyMhz >= 4900 -> "5 GHz (${groupFrequencyMhz} MHz)"
            groupFrequencyMhz > 0 -> "2.4 GHz (${groupFrequencyMhz} MHz)"
            activeBand == ActiveRadioBand.BAND_24_GHZ -> "2.4 GHz"
            else -> "5 GHz"
        }
        val now = System.currentTimeMillis()
        _transportStatusText.value = when {
            now < bandSwitchingNoticeUntilMs -> "Smart Switch ke $bandLabel..."
            !p2pConnected && actingAsHost -> "Menyiapkan Grup Wi-Fi Direct $bandLabel..."
            !p2pConnected -> "Menghubungkan ke Grup Road Captain..."
            count == 0 && isGroupOwnerNow -> "Wi-Fi Direct $bandLabel Siap (Menunggu Rider)"
            count == 0 -> "Terhubung Wi-Fi Direct $bandLabel (Sync Rider...)"
            else -> "Wi-Fi Direct $bandLabel • $count Rider"
        }
    }
}
