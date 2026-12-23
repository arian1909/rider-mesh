import Foundation

/// Compact 14-byte binary header matching Android's MeshPacket byte-for-byte.
struct MeshPacket: Equatable {
    static let magic: UInt8 = 0x52 // 'R'
    static let version: UInt8 = 0x01
    static let headerBytes = 14
    static let nodeIdLen = 8
    static let defaultMaxTtl = 5
    static let sosMaxTtl = 8

    static let typeAudioOpus: UInt8 = 0x01
    static let typeHeartbeat: UInt8 = 0x02
    static let typePing: UInt8 = 0x03
    static let typePong: UInt8 = 0x04
    static let typeQuickAlert: UInt8 = 0x05
    static let typeBridgeHello: UInt8 = 0x06

    // v2.0 Hybrid Extensions
    static let typeGpsTelemetry: UInt8 = 0x07
    static let typeHazardWaypoint: UInt8 = 0x08
    static let typeSosCrashAlert: UInt8 = 0x09
    static let typeMusicSyncCtrl: UInt8 = 0x0A
    static let typeGpxChunk: UInt8 = 0x0B
    static let typeRiderStatus: UInt8 = 0x0C
    static let typeRouteSync: UInt8 = 0x0D
    static let typeAudioBundle: UInt8 = 0x0E

    static let routeActionClear = 0
    static let routeActionSet = 1

    static let noCoordE7: Int32 = Int32.min

    static func priorityRank(_ type: UInt8) -> Int {
        switch type {
        case typeSosCrashAlert: return 0
        case typeAudioOpus, typeAudioBundle: return 1
        case typeHazardWaypoint, typeQuickAlert, typeRouteSync: return 2
        case typeRiderStatus: return 3
        case typeMusicSyncCtrl: return 4
        case typeGpsTelemetry: return 5
        case typeHeartbeat, typePing, typePong, typeBridgeHello: return 6
        default: return 7
        }
    }

    struct HeartbeatInfo: Equatable {
        let displayName: String
        let bikeLabel: String
        let batteryPercent: Int
        let isMuted: Bool
        let audioGear: String
        var isRoadCaptain: Bool = false
    }

    struct BridgeHelloInfo: Equatable {
        let convoyId: String
        let pinVerifier: String
        let requiresPin: Bool
        let convoyName: String
        let riderName: String
    }

    struct RouteWaypointCoord: Equatable {
        let lat: Double
        let lon: Double
    }

    struct DecodedRouteSync: Equatable {
        let action: Int
        let routeRevision: UInt32
        let destLat: Double
        let destLon: Double
        let destName: String
        let waypoints: [RouteWaypointCoord]
        let sourceUrl: String
    }

    struct DecodedRiderStatus: Equatable {
        let status: RiderStatusType
        let senderName: String
        let latitude: Double?
        let longitude: Double?
        let ttlMinutes: Int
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
        audioGear: String,
        isRoadCaptain: Bool = false
    ) -> Data {
        let safeName = String(displayName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(24))
        let safeBike = String(bikeLabel.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(18))
        let safeGear = String(audioGear.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(14))
        let bat = min(100, max(0, batteryPercent))
        let mutedFlag = isMuted ? "1" : "0"
        let captainFlag = isRoadCaptain ? "1" : "0"
        return Data("\(safeName)|\(safeBike)|\(bat)|\(mutedFlag)|\(safeGear)|\(captainFlag)".utf8)
    }

    static func decodeHeartbeatPayload(_ data: Data) -> HeartbeatInfo? {
        guard let str = String(data: data, encoding: .utf8) else { return nil }
        let parts = str.split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 5 else { return nil }
        let captain = parts.count > 5 && parts[5] == "1"
        return HeartbeatInfo(
            displayName: parts[0].isEmpty ? "Rider" : parts[0],
            bikeLabel: parts[1],
            batteryPercent: min(100, max(0, Int(parts[2]) ?? 100)),
            isMuted: parts[3] == "1",
            audioGear: parts[4].isEmpty ? "Audio" : parts[4],
            isRoadCaptain: captain
        )
    }

