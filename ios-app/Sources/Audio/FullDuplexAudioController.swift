import AVFoundation
import Foundation
import MediaPlayer

struct ActiveAudioGear: Equatable {
    let shortBadge: String
    let deviceName: String
    let isBluetooth: Bool
    let isWired: Bool
    let isHeadsetConnected: Bool
}

/// Full-duplex iOS Audio Engine using AVAudioSession (.playAndRecord + .voiceChat for hardware AEC)
/// paired with MotorcycleDspProcessor, OpusCodecEngine, Earcon tones, and AVSpeechSynthesizer cues.
final class FullDuplexAudioController: ObservableObject {
    @Published private(set) var activeGear: ActiveAudioGear = ActiveAudioGear(
        shortBadge: "iPhone",
        deviceName: "",
        isBluetooth: false,
        isWired: false,
        isHeadsetConnected: false
    )
    @Published private(set) var localMicLevel: Float = 0
    @Published private(set) var isTransmittingVoice: Bool = false

    let dspProcessor = MotorcycleDspProcessor()
    let opusEngine = OpusCodecEngine(minStartBufferFrames: 2)

    private let onEncodedVoiceFrame: (Int, Data) -> Void
    private var engine: AVAudioEngine?
    private var playerNode: AVAudioPlayerNode?
    private var inputConverter: AVAudioConverter?
    private let pcm16kFormat = AVAudioFormat(
        commonFormat: .pcmFormatInt16,
        sampleRate: Double(MotorcycleDspProcessor.sampleRate),
        channels: 1,
        interleaved: true
    )!

    private let speechSynth = AVSpeechSynthesizer()
    private var currentLanguage: AppLanguage = .defaultFromDevice()
    private var outgoingSeq = 0
    private var isMutedFlag = false
    private var isVoiceAlertsFlag = true
    private var isTwsButtonMuteFlag = true
    private var isPausedForCall = false
    private var isLobbyMicTesting = false
    private var isRideSessionRunning = false

    private let playoutQueue = DispatchQueue(label: "id.touring.ridermesh.ios.playout", qos: .userInteractive)
    private var playoutTimer: DispatchSourceTimer?
    private var earconQueue: [[Int16]] = []
    private let earconLock = NSLock()
    private var onTwsButtonMuteCallback: (() -> Void)?

    init(
        initialLanguage: AppLanguage = .defaultFromDevice(),
        onEncodedVoiceFrame: @escaping (Int, Data) -> Void
    ) {
        self.currentLanguage = initialLanguage
        self.onEncodedVoiceFrame = onEncodedVoiceFrame
        refreshCurrentAudioGear()
        observeAudioRouteChanges()
    }

    func setLanguage(_ language: AppLanguage) {
        currentLanguage = language
    }

    func setMicMuted(_ muted: Bool) {
        isMutedFlag = muted
    }

    func setVoiceAlertsEnabled(_ enabled: Bool) {
        isVoiceAlertsFlag = enabled
    }

    func setTwsButtonMuteEnabled(_ enabled: Bool) {
        isTwsButtonMuteFlag = enabled
    }

    func setOnTwsMuteToggle(_ callback: @escaping () -> Void) {
        onTwsButtonMuteCallback = callback
    }

    func refreshCurrentAudioGear() {
        let route = AVAudioSession.sharedInstance().currentRoute
        let outPort = route.outputs.first

        let gear: ActiveAudioGear
        if let port = outPort {
            switch port.portType {
            case .bluetoothHFP, .bluetoothA2DP, .bluetoothLE:
                gear = ActiveAudioGear(
                    shortBadge: "AirPods/BT",
                    deviceName: port.portName,
                    isBluetooth: true,
                    isWired: false,
                    isHeadsetConnected: true
                )
            case .headphones, .headsetMic, .usbAudio:
                gear = ActiveAudioGear(
                    shortBadge: "Wired",
                    deviceName: port.portName,
                    isBluetooth: false,
                    isWired: true,
                    isHeadsetConnected: true
                )
            default:
                gear = ActiveAudioGear(
                    shortBadge: "iPhone",
                    deviceName: "",
                    isBluetooth: false,
                    isWired: false,
                    isHeadsetConnected: false
                )
            }
        } else {
            gear = ActiveAudioGear(
                shortBadge: "iPhone",
                deviceName: "",
                isBluetooth: false,
                isWired: false,
                isHeadsetConnected: false
            )
        }
        DispatchQueue.main.async {
            self.activeGear = gear
        }
    }

