import Foundation

/// Swift port of Stateless Dual-Path Managed-Flooding Mesh Router & Convoy Presence Tracker.
final class MeshRouter {
    static let dedupAudioWindowPerPeer = 320
    static let dedupControlWindowPerPeer = 2048
    static let alertDeliveryCooldownMs: Int64 = 4_000
    static let internetRelayEndpointId = "relay:mqtt"
    static let peerSpeakingTimeoutMs: Int64 = 380
    static let peerOutOfRangeTimeoutMs: Int64 = 7_500
    static let relayOutOfRangeTimeoutMs: Int64 = 22_000
    static let outOfRangeAnnounceCooldownMs: Int64 = 45_000
    static let rejoinAnnounceCooldownMs: Int64 = 25_000

    let localNodeId: String

    private let lock = NSLock()
    private let sendToDirectEndpoints: (Set<String>, Data) -> Void
    private let onRemoteAudioFrame: (String, Int, Data) -> Void
    private let onQuickAlertReceived: (String, String, QuickAlertType) -> Void
    private let onPeerJoined: (RiderPeer) -> Void
    private let onPeerOutOfRange: (RiderPeer) -> Void
    private let onPeerRejoined: (RiderPeer) -> Void
    private let sendToInternetRelay: (Data) -> Void
    private let onWaypointReceived: (ConvoyWaypoint) -> Void
    private let onSosAlertReceived: (SosAlertEvent) -> Void
    private let onRiderStatusReceived: (RiderStatusBanner) -> Void
    private let onRouteSyncReceived: (String, String, MeshPacket.DecodedRouteSync) -> Void
    private let onRemoteAudioFrameEx: ((String, Int, Data, Bool) -> Void)?

    private var endpointToNodeId: [String: String] = [:]
    private var nodeIdToEndpoint: [String: String] = [:]
    private var seenAudioPacketsByOrigin: [String: [Int]] = [:]
    private var seenAudioSetsByOrigin: [String: Set<Int>] = [:]
    private var seenControlPacketsByOrigin: [String: [Int]] = [:]
    private var seenControlSetsByOrigin: [String: Set<Int>] = [:]
    private var recentAlertDeliveries: [String: Int64] = [:]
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
        var lastLocalMeshSeenMs: Int64 = 0
        var lastInternetRelaySeenMs: Int64 = 0
        var isOutOfRangeNotified: Bool = false
        var lastOutOfRangeAnnouncedMs: Int64 = 0
        var lastRejoinAnnouncedMs: Int64 = 0
        var latitude: Double? = nil
        var longitude: Double? = nil
        var speedKmh: Double = 0
        var headingDeg: Double = 0
        var altitudeMeters: Int = 0
        var lastGpsUpdateMs: Int64 = 0
        var latestStatus: RiderStatusType? = nil
        var isRoadCaptain: Bool = false

        var lastSeenMs: Int64 {
            max(lastLocalMeshSeenMs, lastInternetRelaySeenMs)
        }

