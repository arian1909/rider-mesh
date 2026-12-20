package id.touring.ridermesh.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AudioDspAndCodecTest {

    @Test
    fun highPassWindFilterAttenuatesLowFrequencyRumbleAndPreservesVoice() {
        val hpf1 = BiquadFilter.highPass(16000, 295f, 0.5412f)
        val hpf2 = BiquadFilter.highPass(16000, 295f, 1.3065f)

        val windBuf = FloatArray(1600) { i -> sin(2.0 * PI * 75.0 * i / 16000.0).toFloat() * 0.5f }
        hpf1.processBufferInPlace(windBuf)
        hpf2.processBufferInPlace(windBuf)
        val windRmsAfter = rmsRange(windBuf, 400, 1600)

        hpf1.reset()
        hpf2.reset()

        val voiceBuf = FloatArray(1600) { i -> sin(2.0 * PI * 1000.0 * i / 16000.0).toFloat() * 0.5f }
        hpf1.processBufferInPlace(voiceBuf)
        hpf2.processBufferInPlace(voiceBuf)
        val voiceRmsAfter = rmsRange(voiceBuf, 400, 1600)

        assertTrue("Expected heavy wind attenuation, got $windRmsAfter", windRmsAfter < 0.03f)
        assertTrue("Expected voice preservation, got $voiceRmsAfter", voiceRmsAfter > 0.32f)
    }

    @Test
    fun rawPassThroughDefaultsOnAndOptionalNoiseReductionStillSuppressesSilence() {
        val rawDsp = MotorcycleDspProcessor()
        val silentFrame = ShortArray(MotorcycleDspProcessor.FRAME_SAMPLES) { 8 }
        val rawOut = rawDsp.processCaptureFrame(silentFrame)
        assertTrue(rawOut.voiceActive)
        assertEquals(1, rawOut.framesToTransmit.size)
        assertEquals(8.toShort(), rawOut.framesToTransmit[0][0])

        val dsp = MotorcycleDspProcessor(noiseReductionEnabled = true)
        repeat(5) {
            val res = dsp.processCaptureFrame(silentFrame)
            assertFalse(res.voiceActive)
            assertTrue(res.framesToTransmit.isEmpty())
        }

        val speechFrame = ShortArray(MotorcycleDspProcessor.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 900.0 * i / 16000.0) * 11000.0).toInt().toShort()
        }
        val onset = dsp.processCaptureFrame(speechFrame)
        assertTrue(onset.voiceActive)
        assertEquals(4, onset.framesToTransmit.size)
    }

    @Test
    fun opusCodecEncodesCompactlyAndMixesMultipleSimultaneousRiders() {
        val opus = OpusCodecEngine()

        val rider1Voice = ShortArray(OpusCodecEngine.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 520.0 * i / 16000.0) * 9000.0).toInt().toShort()
        }
        val rider2Voice = ShortArray(OpusCodecEngine.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 880.0 * i / 16000.0) * 9000.0).toInt().toShort()
        }

        val mixedOut = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
        var lastEncodedSize = 0
        for (seq in 1..3) {
            val pkt1 = opus.encodeFrame(rider1Voice)
            val pkt2 = opus.encodeFrame(rider2Voice)
            lastEncodedSize = pkt1.size
            opus.pushIncomingFrame("aaaa1111", seq, pkt1)
            opus.pushIncomingFrame("bbbb2222", seq, pkt2)
            assertTrue(opus.mixNextPlayoutFrame(mixedOut))
        }

        assertTrue("Opus packet should be compact, was $lastEncodedSize bytes", lastEncodedSize in 8..120)
        val mixedEnergy = mixedOut.map { (it / 32768f) * (it / 32768f) }.average()
        assertTrue("Mixed full-duplex audio should contain audible signal", mixedEnergy > 0.005)
    }

    @Test
    fun opusInbandFecRecoversSingleDroppedFrameBeforeConsumingNextFrame() {
        val opus = OpusCodecEngine()
        val speech = ShortArray(OpusCodecEngine.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 700.0 * i / 16000.0) * 10000.0).toInt().toShort()
        }
        val f1 = opus.encodeFrame(speech)
        val f2 = opus.encodeFrame(speech)
        val f3 = opus.encodeFrame(speech)

        // Deliver seq 1, drop seq 2, deliver seq 3
        opus.pushIncomingFrame("aaaa1111", 1, f1)
        val out = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
        assertTrue(opus.mixNextPlayoutFrame(out))

        opus.pushIncomingFrame("aaaa1111", 3, f3)
        // First tick should recover seq 2 via Inband FEC without popping seq 3
        assertTrue(opus.mixNextPlayoutFrame(out))
        // Second tick should still play queued seq 3 normally
        assertTrue(opus.mixNextPlayoutFrame(out))
        val recoveredEnergy = out.map { (it / 32768f) * (it / 32768f) }.average()
        assertTrue("Expected audible signal from FEC + frame 3, got $recoveredEnergy", recoveredEnergy > 0.002)
        assertTrue(f2.isNotEmpty())
    }

    @Test
    fun lateFrameArrivingAfterFecRecoveryIsDroppedInsteadOfStutteringBackwards() {
        val opus = OpusCodecEngine()
        val speech = ShortArray(OpusCodecEngine.FRAME_SAMPLES) { i ->
            (sin(2.0 * PI * 640.0 * i / 16000.0) * 9500.0).toInt().toShort()
        }
        val f1 = opus.encodeFrame(speech)
        val f2 = opus.encodeFrame(speech)
        val f3 = opus.encodeFrame(speech)
        val out = ShortArray(OpusCodecEngine.FRAME_SAMPLES)

        opus.pushIncomingFrame("aaaa1111", 1, f1)
        assertTrue(opus.mixNextPlayoutFrame(out))

        // seq 3 arrives early before seq 2 -> FEC recovers seq 2 and keeps seq 3 queued
        opus.pushIncomingFrame("aaaa1111", 3, f3)
        assertTrue(opus.mixNextPlayoutFrame(out))

        // Late seq 2 finally arrives -> must be dropped instead of replaying backwards!
        opus.pushIncomingFrame("aaaa1111", 2, f2)
        assertTrue(opus.mixNextPlayoutFrame(out))

        val stats = opus.snapshotStats()
        assertEquals(1L, stats.totalFecRecovered)
        assertEquals(1L, stats.totalLateDropped)
    }

    private fun rmsRange(arr: FloatArray, from: Int, to: Int): Float {
        var sum = 0.0
        for (i in from until to) {
            sum += arr[i] * arr[i]
        }
        return sqrt(sum / (to - from)).toFloat()
    }
}
