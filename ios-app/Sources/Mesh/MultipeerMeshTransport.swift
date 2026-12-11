import Foundation
import MultipeerConnectivity
import UIKit

/// iPhone <-> iPhone Offline Wi-Fi Mesh Transport using Apple MultipeerConnectivity (AWDL).
/// Zero-popup automatic join/rejoin validated cryptographically via convoyId + pinVerifier.
final class MultipeerMeshTransport: NSObject, ObservableObject {
    // Apple rule: 1-15 chars, lowercase ASCII letters/digits/hyphens only!
    static let serviceType = "ridermesh-mc"
    static let endpointPrefix = "mc:"

    @Published private(set) var discoveredConvoys: [DiscoveredConvoy] = []
    @Published private(set) var transportStatusText: String = "Ready"

    let localNodeId: String
    private let localPeerID: MCPeerID
    private var session: MCSession?
    private var advertiser: MCNearbyServiceAdvertiser?
    private var browser: MCNearbyServiceBrowser?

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
    }

    private var seenPeers: [MCPeerID: PeerMeta] = [:]
    private var connectedEndpointMap: [String: MCPeerID] = [:] // endpointId -> MCPeerID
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
        self.localPeerID = MCPeerID(displayName: "RM-\(self.localNodeId)")
        self.onPeerConnected = onPeerConnected
        self.onPeerDisconnected = onPeerDisconnected
        self.onPacketReceived = onPacketReceived
        super.init()
    }

    func startPassiveLobbyScan() {
        guard activeConvoy == nil, !isBrowsing else { return }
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

        let mcSession = MCSession(peer: localPeerID, securityIdentity: nil, encryptionPreference: .none)
        mcSession.delegate = self
        self.session = mcSession

        let info: [String: String] = [
            "c": config.convoyId.uppercased(),
            "n": localNodeId,
            "v": config.pinVerifier,
            "p": config.isPinProtected ? "1" : "0",
            "g": String(config.convoyName.prefix(20)),
            "r": String(localRiderName.prefix(18))
        ]
        let adv = MCNearbyServiceAdvertiser(peer: localPeerID, discoveryInfo: info, serviceType: Self.serviceType)
        adv.delegate = self
        adv.startAdvertisingPeer()
        self.advertiser = adv

        startBrowserInternal()
        updateStatusLabel()
    }

    func stopConvoyMesh() {
        activeConvoy = nil
        advertiser?.stopAdvertisingPeer()
        advertiser = nil
        stopBrowserInternal()
        session?.disconnect()
        session = nil

        lock.lock()
        seenPeers.removeAll()
        connectedEndpointMap.removeAll()
        lock.unlock()

        DispatchQueue.main.async {
            self.discoveredConvoys = []
            self.transportStatusText = "Inactive"
        }
    }

    func sendBytesToEndpoints(_ endpointIds: Set<String>, bytes: Data) {
        guard let mcSession = session, !endpointIds.isEmpty else { return }
        lock.lock()
        let peers = endpointIds.compactMap { connectedEndpointMap[$0] }
        lock.unlock()
        guard !peers.isEmpty else { return }
        try? mcSession.send(bytes, toPeers: peers, with: .unreliable)
    }

    private func startBrowserInternal() {
        guard !isBrowsing else { return }
        let br = MCNearbyServiceBrowser(peer: localPeerID, serviceType: Self.serviceType)
        br.delegate = self
        br.startBrowsingForPeers()
        browser = br
        isBrowsing = true
    }

    private func stopBrowserInternal() {
        browser?.stopBrowsingForPeers()
        browser = nil
        isBrowsing = false
    }

    private func endpointId(for peerID: MCPeerID, nodeId: String) -> String {
        "\(Self.endpointPrefix)\(nodeId)"
    }

    private func considerInviting(peerID: MCPeerID, meta: PeerMeta) {
        guard let active = activeConvoy, let mcSession = session else { return }
        guard meta.convoyId.caseInsensitiveCompare(active.convoyId) == .orderedSame else { return }
        guard meta.pinVerifier == active.pinVerifier else { return }
        guard meta.nodeId != localNodeId else { return }
        guard !mcSession.connectedPeers.contains(peerID) else { return }

        // Deterministic lexicographical tie-breaker avoids dual simultaneous invitations
        if localNodeId < meta.nodeId {
            let ctx = Data("\(active.convoyId)|\(active.pinVerifier)|\(localNodeId)|\(localRiderName)".utf8)
            browser?.invitePeer(peerID, to: mcSession, withContext: ctx, timeout: 10)
        }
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
        let count = session?.connectedPeers.count ?? 0
        DispatchQueue.main.async {
            if self.activeConvoy == nil {
                self.transportStatusText = "Ready"
            } else if count == 0 {
                self.transportStatusText = "Scanning..."
            } else {
                self.transportStatusText = "Wi-Fi Mesh • \(count) direct"
            }
        }
    }
}

