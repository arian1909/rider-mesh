package id.touring.ridermesh.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.core.content.ContextCompat
import id.touring.ridermesh.model.LocalGpsFix
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Adaptive GNSS/GPS engine: broadcasts every 2.5s while riding (>8 km/h) or moved >=12m,
 * throttling to 8s while parked to conserve battery and mesh airtime.
 */
class ConvoyLocationEngine(
    private val context: Context,
    private val onFixUpdated: (LocalGpsFix) -> Unit,
    private val onBroadcastDue: (LocalGpsFix) -> Unit
) {
    companion object {
        const val MOVING_BROADCAST_INTERVAL_MS = 2_500L
        const val STATIONARY_BROADCAST_INTERVAL_MS = 8_000L
        const val MIN_DISPLACEMENT_M = 12.0
    }

    private val locationManager =
        context.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _latestFix = MutableStateFlow<LocalGpsFix?>(null)
    val latestFix: StateFlow<LocalGpsFix?> = _latestFix.asStateFlow()

    private var isStarted = false
    private var lastBroadcastMs = 0L
    private var lastBroadcastLat = 0.0
    private var lastBroadcastLon = 0.0

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }

        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isStarted) return
        val hasFine = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) return

        val lm = locationManager ?: return
        isStarted = true

        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1_200L,
                    2.0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
            if (lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.NETWORK_PROVIDER,
                    3_000L,
                    5.0f,
                    listener,
                    Looper.getMainLooper()
                )
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                lm.isProviderEnabled(LocationManager.FUSED_PROVIDER)
            ) {
                lm.requestLocationUpdates(
                    LocationManager.FUSED_PROVIDER,
                    1_500L,
                    3.0f,
                    listener,
                    Looper.getMainLooper()
                )
            }

            val seed = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (seed != null) {
                handleLocation(seed)
            }
        } catch (_: Exception) {
            isStarted = false
        }
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        try {
            locationManager?.removeUpdates(listener)
        } catch (_: Exception) {
        }
    }

    private fun handleLocation(loc: Location) {
        val now = System.currentTimeMillis()
        val prev = _latestFix.value
        val speedKmh = if (loc.hasSpeed()) {
            (loc.speed * 3.6f).coerceIn(0f, 280f)
        } else {
            0f
        }
        val heading = if (loc.hasBearing() && loc.bearing != 0f) {
            loc.bearing
        } else if (prev != null && GeoMath.haversineMeters(prev.latitude, prev.longitude, loc.latitude, loc.longitude) >= 4.0) {
            GeoMath.initialBearingDeg(prev.latitude, prev.longitude, loc.latitude, loc.longitude).toFloat()
        } else {
            prev?.headingDeg ?: 0f
        }

        val fix = LocalGpsFix(
            latitude = loc.latitude,
            longitude = loc.longitude,
            speedKmh = speedKmh,
            headingDeg = heading,
            altitudeMeters = loc.altitude.toInt(),
            accuracyMeters = loc.accuracy.toInt().coerceAtLeast(1),
            timestampMs = now
        )
        _latestFix.value = fix
        onFixUpdated(fix)

        val interval = if (speedKmh >= 8f) MOVING_BROADCAST_INTERVAL_MS else STATIONARY_BROADCAST_INTERVAL_MS
        val movedMeters = if (lastBroadcastMs == 0L) 999.0
        else GeoMath.haversineMeters(lastBroadcastLat, lastBroadcastLon, fix.latitude, fix.longitude)

        if (now - lastBroadcastMs >= interval || movedMeters >= MIN_DISPLACEMENT_M) {
            lastBroadcastMs = now
            lastBroadcastLat = fix.latitude
            lastBroadcastLon = fix.longitude
            onBroadcastDue(fix)
        }
    }
}
