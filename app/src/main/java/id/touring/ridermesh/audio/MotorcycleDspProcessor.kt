package id.touring.ridermesh.audio

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Unified Automatic Motorcycle Wind & Engine Noise Reduction DSP Processor (16 kHz, 20 ms = 320 samples).
 *
 * Zero manual presets needed:
 * - Built-in 4th-order Butterworth High-Pass Filter @ 295 Hz strips booming helmet wind & exhaust rumble.
 * - Built-in 2nd-order Low-Pass Filter @ 3550 Hz removes high-frequency wind hiss.
 * - Self-adapting Asymmetric Noise-Floor Estimator automatically adjusts to any helmet (full-face,
 *   half-face, high speed) while preserving crisp speech via 60 ms Pre-Roll + 300 ms Hangover.
 */
class MotorcycleDspProcessor {
    companion object {
        const val SAMPLE_RATE = 16000
        const val FRAME_SAMPLES = 320 // 20 ms @ 16 kHz
        private const val AUTO_HIGH_PASS_HZ = 295f
        private const val AUTO_LOW_PASS_HZ = 3550f
        private const val AUTO_VAD_RATIO = 2.55f
        private const val AUTO_MIN_RMS_GATE = 0.012f
        private const val PRE_ROLL_FRAMES = 3 // 60 ms pre-roll
        private const val HANGOVER_FRAMES = 15 // 300 ms speech tail
    }

    private val hpfStage1 = BiquadFilter.highPass(SAMPLE_RATE, AUTO_HIGH_PASS_HZ, 0.5412f)
    private val hpfStage2 = BiquadFilter.highPass(SAMPLE_RATE, AUTO_HIGH_PASS_HZ, 1.3065f)
    private val lpfStage = BiquadFilter.lowPass(SAMPLE_RATE, AUTO_LOW_PASS_HZ)

    private val workFloat = FloatArray(FRAME_SAMPLES)
    private val preRollRing = Array(PRE_ROLL_FRAMES) { ShortArray(FRAME_SAMPLES) }
    private var preRollWriteIdx = 0
    private var preRollCount = 0

    private var adaptiveNoiseFloor = 0.009f
    private var speechHangoverRemaining = 0
    private var wasTransmitting = false
    private var currentAgcGain = 1.35f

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
        lpfStage.reset()
        preRollWriteIdx = 0
        preRollCount = 0
        adaptiveNoiseFloor = 0.009f
        speechHangoverRemaining = 0
        wasTransmitting = false
        isVoiceDetected = false
        lastNormalizedLevel = 0f
    }

    @Synchronized
    fun processCaptureFrame(rawPcm320: ShortArray): ProcessedFrames {
        require(rawPcm320.size == FRAME_SAMPLES) { "Expected $FRAME_SAMPLES samples" }

        for (i in 0 until FRAME_SAMPLES) {
            workFloat[i] = rawPcm320[i] / 32768f
        }
        hpfStage1.processBufferInPlace(workFloat)
        hpfStage2.processBufferInPlace(workFloat)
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

        val speechPlausibleZcr = zcrRatio in 0.015f..0.48f
        val dynamicThreshold = max(AUTO_MIN_RMS_GATE, adaptiveNoiseFloor * AUTO_VAD_RATIO)
        val rawTrigger = rms >= dynamicThreshold && speechPlausibleZcr && peak > AUTO_MIN_RMS_GATE * 1.6f

        if (!rawTrigger && speechHangoverRemaining == 0) {
            val alpha = if (rms < adaptiveNoiseFloor) 0.12f else 0.02f
            adaptiveNoiseFloor = ((1f - alpha) * adaptiveNoiseFloor + alpha * rms).coerceIn(0.003f, 0.065f)
        }

        val targetRms = 0.16f
        if (rawTrigger && rms > 0.01f) {
            val desiredGain = (targetRms / rms).coerceIn(0.85f, 3.2f)
            currentAgcGain = 0.85f * currentAgcGain + 0.15f * desiredGain
        }
        val cleanedPcm = ShortArray(FRAME_SAMPLES)
        for (i in 0 until FRAME_SAMPLES) {
            val boosted = workFloat[i] * currentAgcGain
            val limited = tanh(boosted * 1.15f) / 1.05f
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
