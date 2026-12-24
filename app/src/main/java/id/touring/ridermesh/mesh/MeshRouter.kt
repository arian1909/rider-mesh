package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer
import id.touring.ridermesh.model.RiderStatusBanner
import id.touring.ridermesh.model.SosAlertEvent
import id.touring.ridermesh.model.SosStateType

/**
 * Stateless Dual-Path Managed-Flooding Mesh Router & Convoy Presence Tracker.
 *
 * - Voice (0x01 Opus) flows EXCLUSIVELY over local 100% offline mesh links.
 * - Non-voice telemetry/safety (0x02, 0x05, 0x07, 0x08, 0x09, 0x0C) routes via BOTH local mesh
 *   and encrypted internet relay with bidirectional bridging and ring-buffer deduplication.
 */
class MeshRouter(
    rawLocalNodeId: String,
    private val sendToDirectEndpoints: (targetEndpoints: Set<String>, encodedBytes: ByteArray) -> Unit,
    private val onRemoteAudioFrame: (originNodeId: String, seqNum: Int, opusBytes: ByteArray) -> Unit = { _, _, _ -> },
    private val onQuickAlertReceived: (originNodeId: String, senderName: String, alert: QuickAlertType) -> Unit = { _, _, _ -> },
    private val onPeerJoined: (RiderPeer) -> Unit = {},
    private val onPeerOutOfRange: (RiderPeer) -> Unit = {},
    private val onPeerRejoined: (RiderPeer) -> Unit = {},
    private val sendToInternetRelay: (encodedBytes: ByteArray) -> Unit = {},
    private val onWaypointReceived: (ConvoyWaypoint) -> Unit = {},
    private val onSosAlertReceived: (SosAlertEvent) -> Unit = {},
    private val onRiderStatusReceived: (RiderStatusBanner) -> Unit = {},
    private val onRouteSyncReceived: (originNodeId: String, senderName: String, routeSync: MeshPacket.DecodedRouteSync) -> Unit = { _, _, _ -> },
    private val onRemoteAudioFrameEx: ((originNodeId: String, seqNum: Int, opusBytes: ByteArray, fromRelay: Boolean) -> Unit)? = null
) {
    val localNodeId: String = MeshPacket.normalizeNodeId(rawLocalNodeId)

    companion object {
        private const val DEDUP_AUDIO_WINDOW_PER_PEER = 320
        private const val DEDUP_CONTROL_WINDOW_PER_PEER = 2048
        private const val ALERT_DELIVERY_COOLDOWN_MS = 4_000L
        private const val OUT_OF_RANGE_ANNOUNCE_COOLDOWN_MS = 45_000L
        private const val REJOIN_ANNOUNCE_COOLDOWN_MS = 25_000L
        const val INTERNET_RELAY_ENDPOINT_ID = "relay:mqtt"
        const val PEER_SPEAKING_TIMEOUT_MS = 380L
        const val PEER_OUT_OF_RANGE_TIMEOUT_MS = 7_500L
        const val RELAY_OUT_OF_RANGE_TIMEOUT_MS = 22_000L
    }

    data class BandQualityMetrics(
        val totalPeers: Int,
        val degradedPeers: Int,
        val avgRttMs: Int,
        val maxAudioLossPct: Int
    )

    private val endpointToNodeId = LinkedHashMap<String, String>()
    private val nodeIdToEndpoint = LinkedHashMap<String, String>()

    private val seenAudioPacketsByOrigin = HashMap<String, ArrayDeque<Int>>()
    private val seenAudioSetsByOrigin = HashMap<String, HashSet<Int>>()
    private val seenControlPacketsByOrigin = HashMap<String, ArrayDeque<Int>>()
    private val seenControlSetsByOrigin = HashMap<String, HashSet<Int>>()
    private val recentAlertDeliveries = HashMap<String, Long>()

    private val knownPeers = LinkedHashMap<String, MutablePeerRecord>()
    private var controlSeqCounter: Int = 0

    private class MutablePeerRecord(
        val nodeId: String,
        var displayName: String,
        var bikeLabel: String = "",
        var hopCount: Int = 1,
        var viaNodeId: String? = null,
        var rttMs: Int = 0,
        var batteryPercent: Int = 100,
        var audioGear: String = "TWS/BT",
        var isMuted: Boolean = false,
        var lastAudioPacketMs: Long = 0L,
        var lastLocalMeshSeenMs: Long = 0L,
        var lastInternetRelaySeenMs: Long = 0L,
        var isOutOfRangeNotified: Boolean = false,
        var lastOutOfRangeAnnouncedMs: Long = 0L,
        var lastRejoinAnnouncedMs: Long = 0L,
        var lastAudioSeqExpected: Int = -1,
        var recentAudioReceivedCount: Int = 0,
        var recentAudioExpectedCount: Int = 0,
        var recentAudioLossPct: Int = 0,
        var audioQualityWindowStartMs: Long = 0L,
        var latitude: Double? = null,
        var longitude: Double? = null,
        var speedKmh: Float = 0f,
        var headingDeg: Float = 0f,
        var altitudeMeters: Int = 0,
        var lastGpsUpdateMs: Long = 0L,
        var latestStatus: id.touring.ridermesh.model.RiderStatusType? = null,
        var isRoadCaptain: Boolean = false
    ) {
        val lastSeenMs: Long
            get() = maxOf(lastLocalMeshSeenMs, lastInternetRelaySeenMs)
    }

    @Synchronized
    fun onDirectEndpointConnected(
        endpointId: String,
        peerNodeIdRaw: String,
        initialDisplayName: String,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val peerNodeId = MeshPacket.normalizeNodeId(peerNodeIdRaw)
        if (peerNodeId == localNodeId) return

        endpointToNodeId[endpointId] = peerNodeId
        nodeIdToEndpoint[peerNodeId] = endpointId

        val existing = knownPeers[peerNodeId]
        if (existing == null) {
            val rec = MutablePeerRecord(
                nodeId = peerNodeId,
                displayName = initialDisplayName.ifBlank { "Rider" },
                hopCount = 1,
                viaNodeId = null,
                lastLocalMeshSeenMs = nowMs
            )
            knownPeers[peerNodeId] = rec
            onPeerJoined(toImmutablePeer(rec, nowMs))
        } else {
            val wasOutOfRange = existing.isOutOfRangeNotified
            existing.hopCount = 1
            existing.viaNodeId = null
            existing.lastLocalMeshSeenMs = nowMs
            existing.isOutOfRangeNotified = false
            if (initialDisplayName.isNotBlank()) {
                existing.displayName = initialDisplayName
            }
            if (wasOutOfRange && (existing.lastRejoinAnnouncedMs == 0L || (nowMs - existing.lastRejoinAnnouncedMs >= REJOIN_ANNOUNCE_COOLDOWN_MS))) {
                existing.lastRejoinAnnouncedMs = nowMs
                onPeerRejoined(toImmutablePeer(existing, nowMs))
            }
        }
    }

    @Synchronized
    fun onDirectEndpointDisconnected(endpointId: String) {
        val peerNodeId = endpointToNodeId.remove(endpointId) ?: return
        if (nodeIdToEndpoint[peerNodeId] == endpointId) {
            nodeIdToEndpoint.remove(peerNodeId)
        }
    }

    @Volatile
    var allowRelayAudioWhileLocalAlive: Boolean = false

    @Synchronized
    fun shouldSendVoiceViaRelay(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (allowRelayAudioWhileLocalAlive) return true
        if (endpointToNodeId.isEmpty()) return knownPeers.isNotEmpty()
        return knownPeers.values.any { rec ->
            val hasDirect = nodeIdToEndpoint.containsKey(rec.nodeId)
            val localSilence = if (rec.lastLocalMeshSeenMs == 0L) Long.MAX_VALUE else (nowMs - rec.lastLocalMeshSeenMs)
            !hasDirect && localSilence > PEER_OUT_OF_RANGE_TIMEOUT_MS
        }
    }

    @Synchronized
    fun originateBundledAudioFrames(baseSeqNum: Int, opusFrames: List<ByteArray>) {
        if (opusFrames.isEmpty()) return
        val packet = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_BUNDLE,
            originNodeId = localNodeId,
            seqNum = baseSeqNum and 0xFFFF,
            hopCount = 1,
            remainingTtl = 1,
            payload = MeshPacket.encodeAudioBundlePayload(opusFrames)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        sendToInternetRelay(packet.encode())
    }

    @Synchronized
    fun originateAudioFrame(seqNum: Int, opusBytes: ByteArray) {
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isEmpty()) return // Voice stays 100% offline mesh only!

        val packet = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_OPUS,
            originNodeId = localNodeId,
            seqNum = seqNum and 0xFFFF,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = opusBytes
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        sendToDirectEndpoints(targets, packet.encode())
    }

    @Synchronized
    fun originateHeartbeat(
        displayName: String,
        bikeLabel: String,
        batteryPercent: Int,
        isMuted: Boolean,
        audioGear: String,
        isRoadCaptain: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val targets = endpointToNodeId.keys.toSet()
        val hbSeq = nextControlSeq()
        val hbPacket = MeshPacket(
            type = MeshPacket.TYPE_HEARTBEAT,
            originNodeId = localNodeId,
            seqNum = hbSeq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeHeartbeatPayload(displayName, bikeLabel, batteryPercent, isMuted, audioGear, isRoadCaptain)
        )
        markSeen(localNodeId, hbPacket.type, hbPacket.seqNum)
        val hbEncoded = hbPacket.encode()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, hbEncoded)
        }
        sendToInternetRelay(hbEncoded)

        if (targets.isNotEmpty()) {
            val pingSeq = nextControlSeq()
            val pingPacket = MeshPacket(
                type = MeshPacket.TYPE_PING,
                originNodeId = localNodeId,
                seqNum = pingSeq,
                hopCount = 1,
                remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
                payload = MeshPacket.encodePingPayload(nowMs)
            )
            markSeen(localNodeId, pingPacket.type, pingPacket.seqNum)
            sendToDirectEndpoints(targets, pingPacket.encode())
        }
    }

    @Synchronized
    fun originateQuickAlert(alertType: QuickAlertType) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_QUICK_ALERT,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = byteArrayOf(alertType.code)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun originateGpsFix(fix: LocalGpsFix) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_GPS_TELEMETRY,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeGpsPayload(fix)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun originateWaypoint(waypoint: ConvoyWaypoint) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_HAZARD_WAYPOINT,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeWaypointPayload(waypoint)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun originateSosAlert(event: SosAlertEvent) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_SOS_CRASH_ALERT,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.SOS_MAX_TTL,
            payload = MeshPacket.encodeSosPayload(event)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun originateRouteSync(routeSync: MeshPacket.DecodedRouteSync) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_ROUTE_SYNC,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeRouteSyncPayload(routeSync)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun originateRiderStatus(
        status: id.touring.ridermesh.model.RiderStatusType,
        senderName: String,
        latitude: Double?,
        longitude: Double?
    ) {
        val seq = nextControlSeq()
        val packet = MeshPacket(
            type = MeshPacket.TYPE_RIDER_STATUS,
            originNodeId = localNodeId,
            seqNum = seq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeRiderStatusPayload(status, senderName, latitude, longitude)
        )
        markSeen(localNodeId, packet.type, packet.seqNum)
        val encoded = packet.encode()
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isNotEmpty()) {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    @Synchronized
    fun onPacketReceived(fromEndpointId: String, rawBytes: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        val packet = MeshPacket.decode(rawBytes) ?: return
        if (packet.originNodeId == localNodeId) return

        val fromRelay = (fromEndpointId == INTERNET_RELAY_ENDPOINT_ID)
        // Raw single-frame Opus stays strictly offline mesh.
        if (fromRelay && packet.type == MeshPacket.TYPE_AUDIO_OPUS) return

        val peer = getOrCreatePeer(packet.originNodeId, nowMs, fromRelay)
        val localAliveBefore = nodeIdToEndpoint.containsKey(packet.originNodeId) ||
            (peer.lastLocalMeshSeenMs > 0L && nowMs - peer.lastLocalMeshSeenMs <= PEER_OUT_OF_RANGE_TIMEOUT_MS)
        // Anti-echo rule: reject relayed voice bundles when sender is currently alive on local offline mesh
        if (fromRelay && packet.type == MeshPacket.TYPE_AUDIO_BUNDLE && localAliveBefore && !allowRelayAudioWhileLocalAlive) {
            return
        }
        val wasOutOfRange = peer.isOutOfRangeNotified
        if (fromRelay) {
            peer.lastInternetRelaySeenMs = nowMs
        } else {
            peer.lastLocalMeshSeenMs = nowMs
            peer.isOutOfRangeNotified = false
            val relayNeighborNodeId = endpointToNodeId[fromEndpointId]
            val isDirectOrigin = (relayNeighborNodeId == packet.originNodeId) || packet.hopCount == 1
            if (isDirectOrigin && nodeIdToEndpoint.containsKey(packet.originNodeId)) {
                peer.hopCount = 1
                peer.viaNodeId = null
            } else {
                peer.hopCount = packet.hopCount.coerceAtLeast(2)
                peer.viaNodeId = relayNeighborNodeId
            }
            if (wasOutOfRange && (peer.lastRejoinAnnouncedMs == 0L || (nowMs - peer.lastRejoinAnnouncedMs >= REJOIN_ANNOUNCE_COOLDOWN_MS))) {
                peer.lastRejoinAnnouncedMs = nowMs
                onPeerRejoined(toImmutablePeer(peer, nowMs))
            }
        }

        // Deduplicate BEFORE local delivery & forwarding
        if (!markSeen(packet.originNodeId, packet.type, packet.seqNum)) {
            return
        }

        when (packet.type) {
            MeshPacket.TYPE_AUDIO_OPUS -> {
                peer.lastAudioPacketMs = nowMs
                updateAudioLossWindow(peer, packet.seqNum, nowMs)
                if (onRemoteAudioFrameEx != null) {
                    onRemoteAudioFrameEx.invoke(packet.originNodeId, packet.seqNum, packet.payload, false)
                } else {
                    onRemoteAudioFrame(packet.originNodeId, packet.seqNum, packet.payload)
                }
            }

            MeshPacket.TYPE_AUDIO_BUNDLE -> {
                val frames = MeshPacket.decodeAudioBundlePayload(packet.payload) ?: return
                if (!localAliveBefore || allowRelayAudioWhileLocalAlive) {
                    peer.lastAudioPacketMs = nowMs
                }
                for (idx in frames.indices) {
                    val frameSeq = (packet.seqNum + idx) and 0xFFFF
                    if (!localAliveBefore || allowRelayAudioWhileLocalAlive) {
                        updateAudioLossWindow(peer, frameSeq, nowMs)
                    }
                    if (onRemoteAudioFrameEx != null) {
                        onRemoteAudioFrameEx.invoke(packet.originNodeId, frameSeq, frames[idx], true)
                    } else {
                        onRemoteAudioFrame(packet.originNodeId, frameSeq, frames[idx])
                    }
                }
                return // Never re-flood relay audio bundles back onto local mesh or relay
            }

            MeshPacket.TYPE_HEARTBEAT -> {
                val hb = MeshPacket.decodeHeartbeatPayload(packet.payload)
                if (hb != null) {
                    peer.displayName = hb.displayName
                    peer.bikeLabel = hb.bikeLabel
                    peer.batteryPercent = hb.batteryPercent
                    peer.isMuted = hb.isMuted
                    peer.audioGear = hb.audioGear
                    peer.isRoadCaptain = hb.isRoadCaptain
                }
            }

            MeshPacket.TYPE_PING -> {
                if (!fromRelay) {
                    val decoded = MeshPacket.decodePingPayload(packet.payload)
                    if (decoded != null) {
                        val (sentTs, _) = decoded
                        val pongSeq = nextControlSeq()
                        val pong = MeshPacket(
                            type = MeshPacket.TYPE_PONG,
                            originNodeId = localNodeId,
                            seqNum = pongSeq,
                            hopCount = 1,
                            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
                            payload = MeshPacket.encodePingPayload(sentTs, packet.originNodeId)
                        )
                        markSeen(localNodeId, pong.type, pong.seqNum)
                        val targets = endpointToNodeId.keys.toSet()
                        if (targets.isNotEmpty()) {
                            sendToDirectEndpoints(targets, pong.encode())
                        }
                    }
                }
            }

            MeshPacket.TYPE_PONG -> {
                if (!fromRelay) {
                    val decoded = MeshPacket.decodePingPayload(packet.payload)
                    if (decoded != null) {
                        val (origSentTs, targetNode) = decoded
                        if (targetNode == localNodeId) {
                            val rtt = (nowMs - origSentTs).toInt().coerceIn(2, 999)
                            peer.rttMs = if (peer.rttMs == 0) rtt else ((peer.rttMs * 3 + rtt) / 4)
                        }
                    }
                }
            }

            MeshPacket.TYPE_QUICK_ALERT -> {
                if (packet.payload.isNotEmpty() && shouldDeliverAlertSemantic(packet, nowMs)) {
                    val alert = QuickAlertType.fromCode(packet.payload[0])
                    if (alert != null) {
                        onQuickAlertReceived(packet.originNodeId, peer.displayName, alert)
                    }
                }
            }

            MeshPacket.TYPE_GPS_TELEMETRY -> {
                val fix = MeshPacket.decodeGpsPayload(packet.payload, timestampMs = nowMs)
                if (fix != null) {
                    peer.latitude = fix.latitude
                    peer.longitude = fix.longitude
                    peer.speedKmh = fix.speedKmh
                    peer.headingDeg = fix.headingDeg
                    peer.altitudeMeters = fix.altitudeMeters
                    peer.lastGpsUpdateMs = nowMs
                }
            }

            MeshPacket.TYPE_HAZARD_WAYPOINT -> {
                if (shouldDeliverAlertSemantic(packet, nowMs)) {
                    val wp = MeshPacket.decodeWaypointPayload(packet.payload, packet.originNodeId)
                    if (wp != null) {
                        if (wp.senderName.isNotBlank() && peer.displayName.startsWith("Rider ")) {
                            peer.displayName = wp.senderName
                        }
                        onWaypointReceived(wp)
                    }
                }
            }

            MeshPacket.TYPE_SOS_CRASH_ALERT -> {
                val sos = MeshPacket.decodeSosPayload(packet.payload, packet.originNodeId)
                if (sos != null) {
                    if (sos.state != SosStateType.CANCELLED_OK) {
                        peer.latitude = sos.latitude
                        peer.longitude = sos.longitude
                        peer.lastGpsUpdateMs = nowMs
                    }
                    if (sos.state == SosStateType.CANCELLED_OK || shouldDeliverAlertSemantic(packet, nowMs)) {
                        onSosAlertReceived(sos)
                    }
                }
            }

            MeshPacket.TYPE_RIDER_STATUS -> {
                if (shouldDeliverAlertSemantic(packet, nowMs)) {
                    val st = MeshPacket.decodeRiderStatusPayload(packet.payload)
                    if (st != null) {
                        peer.latestStatus = st.status
                        if (st.latitude != null && st.longitude != null) {
                            peer.latitude = st.latitude
                            peer.longitude = st.longitude
                            peer.lastGpsUpdateMs = nowMs
                        }
                        onRiderStatusReceived(
                            RiderStatusBanner(
                                originNodeId = packet.originNodeId,
                                senderName = st.senderName.ifBlank { peer.displayName },
                                status = st.status,
                                latitude = st.latitude,
                                longitude = st.longitude,
                                timestampMs = nowMs
                            )
                        )
                    }
                }
            }

            MeshPacket.TYPE_ROUTE_SYNC -> {
                val sync = MeshPacket.decodeRouteSyncPayload(packet.payload)
                if (sync != null) {
                    onRouteSyncReceived(packet.originNodeId, peer.displayName, sync)
                }
            }
        }

        // Bidirectional Relay & Local Mesh Flooding
        val relayPacket = packet.prepareRelayCopy()
        if (relayPacket != null) {
            val encodedRelay = relayPacket.encode()
            val forwardEndpoints = endpointToNodeId.keys.filter { it != fromEndpointId }.toSet()
            if (forwardEndpoints.isNotEmpty()) {
                sendToDirectEndpoints(forwardEndpoints, encodedRelay)
            }
            // Bridge direct-neighbor blankspot packets to internet relay without multi-hop broker echo storms
            if (!fromRelay && packet.hopCount <= 1 && isRelayBridgeableType(packet.type)) {
                sendToInternetRelay(encodedRelay)
            }
        }
    }

    @Synchronized
    fun sweepAndSnapshotPeers(nowMs: Long = System.currentTimeMillis()): List<RiderPeer> {
        val list = ArrayList<RiderPeer>(knownPeers.size)
        for (rec in knownPeers.values) {
            val hasDirectLink = nodeIdToEndpoint.containsKey(rec.nodeId)
            val localSilence = if (rec.lastLocalMeshSeenMs == 0L) Long.MAX_VALUE else (nowMs - rec.lastLocalMeshSeenMs)
            val relaySilence = if (rec.lastInternetRelaySeenMs == 0L) Long.MAX_VALUE else (nowMs - rec.lastInternetRelaySeenMs)
            val hasActiveRelay = relaySilence <= RELAY_OUT_OF_RANGE_TIMEOUT_MS

            if (!hasDirectLink && localSilence > PEER_OUT_OF_RANGE_TIMEOUT_MS) {
                val cooldownOk = rec.lastOutOfRangeAnnouncedMs == 0L ||
                    (nowMs - rec.lastOutOfRangeAnnouncedMs) >= OUT_OF_RANGE_ANNOUNCE_COOLDOWN_MS
                if (!rec.isOutOfRangeNotified && cooldownOk) {
                    rec.lastOutOfRangeAnnouncedMs = nowMs
                    onPeerOutOfRange(toImmutablePeer(rec, nowMs))
                }
                rec.isOutOfRangeNotified = true
            } else if (hasDirectLink && localSilence <= PEER_OUT_OF_RANGE_TIMEOUT_MS) {
                rec.hopCount = 1
                rec.viaNodeId = null
                rec.isOutOfRangeNotified = false
            }

            list.add(toImmutablePeer(rec, nowMs))
        }
        return list.sortedWith(
            compareBy<RiderPeer> { it.connectionState.ordinal }
                .thenBy { it.hopCount }
                .thenBy { it.displayName }
        )
    }

    @Synchronized
    fun clearAll() {
        endpointToNodeId.clear()
        nodeIdToEndpoint.clear()
        seenAudioPacketsByOrigin.clear()
        seenAudioSetsByOrigin.clear()
        seenControlPacketsByOrigin.clear()
        seenControlSetsByOrigin.clear()
        recentAlertDeliveries.clear()
        knownPeers.clear()
    }

    @Synchronized
    fun directNeighborCount(): Int = endpointToNodeId.size

    @Synchronized
    fun snapshotBandQuality(endpointPrefix: String = "wfd:", nowMs: Long = System.currentTimeMillis()): BandQualityMetrics {
        val wfdNodes = endpointToNodeId.entries
            .filter { it.key.startsWith(endpointPrefix) }
            .mapNotNull { knownPeers[it.value] }
            .distinctBy { it.nodeId }
        if (wfdNodes.isEmpty()) return BandQualityMetrics(0, 0, 0, 0)

        var degraded = 0
        var rttSum = 0
        var rttCount = 0
        var maxLoss = 0
        for (rec in wfdNodes) {
            val lossRecent = if (nowMs - rec.lastAudioPacketMs <= 4_500L) rec.recentAudioLossPct else 0
            if (lossRecent > maxLoss) maxLoss = lossRecent
            if (rec.rttMs > 0) {
                rttSum += rec.rttMs
                rttCount++
            }
            if (rec.rttMs >= 160 || lossRecent >= 22) {
                degraded++
            }
        }
        val avgRtt = if (rttCount > 0) rttSum / rttCount else 0
        return BandQualityMetrics(
            totalPeers = wfdNodes.size,
            degradedPeers = degraded,
            avgRttMs = avgRtt,
            maxAudioLossPct = maxLoss
        )
    }

    private fun updateAudioLossWindow(peer: MutablePeerRecord, seqNum: Int, nowMs: Long) {
        if (peer.audioQualityWindowStartMs == 0L || nowMs - peer.audioQualityWindowStartMs >= 3_500L) {
            if (peer.recentAudioExpectedCount >= 12) {
                val lost = (peer.recentAudioExpectedCount - peer.recentAudioReceivedCount).coerceAtLeast(0)
                peer.recentAudioLossPct = ((lost * 100) / peer.recentAudioExpectedCount).coerceIn(0, 100)
            } else {
                peer.recentAudioLossPct = 0
            }
            peer.audioQualityWindowStartMs = nowMs
            peer.recentAudioReceivedCount = 0
            peer.recentAudioExpectedCount = 0
            peer.lastAudioSeqExpected = seqNum
        }

        val delta = if (peer.lastAudioSeqExpected >= 0) {
            val raw = ((seqNum - peer.lastAudioSeqExpected) shl 16) shr 16
            raw.coerceIn(1, 25)
        } else {
            1
        }
        peer.recentAudioExpectedCount += delta
        peer.recentAudioReceivedCount += 1
        peer.lastAudioSeqExpected = seqNum
    }

    private fun isRelayBridgeableType(type: Byte): Boolean = when (type) {
        MeshPacket.TYPE_HEARTBEAT,
        MeshPacket.TYPE_QUICK_ALERT,
        MeshPacket.TYPE_GPS_TELEMETRY,
        MeshPacket.TYPE_HAZARD_WAYPOINT,
        MeshPacket.TYPE_SOS_CRASH_ALERT,
        MeshPacket.TYPE_RIDER_STATUS,
        MeshPacket.TYPE_ROUTE_SYNC -> true
        else -> false
    }

    private fun getOrCreatePeer(nodeId: String, nowMs: Long, fromRelay: Boolean): MutablePeerRecord {
        val existing = knownPeers[nodeId]
        if (existing != null) return existing
        val created = MutablePeerRecord(
            nodeId = nodeId,
            displayName = "Rider ${nodeId.take(4).uppercase()}",
            lastLocalMeshSeenMs = if (fromRelay) 0L else nowMs,
            lastInternetRelaySeenMs = if (fromRelay) nowMs else 0L
        )
        knownPeers[nodeId] = created
        onPeerJoined(toImmutablePeer(created, nowMs))
        return created
    }

    private fun toImmutablePeer(rec: MutablePeerRecord, nowMs: Long): RiderPeer {
        val hasDirect = nodeIdToEndpoint.containsKey(rec.nodeId)
        val localSilence = if (rec.lastLocalMeshSeenMs == 0L) Long.MAX_VALUE else (nowMs - rec.lastLocalMeshSeenMs)
        val relaySilence = if (rec.lastInternetRelaySeenMs == 0L) Long.MAX_VALUE else (nowMs - rec.lastInternetRelaySeenMs)
        val localAlive = hasDirect || localSilence <= PEER_OUT_OF_RANGE_TIMEOUT_MS
        val relayAlive = relaySilence <= RELAY_OUT_OF_RANGE_TIMEOUT_MS

        val state = when {
            hasDirect -> PeerConnectionState.DIRECT_1_HOP
            localAlive && rec.hopCount <= 1 -> PeerConnectionState.DIRECT_1_HOP
            localAlive -> PeerConnectionState.RELAYED_MULTI_HOP
            relayAlive -> PeerConnectionState.INTERNET_RELAY_ONLY
            else -> PeerConnectionState.OUT_OF_RANGE_WAITING
        }

        val viaName = rec.viaNodeId?.let { knownPeers[it]?.displayName }
        return RiderPeer(
            nodeId = rec.nodeId,
            displayName = rec.displayName,
            bikeLabel = rec.bikeLabel,
            hopCount = if (hasDirect) 1 else rec.hopCount,
            viaPeerName = if (state == PeerConnectionState.RELAYED_MULTI_HOP) viaName else null,
            rttMs = rec.rttMs,
            batteryPercent = rec.batteryPercent,
            audioGear = rec.audioGear,
            isSpeaking = localAlive && (nowMs - rec.lastAudioPacketMs <= PEER_SPEAKING_TIMEOUT_MS),
            isMuted = rec.isMuted,
            connectionState = state,
            lastSeenMs = rec.lastSeenMs,
            latitude = rec.latitude,
            longitude = rec.longitude,
            speedKmh = rec.speedKmh,
            headingDeg = rec.headingDeg,
            altitudeMeters = rec.altitudeMeters,
            lastGpsUpdateMs = rec.lastGpsUpdateMs,
            isLastSeenPinFrozen = (state == PeerConnectionState.OUT_OF_RANGE_WAITING && rec.latitude != null && rec.longitude != null),
            latestStatus = rec.latestStatus,
            isRoadCaptain = rec.isRoadCaptain
        )
    }

    private fun markSeen(originNodeId: String, packetType: Byte, seqNum: Int): Boolean {
        val key = ((packetType.toInt() and 0xFF) shl 16) or (seqNum and 0xFFFF)
        val isAudio = packetType == MeshPacket.TYPE_AUDIO_OPUS || packetType == MeshPacket.TYPE_AUDIO_BUNDLE
        val setsMap = if (isAudio) seenAudioSetsByOrigin else seenControlSetsByOrigin
        val dequesMap = if (isAudio) seenAudioPacketsByOrigin else seenControlPacketsByOrigin
        val maxWindow = if (isAudio) DEDUP_AUDIO_WINDOW_PER_PEER else DEDUP_CONTROL_WINDOW_PER_PEER

        val set = setsMap.getOrPut(originNodeId) { HashSet(maxWindow * 2) }
        if (!set.add(key)) {
            return false
        }
        val deque = dequesMap.getOrPut(originNodeId) { ArrayDeque(maxWindow + 4) }
        deque.addLast(key)
        while (deque.size > maxWindow) {
            val evicted = deque.removeFirst()
            set.remove(evicted)
        }
        return true
    }

    private fun shouldDeliverAlertSemantic(packet: MeshPacket, nowMs: Long): Boolean {
        val sig = "${packet.originNodeId}:${packet.type}:${packet.payload.contentHashCode()}"
        val lastMs = recentAlertDeliveries[sig]
        if (lastMs != null && (nowMs - lastMs) < ALERT_DELIVERY_COOLDOWN_MS) {
            return false
        }
        recentAlertDeliveries[sig] = nowMs
        if (recentAlertDeliveries.size > 128) {
            val it = recentAlertDeliveries.entries.iterator()
            while (it.hasNext()) {
                if (nowMs - it.next().value > ALERT_DELIVERY_COOLDOWN_MS * 4) it.remove()
            }
        }
        return true
    }

    private fun nextControlSeq(): Int {
        controlSeqCounter = (controlSeqCounter + 1) and 0xFFFF
        return controlSeqCounter
    }
}
