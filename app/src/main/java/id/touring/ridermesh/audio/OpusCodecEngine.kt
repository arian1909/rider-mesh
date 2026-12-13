package id.touring.ridermesh.audio

import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusEncoder
import io.github.jaredmdobson.concentus.OpusSignal
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.tanh

/**
 * Low-latency RFC 6716 Opus Codec & 6-Rider Full-Duplex Audio Mixer.
 *
 * - Encodes 16 kHz 20ms (320-sample) mono voice frames at ~20 kbps VBR (~50 bytes/frame).
 * - Maintains independent per-rider OpusDecoders + bounded low-latency jitter buffers (max 120ms)
 *   so stale burst packets are dropped instead of causing multi-second lag.
 * - Uses Opus Packet Loss Concealment (PLC) on single missing sequence numbers.
 * - Mixes simultaneous riders talking/laughing together with soft-knee tanh limiting.
 */
class OpusCodecEngine(
    private val minStartBufferFrames: Int = 1
) {
    companion object {
        const val SAMPLE_RATE = 16000
        const val CHANNELS = 1
        const val FRAME_SAMPLES = 320 // 20 ms
        private const val BITRATE_BPS = 32000
        private const val MAX_ENCODED_BYTES = 256
        private const val MAX_JITTER_FRAMES = 10 // 200 ms hard ceiling for bumpy RF rides
        private const val MAX_PLC_FRAMES = 4 // 80 ms smooth concealment
    }

    private val encoderLock = Any()
    private val encoder = OpusEncoder(SAMPLE_RATE, CHANNELS, OpusApplication.OPUS_APPLICATION_VOIP).apply {
        bitrate = BITRATE_BPS
        signalType = OpusSignal.OPUS_SIGNAL_VOICE
        complexity = 6
        useVBR = true
        useInbandFEC = true
        packetLossPercent = 20
    }
    private val encodeScratch = ByteArray(MAX_ENCODED_BYTES)

    private data class QueuedFrame(
        val seqNum: Int,
        val opusBytes: ByteArray
    )

    private class PeerDecoderStream {
        val decoder = OpusDecoder(SAMPLE_RATE, CHANNELS)
        val queue = ArrayDeque<QueuedFrame>(MAX_JITTER_FRAMES + 2)
        val decodeScratch = ShortArray(FRAME_SAMPLES)
        var lastPlayedSeq: Int = -1
        var consecutivePlcFrames: Int = 0
        var lastPacketReceivedMs: Long = 0L
        var firstQueuedAtMs: Long = 0L
    }

    private val peerStreams = ConcurrentHashMap<String, PeerDecoderStream>()

    fun encodeFrame(pcm320: ShortArray): ByteArray {
        require(pcm320.size == FRAME_SAMPLES) { "Opus frame must be $FRAME_SAMPLES samples" }
        synchronized(encoderLock) {
            val encodedLen = encoder.encode(pcm320, 0, FRAME_SAMPLES, encodeScratch, 0, encodeScratch.size)
            return encodeScratch.copyOf(encodedLen)
        }
    }

    fun pushIncomingFrame(peerNodeId: String, seqNum: Int, opusPayload: ByteArray) {
        if (opusPayload.isEmpty()) return
        val stream = peerStreams.getOrPut(peerNodeId) { PeerDecoderStream() }
        synchronized(stream) {
            val now = System.currentTimeMillis()
            if (stream.queue.isEmpty()) {
                stream.firstQueuedAtMs = now
            }
            stream.lastPacketReceivedMs = now
            // Drop duplicate frames
            if (stream.queue.any { it.seqNum == seqNum }) return

            stream.queue.addLast(QueuedFrame(seqNum, opusPayload))
            // Sort tiny deque with 16-bit sequence wraparound tolerance
            if (stream.queue.size > 1) {
                val sorted = stream.queue.sortedWith { a, b ->
                    ((a.seqNum - b.seqNum) shl 16) shr 16
                }
                stream.queue.clear()
                stream.queue.addAll(sorted)
            }
            // Enforce strict real-time cap: drop oldest frames if queue exceeds 120ms
            while (stream.queue.size > MAX_JITTER_FRAMES) {
                stream.queue.removeFirst()
            }
        }
    }

    /**
     * Pulls and mixes one 20ms frame across all currently speaking peers.
     * Returns true if any peer contributed audio to [outMixedPcm320], or false if silent.
     */
    fun mixNextPlayoutFrame(outMixedPcm320: ShortArray): Boolean {
        require(outMixedPcm320.size == FRAME_SAMPLES)
        val mixFloat = FloatArray(FRAME_SAMPLES)
        var activeSpeakers = 0
        val now = System.currentTimeMillis()

        val iterator = peerStreams.entries.iterator()
        while (iterator.hasNext()) {
            val (_, stream) = iterator.next()
            var contributed = false
            synchronized(stream) {
                if (now - stream.lastPacketReceivedMs > 15_000L && stream.queue.isEmpty()) {
                    iterator.remove()
                    return@synchronized
                }

                val peekFrame = stream.queue.firstOrNull()
                val bufferingWarmup = minStartBufferFrames > 1 &&
                    stream.lastPlayedSeq == -1 &&
                    stream.queue.size < minStartBufferFrames &&
                    (now - stream.firstQueuedAtMs) < 42L

                if (peekFrame != null && !bufferingWarmup) {
                    val expectedNext = if (stream.lastPlayedSeq >= 0) (stream.lastPlayedSeq + 1) and 0xFFFF else peekFrame.seqNum
                    val seqGap = if (stream.lastPlayedSeq >= 0) (((peekFrame.seqNum - expectedNext) shl 16) shr 16) else 0
                    if (seqGap == 1) {
                        // Recover single dropped frame using Inband LBRR FEC carried inside peekFrame without popping it!
                        try {
                            stream.decoder.decode(
                                peekFrame.opusBytes,
                                0,
                                peekFrame.opusBytes.size,
                                stream.decodeScratch,
                                0,
                                FRAME_SAMPLES,
                                true
                            )
                            stream.lastPlayedSeq = expectedNext
                            stream.consecutivePlcFrames = 0
                            contributed = true
                        } catch (_: Exception) {
                            contributed = false
                        }
                    } else {
                        val nextFrame = stream.queue.removeFirstOrNull()
                        if (nextFrame != null) {
                            try {
                                stream.decoder.decode(
                                    nextFrame.opusBytes,
                                    0,
                                    nextFrame.opusBytes.size,
                                    stream.decodeScratch,
                                    0,
                                    FRAME_SAMPLES,
                                    false
                                )
                                stream.lastPlayedSeq = nextFrame.seqNum
                                stream.consecutivePlcFrames = 0
                                contributed = true
                            } catch (_: Exception) {
                                contributed = false
                            }
                        }
                    }
                } else if (!bufferingWarmup && stream.lastPlayedSeq >= 0 && stream.consecutivePlcFrames < MAX_PLC_FRAMES &&
                    now - stream.lastPacketReceivedMs < 140L
                ) {
                    // Conceal short 20-80ms Wi-Fi/BLE jitter gaps smoothly via Opus PLC
                    try {
                        stream.decoder.decode(
                            null,
                            0,
                            0,
                            stream.decodeScratch,
                            0,
                            FRAME_SAMPLES,
                            false
                        )
                        stream.consecutivePlcFrames++
                        contributed = true
                    } catch (_: Exception) {
                        contributed = false
                    }
                } else if (!bufferingWarmup) {
                    stream.lastPlayedSeq = -1
                }

                if (contributed) {
                    val plcScale = when (stream.consecutivePlcFrames) {
                        0 -> 1.0f
                        1 -> 0.90f
                        2 -> 0.78f
                        3 -> 0.62f
                        else -> 0.42f
                    }
                    for (i in 0 until FRAME_SAMPLES) {
                        mixFloat[i] += (stream.decodeScratch[i] / 32768f) * plcScale
                    }
                    activeSpeakers++
                }
            }
        }

        if (activeSpeakers == 0) {
            outMixedPcm320.fill(0)
            return false
        }

        // Soft-knee tanh limiting so 2-5 friends talking together never clip harshly
        for (i in 0 until FRAME_SAMPLES) {
            val sample = if (activeSpeakers > 1) tanh(mixFloat[i] * 0.95f) else mixFloat[i].coerceIn(-1f, 1f)
            outMixedPcm320[i] = (sample * 32767f).toInt().coerceIn(-32768, 32767).toShort()
        }
        return true
    }

    fun activeSpeakingPeers(withinMs: Long = 350L): Set<String> {
        val now = System.currentTimeMillis()
        return peerStreams.entries
            .filter { now - it.value.lastPacketReceivedMs <= withinMs }
            .map { it.key }
            .toSet()
    }

    fun clear() {
        peerStreams.clear()
    }
}
