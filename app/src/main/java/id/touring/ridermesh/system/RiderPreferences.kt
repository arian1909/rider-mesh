package id.touring.ridermesh.system

import android.content.Context
import android.os.Build
import id.touring.ridermesh.auth.AuthSession
import id.touring.ridermesh.auth.RiderRegistrationProfile
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppThemeMode
import java.util.UUID

/**
 * Offline-first preferences for Language (ID/EN), Theme (System/Light/Dark),
 * Supabase auth session, rider registration profile, and safety toggles.
 */
class RiderPreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ridermesh_prefs", Context.MODE_PRIVATE)

    val nodeId: String
        get() {
            val existing = prefs.getString("node_id", null)
            if (!existing.isNullOrBlank() && existing.length == 8) return existing
            val generated = UUID.randomUUID().toString().replace("-", "").lowercase().take(8)
            prefs.edit().putString("node_id", generated).apply()
            return generated
        }

    var riderName: String
        get() {
            val saved = prefs.getString("rider_name", null)
            if (!saved.isNullOrBlank()) return saved
            val modelShort = Build.MODEL?.trim()?.take(12)?.ifBlank { "Motor" } ?: "Motor"
            return "Rider $modelShort"
        }
        set(value) {
            prefs.edit().putString("rider_name", value.trim().ifBlank { "Rider" }).apply()
        }

    var bikeLabel: String
        get() = prefs.getString("bike_label", "") ?: ""
        set(value) {
            prefs.edit().putString("bike_label", value.trim()).apply()
        }

    var bloodType: String
        get() = prefs.getString("blood_type", "-") ?: "-"
        set(value) {
            prefs.edit().putString("blood_type", value.trim().ifBlank { "-" }).apply()
        }

    var emergencyContact: String
        get() = prefs.getString("emergency_contact", "") ?: ""
        set(value) {
            prefs.edit().putString("emergency_contact", value.trim()).apply()
        }

    val medicalSosTag: String
        get() {
            val parts = mutableListOf<String>()
            if (bloodType.isNotBlank() && bloodType != "-") parts += "Gol.$bloodType"
            if (emergencyContact.isNotBlank()) parts += emergencyContact
            return parts.joinToString(" ").take(24)
        }

    var language: AppLanguage
        get() = AppLanguage.fromCode(prefs.getString("app_language", null))
        set(value) {
            prefs.edit().putString("app_language", value.code).apply()
        }

    var themeMode: AppThemeMode
        get() = AppThemeMode.fromKey(prefs.getString("app_theme_mode", AppThemeMode.SYSTEM.storageKey))
        set(value) {
            prefs.edit().putString("app_theme_mode", value.storageKey).apply()
        }

    var voiceAlertsEnabled: Boolean
        get() = prefs.getBoolean("voice_alerts_enabled", true)
        set(value) {
            prefs.edit().putBoolean("voice_alerts_enabled", value).apply()
        }

    var twsButtonMuteEnabled: Boolean
        get() = prefs.getBoolean("tws_button_mute_enabled", true)
        set(value) {
            prefs.edit().putBoolean("tws_button_mute_enabled", value).apply()
        }

    var crashDetectionEnabled: Boolean
        get() = prefs.getBoolean("crash_detection_enabled", true)
        set(value) {
            prefs.edit().putBoolean("crash_detection_enabled", value).apply()
        }

    var hybridRelayEnabled: Boolean
        get() = prefs.getBoolean("hybrid_relay_enabled", true)
        set(value) {
            prefs.edit().putBoolean("hybrid_relay_enabled", value).apply()
        }

    var forceVoiceRelay4g: Boolean
        get() = prefs.getBoolean("force_voice_relay_4g", false)
        set(value) {
            prefs.edit().putBoolean("force_voice_relay_4g", value).apply()
        }

    var hasDismissedOemHint: Boolean
        get() = prefs.getBoolean("dismissed_oem_hint", false)
        set(value) {
            prefs.edit().putBoolean("dismissed_oem_hint", value).apply()
        }

    var hasCompletedRegistration: Boolean
        get() = prefs.getBoolean("has_completed_registration", false)
        set(value) {
            prefs.edit().putBoolean("has_completed_registration", value).apply()
        }

    var isGuestMode: Boolean
        get() = prefs.getBoolean("is_guest_mode", false)
        set(value) {
            prefs.edit().putBoolean("is_guest_mode", value).apply()
        }

    var pendingPkceVerifier: String?
        get() = prefs.getString("pending_pkce_verifier", null)
        set(value) {
            prefs.edit().putString("pending_pkce_verifier", value).apply()
        }

    fun saveAuthSession(session: AuthSession) {
        prefs.edit()
            .putString("auth_uid", session.userId)
            .putString("auth_email", session.email)
            .putString("auth_access_token", session.accessToken)
            .putString("auth_refresh_token", session.refreshToken)
            .putString("auth_provider", session.authProvider)
            .putLong("auth_expires_at", session.expiresAtEpochSec)
            .putBoolean("is_guest_mode", false)
            .apply()
    }

    fun loadAuthSession(): AuthSession? {
        val uid = prefs.getString("auth_uid", null) ?: return null
        val token = prefs.getString("auth_access_token", null) ?: return null
        return AuthSession(
            userId = uid,
            email = prefs.getString("auth_email", "") ?: "",
            accessToken = token,
            refreshToken = prefs.getString("auth_refresh_token", "") ?: "",
            authProvider = prefs.getString("auth_provider", "email") ?: "email",
            expiresAtEpochSec = prefs.getLong("auth_expires_at", 0L)
        )
    }

    fun saveRegistrationProfile(profile: RiderRegistrationProfile) {
        riderName = profile.displayName
        bikeLabel = profile.bikeModel
        bloodType = profile.bloodType
        emergencyContact = profile.emergencyContact
        hasCompletedRegistration = true
        prefs.edit().putString("auth_email", profile.email).apply()
    }

    fun clearAuthAndRegistration() {
        prefs.edit()
            .remove("auth_uid")
            .remove("auth_email")
            .remove("auth_access_token")
            .remove("auth_refresh_token")
            .remove("auth_provider")
            .remove("auth_expires_at")
            .remove("pending_pkce_verifier")
            .putBoolean("has_completed_registration", false)
            .putBoolean("is_guest_mode", false)
            .apply()
    }

    fun saveLastConvoy(config: ConvoyConfig) {
        prefs.edit()
            .putString("last_convoy_id", config.convoyId)
            .putString("last_convoy_name", config.convoyName)
            .putString("last_convoy_pin", config.pinCode)
            .putBoolean("last_convoy_creator", config.isCreator)
            .apply()
    }

    fun loadLastConvoy(): ConvoyConfig? {
        val id = prefs.getString("last_convoy_id", null) ?: return null
        val name = prefs.getString("last_convoy_name", "Touring") ?: "Touring"
        val pin = prefs.getString("last_convoy_pin", "") ?: ""
        val isCreator = prefs.getBoolean("last_convoy_creator", false)
        return ConvoyConfig(convoyId = id, convoyName = name, pinCode = pin, isCreator = isCreator)
    }
}
