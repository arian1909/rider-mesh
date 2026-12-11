import Combine
import Foundation
import Network

/// Zero-hosting encrypted MQTT over TLS (port 8883) relay for non-voice telemetry/map/SOS packets.
final class EncryptedMqttRelayTransport {
    private static let publicBrokers = ["broker.emqx.io", "broker.hivemq.com", "test.mosquitto.org"]
    private static let mqttTlsPort: UInt16 = 8883

    @Published private(set) var isRelayConnected: Bool = false

    private let localNodeId: String
    private let onRelayPacketReceived: (Data) -> Void
    private let queue = DispatchQueue(label: "id.touring.konvox.mqttrelay")

    private var connection: NWConnection?
    private var decoder: MqttWireCodec.StreamDecoder?
    private var keepAliveTimer: DispatchSourceTimer?
    private var reconnectWorkItem: DispatchWorkItem?

    private var activeTopic: String = ""
    private var activeKey: Data?
    private var isRunning = false
    private var brokerIdx = 0
    private var backoffSec: TimeInterval = 2.5

    init(localNodeId: String, onRelayPacketReceived: @escaping (Data) -> Void) {
        self.localNodeId = localNodeId
        self.onRelayPacketReceived = onRelayPacketReceived
    }

    func startRelay(convoyId: String, pinVerifier: String) {
        stopRelay()
        queue.async { [weak self] in
            guard let self else { return }
            self.activeKey = RelayCryptoBox.deriveKey(convoyId: convoyId, pinVerifier: pinVerifier)
            self.activeTopic = RelayCryptoBox.deriveTopic(convoyId: convoyId, pinVerifier: pinVerifier)
            self.isRunning = true
            self.brokerIdx = 0
            self.backoffSec = 2.5
            self.connectNextBroker()
        }
    }

    func sendPacketBytes(_ rawMeshBytes: Data) {
        queue.async { [weak self] in
            guard let self, self.isRunning, self.isRelayConnected,
                  let key = self.activeKey, !self.activeTopic.isEmpty else { return }
            if rawMeshBytes.count >= MeshPacket.headerBytes && rawMeshBytes[2] == MeshPacket.typeAudioOpus {
                return // Voice stays 100% offline mesh!
            }
            guard let encrypted = RelayCryptoBox.encrypt(plaintext: rawMeshBytes, key32: key) else { return }
            let frame = MqttWireCodec.encodePublishQos0(topic: self.activeTopic, payload: encrypted)
            self.sendRaw(frame)
        }
    }

    func stopRelay() {
        queue.async { [weak self] in
            guard let self else { return }
            self.isRunning = false
            self.reconnectWorkItem?.cancel()
            self.reconnectWorkItem = nil
            self.keepAliveTimer?.cancel()
            self.keepAliveTimer = nil
            if self.isRelayConnected {
                self.sendRaw(MqttWireCodec.encodeDisconnect())
            }
            self.connection?.cancel()
            self.connection = nil
            DispatchQueue.main.async { self.isRelayConnected = false }
        }
    }

    private func connectNextBroker() {
        guard isRunning else { return }
        let host = Self.publicBrokers[brokerIdx % Self.publicBrokers.count]
        let topic = activeTopic
        guard let key = activeKey else { return }

        decoder = MqttWireCodec.StreamDecoder { [weak self] frame in
            guard let self else { return }
            if frame.packetType == MqttWireCodec.packetConnack {
                if frame.body.count >= 2 && frame.body[1] == 0 {
                    self.backoffSec = 2.5
                    DispatchQueue.main.async { self.isRelayConnected = true }
                    self.sendRaw(MqttWireCodec.encodeSubscribe(packetId: 1, topic: topic))
                    self.startKeepAlive()
                }
            } else if frame.packetType == MqttWireCodec.packetPublish {
                if let pub = MqttWireCodec.parsePublishBody(flags: frame.flags, body: frame.body),
                   pub.topic == topic,
                   let plain = RelayCryptoBox.decrypt(envelope: pub.payload, key32: key) {
                    self.onRelayPacketReceived(plain)
                }
            }
        }

        let conn = NWConnection(
            host: NWEndpoint.Host(host),
            port: NWEndpoint.Port(integerLiteral: Self.mqttTlsPort),
            using: .tls
        )
        connection = conn

        conn.stateUpdateHandler = { [weak self] state in
            guard let self else { return }
            switch state {
            case .ready:
                let clientId = "kvx-ios-\(self.localNodeId)-\(Int.random(in: 1000...9999))"
                self.sendRaw(MqttWireCodec.encodeConnect(clientId: clientId, keepAliveSec: 40))
                self.receiveLoop(on: conn)
            case .failed, .cancelled:
                self.handleDisconnect()
            default:
                break
            }
        }
        conn.start(queue: queue)
    }

    private func receiveLoop(on conn: NWConnection) {
        conn.receive(minimumIncompleteLength: 1, maximumLength: 16384) { [weak self] data, _, isComplete, error in
            guard let self, self.isRunning else { return }
            if let data, !data.isEmpty {
                self.decoder?.feed(data)
            }
            if isComplete || error != nil {
                self.handleDisconnect()
                return
            }
            self.receiveLoop(on: conn)
        }
    }

    private func handleDisconnect() {
        keepAliveTimer?.cancel()
        keepAliveTimer = nil
        connection?.cancel()
        connection = nil
        DispatchQueue.main.async { self.isRelayConnected = false }
        guard isRunning, reconnectWorkItem == nil else { return }

        brokerIdx += 1
        let delay = backoffSec
        backoffSec = min(20.0, backoffSec * 2.0)

        let item = DispatchWorkItem { [weak self] in
            guard let self else { return }
            self.reconnectWorkItem = nil
            self.connectNextBroker()
        }
        reconnectWorkItem = item
        queue.asyncAfter(deadline: .now() + delay, execute: item)
    }

    private func startKeepAlive() {
        keepAliveTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 28, repeating: 28)
        timer.setEventHandler { [weak self] in
            guard let self, self.isRunning, self.isRelayConnected else { return }
            self.sendRaw(MqttWireCodec.encodePingReq())
        }
        timer.resume()
        keepAliveTimer = timer
    }

    private func sendRaw(_ data: Data) {
        connection?.send(content: data, completion: .contentProcessed { _ in })
    }
}