    static func encodePingPayload(sentTimestampMs: Int64, targetNodeId: String = "") -> Data {
        var out = Data(capacity: 16)
        appendBigEndian(sentTimestampMs, to: &out)
        let normTarget = targetNodeId.trimmingCharacters(in: .whitespaces).isEmpty
            ? "        "
            : normalizeNodeId(targetNodeId)
        out.append(contentsOf: normTarget.utf8.prefix(8))
        return out
    }

    static func decodePingPayload(_ data: Data) -> (Int64, String)? {
        guard data.count >= 16 else { return nil }
        let bytes = [UInt8](data)
        let ts = readInt64BE(bytes, offset: 0)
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

    static func encodeGpsPayload(fix: LocalGpsFix, statusFlags: UInt8 = 0) -> Data {
        let latE7 = Int32(clamping: Int64((fix.latitude * 1e7).rounded()))
        let lonE7 = Int32(clamping: Int64((fix.longitude * 1e7).rounded()))
        let speedDeci = UInt16(min(65535, max(0, Int((fix.speedKmh * 10.0).rounded()))))
        let rawH = fix.headingDeg.truncatingRemainder(dividingBy: 360.0)
        let normH = rawH < 0 ? rawH + 360.0 : rawH
        let headingDeci = UInt16(min(3599, max(0, Int((normH * 10.0).rounded()))))
        let alt = Int16(clamping: fix.altitudeMeters)
        let acc = UInt8(min(255, max(0, fix.accuracyMeters)))

        var out = Data(capacity: 16)
        appendBigEndian(latE7, to: &out)
        appendBigEndian(lonE7, to: &out)
        appendBigEndian(speedDeci, to: &out)
        appendBigEndian(headingDeci, to: &out)
        appendBigEndian(alt, to: &out)
        out.append(acc)
        out.append(statusFlags)
        return out
    }

    static func decodeGpsPayload(_ data: Data, timestampMs: Int64 = OpusCodecEngine.currentTimeMs()) -> LocalGpsFix? {
        guard data.count >= 16 else { return nil }
        let b = [UInt8](data)
        let lat = Double(readInt32BE(b, offset: 0)) / 1e7
        let lon = Double(readInt32BE(b, offset: 4)) / 1e7
        let speed = Double(readUInt16BE(b, offset: 8)) / 10.0
        let heading = Double(readUInt16BE(b, offset: 10)) / 10.0
        let alt = Int(readInt16BE(b, offset: 12))
        let acc = Int(b[14])
        return LocalGpsFix(
            latitude: lat,
            longitude: lon,
            speedKmh: speed,
            headingDeg: heading,
            altitudeMeters: alt,
            accuracyMeters: acc,
            timestampMs: timestampMs
        )
    }

    static func encodeWaypointPayload(_ wp: ConvoyWaypoint) -> Data {
        let safeSenderRaw = String(wp.senderName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(16))
        let safeSender = safeSenderRaw.isEmpty ? "Rider" : safeSenderRaw
        let safeLabel = String(wp.label.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(18))
        let textData = Data("\(safeSender)|\(safeLabel)".utf8)

        let latE7 = Int32(clamping: Int64((wp.latitude * 1e7).rounded()))
        let lonE7 = Int32(clamping: Int64((wp.longitude * 1e7).rounded()))
        let headingRaw: UInt16 = wp.headingDeg.map {
            let r = $0.truncatingRemainder(dividingBy: 360.0)
            let n = r < 0 ? r + 360.0 : r
            return UInt16(min(3599, max(0, Int((n * 10.0).rounded()))))
        } ?? 0xFFFF

        var out = Data(capacity: 24 + textData.count)
        appendBigEndian(Int32(clamping: wp.waypointId), to: &out)
        out.append(wp.category.rawValue)
        out.append(UInt8(min(255, max(1, wp.ttlMinutes))))
        appendBigEndian(latE7, to: &out)
        appendBigEndian(lonE7, to: &out)
        appendBigEndian(headingRaw, to: &out)
        appendBigEndian(wp.createdAtEpochSec, to: &out)
        out.append(textData)
        return out
    }

    static func decodeWaypointPayload(_ data: Data, originNodeId: String) -> ConvoyWaypoint? {
        guard data.count >= 24 else { return nil }
        let b = [UInt8](data)
        let wpId = Int(readInt32BE(b, offset: 0))
        guard let cat = WaypointCategory(rawValue: b[4]) else { return nil }
        let ttl = max(1, Int(b[5]))
        let lat = Double(readInt32BE(b, offset: 6)) / 1e7
        let lon = Double(readInt32BE(b, offset: 10)) / 1e7
        let hRaw = readUInt16BE(b, offset: 14)
        let heading: Double? = (hRaw == 0xFFFF) ? nil : (Double(hRaw) / 10.0)
        let created = readInt64BE(b, offset: 16)
        let tail = String(data: data.subdata(in: 24..<data.count), encoding: .utf8) ?? "Rider|"
        let parts = tail.split(separator: "|", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        let sender = parts.first?.trimmingCharacters(in: .whitespaces).isEmpty == false
            ? parts[0].trimmingCharacters(in: .whitespaces)
            : "Rider"
        let label = parts.count > 1 ? parts[1].trimmingCharacters(in: .whitespaces) : ""

        return ConvoyWaypoint(
            waypointId: wpId,
            originNodeId: originNodeId,
            senderName: sender,
            category: cat,
            latitude: lat,
            longitude: lon,
            headingDeg: heading,
            ttlMinutes: ttl,
            createdAtEpochSec: created,
            label: label
        )
    }

    static func encodeSosPayload(_ event: SosAlertEvent) -> Data {
        let safeSenderRaw = String(event.senderName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(18))
        let safeSender = safeSenderRaw.isEmpty ? "Rider" : safeSenderRaw
        let safeMed = String(event.medicalTag.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(24))
        let text = safeMed.isEmpty ? safeSender : "\(safeSender)|\(safeMed)"
        let textData = Data(text.utf8)

        let latE7 = Int32(clamping: Int64((event.latitude * 1e7).rounded()))
        let lonE7 = Int32(clamping: Int64((event.longitude * 1e7).rounded()))
        let peakGDeci = UInt16(min(65535, max(0, Int((event.peakGForce * 10.0).rounded()))))
        let preSpeed = UInt16(min(65535, max(0, event.preImpactSpeedKmh)))

        var out = Data(capacity: 22 + textData.count)
        out.append(event.state.rawValue)
        appendBigEndian(latE7, to: &out)
        appendBigEndian(lonE7, to: &out)
        appendBigEndian(peakGDeci, to: &out)
        appendBigEndian(preSpeed, to: &out)
        out.append(UInt8(min(100, max(0, event.batteryPercent))))
        appendBigEndian(event.timestampEpochSec, to: &out)
        out.append(textData)
        return out
    }

    static func decodeSosPayload(_ data: Data, originNodeId: String) -> SosAlertEvent? {
        guard data.count >= 22 else { return nil }
        let b = [UInt8](data)
        guard let state = SosStateType(rawValue: b[0]) else { return nil }
        let lat = Double(readInt32BE(b, offset: 1)) / 1e7
        let lon = Double(readInt32BE(b, offset: 5)) / 1e7
        let peakG = Double(readUInt16BE(b, offset: 9)) / 10.0
        let preSpeed = Int(readUInt16BE(b, offset: 11))
        let bat = Int(b[13])
        let ts = readInt64BE(b, offset: 14)
        let tail = String(data: data.subdata(in: 22..<data.count), encoding: .utf8) ?? "Rider"
        let parts = tail.split(separator: "|", maxSplits: 1, omittingEmptySubsequences: false).map(String.init)
        let sender = parts.first?.trimmingCharacters(in: .whitespaces).isEmpty == false
            ? parts[0].trimmingCharacters(in: .whitespaces)
            : "Rider"
        let med = parts.count > 1 ? parts[1].trimmingCharacters(in: .whitespaces) : ""

        return SosAlertEvent(
            originNodeId: originNodeId,
            senderName: sender,
            state: state,
            latitude: lat,
            longitude: lon,
            peakGForce: peakG,
            preImpactSpeedKmh: preSpeed,
            batteryPercent: bat,
            timestampEpochSec: ts,
            medicalTag: med
        )
    }

    static func encodeRiderStatusPayload(
        status: RiderStatusType,
        senderName: String,
        latitude: Double?,
        longitude: Double?,
        ttlMinutes: Int = 15
    ) -> Data {
        let safeSenderRaw = String(senderName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespaces).prefix(24))
        let safeSender = safeSenderRaw.isEmpty ? "Rider" : safeSenderRaw
        let senderData = Data(safeSender.utf8)
        let latE7 = latitude.map { Int32(clamping: Int64(($0 * 1e7).rounded())) } ?? noCoordE7
        let lonE7 = longitude.map { Int32(clamping: Int64(($0 * 1e7).rounded())) } ?? noCoordE7

        var out = Data(capacity: 11 + senderData.count)
        out.append(status.rawValue)
        appendBigEndian(latE7, to: &out)
        appendBigEndian(lonE7, to: &out)
        appendBigEndian(UInt16(min(65535, max(1, ttlMinutes))), to: &out)
        out.append(senderData)
        return out
    }

    static func decodeRiderStatusPayload(_ data: Data) -> DecodedRiderStatus? {
        guard data.count >= 11 else { return nil }
        let b = [UInt8](data)
        guard let status = RiderStatusType(rawValue: b[0]) else { return nil }
        let latE7 = readInt32BE(b, offset: 1)
        let lonE7 = readInt32BE(b, offset: 5)
        let ttl = Int(readUInt16BE(b, offset: 9))
        let rawSender = String(data: data.subdata(in: 11..<data.count), encoding: .utf8)?
            .trimmingCharacters(in: .whitespaces) ?? ""
        let sender = rawSender.isEmpty ? "Rider" : rawSender
        let hasCoord = (latE7 != noCoordE7 && lonE7 != noCoordE7)
        return DecodedRiderStatus(
            status: status,
            senderName: sender,
            latitude: hasCoord ? Double(latE7) / 1e7 : nil,
            longitude: hasCoord ? Double(lonE7) / 1e7 : nil,
            ttlMinutes: ttl
        )
    }

    static func encodeRouteSyncPayload(_ sync: DecodedRouteSync) -> Data {
        let cleanedName = sync.destName.replacingOccurrences(of: "|", with: " ").trimmingCharacters(in: .whitespacesAndNewlines)
        let nameData = Data(Data(cleanedName.utf8).prefix(64))
        let urlData = Data(Data(sync.sourceUrl.trimmingCharacters(in: .whitespacesAndNewlines).utf8).prefix(240))
        let wps = Array(sync.waypoints.prefix(4))

        var out = Data(capacity: 14 + nameData.count + 1 + wps.count * 8 + 2 + urlData.count)
        out.append(UInt8(min(1, max(0, sync.action))))
        appendBigEndian(sync.routeRevision, to: &out)
        appendBigEndian(Int32(clamping: Int64((sync.destLat * 1e7).rounded())), to: &out)
        appendBigEndian(Int32(clamping: Int64((sync.destLon * 1e7).rounded())), to: &out)
        out.append(UInt8(nameData.count))
        out.append(nameData)
        out.append(UInt8(wps.count))
        for wp in wps {
            appendBigEndian(Int32(clamping: Int64((wp.lat * 1e7).rounded())), to: &out)
            appendBigEndian(Int32(clamping: Int64((wp.lon * 1e7).rounded())), to: &out)
        }
        appendBigEndian(UInt16(urlData.count), to: &out)
        out.append(urlData)
        return out
    }

    static func decodeRouteSyncPayload(_ data: Data) -> DecodedRouteSync? {
        guard data.count >= 17 else { return nil }
        let b = [UInt8](data)
        let action = Int(b[0])
        let rev = UInt32(bitPattern: readInt32BE(b, offset: 1))
        let destLat = Double(readInt32BE(b, offset: 5)) / 1e7
        let destLon = Double(readInt32BE(b, offset: 9)) / 1e7
        let nameLen = Int(b[13])
        var idx = 14
        guard b.count >= idx + nameLen + 1 else { return nil }
        let destName = (String(bytes: b[idx..<(idx + nameLen)], encoding: .utf8) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        idx += nameLen
        let wpCount = min(8, Int(b[idx]))
        idx += 1
        guard b.count >= idx + wpCount * 8 + 2 else { return nil }
        var wps: [RouteWaypointCoord] = []
        wps.reserveCapacity(wpCount)
        for _ in 0..<wpCount {
            let wLat = Double(readInt32BE(b, offset: idx)) / 1e7
            let wLon = Double(readInt32BE(b, offset: idx + 4)) / 1e7
            wps.append(RouteWaypointCoord(lat: wLat, lon: wLon))
            idx += 8
        }
        let urlLen = Int(readUInt16BE(b, offset: idx))
        idx += 2
        guard b.count >= idx + urlLen else { return nil }
        let sourceUrl = (String(bytes: b[idx..<(idx + urlLen)], encoding: .utf8) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        return DecodedRouteSync(
            action: action,
            routeRevision: rev,
            destLat: destLat,
            destLon: destLon,
            destName: destName,
            waypoints: wps,
            sourceUrl: sourceUrl
        )
    }

    static func encodeAudioBundlePayload(_ frames: [Data]) -> Data {
        let clamped = Array(frames.filter { !$0.isEmpty && $0.count <= 255 }.prefix(4))
        var out = Data()
        out.append(UInt8(clamped.count))
        for f in clamped {
            out.append(UInt8(f.count))
            out.append(f)
        }
        return out
    }

    static func decodeAudioBundlePayload(_ data: Data) -> [Data]? {
        let b = [UInt8](data)
        guard !b.isEmpty else { return nil }
        let count = Int(b[0])
        guard (1...4).contains(count) else { return nil }
        var frames: [Data] = []
        frames.reserveCapacity(count)
        var offset = 1
        for _ in 0..<count {
            guard offset < b.count else { return nil }
            let len = Int(b[offset])
            offset += 1
            guard len > 0, offset + len <= b.count else { return nil }
            frames.append(Data(b[offset..<(offset + len)]))
            offset += len
        }
        return frames
    }

    // MARK: - Big-Endian Helpers
    private static func appendBigEndian<T: FixedWidthInteger>(_ val: T, to data: inout Data) {
        var be = val.bigEndian
        withUnsafeBytes(of: &be) { data.append(contentsOf: $0) }
    }

    private static func readUInt16BE(_ b: [UInt8], offset: Int) -> UInt16 {
        (UInt16(b[offset]) << 8) | UInt16(b[offset + 1])
    }

    private static func readInt16BE(_ b: [UInt8], offset: Int) -> Int16 {
        Int16(bitPattern: readUInt16BE(b, offset: offset))
    }

    private static func readInt32BE(_ b: [UInt8], offset: Int) -> Int32 {
        let u = (UInt32(b[offset]) << 24)
            | (UInt32(b[offset + 1]) << 16)
            | (UInt32(b[offset + 2]) << 8)
            | UInt32(b[offset + 3])
        return Int32(bitPattern: u)
    }

    private static func readInt64BE(_ b: [UInt8], offset: Int) -> Int64 {
        var u: UInt64 = 0
        for i in 0..<8 {
            u = (u << 8) | UInt64(b[offset + i])
        }
        return Int64(bitPattern: u)
    }
}
