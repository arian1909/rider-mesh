package id.touring.ridermesh.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import id.touring.ridermesh.ui.i18n.AppLanguage

data class OemBatteryGuide(
    val brandName: String,
    val shortTitleId: String,
    val stepsInstructionId: String,
    val shortTitleEn: String,
    val stepsInstructionEn: String
) {
    fun title(lang: AppLanguage): String =
        if (lang == AppLanguage.INDONESIAN) shortTitleId else shortTitleEn

    fun steps(lang: AppLanguage): String =
        if (lang == AppLanguage.INDONESIAN) stepsInstructionId else stepsInstructionEn
}

data class ReadinessSnapshot(
    val missingPermissions: List<String>,
    val isWifiEnabled: Boolean,
    val isBluetoothEnabled: Boolean,
    val isLocationEnabled: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val oemGuide: OemBatteryGuide
) {
    val allPermissionsGranted: Boolean get() = missingPermissions.isEmpty()
    val allRadiosReady: Boolean get() = isWifiEnabled && isBluetoothEnabled && isLocationEnabled
    val isFullyReadyForRide: Boolean
        get() = allPermissionsGranted && allRadiosReady && isIgnoringBatteryOptimizations
    val canStartMeshMinimum: Boolean
        get() = allPermissionsGranted && allRadiosReady
}

object SystemReadinessManager {

    fun requiredRuntimePermissions(): List<String> {
        val list = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            list += Manifest.permission.BLUETOOTH_SCAN
            list += Manifest.permission.BLUETOOTH_ADVERTISE
            list += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list += Manifest.permission.NEARBY_WIFI_DEVICES
            list += Manifest.permission.POST_NOTIFICATIONS
        }
        return list.distinct()
    }

    fun inspect(context: Context): ReadinessSnapshot {
        val appCtx = context.applicationContext
        val missingPerms = requiredRuntimePermissions().filter { perm ->
            ContextCompat.checkSelfPermission(appCtx, perm) != PackageManager.PERMISSION_GRANTED
        }

        val wifiManager = appCtx.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val wifiOn = try {
            wifiManager?.isWifiEnabled == true
        } catch (_: Exception) {
            true
        }

        val btManager = appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val btOn = try {
            btManager?.adapter?.isEnabled == true
        } catch (_: Exception) {
            true
        }

        val locManager = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        val locOn = try {
            locManager?.let { LocationManagerCompat.isLocationEnabled(it) } ?: true
        } catch (_: Exception) {
            true
        }

        val powerManager = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryUnlocked = try {
            powerManager?.isIgnoringBatteryOptimizations(appCtx.packageName) == true
        } catch (_: Exception) {
            false
        }

        return ReadinessSnapshot(
            missingPermissions = missingPerms,
            isWifiEnabled = wifiOn,
            isBluetoothEnabled = btOn,
            isLocationEnabled = locOn,
            isIgnoringBatteryOptimizations = batteryUnlocked,
            oemGuide = detectOemGuide()
        )
    }

    @SuppressLint("BatteryLife")
    fun buildIgnoreBatteryOptimizationIntent(context: Context): Intent {
        return Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildWifiToggleIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun buildBluetoothSettingsIntent(): Intent {
        return Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildLocationSettingsIntent(): Intent {
        return Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun openOemBackgroundSettings(context: Context) {
        val mfg = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        val candidateIntents = mutableListOf<Intent>()

        when {
            "xiaomi" in mfg || "redmi" in mfg || "poco" in mfg -> {
                candidateIntents += Intent().apply {
                    component = ComponentName(
                        "com.miui.securitycenter",
                        "com.miui.permcenter.autostart.AutoStartManagementActivity"
                    )
                }
            }
            "oppo" in mfg || "realme" in mfg || "oneplus" in mfg -> {
                candidateIntents += Intent().apply {
                    component = ComponentName(
                        "com.coloros.safecenter",
                        "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                    )
                }
            }
            "vivo" in mfg || "iqoo" in mfg -> {
                candidateIntents += Intent().apply {
                    component = ComponentName(
                        "com.vivo.permissionmanager",
                        "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                    )
                }
            }
        }

        candidateIntents += Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
        }

        for (intent in candidateIntents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private fun detectOemGuide(): OemBatteryGuide {
        val raw = "${Build.MANUFACTURER} ${Build.BRAND}".lowercase()
        return when {
            "xiaomi" in raw || "redmi" in raw || "poco" in raw -> OemBatteryGuide(
                brandName = "Xiaomi / Redmi / POCO",
                shortTitleId = "Tips MIUI / HyperOS",
                stepsInstructionId = "Aktifkan 'Mulai Otomatis (Autostart)' dan set Penghemat Baterai ke 'Tanpa Pembatasan' agar interkom tetap aktif saat layar mati.",
                shortTitleEn = "MIUI / HyperOS Tip",
                stepsInstructionEn = "Enable 'Autostart' and set Battery Saver to 'No Restrictions' so the mesh intercom stays alive while locked."
            )
            "samsung" in raw -> OemBatteryGuide(
                brandName = "Samsung Galaxy",
                shortTitleId = "Tips One UI",
                stepsInstructionId = "Di Info Aplikasi → Baterai, pilih 'Tidak Dibatasi (Unrestricted)' agar sinyal mesh selalu stabil.",
                shortTitleEn = "One UI Tip",
                stepsInstructionEn = "In App Info → Battery, choose 'Unrestricted' so background mesh voice never sleeps."
            )
            "oppo" in raw || "realme" in raw || "oneplus" in raw -> OemBatteryGuide(
                brandName = "OPPO / Realme / OnePlus",
                shortTitleId = "Tips ColorOS / RealmeUI",
                stepsInstructionId = "Di Info Aplikasi → Penggunaan Baterai, aktifkan 'Izinkan Aktivitas Latar Belakang' & 'Mulai Otomatis'.",
                shortTitleEn = "ColorOS / RealmeUI Tip",
                stepsInstructionEn = "In App Info → Battery Usage, enable 'Allow Background Activity' & 'Auto-launch'."
            )
            "vivo" in raw || "iqoo" in raw -> OemBatteryGuide(
                brandName = "Vivo / iQOO",
                shortTitleId = "Tips FuntouchOS / OriginOS",
                stepsInstructionId = "Di Info Aplikasi → Baterai, izinkan 'Konsumsi Daya Latar Belakang Tinggi' agar koneksi tetap stabil.",
                shortTitleEn = "FuntouchOS / OriginOS Tip",
                stepsInstructionEn = "In App Info → Battery, enable 'High Background Power Usage' to keep peer connections stable."
            )
            "asus" in raw -> OemBatteryGuide(
                brandName = "ASUS",
                shortTitleId = "Tips ASUS",
                stepsInstructionId = "Pastikan RiderMesh diizinkan pada Auto-start Manager selama perjalanan.",
                shortTitleEn = "ASUS Tip",
                stepsInstructionEn = "Allow RiderMesh in Auto-start Manager so background voice stays continuous."
            )
            else -> OemBatteryGuide(
                brandName = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
                shortTitleId = "Tips Anti-Mati Layar Terkunci",
                stepsInstructionId = "Pastikan Kunci Baterai Anti-Mati aktif dan hindari Mode Hemat Daya Ekstrem saat riding.",
                shortTitleEn = "Screen-Off Reliability Tip",
                stepsInstructionEn = "Keep Background Anti-Kill Lock active and avoid Extreme Battery Saver while riding."
            )
        }
    }
}
