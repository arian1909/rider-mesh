package id.touring.ridermesh.system

import android.content.Context
import android.os.Build
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppThemeMode
import java.util.UUID

/**
 * Lightweight zero-config persistence including Language (ID/EN) and Theme (System/Light/Dark).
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

    var hasDismissedOemHint: Boolean
        get() = prefs.getBoolean("dismissed_oem_hint", false)
        set(value) {
            prefs.edit().putBoolean("dismissed_oem_hint", value).apply()
        }

    fun saveLastConvoy(config: ConvoyConfig) {
        prefs.edit()
            .putString("last_convoy_id", config.convoyId)
            .putString("last_convoy_name", config.convoyName)
            .putString("last_convoy_pin", config.pinCode)
            .apply()
    }

    fun loadLastConvoy(): ConvoyConfig? {
        val id = prefs.getString("last_convoy_id", null) ?: return null
        val name = prefs.getString("last_convoy_name", "Touring") ?: "Touring"
        val pin = prefs.getString("last_convoy_pin", "") ?: ""
        return ConvoyConfig(convoyId = id, convoyName = name, pinCode = pin)
    }
}
