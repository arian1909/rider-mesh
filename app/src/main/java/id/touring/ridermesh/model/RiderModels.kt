package id.touring.ridermesh.model

import id.touring.ridermesh.ui.i18n.AppStrings
import java.security.MessageDigest
import java.util.Locale

data class ConvoyConfig(
    val convoyId: String,
    val convoyName: String,
    val pinCode: String
) {
    val isPinProtected: Boolean get() = pinCode.isNotBlank()
    val pinVerifier: String get() = computePinVerifier(convoyId, pinCode)

    fun toQrPayload(): String = "RIDERMESH|1|$convoyId|$convoyName|$pinCode"

    companion object {
        fun computePinVerifier(convoyId: String, pinCode: String): String {
            val normalizedPin = pinCode.trim()
            val raw = "RM-V1:${convoyId.uppercase(Locale.US)}:$normalizedPin"
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.take(4).joinToString("") { "%02x".format(it) }
        }

        fun fromQrPayload(payload: String): ConvoyConfig? {
            val parts = payload.trim().split("|")
            if (parts.size < 5 || parts[0] != "RIDERMESH") return null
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
    OUT_OF_RANGE_WAITING
}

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
    val lastSeenMs: Long = System.currentTimeMillis()
)

enum class QuickAlertType(
    val code: Byte,
    val emoji: String
) {
    WAIT_FOR_ME(code = 1, emoji = "⏳"),
    HAZARD_AHEAD(code = 2, emoji = "⚠️"),
    NEED_FUEL(code = 3, emoji = "⛽"),
    PULL_OVER(code = 4, emoji = "🛑");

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
