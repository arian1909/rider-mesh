import AVFoundation
import Combine
import Foundation
import UIKit

final class RiderMeshViewModel: ObservableObject {
    @Published var language: AppLanguage
    @Published var themeMode: AppThemeMode
    @Published var riderName: String
    @Published var bikeLabel: String
    @Published var lastConvoy: ConvoyConfig?

    @Published var isMicPermissionGranted: Bool = false
    @Published var isRideActive: Bool = false
    @Published var activeConvoy: ConvoyConfig?
    @Published var isMicMuted: Bool = false
    @Published var isMicTesting: Bool = false
    @Published var localMicLevel: Float = 0
    @Published var isTransmittingVoice: Bool = false
    @Published var audioGear: ActiveAudioGear = ActiveAudioGear(
        shortBadge: "iPhone",
        deviceName: "",
        isBluetooth: false,
        isWired: false,
        isHeadsetConnected: false
    )
    @Published var peers: [RiderPeer] = []
    @Published var discoveredConvoys: [DiscoveredConvoy] = []
    @Published var voiceAlertsEnabled: Bool
    @Published var twsButtonMuteEnabled: Bool
    @Published var latestQuickAlert: IncomingQuickAlert?
    @Published var recentEvents: [String] = []

    let localNodeId: String
    private let defaults = UserDefaults.standard
    private var audioController: FullDuplexAudioController!
    private var meshRouter: MeshRouter!
    private var multipeerTransport: MultipeerMeshTransport!
    private var bleBridge: BleL2capBridge!

    private var heartbeatTimer: Timer?
    private var sweepTickCount = 0
    private var cancellables = Set<AnyCancellable>()

    var strings: AppStrings {
        StringsCatalog.forLanguage(language)
    }

    init() {
        let savedNode = UserDefaults.standard.string(forKey: "rm_node_id")
        if let savedNode, savedNode.count == 8 {
            self.localNodeId = savedNode
        } else {
            let gen = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").lowercased().prefix(8))
            UserDefaults.standard.set(gen, forKey: "rm_node_id")
            self.localNodeId = gen
        }

        let lang = UserDefaults.standard.string(forKey: "rm_lang").flatMap(AppLanguage.init(rawValue:))
            ?? AppLanguage.defaultFromDevice()
        self.language = lang
        self.themeMode = UserDefaults.standard.string(forKey: "rm_theme").flatMap(AppThemeMode.init(rawValue:))
            ?? .system
        self.riderName = UserDefaults.standard.string(forKey: "rm_name") ?? UIDevice.current.name
        self.bikeLabel = UserDefaults.standard.string(forKey: "rm_bike") ?? ""
        self.voiceAlertsEnabled = UserDefaults.standard.object(forKey: "rm_voice_alerts") as? Bool ?? true
        self.twsButtonMuteEnabled = UserDefaults.standard.object(forKey: "rm_tws_mute") as? Bool ?? true

        if let data = UserDefaults.standard.data(forKey: "rm_last_convoy"),
           let decoded = try? JSONDecoder().decode(ConvoyConfig.self, from: data) {
            self.lastConvoy = decoded
        }

        setupEngines()
        refreshPermissionsAndScan()
    }