    func startLobbyMicTest() {
        guard !isRideSessionRunning, !isLobbyMicTesting else { return }
        isLobbyMicTesting = true
        configureAndStartEngine(transmitToMesh: false)
    }

    func stopLobbyMicTest() {
        guard isLobbyMicTesting else { return }
        isLobbyMicTesting = false
        if !isRideSessionRunning {
            stopEngineInternal()
        }
    }

    func startFullDuplexSession() {
        isLobbyMicTesting = false
        guard !isRideSessionRunning else { return }
        isRideSessionRunning = true
        opusEngine.clear()
        configureAndStartEngine(transmitToMesh: true)
        setupRemoteMediaButtonCommand()
        playRisingEarcon()
    }

    func stopFullDuplexSession() {
        isRideSessionRunning = false
        isLobbyMicTesting = false
        teardownRemoteMediaButtonCommand()
        stopEngineInternal()
        opusEngine.clear()
    }

    func onIncomingPeerAudio(peerNodeId: String, seqNum: Int, opusPayload: Data, fromRelay: Bool = false) {
        opusEngine.pushIncomingFrame(peerNodeId: peerNodeId, seqNum: seqNum, opusPayload: opusPayload, fromRelay: fromRelay)
    }

    func playMuteToggleTone(muted: Bool) {
        if muted {
            enqueueToneSequence([520, 360], durationMsEach: 70)
        } else {
            enqueueToneSequence([400, 640], durationMsEach: 70)
        }
    }

    func playRisingEarcon() {
        enqueueToneSequence([523, 659, 784], durationMsEach: 55)
    }

    func playDescendingEarcon() {
        enqueueToneSequence([659, 440], durationMsEach: 80)
    }

    func announceRiderCue(_ text: String, risingTone: Bool = true) {
        if risingTone { playRisingEarcon() } else { playDescendingEarcon() }
        guard isVoiceAlertsFlag, !isPausedForCall else { return }
        let utterance = AVSpeechUtterance(string: text)
        let preferredPrefix = currentLanguage == .indonesian ? "id" : "en"
        let matchingVoices = AVSpeechSynthesisVoice.speechVoices().filter {
            $0.language.lowercased().hasPrefix(preferredPrefix)
        }
        let bestVoice = matchingVoices.sorted { lhs, rhs in
            if lhs.quality.rawValue != rhs.quality.rawValue {
                return lhs.quality.rawValue > rhs.quality.rawValue
            }
            return lhs.language.lowercased() == (preferredPrefix == "id" ? "id-id" : "en-us")
        }.first
        let voice = bestVoice
            ?? AVSpeechSynthesisVoice(language: currentLanguage == .indonesian ? "id-ID" : "en-US")
            ?? AVSpeechSynthesisVoice(language: "en-US")
        utterance.voice = voice
        utterance.rate = 0.49
        utterance.pitchMultiplier = 0.98
        utterance.volume = 0.96
        DispatchQueue.main.async {
            self.speechSynth.usesApplicationAudioSession = true
            self.speechSynth.speak(utterance)
        }
    }

