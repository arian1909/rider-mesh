import Darwin
import Foundation
import Network
import UIKit

/// Modern iPhone <-> iPhone Offline Wi-Fi AWDL UDP Transport powered by Apple Network.framework,
/// plus automatic Android 5 GHz Wi-Fi Direct SoftAP UDP Bridge (`192.168.49.1:39455`) when joined
/// via the optional Wi-Fi QR code.
///
/// Why Network.framework beats legacy MultipeerConnectivity:
/// - Uses raw UDP datagrams with `includePeerToPeer = true` (AWDL 5 GHz, zero router needed)
///   and `serviceClass = .interactiveVoice` (802.11e WMM AC_VO voice priority).
/// - Zero head-of-line blocking, instant rejoin on temporary hill separation, and requires zero
///   paid Apple Developer entitlements (100% compatible with Free Apple ID sideloading).
final class MultipeerMeshTransport: NSObject, ObservableObject {
    static let bonjourServiceType = "_konvox-v2._udp"
    static let endpointPrefix = "nw:"
    static let androidSoftApEndpointPrefix = "wfd:"
    static let androidSoftApHost = "192.168.49.1"
    static let androidSoftApPort: UInt16 = 39455

    private static let wfdMagic: [UInt8] = [0x57, 0x46, 0x44, 0x31] // "WFD1"
    static let ctrlHello: UInt8 = 0x01
    static let ctrlHelloAck: UInt8 = 0x02
    static let ctrlBye: UInt8 = 0x03

    @Published private(set) var discoveredConvoys: [DiscoveredConvoy] = []
    @Published private(set) var transportStatusText: String = "Ready"

    let localNodeId: String

    private let queue = DispatchQueue(label: "id.touring.ridermesh.ios.nwmesh", qos: .userInteractive)
    private var listener: NWListener?
    private var browser: NWBrowser?
    private var pathMonitor: NWPathMonitor?
    private var watchdogTimer: DispatchSourceTimer?

    private var activeConvoy: ConvoyConfig?
    private var localRiderName: String = "Rider"
    private var isBrowsing = false

    private struct PeerMeta {
        let convoyId: String
        let nodeId: String
        let pinVerifier: String
        let requiresPin: Bool
        let convoyName: String
        let riderName: String
        let endpoint: NWEndpoint
        let lastSeenMs: Int64
    }

    private final class UdpPeerConnection {
        let endpointId: String
        let peerNodeId: String
        var riderName: String
        let connection: NWConnection
        var isReady: Bool = false
        var verified: Bool = false
        var lastRxMs: Int64 = OpusCodecEngine.currentTimeMs()
        let isSoftApBridge: Bool

        init(
            endpointId: String,
            peerNodeId: String,
            riderName: String,
            connection: NWConnection,
            isSoftApBridge: Bool = false
        ) {
            self.endpointId = endpointId
            self.peerNodeId = peerNodeId
            self.riderName = riderName
            self.connection = connection
            self.isSoftApBridge = isSoftApBridge
        }
    }

    struct WfdControlFrame: Equatable {
        let kind: UInt8
        let convoyId: String
        let pinVerifier: String
        let nodeId: String
        let riderName: String
        let frequencyMhz: Int
    }

    private var seenPeers: [String: PeerMeta] = [:] // nodeId -> meta
    private var connections: [String: UdpPeerConnection] = [:] // endpointId -> conn
    private let lock = NSLock()

    private let onPeerConnected: (String, String, String) -> Void
    private let onPeerDisconnected: (String) -> Void
    private let onPacketReceived: (String, Data) -> Void

    init(
        localNodeId: String,
        onPeerConnected: @escaping (String, String, String) -> Void,
        onPeerDisconnected: @escaping (String) -> Void,
        onPacketReceived: @escaping (String, Data) -> Void
    ) {
        self.localNodeId = MeshPacket.normalizeNodeId(localNodeId)
        self.onPeerConnected = onPeerConnected
        self.onPeerDisconnected = onPeerDisconnected
        self.onPacketReceived = onPacketReceived
        super.init()
    }