    private func setupEngines() {
        audioController = FullDuplexAudioController(initialLanguage: language) { [weak self] seq, opusData in
            self?.meshRouter.originateAudioFrame(seqNum: seq, opusBytes: opusData)
        }
        audioController.setVoiceAlertsEnabled(voiceAlertsEnabled)
        audioController.setTwsButtonMuteEnabled(twsButtonMuteEnabled)
        audioController.setOnTwsMuteToggle { [weak self] in
            self?.toggleMute()
        }

        meshRouter = MeshRouter(
            rawLocalNodeId: localNodeId,
            sendToDirectEndpoints: { [weak self] targets, data in
                guard let self else { return }
                let bleTargets = Set(targets.filter { $0.hasPrefix(BleL2capBridge.endpointPrefix) })
                let mcTargets = Set(targets.filter { !$0.hasPrefix(BleL2capBridge.endpointPrefix) })
                if !mcTargets.isEmpty {
                    self.multipeerTransport.sendBytesToEndpoints(mcTargets, bytes: data)
                }
                if !bleTargets.isEmpty {
                    self.bleBridge.sendBytesToEndpoints(bleTargets, packetBytes: data)
                }
            },
            onRemoteAudioFrame: { [weak self] origin, seq, opus in
                self?.audioController.onIncomingPeerAudio(peerNodeId: origin, seqNum: seq, opusPayload: opus)
            },
            onQuickAlertReceived: { [weak self] _, senderName, alertType in
                guard let self else { return }
                let s = self.strings
                let spoken = alertType.spokenAnnouncement(s)
                DispatchQueue.main.async {
                    self.latestQuickAlert = IncomingQuickAlert(
                        id: OpusCodecEngine.currentTimeMs(),
                        senderName: senderName,
                        alertType: alertType,
                        timestampMs: OpusCodecEngine.currentTimeMs()
                    )
                    self.appendEventLog("\(alertType.emoji) \(senderName) \(spoken)")
                }
                self.audioController.announceRiderCue(s.ttsQuickAlertFrom(senderName, spoken), risingTone: true)
            },
            onPeerJoined: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async {
                    self.appendEventLog("🟢 \(s.ttsJoined(peer.displayName))")
                }
                self.audioController.announceRiderCue(s.ttsJoined(peer.displayName), risingTone: true)
            },
            onPeerOutOfRange: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async {
                    self.appendEventLog("⏳ \(s.ttsOutOfRange(peer.displayName))")
                }
                self.audioController.announceRiderCue(s.ttsOutOfRange(peer.displayName), risingTone: false)
            },
            onPeerRejoined: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async {
                    self.appendEventLog("🟢 \(s.ttsRejoined(peer.displayName))")
                }
                self.audioController.announceRiderCue(s.ttsRejoined(peer.displayName), risingTone: true)
            }
        )

        multipeerTransport = MultipeerMeshTransport(
            localNodeId: localNodeId,
            onPeerConnected: { [weak self] epId, nodeId, name in
                self?.meshRouter.onDirectEndpointConnected(endpointId: epId, peerNodeIdRaw: nodeId, initialDisplayName: name)
                self?.sendImmediateHeartbeat()
            },
            onPeerDisconnected: { [weak self] epId in
                self?.meshRouter.onDirectEndpointDisconnected(endpointId: epId)
            },
            onPacketReceived: { [weak self] epId, data in
                self?.meshRouter.onPacketReceived(fromEndpointId: epId, rawBytes: data)
            }
        )

        bleBridge = BleL2capBridge(
            localNodeId: localNodeId,
            onPeerConnected: { [weak self] epId, nodeId, name in
                self?.meshRouter.onDirectEndpointConnected(endpointId: epId, peerNodeIdRaw: nodeId, initialDisplayName: name)
                self?.sendImmediateHeartbeat()
            },
            onPeerDisconnected: { [weak self] epId in
                self?.meshRouter.onDirectEndpointDisconnected(endpointId: epId)
            },
            onPacketReceived: { [weak self] epId, data in
                self?.meshRouter.onPacketReceived(fromEndpointId: epId, rawBytes: data)
            }
        )

        audioController.$activeGear
            .receive(on: DispatchQueue.main)
            .assign(to: &$audioGear)
        audioController.$localMicLevel
            .receive(on: DispatchQueue.main)
            .assign(to: &$localMicLevel)
        audioController.$isTransmittingVoice
            .receive(on: DispatchQueue.main)
            .assign(to: &$isTransmittingVoice)

        Publishers.CombineLatest(multipeerTransport.$discoveredConvoys, bleBridge.$discoveredConvoys)
            .map { mcList, bleList in
                let merged = Dictionary(grouping: mcList + bleList, by: { $0.convoyId.uppercased() })
                return merged.values.compactMap { group -> DiscoveredConvoy? in
                    guard let first = group.first else { return nil }
                    let names = Array(Set(group.map { $0.sampleRiderName })).joined(separator: ", ")
                    return DiscoveredConvoy(
                        convoyId: first.convoyId,
                        convoyName: first.convoyName,
                        sampleRiderName: String(names.prefix(36)),
                        pinVerifier: first.pinVerifier,
                        requiresPin: first.requiresPin,
                        lastSeenMs: first.lastSeenMs
                    )
                }.sorted { $0.convoyName < $1.convoyName }
            }
            .receive(on: DispatchQueue.main)
            .assign(to: &$discoveredConvoys)
    }

    func refreshPermissionsAndScan() {
        let status = AVAudioSession.sharedInstance().recordPermission
        isMicPermissionGranted = (status == .granted)
        audioController.refreshCurrentAudioGear()
        if !isRideActive {
            multipeerTransport.startPassiveLobbyScan()
            bleBridge.startPassiveLobbyScan()
        }
    }

    func requestMicrophonePermission() {
        AVAudioSession.sharedInstance().requestRecordPermission { [weak self] granted in
            DispatchQueue.main.async {
                self?.isMicPermissionGranted = granted
                if !granted, let url = URL(string: UIApplication.openSettingsURLString) {
                    UIApplication.shared.open(url)
                }
            }
        }
    }

    func setLanguage(_ lang: AppLanguage) {
        language = lang
        defaults.set(lang.rawValue, forKey: "rm_lang")
        audioController.setLanguage(lang)
    }

    func toggleLanguage() {
        setLanguage(language == .indonesian ? .english : .indonesian)
    }

    func setThemeMode(_ mode: AppThemeMode) {
        themeMode = mode
        defaults.set(mode.rawValue, forKey: "rm_theme")
    }

    func cycleThemeMode() {
        setThemeMode(themeMode.next())
    }

    func updateProfile(name: String, bike: String) {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        riderName = cleanName.isEmpty ? "Rider" : cleanName
        bikeLabel = bike.trimmingCharacters(in: .whitespacesAndNewlines)
        defaults.set(riderName, forKey: "rm_name")
        defaults.set(bikeLabel, forKey: "rm_bike")
    }

    func toggleVoiceAlerts(_ enabled: Bool) {
        voiceAlertsEnabled = enabled
        defaults.set(enabled, forKey: "rm_voice_alerts")
        audioController.setVoiceAlertsEnabled(enabled)
    }

    func toggleTwsButtonMute(_ enabled: Bool) {
        twsButtonMuteEnabled = enabled
        defaults.set(enabled, forKey: "rm_tws_mute")
        audioController.setTwsButtonMuteEnabled(enabled)
    }

    func toggleLobbyMicTest() {
        if isMicTesting {
            stopLobbyMicTest()
        } else {
            guard isMicPermissionGranted else {
                requestMicrophonePermission()
                return
            }
            isMicTesting = true
            audioController.startLobbyMicTest()
        }
    }

    func stopLobbyMicTest() {
        isMicTesting = false
        audioController.stopLobbyMicTest()
    }

    func createAndStartConvoy(name: String, pin: String) {
        let alphabet = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        let code = String((0..<4).map { _ in alphabet.randomElement()! })
        let config = ConvoyConfig(
            convoyId: code,
            convoyName: name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? strings.defaultConvoyName : name.trimmingCharacters(in: .whitespacesAndNewlines),
            pinCode: pin.trimmingCharacters(in: .whitespacesAndNewlines)
        )
        startConvoy(config)
    }

    func startConvoy(_ config: ConvoyConfig) {
        stopLobbyMicTest()
        multipeerTransport.stopPassiveLobbyScan()
        bleBridge.stopPassiveLobbyScan()

        lastConvoy = config
        if let encoded = try? JSONEncoder().encode(config) {
            defaults.set(encoded, forKey: "rm_last_convoy")
        }

        meshRouter.clearAll()
        isMicMuted = false
        audioController.setMicMuted(false)
        audioController.startFullDuplexSession()
        multipeerTransport.startConvoyMesh(config: config, riderName: riderName)
        bleBridge.startConvoyBridge(config: config, riderName: riderName)

        activeConvoy = config
        isRideActive = true
        peers = []
        recentEvents = ["🏍️ Mesh '\(config.convoyName)' \(language == .indonesian ? "aktif" : "live")"]

        UIDevice.current.isBatteryMonitoringEnabled = true
        startSweepTimer()
    }

    func stopRide() {
        heartbeatTimer?.invalidate()
        heartbeatTimer = nil
        bleBridge.stopConvoyBridge()
        multipeerTransport.stopConvoyMesh()
        meshRouter.clearAll()
        audioController.stopFullDuplexSession()

        isRideActive = false
        activeConvoy = nil
        peers = []
        isMicMuted = false
        latestQuickAlert = nil
        refreshPermissionsAndScan()
    }

    func toggleMute() {
        isMicMuted.toggle()
        audioController.setMicMuted(isMicMuted)
        audioController.playMuteToggleTone(muted: isMicMuted)
        sendImmediateHeartbeat()
    }

    func sendQuickAlert(_ alert: QuickAlertType) {
        meshRouter.originateQuickAlert(alert)
        audioController.playRisingEarcon()
        appendEventLog("📤 \(alert.emoji) \(alert.buttonLabel(strings))")
    }

    func dismissAlertBanner() {
        latestQuickAlert = nil
    }

    private func startSweepTimer() {
        heartbeatTimer?.invalidate()
        sweepTickCount = 0
        heartbeatTimer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.sweepTickCount += 1
            let snap = self.meshRouter.sweepAndSnapshotPeers()
            DispatchQueue.main.async {
                self.peers = snap
            }
            if self.sweepTickCount % 3 == 0 {
                self.sendImmediateHeartbeat()
            }
        }
    }

    private func sendImmediateHeartbeat() {
        let bat = Int(max(1, UIDevice.current.batteryLevel * 100))
        meshRouter.originateHeartbeat(
            displayName: riderName,
            bikeLabel: bikeLabel,
            batteryPercent: UIDevice.current.batteryLevel < 0 ? 100 : bat,
            isMuted: isMicMuted,
            audioGear: audioGear.shortBadge
        )
    }

    private func appendEventLog(_ msg: String) {
        recentEvents = ([msg] + recentEvents).prefix(8).map { $0 }
    }
}
