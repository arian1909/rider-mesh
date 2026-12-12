package id.touring.ridermesh.model

import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import java.security.MessageDigest
import java.util.Locale

data class ConvoyConfig(
    val convoyId: String,
    val convoyName: String,
    val pinCode: String,
    val isCreator: Boolean = false,
    val preferJoinExistingFirst: Boolean = false
) {
    val isPinProtected: Boolean get() = pinCode.isNotBlank()
    val pinVerifier: String get() = computePinVerifier(convoyId, pinCode)

    fun toQrPayload(): String = "KONVOX|2|$convoyId|$convoyName|$pinCode"

    companion object {
        fun computePinVerifier(convoyId: String, pinCode: String): String {
            val normalizedPin = pinCode.trim()
            val raw = "RM-V1:${convoyId.uppercase(Locale.US)}:$normalizedPin"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.take(4).joinToString("") { "%02x".format(it) }
        }

        fun fromQrPayload(payload: String): ConvoyConfig? {
            val parts = payload.trim().split("|")
            if (parts.size < 5 || (parts[0] != "KONVOX" && parts[0] != "RIDERMESH")) return null
            val id = parts[2].trim()
            val name = parts[3].trim().ifBlank { "Touring" }
            val pin = parts[4].trim()
            if (id.isBlank()) return null
            return ConvoyConfig(convoyId = id, convoyName = name, pinCode = pin)
        }
    }
}

data class DiscoveredConvoy(
    val convoyId: String,
    val convoyName: String,
    val sampleRiderName: String,
    val pinVerifier: String,
    val requiresPin: Boolean,
    val lastSeenMs: Long
)

enum class PeerConnectionState {
    DIRECT_1_HOP,
    RELAYED_MULTI_HOP,
    INTERNET_RELAY_ONLY,
    OUT_OF_RANGE_WAITING
}

