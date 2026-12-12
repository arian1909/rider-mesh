import CryptoKit
import Foundation

struct ConvoyConfig: Codable, Equatable, Hashable {
    let convoyId: String
    let convoyName: String
    let pinCode: String
    var isCreator: Bool = false

    var isPinProtected: Bool {
        !pinCode.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    var pinVerifier: String {
        Self.computePinVerifier(convoyId: convoyId, pinCode: pinCode)
    }

    func toQrPayload() -> String {
        "KONVOX|2|\(convoyId)|\(convoyName)|\(pinCode)"
    }

    static func computePinVerifier(convoyId: String, pinCode: String) -> String {
        let normalizedPin = pinCode.trimmingCharacters(in: .whitespacesAndNewlines)
        let raw = "RM-V1:\(convoyId.uppercased()):\(normalizedPin)"
        let digest = SHA256.hash(data: Data(raw.utf8))
        return digest.prefix(4).map { String(format: "%02x", $0) }.joined()
    }

    static func fromQrPayload(_ payload: String) -> ConvoyConfig? {
        let parts = payload.trimmingCharacters(in: .whitespacesAndNewlines)
            .split(separator: "|", omittingEmptySubsequences: false)
            .map(String.init)
        guard parts.count >= 5, (parts[0] == "KONVOX" || parts[0] == "RIDERMESH") else { return nil }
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
    case internetRelayOnly = 2
    case outOfRangeWaiting = 3

    static func < (lhs: PeerConnectionState, rhs: PeerConnectionState) -> Bool {
        lhs.rawValue < rhs.rawValue
    }
}

struct LocalGpsFix: Equatable {
    let latitude: Double
    let longitude: Double
    var speedKmh: Double = 0
    var headingDeg: Double = 0
    var altitudeMeters: Int = 0
    var accuracyMeters: Int = 10
    var timestampMs: Int64 = 0
}

enum WaypointCategory: UInt8, CaseIterable, Identifiable {
    case pothole = 1
    case slipperyGravel = 2
    case roadClosed = 3
    case regroupPoint = 4

    var id: UInt8 { rawValue }
    var isHazard: Bool { self != .regroupPoint }

    var iconKind: KonvoxIconKind {
        switch self {
        case .pothole, .slipperyGravel: return .hazardTriangle
        case .roadClosed: return .pullOver
        case .regroupPoint: return .regroupFlag
        }
    }

    func label(_ s: AppStrings) -> String {
        switch self {
        case .pothole: return s.hazardPotholeLabel
        case .slipperyGravel: return s.hazardGravelLabel
        case .roadClosed: return s.hazardClosedLabel
        case .regroupPoint: return s.regroupPointLabel
        }
    }
}

struct ConvoyWaypoint: Identifiable, Equatable {
    var id: Int { waypointId }
    let waypointId: Int
    let originNodeId: String
    let senderName: String
    let category: WaypointCategory
    let latitude: Double
    let longitude: Double
    let headingDeg: Double?
    let ttlMinutes: Int
    let createdAtEpochSec: Int64
    var label: String = ""
    var confirmCount: Int = 1
}

enum SosStateType: UInt8 {
    case autoCrash = 1
    case manualSos = 2
    case cancelledOk = 3
}

struct SosAlertEvent: Equatable {
    let originNodeId: String
    let senderName: String
    let state: SosStateType
    let latitude: Double
    let longitude: Double
    let peakGForce: Double
    let preImpactSpeedKmh: Int
    let batteryPercent: Int
    let timestampEpochSec: Int64
    var medicalTag: String = ""
}

enum RiderStatusType: UInt8, CaseIterable, Identifiable {
    case fuelStop = 1
    case trafficHold = 2
    case bikeCheck = 3
    case rideToRegroup = 4

    var id: UInt8 { rawValue }

    var iconKind: KonvoxIconKind {
        switch self {
        case .fuelStop: return .fuelNozzle
        case .trafficHold: return .trafficSignal
        case .bikeCheck: return .wrenchCheck
        case .rideToRegroup: return .regroupFlag
        }
    }

    func buttonLabel(_ s: AppStrings) -> String {
        switch self {
        case .fuelStop: return s.statusFuelBtn
        case .trafficHold: return s.statusTrafficBtn
        case .bikeCheck: return s.statusCheckBtn
        case .rideToRegroup: return s.statusRegroupBtn
        }
    }

    func spokenText(_ s: AppStrings) -> String {
        switch self {
        case .fuelStop: return s.statusFuelSpoken
        case .trafficHold: return s.statusTrafficSpoken
        case .bikeCheck: return s.statusCheckSpoken
        case .rideToRegroup: return s.statusRegroupSpoken
        }
    }
}

struct RiderStatusBanner: Equatable {
    let originNodeId: String
    let senderName: String
    let status: RiderStatusType
    let latitude: Double?
    let longitude: Double?
    let timestampMs: Int64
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
    var latitude: Double? = nil
    var longitude: Double? = nil
    var speedKmh: Double = 0
    var headingDeg: Double = 0
    var altitudeMeters: Int = 0
    var lastGpsUpdateMs: Int64 = 0
    var isLastSeenPinFrozen: Bool = false
    var latestStatus: RiderStatusType? = nil
    var isRoadCaptain: Bool = false
}

enum QuickAlertType: UInt8, CaseIterable, Identifiable {
    case waitForMe = 1
    case hazardAhead = 2
    case needFuel = 3
    case pullOver = 4

    var id: UInt8 { rawValue }

    var iconKind: KonvoxIconKind {
        switch self {
        case .waitForMe: return .waitClock
        case .hazardAhead: return .hazardTriangle
        case .needFuel: return .fuelNozzle
        case .pullOver: return .pullOver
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

enum NoticeTone: Equatable {
    case info
    case live
    case amber
    case danger
}

struct ActionNoticeBanner: Identifiable, Equatable {
    let id: Int64
    let title: String
    var subtitle: String = ""
    var iconKind: KonvoxIconKind = .tacticalMap
    var tone: NoticeTone = .info
}
