import CoreBluetooth
import Foundation

/// Cross-OS BLE L2CAP Connection-Oriented Channel Bridge (iPhone <-> Android).
///
/// Design rules:
/// - Publishes an unencrypted BLE L2CAP channel (`CBL2CAPChannel`) + GATT metadata characteristic
///   so Android riders discover and open direct L2CAP audio streams to this iPhone.
/// - Scans for Android riders advertising `bridgeServiceUUID` (and capped at `maxCrossOsBridges = 2`
///   closest Android peers so Bluetooth 2.4 GHz stays ultra-clean for AirPods/TWS).
/// - Uses only public CoreBluetooth APIs compatible with Free Apple ID sideloading.
final class BleL2capBridge: NSObject, ObservableObject {
    static let bridgeServiceUUID = CBUUID(string: "72696465-726D-6573-6831-000000000001")
    static let bridgeMetaCharUUID = CBUUID(string: "72696465-726D-6573-6831-000000000002")
    static let endpointPrefix = "ble:"
    static let maxCrossOsBridges = 2
    private static let metaPrefix = "RM1"
    private static let staleLinkTimeoutMs: Int64 = 12_000
    private static let maxQueuedFrames = 12

    @Published private(set) var discoveredConvoys: [DiscoveredConvoy] = []

    private struct RemoteMeta {
        let osCode: String
        let psm: UInt16
        let convoyId: String
        let nodeId: String
        let pinVerifier: String
        let requiresPin: Bool
        let convoyName: String
        let riderName: String
        let rssi: Int
        let lastSeenMs: Int64
    }

    private struct QueuedFrame {
        let priority: Int
        let enqueuedMs: Int64
        let framed: Data
    }

    private final class L2capLink: NSObject, StreamDelegate {
        let endpointId: String
        let channel: CBL2CAPChannel
        let decoder: L2capFrameCodec.StreamDecoder
        let writeQueue = DispatchQueue(label: "id.touring.ridermesh.ios.l2cap.write")
        private var sendQueue: [QueuedFrame] = []
        private let sendLock = NSLock()
        var lastRxMs: Int64 = OpusCodecEngine.currentTimeMs()
        var peerConfirmed = false
        var expectedConvoy: ConvoyConfig
        var fallbackName: String
        var onVerified: ((String, String, String) -> Void)?
        var onPacket: ((String, Data) -> Void)?
        var onClosed: ((String) -> Void)?

        init(
            initialEndpointId: String,
            channel: CBL2CAPChannel,
            expectedConvoy: ConvoyConfig,
            fallbackName: String,
            onVerified: @escaping (String, String, String) -> Void,
            onPacket: @escaping (String, Data) -> Void,
            onClosed: @escaping (String) -> Void
        ) {
            self.endpointId = initialEndpointId
            self.channel = channel
            self.expectedConvoy = expectedConvoy
            self.fallbackName = fallbackName
            self.onVerified = onVerified
            self.onPacket = onPacket
            self.onClosed = onClosed

            var capturedDecoder: L2capFrameCodec.StreamDecoder?
            self.decoder = L2capFrameCodec.StreamDecoder { _ in }
            super.init()

            capturedDecoder = L2capFrameCodec.StreamDecoder { [weak self] packetBytes in
                guard let self, let pkt = MeshPacket.decode(packetBytes) else { return }
                if pkt.type == MeshPacket.typeBridgeHello {
                    guard let hello = MeshPacket.decodeBridgeHelloPayload(pkt.payload),
                          hello.convoyId.caseInsensitiveCompare(self.expectedConvoy.convoyId) == .orderedSame,
                          hello.pinVerifier == self.expectedConvoy.pinVerifier else {
                        self.close()
                        return
                    }
                    if !self.peerConfirmed {
                        self.peerConfirmed = true
                        self.onVerified?(self.endpointId, pkt.originNodeId, hello.riderName.isEmpty ? self.fallbackName : hello.riderName)
                    }
                } else if self.peerConfirmed {
                    self.onPacket?(self.endpointId, packetBytes)
                }
            }
            _ = capturedDecoder
            // Re-bind decoder cleanly using helper
            self.rebindDecoder()
        }

        private var activeDecoder: L2capFrameCodec.StreamDecoder?

