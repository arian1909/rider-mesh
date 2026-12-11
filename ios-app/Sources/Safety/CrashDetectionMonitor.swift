import Combine
import CoreMotion
import Foundation

struct CrashCountdownUiState: Equatable {
    var isCountingDown: Bool = false
    var remainingSeconds: Int = 15
    var peakGForce: Double = 0
    var preImpactSpeedKmh: Int = 0
}

final class CrashDetectorStateMachine {
    enum Phase {
        case monitoring
        case verifyingStillness
        case countdown
        case sosSent
    }

    private let minPreImpactSpeedKmh: Double
    private let impactThresholdG: Double
    private let gyroThresholdRadS: Double
    private let settleWindowMs: Int64
    private let countdownDurationSec: Int

    private(set) var phase: Phase = .monitoring
    private(set) var peakImpactG: Double = 0
    private(set) var capturedPreSpeedKmh: Int = 0
    private(set) var countdownSecondsRemaining: Int

    private var recentSpeeds: [(Int64, Double)] = []
    private var impactAtMs: Int64 = 0
    private var impactGyroPeakRadS: Double = 0
    private var latestSpeedKmh: Double = 0
    private var countdownLastStepMs: Int64 = 0

    init(
        minPreImpactSpeedKmh: Double = 22.0,
        impactThresholdG: Double = 3.8,
        gyroThresholdRadS: Double = 3.2,
        settleWindowMs: Int64 = 5_000,
        countdownDurationSec: Int = 15
    ) {
        self.minPreImpactSpeedKmh = minPreImpactSpeedKmh
        self.impactThresholdG = impactThresholdG
        self.gyroThresholdRadS = gyroThresholdRadS
        self.settleWindowMs = settleWindowMs
        self.countdownDurationSec = countdownDurationSec
        self.countdownSecondsRemaining = countdownDurationSec
    }

    func onSpeedSample(_ speedKmh: Double, nowMs: Int64) {
        latestSpeedKmh = speedKmh
        recentSpeeds.append((nowMs, speedKmh))
        recentSpeeds.removeAll { nowMs - $0.0 > 12_000 }
    }

    func onImuSample(accelG: Double, gyroRadS: Double, nowMs: Int64) {
        guard phase == .monitoring || phase == .verifyingStillness else { return }
        let recentMax = recentSpeeds.map { $0.1 }.max() ?? latestSpeedKmh

        if phase == .monitoring {
            if recentMax >= minPreImpactSpeedKmh && accelG >= impactThresholdG {
                phase = .verifyingStillness
                impactAtMs = nowMs
                peakImpactG = accelG
                impactGyroPeakRadS = gyroRadS
                capturedPreSpeedKmh = Int(recentMax)
            }
        } else {
            if accelG > peakImpactG { peakImpactG = accelG }
            if gyroRadS > impactGyroPeakRadS { impactGyroPeakRadS = gyroRadS }
        }
    }

    func tick(nowMs: Int64) -> SosStateType? {
        switch phase {
        case .verifyingStillness:
            if nowMs - impactAtMs >= settleWindowMs {
                if latestSpeedKmh <= 5.0 && impactGyroPeakRadS >= gyroThresholdRadS {
                    phase = .countdown
                    countdownSecondsRemaining = countdownDurationSec
                    countdownLastStepMs = nowMs
                } else {
                    reset()
                }
            }
        case .countdown:
            if nowMs - countdownLastStepMs >= 1_000 {
                let elapsed = max(1, Int((nowMs - countdownLastStepMs) / 1_000))
                countdownSecondsRemaining = max(0, countdownSecondsRemaining - elapsed)
                countdownLastStepMs = nowMs
                if countdownSecondsRemaining == 0 {
                    phase = .sosSent
                    return .autoCrash
                }
            }
        case .monitoring, .sosSent:
            break
        }
        return nil
    }

    @discardableResult
    func cancelCountdownOrReset() -> Bool {
        let wasActive = (phase == .countdown || phase == .sosSent)
        reset()
        return wasActive
    }

    func triggerManualSos() -> SosStateType {
        phase = .sosSent
        if peakImpactG < 1.0 { peakImpactG = 1.0 }
        return .manualSos
    }

