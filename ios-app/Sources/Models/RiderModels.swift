import CryptoKit
import Foundation

struct ConvoyConfig: Codable, Equatable, Hashable {
    let convoyId: String
    let convoyName: String
    let pinCode: String

    var isPinProtected: Bool {
        !pinCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var pinVerifier: String {
        Self.computePinVerifier(convoyId: convoyId, pinCode: pinCode)
    }

    func toQrPayload() -> String {
        "RIDERMESH|1|\(convoyId)|\(convoyName)|\(pinCode)"
    }

    static func computePinVerifier(convoyId: String, pinCode: String) -> String {
        let normalizedPin = pinCode.trimmingCharacters(in: .whitespacesAndNewlines)
        let raw = "RM-V1:\(convoyId.uppercased()):\(normalizedPin)"
        let digest = SHA256.hash(data: Data(raw.utf8))
        return digest.prefix(4).map { String(format: "%02x", $0) }.joined()
    }

    static func fromQrPayload(_ payload: String) -> ConvoyConfig? {
        let parts = payload.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: "|", omittingEmptySubsequences: false).map(String.init)
        guard parts.count >= 5, parts[0] == "RIDERMESH" else { return nil }
        let id = parts[2].trimmingCharacters(in: .whitespacesAndNewlines)
        guard !id.isEmpty else { return nil }
        let name = parts[3].trimmingCharacters(in: .whitespacesAndNewlines)
        let pin = parts[4].trimmingCharacters(in: .whitespacesAndNewlines)
        return ConvoyConfig(convoyId: id, convoyName: name.isEmpty ? "Touring" : name, pinCode: pin)
    }
}

struct DiscoveredConvoy: Identifiable, Equatable {
    var id: String { convoyId.uppercased() }
    let convoyId: String
    let convoyName: String
    let sampleRiderName: String
    let pinVerifier: String
    let requiresPin: Bool
    let lastSeenMs: Int64
}

enum PeerConnectionState: Int, Comparable {
    case direct1Hop = 0
    case relayedMultiHop = 1
    case outOfRangeWaiting = 2

    static func < (lhs: PeerConnectionState, rhs: PeerConnectionState) -> Bool {
        lhs.rawValue < rhs.rawValue
    }
}

struct RiderPeer: Identifiable, Equatable {
    var id: String { nodeId }
    let nodeId: String
    var displayName: String
    var bikeLabel: String = ""
    var hopCount: Int = 1
    var viaPeerName: String? = nil
    var rttMs: Int = 0
    var batteryPercent: Int = 100
    var audioGear: String = "AirPods/BT"
    var isSpeaking: Bool = false
    var isMuted: Bool = false
    var connectionState: PeerConnectionState = .direct1Hop
    var lastSeenMs: Int64 = 0
}

enum QuickAlertType: UInt8, CaseIterable, Identifiable {
    case waitForMe = 1
    case hazardAhead = 2
    case needFuel = 3
    case pullOver = 4

    var id: UInt8 { rawValue }

    var emoji: String {
        switch self {
        case .waitForMe: return "⏳"
        case .hazardAhead: return "⚠️"
        case .needFuel: return "⛽"
        case .pullOver: return "🛑"
        }
    }

    func buttonLabel(_ s: AppStrings) -> String {
        switch self {
        case .waitForMe: return s.alertWaitBtn
        case .hazardAhead: return s.alertHazardBtn
        case .needFuel: return s.alertFuelBtn
        case .pullOver: return s.alertPullOverBtn
        }
    }

    func spokenAnnouncement(_ s: AppStrings) -> String {
        switch self {
        case .waitForMe: return s.alertWaitSpoken
        case .hazardAhead: return s.alertHazardSpoken
        case .needFuel: return s.alertFuelSpoken
        case .pullOver: return s.alertPullOverSpoken
        }
    }
}

struct IncomingQuickAlert: Identifiable, Equatable {
    let id: Int64
    let senderName: String
    let alertType: QuickAlertType
    let timestampMs: Int64
}