        private func rebindDecoder() {
            activeDecoder = L2capFrameCodec.StreamDecoder { [weak self] packetBytes in
                guard let self, let pkt = MeshPacket.decode(packetBytes) else { return }
                if pkt.type == MeshPacket.typeBridgeHello {
                    guard let hello = MeshPacket.decodeBridgeHelloPayload(pkt.payload),
                          hello.convoyId.caseInsensitiveCompare(self.expectedConvoy.convoyId) == .orderedSame,
                          hello.pinVerifier == self.expectedConvoy.pinVerifier else {
                        self.close()
                        return
                    }
                    if !self.peerConfirmed {
                        self.peerConfirmed = true
                        self.onVerified?(self.endpointId, pkt.originNodeId, hello.riderName.isEmpty ? self.fallbackName : hello.riderName)
                    }
                } else if self.peerConfirmed {
                    self.onPacket?(self.endpointId, packetBytes)
                }
            }
        }

        func open(localNodeId: String, localRiderName: String) {
            channel.inputStream.delegate = self
            channel.outputStream.delegate = self
            channel.inputStream.schedule(in: .main, forMode: .common)
            channel.outputStream.schedule(in: .main, forMode: .common)
            channel.inputStream.open()
            channel.outputStream.open()

            let hello = MeshPacket(
                type: MeshPacket.typeBridgeHello,
                originNodeId: localNodeId,
                seqNum: 1,
                hopCount: 1,
                remainingTtl: 1,
                payload: MeshPacket.encodeBridgeHelloPayload(
                    convoyId: expectedConvoy.convoyId,
                    pinVerifier: expectedConvoy.pinVerifier,
                    requiresPin: expectedConvoy.isPinProtected,
                    convoyName: expectedConvoy.convoyName,
                    riderName: localRiderName
                )
            )
            sendFrame(L2capFrameCodec.encodeFrame(hello.encode()))
        }

        func sendFrame(_ framed: Data, priority: Int = 6) {
            let now = OpusCodecEngine.currentTimeMs()
            sendLock.lock()
            if sendQueue.count >= BleL2capBridge.maxQueuedFrames {
                if priority > 2 {
                    sendLock.unlock()
                    return
                }
                if let dropIdx = sendQueue.indices.max(by: { sendQueue[$0].priority < sendQueue[$1].priority }),
                   sendQueue[dropIdx].priority >= priority {
                    sendQueue.remove(at: dropIdx)
                } else {
                    sendLock.unlock()
                    return
                }
            }
            sendQueue.append(QueuedFrame(priority: priority, enqueuedMs: now, framed: framed))
            sendQueue.sort { $0.priority < $1.priority }
            sendLock.unlock()
            flushNextFrame()
        }

        private func flushNextFrame() {
            writeQueue.async { [weak self] in
                guard let self, let out = self.channel.outputStream else { return }
                while out.hasSpaceAvailable {
                    self.sendLock.lock()
                    guard !self.sendQueue.isEmpty else {
                        self.sendLock.unlock()
                        break
                    }
                    let next = self.sendQueue.removeFirst()
                    self.sendLock.unlock()

                    if next.priority == 1 && (OpusCodecEngine.currentTimeMs() - next.enqueuedMs) > 180 {
                        continue // Drop expired audio frame under congestion instead of causing lag burst
                    }
                    let written = next.framed.withUnsafeBytes { raw -> Int in
                        guard let ptr = raw.bindMemory(to: UInt8.self).baseAddress else { return 0 }
                        return out.write(ptr, maxLength: next.framed.count)
                    }
                    if written <= 0 { break }
                }
            }
        }

        func stream(_ aStream: Stream, handle eventCode: Stream.Event) {
            switch eventCode {
            case .hasBytesAvailable:
                guard let input = channel.inputStream else { return }
                var buf = [UInt8](repeating: 0, count: 1024)
                let read = input.read(&buf, maxLength: buf.count)
                if read > 0 {
                    lastRxMs = OpusCodecEngine.currentTimeMs()
                    activeDecoder?.feed(Data(buf.prefix(read)))
                } else if read == 0 {
                    close()
                }
            case .hasSpaceAvailable:
                flushNextFrame()
            case .endEncountered, .errorOccurred:
                close()
            default:
                break
            }
        }

        func close() {
            channel.inputStream.close()
            channel.outputStream.close()
            channel.inputStream.remove(from: .main, forMode: .common)
            channel.outputStream.remove(from: .main, forMode: .common)
            onClosed?(endpointId)
        }
    }