extension MultipeerMeshTransport: MCNearbyServiceBrowserDelegate {
    func browser(_ browser: MCNearbyServiceBrowser, foundPeer peerID: MCPeerID, withDiscoveryInfo info: [String: String]?) {
        guard let info,
              let cid = info["c"],
              let nid = info["n"],
              let ver = info["v"] else { return }
        let normNode = MeshPacket.normalizeNodeId(nid)
        guard normNode != localNodeId else { return }

        let meta = PeerMeta(
            convoyId: cid.uppercased(),
            nodeId: normNode,
            pinVerifier: ver,
            requiresPin: info["p"] == "1",
            convoyName: (info["g"] ?? "Touring").isEmpty ? "Touring" : (info["g"] ?? "Touring"),
            riderName: (info["r"] ?? "Rider").isEmpty ? "Rider" : (info["r"] ?? "Rider")
        )
        lock.lock()
        seenPeers[peerID] = meta
        lock.unlock()

        publishDiscoveredConvoys()
        considerInviting(peerID: peerID, meta: meta)
    }

    func browser(_ browser: MCNearbyServiceBrowser, lostPeer peerID: MCPeerID) {
        lock.lock()
        seenPeers.removeValue(forKey: peerID)
        lock.unlock()
        publishDiscoveredConvoys()
    }
}

extension MultipeerMeshTransport: MCNearbyServiceAdvertiserDelegate {
    func advertiser(
        _ advertiser: MCNearbyServiceAdvertiser,
        didReceiveInvitationFromPeer peerID: MCPeerID,
        withContext context: Data?,
        invitationHandler: @escaping (Bool, MCSession?) -> Void
    ) {
        guard let active = activeConvoy,
              let mcSession = session,
              let ctx = context,
              let str = String(data: ctx, encoding: .utf8) else {
            invitationHandler(false, nil)
            return
        }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 4,
              parts[0].caseInsensitiveCompare(active.convoyId) == .orderedSame,
              parts[1] == active.pinVerifier else {
            invitationHandler(false, nil)
            return
        }

        let peerNode = MeshPacket.normalizeNodeId(parts[2])
        lock.lock()
        seenPeers[peerID] = PeerMeta(
            convoyId: active.convoyId.uppercased(),
            nodeId: peerNode,
            pinVerifier: active.pinVerifier,
            requiresPin: active.isPinProtected,
            convoyName: active.convoyName,
            riderName: parts[3]
        )
        lock.unlock()

        invitationHandler(true, mcSession)
    }
}

extension MultipeerMeshTransport: MCSessionDelegate {
    func session(_ session: MCSession, peer peerID: MCPeerID, didChange state: MCSessionState) {
        lock.lock()
        let meta = seenPeers[peerID]
        let derivedNode = meta?.nodeId ?? MeshPacket.normalizeNodeId(peerID.displayName.replacingOccurrences(of: "RM-", with: ""))
        let epId = endpointId(for: peerID, nodeId: derivedNode)

        switch state {
        case .connected:
            connectedEndpointMap[epId] = peerID
            lock.unlock()
            onPeerConnected(epId, derivedNode, meta?.riderName ?? "iPhone")
            updateStatusLabel()
        case .notConnected:
            connectedEndpointMap.removeValue(forKey: epId)
            lock.unlock()
            onPeerDisconnected(epId)
            updateStatusLabel()
        case .connecting:
            lock.unlock()
        @unknown default:
            lock.unlock()
        }
    }

    func session(_ session: MCSession, didReceive data: Data, fromPeer peerID: MCPeerID) {
        lock.lock()
        let meta = seenPeers[peerID]
        let derivedNode = meta?.nodeId ?? MeshPacket.normalizeNodeId(peerID.displayName.replacingOccurrences(of: "RM-", with: ""))
        let epId = endpointId(for: peerID, nodeId: derivedNode)
        lock.unlock()
        onPacketReceived(epId, data)
    }

    func session(_ session: MCSession, didReceive stream: InputStream, withName streamName: String, fromPeer peerID: MCPeerID) {}
    func session(_ session: MCSession, didStartReceivingResourceWithName resourceName: String, fromPeer peerID: MCPeerID, with progress: Progress) {}
    func session(_ session: MCSession, didFinishReceivingResourceWithName resourceName: String, fromPeer peerID: MCPeerID, at localURL: URL?, withError error: Error?) {}
}
