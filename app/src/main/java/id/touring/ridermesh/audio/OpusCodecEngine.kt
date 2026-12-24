package id.touring.ridermesh.audio

import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusEncoder
import io.github.jaredmdobson.concentus.OpusSignal
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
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
    data class StatsSnapshot(
        val lastEncodeUs: Long,
        val maxQueueDepth: Int,
        val totalRxFrames: Long,
        val totalFecRecovered: Long,
        val totalPlcFrames: Long,
        val totalLateDropped: Long
    )

    companion object {
        const val SAMPLE_RATE = 16000
        const val CHANNELS = 1
        const val FRAME_SAMPLES = 320 // 20 ms
        private const val BITRATE_BPS = 28000
        private const val MAX_ENCODED_BYTES = 256
        private const val MAX_JITTER_FRAMES = 12 // 240 ms hard ceiling (local mesh)
        private const val MAX_PLC_FRAMES = 4 // 80 ms smooth concealment (local mesh)
        private const val DRIFT_TRIM_THRESHOLD = 9 // >= 180 ms queued -> skip 1 frame gracefully
        private const val RELAY_MIN_START_BUFFER_FRAMES = 6 // 120 ms warmup for 4G internet jitter
        private const val RELAY_WARMUP_MAX_WAIT_MS = 135L
        private const val RELAY_MAX_JITTER_FRAMES = 20 // 400 ms ceiling for cellular bursts
        private const val RELAY_MAX_PLC_FRAMES = 6 // 120 ms smooth concealment over 4G
        private const val RELAY_DRIFT_TRIM_THRESHOLD = 16 // >= 320 ms queued
        private const val RELAY_PLC_WINDOW_MS = 240L
    }

    private val encoderLock = Any()
    private val encoder = OpusEncoder(SAMPLE_RATE, CHANNELS, OpusApplication.OPUS_APPLICATION_VOIP).apply {
        bitrate = BITRATE_BPS
        signalType = OpusSignal.OPUS_SIGNAL_VOICE
        // Pure-Java Concentus: complexity 2 is ~3.1x faster than 6 with virtually identical packet size & Inband FEC
        complexity = 2
        useVBR = true
        useInbandFEC = true
        packetLossPercent = 15
    }
    private val encodeScratch = ByteArray(MAX_ENCODED_BYTES)

    private val lastEncodeUs = AtomicLong(0L)
    private val totalRxFrames = AtomicLong(0L)
    private val totalFecRecovered = AtomicLong(0L)
    private val totalPlcFrames = AtomicLong(0L)
    private val totalLateDropped = AtomicLong(0L)
    private val lastMaxQueueDepth = AtomicInteger(0)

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
        var isRelayStream: Boolean = false
    }

    private val peerStreams = ConcurrentHashMap<String, PeerDecoderStream>()

    fun encodeFrame(pcm320: ShortArray): ByteArray {
        require(pcm320.size == FRAME_SAMPLES) { "Opus frame must be $FRAME_SAMPLES samples" }
        synchronized(encoderLock) {
            val t0 = System.nanoTime()
            val encodedLen = encoder.encode(pcm320, 0, FRAME_SAMPLES, encodeScratch, 0, encodeScratch.size)
            lastEncodeUs.set((System.nanoTime() - t0) / 1000L)
            return encodeScratch.copyOf(encodedLen)
        }
    }

    fun snapshotStats(): StatsSnapshot = StatsSnapshot(
        lastEncodeUs = lastEncodeUs.get(),
        maxQueueDepth = lastMaxQueueDepth.get(),
        totalRxFrames = totalRxFrames.get(),
        totalFecRecovered = totalFecRecovered.get(),
        totalPlcFrames = totalPlcFrames.get(),
        totalLateDropped = totalLateDropped.get()
    )

    private fun seqDiff16(a: Int, b: Int): Int = ((a - b) shl 16) shr 16

    fun pushIncomingFrame(
        peerNodeId: String,
        seqNum: Int,
        opusPayload: ByteArray,
        fromRelay: Boolean = false
    ) {
        if (opusPayload.isEmpty()) return
        val stream = peerStreams.getOrPut(peerNodeId) { PeerDecoderStream() }
        synchronized(stream) {
            val now = System.currentTimeMillis()
            if (stream.queue.isEmpty()) {
                stream.firstQueuedAtMs = now
            }
            if (stream.isRelayStream != fromRelay) {
                stream.isRelayStream = fromRelay
            }
            stream.lastPacketReceivedMs = now
            totalRxFrames.incrementAndGet()
            // Drop duplicate frames
            if (stream.queue.any { it.seqNum == seqNum }) return

            stream.queue.addLast(QueuedFrame(seqNum, opusPayload))
            // Sort tiny deque with 16-bit sequence wraparound tolerance
            if (stream.queue.size > 1) {
                val sorted = stream.queue.sortedWith { a, b ->
                    seqDiff16(a.seqNum, b.seqNum)
                }
                stream.queue.clear()
                stream.queue.addAll(sorted)
            }
            // Enforce strict real-time cap: drop oldest frames if queue exceeds ceiling
            val maxJitter = if (stream.isRelayStream) RELAY_MAX_JITTER_FRAMES else MAX_JITTER_FRAMES
            while (stream.queue.size > maxJitter) {
                stream.queue.removeFirst()
                totalLateDropped.incrementAndGet()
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
        var maxDepthSeen = 0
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

                // Discard late frames strictly older than expectedNext (e.g., arriving after FEC/PLC already advanced)
                if (stream.lastPlayedSeq >= 0) {
                    val expectedPre = (stream.lastPlayedSeq + 1) and 0xFFFF
                    while (stream.queue.isNotEmpty() && seqDiff16(stream.queue.first().seqNum, expectedPre) < 0) {
                        stream.queue.removeFirst()
                        totalLateDropped.incrementAndGet()
                    }
                }

                // Trim clock-drift buildup gently before latency balloons
                val driftTrim = if (stream.isRelayStream) RELAY_DRIFT_TRIM_THRESHOLD else DRIFT_TRIM_THRESHOLD
                val targetStartFrames = if (stream.isRelayStream) maxOf(minStartBufferFrames, RELAY_MIN_START_BUFFER_FRAMES) else minStartBufferFrames
                val maxWarmupMs = if (stream.isRelayStream) RELAY_WARMUP_MAX_WAIT_MS else 62L
                val maxPlcFrames = if (stream.isRelayStream) RELAY_MAX_PLC_FRAMES else MAX_PLC_FRAMES
                val plcWindowMs = if (stream.isRelayStream) RELAY_PLC_WINDOW_MS else 160L
                if (stream.queue.size >= driftTrim) {
                    stream.queue.removeFirstOrNull()
                    totalLateDropped.incrementAndGet()
                }

                if (stream.queue.size > maxDepthSeen) {
                    maxDepthSeen = stream.queue.size
                }

                val peekFrame = stream.queue.firstOrNull()
                val bufferingWarmup = targetStartFrames > 1 &&
                    stream.lastPlayedSeq == -1 &&
                    stream.queue.size < targetStartFrames &&
                    (now - stream.firstQueuedAtMs) < maxWarmupMs

                if (peekFrame != null && !bufferingWarmup) {
                    val expectedNext = if (stream.lastPlayedSeq >= 0) (stream.lastPlayedSeq + 1) and 0xFFFF else peekFrame.seqNum
                    val seqGap = if (stream.lastPlayedSeq >= 0) seqDiff16(peekFrame.seqNum, expectedNext) else 0
                    when {
                        seqGap == 1 -> {
                            // Recover single dropped frame using Inband LBRR FEC carried inside peekFrame without popping it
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
                                totalFecRecovered.incrementAndGet()
                                contributed = true
                            } catch (_: Exception) {
                                contributed = false
                            }
                        }

                        seqGap in 2..3 && stream.consecutivePlcFrames < maxPlcFrames -> {
                            // Bridge short burst loss smoothly with PLC and advance sequence so seqGap==1 can use FEC
                            try {
                                stream.decoder.decode(null, 0, 0, stream.decodeScratch, 0, FRAME_SAMPLES, false)
                                stream.lastPlayedSeq = expectedNext
                                stream.consecutivePlcFrames++
                                totalPlcFrames.incrementAndGet()
                                contributed = true
                            } catch (_: Exception) {
                                contributed = false
                            }
                        }

                        else -> {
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
                    }
                } else if (!bufferingWarmup && stream.lastPlayedSeq >= 0 && stream.consecutivePlcFrames < maxPlcFrames &&
                    now - stream.lastPacketReceivedMs < plcWindowMs
                ) {
                    // Conceal short 20-80ms Wi-Fi/BLE jitter gaps smoothly and advance seq so late frames won't stutter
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
                        stream.lastPlayedSeq = (stream.lastPlayedSeq + 1) and 0xFFFF
                        stream.consecutivePlcFrames++
                        totalPlcFrames.incrementAndGet()
                        contributed = true
                    } catch (_: Exception) {
                        contributed = false
                    }
                } else if (!bufferingWarmup) {
                    stream.lastPlayedSeq = -1
                    stream.consecutivePlcFrames = 0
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
        lastMaxQueueDepth.set(maxDepthSeen)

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