    let localNodeId: String
    private var centralManager: CBCentralManager?
    private var peripheralManager: CBPeripheralManager?

    private var activeConvoy: ConvoyConfig?
    private var localRiderName: String = "Rider"
    private var publishedPsm: CBL2CAPPSM = 0
    private var gattServiceAdded = false
    private var shouldScan = false
    private var shouldAdvertise = false

    private var discoveredPeripherals: [UUID: CBPeripheral] = [:]
    private var seenMetaByPeripheral: [UUID: RemoteMeta] = [:]
    private var activeLinks: [String: L2capLink] = [:]
    private var watchdogTimer: DispatchSourceTimer?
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

    func startPassiveLobbyScan() {
        guard activeConvoy == nil else { return }
        shouldScan = true
        ensureCentralManager()
        if centralManager?.state == .poweredOn {
            beginScanning()
        }
    }

    func refreshPassiveLobbyScan() {
        guard activeConvoy == nil else { return }
        centralManager?.stopScan()
        lock.lock()
        seenMetaByPeripheral.removeAll()
        lock.unlock()
        DispatchQueue.main.async {
            self.discoveredConvoys = []
        }
        shouldScan = true
        ensureCentralManager()
        if centralManager?.state == .poweredOn {
            beginScanning()
        }
    }

    func stopPassiveLobbyScan() {
        guard activeConvoy == nil else { return }
        shouldScan = false
        centralManager?.stopScan()
        lock.lock()
        seenMetaByPeripheral.removeAll()
        lock.unlock()
        DispatchQueue.main.async {
            self.discoveredConvoys = []
        }
    }

    func startConvoyBridge(config: ConvoyConfig, riderName: String) {
        activeConvoy = config
        localRiderName = riderName.isEmpty ? "iPhone" : riderName
        shouldScan = true
        shouldAdvertise = true

        ensureCentralManager()
        ensurePeripheralManager()

        if centralManager?.state == .poweredOn {
            beginScanning()
        }
        if peripheralManager?.state == .poweredOn {
            setupPeripheralServicesAndPublish()
        }
        startWatchdog()
    }

    func stopConvoyBridge() {
        activeConvoy = nil
        shouldScan = false
        shouldAdvertise = false
        watchdogTimer?.cancel()
        watchdogTimer = nil

        centralManager?.stopScan()
        peripheralManager?.stopAdvertising()
        if publishedPsm != 0 {
            peripheralManager?.unpublishL2CAPChannel(publishedPsm)
            publishedPsm = 0
        }

        lock.lock()
        let links = Array(activeLinks.values)
        activeLinks.removeAll()
        seenMetaByPeripheral.removeAll()
        discoveredPeripherals.removeAll()
        lock.unlock()

        links.forEach { $0.close() }
        DispatchQueue.main.async {
            self.discoveredConvoys = []
        }
    }

    func sendBytesToEndpoints(_ endpointIds: Set<String>, packetBytes: Data) {
        guard !endpointIds.isEmpty else { return }
        let framed = L2capFrameCodec.encodeFrame(packetBytes)
        let pktType = packetBytes.count >= 3 ? packetBytes[2] : MeshPacket.typeHeartbeat
        let priority = MeshPacket.priorityRank(pktType)
        lock.lock()
        let targets = endpointIds.compactMap { activeLinks[$0] }
        lock.unlock()
        for link in targets {
            link.sendFrame(framed, priority: priority)
        }
    }

