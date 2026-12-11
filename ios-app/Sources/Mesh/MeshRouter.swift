import Foundation

/// Swift port of Stateless Managed-Flooding Mesh Router & Convoy Presence Tracker.
final class MeshRouter {
    static let dedupWindowPerPeer = 320
    static let peerSpeakingTimeoutMs: Int64 = 380
    static let peerOutOfRangeTimeoutMs: Int64 = 7_500

    let localNodeId: String

    private let lock = NSLock()
    private let sendToDirectEndpoints: (Set<String>, Data) -> Void
    private let onRemoteAudioFrame: (String, Int, Data) -> Void
    private let onQuickAlertReceived: (String, String, QuickAlertType) -> Void
    private let onPeerJoined: (RiderPeer) -> Void
    private let onPeerOutOfRange: (RiderPeer) -> Void
    private let onPeerRejoined: (RiderPeer) -> Void

    private var endpointToNodeId: [String: String] = [:]
    private var nodeIdToEndpoint: [String: String] = [:]
    private var seenPacketsByOrigin: [String: [Int]] = [:]
    private var seenSetsByOrigin: [String: Set<Int>] = [:]
    private var knownPeers: [String: MutablePeerRecord] = [:]
    private var controlSeqCounter = 0

    private final class MutablePeerRecord {
        let nodeId: String
        var displayName: String
        var bikeLabel: String = ""
        var hopCount: Int = 1
        var viaNodeId: String?
        var rttMs: Int = 0
        var batteryPercent: Int = 100
        var audioGear: String = "TWS/BT"
        var isMuted: Bool = false
        var lastAudioPacketMs: Int64 = 0
        var lastSeenMs: Int64 = 0
        var isOutOfRangeNotified: Bool = false

        init(nodeId: String, displayName: String, hopCount: Int = 1, viaNodeId: String? = nil, lastSeenMs: Int64 = 0) {
            self.nodeId = nodeId
            self.displayName = displayName
            self.hopCount = hopCount
            self.viaNodeId = viaNodeId
            self.lastSeenMs = lastSeenMs
        }
    }

    init(
        rawLocalNodeId: String,
        sendToDirectEndpoints: @escaping (Set<String>, Data) -> Void,
        onRemoteAudioFrame: @escaping (String, Int, Data) -> Void = { _, _, _ in },
        onQuickAlertReceived: @escaping (String, String, QuickAlertType) -> Void = { _, _, _ in },
        onPeerJoined: @escaping (RiderPeer) -> Void = { _ in },
        onPeerOutOfRange: @escaping (RiderPeer) -> Void = { _ in },
        onPeerRejoined: @escaping (RiderPeer) -> Void = { _ in }
    ) {
        self.localNodeId = MeshPacket.normalizeNodeId(rawLocalNodeId)
        self.sendToDirectEndpoints = sendToDirectEndpoints
        self.onRemoteAudioFrame = onRemoteAudioFrame
        self.onQuickAlertReceived = onQuickAlertReceived
        self.onPeerJoined = onPeerJoined
        self.onPeerOutOfRange = onPeerOutOfRange
        self.onPeerRejoined = onPeerRejoined
    }

    func onDirectEndpointConnected(
        endpointId: String,
        peerNodeIdRaw: String,
        initialDisplayName: String,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        let peerNodeId = MeshPacket.normalizeNodeId(peerNodeIdRaw)
        guard peerNodeId != localNodeId else { return }

        lock.lock()
        endpointToNodeId[endpointId] = peerNodeId
        nodeIdToEndpoint[peerNodeId] = endpointId

        var joinedPeer: RiderPeer?
        var rejoinedPeer: RiderPeer?

        if let existing = knownPeers[peerNodeId] {
            let wasOut = existing.isOutOfRangeNotified
            existing.hopCount = 1
            existing.viaNodeId = nil
            existing.lastSeenMs = nowMs
            existing.isOutOfRangeNotified = false
            if !initialDisplayName.trimmingCharacters(in: .whitespaces).isEmpty {
                existing.displayName = initialDisplayName
            }
            if wasOut {
                rejoinedPeer = toImmutablePeer(existing, nowMs: nowMs)
            }
        } else {
            let rec = MutablePeerRecord(
                nodeId: peerNodeId,
                displayName: initialDisplayName.isEmpty ? "Rider" : initialDisplayName,
                hopCount: 1,
                viaNodeId: nil,
                lastSeenMs: nowMs
            )
            knownPeers[peerNodeId] = rec
            joinedPeer = toImmutablePeer(rec, nowMs: nowMs)
        }
        lock.unlock()

        if let p = joinedPeer { onPeerJoined(p) }
        if let p = rejoinedPeer { onPeerRejoined(p) }
    }