        init(
            nodeId: String,
            displayName: String,
            hopCount: Int = 1,
            viaNodeId: String? = nil,
            lastLocalMeshSeenMs: Int64 = 0,
            lastInternetRelaySeenMs: Int64 = 0
        ) {
            self.nodeId = nodeId
            self.displayName = displayName
            self.hopCount = hopCount
            self.viaNodeId = viaNodeId
            self.lastLocalMeshSeenMs = lastLocalMeshSeenMs
            self.lastInternetRelaySeenMs = lastInternetRelaySeenMs
        }
    }

    init(
        rawLocalNodeId: String,
        sendToDirectEndpoints: @escaping (Set<String>, Data) -> Void,
        onRemoteAudioFrame: @escaping (String, Int, Data) -> Void = { _, _, _ in },
        onQuickAlertReceived: @escaping (String, String, QuickAlertType) -> Void = { _, _, _ in },
        onPeerJoined: @escaping (RiderPeer) -> Void = { _ in },
        onPeerOutOfRange: @escaping (RiderPeer) -> Void = { _ in },
        onPeerRejoined: @escaping (RiderPeer) -> Void = { _ in },
        sendToInternetRelay: @escaping (Data) -> Void = { _ in },
        onWaypointReceived: @escaping (ConvoyWaypoint) -> Void = { _ in },
        onSosAlertReceived: @escaping (SosAlertEvent) -> Void = { _ in },
        onRiderStatusReceived: @escaping (RiderStatusBanner) -> Void = { _ in },
        onRouteSyncReceived: @escaping (String, String, MeshPacket.DecodedRouteSync) -> Void = { _, _, _ in },
        onRemoteAudioFrameEx: ((String, Int, Data, Bool) -> Void)? = nil
    ) {
        self.localNodeId = MeshPacket.normalizeNodeId(rawLocalNodeId)
        self.sendToDirectEndpoints = sendToDirectEndpoints
        self.onRemoteAudioFrame = onRemoteAudioFrame
        self.onQuickAlertReceived = onQuickAlertReceived
        self.onPeerJoined = onPeerJoined
        self.onPeerOutOfRange = onPeerOutOfRange
        self.onPeerRejoined = onPeerRejoined
        self.sendToInternetRelay = sendToInternetRelay
        self.onWaypointReceived = onWaypointReceived
        self.onSosAlertReceived = onSosAlertReceived
        self.onRiderStatusReceived = onRiderStatusReceived
        self.onRouteSyncReceived = onRouteSyncReceived
        self.onRemoteAudioFrameEx = onRemoteAudioFrameEx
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
            existing.lastLocalMeshSeenMs = nowMs
            existing.isOutOfRangeNotified = false
            if !initialDisplayName.trimmingCharacters(in: .whitespaces).isEmpty {
                existing.displayName = initialDisplayName
            }
            if wasOut && (existing.lastRejoinAnnouncedMs == 0 || (nowMs - existing.lastRejoinAnnouncedMs) >= Self.rejoinAnnounceCooldownMs) {
                existing.lastRejoinAnnouncedMs = nowMs
                rejoinedPeer = toImmutablePeer(existing, nowMs: nowMs)
            }
        } else {
            let rec = MutablePeerRecord(
                nodeId: peerNodeId,
                displayName: initialDisplayName.isEmpty ? "Rider" : initialDisplayName,
                hopCount: 1,
                viaNodeId: nil,
                lastLocalMeshSeenMs: nowMs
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

    var allowRelayAudioWhileLocalAlive: Bool = false

    func shouldSendVoiceViaRelay(nowMs: Int64 = OpusCodecEngine.currentTimeMs()) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if allowRelayAudioWhileLocalAlive { return true }
        if endpointToNodeId.isEmpty { return !knownPeers.isEmpty }
        return knownPeers.values.contains { rec in
            let hasDirect = nodeIdToEndpoint[rec.nodeId] != nil
            let localSilence = rec.lastLocalMeshSeenMs == 0 ? Int64.max : (nowMs - rec.lastLocalMeshSeenMs)
            return !hasDirect && localSilence > Self.peerOutOfRangeTimeoutMs
        }
    }

    func originateBundledAudioFrames(baseSeqNum: Int, opusFrames: [Data]) {
        guard !opusFrames.isEmpty else { return }
        lock.lock()
        let packet = MeshPacket(
            type: MeshPacket.typeAudioBundle,
            originNodeId: localNodeId,
            seqNum: baseSeqNum & 0xFFFF,
            hopCount: 1,
            remainingTtl: 1,
            payload: MeshPacket.encodeAudioBundlePayload(opusFrames)
        )
        _ = markSeen(originNodeId: localNodeId, packetType: packet.type, seqNum: packet.seqNum)
        let encoded = packet.encode()
        lock.unlock()
        sendToInternetRelay(encoded)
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
        isRoadCaptain: Bool = false,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        lock.lock()
        let targets = Set(endpointToNodeId.keys)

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
                audioGear: audioGear,
                isRoadCaptain: isRoadCaptain
            )
        )
        _ = markSeen(originNodeId: localNodeId, packetType: hbPacket.type, seqNum: hbPacket.seqNum)
        let hbEncoded = hbPacket.encode()

        var pingEncoded: Data?
        if !targets.isEmpty {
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
            pingEncoded = pingPacket.encode()
        }
        lock.unlock()

        if !targets.isEmpty {
            sendToDirectEndpoints(targets, hbEncoded)
        }
        sendToInternetRelay(hbEncoded)
        if let pingEncoded, !targets.isEmpty {
            sendToDirectEndpoints(targets, pingEncoded)
        }
    }

    func originateQuickAlert(_ alertType: QuickAlertType) {
        originateRelayablePacket(type: MeshPacket.typeQuickAlert, ttl: MeshPacket.defaultMaxTtl, payload: Data([alertType.rawValue]))
    }

    func originateGpsFix(_ fix: LocalGpsFix) {
        originateRelayablePacket(type: MeshPacket.typeGpsTelemetry, ttl: MeshPacket.defaultMaxTtl, payload: MeshPacket.encodeGpsPayload(fix: fix))
    }

    func originateWaypoint(_ wp: ConvoyWaypoint) {
        originateRelayablePacket(type: MeshPacket.typeHazardWaypoint, ttl: MeshPacket.defaultMaxTtl, payload: MeshPacket.encodeWaypointPayload(wp))
    }

    func originateSosAlert(_ event: SosAlertEvent) {
        originateRelayablePacket(type: MeshPacket.typeSosCrashAlert, ttl: MeshPacket.sosMaxTtl, payload: MeshPacket.encodeSosPayload(event))
    }

    func originateRiderStatus(_ status: RiderStatusType, senderName: String, latitude: Double?, longitude: Double?) {
        let payload = MeshPacket.encodeRiderStatusPayload(
            status: status,
            senderName: senderName,
            latitude: latitude,
            longitude: longitude
        )
        originateRelayablePacket(type: MeshPacket.typeRiderStatus, ttl: MeshPacket.defaultMaxTtl, payload: payload)
    }

    func originateRouteSync(_ sync: MeshPacket.DecodedRouteSync) {
        let payload = MeshPacket.encodeRouteSyncPayload(sync)
        originateRelayablePacket(type: MeshPacket.typeRouteSync, ttl: MeshPacket.defaultMaxTtl, payload: payload)
    }

    private func originateRelayablePacket(type: UInt8, ttl: Int, payload: Data) {
        lock.lock()
        let targets = Set(endpointToNodeId.keys)
        let seq = nextControlSeq()
        let packet = MeshPacket(
            type: type,
            originNodeId: localNodeId,
            seqNum: seq,
            hopCount: 1,
            remainingTtl: ttl,
            payload: payload
        )
        _ = markSeen(originNodeId: localNodeId, packetType: packet.type, seqNum: packet.seqNum)
        let encoded = packet.encode()
        lock.unlock()

        if !targets.isEmpty {
            sendToDirectEndpoints(targets, encoded)
        }
        sendToInternetRelay(encoded)
    }

    func onPacketReceived(
        fromEndpointId: String,
        rawBytes: Data,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        guard let packet = MeshPacket.decode(rawBytes) else { return }
        guard packet.originNodeId != localNodeId else { return }

        let fromRelay = (fromEndpointId == Self.internetRelayEndpointId)
        if fromRelay && packet.type == MeshPacket.typeAudioOpus { return }

        lock.lock()
        var newPeerCallback: RiderPeer?
        let peer: MutablePeerRecord
        if let existing = knownPeers[packet.originNodeId] {
            peer = existing
        } else {
            let created = MutablePeerRecord(
                nodeId: packet.originNodeId,
                displayName: "Rider \(packet.originNodeId.prefix(4).uppercased())",
                lastLocalMeshSeenMs: fromRelay ? 0 : nowMs,
                lastInternetRelaySeenMs: fromRelay ? nowMs : 0
            )
            knownPeers[packet.originNodeId] = created
            newPeerCallback = toImmutablePeer(created, nowMs: nowMs)
            peer = created
        }

        let wasOutOfRange = peer.isOutOfRangeNotified
        let localAliveBefore = (nodeIdToEndpoint[packet.originNodeId] != nil) ||
            (peer.lastLocalMeshSeenMs > 0 && nowMs - peer.lastLocalMeshSeenMs <= Self.peerOutOfRangeTimeoutMs)
        if fromRelay && packet.type == MeshPacket.typeAudioBundle && localAliveBefore && !allowRelayAudioWhileLocalAlive {
            lock.unlock()
            return
        }
        var rejoinedPeerCallback: RiderPeer? = nil
        if fromRelay {
            peer.lastInternetRelaySeenMs = nowMs
        } else {
            peer.lastLocalMeshSeenMs = nowMs
            let relayNeighborNodeId = endpointToNodeId[fromEndpointId]
            let isDirectOrigin = (relayNeighborNodeId == packet.originNodeId) || packet.hopCount == 1
            if isDirectOrigin && nodeIdToEndpoint[packet.originNodeId] != nil {
                peer.hopCount = 1
                peer.viaNodeId = nil
            } else {
                peer.hopCount = max(2, packet.hopCount)
                peer.viaNodeId = relayNeighborNodeId
            }
            peer.isOutOfRangeNotified = false
            if wasOutOfRange && (peer.lastRejoinAnnouncedMs == 0 || (nowMs - peer.lastRejoinAnnouncedMs) >= Self.rejoinAnnounceCooldownMs) {
                peer.lastRejoinAnnouncedMs = nowMs
                rejoinedPeerCallback = toImmutablePeer(peer, nowMs: nowMs)
            }
        }

        guard markSeen(originNodeId: packet.originNodeId, packetType: packet.type, seqNum: packet.seqNum) else {
            lock.unlock()
            if let p = newPeerCallback { onPeerJoined(p) }
            if let p = rejoinedPeerCallback { onPeerRejoined(p) }
            return
        }

        var audioCallbackData: (String, Int, Data)?
        var bundledAudioCallbacks: [(String, Int, Data)] = []
        var alertCallbackData: (String, String, QuickAlertType)?
        var waypointCallback: ConvoyWaypoint?
        var sosCallback: SosAlertEvent?
        var statusCallback: RiderStatusBanner?
        var routeSyncCallback: (String, String, MeshPacket.DecodedRouteSync)?
        var pongTargetsAndData: (Set<String>, Data)?

        switch packet.type {
        case MeshPacket.typeAudioOpus:
            peer.lastAudioPacketMs = nowMs
            audioCallbackData = (packet.originNodeId, packet.seqNum, packet.payload)

        case MeshPacket.typeAudioBundle:
            if let frames = MeshPacket.decodeAudioBundlePayload(packet.payload) {
                if !localAliveBefore || allowRelayAudioWhileLocalAlive {
                    peer.lastAudioPacketMs = nowMs
                }
                for (idx, f) in frames.enumerated() {
                    bundledAudioCallbacks.append((packet.originNodeId, (packet.seqNum + idx) & 0xFFFF, f))
                }
            }
            lock.unlock()
            for (orig, s, f) in bundledAudioCallbacks {
                if let ex = onRemoteAudioFrameEx {
                    ex(orig, s, f, true)
                } else {
                    onRemoteAudioFrame(orig, s, f)
                }
            }
            return

        case MeshPacket.typeHeartbeat:
            if let hb = MeshPacket.decodeHeartbeatPayload(packet.payload) {
                peer.displayName = hb.displayName
                peer.bikeLabel = hb.bikeLabel
                peer.batteryPercent = hb.batteryPercent
                peer.isMuted = hb.isMuted
                peer.audioGear = hb.audioGear
                peer.isRoadCaptain = hb.isRoadCaptain
            }

        case MeshPacket.typePing:
            if !fromRelay, let (sentTs, _) = MeshPacket.decodePingPayload(packet.payload) {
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
            if !fromRelay,
               let (origSentTs, targetNode) = MeshPacket.decodePingPayload(packet.payload),
               targetNode == localNodeId
            {
                let rtt = min(999, max(2, Int(nowMs - origSentTs)))
                peer.rttMs = peer.rttMs == 0 ? rtt : ((peer.rttMs * 3 + rtt) / 4)
            }

        case MeshPacket.typeQuickAlert:
            if shouldDeliverAlertSemantic(packet, nowMs: nowMs),
               let code = packet.payload.first,
               let alert = QuickAlertType(rawValue: code)
            {
                alertCallbackData = (packet.originNodeId, peer.displayName, alert)
            }

        case MeshPacket.typeGpsTelemetry:
            if let fix = MeshPacket.decodeGpsPayload(packet.payload, timestampMs: nowMs) {
                peer.latitude = fix.latitude
                peer.longitude = fix.longitude
                peer.speedKmh = fix.speedKmh
                peer.headingDeg = fix.headingDeg
                peer.altitudeMeters = fix.altitudeMeters
                peer.lastGpsUpdateMs = nowMs
            }

        case MeshPacket.typeHazardWaypoint:
            if shouldDeliverAlertSemantic(packet, nowMs: nowMs),
               let wp = MeshPacket.decodeWaypointPayload(packet.payload, originNodeId: packet.originNodeId)
            {
                if !wp.senderName.isEmpty && peer.displayName.hasPrefix("Rider ") {
                    peer.displayName = wp.senderName
                }
                waypointCallback = wp
            }

        case MeshPacket.typeSosCrashAlert:
            if let sos = MeshPacket.decodeSosPayload(packet.payload, originNodeId: packet.originNodeId) {
                if sos.state != .cancelledOk {
                    peer.latitude = sos.latitude
                    peer.longitude = sos.longitude
                    peer.lastGpsUpdateMs = nowMs
                }
                if sos.state == .cancelledOk || shouldDeliverAlertSemantic(packet, nowMs: nowMs) {
                    sosCallback = sos
                }
            }

        case MeshPacket.typeRiderStatus:
            if shouldDeliverAlertSemantic(packet, nowMs: nowMs),
               let st = MeshPacket.decodeRiderStatusPayload(packet.payload)
            {
                peer.latestStatus = st.status
                if let lat = st.latitude, let lon = st.longitude {
                    peer.latitude = lat
                    peer.longitude = lon
                    peer.lastGpsUpdateMs = nowMs
                }
                statusCallback = RiderStatusBanner(
                    originNodeId: packet.originNodeId,
                    senderName: st.senderName.isEmpty ? peer.displayName : st.senderName,
                    status: st.status,
                    latitude: st.latitude,
                    longitude: st.longitude,
                    timestampMs: nowMs
                )
            }

        case MeshPacket.typeRouteSync:
            if let sync = MeshPacket.decodeRouteSyncPayload(packet.payload) {
                routeSyncCallback = (packet.originNodeId, peer.displayName, sync)
            }

        default:
            break
        }

        var relayTargetsAndData: (Set<String>, Data)?
        var bridgeOutToInternet: Data?
        if let relayPacket = packet.prepareRelayCopy() {
            let encoded = relayPacket.encode()
            let forwardEndpoints = Set(endpointToNodeId.keys.filter { $0 != fromEndpointId })
            if !forwardEndpoints.isEmpty {
                relayTargetsAndData = (forwardEndpoints, encoded)
            }
            if !fromRelay && packet.hopCount <= 1 && Self.isRelayBridgeable(packet.type) {
                bridgeOutToInternet = encoded
            }
        }
        lock.unlock()

        if let p = newPeerCallback { onPeerJoined(p) }
        if let p = rejoinedPeerCallback { onPeerRejoined(p) }
        if let (origin, seq, opus) = audioCallbackData { onRemoteAudioFrame(origin, seq, opus) }
        if let (origin, senderName, alert) = alertCallbackData { onQuickAlertReceived(origin, senderName, alert) }
        if let wp = waypointCallback { onWaypointReceived(wp) }
        if let sos = sosCallback { onSosAlertReceived(sos) }
        if let sb = statusCallback { onRiderStatusReceived(sb) }
        if let (origin, name, sync) = routeSyncCallback { onRouteSyncReceived(origin, name, sync) }
        if let (targets, data) = pongTargetsAndData, !targets.isEmpty { sendToDirectEndpoints(targets, data) }
        if let (targets, data) = relayTargetsAndData { sendToDirectEndpoints(targets, data) }
        if let bridgeData = bridgeOutToInternet { sendToInternetRelay(bridgeData) }
    }

    func sweepAndSnapshotPeers(nowMs: Int64 = OpusCodecEngine.currentTimeMs()) -> [RiderPeer] {
        lock.lock()
        var outOfRangeCallbacks: [RiderPeer] = []
        var list: [RiderPeer] = []
        list.reserveCapacity(knownPeers.count)

        for rec in knownPeers.values {
            let hasDirectLink = nodeIdToEndpoint[rec.nodeId] != nil
            let localSilence = rec.lastLocalMeshSeenMs == 0 ? Int64.max : (nowMs - rec.lastLocalMeshSeenMs)

            if !hasDirectLink && localSilence > Self.peerOutOfRangeTimeoutMs {
                if !rec.isOutOfRangeNotified {
                    rec.isOutOfRangeNotified = true
                    if rec.lastOutOfRangeAnnouncedMs == 0 || (nowMs - rec.lastOutOfRangeAnnouncedMs) >= Self.outOfRangeAnnounceCooldownMs {
                        rec.lastOutOfRangeAnnouncedMs = nowMs
                        outOfRangeCallbacks.append(toImmutablePeer(rec, nowMs: nowMs))
                    }
                }
            } else if hasDirectLink {
                rec.hopCount = 1
                rec.viaNodeId = nil
                rec.isOutOfRangeNotified = false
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
        seenAudioPacketsByOrigin.removeAll()
        seenAudioSetsByOrigin.removeAll()
        seenControlPacketsByOrigin.removeAll()
        seenControlSetsByOrigin.removeAll()
        recentAlertDeliveries.removeAll()
        knownPeers.removeAll()
        lock.unlock()
    }

    private static func isRelayBridgeable(_ type: UInt8) -> Bool {
        switch type {
        case MeshPacket.typeHeartbeat,
             MeshPacket.typeQuickAlert,
             MeshPacket.typeGpsTelemetry,
             MeshPacket.typeHazardWaypoint,
             MeshPacket.typeSosCrashAlert,
             MeshPacket.typeRiderStatus,
             MeshPacket.typeRouteSync:
            return true
        default:
            return false
        }
    }

    private func toImmutablePeer(_ rec: MutablePeerRecord, nowMs: Int64) -> RiderPeer {
        let hasDirect = nodeIdToEndpoint[rec.nodeId] != nil
        let localSilence = rec.lastLocalMeshSeenMs == 0 ? Int64.max : (nowMs - rec.lastLocalMeshSeenMs)
        let relaySilence = rec.lastInternetRelaySeenMs == 0 ? Int64.max : (nowMs - rec.lastInternetRelaySeenMs)
        let localAlive = hasDirect || localSilence <= Self.peerOutOfRangeTimeoutMs
        let relayAlive = relaySilence <= Self.relayOutOfRangeTimeoutMs

        let state: PeerConnectionState
        if hasDirect {
            state = .direct1Hop
        } else if localAlive && rec.hopCount <= 1 {
            state = .direct1Hop
        } else if localAlive {
            state = .relayedMultiHop
        } else if relayAlive {
            state = .internetRelayOnly
        } else {
            state = .outOfRangeWaiting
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
            isSpeaking: localAlive && (nowMs - rec.lastAudioPacketMs <= Self.peerSpeakingTimeoutMs),
            isMuted: rec.isMuted,
            connectionState: state,
            lastSeenMs: rec.lastSeenMs,
            latitude: rec.latitude,
            longitude: rec.longitude,
            speedKmh: rec.speedKmh,
            headingDeg: rec.headingDeg,
            altitudeMeters: rec.altitudeMeters,
            lastGpsUpdateMs: rec.lastGpsUpdateMs,
            isLastSeenPinFrozen: (state == .outOfRangeWaiting && rec.latitude != nil && rec.longitude != nil),
            latestStatus: rec.latestStatus,
            isRoadCaptain: rec.isRoadCaptain
        )
    }

    private func markSeen(originNodeId: String, packetType: UInt8, seqNum: Int) -> Bool {
        let key = (Int(packetType) << 16) | (seqNum & 0xFFFF)
        let isAudio = (packetType == MeshPacket.typeAudioOpus) || (packetType == MeshPacket.typeAudioBundle)
        let maxWindow = isAudio ? Self.dedupAudioWindowPerPeer : Self.dedupControlWindowPerPeer
        var set = (isAudio ? seenAudioSetsByOrigin[originNodeId] : seenControlSetsByOrigin[originNodeId]) ?? []
        if set.contains(key) { return false }
        set.insert(key)

        var deque = (isAudio ? seenAudioPacketsByOrigin[originNodeId] : seenControlPacketsByOrigin[originNodeId]) ?? []
        deque.append(key)
        while deque.count > maxWindow {
            let evicted = deque.removeFirst()
            set.remove(evicted)
        }
        if isAudio {
            seenAudioSetsByOrigin[originNodeId] = set
            seenAudioPacketsByOrigin[originNodeId] = deque
        } else {
            seenControlSetsByOrigin[originNodeId] = set
            seenControlPacketsByOrigin[originNodeId] = deque
        }
        return true
    }

    private func shouldDeliverAlertSemantic(_ packet: MeshPacket, nowMs: Int64) -> Bool {
        let sig = "\(packet.originNodeId):\(packet.type):\(packet.payload.base64EncodedString())"
        if let prev = recentAlertDeliveries[sig], (nowMs - prev) < Self.alertDeliveryCooldownMs {
            return false
        }
        recentAlertDeliveries[sig] = nowMs
        if recentAlertDeliveries.count > 128 {
            recentAlertDeliveries = recentAlertDeliveries.filter { (nowMs - $0.value) <= Self.alertDeliveryCooldownMs * 4 }
        }
        return true
    }

    private func nextControlSeq() -> Int {
        controlSeqCounter = (controlSeqCounter + 1) & 0xFFFF
        return controlSeqCounter
    }
}