    private func startWatchdog() {
        watchdogTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: .main)
        timer.schedule(deadline: .now() + 4.0, repeating: 4.0)
        timer.setEventHandler { [weak self] in
            guard let self, self.activeConvoy != nil else { return }
            let now = OpusCodecEngine.currentTimeMs()
            self.lock.lock()
            let staleLinks = self.activeLinks.values.filter { now - $0.lastRxMs > Self.staleLinkTimeoutMs }
            self.lock.unlock()
            staleLinks.forEach { $0.close() }
        }
        timer.resume()
        watchdogTimer = timer
    }

    private func ensureCentralManager() {
        if centralManager == nil {
            centralManager = CBCentralManager(delegate: self, queue: .main)
        }
    }

    private func ensurePeripheralManager() {
        if peripheralManager == nil {
            peripheralManager = CBPeripheralManager(delegate: self, queue: .main)
        }
    }

    private func beginScanning() {
        guard shouldScan, centralManager?.state == .poweredOn else { return }
        centralManager?.scanForPeripherals(
            withServices: [Self.bridgeServiceUUID],
            options: [CBCentralManagerScanOptionAllowDuplicatesKey: false]
        )
    }

    private func setupPeripheralServicesAndPublish() {
        guard shouldAdvertise, let pm = peripheralManager, pm.state == .poweredOn else { return }
        if !gattServiceAdded {
            let service = CBMutableService(type: Self.bridgeServiceUUID, primary: true)
            let metaChar = CBMutableCharacteristic(
                type: Self.bridgeMetaCharUUID,
                properties: [.read],
                value: nil,
                permissions: [.readable]
            )
            service.characteristics = [metaChar]
            pm.add(service)
            gattServiceAdded = true
        }
        if publishedPsm == 0 {
            pm.publishL2CAPChannel(withEncryption: false)
        } else {
            pm.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [Self.bridgeServiceUUID]])
        }
    }

    private func buildMetadataData() -> Data {
        guard let active = activeConvoy else { return Data() }
        let safeName = String(active.convoyName.replacingOccurrences(of: "|", with: " ").prefix(20))
        let safeRider = String(localRiderName.replacingOccurrences(of: "|", with: " ").prefix(18))
        let pinFlag = active.isPinProtected ? "1" : "0"
        let str = "\(Self.metaPrefix)|I|\(publishedPsm)|\(active.convoyId.uppercased())|\(localNodeId)|\(active.pinVerifier)|\(pinFlag)|\(safeName)|\(safeRider)"
        return Data(str.utf8)
    }

    private func parseMetadata(_ data: Data, rssi: Int) -> RemoteMeta? {
        guard let str = String(data: data, encoding: .utf8) else { return nil }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 9, parts[0] == Self.metaPrefix else { return nil }
        return RemoteMeta(
            osCode: parts[1].uppercased(),
            psm: UInt16(parts[2]) ?? 0,
            convoyId: parts[3].uppercased(),
            nodeId: MeshPacket.normalizeNodeId(parts[4]),
            pinVerifier: parts[5],
            requiresPin: parts[6] == "1",
            convoyName: parts[7].isEmpty ? "Touring" : parts[7],
            riderName: parts[8].isEmpty ? "Rider" : parts[8],
            rssi: rssi,
            lastSeenMs: OpusCodecEngine.currentTimeMs()
        )
    }

    private func publishDiscoveredConvoys() {
        lock.lock()
        let metas = Array(seenMetaByPeripheral.values)
        lock.unlock()

        let now = OpusCodecEngine.currentTimeMs()
        let grouped = Dictionary(grouping: metas, by: { $0.convoyId })
        let list = grouped.values.compactMap { items -> DiscoveredConvoy? in
            guard let first = items.first else { return nil }
            let riders = Array(Set(items.map { $0.riderName })).joined(separator: ", ")
            return DiscoveredConvoy(
                convoyId: first.convoyId,
                convoyName: first.convoyName,
                sampleRiderName: String(riders.prefix(36)),
                pinVerifier: first.pinVerifier,
                requiresPin: first.requiresPin,
                lastSeenMs: now
            )
        }.sorted { $0.convoyName < $1.convoyName }

        DispatchQueue.main.async {
            self.discoveredConvoys = list
        }
    }

    private func attachChannel(_ channel: CBL2CAPChannel, peerUUID: UUID?, meta: RemoteMeta?) {
        guard let active = activeConvoy else { return }
        let nodeGuess = meta?.nodeId ?? MeshPacket.normalizeNodeId(peerUUID?.uuidString ?? "00000000")
        let epId = "\(Self.endpointPrefix)\(nodeGuess)"

        lock.lock()
        if activeLinks.count >= Self.maxCrossOsBridges && activeLinks[epId] == nil {
            lock.unlock()
            channel.inputStream.close()
            channel.outputStream.close()
            return
        }
        let link = L2capLink(
            initialEndpointId: epId,
            channel: channel,
            expectedConvoy: active,
            fallbackName: meta?.riderName ?? "Android",
            onVerified: { [weak self] ep, verifiedNode, name in
                self?.onPeerConnected(ep, verifiedNode, name)
            },
            onPacket: { [weak self] ep, bytes in
                self?.onPacketReceived(ep, bytes)
            },
            onClosed: { [weak self] ep in
                guard let self else { return }
                self.lock.lock()
                let removed = self.activeLinks.removeValue(forKey: ep)
                self.lock.unlock()
                if removed != nil {
                    self.onPeerDisconnected(ep)
                }
            }
        )
        activeLinks[epId] = link
        lock.unlock()

        link.open(localNodeId: localNodeId, localRiderName: localRiderName)
    }
}