data class LocalGpsFix(
    val latitude: Double,
    val longitude: Double,
    val speedKmh: Float = 0f,
    val headingDeg: Float = 0f,
    val altitudeMeters: Int = 0,
    val accuracyMeters: Int = 10,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class WaypointCategory(
    val code: Byte,
    val iconKind: KonvoxIconKind
) {
    POTHOLE(code = 1, iconKind = KonvoxIconKind.HAZARD_TRIANGLE),
    SLIPPERY_GRAVEL(code = 2, iconKind = KonvoxIconKind.HAZARD_TRIANGLE),
    ROAD_CLOSED(code = 3, iconKind = KonvoxIconKind.PULL_OVER),
    REGROUP_POINT(code = 4, iconKind = KonvoxIconKind.REGROUP_FLAG);

    val isHazard: Boolean get() = this != REGROUP_POINT

    fun label(strings: AppStrings): String = when (this) {
        POTHOLE -> strings.hazardPotholeLabel
        SLIPPERY_GRAVEL -> strings.hazardGravelLabel
        ROAD_CLOSED -> strings.hazardClosedLabel
        REGROUP_POINT -> strings.regroupPointLabel
    }

    companion object {
        fun fromCode(code: Byte): WaypointCategory? = entries.find { it.code == code }
    }
}

data class ConvoyWaypoint(
    val waypointId: Int,
    val originNodeId: String,
    val senderName: String,
    val category: WaypointCategory,
    val latitude: Double,
    val longitude: Double,
    val headingDeg: Float?,
    val ttlMinutes: Int,
    val createdAtEpochSec: Long,
    val label: String = "",
    val confirmCount: Int = 1
)

enum class SosStateType(val code: Byte) {
    AUTO_CRASH(1),
    MANUAL_SOS(2),
    CANCELLED_OK(3);

    companion object {
        fun fromCode(code: Byte): SosStateType? = entries.find { it.code == code }
    }
}

data class SosAlertEvent(
    val originNodeId: String,
    val senderName: String,
    val state: SosStateType,
    val latitude: Double,
    val longitude: Double,
    val peakGForce: Float,
    val preImpactSpeedKmh: Int,
    val batteryPercent: Int,
    val timestampEpochSec: Long,
    val medicalTag: String = ""
)

enum class RiderStatusType(
    val code: Byte,
    val iconKind: KonvoxIconKind
) {
    FUEL_STOP(code = 1, iconKind = KonvoxIconKind.FUEL_NOZZLE),
    TRAFFIC_HOLD(code = 2, iconKind = KonvoxIconKind.TRAFFIC_SIGNAL),
    BIKE_CHECK(code = 3, iconKind = KonvoxIconKind.WRENCH_CHECK),
    RIDE_TO_REGROUP(code = 4, iconKind = KonvoxIconKind.REGROUP_FLAG);

    fun buttonLabel(strings: AppStrings): String = when (this) {
        FUEL_STOP -> strings.statusFuelBtn
        TRAFFIC_HOLD -> strings.statusTrafficBtn
        BIKE_CHECK -> strings.statusCheckBtn
        RIDE_TO_REGROUP -> strings.statusRegroupBtn
    }

    fun spokenText(strings: AppStrings): String = when (this) {
        FUEL_STOP -> strings.statusFuelSpoken
        TRAFFIC_HOLD -> strings.statusTrafficSpoken
        BIKE_CHECK -> strings.statusCheckSpoken
        RIDE_TO_REGROUP -> strings.statusRegroupSpoken
    }

    companion object {
        fun fromCode(code: Byte): RiderStatusType? = entries.find { it.code == code }
    }
}

data class RiderStatusBanner(
    val originNodeId: String,
    val senderName: String,
    val status: RiderStatusType,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val timestampMs: Long = System.currentTimeMillis()
)

data class RiderPeer(
    val nodeId: String,
    val displayName: String,
    val bikeLabel: String = "",
    val hopCount: Int = 1,
    val viaPeerName: String? = null,
    val rttMs: Int = 0,
    val batteryPercent: Int = 100,
    val audioGear: String = "TWS/BT",
    val isSpeaking: Boolean = false,
    val isMuted: Boolean = false,
    val connectionState: PeerConnectionState = PeerConnectionState.DIRECT_1_HOP,
    val lastSeenMs: Long = System.currentTimeMillis(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val speedKmh: Float = 0f,
    val headingDeg: Float = 0f,
    val altitudeMeters: Int = 0,
    val lastGpsUpdateMs: Long = 0L,
    val isLastSeenPinFrozen: Boolean = false,
    val latestStatus: RiderStatusType? = null,
    val isRoadCaptain: Boolean = false
)

enum class QuickAlertType(
    val code: Byte,
    val iconKind: KonvoxIconKind
) {
    WAIT_FOR_ME(code = 1, iconKind = KonvoxIconKind.WAIT_CLOCK),
    HAZARD_AHEAD(code = 2, iconKind = KonvoxIconKind.HAZARD_TRIANGLE),
    NEED_FUEL(code = 3, iconKind = KonvoxIconKind.FUEL_NOZZLE),
    PULL_OVER(code = 4, iconKind = KonvoxIconKind.PULL_OVER);

    fun buttonLabel(strings: AppStrings): String = when (this) {
        WAIT_FOR_ME -> strings.alertWaitBtn
        HAZARD_AHEAD -> strings.alertHazardBtn
        NEED_FUEL -> strings.alertFuelBtn
        PULL_OVER -> strings.alertPullOverBtn
    }

    fun spokenAnnouncement(strings: AppStrings): String = when (this) {
        WAIT_FOR_ME -> strings.alertWaitSpoken
        HAZARD_AHEAD -> strings.alertHazardSpoken
        NEED_FUEL -> strings.alertFuelSpoken
        PULL_OVER -> strings.alertPullOverSpoken
    }

    companion object {
        fun fromCode(code: Byte): QuickAlertType? = entries.find { it.code == code }
    }
}

data class IncomingQuickAlert(
    val id: Long = System.currentTimeMillis(),
    val senderName: String,
    val alertType: QuickAlertType,
    val timestampMs: Long = System.currentTimeMillis()
)

enum class NoticeTone {
    INFO,
    LIVE,
    AMBER,
    DANGER
}

data class ActionNoticeBanner(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val subtitle: String = "",
    val iconKind: KonvoxIconKind = KonvoxIconKind.TACTICAL_MAP,
    val tone: NoticeTone = NoticeTone.INFO
)
