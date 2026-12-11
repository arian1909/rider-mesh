import Foundation

/// Minimal self-contained MQTT v3.1.1 binary packet encoder & stream decoder (QoS 0).
enum MqttWireCodec {
    static let packetConnect = 1
    static let packetConnack = 2
    static let packetPublish = 3
    static let packetSubscribe = 8
    static let packetSuback = 9
    static let packetPingReq = 12
    static let packetPingResp = 13
    static let packetDisconnect = 14

    struct Frame {
        let packetType: Int
        let flags: Int
        let body: Data
    }

    struct PublishedMessage {
        let topic: String
        let payload: Data
    }

    static func encodeConnect(clientId: String, keepAliveSec: Int = 45) -> Data {
        let idBytes = [UInt8](clientId.utf8)
        var body = Data()
        body.append(contentsOf: [0, 4])
        body.append(contentsOf: Array("MQTT".utf8))
        body.append(4) // 3.1.1
        body.append(0x02) // clean session
        body.append(UInt8((keepAliveSec >> 8) & 0xFF))
        body.append(UInt8(keepAliveSec & 0xFF))
        body.append(UInt8((idBytes.count >> 8) & 0xFF))
        body.append(UInt8(idBytes.count & 0xFF))
        body.append(contentsOf: idBytes)
        return wrapPacket(headerByte: packetConnect << 4, body: body)
    }

    static func encodeSubscribe(packetId: Int, topic: String) -> Data {
        let tBytes = [UInt8](topic.utf8)
        var body = Data()
        body.append(UInt8((packetId >> 8) & 0xFF))
        body.append(UInt8(packetId & 0xFF))
        body.append(UInt8((tBytes.count >> 8) & 0xFF))
        body.append(UInt8(tBytes.count & 0xFF))
        body.append(contentsOf: tBytes)
        body.append(0) // QoS 0
        return wrapPacket(headerByte: (packetSubscribe << 4) | 0x02, body: body)
    }

    static func encodePublishQos0(topic: String, payload: Data) -> Data {
        let tBytes = [UInt8](topic.utf8)
        var body = Data(capacity: 2 + tBytes.count + payload.count)
        body.append(UInt8((tBytes.count >> 8) & 0xFF))
        body.append(UInt8(tBytes.count & 0xFF))
        body.append(contentsOf: tBytes)
        body.append(payload)
        return wrapPacket(headerByte: packetPublish << 4, body: body)
    }

    static func encodePingReq() -> Data {
        Data([UInt8(packetPingReq << 4), 0x00])
    }

    static func encodeDisconnect() -> Data {
        Data([UInt8(packetDisconnect << 4), 0x00])
    }

    static func parsePublishBody(flags: Int, body: Data) -> PublishedMessage? {
        guard body.count >= 2 else { return nil }
        let b = [UInt8](body)
        let topicLen = (Int(b[0]) << 8) | Int(b[1])
        var offset = 2 + topicLen
        guard offset <= b.count else { return nil }
        let topic = String(bytes: b[2..<(2 + topicLen)], encoding: .utf8) ?? ""
        let qos = (flags >> 1) & 0x03
        if qos > 0 {
            guard offset + 2 <= b.count else { return nil }
            offset += 2
        }
        return PublishedMessage(topic: topic, payload: body.subdata(in: offset..<b.count))
    }

    private static func wrapPacket(headerByte: Int, body: Data) -> Data {
        var out = Data(capacity: 5 + body.count)
        out.append(UInt8(headerByte & 0xFF))
        var rem = body.count
        repeat {
            var digit = rem % 128
            rem /= 128
            if rem > 0 { digit |= 0x80 }
            out.append(UInt8(digit))
        } while rem > 0
        out.append(body)
        return out
    }

    final class StreamDecoder {
        private var buffer = [UInt8]()
        private let lock = NSLock()
        private let onFrame: (Frame) -> Void

        init(onFrame: @escaping (Frame) -> Void) {
            self.onFrame = onFrame
        }

        func feed(_ chunk: Data) {
            guard !chunk.isEmpty else { return }
            var emitted = [Frame]()
            lock.lock()
            buffer.append(contentsOf: chunk)

            var pos = 0
            while pos + 2 <= buffer.count {
                let first = Int(buffer[pos])
                var multiplier = 1
                var remLen = 0
                var lenIdx = pos + 1
                var completeLen = true

                while true {
                    if lenIdx >= buffer.count {
                        completeLen = false
                        break
                    }
                    let enc = Int(buffer[lenIdx])
                    remLen += (enc & 0x7F) * multiplier
                    lenIdx += 1
                    if (enc & 0x80) == 0 { break }
                    multiplier *= 128
                    if multiplier > 128 * 128 * 128 {
                        buffer.removeAll()
                        lock.unlock()
                        return
                    }
                }

                guard completeLen else { break }
                let totalEnd = lenIdx + remLen
                guard totalEnd <= buffer.count else { break }

                let bodyData = Data(buffer[lenIdx..<totalEnd])
                emitted.append(Frame(packetType: (first >> 4) & 0x0F, flags: first & 0x0F, body: bodyData))
                pos = totalEnd
            }

            if pos > 0 {
                buffer.removeFirst(pos)
            }
            lock.unlock()

            for f in emitted { onFrame(f) }
        }

        func reset() {
            lock.lock()
            buffer.removeAll()
            lock.unlock()
        }
    }
}
