import AuthenticationServices
import AVFoundation
import Combine
import Foundation
import UIKit

final class RiderMeshViewModel: NSObject, ObservableObject, ASWebAuthenticationPresentationContextProviding {
    @Published var language: AppLanguage
    @Published var themeMode: AppThemeMode
    @Published var riderName: String
    @Published var bikeLabel: String
    @Published var bloodType: String
    @Published var emergencyContact: String
    @Published var lastConvoy: ConvoyConfig?

    // Auth & Cloud Registration
    @Published var isSignedIn: Bool = false
    @Published var hasCompletedRegistration: Bool = false
    @Published var isGuestMode: Bool = false
    @Published var verifiedEmail: String = ""
    @Published var isAuthBusy: Bool = false
    @Published var awaitingOtpEmail: String? = nil
    @Published var googleProviderEnabled: Bool? = nil
    @Published var authErrorMessage: String? = nil
    @Published var authInfoMessage: String? = nil
    private var lastPendingPassword: String = ""

    // Permissions & Audio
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

    // Convoy, Radar, Safety & Relay
    @Published var peers: [RiderPeer] = []
    @Published var discoveredConvoys: [DiscoveredConvoy] = []
    @Published var voiceAlertsEnabled: Bool
    @Published var twsButtonMuteEnabled: Bool
    @Published var crashDetectionEnabled: Bool
    @Published var hybridRelayEnabled: Bool
    @Published var forceVoiceRelay4g: Bool
    @Published var latestQuickAlert: IncomingQuickAlert?
    @Published var isRelayConnected: Bool = false
    @Published var relayStatusLabel: String = "RLY:OFF"
    @Published var localGpsFix: LocalGpsFix? = nil
    @Published var waypoints: [ConvoyWaypoint] = []
    @Published var activeSosAlert: SosAlertEvent? = nil
    @Published var latestStatusBanner: RiderStatusBanner? = nil
    @Published var latestActionNotice: ActionNoticeBanner? = nil
    @Published var crashCountdown = CrashCountdownUiState()
    @Published var tileCacheRevision: Int = 0
    @Published var isCachingArea: Bool = false
    @Published var cacheDone: Int = 0
    @Published var cacheTotal: Int = 0
    @Published var activeNavRoute: ActiveConvoyRoute? = nil
    @Published var isResolvingNavRoute: Bool = false
    @Published var navRouteError: String? = nil
    @Published var recentEvents: [String] = []

    let localNodeId: String
    private let defaults = UserDefaults.standard
    private var audioController: FullDuplexAudioController!
    private var meshRouter: MeshRouter!
    private var multipeerTransport: MultipeerMeshTransport!
    private var bleBridge: BleL2capBridge!
    private var wssRelay: KonvoxWssRelayTransport!
    private var mqttRelay: EncryptedMqttRelayTransport!
    private let voiceBundleLock = NSLock()
    private var pendingRelayVoiceFrames: [Data] = []
    private var pendingRelayVoiceBaseSeq: Int = 0
    private var locationEngine: ConvoyLocationEngine!
    private var hazardEngine: HazardProximityEngine!
    private var crashMonitor: CrashDetectionMonitor!
    private let tileCache = MapTileCacheManager()
    private let routeEngine = ConvoyRouteEngine()
    private var captainRouteRevCounter: UInt32 = 0
    private var activeCaptainRouteSync: MeshPacket.DecodedRouteSync? = nil
    private var lastAppliedCaptainRouteKey: String = ""

    private var webAuthSession: ASWebAuthenticationSession?
    private var pendingPkceVerifier: String?
    private var heartbeatTimer: Timer?
    private var noticeWorkItem: DispatchWorkItem?
    private var lastOutgoingActionKey: String = ""
    private var lastOutgoingActionMs: Int64 = 0
    private var sweepTickCount = 0
    private var cancellables = Set<AnyCancellable>()

    var strings: AppStrings {
        AppStrings.forLanguage(language)
    }

    var medicalSosTag: String {
        var parts: [String] = []
        if !bloodType.trimmingCharacters(in: .whitespaces).isEmpty && bloodType != "-" {
            parts.append("Gol.\(bloodType)")
        }
        if !emergencyContact.trimmingCharacters(in: .whitespaces).isEmpty {
            parts.append(emergencyContact)
        }
        return String(parts.joined(separator: " ").prefix(24))
    }

