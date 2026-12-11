package id.touring.ridermesh.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Zero-allocation 2nd-order Butterworth / RBJ IIR Biquad filter (Direct Form II Transposed)
 * used in cascade to eliminate helmet wind buffeting (<235 Hz), shape vocal clarity, and cut hiss (>5200 Hz).
 */
class BiquadFilter private constructor(
    private val b0: Float,
    private val b1: Float,
    private val b2: Float,
    private val a1: Float,
    private val a2: Float
) {
    private var z1 = 0f
    private var z2 = 0f

    fun reset() {
        z1 = 0f
        z2 = 0f
    }

    fun processSample(x: Float): Float {
        val y = b0 * x + z1
        z1 = b1 * x - a1 * y + z2
        z2 = b2 * x - a2 * y
        return y
    }

    fun processBufferInPlace(buffer: FloatArray, count: Int = buffer.size) {
        for (i in 0 until count) {
            buffer[i] = processSample(buffer[i])
        }
    }

    companion object {
        private val BUTTERWORTH_Q = (1.0 / sqrt(2.0)).toFloat()

        fun highPass(sampleRate: Int, cutoffHz: Float, q: Float = BUTTERWORTH_Q): BiquadFilter {
            val w0 = (2.0 * PI * cutoffHz / sampleRate).toFloat()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0f * q)

            val b0Raw = (1.0f + cosW0) / 2.0f
            val b1Raw = -(1.0f + cosW0)
            val b2Raw = (1.0f + cosW0) / 2.0f
            val a0 = 1.0f + alpha
            val a1Raw = -2.0f * cosW0
            val a2Raw = 1.0f - alpha

            return BiquadFilter(
                b0 = b0Raw / a0,
                b1 = b1Raw / a0,
                b2 = b2Raw / a0,
                a1 = a1Raw / a0,
                a2 = a2Raw / a0
            )
        }

        fun lowPass(sampleRate: Int, cutoffHz: Float, q: Float = BUTTERWORTH_Q): BiquadFilter {
            val w0 = (2.0 * PI * cutoffHz / sampleRate).toFloat()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0f * q)

            val b0Raw = (1.0f - cosW0) / 2.0f
            val b1Raw = 1.0f - cosW0
            val b2Raw = (1.0f - cosW0) / 2.0f
            val a0 = 1.0f + alpha
            val a1Raw = -2.0f * cosW0
            val a2Raw = 1.0f - alpha

            return BiquadFilter(
                b0 = b0Raw / a0,
                b1 = b1Raw / a0,
                b2 = b2Raw / a0,
                a1 = a1Raw / a0,
                a2 = a2Raw / a0
            )
        }

        fun peakingEq(sampleRate: Int, centerHz: Float, q: Float, gainDb: Float): BiquadFilter {
            val a = 10.0.pow(gainDb / 40.0).toFloat()
            val w0 = (2.0 * PI * centerHz / sampleRate).toFloat()
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val alpha = sinW0 / (2.0f * q)

            val b0Raw = 1.0f + alpha * a
            val b1Raw = -2.0f * cosW0
            val b2Raw = 1.0f - alpha * a
            val a0 = 1.0f + alpha / a
            val a1Raw = -2.0f * cosW0
            val a2Raw = 1.0f - alpha / a

            return BiquadFilter(
                b0 = b0Raw / a0,
                b1 = b1Raw / a0,
                b2 = b2Raw / a0,
                a1 = a1Raw / a0,
                a2 = a2Raw / a0
            )
        }
    }
}
