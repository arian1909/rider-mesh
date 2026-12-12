package id.touring.ridermesh.mesh

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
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
import java.io.OutputStream
import java.util.PriorityQueue
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Cross-OS BLE L2CAP Connection-Oriented Channel Bridge (Android <-> iPhone).
 *
 * Design rules:
 * - Android <-> Android continues using high-bandwidth Nearby Wi-Fi P2P_CLUSTER.
 * - iPhone <-> iPhone uses Apple MultipeerConnectivity (AWDL).
 * - BLE L2CAP CoC bridges ONLY cross-OS peers (`os == "I"` on Android), capped at
 *   [MAX_CROSS_OS_BRIDGES] = 2 closest-RSSI iPhones so 2.4 GHz Bluetooth never starves TWS audio.
 * - Uses explicit [ScanFilter] with [BRIDGE_SERVICE_UUID] so Android allows BLE scans while screen-off.
 */
class BleL2capBridge(
    context: Context,
    private val localNodeId: String,
    private val onBridgePeerConnected: (endpointId: String, peerNodeId: String, peerName: String) -> Unit = { _, _, _ -> },
    private val onBridgePeerDisconnected: (endpointId: String) -> Unit = {},
    private val onBridgePacketReceived: (endpointId: String, packetBytes: ByteArray) -> Unit = { _, _ -> }
) {
    companion object {
        val BRIDGE_SERVICE_UUID: UUID = UUID.fromString("72696465-726D-6573-6831-000000000001")
        val BRIDGE_META_CHAR_UUID: UUID = UUID.fromString("72696465-726D-6573-6831-000000000002")
        const val ENDPOINT_PREFIX = "ble:"
        const val MAX_CROSS_OS_BRIDGES = 2
        private const val META_PREFIX = "RM1"
        private const val LINK_STALE_TIMEOUT_MS = 12_000L
        private const val MAX_SEND_QUEUE_SIZE = 12
    }

    private data class RemoteMeta(
        val osCode: String,
        val psm: Int,
        val convoyId: String,
        val nodeId: String,
        val pinVerifier: String,
        val requiresPin: Boolean,
        val convoyName: String,
        val riderName: String,
        val rssi: Int,
        val lastSeenMs: Long
    )

    private data class QueuedOutgoingFrame(
        val priority: Int,
        val enqueuedMs: Long,
        val seqNum: Long,
        val framedBytes: ByteArray
    ) : Comparable<QueuedOutgoingFrame> {
        override fun compareTo(other: QueuedOutgoingFrame): Int {
            val byPrio = priority.compareTo(other.priority)
            return if (byPrio != 0) byPrio else seqNum.compareTo(other.seqNum)
        }
    }

    private class ActiveBridgeLink(
        val endpointId: String,
        val peerNodeId: String,
        val socket: BluetoothSocket,
        val outputStream: OutputStream,
        val readerJob: Job,
        var writerJob: Job? = null
    ) {
        val queueLock = Any()
        val sendQueue = PriorityQueue<QueuedOutgoingFrame>()
        @Volatile
        var lastRxMs: Long = System.currentTimeMillis()
        var nextQueueSeq: Long = 0L
    }

    private val appContext = context.applicationContext
    private val btManager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val btAdapter: BluetoothAdapter? get() = btManager?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeConvoy: ConvoyConfig? = null
    private var localRiderName: String = "Rider"

    private var serverSocket: BluetoothServerSocket? = null
    private var serverPsm: Int = 0
    private var acceptJob: Job? = null
    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var isScanning = false
    private var scanModeHighDuty = false
    private var isAdvertising = false
    private var watchdogJob: Job? = null

    private val seenByAddress = ConcurrentHashMap<String, RemoteMeta>()
    private val probingAddresses = ConcurrentHashMap<String, Long>()
    private val connectingAddresses = ConcurrentHashMap<String, Long>()
    private val activeLinks = ConcurrentHashMap<String, ActiveBridgeLink>()

    private val _discoveredConvoys = MutableStateFlow<List<DiscoveredConvoy>>(emptyList())
    val discoveredConvoys: StateFlow<List<DiscoveredConvoy>> = _discoveredConvoys.asStateFlow()

    val isL2capSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            isAdvertising = true
        }

        override fun onStartFailure(errorCode: Int) {
            isAdvertising = false
        }
    }

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            if (characteristic.uuid == BRIDGE_META_CHAR_UUID) {
                val fullBytes = buildMetadataBytes()
                val slice = if (offset >= fullBytes.size) ByteArray(0) else fullBytes.copyOfRange(offset, fullBytes.size)
                try {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
                } catch (_: SecurityException) {
                } catch (_: Exception) {
                }
            } else {
                try {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                } catch (_: Exception) {
                }
            }
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            handleScanResult(result)
        }

        override fun onBatchScanResults(results: MutableList<ScanResult>) {
            for (r in results) handleScanResult(r)
        }

        override fun onScanFailed(errorCode: Int) {
            isScanning = false
        }
    }

    @SuppressLint("MissingPermission")
    fun startPassiveLobbyScan() {
        if (activeConvoy != null || isScanning) return
        if (!isL2capSupported || btAdapter?.isEnabled != true) return
        startBleScan()
    }

    @SuppressLint("MissingPermission")
    fun refreshPassiveLobbyScan() {
        if (activeConvoy != null) return
        if (!isL2capSupported || btAdapter?.isEnabled != true) return
        stopBleScan()
        startBleScan()
    }

    @SuppressLint("MissingPermission")
    fun stopPassiveLobbyScan() {
        if (activeConvoy != null) return
        stopBleScan()
        seenByAddress.clear()
        _discoveredConvoys.value = emptyList()
    }

    @SuppressLint("MissingPermission")
    fun startConvoyBridge(config: ConvoyConfig, riderName: String) {
        activeConvoy = config
        localRiderName = riderName.ifBlank { "Rider" }
        if (!isL2capSupported || btAdapter?.isEnabled != true) return

        startL2capServer()
        startGattMetadataServer()
        startBleAdvertising()
        startBleScan()
        startWatchdog()
    }

    @SuppressLint("MissingPermission")
    fun stopConvoyBridge() {
        activeConvoy = null
        watchdogJob?.cancel()
        watchdogJob = null

        stopBleScan()
        stopBleAdvertising()
        stopGattMetadataServer()
        stopL2capServer()

        activeLinks.values.forEach { closeLinkQuietly(it) }
        activeLinks.clear()
        probingAddresses.clear()
        connectingAddresses.clear()
        seenByAddress.clear()
        _discoveredConvoys.value = emptyList()
    }

    fun sendBytesToEndpoints(endpointIds: Set<String>, packetBytes: ByteArray) {
        if (endpointIds.isEmpty() || activeLinks.isEmpty()) return
        val framed = L2capFrameCodec.encodeFrame(packetBytes)
        val pktType = if (packetBytes.size >= 3) packetBytes[2] else MeshPacket.TYPE_HEARTBEAT
        val rank = MeshPacket.priorityRank(pktType)
        val now = System.currentTimeMillis()

        for (epId in endpointIds) {
            val link = activeLinks[epId] ?: continue
            synchronized(link.queueLock) {
                // Drop stale voice/telemetry if BLE radio backs up instead of lagging seconds behind
                if (link.sendQueue.size >= MAX_SEND_QUEUE_SIZE) {
                    if (rank > 2) return@synchronized
                    val lowest = link.sendQueue.maxByOrNull { it.priority }
                    if (lowest != null && lowest.priority >= rank) {
                        link.sendQueue.remove(lowest)
                    } else {
                        return@synchronized
                    }
                }
                link.sendQueue.add(
                    QueuedOutgoingFrame(
                        priority = rank,
                        enqueuedMs = now,
                        seqNum = link.nextQueueSeq++,
                        framedBytes = framed
                    )
                )
                (link.queueLock as Object).notifyAll()
            }
        }
    }

    fun destroy() {
        stopConvoyBridge()
        scope.cancel()
    }

    @SuppressLint("MissingPermission")
    private fun startL2capServer() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        stopL2capServer()
        try {
            val srv = btAdapter?.listenUsingInsecureL2capChannel() ?: return
            serverSocket = srv
            serverPsm = srv.psm
            acceptJob = scope.launch {
                while (isActive) {
                    val socket = try {
                        srv.accept()
                    } catch (_: Exception) {
                        break
                    }
                    handleIncomingL2capSocket(socket)
                }
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun stopL2capServer() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        serverPsm = 0
    }

    @SuppressLint("MissingPermission")
    private fun startGattMetadataServer() {
        stopGattMetadataServer()
        try {
            val server = btManager?.openGattServer(appContext, gattServerCallback) ?: return
            val service = BluetoothGattService(BRIDGE_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            val metaChar = BluetoothGattCharacteristic(
                BRIDGE_META_CHAR_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            )
            service.addCharacteristic(metaChar)
            server.addService(service)
            gattServer = server
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopGattMetadataServer() {
        try {
            gattServer?.close()
        } catch (_: Exception) {
        }
        gattServer = null
    }

    @SuppressLint("MissingPermission")
    private fun startBleAdvertising() {
        if (isAdvertising) return
        try {
            val adv = btAdapter?.bluetoothLeAdvertiser ?: return
            advertiser = adv
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .setTimeout(0)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceUuid(ParcelUuid(BRIDGE_SERVICE_UUID))
                .build()
            val scanResponse = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .addServiceData(ParcelUuid(BRIDGE_SERVICE_UUID), byteArrayOf('A'.code.toByte()))
                .build()
            adv.startAdvertising(settings, data, scanResponse, advertiseCallback)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleAdvertising() {
        if (!isAdvertising) return
        try {
            advertiser?.stopAdvertising(advertiseCallback)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        isAdvertising = false
    }

    @SuppressLint("MissingPermission")
    private fun startBleScan() {
        if (isScanning) return
        try {
            val leScanner = btAdapter?.bluetoothLeScanner ?: return
            scanner = leScanner
            // Explicit ScanFilter is mandatory so Android keeps BLE scanning alive when screen turns off!
            val filters = listOf(
                ScanFilter.Builder()
                    .setServiceUuid(ParcelUuid(BRIDGE_SERVICE_UUID))
                    .build()
            )
            val highDuty = activeConvoy != null && activeLinks.isEmpty()
            scanModeHighDuty = highDuty
            val settings = ScanSettings.Builder()
                .setScanMode(if (highDuty) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_LOW_POWER)
                .build()
            leScanner.startScan(filters, settings, scanCallback)
            isScanning = true
        } catch (_: SecurityException) {
            isScanning = false
        } catch (_: Exception) {
            isScanning = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun reapplyScanModeIfNeeded() {
        if (!isScanning) return
        val desiredHighDuty = activeConvoy != null && activeLinks.isEmpty()
        if (desiredHighDuty != scanModeHighDuty) {
            stopBleScan()
            startBleScan()
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopBleScan() {
        if (!isScanning) return
        try {
            scanner?.stopScan(scanCallback)
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        isScanning = false
    }

    @SuppressLint("MissingPermission")
    private fun handleScanResult(result: ScanResult) {
        // Pure Android peers run over Wi-Fi Direct 5 GHz + UDP; skip BLE GATT probes toward Android
        val osTag = result.scanRecord?.getServiceData(ParcelUuid(BRIDGE_SERVICE_UUID))
        if (osTag != null && osTag.isNotEmpty() && osTag[0] == 'A'.code.toByte()) {
            return
        }
        val device = result.device ?: return
        val address = device.address ?: return
        val now = System.currentTimeMillis()

        val existing = seenByAddress[address]
        if (existing != null) {
            seenByAddress[address] = existing.copy(rssi = result.rssi, lastSeenMs = now)
            if (activeConvoy != null && existing.osCode == "I") {
                maybeConnectCrossOsIphone(device, existing)
            }
            return
        }

        val lastProbe = probingAddresses[address] ?: 0L
        if (now - lastProbe < 12_000L) return
        probingAddresses[address] = now

        try {
            device.connectGatt(
                appContext,
                false,
                object : BluetoothGattCallback() {
                    override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                        if (newState == BluetoothProfile.STATE_CONNECTED) {
                            try {
                                gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                                gatt.setPreferredPhy(
                                    BluetoothDevice.PHY_LE_2M_MASK,
                                    BluetoothDevice.PHY_LE_2M_MASK,
                                    BluetoothDevice.PHY_OPTION_NO_PREFERRED
                                )
                                gatt.discoverServices()
                            } catch (_: SecurityException) {
                                gatt.close()
                            }
                        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                            try {
                                gatt.close()
                            } catch (_: Exception) {
                            }
                        }
                    }

                    override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            gatt.close()
                            return
                        }
                        val charac = gatt.getService(BRIDGE_SERVICE_UUID)?.getCharacteristic(BRIDGE_META_CHAR_UUID)
                        if (charac == null) {
                            gatt.close()
                            return
                        }
                        try {
                            gatt.readCharacteristic(charac)
                        } catch (_: SecurityException) {
                            gatt.close()
                        }
                    }

                    @Suppress("DEPRECATION")
                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        status: Int
                    ) {
                        val raw = characteristic.value
                        if (status == BluetoothGatt.GATT_SUCCESS && raw != null) {
                            processReadMetadata(device, raw, result.rssi)
                        }
                        try {
                            gatt.disconnect()
                            gatt.close()
                        } catch (_: Exception) {
                        }
                    }

                    override fun onCharacteristicRead(
                        gatt: BluetoothGatt,
                        characteristic: BluetoothGattCharacteristic,
                        value: ByteArray,
                        status: Int
                    ) {
                        if (status == BluetoothGatt.GATT_SUCCESS) {
                            processReadMetadata(device, value, result.rssi)
                        }
                        try {
                            gatt.disconnect()
                            gatt.close()
                        } catch (_: Exception) {
                        }
                    }
                },
                BluetoothDevice.TRANSPORT_LE
            )
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun processReadMetadata(device: BluetoothDevice, bytes: ByteArray, rssi: Int) {
        val meta = parseMetadataBytes(bytes, rssi) ?: return
        if (meta.nodeId == localNodeId) return
        val address = device.address ?: return
        seenByAddress[address] = meta
        publishDiscoveredConvoys()

        if (activeConvoy != null && meta.osCode == "I") {
            maybeConnectCrossOsIphone(device, meta)
        }
    }

    @SuppressLint("MissingPermission")
    private fun maybeConnectCrossOsIphone(device: BluetoothDevice, meta: RemoteMeta) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val active = activeConvoy ?: return
        if (!meta.convoyId.equals(active.convoyId, ignoreCase = true)) return
        if (meta.pinVerifier != active.pinVerifier) return
        if (meta.psm <= 0) return

        val endpointId = "$ENDPOINT_PREFIX${meta.nodeId}"
        if (activeLinks.containsKey(endpointId)) return
        if (activeLinks.size >= MAX_CROSS_OS_BRIDGES) return

        val address = device.address ?: return
        val now = System.currentTimeMillis()
        // Symmetric tie-breaker: lower nodeId initiates immediately; higher waits 7s grace before fallback dial
        if (localNodeId > meta.nodeId && now - meta.lastSeenMs < 7_000L) return
        val lastAttempt = connectingAddresses[address] ?: 0L
        if (now - lastAttempt < 8_000L) return
        connectingAddresses[address] = now

        scope.launch {
            try {
                val socket = device.createInsecureL2capChannel(meta.psm)
                socket.connect()
                establishVerifiedLink(socket, active, expectedPeerNodeId = meta.nodeId, fallbackName = meta.riderName)
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            } finally {
                connectingAddresses.remove(address)
            }
        }
    }

    private fun handleIncomingL2capSocket(socket: BluetoothSocket) {
        val active = activeConvoy ?: run {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            return
        }
        if (activeLinks.size >= MAX_CROSS_OS_BRIDGES) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            return
        }
        scope.launch {
            establishVerifiedLink(socket, active, expectedPeerNodeId = null, fallbackName = "iPhone")
        }
    }

    private fun establishVerifiedLink(
        socket: BluetoothSocket,
        active: ConvoyConfig,
        expectedPeerNodeId: String?,
        fallbackName: String
    ) {
        try {
            val out = socket.outputStream
            val input = socket.inputStream

            // Send immediate BRIDGE_HELLO over L2CAP stream
            val helloPacket = MeshPacket(
                type = MeshPacket.TYPE_BRIDGE_HELLO,
                originNodeId = localNodeId,
                seqNum = 1,
                hopCount = 1,
                remainingTtl = 1,
                payload = MeshPacket.encodeBridgeHelloPayload(
                    convoyId = active.convoyId,
                    pinVerifier = active.pinVerifier,
                    requiresPin = active.isPinProtected,
                    convoyName = active.convoyName,
                    riderName = localRiderName
                )
            )
            synchronized(out) {
                out.write(L2capFrameCodec.encodeFrame(helloPacket.encode()))
                out.flush()
            }

            var verifiedEndpointId: String? = expectedPeerNodeId?.let { "$ENDPOINT_PREFIX$it" }
            var peerConfirmed = false

            val decoder = L2capFrameCodec.StreamDecoder { packetBytes ->
                val pkt = MeshPacket.decode(packetBytes) ?: return@StreamDecoder
                if (pkt.type == MeshPacket.TYPE_BRIDGE_HELLO) {
                    val hello = MeshPacket.decodeBridgeHelloPayload(pkt.payload) ?: return@StreamDecoder
                    if (!hello.convoyId.equals(active.convoyId, ignoreCase = true) ||
                        hello.pinVerifier != active.pinVerifier
                    ) {
                        throw SecurityException("Bridge PIN mismatch")
                    }
                    val epId = "$ENDPOINT_PREFIX${pkt.originNodeId}"
                    verifiedEndpointId = epId
                    if (!peerConfirmed) {
                        peerConfirmed = true
                        onBridgePeerConnected(epId, pkt.originNodeId, hello.riderName.ifBlank { fallbackName })
                    }
                } else if (peerConfirmed) {
                    verifiedEndpointId?.let { epId ->
                        onBridgePacketReceived(epId, packetBytes)
                    }
                }
            }

            val readerJob = scope.launch {
                val readBuf = ByteArray(1024)
                try {
                    while (isActive) {
                        val n = input.read(readBuf)
                        if (n <= 0) break
                        verifiedEndpointId?.let { epId -> activeLinks[epId]?.lastRxMs = System.currentTimeMillis() }
                        decoder.feed(readBuf, n)
                    }
                } catch (_: Exception) {
                } finally {
                    verifiedEndpointId?.let { teardownLink(it) }
                }
            }

            val finalEpId = verifiedEndpointId ?: "$ENDPOINT_PREFIX${socket.remoteDevice?.address ?: System.nanoTime()}"
            activeLinks[finalEpId]?.let { old -> closeLinkQuietly(old) }
            val newLink = ActiveBridgeLink(
                endpointId = finalEpId,
                peerNodeId = expectedPeerNodeId ?: "",
                socket = socket,
                outputStream = out,
                readerJob = readerJob
            )
            val writerJob = scope.launch {
                try {
                    while (isActive) {
                        val nextItem: QueuedOutgoingFrame? = synchronized(newLink.queueLock) {
                            while (newLink.sendQueue.isEmpty() && isActive) {
                                (newLink.queueLock as Object).wait(500L)
                            }
                            newLink.sendQueue.poll()
                        }
                        if (nextItem != null) {
                            val ageMs = System.currentTimeMillis() - nextItem.enqueuedMs
                            if (nextItem.priority == 1 && ageMs > 180L) {
                                continue // Drop expired audio frame instead of causing delayed burst
                            }
                            out.write(nextItem.framedBytes)
                            out.flush()
                        }
                    }
                } catch (_: Exception) {
                    teardownLink(finalEpId)
                }
            }
            newLink.writerJob = writerJob
            activeLinks[finalEpId] = newLink
            reapplyScanModeIfNeeded()
        } catch (_: Exception) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun teardownLink(endpointId: String) {
        val removed = activeLinks.remove(endpointId) ?: return
        closeLinkQuietly(removed)
        onBridgePeerDisconnected(endpointId)
    }

    private fun closeLinkQuietly(link: ActiveBridgeLink) {
        link.readerJob.cancel()
        link.writerJob?.cancel()
        synchronized(link.queueLock) {
            (link.queueLock as Object).notifyAll()
        }
        try {
            link.socket.close()
        } catch (_: Exception) {
        }
    }

    private fun startWatchdog() {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            while (isActive && activeConvoy != null) {
                delay(4_000L)
                if (activeConvoy == null) break
                val now = System.currentTimeMillis()
                // Close half-open dead BLE L2CAP sockets quickly so bridge recovers automatically
                val staleLinks = activeLinks.values.filter { now - it.lastRxMs > LINK_STALE_TIMEOUT_MS }
                for (stale in staleLinks) {
                    teardownLink(stale.endpointId)
                }
                seenByAddress.entries.removeIf { now - it.value.lastSeenMs > 25_000L }
                publishDiscoveredConvoys()
                if (!isAdvertising) startBleAdvertising()
                if (!isScanning) startBleScan() else reapplyScanModeIfNeeded()
            }
        }
    }

    private fun publishDiscoveredConvoys() {
        val now = System.currentTimeMillis()
        val list = seenByAddress.values
            .filter { now - it.lastSeenMs <= 25_000L }
            .groupBy { it.convoyId.uppercase() }
            .map { (_, group) ->
                val head = group.first()
                DiscoveredConvoy(
                    convoyId = head.convoyId,
                    convoyName = head.convoyName,
                    sampleRiderName = group.map { it.riderName }.distinct().joinToString(", ").take(36),
                    pinVerifier = head.pinVerifier,
                    requiresPin = head.requiresPin,
                    lastSeenMs = now
                )
            }
            .sortedBy { it.convoyName }
        _discoveredConvoys.value = list
    }

    private fun buildMetadataBytes(): ByteArray {
        val active = activeConvoy ?: return ByteArray(0)
        val safeName = active.convoyName.replace("|", " ").trim().take(20).ifBlank { "Touring" }
        val safeRider = localRiderName.replace("|", " ").trim().take(18).ifBlank { "Rider" }
        val pinFlag = if (active.isPinProtected) "1" else "0"
        return "$META_PREFIX|A|$serverPsm|${active.convoyId}|$localNodeId|${active.pinVerifier}|$pinFlag|$safeName|$safeRider"
            .toByteArray(Charsets.UTF_8)
    }

    private fun parseMetadataBytes(bytes: ByteArray, rssi: Int): RemoteMeta? {
        return try {
            val parts = String(bytes, Charsets.UTF_8).split("|")
            if (parts.size < 9 || parts[0] != META_PREFIX) return null
            RemoteMeta(
                osCode = parts[1].trim().uppercase(),
                psm = parts[2].toIntOrNull() ?: 0,
                convoyId = parts[3].trim().uppercase(),
                nodeId = MeshPacket.normalizeNodeId(parts[4]),
                pinVerifier = parts[5].trim(),
                requiresPin = parts[6] == "1",
                convoyName = parts[7].ifBlank { "Touring" },
                riderName = parts[8].ifBlank { "Rider" },
                rssi = rssi,
                lastSeenMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }
}
