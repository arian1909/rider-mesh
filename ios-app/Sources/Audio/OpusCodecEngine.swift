import Copus
import Foundation

/// RFC 6716 Opus 16 kHz Mono 20 ms VoIP Encoder/Decoder + Multi-Rider Low-Latency Mixer.
/// Wire-compatible with Android's Concentus OpusCodecEngine.
final class OpusCodecEngine {
    static let sampleRate: Int32 = 16000
    static let channels: Int32 = 1
    static let frameSamples = 320 // 20 ms @ 16 kHz
    private static let maxEncodedBytes = 256
    private static let maxJitterFrames = 12 // 240 ms hard cap (local mesh)
    private static let maxPlcFrames = 4 // 80 ms smooth concealment (local mesh)
    private static let driftTrimThreshold = 9 // >= 180 ms queued -> skip 1 frame gracefully
    private static let relayMinStartBufferFrames = 6 // 120 ms warmup for 4G internet jitter
    private static let relayWarmupMaxWaitMs: Int64 = 135
    private static let relayMaxJitterFrames = 20 // 400 ms ceiling for cellular bursts
    private static let relayMaxPlcFrames = 6 // 120 ms smooth concealment over 4G
    private static let relayDriftTrimThreshold = 16 // >= 320 ms queued
    private static let relayPlcWindowMs: Int64 = 240
    private static let opusApplicationVoip: Int32 = 2048
    private let minStartBufferFrames: Int

    private struct QueuedFrame {
        let seqNum: Int
        let opusBytes: Data
    }

    private final class PeerDecoderStream {
        let decoder: OpaquePointer?
        var queue: [QueuedFrame] = []
        var decodeScratch = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
        var lastPlayedSeq = -1
        var consecutivePlcFrames = 0
        var lastPacketReceivedMs: Int64 = 0
        var firstQueuedAtMs: Int64 = 0
        var isRelayStream = false

        init() {
            var err: Int32 = 0
            decoder = opus_decoder_create(OpusCodecEngine.sampleRate, OpusCodecEngine.channels, &err)
        }

        deinit {
            if let dec = decoder {
                opus_decoder_destroy(dec)
            }
        }
    }

    private let encoderLock = NSLock()
    private let encoder: OpaquePointer?
    private var encodeScratch = [UInt8](repeating: 0, count: maxEncodedBytes)

    private let streamsLock = NSLock()
    private var peerStreams: [String: PeerDecoderStream] = [:]

    init(minStartBufferFrames: Int = 1) {
        self.minStartBufferFrames = max(1, minStartBufferFrames)
        var err: Int32 = 0
        encoder = opus_encoder_create(Self.sampleRate, Self.channels, Self.opusApplicationVoip, &err)
    }

    deinit {
        if let enc = encoder {
            opus_encoder_destroy(enc)
        }
    }

    func encodeFrame(_ pcm320: [Int16]) -> Data {
        precondition(pcm320.count == Self.frameSamples, "Opus frame must be \(Self.frameSamples) samples")
        encoderLock.lock()
        defer { encoderLock.unlock() }
        guard let enc = encoder else { return Data() }

        let encodedBytes = pcm320.withUnsafeBufferPointer { inPtr in
            encodeScratch.withUnsafeMutableBufferPointer { outPtr in
                opus_encode(
                    enc,
                    inPtr.baseAddress!,
                    Int32(Self.frameSamples),
                    outPtr.baseAddress!,
                    Int32(Self.maxEncodedBytes)
                )
            }
        }
        guard encodedBytes > 0 else { return Data() }
        return Data(encodeScratch.prefix(Int(encodedBytes)))
    }

    func pushIncomingFrame(
        peerNodeId: String,
        seqNum: Int,
        opusPayload: Data,
        fromRelay: Bool = false,
        nowMs: Int64 = OpusCodecEngine.currentTimeMs()
    ) {
        guard !opusPayload.isEmpty else { return }
        streamsLock.lock()
        defer { streamsLock.unlock() }

        let stream: PeerDecoderStream
        if let existing = peerStreams[peerNodeId] {
            stream = existing
        } else {
            let created = PeerDecoderStream()
            peerStreams[peerNodeId] = created
            stream = created
        }

        if stream.queue.isEmpty {
            stream.firstQueuedAtMs = nowMs
        }
        if stream.isRelayStream != fromRelay {
            stream.isRelayStream = fromRelay
        }
        stream.lastPacketReceivedMs = nowMs
        if stream.queue.contains(where: { $0.seqNum == seqNum }) { return }
        stream.queue.append(QueuedFrame(seqNum: seqNum, opusBytes: opusPayload))
        if stream.queue.count > 1 {
            stream.queue.sort { a, b in
                Int(Int16(truncatingIfNeeded: a.seqNum &- b.seqNum)) < 0
            }
        }
        let maxCap = stream.isRelayStream ? Self.relayMaxJitterFrames : Self.maxJitterFrames
        while stream.queue.count > maxCap {
            stream.queue.removeFirst()
        }
    }

