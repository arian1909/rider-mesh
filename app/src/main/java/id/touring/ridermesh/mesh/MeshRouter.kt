package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer

/**
 * Pure Kotlin Stateless Managed-Flooding Mesh Router & Convoy Presence Tracker.
 *
 * Why stateless managed flooding for 5-6 motorcycles?
 * - Zero routing-table convergence time (0 ms) when the last rider overtakes to the lead position.
 * - Automatic split into sub-clusters behind trucks/lights and instant 0-touch merge when reunited.
 * - Ring-buffer packet deduplication keyed by (originNodeId, packetType, seqNum) prevents any packet loop.
 */
class MeshRouter(
    rawLocalNodeId: String,
    private val sendToDirectEndpoints: (targetEndpoints: Set<String>, encodedBytes: ByteArray) -> Unit,
    private val onRemoteAudioFrame: (originNodeId: String, seqNum: Int, opusBytes: ByteArray) -> Unit = { _, _, _ -> },
    private val onQuickAlertReceived: (originNodeId: String, senderName: String, alert: QuickAlertType) -> Unit = { _, _, _ -> },
    private val onPeerJoined: (RiderPeer) -> Unit = {},
    private val onPeerOutOfRange: (RiderPeer) -> Unit = {},
    private val onPeerRejoined: (RiderPeer) -> Unit = {}
) {
    val localNodeId: String = MeshPacket.normalizeNodeId(rawLocalNodeId)

    companion object {
        private const val DEDUP_WINDOW_PER_PEER = 320
        const val PEER_SPEAKING_TIMEOUT_MS = 380L
        const val PEER_OUT_OF_RANGE_TIMEOUT_MS = 7_500L
    }

    // Direct physical 1-hop links: endpointId <-> direct peer nodeId
    private val endpointToNodeId = LinkedHashMap<String, String>()
    private val nodeIdToEndpoint = LinkedHashMap<String, String>()

    // Deduplication ring per origin peer: stores packed ((type.toInt() shl 16) or seqNum)
    private val seenPacketsByOrigin = HashMap<String, ArrayDeque<Int>>()
    private val seenSetsByOrigin = HashMap<String, HashSet<Int>>()

    // Known convoy members (persisted across temporary out-of-range gaps so we know who lagged behind!)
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
        var lastSeenMs: Long = 0L,
        var isOutOfRangeNotified: Boolean = false
    )

    @Synchronized
    fun onDirectEndpointConnected(endpointId: String, peerNodeIdRaw: String, initialDisplayName: String, nowMs: Long = System.currentTimeMillis()) {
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
                lastSeenMs = nowMs
            )
            knownPeers[peerNodeId] = rec
            onPeerJoined(toImmutablePeer(rec, nowMs))
        } else {
            val wasOutOfRange = existing.isOutOfRangeNotified
            existing.hopCount = 1
            existing.viaNodeId = null
            existing.lastSeenMs = nowMs
            existing.isOutOfRangeNotified = false
            if (initialDisplayName.isNotBlank()) {
                existing.displayName = initialDisplayName
            }
            if (wasOutOfRange) {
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
        // Note: Do NOT immediately mark out-of-range! Why?
        // Because Rider E might simply have overtaken Rider D and is STILL reachable 2-hops via Rider B!
        // Sweep timer checks if relayed heartbeats keep arriving before declaring out-of-range.
    }

    @Synchronized
    fun originateAudioFrame(seqNum: Int, opusBytes: ByteArray) {
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isEmpty()) return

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
        nowMs: Long = System.currentTimeMillis()
    ) {
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isEmpty()) return

        val hbSeq = nextControlSeq()
        val hbPacket = MeshPacket(
            type = MeshPacket.TYPE_HEARTBEAT,
            originNodeId = localNodeId,
            seqNum = hbSeq,
            hopCount = 1,
            remainingTtl = MeshPacket.DEFAULT_MAX_TTL,
            payload = MeshPacket.encodeHeartbeatPayload(displayName, bikeLabel, batteryPercent, isMuted, audioGear)
        )
        markSeen(localNodeId, hbPacket.type, hbPacket.seqNum)
        sendToDirectEndpoints(targets, hbPacket.encode())

        // Also send lightweight timestamped PING so all peers measure live 1-hop & multi-hop RTT!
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

    @Synchronized
    fun originateQuickAlert(alertType: QuickAlertType) {
        val targets = endpointToNodeId.keys.toSet()
        if (targets.isEmpty()) return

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
        sendToDirectEndpoints(targets, packet.encode())
    }

    /**
     * Handles an incoming packet from direct physical neighbor [fromEndpointId].
     * Deduplicates, updates topology & RTT, delivers audio/control locally, and relays multi-hop in <1ms.
     */
    @Synchronized
    fun onPacketReceived(fromEndpointId: String, rawBytes: ByteArray, nowMs: Long = System.currentTimeMillis()) {
        val packet = MeshPacket.decode(rawBytes) ?: return
        if (packet.originNodeId == localNodeId) return

        // 1. Deduplicate (prevents cycles in dense 5-6 bike mesh)
        if (!markSeen(packet.originNodeId, packet.type, packet.seqNum)) {
            return
        }

        val relayNeighborNodeId = endpointToNodeId[fromEndpointId]
        val isDirectOrigin = (relayNeighborNodeId == packet.originNodeId) || packet.hopCount == 1

        // 2. Update peer presence & topology knowledge
        val peer = getOrCreatePeer(packet.originNodeId, nowMs)
        val wasOutOfRange = peer.isOutOfRangeNotified
        peer.lastSeenMs = nowMs
        peer.isOutOfRangeNotified = false

        if (isDirectOrigin && nodeIdToEndpoint.containsKey(packet.originNodeId)) {
            peer.hopCount = 1
            peer.viaNodeId = null
        } else {
            peer.hopCount = packet.hopCount.coerceAtLeast(2)
            peer.viaNodeId = relayNeighborNodeId
        }

        if (wasOutOfRange) {
            onPeerRejoined(toImmutablePeer(peer, nowMs))
        }

        // 3. Process packet locally by type
        when (packet.type) {
            MeshPacket.TYPE_AUDIO_OPUS -> {
                peer.lastAudioPacketMs = nowMs
                onRemoteAudioFrame(packet.originNodeId, packet.seqNum, packet.payload)
            }

            MeshPacket.TYPE_HEARTBEAT -> {
                val hb = MeshPacket.decodeHeartbeatPayload(packet.payload)
                if (hb != null) {
                    peer.displayName = hb.displayName
                    peer.bikeLabel = hb.bikeLabel
                    peer.batteryPercent = hb.batteryPercent
                    peer.isMuted = hb.isMuted
                    peer.audioGear = hb.audioGear
                }
            }

            MeshPacket.TYPE_PING -> {
                val decoded = MeshPacket.decodePingPayload(packet.payload)
                if (decoded != null) {
                    val (sentTs, _) = decoded
                    // Reply with PONG targeted back to originNodeId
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
                    sendToDirectEndpoints(endpointToNodeId.keys.toSet(), pong.encode())
                }
            }

            MeshPacket.TYPE_PONG -> {
                val decoded = MeshPacket.decodePingPayload(packet.payload)
                if (decoded != null) {
                    val (origSentTs, targetNode) = decoded
                    if (targetNode == localNodeId) {
                        val rtt = (nowMs - origSentTs).toInt().coerceIn(2, 999)
                        peer.rttMs = if (peer.rttMs == 0) rtt else ((peer.rttMs * 3 + rtt) / 4)
                    }
                }
            }

            MeshPacket.TYPE_QUICK_ALERT -> {
                if (packet.payload.isNotEmpty()) {
                    val alert = QuickAlertType.fromCode(packet.payload[0])
                    if (alert != null) {
                        onQuickAlertReceived(packet.originNodeId, peer.displayName, alert)
                    }
                }
            }
        }

        // 4. Multi-Hop Relay (forward untouched compressed bytes to all OTHER connected neighbors)
        val relayPacket = packet.prepareRelayCopy()
        if (relayPacket != null) {
            val forwardEndpoints = endpointToNodeId.keys.filter { it != fromEndpointId }.toSet()
            if (forwardEndpoints.isNotEmpty()) {
                sendToDirectEndpoints(forwardEndpoints, relayPacket.encode())
            }
        }
    }

    /**
     * Periodic sweep (called every 1s) to detect friends who truly fell out of range (>7.5s without direct or relayed packets)
     * and build an immutable UI snapshot of all convoy riders.
     */
    @Synchronized
    fun sweepAndSnapshotPeers(nowMs: Long = System.currentTimeMillis()): List<RiderPeer> {
        val list = ArrayList<RiderPeer>(knownPeers.size)
        for (rec in knownPeers.values) {
            val hasDirectLink = nodeIdToEndpoint.containsKey(rec.nodeId)
            val silenceMs = nowMs - rec.lastSeenMs

            if (!hasDirectLink && silenceMs > PEER_OUT_OF_RANGE_TIMEOUT_MS) {
                if (!rec.isOutOfRangeNotified) {
                    rec.isOutOfRangeNotified = true
                    onPeerOutOfRange(toImmutablePeer(rec, nowMs))
                }
            } else if (hasDirectLink) {
                rec.hopCount = 1
                rec.viaNodeId = null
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
        seenPacketsByOrigin.clear()
        seenSetsByOrigin.clear()
        knownPeers.clear()
    }

    @Synchronized
    fun directNeighborCount(): Int = endpointToNodeId.size

    private fun getOrCreatePeer(nodeId: String, nowMs: Long): MutablePeerRecord {
        val existing = knownPeers[nodeId]
        if (existing != null) return existing
        val created = MutablePeerRecord(
            nodeId = nodeId,
            displayName = "Rider ${nodeId.take(4).uppercase()}",
            lastSeenMs = nowMs
        )
        knownPeers[nodeId] = created
        onPeerJoined(toImmutablePeer(created, nowMs))
        return created
    }

    private fun toImmutablePeer(rec: MutablePeerRecord, nowMs: Long): RiderPeer {
        val hasDirect = nodeIdToEndpoint.containsKey(rec.nodeId)
        val isOut = !hasDirect && (rec.isOutOfRangeNotified || (nowMs - rec.lastSeenMs > PEER_OUT_OF_RANGE_TIMEOUT_MS))
        val state = when {
            isOut -> PeerConnectionState.OUT_OF_RANGE_WAITING
            hasDirect || rec.hopCount <= 1 -> PeerConnectionState.DIRECT_1_HOP
            else -> PeerConnectionState.RELAYED_MULTI_HOP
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
            isSpeaking = !isOut && (nowMs - rec.lastAudioPacketMs <= PEER_SPEAKING_TIMEOUT_MS),
            isMuted = rec.isMuted,
            connectionState = state,
            lastSeenMs = rec.lastSeenMs
        )
    }

    private fun markSeen(originNodeId: String, packetType: Byte, seqNum: Int): Boolean {
        val key = ((packetType.toInt() and 0xFF) shl 16) or (seqNum and 0xFFFF)
        val set = seenSetsByOrigin.getOrPut(originNodeId) { HashSet(DEDUP_WINDOW_PER_PEER * 2) }
        if (!set.add(key)) {
            return false // Already processed!
        }
        val deque = seenPacketsByOrigin.getOrPut(originNodeId) { ArrayDeque(DEDUP_WINDOW_PER_PEER + 4) }
        deque.addLast(key)
        while (deque.size > DEDUP_WINDOW_PER_PEER) {
            val evicted = deque.removeFirst()
            set.remove(evicted)
        }
        return true
    }

    private fun nextControlSeq(): Int {
        controlSeqCounter = (controlSeqCounter + 1) and 0xFFFF
        return controlSeqCounter
    }
}