    func onDirectEndpointDisconnected(endpointId: String) {
        lock.lock()
        if let peerNodeId = endpointToNodeId.removeValue(forKey: endpointId) {
            if nodeIdToEndpoint[peerNodeId] == endpointId {
                nodeIdToEndpoint.removeValue(forKey: peerNodeId)
            }
        }
        lock.unlock()
    }

    func originateAudioFrame(seqNum: Int, opusBytes: Data) {
        lock.lock()
        let targets = Set(endpointToNodeId.keys)
        guard !targets.isEmpty else {
            lock.unlock()
            return
        }
        let packet = MeshPacket(
            type: MeshPacket.typeAudioOpus,
            originNodeId: localNodeId,
            seqNum: seqNum & 0xFFFF,
            hopCount: 1,
            remainingTtl: MeshPacket.defaultMaxTtl,
            payload: opusBytes
        )
        _ = markSeen(originNodeId: localNodeId, packetType: packet.type, seqNum: packet.seqNum)
        let encoded = packet.encode()
        lock.unlock()

        sendToDirectEndpoints(targets, encoded)
    }

    func originateHeartbeat(
        displayName: String,
        bikeLabel: String,
        batteryPercent: Int,
        isMuted: Bool,
        audioGear: String,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        lock.lock()
        let targets = Set(endpointToNodeId.keys)
        guard !targets.isEmpty else {
            lock.unlock()
            return
        }

        let hbSeq = nextControlSeq()
        let hbPacket = MeshPacket(
            type: MeshPacket.typeHeartbeat,
            originNodeId: localNodeId,
            seqNum: hbSeq,
            hopCount: 1,
            remainingTtl: MeshPacket.defaultMaxTtl,
            payload: MeshPacket.encodeHeartbeatPayload(
                displayName: displayName,
                bikeLabel: bikeLabel,
                batteryPercent: batteryPercent,
                isMuted: isMuted,
                audioGear: audioGear
            )
        )
        _ = markSeen(originNodeId: localNodeId, packetType: hbPacket.type, seqNum: hbPacket.seqNum)
        let hbEncoded = hbPacket.encode()

        let pingSeq = nextControlSeq()
        let pingPacket = MeshPacket(
            type: MeshPacket.typePing,
            originNodeId: localNodeId,
            seqNum: pingSeq,
            hopCount: 1,
            remainingTtl: MeshPacket.defaultMaxTtl,
            payload: MeshPacket.encodePingPayload(sentTimestampMs: nowMs)
        )
        _ = markSeen(originNodeId: localNodeId, packetType: pingPacket.type, seqNum: pingPacket.seqNum)
        let pingEncoded = pingPacket.encode()
        lock.unlock()

        sendToDirectEndpoints(targets, hbEncoded)
        sendToDirectEndpoints(targets, pingEncoded)
    }

    func originateQuickAlert(_ alertType: QuickAlertType) {
        lock.lock()
        let targets = Set(endpointToNodeId.keys)
        guard !targets.isEmpty else {
            lock.unlock()
            return
        }
        let seq = nextControlSeq()
        let packet = MeshPacket(
            type: MeshPacket.typeQuickAlert,
            originNodeId: localNodeId,
            seqNum: seq,
            hopCount: 1,
            remainingTtl: MeshPacket.defaultMaxTtl,
            payload: Data([alertType.rawValue])
        )
        _ = markSeen(originNodeId: localNodeId, packetType: packet.type, seqNum: packet.seqNum)
        let encoded = packet.encode()
        lock.unlock()

        sendToDirectEndpoints(targets, encoded)
    }

