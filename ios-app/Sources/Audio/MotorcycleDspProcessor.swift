import Foundation

/// Unified Automatic Motorcycle Wind & Engine Noise Reduction DSP Processor (16 kHz, 20 ms = 320 samples).
/// Matches the Android DSP behavior identically so both camps experience clean, wind-free 2-way audio.
final class MotorcycleDspProcessor {
    static let sampleRate = 16000
    static let frameSamples = 320
    private static let autoHighPassHz: Float = 295.0
    private static let autoLowPassHz: Float = 3550.0
    private static let autoVadRatio: Float = 2.55
    private static let autoMinRmsGate: Float = 0.012
    private static let preRollFrames = 3 // 60 ms pre-roll
    private static let hangoverFrames = 15 // 300 ms tail

    struct ProcessedFrames {
        let framesToTransmit: [[Int16]]
        let normalizedLevel: Float
        let voiceActive: Bool
    }

    private let lock = NSLock()
    private let hpfStage1 = BiquadFilter.highPass(sampleRate: sampleRate, cutoffHz: autoHighPassHz, q: 0.5412)
    private let hpfStage2 = BiquadFilter.highPass(sampleRate: sampleRate, cutoffHz: autoHighPassHz, q: 1.3065)
    private let lpfStage = BiquadFilter.lowPass(sampleRate: sampleRate, cutoffHz: autoLowPassHz)

    private var workFloat = [Float](repeating: 0, count: frameSamples)
    private var preRollRing = [[Int16]](repeating: [Int16](repeating: 0, count: frameSamples), count: preRollFrames)
    private var preRollWriteIdx = 0
    private var preRollCount = 0

    private var adaptiveNoiseFloor: Float = 0.009
    private var speechHangoverRemaining = 0
    private var wasTransmitting = false
    private var currentAgcGain: Float = 1.35

    func reset() {
        lock.lock()
        defer { lock.unlock() }
        hpfStage1.reset()
        hpfStage2.reset()
        lpfStage.reset()
        preRollWriteIdx = 0
        preRollCount = 0
        adaptiveNoiseFloor = 0.009
        speechHangoverRemaining = 0
        wasTransmitting = false
        currentAgcGain = 1.35
    }

    func processCaptureFrame(_ rawPcm320: [Int16]) -> ProcessedFrames {
        precondition(rawPcm320.count == Self.frameSamples, "Expected \(Self.frameSamples) samples")
        lock.lock()
        defer { lock.unlock() }

        for i in 0..<Self.frameSamples {
            workFloat[i] = Float(rawPcm320[i]) / 32768.0
        }
        hpfStage1.processBufferInPlace(&workFloat)
        hpfStage2.processBufferInPlace(&workFloat)
        lpfStage.processBufferInPlace(&workFloat)

        var sumSq: Float = 0
        var peak: Float = 0
        var zeroCrossings = 0
        var prev = workFloat[0]

        for i in 0..<Self.frameSamples {
            let s = workFloat[i]
            sumSq += s * s
            let a = abs(s)
            if a > peak { peak = a }
            if i > 0 && ((s >= 0 && prev < 0) || (s < 0 && prev >= 0)) {
                zeroCrossings += 1
            }
            prev = s
        }

        let rms = sqrtf(sumSq / Float(Self.frameSamples))
        let zcrRatio = Float(zeroCrossings) / Float(Self.frameSamples)

        let speechPlausibleZcr = zcrRatio >= 0.015 && zcrRatio <= 0.48
        let dynamicThreshold = max(Self.autoMinRmsGate, adaptiveNoiseFloor * Self.autoVadRatio)
        let rawTrigger = rms >= dynamicThreshold && speechPlausibleZcr && peak > Self.autoMinRmsGate * 1.6

        if !rawTrigger && speechHangoverRemaining == 0 {
            let alpha: Float = rms < adaptiveNoiseFloor ? 0.12 : 0.02
            adaptiveNoiseFloor = min(0.065, max(0.003, (1.0 - alpha) * adaptiveNoiseFloor + alpha * rms))
        }

        let targetRms: Float = 0.16
        if rawTrigger && rms > 0.01 {
            let desiredGain = min(3.2, max(0.85, targetRms / rms))
            currentAgcGain = 0.85 * currentAgcGain + 0.15 * desiredGain
        }

        var cleanedPcm = [Int16](repeating: 0, count: Self.frameSamples)
        for i in 0..<Self.frameSamples {
            let boosted = workFloat[i] * currentAgcGain
            let limited = tanhf(boosted * 1.15) / 1.05
            let scaled = Int(limited * 32767.0)
            cleanedPcm[i] = Int16(min(32767, max(-32768, scaled)))
        }

        let uiLevel = min(1.0, rms * 5.5)

        if rawTrigger {
            speechHangoverRemaining = Self.hangoverFrames
        } else if speechHangoverRemaining > 0 {
            speechHangoverRemaining -= 1
        }

        let shouldTransmit = rawTrigger || speechHangoverRemaining > 0

        if shouldTransmit {
            var out: [[Int16]] = []
            out.reserveCapacity(Self.preRollFrames + 1)
            if !wasTransmitting && preRollCount > 0 {
                let startIdx = (preRollWriteIdx - preRollCount + Self.preRollFrames) % Self.preRollFrames
                for k in 0..<preRollCount {
                    let idx = (startIdx + k) % Self.preRollFrames
                    out.append(preRollRing[idx])
                }
                preRollCount = 0
            }
            out.append(cleanedPcm)
            wasTransmitting = true
            return ProcessedFrames(framesToTransmit: out, normalizedLevel: uiLevel, voiceActive: true)
        } else {
            preRollRing[preRollWriteIdx] = cleanedPcm
            preRollWriteIdx = (preRollWriteIdx + 1) % Self.preRollFrames
            if preRollCount < Self.preRollFrames { preRollCount += 1 }
            wasTransmitting = false
            return ProcessedFrames(framesToTransmit: [], normalizedLevel: uiLevel, voiceActive: false)
        }
    }
}
