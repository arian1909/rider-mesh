package id.touring.ridermesh.navigation

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

/**
 * Self-contained Slippy Map Tile engine (Carto Dark Matter / Positron + OSM fallback)
 * with persistent disk caching and 1-tap corridor pre-fetch for blankspots.
 */
class MapTileCacheManager(context: Context) {
    private val cacheRoot = File(context.applicationContext.cacheDir, "map_tiles_v2").apply { mkdirs() }
    private val memCache = object : LruCache<String, Bitmap>(96) {}
    private val inFlight = Collections.synchronizedSet(HashSet<String>())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun getTileOrFetch(
        zoom: Int,
        x: Int,
        y: Int,
        isDark: Boolean,
        onTileReady: () -> Unit
    ): Bitmap? {
        val style = if (isDark) "dark" else "light"
        val key = "$style/$zoom/${x}_$y"
        memCache.get(key)?.let { return it }

        val file = tileFile(style, zoom, x, y)
        if (file.exists() && file.length() > 100L) {
            val bmp = BitmapFactory.decodeFile(file.absolutePath)
            if (bmp != null) {
                memCache.put(key, bmp)
                return bmp
            }
        }

        if (inFlight.add(key)) {
            scope.launch {
                try {
                    val bmp = downloadAndCacheTile(style, zoom, x, y, isDark)
                    if (bmp != null) {
                        memCache.put(key, bmp)
                        onTileReady()
                    }
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return null
    }

    fun prefetchAreaAround(
        latitude: Double,
        longitude: Double,
        isDark: Boolean,
        onProgress: (done: Int, total: Int) -> Unit,
        onFinished: () -> Unit
    ) {
        scope.launch {
            val style = if (isDark) "dark" else "light"
            val coords = mutableListOf<Triple<Int, Int, Int>>()
            val specs = listOf(12 to 1, 13 to 1, 14 to 2)
            for ((z, radius) in specs) {
                val (cx, cy) = GeoMath.tileXY(latitude, longitude, z)
                val maxIdx = (1 shl z) - 1
                for (dx in -radius..radius) {
                    for (dy in -radius..radius) {
                        val tx = ((cx + dx) % (maxIdx + 1) + (maxIdx + 1)) % (maxIdx + 1)
                        val ty = (cy + dy).coerceIn(0, maxIdx)
                        coords += Triple(z, tx, ty)
                    }
                }
            }
            val total = coords.size
            var done = 0
            onProgress(0, total)
            for ((z, x, y) in coords) {
                val file = tileFile(style, z, x, y)
                if (!file.exists() || file.length() < 100L) {
                    downloadAndCacheTile(style, z, x, y, isDark)?.let { bmp ->
                        memCache.put("$style/$z/${x}_$y", bmp)
                    }
                }
                done++
                onProgress(done, total)
            }
            onFinished()
        }
    }

    fun destroy() {
        scope.cancel()
    }

    private fun tileFile(style: String, z: Int, x: Int, y: Int): File {
        val dir = File(cacheRoot, style).apply { if (!exists()) mkdirs() }
        return File(dir, "${z}_${x}_${y}.png")
    }

    private fun downloadAndCacheTile(style: String, z: Int, x: Int, y: Int, isDark: Boolean): Bitmap? {
        val primaryUrl = if (isDark) {
            "https://a.basemaps.cartocdn.com/dark_all/$z/$x/$y.png"
        } else {
            "https://a.basemaps.cartocdn.com/light_all/$z/$x/$y.png"
        }
        val fallbackUrl = "https://tile.openstreetmap.org/$z/$x/$y.png"

        val bytes = fetchBytes(primaryUrl) ?: fetchBytes(fallbackUrl) ?: return null
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        try {
            tileFile(style, z, x, y).writeBytes(bytes)
        } catch (_: Exception) {
        }
        return bmp
    }

    private fun fetchBytes(urlStr: String): ByteArray? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "KONVOX-Touring/2.0 (ZeroServer-Hybrid)")
            }
            try {
                if (conn.responseCode in 200..299) {
                    conn.inputStream.readBytes()
                } else {
                    null
                }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        }
    }
}
