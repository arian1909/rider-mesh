import Foundation

/// 4-byte stream framing matching Android's L2capFrameCodec byte-for-byte.
enum L2capFrameCodec {
    static let frameMagic0: UInt8 = 0x52 // 'R'
    static let frameMagic1: UInt8 = 0x4D // 'M'
    static let headerBytes = 4
    static let maxPacketBytes = 1024

    static func encodeFrame(_ packetBytes: Data) -> Data {
        let len = min(packetBytes.count, maxPacketBytes)
        var out = Data(capacity: headerBytes + len)
        out.append(frameMagic0)
        out.append(frameMagic1)
        out.append(UInt8((len >> 8) & 0xFF))
        out.append(UInt8(len & 0xFF))
        out.append(packetBytes.prefix(len))
        return out
    }

    final class StreamDecoder {
        private var buffer = Data()
        private let onFrame: (Data) -> Void
        private let lock = NSLock()

        init(onFrame: @escaping (Data) -> Void) {
            self.onFrame = onFrame
        }

        func feed(_ chunk: Data) {
            guard !chunk.isEmpty else { return }
            lock.lock()
            buffer.append(chunk)

            var offset = 0
            let count = buffer.count
            let bytes = [UInt8](buffer)

            while count - offset >= L2capFrameCodec.headerBytes {
                if bytes[offset] != L2capFrameCodec.frameMagic0 ||
                    bytes[offset + 1] != L2capFrameCodec.frameMagic1
                {
                    offset += 1
                    continue
                }

                let pktLen = (Int(bytes[offset + 2]) << 8) | Int(bytes[offset + 3])
                if pktLen < MeshPacket.headerBytes || pktLen > L2capFrameCodec.maxPacketBytes {
                    offset += 1
                    continue
                }

                let totalFrameBytes = L2capFrameCodec.headerBytes + pktLen
                if count - offset < totalFrameBytes {
                    break
                }

                let frameData = Data(bytes[(offset + L2capFrameCodec.headerBytes)..<(offset + totalFrameBytes)])
                onFrame(frameData)
                offset += totalFrameBytes
            }

            if offset > 0 {
                if offset < buffer.count {
                    buffer = buffer.subdata(in: offset..<buffer.count)
                } else {
                    buffer.removeAll(keepingCapacity: true)
                }
            }
            lock.unlock()
        }

        func reset() {
            lock.lock()
            buffer.removeAll()
            lock.unlock()
        }
    }
}