    func mixNextPlayoutFrame(into outMixedPcm320: inout [Int16], nowMs: Int64 = OpusCodecEngine.currentTimeMs()) -> Bool {
        if outMixedPcm320.count != Self.frameSamples {
            outMixedPcm320 = [Int16](repeating: 0, count: Self.frameSamples)
        }

        var mixFloat = [Float](repeating: 0, count: Self.frameSamples)
        var activeSpeakers = 0

        streamsLock.lock()
        var staleKeys: [String] = []

        for (peerId, stream) in peerStreams {
            if nowMs - stream.lastPacketReceivedMs > 15_000 && stream.queue.isEmpty {
                staleKeys.append(peerId)
                continue
            }

            guard let dec = stream.decoder else { continue }
            var contributed = false

            if stream.lastPlayedSeq >= 0 {
                let expectedPre = (stream.lastPlayedSeq + 1) & 0xFFFF
                while let first = stream.queue.first, Int(Int16(truncatingIfNeeded: first.seqNum &- expectedPre)) < 0 {
                    stream.queue.removeFirst()
                }
            }
            let driftTrim = stream.isRelayStream ? Self.relayDriftTrimThreshold : Self.driftTrimThreshold
            let targetStart = stream.isRelayStream ? max(minStartBufferFrames, Self.relayMinStartBufferFrames) : minStartBufferFrames
            let maxWarmupMs = stream.isRelayStream ? Self.relayWarmupMaxWaitMs : 62
            let maxPlc = stream.isRelayStream ? Self.relayMaxPlcFrames : Self.maxPlcFrames
            let plcWindowMs = stream.isRelayStream ? Self.relayPlcWindowMs : 160

            if stream.queue.count >= driftTrim {
                stream.queue.removeFirst()
            }

            let bufferingWarmup = targetStart > 1 &&
                stream.lastPlayedSeq == -1 &&
                stream.queue.count < targetStart &&
                (nowMs - stream.firstQueuedAtMs) < maxWarmupMs

            if let peekFrame = stream.queue.first, !bufferingWarmup {
                let expectedNext = stream.lastPlayedSeq >= 0 ? ((stream.lastPlayedSeq + 1) & 0xFFFF) : peekFrame.seqNum
                let seqGap = stream.lastPlayedSeq >= 0 ? Int(Int16(truncatingIfNeeded: peekFrame.seqNum &- expectedNext)) : 0
                if seqGap == 1 {
                    // Recover single lost packet using Inband FEC (decode_fec = 1) before popping peekFrame
                    let decodedCount = peekFrame.opusBytes.withUnsafeBytes { rawPtr -> Int32 in
                        let u8 = rawPtr.bindMemory(to: UInt8.self)
                        return stream.decodeScratch.withUnsafeMutableBufferPointer { outPtr in
                            opus_decode(
                                dec,
                                u8.baseAddress!,
                                Int32(u8.count),
                                outPtr.baseAddress!,
                                Int32(Self.frameSamples),
                                1
                            )
                        }
                    }
                    if decodedCount > 0 {
                        stream.lastPlayedSeq = expectedNext
                        stream.consecutivePlcFrames = 0
                        contributed = true
                    }
                } else if seqGap >= 2 && seqGap <= 3 && stream.consecutivePlcFrames < maxPlc {
                    let decodedCount = stream.decodeScratch.withUnsafeMutableBufferPointer { outPtr in
                        opus_decode(dec, nil, 0, outPtr.baseAddress!, Int32(Self.frameSamples), 0)
                    }
                    if decodedCount > 0 {
                        stream.lastPlayedSeq = expectedNext
                        stream.consecutivePlcFrames += 1
                        contributed = true
                    }
                } else {
                    let nextFrame = stream.queue.removeFirst()
                    let decodedCount = nextFrame.opusBytes.withUnsafeBytes { rawPtr -> Int32 in
                        let u8 = rawPtr.bindMemory(to: UInt8.self)
                        return stream.decodeScratch.withUnsafeMutableBufferPointer { outPtr in
                            opus_decode(
                                dec,
                                u8.baseAddress!,
                                Int32(u8.count),
                                outPtr.baseAddress!,
                                Int32(Self.frameSamples),
                                0
                            )
                        }
                    }
                    if decodedCount > 0 {
                        stream.lastPlayedSeq = nextFrame.seqNum
                        stream.consecutivePlcFrames = 0
                        contributed = true
                    }
                }
            } else if !bufferingWarmup && stream.lastPlayedSeq >= 0 &&
                stream.consecutivePlcFrames < maxPlc &&
                nowMs - stream.lastPacketReceivedMs < plcWindowMs
            {
                let decodedCount = stream.decodeScratch.withUnsafeMutableBufferPointer { outPtr in
                    opus_decode(dec, nil, 0, outPtr.baseAddress!, Int32(Self.frameSamples), 0)
                }
                if decodedCount > 0 {
                    stream.lastPlayedSeq = (stream.lastPlayedSeq + 1) & 0xFFFF
                    stream.consecutivePlcFrames += 1
                    contributed = true
                }
            } else if !bufferingWarmup {
                stream.lastPlayedSeq = -1
                stream.consecutivePlcFrames = 0
            }

            if contributed {
                let plcScale: Float
                switch stream.consecutivePlcFrames {
                case 0: plcScale = 1.0
                case 1: plcScale = 0.90
                case 2: plcScale = 0.78
                case 3: plcScale = 0.62
                default: plcScale = 0.42
                }
                for i in 0..<Self.frameSamples {
                    mixFloat[i] += (Float(stream.decodeScratch[i]) / 32768.0) * plcScale
                }
                activeSpeakers += 1
            }
        }

        for key in staleKeys {
            peerStreams.removeValue(forKey: key)
        }
        streamsLock.unlock()

        if activeSpeakers == 0 {
            for i in 0..<Self.frameSamples { outMixedPcm320[i] = 0 }
            return false
        }

        for i in 0..<Self.frameSamples {
            let sample = activeSpeakers > 1 ? tanhf(mixFloat[i] * 0.95) : min(1.0, max(-1.0, mixFloat[i]))
            let scaled = Int(sample * 32767.0)
            outMixedPcm320[i] = Int16(min(32767, max(-32768, scaled)))
        }
        return true
    }

    func clear() {
        streamsLock.lock()
        peerStreams.removeAll()
        streamsLock.unlock()
    }

    static func currentTimeMs() -> Int64 {
        Int64(Date().timeIntervalSince1970 * 1000.0)
    }
}
