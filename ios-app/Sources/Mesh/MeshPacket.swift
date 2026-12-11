import Foundation

/// Compact 14-byte binary header matching Android's MeshPacket byte-for-byte.
struct MeshPacket: Equatable {
    static let magic: UInt8 = 0x52 // 'R'
    static let version: UInt8 = 0x01
    static let headerBytes = 14
    static let nodeIdLen = 8
    static let defaultMaxTtl = 5

    static let typeAudioOpus: UInt8 = 0x01
    static let typeHeartbeat: UInt8 = 0x02
    static let typePing: UInt8 = 0x03
    static let typePong: UInt8 = 0x04
    static let typeQuickAlert: UInt8 = 0x05
    static let typeBridgeHello: UInt8 = 0x06

    struct HeartbeatInfo: Equatable {
        let displayName: String
        let bikeLabel: String
        let batteryPercent: Int
        let isMuted: Bool
        let audioGear: String
    }

    struct BridgeHelloInfo: Equatable {
        let convoyId: String
        let pinVerifier: String
        let requiresPin: Bool
        let convoyName: String
        let riderName: String
    }

    let type: UInt8
    let originNodeId: String
    let seqNum: Int
    let hopCount: Int
    let remainingTtl: Int
    let payload: Data

    static func normalizeNodeId(_ raw: String) -> String {
        let cleaned = raw.lowercased().filter { ("0"..."9").contains($0) || ("a"..."f").contains($0) }
        let padded = cleaned.padding(toLength: nodeIdLen, withPad: "0", startingAt: 0)
        return String(padded.prefix(nodeIdLen))
    }

    func encode() -> Data {
        let normOrigin = Self.normalizeNodeId(originNodeId)
        var out = Data(capacity: Self.headerBytes + payload.count)
        out.append(Self.magic)
        out.append(Self.version)
        out.append(type)
        out.append(contentsOf: normOrigin.utf8.prefix(Self.nodeIdLen))
        out.append(UInt8((seqNum >> 8) & 0xFF))
        out.append(UInt8(seqNum & 0xFF))
        let clampedHop = min(15, max(1, hopCount))
        let clampedTtl = min(15, max(0, remainingTtl))
        out.append(UInt8((clampedHop << 4) | clampedTtl))
        out.append(payload)
        return out
    }

    static func decode(_ raw: Data) -> MeshPacket? {
        guard raw.count >= headerBytes else { return nil }
        let bytes = [UInt8](raw)
        guard bytes[0] == magic, bytes[1] == version else { return nil }

        let type = bytes[2]
        let originId = String(bytes: bytes[3..<(3 + nodeIdLen)], encoding: .ascii) ?? "00000000"
        let seq = (Int(bytes[11]) << 8) | Int(bytes[12])
        let hopTtl = Int(bytes[13])
        let hopCount = max(1, (hopTtl >> 4) & 0x0F)
        let remainingTtl = hopTtl & 0x0F
        let payload = raw.subdata(in: headerBytes..<raw.count)

        return MeshPacket(
            type: type,
            originNodeId: originId,
            seqNum: seq,
            hopCount: hopCount,
            remainingTtl: remainingTtl,
            payload: payload
        )
    }

    func prepareRelayCopy() -> MeshPacket? {
        guard remainingTtl > 1 else { return nil }
        return MeshPacket(
            type: type,
            originNodeId: originNodeId,
            seqNum: seqNum,
            hopCount: min(15, hopCount + 1),
            remainingTtl: remainingTtl - 1,
            payload: payload
        )
    }

    static func encodeHeartbeatPayload(
        displayName: String,
        bikeLabel: String,
        batteryPercent: Int,
        isMuted: Bool,
        audioGear: String
    ) -> Data {
        let safeName = String(displayName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(24))
        let safeBike = String(bikeLabel.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(18))
        let safeGear = String(audioGear.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(14))
        let bat = min(100, max(0, batteryPercent))
        let mutedFlag = isMuted ? "1" : "0"
        return Data("\(safeName)|\(safeBike)|\(bat)|\(mutedFlag)|\(safeGear)".utf8)
    }

    static func decodeHeartbeatPayload(_ data: Data) -> HeartbeatInfo? {
        guard let str = String(data: data, encoding: .utf8) else { return nil }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 5 else { return nil }
        return HeartbeatInfo(
            displayName: parts[0].isEmpty ? "Rider" : parts[0],
            bikeLabel: parts[1],
            batteryPercent: min(100, max(0, Int(parts[2]) ?? 100)),
            isMuted: parts[3] == "1",
            audioGear: parts[4].isEmpty ? "Audio" : parts[4]
        )
    }

    static func encodePingPayload(sentTimestampMs: Int64, targetNodeId: String = "") -> Data {
        var out = Data(capacity: 16)
        var beTimestamp = sentTimestampMs.bigEndian
        withUnsafeBytes(of: &beTimestamp) { out.append(contentsOf: $0) }
        let normTarget = targetNodeId.trimmingCharacters(in: .whitespaces).isEmpty
            ? "        "
            : normalizeNodeId(targetNodeId)
        out.append(contentsOf: normTarget.utf8.prefix(8))
        return out
    }

    static func decodePingPayload(_ data: Data) -> (Int64, String)? {
        guard data.count >= 16 else { return nil }
        let bytes = [UInt8](data)
        var ts: Int64 = 0
        for i in 0..<8 {
            ts = (ts << 8) | Int64(bytes[i])
        }
        let target = (String(bytes: bytes[8..<16], encoding: .ascii) ?? "").trimmingCharacters(in: .whitespaces)
        return (ts, target)
    }

    static func encodeBridgeHelloPayload(
        convoyId: String,
        pinVerifier: String,
        requiresPin: Bool,
        convoyName: String,
        riderName: String
    ) -> Data {
        let safeConvoy = String(convoyName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(20))
        let safeRider = String(riderName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(18))
        let pinFlag = requiresPin ? "1" : "0"
        return Data("\(convoyId.uppercased())|\(pinVerifier)|\(pinFlag)|\(safeConvoy.isEmpty ? "Touring" : safeConvoy)|\(safeRider.isEmpty ? "Rider" : safeRider)".utf8)
    }

    static func decodeBridgeHelloPayload(_ data: Data) -> BridgeHelloInfo? {
        guard let str = String(data: data, encoding: .utf8) else { return nil }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 5 else { return nil }
        return BridgeHelloInfo(
            convoyId: parts[0].trimmingCharacters(in: .whitespaces).uppercased(),
            pinVerifier: parts[1].trimmingCharacters(in: .whitespaces),
            requiresPin: parts[2] == "1",
            convoyName: parts[3].isEmpty ? "Touring" : parts[3],
            riderName: parts[4].isEmpty ? "Rider" : parts[4]
        )
    }
}
