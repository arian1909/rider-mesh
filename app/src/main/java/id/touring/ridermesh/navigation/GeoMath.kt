package id.touring.ridermesh.navigation

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

object GeoMath {
    private const val EARTH_RADIUS_M = 6_371_000.0
    const val TILE_SIZE_PX = 256.0

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val rLat1 = Math.toRadians(lat1)
        val rLat2 = Math.toRadians(lat2)
        val sinLat = sin(dLat / 2.0)
        val sinLon = sin(dLon / 2.0)
        val a = sinLat * sinLat + cos(rLat1) * cos(rLat2) * sinLon * sinLon
        val c = 2.0 * atan2(sqrt(a), sqrt((1.0 - a).coerceAtLeast(0.0)))
        return EARTH_RADIUS_M * c
    }

    fun initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val deg = Math.toDegrees(atan2(y, x))
        return (deg + 360.0) % 360.0
    }

    fun smallestAngleDiffDeg(a: Double, b: Double): Double {
        var diff = abs(a - b) % 360.0
        if (diff > 180.0) diff = 360.0 - diff
        return diff
    }

    fun formatDistance(meters: Double): String {
        val rounded = meters.coerceAtLeast(0.0).toInt()
        return if (rounded < 1000) {
            "$rounded m"
        } else {
            String.format(java.util.Locale.US, "%.1f km", meters / 1000.0)
        }
    }

    fun latLonToWorldPixel(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-85.0511, 85.0511)
        val latRad = Math.toRadians(clampedLat)
        val n = (1 shl zoom).toDouble()
        val x = ((lon + 180.0) / 360.0) * n * TILE_SIZE_PX
        val y = ((1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0) * n * TILE_SIZE_PX
        return x to y
    }

    fun tileXY(lat: Double, lon: Double, zoom: Int): Pair<Int, Int> {
        val (px, py) = latLonToWorldPixel(lat, lon, zoom)
        val maxTile = (1 shl zoom) - 1
        val tx = floor(px / TILE_SIZE_PX).toInt().coerceIn(0, maxTile)
        val ty = floor(py / TILE_SIZE_PX).toInt().coerceIn(0, maxTile)
        return tx to ty
    }
}