    override init() {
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
        self.bloodType = UserDefaults.standard.string(forKey: "rm_blood") ?? "-"
        self.emergencyContact = UserDefaults.standard.string(forKey: "rm_emergency") ?? ""
        self.voiceAlertsEnabled = UserDefaults.standard.object(forKey: "rm_voice_alerts") as? Bool ?? true
        self.twsButtonMuteEnabled = UserDefaults.standard.object(forKey: "rm_tws_mute") as? Bool ?? true
        self.crashDetectionEnabled = UserDefaults.standard.object(forKey: "rm_crash_det") as? Bool ?? true
        self.hybridRelayEnabled = UserDefaults.standard.object(forKey: "rm_hybrid_relay") as? Bool ?? true
        self.forceVoiceRelay4g = UserDefaults.standard.object(forKey: "rm_force_voice_4g") as? Bool ?? false
        self.hasCompletedRegistration = UserDefaults.standard.bool(forKey: "rm_has_reg")
        self.isGuestMode = UserDefaults.standard.bool(forKey: "rm_guest_mode")

        if let sessData = UserDefaults.standard.data(forKey: "rm_auth_session"),
           let sess = try? JSONDecoder().decode(AuthSession.self, from: sessData) {
            self.isSignedIn = true
            self.verifiedEmail = sess.email
        }

        if let data = UserDefaults.standard.data(forKey: "rm_last_convoy"),
           let decoded = try? JSONDecoder().decode(ConvoyConfig.self, from: data) {
            self.lastConvoy = decoded
        }

        super.init()
        setupEngines()
        refreshPermissionsAndScan()

        Task {
            let googleOk = await SupabaseAuthClient.isGoogleProviderEnabled()
            await MainActor.run { self.googleProviderEnabled = googleOk }
        }
    }

    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        let windows = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap { $0.windows }
        return windows.first(where: { $0.isKeyWindow }) ?? ASPresentationAnchor()
    }

    private func setupEngines() {
        audioController = FullDuplexAudioController(initialLanguage: language) { [weak self] seq, opusData in
            guard let self else { return }
            self.meshRouter.originateAudioFrame(seqNum: seq, opusBytes: opusData)
            if self.hybridRelayEnabled && self.wssRelay.isRelayConnected && self.meshRouter.shouldSendVoiceViaRelay() {
                var batchToSend: (Int, [Data])? = nil
                self.voiceBundleLock.lock()
                if self.pendingRelayVoiceFrames.isEmpty {
                    self.pendingRelayVoiceBaseSeq = seq
                }
                self.pendingRelayVoiceFrames.append(opusData)
                if self.pendingRelayVoiceFrames.count >= 2 {
                    batchToSend = (self.pendingRelayVoiceBaseSeq, self.pendingRelayVoiceFrames)
                    self.pendingRelayVoiceFrames.removeAll()
                }
                self.voiceBundleLock.unlock()
                if let batch = batchToSend {
                    self.meshRouter.originateBundledAudioFrames(baseSeqNum: batch.0, opusFrames: batch.1)
                }
            } else {
                self.voiceBundleLock.lock()
                self.pendingRelayVoiceFrames.removeAll()
                self.voiceBundleLock.unlock()
            }
        }
        audioController.setVoiceAlertsEnabled(voiceAlertsEnabled)
        audioController.setTwsButtonMuteEnabled(twsButtonMuteEnabled)
        audioController.setOnTwsMuteToggle { [weak self] in
            self?.toggleMute()
        }

        hazardEngine = HazardProximityEngine(localNodeId: localNodeId)

        wssRelay = KonvoxWssRelayTransport { [weak self] rawBytes in
            self?.meshRouter.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: rawBytes)
        }

        mqttRelay = EncryptedMqttRelayTransport(localNodeId: localNodeId) { [weak self] rawBytes in
            guard let self, self.hybridRelayEnabled, !self.wssRelay.isRelayConnected else { return }
            self.meshRouter.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: rawBytes)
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
                self?.audioController.onIncomingPeerAudio(peerNodeId: origin, seqNum: seq, opusPayload: opus, fromRelay: false)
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
                    self.appendEventLog("[ALERT] \(senderName) \(spoken)")
                }
                self.audioController.announceRiderCue(s.ttsQuickAlertFrom(senderName, spoken), risingTone: true)
            },
            onPeerJoined: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async { self.appendEventLog("[JOIN] \(s.ttsJoined(peer.displayName))") }
                self.audioController.announceRiderCue(s.ttsJoined(peer.displayName), risingTone: true)
            },
            onPeerOutOfRange: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async { self.appendEventLog("[WAIT] \(s.ttsOutOfRange(peer.displayName))") }
                self.audioController.announceRiderCue(s.ttsOutOfRange(peer.displayName), risingTone: false)
            },
            onPeerRejoined: { [weak self] peer in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async { self.appendEventLog("[SYNC] \(s.ttsRejoined(peer.displayName))") }
                self.audioController.announceRiderCue(s.ttsRejoined(peer.displayName), risingTone: true)
            },
            sendToInternetRelay: { [weak self] data in
                guard let self, self.hybridRelayEnabled else { return }
                if self.wssRelay.isRelayConnected {
                    self.wssRelay.sendPacketBytes(data)
                } else {
                    let isBundle = data.count >= MeshPacket.headerBytes && data[2] == MeshPacket.typeAudioBundle
                    if !isBundle {
                        self.mqttRelay.sendPacketBytes(data)
                    }
                }
            },
            onWaypointReceived: { [weak self] wp in
                guard let self else { return }
                let active = self.hazardEngine.addOrUpdateWaypoint(wp)
                let s = self.strings
                let label = wp.category.label(s)
                DispatchQueue.main.async {
                    self.waypoints = active
                    self.appendEventLog("[PIN] \(wp.senderName): \(label)")
                    self.showActionNotice(
                        ActionNoticeBanner(
                            id: OpusCodecEngine.currentTimeMs(),
                            title: s.noticePinReceivedTitle(wp.senderName, label),
                            iconKind: wp.category.iconKind,
                            tone: wp.category.isHazard ? .amber : .live
                        )
                    )
                }
                self.audioController.announceRiderCue(s.ttsPinFrom(wp.senderName, label), risingTone: !wp.category.isHazard)
            },
            onSosAlertReceived: { [weak self] sos in
                guard let self else { return }
                let s = self.strings
                DispatchQueue.main.async {
                    if sos.state == .cancelledOk {
                        if self.activeSosAlert?.originNodeId == sos.originNodeId {
                            self.activeSosAlert = nil
                        }
                        self.appendEventLog("[OK] \(sos.senderName): SOS OK")
                    } else {
                        self.activeSosAlert = sos
                        self.appendEventLog("[SOS] \(sos.senderName) (\(sos.preImpactSpeedKmh) km/h)")
                    }
                }
                if sos.state != .cancelledOk {
                    self.audioController.announceRiderCue(s.ttsCrashIncoming(sos.senderName), risingTone: true)
                }
            },
            onRiderStatusReceived: { [weak self] banner in
                guard let self else { return }
                let s = self.strings
                let spoken = banner.status.spokenText(s)
                DispatchQueue.main.async {
                    self.latestStatusBanner = banner
                    self.appendEventLog("[STATUS] \(banner.senderName) \(spoken)")
                }
                self.audioController.announceRiderCue(s.ttsStatusUpdate(banner.senderName, spoken), risingTone: true)
            },
            onRouteSyncReceived: { [weak self] originNodeId, senderName, sync in
                guard let self else { return }
                if self.activeConvoy?.isCreator == true { return }
                let syncKey = "\(originNodeId):\(sync.routeRevision):\(sync.action)"
                if syncKey == self.lastAppliedCaptainRouteKey { return }
                self.lastAppliedCaptainRouteKey = syncKey
                let s = self.strings
                let captainLabel = senderName.trimmingCharacters(in: .whitespaces).isEmpty ? s.roadCaptainBadge : senderName

                if sync.action == MeshPacket.routeActionClear {
                    self.routeEngine.clearRoute()
                    let cue = s.ttsCaptainRouteCleared(captainLabel)
                    DispatchQueue.main.async {
                        self.activeNavRoute = nil
                        self.isResolvingNavRoute = false
                        self.navRouteError = nil
                        self.appendEventLog("[NAV] \(cue)")
                    }
                    self.audioController.announceRiderCue(cue, risingTone: false)
                } else {
                    DispatchQueue.main.async {
                        self.isResolvingNavRoute = true
                        self.navRouteError = nil
                    }
                    let origin = self.localGpsFix
                    let wps = sync.waypoints.map { NavGeoPoint(latitude: $0.lat, longitude: $0.lon) }
                    self.routeEngine.buildRouteFromDestination(
                        destLat: sync.destLat,
                        destLon: sync.destLon,
                        destName: sync.destName,
                        waypoints: wps,
                        sourceUrl: sync.sourceUrl,
                        originLat: origin?.latitude,
                        originLon: origin?.longitude,
                        language: self.language
                    ) { [weak self] built in
                        guard let self else { return }
                        let cue = s.ttsCaptainRouteSet(captainLabel, built.destinationName)
                        DispatchQueue.main.async {
                            self.activeNavRoute = built
                            self.isResolvingNavRoute = false
                            self.navRouteError = nil
                            self.appendEventLog("[NAV] \(cue)")
                            self.showActionNotice(ActionNoticeBanner(
                                id: OpusCodecEngine.currentTimeMs(),
                                title: "\(s.routeByCaptainBadge): \(built.destinationName)",
                                iconKind: .tacticalMap,
                                tone: .live
                            ))
                        }
                        self.audioController.announceRiderCue(cue, risingTone: true)
                    }
                }
            },
            onRemoteAudioFrameEx: { [weak self] origin, seq, opus, fromRelay in
                self?.audioController.onIncomingPeerAudio(peerNodeId: origin, seqNum: seq, opusPayload: opus, fromRelay: fromRelay)
            }
        )

        locationEngine = ConvoyLocationEngine(
            onFixUpdated: { [weak self] fix in
                guard let self else { return }
                self.crashMonitor.onGpsSpeedUpdated(fix.speedKmh)
                let s = self.strings
                let navUpdate = self.routeEngine.evaluateProgress(fix: fix, language: self.language)
                if let navUpdate {
                    DispatchQueue.main.async {
                        self.activeNavRoute = navUpdate.route
                        if let cue = navUpdate.voiceCueToSpeak {
                            self.appendEventLog("[NAV] \(cue)")
                        }
                    }
                    if let cue = navUpdate.voiceCueToSpeak {
                        self.audioController.announceRiderCue(cue, risingTone: true)
                    }
                    if navUpdate.needsReroute {
                        let dest = navUpdate.route.destination
                        self.routeEngine.buildRouteFromDestination(
                            destLat: dest.latitude,
                            destLon: dest.longitude,
                            destName: navUpdate.route.destinationName,
                            waypoints: navUpdate.route.waypoints,
                            sourceUrl: navUpdate.route.sourceUrl,
                            originLat: fix.latitude,
                            originLon: fix.longitude,
                            language: self.language
                        ) { [weak self] refreshed in
                            DispatchQueue.main.async {
                                self?.activeNavRoute = refreshed
                            }
                        }
                    }
                }
                self.hazardEngine.evaluateFix(fix) { wp, dist in
                    let cue = s.ttsHazardNearby(wp.senderName, wp.category.label(s), Int(dist.rounded()))
                    DispatchQueue.main.async { self.appendEventLog("[WARN] \(cue)") }
                    self.audioController.announceRiderCue(cue, risingTone: false)
                }
            },
            onBroadcastDue: { [weak self] fix in
                self?.meshRouter.originateGpsFix(fix)
            }
        )

        crashMonitor = CrashDetectionMonitor(
            onSosTriggered: { [weak self] stateType, peakG, preSpeed in
                guard let self else { return }
                let fix = self.localGpsFix
                let bat = Int(max(1, UIDevice.current.batteryLevel * 100))
                let ev = SosAlertEvent(
                    originNodeId: self.localNodeId,
                    senderName: self.riderName,
                    state: stateType,
                    latitude: fix?.latitude ?? 0,
                    longitude: fix?.longitude ?? 0,
                    peakGForce: peakG,
                    preImpactSpeedKmh: preSpeed,
                    batteryPercent: UIDevice.current.batteryLevel < 0 ? 100 : bat,
                    timestampEpochSec: Int64(Date().timeIntervalSince1970),
                    medicalTag: self.medicalSosTag
                )
                self.meshRouter.originateSosAlert(ev)
                DispatchQueue.main.async {
                    self.appendEventLog("[SOS] \(self.riderName)")
                }
            },
            onCountdownStarted: { [weak self] in
                guard let self else { return }
                self.audioController.announceRiderCue(self.strings.sosCountdownTitle, risingTone: false)
            }
        )
        crashMonitor.isEnabled = crashDetectionEnabled

        multipeerTransport = MultipeerMeshTransport(
            localNodeId: localNodeId,
            onPeerConnected: { [weak self] epId, nodeId, name in
                self?.meshRouter.onDirectEndpointConnected(endpointId: epId, peerNodeIdRaw: nodeId, initialDisplayName: name)
                self?.sendImmediateHeartbeat()
                self?.broadcastCaptainRouteIfNeeded()
                if let fix = self?.localGpsFix { self?.meshRouter.originateGpsFix(fix) }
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
                self?.broadcastCaptainRouteIfNeeded()
                if let fix = self?.localGpsFix { self?.meshRouter.originateGpsFix(fix) }
            },
            onPeerDisconnected: { [weak self] epId in
                self?.meshRouter.onDirectEndpointDisconnected(endpointId: epId)
            },
            onPacketReceived: { [weak self] epId, data in
                self?.meshRouter.onPacketReceived(fromEndpointId: epId, rawBytes: data)
            }
        )

        audioController.$activeGear.receive(on: DispatchQueue.main).assign(to: &$audioGear)
        audioController.$localMicLevel.receive(on: DispatchQueue.main).assign(to: &$localMicLevel)
        audioController.$isTransmittingVoice.receive(on: DispatchQueue.main).assign(to: &$isTransmittingVoice)
        meshRouter.allowRelayAudioWhileLocalAlive = forceVoiceRelay4g
        wssRelay.$isRelayConnected
            .receive(on: DispatchQueue.main)
            .sink { [weak self] wssUp in
                guard let self else { return }
                self.updateRelayStateSnapshot()
                if wssUp {
                    self.sendImmediateHeartbeat()
                    self.broadcastCaptainRouteIfNeeded()
                    if let fix = self.localGpsFix {
                        self.meshRouter.originateGpsFix(fix)
                    }
                }
            }
            .store(in: &cancellables)
        mqttRelay.$isRelayConnected
            .receive(on: DispatchQueue.main)
            .sink { [weak self] connected in
                guard let self else { return }
                self.updateRelayStateSnapshot()
                if connected && !self.wssRelay.isRelayConnected {
                    self.sendImmediateHeartbeat()
                    self.broadcastCaptainRouteIfNeeded()
                    if let fix = self.localGpsFix {
                        self.meshRouter.originateGpsFix(fix)
                    }
                }
            }
            .store(in: &cancellables)
        locationEngine.$latestFix.receive(on: DispatchQueue.main).assign(to: &$localGpsFix)
        crashMonitor.$countdownUi.receive(on: DispatchQueue.main).assign(to: &$crashCountdown)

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

    // MARK: - Auth & Registration
    func startGoogleSsoSignIn() {
        authErrorMessage = nil
        if googleProviderEnabled == true {
            launchGooglePkceSession()
            return
        }
        isAuthBusy = true
        Task {
            let enabled = await SupabaseAuthClient.isGoogleProviderEnabled()
            await MainActor.run {
                self.googleProviderEnabled = enabled
                self.isAuthBusy = false
                if enabled {
                    self.launchGooglePkceSession()
                } else {
                    self.authErrorMessage = self.strings.authGoogleDisabledNote
                }
            }
        }
    }

    private func launchGooglePkceSession() {
        let verifier = SupabaseAuthClient.generateCodeVerifier()
        pendingPkceVerifier = verifier
        let challenge = SupabaseAuthClient.computeS256Challenge(verifier)
        guard let url = SupabaseAuthClient.buildGooglePkceAuthorizeURL(codeChallenge: challenge) else { return }

        let session = ASWebAuthenticationSession(url: url, callbackURLScheme: "konvox") { [weak self] callbackURL, error in
            guard let self else { return }
            if let error {
                DispatchQueue.main.async {
                    self.authErrorMessage = SupabaseAuthClient.sanitizeError(error.localizedDescription)
                }
                return
            }
            if let callbackURL {
                self.handleAuthCallbackURL(callbackURL)
            }
        }
        session.presentationContextProvider = self
        session.prefersEphemeralWebBrowserSession = false
        webAuthSession = session
        session.start()
    }

    func handleAuthCallbackURL(_ url: URL) {
        guard url.scheme == "konvox" else { return }
        if let oauthErr = SupabaseAuthClient.extractOAuthError(from: url) {
            pendingPkceVerifier = nil
            DispatchQueue.main.async {
                self.authErrorMessage = oauthErr
                self.isAuthBusy = false
            }
            return
        }
        guard let code = SupabaseAuthClient.extractAuthCode(from: url),
              let verifier = pendingPkceVerifier else { return }
        pendingPkceVerifier = nil
        isAuthBusy = true
        authErrorMessage = nil
        authInfoMessage = nil
        Task {
            let res = await SupabaseAuthClient.exchangePkceCode(authCode: code, codeVerifier: verifier)
            await processAuthResult(res)
        }
    }

    func clearAuthFeedback() {
        authErrorMessage = nil
        authInfoMessage = nil
    }

    func signInWithEmail(email: String, password: String) {
        isAuthBusy = true
        authErrorMessage = nil
        authInfoMessage = nil
        Task {
            let res = await SupabaseAuthClient.signInWithEmailPassword(email: email, password: password)
            await processAuthResult(res)
        }
    }

    func signUpWithEmail(email: String, password: String) {
        isAuthBusy = true
        authErrorMessage = nil
        authInfoMessage = nil
        lastPendingPassword = password
        Task {
            let res = await SupabaseAuthClient.signUpWithEmailPassword(email: email, password: password)
            await processAuthResult(res)
        }
    }

    func verifyOtp(email: String, code: String) {
        isAuthBusy = true
        authErrorMessage = nil
        authInfoMessage = nil
        Task {
            let res = await SupabaseAuthClient.verifyEmailOtp(email: email, token: code)
            await processAuthResult(res)
        }
    }

    func retrySignInAfterOtp(email: String) {
        guard !lastPendingPassword.isEmpty else {
            awaitingOtpEmail = nil
            clearAuthFeedback()
            return
        }
        signInWithEmail(email: email, password: lastPendingPassword)
    }

    func resendSignupEmail(email: String) {
        isAuthBusy = true
        authErrorMessage = nil
        authInfoMessage = nil
        let note = strings.authEmailResentNote
        Task {
            let res = await SupabaseAuthClient.resendSignupConfirmation(email: email)
            await MainActor.run {
                switch res {
                case .success:
                    self.authInfoMessage = note
                case .failure(let msg):
                    self.authErrorMessage = msg
                case .needsOtpConfirmation:
                    break
                }
                self.isAuthBusy = false
            }
        }
    }

    func cancelOtpFlow() {
        lastPendingPassword = ""
        awaitingOtpEmail = nil
        clearAuthFeedback()
    }

    func continueAsOfflineGuest() {
        isGuestMode = true
        defaults.set(true, forKey: "rm_guest_mode")
        authErrorMessage = nil
    }

    func saveRegistrationForm(name: String, bike: String, bloodType: String, emergencyContact: String) {
        let cleanName = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let finalName = cleanName.isEmpty ? "Rider" : cleanName
        let cleanBike = bike.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanBlood = bloodType.trimmingCharacters(in: .whitespacesAndNewlines)
        let finalBlood = cleanBlood.isEmpty ? "-" : cleanBlood
        let cleanEmergency = emergencyContact.trimmingCharacters(in: .whitespacesAndNewlines)

        riderName = finalName
        bikeLabel = cleanBike
        self.bloodType = finalBlood
        self.emergencyContact = cleanEmergency
        hasCompletedRegistration = true

        defaults.set(finalName, forKey: "rm_name")
        defaults.set(cleanBike, forKey: "rm_bike")
        defaults.set(finalBlood, forKey: "rm_blood")
        defaults.set(cleanEmergency, forKey: "rm_emergency")
        defaults.set(true, forKey: "rm_has_reg")

        if let sessData = defaults.data(forKey: "rm_auth_session"),
           let sess = try? JSONDecoder().decode(AuthSession.self, from: sessData) {
            isAuthBusy = true
            let profile = RiderRegistrationProfile(
                userId: sess.userId,
                email: sess.email,
                displayName: finalName,
                bikeModel: cleanBike,
                bloodType: finalBlood,
                emergencyContact: cleanEmergency,
                authProvider: sess.authProvider
            )
            Task {
                _ = await SupabaseAuthClient.upsertRiderProfile(profile, accessToken: sess.accessToken)
                await MainActor.run { self.isAuthBusy = false }
            }
        }
    }

    func openEditRegistration() {
        hasCompletedRegistration = false
    }

    func signOutAccount() {
        if isRideActive { stopRide() }
        defaults.removeObject(forKey: "rm_auth_session")
        defaults.set(false, forKey: "rm_has_reg")
        defaults.set(false, forKey: "rm_guest_mode")
        isSignedIn = false
        hasCompletedRegistration = false
        isGuestMode = false
        verifiedEmail = ""
        awaitingOtpEmail = nil
    }

    private func processAuthResult(_ res: AuthActionResult<AuthSession>) async {
        switch res {
        case .success(let sess):
            if let encoded = try? JSONEncoder().encode(sess) {
                defaults.set(encoded, forKey: "rm_auth_session")
            }
            let cloud = await SupabaseAuthClient.fetchRiderProfile(userId: sess.userId, accessToken: sess.accessToken)
            await MainActor.run {
                if let cloud, !cloud.displayName.isEmpty {
                    self.riderName = cloud.displayName
                    self.bikeLabel = cloud.bikeModel
                    self.bloodType = cloud.bloodType
                    self.emergencyContact = cloud.emergencyContact
                    self.hasCompletedRegistration = true
                    self.defaults.set(cloud.displayName, forKey: "rm_name")
                    self.defaults.set(cloud.bikeModel, forKey: "rm_bike")
                    self.defaults.set(cloud.bloodType, forKey: "rm_blood")
                    self.defaults.set(cloud.emergencyContact, forKey: "rm_emergency")
                    self.defaults.set(true, forKey: "rm_has_reg")
                } else {
                    let prefix = String(sess.email.split(separator: "@").first ?? "")
                    if !prefix.isEmpty { self.riderName = String(prefix.prefix(16)) }
                    self.hasCompletedRegistration = false
                }
                self.verifiedEmail = sess.email
                self.awaitingOtpEmail = nil
                self.lastPendingPassword = ""
                self.authErrorMessage = nil
                self.authInfoMessage = nil
                self.isGuestMode = false
                self.defaults.set(false, forKey: "rm_guest_mode")
                self.isSignedIn = true
                self.isAuthBusy = false
            }

        case .needsOtpConfirmation(let email):
            await MainActor.run {
                self.awaitingOtpEmail = email
                self.isAuthBusy = false
            }

        case .failure(let msg):
            await MainActor.run {
                self.authErrorMessage = msg
                self.isAuthBusy = false
            }
        }
    }

    // MARK: - Permissions & Preferences
    func refreshPermissionsAndScan() {
        let status = AVAudioSession.sharedInstance().recordPermission
        isMicPermissionGranted = (status == .granted)
        audioController.refreshCurrentAudioGear()
        if !isRideActive {
            multipeerTransport.startPassiveLobbyScan()
            bleBridge.startPassiveLobbyScan()
        }
    }

    func refreshPassiveLobbyDiscovery() {
        guard !isRideActive else { return }
        multipeerTransport.refreshPassiveLobbyScan()
        bleBridge.refreshPassiveLobbyScan()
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
        locationEngine.requestPermissionIfNeeded()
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
        saveRegistrationForm(name: name, bike: bike, bloodType: bloodType, emergencyContact: emergencyContact)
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

    func toggleCrashDetection(_ enabled: Bool) {
        crashDetectionEnabled = enabled
        defaults.set(enabled, forKey: "rm_crash_det")
        crashMonitor.isEnabled = enabled
    }

    func setHybridRelayEnabled(_ enabled: Bool) {
        hybridRelayEnabled = enabled
        defaults.set(enabled, forKey: "rm_hybrid_relay")
        voiceBundleLock.lock()
        pendingRelayVoiceFrames.removeAll()
        voiceBundleLock.unlock()
        if isRideActive, let convoy = activeConvoy {
            if enabled {
                wssRelay.startRelay(convoyId: convoy.convoyId, pinVerifier: convoy.pinVerifier)
                mqttRelay.startRelay(convoyId: convoy.convoyId, pinVerifier: convoy.pinVerifier)
            } else {
                wssRelay.stopRelay()
                mqttRelay.stopRelay()
            }
        }
        updateRelayStateSnapshot()
        if isRideActive {
            appendEventLog(enabled ? "[MODE] Hybrid Data ON" : "[MODE] Full Offline Mesh")
        }
    }

    func setForceVoiceRelay4g(_ enabled: Bool) {
        forceVoiceRelay4g = enabled
        defaults.set(enabled, forKey: "rm_force_voice_4g")
        meshRouter.allowRelayAudioWhileLocalAlive = enabled
        voiceBundleLock.lock()
        pendingRelayVoiceFrames.removeAll()
        voiceBundleLock.unlock()
    }

    private func updateRelayStateSnapshot() {
        if !hybridRelayEnabled {
            isRelayConnected = false
            relayStatusLabel = "RLY:OFF"
        } else if wssRelay.isRelayConnected {
            isRelayConnected = true
            relayStatusLabel = "RLY:STB"
        } else if mqttRelay.isRelayConnected {
            isRelayConnected = true
            relayStatusLabel = "RLY:MQTT"
        } else {
            isRelayConnected = false
            relayStatusLabel = "RLY:OFF"
        }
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

    // MARK: - Map Tiles
    func tileImage(zoom: Int, x: Int, y: Int, isDark: Bool) -> UIImage? {
        tileCache.getTileOrFetch(zoom: zoom, x: x, y: y, isDark: isDark) { [weak self] in
            self?.tileCacheRevision += 1
        }
    }

    func prefetchMapArea(lat: Double, lon: Double, isDark: Bool) {
        guard !isCachingArea else { return }
        isCachingArea = true
        tileCache.prefetchAreaAround(
            latitude: lat,
            longitude: lon,
            isDark: isDark,
            onProgress: { [weak self] d, t in
                self?.cacheDone = d
                self?.cacheTotal = t
            },
            onFinished: { [weak self] in
                self?.isCachingArea = false
                self?.tileCacheRevision += 1
            }
        )
    }

    // MARK: - Convoy Lifecycle & Hybrid Actions
    func createAndStartConvoy(name: String, pin: String) {
        let alphabet = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
        let code = String((0..<4).map { _ in alphabet.randomElement()! })
        let config = ConvoyConfig(
            convoyId: code,
            convoyName: name.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? strings.defaultConvoyName : name.trimmingCharacters(in: .whitespacesAndNewlines),
            pinCode: pin.trimmingCharacters(in: .whitespacesAndNewlines),
            isCreator: true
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
        hazardEngine.clear()
        lastAppliedCaptainRouteKey = ""
        if !config.isCreator {
            routeEngine.clearRoute()
            activeCaptainRouteSync = nil
            activeNavRoute = nil
        }
        navRouteError = nil
        isMicMuted = false
        audioController.setMicMuted(false)
        audioController.startFullDuplexSession()
        multipeerTransport.startConvoyMesh(config: config, riderName: riderName)
        bleBridge.startConvoyBridge(config: config, riderName: riderName)
        if hybridRelayEnabled {
            wssRelay.startRelay(convoyId: config.convoyId, pinVerifier: config.pinVerifier)
            mqttRelay.startRelay(convoyId: config.convoyId, pinVerifier: config.pinVerifier)
        } else {
            wssRelay.stopRelay()
            mqttRelay.stopRelay()
        }
        locationEngine.start()
        crashMonitor.start()

        activeConvoy = config
        isRideActive = true
        peers = []
        waypoints = []
        activeSosAlert = nil
        latestStatusBanner = nil
        recentEvents = ["[LIVE] KONVOX '\(config.convoyName)'"]

        if config.isCreator {
            broadcastCaptainRouteIfNeeded()
        }
        UIDevice.current.isBatteryMonitoringEnabled = true
        startSweepTimer()
    }

    func stopRide() {
        heartbeatTimer?.invalidate()
        heartbeatTimer = nil
        crashMonitor.stop()
        locationEngine.stop()
        wssRelay.stopRelay()
        mqttRelay.stopRelay()
        voiceBundleLock.lock()
        pendingRelayVoiceFrames.removeAll()
        voiceBundleLock.unlock()
        bleBridge.stopConvoyBridge()
        multipeerTransport.stopConvoyMesh()
        meshRouter.clearAll()
        hazardEngine.clear()
        audioController.stopFullDuplexSession()

        isRideActive = false
        activeConvoy = nil
        peers = []
        waypoints = []
        activeSosAlert = nil
        latestStatusBanner = nil
        isMicMuted = false
        latestQuickAlert = nil
        latestActionNotice = nil
        refreshPermissionsAndScan()
    }

    func toggleMute() {
        isMicMuted.toggle()
        audioController.setMicMuted(isMicMuted)
        audioController.playMuteToggleTone(muted: isMicMuted)
        sendImmediateHeartbeat()
    }

    private func isDuplicateTap(_ actionKey: String) -> Bool {
        let now = OpusCodecEngine.currentTimeMs()
        if actionKey == lastOutgoingActionKey && (now - lastOutgoingActionMs) < 1_500 {
            return true
        }
        lastOutgoingActionKey = actionKey
        lastOutgoingActionMs = now
        return false
    }

    func sendQuickAlert(_ alert: QuickAlertType) {
        if isDuplicateTap("alert:\(alert.rawValue)") { return }
        meshRouter.originateQuickAlert(alert)
        let label = alert.buttonLabel(strings)
        showActionNotice(
            ActionNoticeBanner(
                id: OpusCodecEngine.currentTimeMs(),
                title: strings.noticeSentTitle(label),
                subtitle: "",
                iconKind: alert.iconKind,
                tone: alert == .hazardAhead ? .danger : .amber
            )
        )
        audioController.announceRiderCue(strings.ttsOutgoingConfirm(label), risingTone: alert != .hazardAhead)
        appendEventLog("[ALERT] \(label)")
    }

    func dropWaypoint(_ category: WaypointCategory) {
        dropWaypointInternal(category, speakConfirmation: true)
    }

    private func dropWaypointInternal(_ category: WaypointCategory, speakConfirmation: Bool) {
        guard let fix = localGpsFix else {
            appendEventLog("[GPS] \(strings.mapWaitingGpsFix)")
            showActionNotice(
                ActionNoticeBanner(
                    id: OpusCodecEngine.currentTimeMs(),
                    title: strings.mapWaitingGpsFix,
                    subtitle: strings.noticeGpsPendingSub,
                    iconKind: category.iconKind,
                    tone: .amber
                )
            )
            if speakConfirmation {
                audioController.announceRiderCue(strings.mapWaitingGpsFix, risingTone: false)
            }
            return
        }
        let wp = ConvoyWaypoint(
            waypointId: Int.random(in: 1...Int(Int32.max)),
            originNodeId: localNodeId,
            senderName: riderName,
            category: category,
            latitude: fix.latitude,
            longitude: fix.longitude,
            headingDeg: fix.headingDeg,
            ttlMinutes: category == .regroupPoint ? 180 : 45,
            createdAtEpochSec: Int64(Date().timeIntervalSince1970),
            label: ""
        )
        waypoints = hazardEngine.addOrUpdateWaypoint(wp)
        meshRouter.originateWaypoint(wp)
        let label = category.label(strings)
        if speakConfirmation {
            showActionNotice(
                ActionNoticeBanner(
                    id: OpusCodecEngine.currentTimeMs(),
                    title: strings.noticePinAddedTitle(label),
                    iconKind: category.iconKind,
                    tone: category.isHazard ? .amber : .live
                )
            )
            audioController.announceRiderCue(strings.ttsPinDropped(label), risingTone: !category.isHazard)
        }
        appendEventLog("[PIN] \(label)")
    }

    func sendRiderStatus(_ status: RiderStatusType) {
        if isDuplicateTap("status:\(status.rawValue)") { return }
        meshRouter.originateRiderStatus(
            status,
            senderName: riderName,
            latitude: localGpsFix?.latitude,
            longitude: localGpsFix?.longitude
        )
        let label = status.buttonLabel(strings)
        showActionNotice(
            ActionNoticeBanner(
                id: OpusCodecEngine.currentTimeMs(),
                title: strings.noticeSentTitle(label),
                iconKind: status.iconKind,
                tone: status == .rideToRegroup ? .live : .info
            )
        )
        audioController.announceRiderCue(strings.ttsOutgoingConfirm(label), risingTone: true)
        appendEventLog("[STATUS] \(label)")
    }

    func dismissActionNotice() { latestActionNotice = nil }

    private func showActionNotice(_ notice: ActionNoticeBanner) {
        noticeWorkItem?.cancel()
        latestActionNotice = notice
        let work = DispatchWorkItem { [weak self] in
            if self?.latestActionNotice?.id == notice.id {
                self?.latestActionNotice = nil
            }
        }
        noticeWorkItem = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 4.0, execute: work)
    }

    func cancelCrashCountdown() {
        let wasSent = crashMonitor.cancelCountdown()
        if wasSent {
            let bat = Int(max(1, UIDevice.current.batteryLevel * 100))
            meshRouter.originateSosAlert(
                SosAlertEvent(
                    originNodeId: localNodeId,
                    senderName: riderName,
                    state: .cancelledOk,
                    latitude: localGpsFix?.latitude ?? 0,
                    longitude: localGpsFix?.longitude ?? 0,
                    peakGForce: 0,
                    preImpactSpeedKmh: 0,
                    batteryPercent: UIDevice.current.batteryLevel < 0 ? 100 : bat,
                    timestampEpochSec: Int64(Date().timeIntervalSince1970),
                    medicalTag: ""
                )
            )
        }
    }

    func triggerManualSos() {
        crashMonitor.triggerManualSos()
    }

    func dismissAlertBanner() { latestQuickAlert = nil }
    func dismissSosBanner() { activeSosAlert = nil }
    func dismissStatusBanner() { latestStatusBanner = nil }

    func searchNavigationPlaces(query: String, completion: @escaping ([PlaceSearchResult]) -> Void) {
        let origin = localGpsFix.map { NavGeoPoint(latitude: $0.latitude, longitude: $0.longitude) }
        routeEngine.searchPlaces(query: query, origin: origin) { results in
            DispatchQueue.main.async {
                completion(results)
            }
        }
    }

    func loadNavigationFromDestination(destLat: Double, destLon: Double, destName: String) {
        if let convoy = activeConvoy, !convoy.isCreator {
            navRouteError = strings.routeCaptainOnlyHint
            return
        }
        isResolvingNavRoute = true
        navRouteError = nil
        let origin = localGpsFix
        let lang = language
        routeEngine.buildRouteFromDestination(
            destLat: destLat,
            destLon: destLon,
            destName: destName,
            waypoints: [],
            sourceUrl: "",
            originLat: origin?.latitude,
            originLon: origin?.longitude,
            language: lang
        ) { [weak self] route in
            DispatchQueue.main.async {
                guard let self else { return }
                let rev = max(UInt32(Date().timeIntervalSince1970), self.captainRouteRevCounter &+ 1)
                self.captainRouteRevCounter = rev
                self.activeCaptainRouteSync = MeshPacket.DecodedRouteSync(
                    action: MeshPacket.routeActionSet,
                    routeRevision: rev,
                    destLat: route.destination.latitude,
                    destLon: route.destination.longitude,
                    destName: route.destinationName,
                    waypoints: [],
                    sourceUrl: ""
                )
                self.activeNavRoute = route
                self.isResolvingNavRoute = false
                self.navRouteError = nil
                self.broadcastCaptainRouteIfNeeded()
                self.appendEventLog("[NAV] Route -> \(route.destinationName)")
            }
        }
    }

    func loadNavigationFromMapsLink(_ rawInput: String) {
        if let convoy = activeConvoy, !convoy.isCreator {
            navRouteError = strings.routeCaptainOnlyHint
            return
        }
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        isResolvingNavRoute = true
        navRouteError = nil
        let origin = localGpsFix
        let lang = language
        routeEngine.resolveAndBuildRoute(
            rawInput: trimmed,
            originLat: origin?.latitude,
            originLon: origin?.longitude,
            language: lang
        ) { [weak self] result in
            DispatchQueue.main.async {
                guard let self else { return }
                self.isResolvingNavRoute = false
                switch result {
                case .success(let route):
                    let rev = max(UInt32(Date().timeIntervalSince1970), self.captainRouteRevCounter &+ 1)
                    self.captainRouteRevCounter = rev
                    self.activeCaptainRouteSync = MeshPacket.DecodedRouteSync(
                        action: MeshPacket.routeActionSet,
                        routeRevision: rev,
                        destLat: route.destination.latitude,
                        destLon: route.destination.longitude,
                        destName: route.destinationName,
                        waypoints: route.waypoints.map { MeshPacket.RouteWaypointCoord(lat: $0.latitude, lon: $0.longitude) },
                        sourceUrl: route.sourceUrl
                    )
                    self.activeNavRoute = route
                    self.navRouteError = nil
                    self.broadcastCaptainRouteIfNeeded()
                    self.appendEventLog("[NAV] Route -> \(route.destinationName)")
                case .failure:
                    self.navRouteError = self.strings.routeParseError
                }
            }
        }
    }

    func clearNavigationRoute() {
        if let convoy = activeConvoy, !convoy.isCreator { return }
        routeEngine.clearRoute()
        let rev = max(UInt32(Date().timeIntervalSince1970), captainRouteRevCounter &+ 1)
        captainRouteRevCounter = rev
        if activeConvoy?.isCreator == true {
            activeCaptainRouteSync = MeshPacket.DecodedRouteSync(
                action: MeshPacket.routeActionClear,
                routeRevision: rev,
                destLat: 0,
                destLon: 0,
                destName: "",
                waypoints: [],
                sourceUrl: ""
            )
            broadcastCaptainRouteIfNeeded()
        } else {
            activeCaptainRouteSync = nil
        }
        activeNavRoute = nil
        isResolvingNavRoute = false
        navRouteError = nil
    }

    private func broadcastCaptainRouteIfNeeded() {
        guard activeConvoy?.isCreator == true, let sync = activeCaptainRouteSync else { return }
        meshRouter.originateRouteSync(sync)
    }

    private func startSweepTimer() {
        heartbeatTimer?.invalidate()
        sweepTickCount = 0
        heartbeatTimer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            guard let self else { return }
            self.sweepTickCount += 1
            let snap = self.meshRouter.sweepAndSnapshotPeers()
            let activeWps = self.hazardEngine.snapshotActive()
            DispatchQueue.main.async {
                self.peers = snap
                self.waypoints = activeWps
            }
            if self.sweepTickCount % 3 == 0 {
                self.sendImmediateHeartbeat()
            }
            if self.sweepTickCount % 8 == 0, let fix = self.localGpsFix {
                self.meshRouter.originateGpsFix(fix)
            }
            if self.sweepTickCount % 12 == 0 {
                self.broadcastCaptainRouteIfNeeded()
            }
        }
    }

    private func sendImmediateHeartbeat() {
        let bat = Int(max(1, UIDevice.current.batteryLevel * 100))
        let isCaptain = activeConvoy?.isCreator == true
        meshRouter.originateHeartbeat(
            displayName: riderName,
            bikeLabel: bikeLabel,
            batteryPercent: UIDevice.current.batteryLevel < 0 ? 100 : bat,
            isMuted: isMicMuted,
            audioGear: audioGear.shortBadge,
            isRoadCaptain: isCaptain
        )
    }

    private func appendEventLog(_ msg: String) {
        recentEvents = ([msg] + recentEvents).prefix(8).map { $0 }
    }
}