    func onPacketReceived(
        fromEndpointId: String,
        rawBytes: Data,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        guard let packet = MeshPacket.decode(rawBytes) else { return }
        guard packet.originNodeId != localNodeId else { return }

        lock.lock()
        guard markSeen(originNodeId: packet.originNodeId, packetType: packet.type, seqNum: packet.seqNum) else {
            lock.unlock()
            return
        }

        let relayNeighborNodeId = endpointToNodeId[fromEndpointId]
        let isDirectOrigin = (relayNeighborNodeId == packet.originNodeId) || packet.hopCount == 1

        var newPeerCallback: RiderPeer?
        let peer: MutablePeerRecord
        if let existing = knownPeers[packet.originNodeId] {
            peer = existing
        } else {
            let created = MutablePeerRecord(
                nodeId: packet.originNodeId,
                displayName: "Rider \(packet.originNodeId.prefix(4).uppercased())",
                lastSeenMs: nowMs
            )
            knownPeers[packet.originNodeId] = created
            newPeerCallback = toImmutablePeer(created, nowMs: nowMs)
            peer = created
        }

        let wasOutOfRange = peer.isOutOfRangeNotified
        peer.lastSeenMs = nowMs
        peer.isOutOfRangeNotified = false

        if isDirectOrigin && nodeIdToEndpoint[packet.originNodeId] != nil {
            peer.hopCount = 1
            peer.viaNodeId = nil
        } else {
            peer.hopCount = max(2, packet.hopCount)
            peer.viaNodeId = relayNeighborNodeId
        }

        let rejoinedPeerCallback = wasOutOfRange ? toImmutablePeer(peer, nowMs: nowMs) : nil

        var audioCallbackData: (String, Int, Data)?
        var alertCallbackData: (String, String, QuickAlertType)?
        var pongTargetsAndData: (Set<String>, Data)?

        switch packet.type {
        case MeshPacket.typeAudioOpus:
            peer.lastAudioPacketMs = nowMs
            audioCallbackData = (packet.originNodeId, packet.seqNum, packet.payload)

        case MeshPacket.typeHeartbeat:
            if let hb = MeshPacket.decodeHeartbeatPayload(packet.payload) {
                peer.displayName = hb.displayName
                peer.bikeLabel = hb.bikeLabel
                peer.batteryPercent = hb.batteryPercent
                peer.isMuted = hb.isMuted
                peer.audioGear = hb.audioGear
            }

        case MeshPacket.typePing:
            if let (sentTs, _) = MeshPacket.decodePingPayload(packet.payload) {
                let pongSeq = nextControlSeq()
                let pong = MeshPacket(
                    type: MeshPacket.typePong,
                    originNodeId: localNodeId,
                    seqNum: pongSeq,
                    hopCount: 1,
                    remainingTtl: MeshPacket.defaultMaxTtl,
                    payload: MeshPacket.encodePingPayload(sentTimestampMs: sentTs, targetNodeId: packet.originNodeId)
                )
                _ = markSeen(originNodeId: localNodeId, packetType: pong.type, seqNum: pong.seqNum)
                pongTargetsAndData = (Set(endpointToNodeId.keys), pong.encode())
            }

        case MeshPacket.typePong:
            if let (origSentTs, targetNode) = MeshPacket.decodePingPayload(packet.payload),
               targetNode == localNodeId
            {
                let rtt = min(999, max(2, Int(nowMs - origSentTs)))
                peer.rttMs = peer.rttMs == 0 ? rtt : ((peer.rttMs * 3 + rtt) / 4)
            }

        case MeshPacket.typeQuickAlert:
            if let code = packet.payload.first, let alert = QuickAlertType(rawValue: code) {
                alertCallbackData = (packet.originNodeId, peer.displayName, alert)
            }

        default:
            break
        }

        var relayTargetsAndData: (Set<String>, Data)?
        if let relayPacket = packet.prepareRelayCopy() {
            let forwardEndpoints = Set(endpointToNodeId.keys.filter { $0 != fromEndpointId })
            if !forwardEndpoints.isEmpty {
                relayTargetsAndData = (forwardEndpoints, relayPacket.encode())
            }
        }
        lock.unlock()

        if let p = newPeerCallback { onPeerJoined(p) }
        if let p = rejoinedPeerCallback { onPeerRejoined(p) }
        if let (origin, seq, opus) = audioCallbackData { onRemoteAudioFrame(origin, seq, opus) }
        if let (origin, senderName, alert) = alertCallbackData { onQuickAlertReceived(origin, senderName, alert) }
        if let (targets, data) = pongTargetsAndData { sendToDirectEndpoints(targets, data) }
        if let (targets, data) = relayTargetsAndData { sendToDirectEndpoints(targets, data) }
    }