    private func configureAndStartEngine(transmitToMesh: Bool) {
        stopEngineInternal()
        dspProcessor.reset()

        let session = AVAudioSession.sharedInstance()
        do {
            try session.setCategory(
                .playAndRecord,
                mode: .voiceChat,
                options: [.allowBluetooth, .allowBluetoothA2DP, .defaultToSpeaker, .mixWithOthers]
            )
            try session.setPreferredSampleRate(Double(MotorcycleDspProcessor.sampleRate))
            try session.setPreferredIOBufferDuration(0.02)
            try session.setActive(true)
        } catch {
            return
        }
        refreshCurrentAudioGear()

        let audioEngine = AVAudioEngine()
        let player = AVAudioPlayerNode()
        audioEngine.attach(player)
        audioEngine.connect(player, to: audioEngine.mainMixerNode, format: pcm16kFormat)

        let inputNode = audioEngine.inputNode
        let hwFormat = inputNode.outputFormat(forBus: 0)
        inputConverter = AVAudioConverter(from: hwFormat, to: pcm16kFormat)

        var pendingSamples: [Int16] = []
        pendingSamples.reserveCapacity(MotorcycleDspProcessor.frameSamples * 2)

        let tapBufferSize = AVAudioFrameCount(max(256, Int((hwFormat.sampleRate * 0.02).rounded())))
        inputNode.installTap(onBus: 0, bufferSize: tapBufferSize, format: hwFormat) { [weak self] buffer, _ in
            guard let self, let converter = self.inputConverter else { return }
            let ratio = Double(MotorcycleDspProcessor.sampleRate) / max(1.0, hwFormat.sampleRate)
            let outCapacity = AVAudioFrameCount(Double(buffer.frameLength) * ratio) + 64
            guard let converted = AVAudioPCMBuffer(pcmFormat: self.pcm16kFormat, frameCapacity: outCapacity) else { return }

            var inputConsumed = false
            var convError: NSError?
            converter.convert(to: converted, error: &convError) { _, outStatus in
                if inputConsumed {
                    outStatus.pointee = .noDataNow
                    return nil
                }
                inputConsumed = true
                outStatus.pointee = .haveData
                return buffer
            }

            guard convError == nil, converted.frameLength > 0, let ptr = converted.int16ChannelData?[0] else { return }
            let count = Int(converted.frameLength)
            pendingSamples.append(contentsOf: UnsafeBufferPointer(start: ptr, count: count))

            while pendingSamples.count >= MotorcycleDspProcessor.frameSamples {
                let frame = Array(pendingSamples.prefix(MotorcycleDspProcessor.frameSamples))
                pendingSamples.removeFirst(MotorcycleDspProcessor.frameSamples)

                if self.isMutedFlag || self.isPausedForCall {
                    DispatchQueue.main.async {
                        self.localMicLevel = 0
                        self.isTransmittingVoice = false
                    }
                    continue
                }

                let result = self.dspProcessor.processCaptureFrame(frame)
                DispatchQueue.main.async {
                    self.localMicLevel = result.normalizedLevel
                    self.isTransmittingVoice = result.voiceActive
                }

                if transmitToMesh {
                    for txFrame in result.framesToTransmit {
                        let seq = self.outgoingSeq & 0xFFFF
                        self.outgoingSeq += 1
                        let opusBytes = self.opusEngine.encodeFrame(txFrame)
                        if !opusBytes.isEmpty {
                            self.onEncodedVoiceFrame(seq, opusBytes)
                        }
                    }
                }
            }
        }

        do {
            try audioEngine.start()
            if transmitToMesh {
                player.play()
                startPlayoutLoop(player: player)
            }
            self.engine = audioEngine
            self.playerNode = player
        } catch {
            inputNode.removeTap(onBus: 0)
        }
    }

