package id.touring.ridermesh.audio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Enhanced Automatic Motorcycle Wind & Engine Noise Reduction DSP Processor (16 kHz, 20 ms = 320 samples).
 *
 * - 4th-order Butterworth High-Pass Filter @ 235 Hz removes helmet wind rumble & exhaust boom without thinning vocals.
 * - Vocal Presence Peaking EQ (+3.5 dB @ 1650 Hz) lifts speech clarity above engine/road roar.
 * - 2nd-order Low-Pass Filter @ 5200 Hz preserves bright consonant clarity while cutting upper wind hiss.
 * - Continuous Wiener-style Soft Noise Expander attenuates background noise even between/during words.
 * - Noise-aware AGC + soft-knee limiter + 60 ms Pre-Roll + 300 ms Hangover prevent choppy tails or wind blasts.
 */
class MotorcycleDspProcessor(
    @Volatile var noiseReductionEnabled: Boolean = false
) {
    companion object {
        const val SAMPLE_RATE = 16000
        const val FRAME_SAMPLES = 320 // 20 ms @ 16 kHz
        private const val AUTO_HIGH_PASS_HZ = 235f
        private const val PRESENCE_EQ_HZ = 1650f
        private const val AUTO_LOW_PASS_HZ = 5200f
        private const val AUTO_VAD_RATIO_ONSET = 1.65f
        private const val AUTO_VAD_RATIO_HOLD = 1.30f
        private const val AUTO_MIN_RMS_GATE = 0.0085f
        private const val PRE_ROLL_FRAMES = 3 // 60 ms pre-roll
        private const val HANGOVER_FRAMES = 24 // 480 ms smooth speech tail
    }

    private val hpfStage1 = BiquadFilter.highPass(SAMPLE_RATE, AUTO_HIGH_PASS_HZ, 0.5412f)
    private val hpfStage2 = BiquadFilter.highPass(SAMPLE_RATE, AUTO_HIGH_PASS_HZ, 1.3065f)
    private val presenceEq = BiquadFilter.peakingEq(SAMPLE_RATE, PRESENCE_EQ_HZ, 1.15f, 3.5f)
    private val lpfStage = BiquadFilter.lowPass(SAMPLE_RATE, AUTO_LOW_PASS_HZ)

    private val workFloat = FloatArray(FRAME_SAMPLES)
    private val preRollRing = Array(PRE_ROLL_FRAMES) { ShortArray(FRAME_SAMPLES) }
    private var preRollWriteIdx = 0
    private var preRollCount = 0

    private var adaptiveNoiseFloor = 0.008f
    private var speechHangoverRemaining = 0
    private var wasTransmitting = false
    private var currentAgcGain = 1.30f
    private var smoothedSuppressionGain = 1.0f

    @Volatile
    var lastNormalizedLevel: Float = 0f
        private set

    @Volatile
    var isVoiceDetected: Boolean = false
        private set

    data class ProcessedFrames(
        val framesToTransmit: List<ShortArray>,
        val normalizedLevel: Float,
        val voiceActive: Boolean
    )

    @Synchronized
    fun reset() {
        hpfStage1.reset()
        hpfStage2.reset()
        presenceEq.reset()
        lpfStage.reset()
        preRollWriteIdx = 0
        preRollCount = 0
        adaptiveNoiseFloor = 0.008f
        speechHangoverRemaining = 0
        wasTransmitting = false
        currentAgcGain = 1.30f
        smoothedSuppressionGain = 1.0f
        isVoiceDetected = false
        lastNormalizedLevel = 0f
    }

    @Synchronized
    fun processCaptureFrame(rawPcm320: ShortArray): ProcessedFrames {
        require(rawPcm320.size == FRAME_SAMPLES) { "Expected $FRAME_SAMPLES samples" }

        if (!noiseReductionEnabled) {
            var sumSq = 0f
            for (i in 0 until FRAME_SAMPLES) {
                val s = rawPcm320[i] / 32768f
                sumSq += s * s
            }
            val rms = sqrt(sumSq / FRAME_SAMPLES)
            val uiLevel = min(1f, rms * 5.0f)
            lastNormalizedLevel = uiLevel
            isVoiceDetected = true
            wasTransmitting = true
            return ProcessedFrames(
                framesToTransmit = listOf(rawPcm320.copyOf()),
                normalizedLevel = uiLevel,
                voiceActive = true
            )
        }

        for (i in 0 until FRAME_SAMPLES) {
            workFloat[i] = rawPcm320[i] / 32768f
        }
        hpfStage1.processBufferInPlace(workFloat)
        hpfStage2.processBufferInPlace(workFloat)
        presenceEq.processBufferInPlace(workFloat)
        lpfStage.processBufferInPlace(workFloat)

        var sumSq = 0f
        var peak = 0f
        var zeroCrossings = 0
        var prev = workFloat[0]
        for (i in 0 until FRAME_SAMPLES) {
            val s = workFloat[i]
            sumSq += s * s
            val a = abs(s)
            if (a > peak) peak = a
            if (i > 0 && ((s >= 0f && prev < 0f) || (s < 0f && prev >= 0f))) {
                zeroCrossings++
            }
            prev = s
        }
        val rms = sqrt(sumSq / FRAME_SAMPLES)
        val zcrRatio = zeroCrossings.toFloat() / FRAME_SAMPLES

        val speechPlausibleZcr = zcrRatio in 0.010f..0.52f
        val isHolding = wasTransmitting || speechHangoverRemaining > 0
        val activeRatio = if (isHolding) AUTO_VAD_RATIO_HOLD else AUTO_VAD_RATIO_ONSET
        val minGate = if (isHolding) AUTO_MIN_RMS_GATE * 0.78f else AUTO_MIN_RMS_GATE
        val dynamicThreshold = max(minGate, adaptiveNoiseFloor * activeRatio)
        val rawTrigger = rms >= dynamicThreshold && speechPlausibleZcr && peak > minGate * 1.30f

        if (!rawTrigger && speechHangoverRemaining == 0) {
            val alpha = if (rms < adaptiveNoiseFloor) 0.14f else 0.020f
            adaptiveNoiseFloor = ((1f - alpha) * adaptiveNoiseFloor + alpha * rms).coerceIn(0.0022f, 0.032f)
        }

        // Smooth Wiener-style noise attenuation: quiet gaps/hangover get attenuated smoothly, active voice opens fast
        val snr = rms / max(adaptiveNoiseFloor, 0.002f)
        val targetSuppression = if (rawTrigger) {
            ((snr - 0.55f) / max(snr, 0.1f)).coerceIn(0.75f, 1.0f)
        } else {
            ((snr - 1.05f) / max(snr, 0.1f)).coerceIn(0.30f, 0.85f)
        }
        val suppAlpha = if (targetSuppression > smoothedSuppressionGain) 0.45f else 0.22f
        smoothedSuppressionGain = (1f - suppAlpha) * smoothedSuppressionGain + suppAlpha * targetSuppression

        // Noise-aware AGC avoids blasting engine hiss during noisy rides
        val targetRms = 0.17f
        val maxAgcGain = if (adaptiveNoiseFloor > 0.025f) 2.25f else 2.85f
        if (rawTrigger && rms > 0.01f) {
            val desiredGain = (targetRms / rms).coerceIn(0.85f, maxAgcGain)
            currentAgcGain = 0.84f * currentAgcGain + 0.16f * desiredGain
        }
        val effectiveGain = currentAgcGain * smoothedSuppressionGain
        val cleanedPcm = ShortArray(FRAME_SAMPLES)
        for (i in 0 until FRAME_SAMPLES) {
            val boosted = workFloat[i] * effectiveGain
            val limited = tanh(boosted * 1.12f) / 1.04f
            cleanedPcm[i] = (limited * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }

        val uiLevel = min(1f, rms * 5.5f)
        lastNormalizedLevel = uiLevel

        if (rawTrigger) {
            speechHangoverRemaining = HANGOVER_FRAMES
        } else if (speechHangoverRemaining > 0) {
            speechHangoverRemaining--
        }

        val shouldTransmit = rawTrigger || speechHangoverRemaining > 0
        isVoiceDetected = shouldTransmit

        return if (shouldTransmit) {
            val out = ArrayList<ShortArray>(PRE_ROLL_FRAMES + 1)
            if (!wasTransmitting && preRollCount > 0) {
                val startIdx = (preRollWriteIdx - preRollCount + PRE_ROLL_FRAMES) % PRE_ROLL_FRAMES
                for (k in 0 until preRollCount) {
                    val idx = (startIdx + k) % PRE_ROLL_FRAMES
                    out.add(preRollRing[idx].copyOf())
                }
                preRollCount = 0
            }
            out.add(cleanedPcm)
            wasTransmitting = true
            ProcessedFrames(out, uiLevel, true)
        } else {
            System.arraycopy(cleanedPcm, 0, preRollRing[preRollWriteIdx], 0, FRAME_SAMPLES)
            preRollWriteIdx = (preRollWriteIdx + 1) % PRE_ROLL_FRAMES
            if (preRollCount < PRE_ROLL_FRAMES) preRollCount++
            wasTransmitting = false
            ProcessedFrames(emptyList(), uiLevel, false)
        }
    }
}