extension BleL2capBridge: CBCentralManagerDelegate {
    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        if central.state == .poweredOn && shouldScan {
            beginScanning()
        }
    }

    func centralManager(
        _ central: CBCentralManager,
        didDiscover peripheral: CBPeripheral,
        advertisementData: [String: Any],
        rssi RSSI: NSNumber
    ) {
        lock.lock()
        let alreadySeen = seenMetaByPeripheral[peripheral.identifier] != nil
        discoveredPeripherals[peripheral.identifier] = peripheral
        lock.unlock()

        if !alreadySeen {
            peripheral.delegate = self
            central.connect(peripheral, options: nil)
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
        peripheral.delegate = self
        peripheral.discoverServices([Self.bridgeServiceUUID])
    }
}

extension BleL2capBridge: CBPeripheralDelegate {
    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        guard error == nil,
              let service = peripheral.services?.first(where: { $0.uuid == Self.bridgeServiceUUID }) else {
            centralManager?.cancelPeripheralConnection(peripheral)
            return
        }
        peripheral.discoverCharacteristics([Self.bridgeMetaCharUUID], for: service)
    }

    func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
        guard error == nil,
              let metaChar = service.characteristics?.first(where: { $0.uuid == Self.bridgeMetaCharUUID }) else {
            centralManager?.cancelPeripheralConnection(peripheral)
            return
        }
        peripheral.readValue(for: metaChar)
    }

    func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
        guard error == nil,
              characteristic.uuid == Self.bridgeMetaCharUUID,
              let data = characteristic.value,
              let meta = parseMetadata(data, rssi: -60),
              meta.nodeId != localNodeId else {
            centralManager?.cancelPeripheralConnection(peripheral)
            return
        }

        lock.lock()
        seenMetaByPeripheral[peripheral.identifier] = meta
        let bridgeCount = activeLinks.count
        lock.unlock()
        publishDiscoveredConvoys()

        // Only open BLE L2CAP directly to Android peers ('A') when in an active ride!
        if let active = activeConvoy,
           meta.osCode == "A",
           meta.convoyId.caseInsensitiveCompare(active.convoyId) == .orderedSame,
           meta.pinVerifier == active.pinVerifier,
           meta.psm > 0,
           bridgeCount < Self.maxCrossOsBridges,
           localNodeId < meta.nodeId
        {
            peripheral.openL2CAPChannel(CBL2CAPPSM(meta.psm))
        } else {
            centralManager?.cancelPeripheralConnection(peripheral)
        }
    }

    func peripheral(_ peripheral: CBPeripheral, didOpen channel: CBL2CAPChannel?, error: Error?) {
        guard error == nil, let channel else { return }
        lock.lock()
        let meta = seenMetaByPeripheral[peripheral.identifier]
        lock.unlock()
        attachChannel(channel, peerUUID: peripheral.identifier, meta: meta)
    }
}

extension BleL2capBridge: CBPeripheralManagerDelegate {
    func peripheralManagerDidUpdateState(_ peripheral: CBPeripheralManager) {
        if peripheral.state == .poweredOn && shouldAdvertise {
            setupPeripheralServicesAndPublish()
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didPublishL2CAPChannel PSM: CBL2CAPPSM, error: Error?) {
        guard error == nil else { return }
        publishedPsm = PSM
        if shouldAdvertise {
            peripheral.startAdvertising([CBAdvertisementDataServiceUUIDsKey: [Self.bridgeServiceUUID]])
        }
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didReceiveRead request: CBATTRequest) {
        guard request.characteristic.uuid == Self.bridgeMetaCharUUID else {
            peripheral.respond(to: request, withResult: .attributeNotFound)
            return
        }
        let fullData = buildMetadataData()
        if request.offset >= fullData.count {
            request.value = Data()
        } else {
            request.value = fullData.subdata(in: request.offset..<fullData.count)
        }
        peripheral.respond(to: request, withResult: .success)
    }

    func peripheralManager(_ peripheral: CBPeripheralManager, didOpen channel: CBL2CAPChannel?, error: Error?) {
        guard error == nil, let channel else { return }
        attachChannel(channel, peerUUID: nil, meta: nil)
    }
}
