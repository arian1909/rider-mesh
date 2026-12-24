import Combine
import Foundation

/// Primary KONVOX E2E-encrypted WebSocket-over-TLS relay transport (`wss://konvox.yankers.my.id/ws/<roomHex>`).
/// Relays non-voice telemetry/routes/SOS and, when triggered by MeshRouter, bundled Opus audio (`0x0E`).
final class KonvoxWssRelayTransport {
    static let defaultRelayHost = "konvox.yankers.my.id"
    private static let audioBundleMaxAgeMs: Int64 = 350
    private static let maxPendingAudioInFlight = 16

    @Published private(set) var isRelayConnected: Bool = false

    private let relayHost: String
    private let onRelayPacketReceived: (Data) -> Void
    private let queue = DispatchQueue(label: "id.touring.konvox.wssrelay")

    private var session: URLSession
    private var wsTask: URLSessionWebSocketTask?
    private var keepAliveTimer: DispatchSourceTimer?
    private var reconnectWorkItem: DispatchWorkItem?

    private var activeRoomHex: String = ""
    private var activeKey: Data?
    private var isRunning = false
    private var backoffSec: TimeInterval = 2.0
    private var audioBundlesInFlight = 0

    init(
        relayHost: String = KonvoxWssRelayTransport.defaultRelayHost,
        onRelayPacketReceived: @escaping (Data) -> Void
    ) {
        self.relayHost = relayHost
        self.onRelayPacketReceived = onRelayPacketReceived
        let cfg = URLSessionConfiguration.default
        cfg.timeoutIntervalForRequest = 15
        cfg.waitsForConnectivity = false
        self.session = URLSession(configuration: cfg)
    }

    func startRelay(convoyId: String, pinVerifier: String) {
        stopRelay()
        queue.async { [weak self] in
            guard let self else { return }
            self.activeKey = RelayCryptoBox.deriveKey(convoyId: convoyId, pinVerifier: pinVerifier)
            self.activeRoomHex = RelayCryptoBox.deriveRoomHex(convoyId: convoyId, pinVerifier: pinVerifier)
            self.isRunning = true
            self.backoffSec = 2.0
            self.connect()
        }
    }

    @discardableResult
    func sendPacketBytes(_ rawMeshBytes: Data) -> Bool {
        guard isRelayConnected else { return false }
        let isRawAudio = rawMeshBytes.count >= MeshPacket.headerBytes && rawMeshBytes[2] == MeshPacket.typeAudioOpus
        if isRawAudio { return false }
        let isAudioBundle = rawMeshBytes.count >= MeshPacket.headerBytes && rawMeshBytes[2] == MeshPacket.typeAudioBundle
        let enqueuedAtMs = OpusCodecEngine.currentTimeMs()

        queue.async { [weak self] in
            guard let self, self.isRunning, let task = self.wsTask, let key = self.activeKey else { return }
            if isAudioBundle {
                if (OpusCodecEngine.currentTimeMs() - enqueuedAtMs) > Self.audioBundleMaxAgeMs {
                    return
                }
                if self.audioBundlesInFlight >= Self.maxPendingAudioInFlight {
                    return
                }
            }
            guard let encrypted = RelayCryptoBox.encrypt(plaintext: rawMeshBytes, key32: key),
                  encrypted.count <= 2048 else { return }
            if isAudioBundle { self.audioBundlesInFlight += 1 }
            task.send(.data(encrypted)) { [weak self] error in
                guard let self else { return }
                self.queue.async {
                    if isAudioBundle && self.audioBundlesInFlight > 0 {
                        self.audioBundlesInFlight -= 1
                    }
                    if error != nil && task === self.wsTask {
                        self.handleDisconnect()
                    }
                }
            }
        }
        return true
    }

    func stopRelay() {
        queue.async { [weak self] in
            guard let self else { return }
            self.isRunning = false
            self.reconnectWorkItem?.cancel()
            self.reconnectWorkItem = nil
            self.keepAliveTimer?.cancel()
            self.keepAliveTimer = nil
            self.audioBundlesInFlight = 0
            self.wsTask?.cancel(with: .normalClosure, reason: nil)
            self.wsTask = nil
            DispatchQueue.main.async { self.isRelayConnected = false }
        }
    }

    private func connect() {
        guard isRunning, activeRoomHex.count == 24,
              let url = URL(string: "wss://\(relayHost)/ws/\(activeRoomHex)") else { return }

        let task = session.webSocketTask(with: url)
        wsTask = task
        audioBundlesInFlight = 0
        task.resume()

        // Mark connected once first ping succeeds (proves HTTP 101 WS upgrade succeeded).
        task.sendPing { [weak self] error in
            guard let self else { return }
            self.queue.async {
                guard self.isRunning, task === self.wsTask else { return }
                if error != nil {
                    self.handleDisconnect()
                    return
                }
                self.backoffSec = 2.0
                DispatchQueue.main.async { self.isRelayConnected = true }
                self.startKeepAlive(for: task)
            }
        }
        receiveLoop(for: task)
    }

    private func receiveLoop(for task: URLSessionWebSocketTask) {
        task.receive { [weak self] result in
            guard let self else { return }
            self.queue.async {
                guard self.isRunning, task === self.wsTask else { return }
                switch result {
                case .success(let message):
                    if !self.isRelayConnected {
                        self.backoffSec = 2.0
                        DispatchQueue.main.async { self.isRelayConnected = true }
                        self.startKeepAlive(for: task)
                    }
                    if case .data(let payload) = message,
                       let key = self.activeKey,
                       let plain = RelayCryptoBox.decrypt(envelope: payload, key32: key) {
                        self.onRelayPacketReceived(plain)
                    }
                    self.receiveLoop(for: task)
                case .failure:
                    self.handleDisconnect()
                }
            }
        }
    }

    private func startKeepAlive(for task: URLSessionWebSocketTask) {
        keepAliveTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(queue: queue)
        timer.schedule(deadline: .now() + 25, repeating: 25)
        timer.setEventHandler { [weak self] in
            guard let self, self.isRunning, task === self.wsTask else { return }
            task.sendPing { [weak self] error in
                if error != nil {
                    self?.queue.async {
                        guard let self, task === self.wsTask else { return }
                        self.handleDisconnect()
                    }
                }
            }
        }
        timer.resume()
        keepAliveTimer = timer
    }

    private func handleDisconnect() {
        keepAliveTimer?.cancel()
        keepAliveTimer = nil
        wsTask?.cancel(with: .goingAway, reason: nil)
        wsTask = nil
        audioBundlesInFlight = 0
        DispatchQueue.main.async { self.isRelayConnected = false }
        guard isRunning, reconnectWorkItem == nil else { return }

        let delay = backoffSec
        backoffSec = min(20.0, backoffSec * 2.0)
        let item = DispatchWorkItem { [weak self] in
            guard let self else { return }
            self.reconnectWorkItem = nil
            self.connect()
        }
        reconnectWorkItem = item
        queue.asyncAfter(deadline: .now() + delay, execute: item)
    }
}