    private func startPlayoutLoop(player: AVAudioPlayerNode) {
        playoutTimer?.cancel()
        let timer = DispatchSource.makeTimerSource(flags: .strict, queue: playoutQueue)
        timer.schedule(deadline: .now(), repeating: .milliseconds(20), leeway: .milliseconds(2))

        var mixBuf = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
        timer.setEventHandler { [weak self] in
            guard let self, self.isRideSessionRunning, !self.isPausedForCall else { return }
            let hasPeerAudio = self.opusEngine.mixNextPlayoutFrame(into: &mixBuf)

            self.earconLock.lock()
            let earcon = self.earconQueue.isEmpty ? nil : self.earconQueue.removeFirst()
            self.earconLock.unlock()

            if let earcon {
                for i in 0..<OpusCodecEngine.frameSamples {
                    let sum = Int(mixBuf[i]) + Int(earcon[i])
                    mixBuf[i] = Int16(min(32767, max(-32768, sum)))
                }
            } else if !hasPeerAudio {
                return
            }

            guard let pcmBuf = AVAudioPCMBuffer(
                pcmFormat: self.pcm16kFormat,
                frameCapacity: AVAudioFrameCount(OpusCodecEngine.frameSamples)
            ) else { return }
            pcmBuf.frameLength = AVAudioFrameCount(OpusCodecEngine.frameSamples)
            if let dst = pcmBuf.int16ChannelData?[0] {
                mixBuf.withUnsafeBufferPointer { src in
                    dst.update(from: src.baseAddress!, count: OpusCodecEngine.frameSamples)
                }
                player.scheduleBuffer(pcmBuf, completionHandler: nil)
            }
        }
        timer.resume()
        playoutTimer = timer
    }

    private func stopEngineInternal() {
        playoutTimer?.cancel()
        playoutTimer = nil
        if let eng = engine {
            eng.inputNode.removeTap(onBus: 0)
            playerNode?.stop()
            eng.stop()
        }
        engine = nil
        playerNode = nil
        DispatchQueue.main.async {
            self.localMicLevel = 0
            self.isTransmittingVoice = false
        }
    }

    private func enqueueToneSequence(_ freqsHz: [Double], durationMsEach: Int) {
        let samplesPerTone = (Int(OpusCodecEngine.sampleRate) * durationMsEach) / 1000
        var allSamples: [Int16] = []
        allSamples.reserveCapacity(samplesPerTone * freqsHz.count)

        for freq in freqsHz {
            for i in 0..<samplesPerTone {
                let env = sin(Double.pi * Double(i) / Double(samplesPerTone))
                let wave = sin(2.0 * Double.pi * freq * Double(i) / Double(OpusCodecEngine.sampleRate))
                allSamples.append(Int16(wave * env * 5800.0))
            }
        }

        earconLock.lock()
        var offset = 0
        while offset < allSamples.count {
            var chunk = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
            let copyLen = min(OpusCodecEngine.frameSamples, allSamples.count - offset)
            for k in 0..<copyLen {
                chunk[k] = allSamples[offset + k]
            }
            earconQueue.append(chunk)
            offset += OpusCodecEngine.frameSamples
        }
        earconLock.unlock()
    }

    private func setupRemoteMediaButtonCommand() {
        let cmdCenter = MPRemoteCommandCenter.shared()
        cmdCenter.togglePlayPauseCommand.isEnabled = true
        cmdCenter.togglePlayPauseCommand.addTarget { [weak self] _ in
            guard let self, self.isTwsButtonMuteFlag else { return .commandFailed }
            self.onTwsButtonMuteCallback?()
            return .success
        }
    }

    private func teardownRemoteMediaButtonCommand() {
        MPRemoteCommandCenter.shared().togglePlayPauseCommand.removeTarget(nil)
    }

    private func observeAudioRouteChanges() {
        NotificationCenter.default.addObserver(
            forName: AVAudioSession.routeChangeNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            self?.refreshCurrentAudioGear()
        }
        NotificationCenter.default.addObserver(
            forName: AVAudioSession.interruptionNotification,
            object: nil,
            queue: .main
        ) { [weak self] notif in
            guard let self,
                  let info = notif.userInfo,
                  let typeVal = info[AVAudioSessionInterruptionTypeKey] as? UInt,
                  let type = AVAudioSession.InterruptionType(rawValue: typeVal) else { return }
            if type == .began {
                self.isPausedForCall = true
            } else if type == .ended {
                self.isPausedForCall = false
                try? AVAudioSession.sharedInstance().setActive(true)
                self.refreshCurrentAudioGear()
            }
        }
    }
}