    private func reset() {
        phase = .monitoring
        peakImpactG = 0
        impactGyroPeakRadS = 0
        capturedPreSpeedKmh = 0
        countdownSecondsRemaining = countdownDurationSec
    }
}

final class CrashDetectionMonitor {
    @Published private(set) var countdownUi = CrashCountdownUiState()
    var isEnabled: Bool = true

    private let motionManager = CMMotionManager()
    private let stateMachine = CrashDetectorStateMachine()
    private let lock = NSLock()
    private var timer: Timer?
    private var wasCountingDown = false

    private let onSosTriggered: (SosStateType, Double, Int) -> Void
    private let onCountdownStarted: () -> Void

    init(
        onSosTriggered: @escaping (SosStateType, Double, Int) -> Void,
        onCountdownStarted: @escaping () -> Void
    ) {
        self.onSosTriggered = onSosTriggered
        self.onCountdownStarted = onCountdownStarted
    }

    func start() {
        stop()
        if motionManager.isDeviceMotionAvailable {
            motionManager.deviceMotionUpdateInterval = 0.05
            motionManager.startDeviceMotionUpdates(to: .main) { [weak self] motion, _ in
                guard let self, self.isEnabled, let motion else { return }
                let gx = motion.gravity.x + motion.userAcceleration.x
                let gy = motion.gravity.y + motion.userAcceleration.y
                let gz = motion.gravity.z + motion.userAcceleration.z
                let gForce = sqrt(gx * gx + gy * gy + gz * gz)
                let rot = motion.rotationRate
                let gyroMag = sqrt(rot.x * rot.x + rot.y * rot.y + rot.z * rot.z)
                self.lock.lock()
                self.stateMachine.onImuSample(accelG: gForce, gyroRadS: gyroMag, nowMs: OpusCodecEngine.currentTimeMs())
                self.lock.unlock()
            }
        }

        timer = Timer.scheduledTimer(withTimeInterval: 1.0, repeats: true) { [weak self] _ in
            guard let self, self.isEnabled else { return }
            self.lock.lock()
            let triggered = self.stateMachine.tick(nowMs: OpusCodecEngine.currentTimeMs())
            let isCd = self.stateMachine.phase == .countdown
            let startNotify = isCd && !self.wasCountingDown
            self.wasCountingDown = isCd
            let ui = CrashCountdownUiState(
                isCountingDown: isCd,
                remainingSeconds: self.stateMachine.countdownSecondsRemaining,
                peakGForce: self.stateMachine.peakImpactG,
                preImpactSpeedKmh: self.stateMachine.capturedPreSpeedKmh
            )
            let peakG = self.stateMachine.peakImpactG
            let preSpd = self.stateMachine.capturedPreSpeedKmh
            self.lock.unlock()

            DispatchQueue.main.async {
                self.countdownUi = ui
            }
            if startNotify { self.onCountdownStarted() }
            if let triggered { self.onSosTriggered(triggered, peakG, preSpd) }
        }
    }

    func onGpsSpeedUpdated(_ speedKmh: Double) {
        guard isEnabled else { return }
        lock.lock()
        stateMachine.onSpeedSample(speedKmh, nowMs: OpusCodecEngine.currentTimeMs())
        lock.unlock()
    }

    func cancelCountdown() -> Bool {
        lock.lock()
        wasCountingDown = false
        let res = stateMachine.cancelCountdownOrReset()
        lock.unlock()
        DispatchQueue.main.async { self.countdownUi = CrashCountdownUiState() }
        return res
    }

    func triggerManualSos() {
        lock.lock()
        wasCountingDown = false
        _ = stateMachine.triggerManualSos()
        let peakG = stateMachine.peakImpactG
        let preSpd = stateMachine.capturedPreSpeedKmh
        lock.unlock()
        DispatchQueue.main.async { self.countdownUi = CrashCountdownUiState() }
        onSosTriggered(.manualSos, peakG, preSpd)
    }

    func stop() {
        timer?.invalidate()
        timer = nil
        motionManager.stopDeviceMotionUpdates()
        lock.lock()
        wasCountingDown = false
        _ = stateMachine.cancelCountdownOrReset()
        lock.unlock()
        DispatchQueue.main.async { self.countdownUi = CrashCountdownUiState() }
    }
}