    func sweepAndSnapshotPeers(nowMs: Int64 = OpusCodecEngine.currentTimeMs()) -> [RiderPeer] {
        lock.lock()
        var outOfRangeCallbacks: [RiderPeer] = []
        var list: [RiderPeer] = []
        list.reserveCapacity(knownPeers.count)

        for rec in knownPeers.values {
            let hasDirectLink = nodeIdToEndpoint[rec.nodeId] != nil
            let silenceMs = nowMs - rec.lastSeenMs

            if !hasDirectLink && silenceMs > Self.peerOutOfRangeTimeoutMs {
                if !rec.isOutOfRangeNotified {
                    rec.isOutOfRangeNotified = true
                    outOfRangeCallbacks.append(toImmutablePeer(rec, nowMs: nowMs))
                }
            } else if hasDirectLink {
                rec.hopCount = 1
                rec.viaNodeId = nil
            }
            list.append(toImmutablePeer(rec, nowMs: nowMs))
        }
        lock.unlock()

        for p in outOfRangeCallbacks {
            onPeerOutOfRange(p)
        }

        return list.sorted {
            if $0.connectionState != $1.connectionState {
                return $0.connectionState < $1.connectionState
            }
            if $0.hopCount != $1.hopCount {
                return $0.hopCount < $1.hopCount
            }
            return $0.displayName < $1.displayName
        }
    }

    func clearAll() {
        lock.lock()
        endpointToNodeId.removeAll()
        nodeIdToEndpoint.removeAll()
        seenPacketsByOrigin.removeAll()
        seenSetsByOrigin.removeAll()
        knownPeers.removeAll()
        lock.unlock()
    }

    private func toImmutablePeer(_ rec: MutablePeerRecord, nowMs: Int64) -> RiderPeer {
        let hasDirect = nodeIdToEndpoint[rec.nodeId] != nil
        let isOut = !hasDirect && (rec.isOutOfRangeNotified || (nowMs - rec.lastSeenMs > Self.peerOutOfRangeTimeoutMs))
        let state: PeerConnectionState
        if isOut {
            state = .outOfRangeWaiting
        } else if hasDirect || rec.hopCount <= 1 {
            state = .direct1Hop
        } else {
            state = .relayedMultiHop
        }
        let viaName = rec.viaNodeId.flatMap { knownPeers[$0]?.displayName }
        return RiderPeer(
            nodeId: rec.nodeId,
            displayName: rec.displayName,
            bikeLabel: rec.bikeLabel,
            hopCount: hasDirect ? 1 : rec.hopCount,
            viaPeerName: state == .relayedMultiHop ? viaName : nil,
            rttMs: rec.rttMs,
            batteryPercent: rec.batteryPercent,
            audioGear: rec.audioGear,
            isSpeaking: !isOut && (nowMs - rec.lastAudioPacketMs <= Self.peerSpeakingTimeoutMs),
            isMuted: rec.isMuted,
            connectionState: state,
            lastSeenMs: rec.lastSeenMs
        )
    }

    private func markSeen(originNodeId: String, packetType: UInt8, seqNum: Int) -> Bool {
        let key = (Int(packetType) << 16) | (seqNum & 0xFFFF)
        var set = seenSetsByOrigin[originNodeId] ?? []
        if set.contains(key) { return false }
        set.insert(key)

        var deque = seenPacketsByOrigin[originNodeId] ?? []
        deque.append(key)
        while deque.count > Self.dedupWindowPerPeer {
            let evicted = deque.removeFirst()
            set.remove(evicted)
        }
        seenSetsByOrigin[originNodeId] = set
        seenPacketsByOrigin[originNodeId] = deque
        return true
    }

    private func nextControlSeq() -> Int {
        controlSeqCounter = (controlSeqCounter + 1) & 0xFFFF
        return controlSeqCounter
    }
}