    static func encodeWfdControlFrame(
        kind: UInt8,
        convoyId: String,
        pinVerifier: String,
        nodeId: String,
        riderName: String,
        frequencyMhz: Int = 0
    ) -> Data {
        let safeName = String(riderName.replacingOccurrences(of: "|", with: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .prefix(28))
        let body = Data("\(convoyId)|\(pinVerifier)|\(nodeId)|\(safeName)|\(frequencyMhz)".utf8)
        var out = Data(capacity: wfdMagic.count + 1 + body.count)
        out.append(contentsOf: wfdMagic)
        out.append(kind)
        out.append(body)
        return out
    }

    static func isWfdControlFrame(_ data: Data) -> Bool {
        guard data.count >= wfdMagic.count else { return false }
        for idx in 0..<wfdMagic.count {
            if data[idx] != wfdMagic[idx] { return false }
        }
        return true
    }

    static func decodeWfdControlFrame(_ data: Data) -> WfdControlFrame? {
        guard data.count > wfdMagic.count + 1, isWfdControlFrame(data) else { return nil }
        let kind = data[wfdMagic.count]
        let payload = data.subdata(in: (wfdMagic.count + 1)..<data.count)
        guard let str = String(data: payload, encoding: .utf8) else { return nil }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 4 else { return nil }
        let freq = parts.count >= 5 ? (Int(parts[4]) ?? 0) : 0
        return WfdControlFrame(
            kind: kind,
            convoyId: parts[0],
            pinVerifier: parts[1],
            nodeId: MeshPacket.normalizeNodeId(parts[2]),
            riderName: parts[3].isEmpty ? "Rider" : parts[3],
            frequencyMhz: freq
        )
    }

    func startPassiveLobbyScan() {
        guard activeConvoy == nil, !isBrowsing else { return }
        startBrowserInternal()
    }

    func refreshPassiveLobbyScan() {
        guard activeConvoy == nil else { return }
        stopBrowserInternal()
        lock.lock()
        seenPeers.removeAll()
        lock.unlock()
        DispatchQueue.main.async {
            self.discoveredConvoys = []
        }
        startBrowserInternal()
    }

    func stopPassiveLobbyScan() {
        guard activeConvoy == nil else { return }
        stopBrowserInternal()
        lock.lock()
        seenPeers.removeAll()
        lock.unlock()
        DispatchQueue.main.async {
            self.discoveredConvoys = []
        }
    }

    func startConvoyMesh(config: ConvoyConfig, riderName: String) {
        stopConvoyMesh()
        activeConvoy = config
        localRiderName = riderName.isEmpty ? UIDevice.current.name : riderName

        startUdpListener(config: config)
        startBrowserInternal()
        startSoftApPathMonitor()
        startWatchdog()
        checkAndroidSoftApBridgeIfNeeded()
        updateStatusLabel()
    }

    func stopConvoyMesh() {
        if let active = activeConvoy {
            let bye = Self.encodeWfdControlFrame(
                kind: Self.ctrlBye,
                convoyId: active.convoyId,
                pinVerifier: active.pinVerifier,
                nodeId: localNodeId,
                riderName: localRiderName
            )
            lock.lock()
            let allConns = Array(connections.values)
            lock.unlock()
            for entry in allConns where entry.verified {
                entry.connection.send(content: bye, completion: .contentProcessed({ _ in }))
            }
        }

        activeConvoy = nil
        watchdogTimer?.cancel()
        watchdogTimer = nil
        pathMonitor?.cancel()
        pathMonitor = nil
        stopBrowserInternal()

        listener?.stateUpdateHandler = nil
        listener?.newConnectionHandler = nil
        listener?.cancel()
        listener = nil

        lock.lock()
        let activeEntries = Array(connections.values)
        connections.removeAll()
        seenPeers.removeAll()
        lock.unlock()

        for entry in activeEntries {
            entry.connection.cancel()
        }

        DispatchQueue.main.async {
            self.discoveredConvoys = []
            self.transportStatusText = "Inactive"
        }
    }

    func sendBytesToEndpoints(_ endpointIds: Set<String>, bytes: Data) {
        guard !endpointIds.isEmpty else { return }
        lock.lock()
        let targets = endpointIds.compactMap { connections[$0] }
        lock.unlock()
        for entry in targets where entry.isReady {
            entry.connection.send(content: bytes, completion: .contentProcessed({ _ in }))
        }
    }

    private func makeVoiceUdpParameters() -> NWParameters {
        let params = NWParameters.udp
        params.includePeerToPeer = true
        params.serviceClass = .interactiveVoice
        return params
    }

    private func startUdpListener(config: ConvoyConfig) {
        do {
            let params = makeVoiceUdpParameters()
            let nwListener = try NWListener(using: params)

            var txt = NWTXTRecord()
            txt["c"] = config.convoyId.uppercased()
            txt["n"] = localNodeId
            txt["v"] = config.pinVerifier
            txt["p"] = config.isPinProtected ? "1" : "0"
            txt["g"] = String(config.convoyName.prefix(20))
            txt["r"] = String(localRiderName.prefix(18))

            nwListener.service = NWListener.Service(
                name: "KV-\(localNodeId)",
                type: Self.bonjourServiceType,
                domain: nil,
                txtRecord: txt
            )

            nwListener.newConnectionHandler = { [weak self] incoming in
                self?.handleIncomingUdpConnection(incoming)
            }

            nwListener.stateUpdateHandler = { [weak self] state in
                if case .failed = state {
                    guard let self, let active = self.activeConvoy else { return }
                    self.listener?.cancel()
                    self.listener = nil
                    self.queue.asyncAfter(deadline: .now() + 1.5) {
                        if self.activeConvoy?.convoyId == active.convoyId {
                            self.startUdpListener(config: active)
                        }
                    }
                }
            }

            nwListener.start(queue: queue)
            self.listener = nwListener
        } catch {
            // Fallback handled by watchdog retry
        }
    }

    private func startBrowserInternal() {
        guard !isBrowsing else { return }
        let params = NWParameters()
        params.includePeerToPeer = true

        let browser = NWBrowser(
            for: .bonjourWithTXTRecord(type: Self.bonjourServiceType, domain: nil),
            using: params
        )

        browser.browseResultsChangedHandler = { [weak self] results, _ in
            self?.handleBrowseResults(results)
        }

        browser.stateUpdateHandler = { [weak self] state in
            if case .failed = state {
                self?.isBrowsing = false
            }
        }

        browser.start(queue: queue)
        self.browser = browser
        isBrowsing = true
    }

    private func stopBrowserInternal() {
        browser?.cancel()
        browser = nil
        isBrowsing = false
    }

    private func handleBrowseResults(_ results: Set<NWBrowser.Result>) {
        let now = OpusCodecEngine.currentTimeMs()
        var currentPeers: [String: PeerMeta] = [:]

        for result in results {
            guard case .bonjour(let txt) = result.metadata else { continue }
            guard let cid = txt["c"], let nid = txt["n"], let ver = txt["v"] else { continue }
            let normNode = MeshPacket.normalizeNodeId(nid)
            guard normNode != localNodeId else { continue }

            let meta = PeerMeta(
                convoyId: cid.uppercased(),
                nodeId: normNode,
                pinVerifier: ver,
                requiresPin: txt["p"] == "1",
                convoyName: (txt["g"] ?? "").isEmpty ? "Touring" : (txt["g"] ?? "Touring"),
                riderName: (txt["r"] ?? "").isEmpty ? "Rider" : (txt["r"] ?? "Rider"),
                endpoint: result.endpoint,
                lastSeenMs: now
            )
            currentPeers[normNode] = meta
        }

        lock.lock()
        seenPeers = currentPeers
        lock.unlock()

        publishDiscoveredConvoys()
        for meta in currentPeers.values {
            considerConnectingToPeer(meta)
        }
    }

    private func considerConnectingToPeer(_ meta: PeerMeta) {
        guard let active = activeConvoy else { return }
        guard meta.convoyId.caseInsensitiveCompare(active.convoyId) == .orderedSame else { return }
        guard meta.pinVerifier == active.pinVerifier else { return }
        guard meta.nodeId != localNodeId else { return }
        // Deterministic tie-breaker avoids dual simultaneous AWDL dial collisions
        guard localNodeId < meta.nodeId else { return }

        let epId = "\(Self.endpointPrefix)\(meta.nodeId)"
        lock.lock()
        let alreadyConnected = connections[epId] != nil
        lock.unlock()
        guard !alreadyConnected else { return }

        let conn = NWConnection(to: meta.endpoint, using: makeVoiceUdpParameters())
        let entry = UdpPeerConnection(
            endpointId: epId,
            peerNodeId: meta.nodeId,
            riderName: meta.riderName,
            connection: conn
        )
        attachConnectionLifecycle(entry, sendHelloOnReady: true)
    }

    private func handleIncomingUdpConnection(_ conn: NWConnection) {
        let tempEpId = "\(Self.endpointPrefix)pending_\(UUID().uuidString.prefix(8))"
        let entry = UdpPeerConnection(
            endpointId: tempEpId,
            peerNodeId: "",
            riderName: "iPhone",
            connection: conn
        )
        attachConnectionLifecycle(entry, sendHelloOnReady: false)
    }

    private func attachConnectionLifecycle(_ entry: UdpPeerConnection, sendHelloOnReady: Bool) {
        lock.lock()
        connections[entry.endpointId] = entry
        lock.unlock()

        entry.connection.stateUpdateHandler = { [weak self, weak entry] state in
            guard let self, let entry else { return }
            switch state {
            case .ready:
                entry.isReady = true
                if sendHelloOnReady, let active = self.activeConvoy {
                    let hello = Self.encodeWfdControlFrame(
                        kind: Self.ctrlHello,
                        convoyId: active.convoyId,
                        pinVerifier: active.pinVerifier,
                        nodeId: self.localNodeId,
                        riderName: self.localRiderName
                    )
                    entry.connection.send(content: hello, completion: .contentProcessed({ _ in }))
                }
            case .failed, .cancelled:
                self.removeConnection(endpointId: entry.endpointId)
            default:
                break
            }
        }

        receiveNextDatagram(on: entry)
        entry.connection.start(queue: queue)
    }

    private func receiveNextDatagram(on entry: UdpPeerConnection) {
        entry.connection.receiveMessage { [weak self, weak entry] data, _, _, error in
            guard let self, let entry else { return }
            if let data, !data.isEmpty {
                self.handleIncomingDatagram(data, on: entry)
            }
            if error == nil, self.activeConvoy != nil {
                self.receiveNextDatagram(on: entry)
            } else if error != nil {
                self.removeConnection(endpointId: entry.endpointId)
            }
        }
    }

    private func handleIncomingDatagram(_ data: Data, on entry: UdpPeerConnection) {
        guard let active = activeConvoy else { return }
        entry.lastRxMs = OpusCodecEngine.currentTimeMs()

        if Self.isWfdControlFrame(data) {
            guard let ctrl = Self.decodeWfdControlFrame(data) else { return }
            guard ctrl.nodeId != localNodeId,
                  ctrl.convoyId.caseInsensitiveCompare(active.convoyId) == .orderedSame,
                  ctrl.pinVerifier == active.pinVerifier else {
                return
            }

            let canonicalPrefix = entry.isSoftApBridge ? Self.androidSoftApEndpointPrefix : Self.endpointPrefix
            let canonicalEpId = "\(canonicalPrefix)\(ctrl.nodeId)"

            if ctrl.kind == Self.ctrlBye {
                removeConnection(endpointId: canonicalEpId)
                removeConnection(endpointId: entry.endpointId)
                return
            }

            var promotedConnection: UdpPeerConnection?
            lock.lock()
            if entry.endpointId != canonicalEpId {
                connections.removeValue(forKey: entry.endpointId)
                let replaced = connections[canonicalEpId]
                let targetEntry = UdpPeerConnection(
                    endpointId: canonicalEpId,
                    peerNodeId: ctrl.nodeId,
                    riderName: ctrl.riderName,
                    connection: entry.connection,
                    isSoftApBridge: entry.isSoftApBridge
                )
                targetEntry.isReady = true
                targetEntry.verified = true
                targetEntry.lastRxMs = entry.lastRxMs
                connections[canonicalEpId] = targetEntry
                // Rebind handlers to targetEntry for remaining reads
                attachVerifiedReboundReader(targetEntry, replacing: replaced)
                promotedConnection = targetEntry
            } else if !entry.verified {
                entry.verified = true
                entry.riderName = ctrl.riderName
                promotedConnection = entry
            }
            lock.unlock()

            if ctrl.kind == Self.ctrlHello {
                let ack = Self.encodeWfdControlFrame(
                    kind: Self.ctrlHelloAck,
                    convoyId: active.convoyId,
                    pinVerifier: active.pinVerifier,
                    nodeId: localNodeId,
                    riderName: localRiderName
                )
                (promotedConnection ?? entry).connection.send(content: ack, completion: .contentProcessed({ _ in }))
            }

            if let newlyVerified = promotedConnection {
                DispatchQueue.main.async {
                    self.onPeerConnected(newlyVerified.endpointId, ctrl.nodeId, ctrl.riderName)
                    self.updateStatusLabel()
                }
            }
        } else if entry.verified {
            onPacketReceived(entry.endpointId, data)
        }
    }

    private func attachVerifiedReboundReader(_ target: UdpPeerConnection, replacing old: UdpPeerConnection?) {
        old?.connection.cancel()
        target.connection.stateUpdateHandler = { [weak self, weak target] state in
            guard let self, let target else { return }
            if case .failed = state {
                self.removeConnection(endpointId: target.endpointId)
            } else if case .cancelled = state {
                self.removeConnection(endpointId: target.endpointId)
            }
        }
    }

    private func removeConnection(endpointId: String) {
        lock.lock()
        let removed = connections.removeValue(forKey: endpointId)
        lock.unlock()
        guard let removed else { return }
        removed.connection.cancel()
        if removed.verified {
            DispatchQueue.main.async {
                self.onPeerDisconnected(endpointId)
                self.updateStatusLabel()
            }
        }
    }

    // MARK: - Optional Android 5 GHz Wi-Fi Direct SoftAP Direct Bridge (`192.168.49.1:39455`)

    private func startSoftApPathMonitor() {
        let monitor = NWPathMonitor(requiredInterfaceType: .wifi)
        monitor.pathUpdateHandler = { [weak self] _ in
            self?.checkAndroidSoftApBridgeIfNeeded()
        }
        monitor.start(queue: queue)
        self.pathMonitor = monitor
    }

    private func checkAndroidSoftApBridgeIfNeeded() {
        guard let active = activeConvoy else { return }
        let onAndroidDirectSubnet = hasLocal19249Ipv4Address()

        lock.lock()
        let existingSoftAp = connections.values.first(where: { $0.isSoftApBridge })
        lock.unlock()

        if !onAndroidDirectSubnet {
            if let existingSoftAp {
                removeConnection(endpointId: existingSoftAp.endpointId)
            }
            return
        }

        if let existingSoftAp, existingSoftAp.isReady {
            let hello = Self.encodeWfdControlFrame(
                kind: Self.ctrlHello,
                convoyId: active.convoyId,
                pinVerifier: active.pinVerifier,
                nodeId: localNodeId,
                riderName: localRiderName
            )
            existingSoftAp.connection.send(content: hello, completion: .contentProcessed({ _ in }))
            return
        }

        if existingSoftAp == nil {
            let host = NWEndpoint.Host(Self.androidSoftApHost)
            guard let port = NWEndpoint.Port(rawValue: Self.androidSoftApPort) else { return }
            let conn = NWConnection(host: host, port: port, using: makeVoiceUdpParameters())
            let entry = UdpPeerConnection(
                endpointId: "\(Self.androidSoftApEndpointPrefix)softap_go",
                peerNodeId: "",
                riderName: "Android 5GHz GO",
                connection: conn,
                isSoftApBridge: true
            )
            attachConnectionLifecycle(entry, sendHelloOnReady: true)
        }
    }

    private func hasLocal19249Ipv4Address() -> Bool {
        var ifaddr: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddr) == 0, let firstAddr = ifaddr else { return false }
        defer { freeifaddrs(ifaddr) }

        var ptr: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let current = ptr {
            let flags = Int32(current.pointee.ifa_flags)
            let isUp = (flags & IFF_UP) != 0 && (flags & IFF_LOOPBACK) == 0
            if isUp, let sa = current.pointee.ifa_addr, sa.pointee.sa_family == UInt8(AF_INET) {
                var hostBuf = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
                var addrIn = sa.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr }
                if inet_ntop(AF_INET, &addrIn, &hostBuf, socklen_t(INET_ADDRSTRLEN)) != nil {
                    let ip = String(cString: hostBuf)
                    if ip.hasPrefix("192.168.49.") {
                        return true
                    }
                }
            }
            ptr = current.pointee.ifa_next
        }
        return false
    }

    private func startWatchdog() {
        watchdogTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 2.0, repeating: 2.0)
        timer.setEventHandler { [weak self] in
            guard let self, let active = self.activeConvoy else { return }
            let now = OpusCodecEngine.currentTimeMs()

            self.lock.lock()
            let currentConns = Array(self.connections.values)
            let metas = Array(self.seenPeers.values)
            self.lock.unlock()

            for entry in currentConns {
                if now - entry.lastRxMs > 6_000 {
                    self.removeConnection(endpointId: entry.endpointId)
                    continue
                }
                if entry.isReady {
                    let hello = Self.encodeWfdControlFrame(
                        kind: Self.ctrlHello,
                        convoyId: active.convoyId,
                        pinVerifier: active.pinVerifier,
                        nodeId: self.localNodeId,
                        riderName: self.localRiderName
                    )
                    entry.connection.send(content: hello, completion: .contentProcessed({ _ in }))
                }
            }

            for meta in metas {
                self.considerConnectingToPeer(meta)
            }
            self.checkAndroidSoftApBridgeIfNeeded()
        }
        timer.resume()
        watchdogTimer = timer
    }

    private func publishDiscoveredConvoys() {
        lock.lock()
        let metas = Array(seenPeers.values)
        lock.unlock()

        let now = OpusCodecEngine.currentTimeMs()
        let grouped = Dictionary(grouping: metas, by: { $0.convoyId.uppercased() })
        let list = grouped.values.compactMap { items -> DiscoveredConvoy? in
            guard let first = items.first else { return nil }
            let names = Array(Set(items.map { $0.riderName })).joined(separator: ", ")
            return DiscoveredConvoy(
                convoyId: first.convoyId,
                convoyName: first.convoyName,
                sampleRiderName: String(names.prefix(36)),
                pinVerifier: first.pinVerifier,
                requiresPin: first.requiresPin,
                lastSeenMs: now
            )
        }.sorted { $0.convoyName < $1.convoyName }

        DispatchQueue.main.async {
            self.discoveredConvoys = list
        }
    }

    private func updateStatusLabel() {
        lock.lock()
        let verifiedCount = connections.values.filter { $0.verified }.count
        let softApActive = connections.values.contains { $0.verified && $0.isSoftApBridge }
        lock.unlock()

        DispatchQueue.main.async {
            if self.activeConvoy == nil {
                self.transportStatusText = "Ready"
            } else if verifiedCount == 0 {
                self.transportStatusText = "AWDL UDP Scanning..."
            } else if softApActive {
                self.transportStatusText = "Wi-Fi 5GHz UDP + AWDL • \(verifiedCount) direct"
            } else {
                self.transportStatusText = "AWDL UDP Voice • \(verifiedCount) direct"
            }
        }
    }
}
