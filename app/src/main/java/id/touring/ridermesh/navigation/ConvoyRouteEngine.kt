package id.touring.ridermesh.navigation

import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.ui.i18n.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class NavGeoPoint(
    val latitude: Double,
    val longitude: Double
)

data class NavRouteStep(
    val instructionId: String,
    val instructionEn: String,
    val maneuverType: String,
    val maneuverModifier: String?,
    val roadName: String,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val location: NavGeoPoint
)

data class ActiveNavRouteState(
    val destinationName: String,
    val destination: NavGeoPoint,
    val waypoints: List<NavGeoPoint> = emptyList(),
    val polyline: List<NavGeoPoint> = emptyList(),
    val steps: List<NavRouteStep> = emptyList(),
    val currentStepIndex: Int = 0,
    val nextInstruction: String = "",
    val nextManeuverType: String = "straight",
    val nextManeuverModifier: String? = null,
    val distanceToNextTurnMeters: Double = 0.0,
    val remainingDistanceMeters: Double = 0.0,
    val remainingDurationSeconds: Double = 0.0,
    val isOfflineFallback: Boolean = false,
    val arrived: Boolean = false,
    val sourceUrl: String = ""
)

data class ParsedMapsDestination(
    val coordinates: NavGeoPoint?,
    val intermediateWaypoints: List<NavGeoPoint>,
    val queryText: String?,
    val displayLabel: String?
)

data class NavProgressUpdate(
    val routeState: ActiveNavRouteState,
    val voiceCueToSpeak: String? = null,
    val needsReroute: Boolean = false
)

data class PlaceSearchResult(
    val name: String,
    val subtitle: String,
    val point: NavGeoPoint,
    val distanceMeters: Double? = null
)

object ConvoyRouteParser {

    private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val RAW_COORD_REGEX = Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$""")
    private val INLINE_COORD_REGEX = Regex("""(-?\d{1,2}\.\d{3,})\s*,\s*(-?\d{1,3}\.\d{3,})""")
    private val PROTO_3D4D_REGEX = Regex("""!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)""")
    private val AT_COORD_REGEX = Regex("""@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)""")

    fun extractFirstUrl(rawText: String): String? {
        return URL_REGEX.find(rawText)?.value?.trimEnd('.', ',', ')', ']')
    }

    fun isShortGoogleMapsUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("maps.app.goo.gl") ||
            lower.contains("goo.gl/maps") ||
            lower.contains("g.co/kgs")
    }

    fun isValidCoord(lat: Double, lon: Double): Boolean {
        return lat in -89.9..89.9 && lon in -180.0..180.0 && !(lat == 0.0 && lon == 0.0)
    }

    fun parseGoogleMapsUrl(rawInput: String): ParsedMapsDestination {
        val trimmed = rawInput.trim()
        RAW_COORD_REGEX.matchEntire(trimmed)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null && isValidCoord(lat, lon)) {
                return ParsedMapsDestination(
                    coordinates = NavGeoPoint(lat, lon),
                    intermediateWaypoints = emptyList(),
                    queryText = null,
                    displayLabel = String.format("%.5f, %.5f", lat, lon)
                )
            }
        }

        val targetUrl = extractFirstUrl(trimmed) ?: trimmed
        val decodedUrl = runCatching { URLDecoder.decode(targetUrl, "UTF-8") }.getOrDefault(targetUrl)

        var labelCandidate: String? = null
        var queryCandidate: String? = null
        val waypoints = mutableListOf<NavGeoPoint>()

        // 1. Parse query parameters (destination=, daddr=, q=, ll=, query=)
        val queryStart = targetUrl.indexOf('?')
        if (queryStart >= 0 && queryStart + 1 < targetUrl.length) {
            val queryStr = targetUrl.substring(queryStart + 1)
            for (pair in queryStr.split('&')) {
                val eq = pair.indexOf('=')
                if (eq <= 0) continue
                val key = pair.substring(0, eq).lowercase()
                val rawVal = pair.substring(eq + 1)
                val valDecoded = runCatching { URLDecoder.decode(rawVal, "UTF-8") }.getOrDefault(rawVal).trim()
                if (valDecoded.isEmpty()) continue

                if (key in setOf("destination", "daddr", "q", "query", "ll", "sll", "center")) {
                    val m = INLINE_COORD_REGEX.find(valDecoded)
                    if (m != null) {
                        val lat = m.groupValues[1].toDoubleOrNull()
                        val lon = m.groupValues[2].toDoubleOrNull()
                        if (lat != null && lon != null && isValidCoord(lat, lon) &&
                            key in setOf("destination", "daddr", "q", "query")
                        ) {
                            return ParsedMapsDestination(
                                coordinates = NavGeoPoint(lat, lon),
                                intermediateWaypoints = emptyList(),
                                queryText = valDecoded,
                                displayLabel = valDecoded
                            )
                        }
                    } else if (key in setOf("destination", "daddr", "q", "query") &&
                        !valDecoded.startsWith("http", ignoreCase = true)
                    ) {
                        queryCandidate = valDecoded
                        labelCandidate = valDecoded
                    }
                }
            }
        }

        // 2. Parse /maps/dir/... segments and /maps/place/... labels
        val dirIndex = decodedUrl.indexOf("/maps/dir/", ignoreCase = true)
        val dirStops = mutableListOf<String>()
        if (dirIndex >= 0) {
            val afterDir = decodedUrl.substring(dirIndex + "/maps/dir/".length)
                .substringBefore('?')
                .substringBefore('#')
            for (seg in afterDir.split('/')) {
                val clean = seg.replace('+', ' ').trim()
                if (clean.isEmpty()) continue
                if (clean.startsWith("@") || clean.startsWith("data=") || clean.startsWith("am=")) break
                dirStops.add(clean)
            }
            if (dirStops.isNotEmpty()) {
                val lastStop = dirStops.last()
                val lastCoord = parseCoordString(lastStop)
                for (i in 0 until dirStops.size - 1) {
                    // First stop in /dir/origin/stop1/dest is usually origin; skip empty/'My Location'/current
                    if (i == 0) continue
                    parseCoordString(dirStops[i])?.let { waypoints.add(it) }
                }
                if (lastCoord != null) {
                    return ParsedMapsDestination(
                        coordinates = lastCoord,
                        intermediateWaypoints = waypoints,
                        queryText = null,
                        displayLabel = labelCandidate ?: String.format("%.4f, %.4f", lastCoord.latitude, lastCoord.longitude)
                    )
                } else {
                    labelCandidate = lastStop
                    if (queryCandidate == null) queryCandidate = lastStop
                }
            }
        } else {
            val placeIndex = decodedUrl.indexOf("/maps/place/", ignoreCase = true)
            if (placeIndex >= 0) {
                val placeSeg = decodedUrl.substring(placeIndex + "/maps/place/".length)
                    .substringBefore('/')
                    .substringBefore('?')
                    .replace('+', ' ')
                    .trim()
                if (placeSeg.isNotEmpty() && !placeSeg.startsWith("@")) {
                    labelCandidate = placeSeg
                    if (queryCandidate == null) queryCandidate = placeSeg
                }
            }
        }

        // 3. Extract protobuf !3d<lat>!4d<lon> pairs — LAST pair is typically the pin / final destination
        val protoMatches = PROTO_3D4D_REGEX.findAll(decodedUrl).toList()
        if (protoMatches.isNotEmpty()) {
            val parsedProto = protoMatches.mapNotNull { m ->
                val lat = m.groupValues[1].toDoubleOrNull()
                val lon = m.groupValues[2].toDoubleOrNull()
                if (lat != null && lon != null && isValidCoord(lat, lon)) NavGeoPoint(lat, lon) else null
            }
            if (parsedProto.isNotEmpty()) {
                val destCoord = parsedProto.last()
                val intermediates = if (parsedProto.size > 2 && dirStops.size > 2) {
                    parsedProto.subList(1, parsedProto.size - 1)
                } else {
                    waypoints
                }
                return ParsedMapsDestination(
                    coordinates = destCoord,
                    intermediateWaypoints = intermediates,
                    queryText = queryCandidate,
                    displayLabel = labelCandidate ?: String.format("%.4f, %.4f", destCoord.latitude, destCoord.longitude)
                )
            }
        }

        // 4. Fallback to @lat,lon camera coordinate if present
        AT_COORD_REGEX.find(decodedUrl)?.let { m ->
            val lat = m.groupValues[1].toDoubleOrNull()
            val lon = m.groupValues[2].toDoubleOrNull()
            if (lat != null && lon != null && isValidCoord(lat, lon)) {
                return ParsedMapsDestination(
                    coordinates = NavGeoPoint(lat, lon),
                    intermediateWaypoints = waypoints,
                    queryText = queryCandidate,
                    displayLabel = labelCandidate ?: String.format("%.4f, %.4f", lat, lon)
                )
            }
        }

        // 5. Fallback plain text (location name / search phrase)
        val plainQuery = queryCandidate ?: labelCandidate ?: trimmed.takeIf {
            !it.startsWith("http", ignoreCase = true) && it.length >= 2
        }
        return ParsedMapsDestination(
            coordinates = null,
            intermediateWaypoints = emptyList(),
            queryText = plainQuery,
            displayLabel = plainQuery
        )
    }

    private fun parseCoordString(text: String): NavGeoPoint? {
        val m = INLINE_COORD_REGEX.find(text) ?: return null
        val lat = m.groupValues[1].toDoubleOrNull() ?: return null
        val lon = m.groupValues[2].toDoubleOrNull() ?: return null
        return if (isValidCoord(lat, lon)) NavGeoPoint(lat, lon) else null
    }

    @Suppress("UNCHECKED_CAST")
    fun parseOsrmRouteJson(
        json: String,
        destinationName: String,
        destination: NavGeoPoint,
        waypoints: List<NavGeoPoint>,
        sourceUrl: String,
        language: AppLanguage
    ): ActiveNavRouteState? {
        val root = runCatching { MiniJson.parse(json) as? Map<String, Any?> }.getOrNull() ?: return null
        if (root["code"] as? String != "Ok") return null
        val routes = root["routes"] as? List<Any?> ?: return null
        val firstRoute = routes.firstOrNull() as? Map<String, Any?> ?: return null

        val totalDist = (firstRoute["distance"] as? Number)?.toDouble() ?: 0.0
        val totalDur = (firstRoute["duration"] as? Number)?.toDouble() ?: 0.0

        val geom = firstRoute["geometry"] as? Map<String, Any?>
        val coords = geom?.get("coordinates") as? List<Any?>
        val polyline = coords?.mapNotNull { entry ->
            val pair = entry as? List<Any?>
            val lon = (pair?.getOrNull(0) as? Number)?.toDouble()
            val lat = (pair?.getOrNull(1) as? Number)?.toDouble()
            if (lat != null && lon != null) NavGeoPoint(lat, lon) else null
        }.orEmpty()

        val legs = firstRoute["legs"] as? List<Any?>
        val parsedSteps = mutableListOf<NavRouteStep>()
        legs?.forEach { legAny ->
            val leg = legAny as? Map<String, Any?> ?: return@forEach
            val steps = leg["steps"] as? List<Any?> ?: return@forEach
            steps.forEach { stepAny ->
                val step = stepAny as? Map<String, Any?> ?: return@forEach
                val maneuver = step["maneuver"] as? Map<String, Any?> ?: emptyMap()
                val mType = (maneuver["type"] as? String).orEmpty().ifBlank { "continue" }
                val mMod = maneuver["modifier"] as? String
                val locPair = maneuver["location"] as? List<Any?>
                val locLon = (locPair?.getOrNull(0) as? Number)?.toDouble() ?: destination.longitude
                val locLat = (locPair?.getOrNull(1) as? Number)?.toDouble() ?: destination.latitude
                val roadName = (step["name"] as? String).orEmpty().trim()
                val dist = (step["distance"] as? Number)?.toDouble() ?: 0.0
                val dur = (step["duration"] as? Number)?.toDouble() ?: 0.0
                parsedSteps.add(
                    NavRouteStep(
                        instructionId = formatManeuverInstruction(mType, mMod, roadName, AppLanguage.INDONESIAN),
                        instructionEn = formatManeuverInstruction(mType, mMod, roadName, AppLanguage.ENGLISH),
                        maneuverType = mType,
                        maneuverModifier = mMod,
                        roadName = roadName,
                        distanceMeters = dist,
                        durationSeconds = dur,
                        location = NavGeoPoint(locLat, locLon)
                    )
                )
            }
        }

        if (polyline.isEmpty()) return null
        val firstStep = parsedSteps.firstOrNull()
        val firstInstruction = if (firstStep != null) {
            if (language == AppLanguage.INDONESIAN) firstStep.instructionId else firstStep.instructionEn
        } else {
            if (language == AppLanguage.INDONESIAN) "Menuju $destinationName" else "Head toward $destinationName"
        }

        return ActiveNavRouteState(
            destinationName = destinationName,
            destination = destination,
            waypoints = waypoints,
            polyline = polyline,
            steps = parsedSteps,
            currentStepIndex = 0,
            nextInstruction = firstInstruction,
            nextManeuverType = firstStep?.maneuverType ?: "depart",
            nextManeuverModifier = firstStep?.maneuverModifier,
            distanceToNextTurnMeters = firstStep?.distanceMeters ?: totalDist,
            remainingDistanceMeters = totalDist,
            remainingDurationSeconds = totalDur,
            isOfflineFallback = false,
            arrived = false,
            sourceUrl = sourceUrl
        )
    }

    @Suppress("UNCHECKED_CAST")
    fun parseNominatimFirstResult(json: String): Pair<NavGeoPoint, String>? {
        val list = parseNominatimSearchListJson(json, null)
        val first = list.firstOrNull() ?: return null
        return first.point to first.name
    }

    @Suppress("UNCHECKED_CAST")
    fun parsePhotonSearchJson(json: String, origin: NavGeoPoint? = null): List<PlaceSearchResult> {
        val root = runCatching { MiniJson.parse(json) as? Map<String, Any?> }.getOrNull() ?: return emptyList()
        val features = root["features"] as? List<Any?> ?: return emptyList()
        val results = ArrayList<PlaceSearchResult>(6)
        val seenKeys = HashSet<String>()
        for (item in features) {
            val feat = item as? Map<String, Any?> ?: continue
            val geom = feat["geometry"] as? Map<String, Any?> ?: continue
            val coords = geom["coordinates"] as? List<Any?> ?: continue
            val lon = (coords.getOrNull(0) as? Number)?.toDouble() ?: continue
            val lat = (coords.getOrNull(1) as? Number)?.toDouble() ?: continue
            if (!isValidCoord(lat, lon)) continue

            val props = feat["properties"] as? Map<String, Any?> ?: emptyMap()
            val rawName = (props["name"] as? String)?.trim().orEmpty()
            val street = (props["street"] as? String)?.trim().orEmpty()
            val city = ((props["city"] as? String) ?: (props["county"] as? String) ?: (props["district"] as? String))?.trim().orEmpty()
            val state = (props["state"] as? String)?.trim().orEmpty()
            val country = (props["country"] as? String)?.trim().orEmpty()

            val name = rawName.ifBlank { street.ifBlank { city.ifBlank { String.format("%.4f, %.4f", lat, lon) } } }
            val subtitle = listOf(street, city, state, country)
                .filter { it.isNotBlank() && !it.equals(name, ignoreCase = true) }
                .distinct()
                .take(3)
                .joinToString(", ")

            val key = "${name.lowercase()}|${(lat * 1000).toInt()}|${(lon * 1000).toInt()}"
            if (!seenKeys.add(key)) continue
            val pt = NavGeoPoint(lat, lon)
            val dist = origin?.let { haversineMeters(it.latitude, it.longitude, lat, lon) }
            results.add(PlaceSearchResult(name = name, subtitle = subtitle, point = pt, distanceMeters = dist))
            if (results.size >= 6) break
        }
        return results
    }

    @Suppress("UNCHECKED_CAST")
    fun parseNominatimSearchListJson(json: String, origin: NavGeoPoint? = null): List<PlaceSearchResult> {
        val arr = runCatching { MiniJson.parse(json) as? List<Any?> }.getOrNull() ?: return emptyList()
        val results = ArrayList<PlaceSearchResult>(6)
        val seenKeys = HashSet<String>()
        for (item in arr) {
            val obj = item as? Map<String, Any?> ?: continue
            val lat = (obj["lat"] as? String)?.toDoubleOrNull() ?: (obj["lat"] as? Number)?.toDouble() ?: continue
            val lon = (obj["lon"] as? String)?.toDoubleOrNull() ?: (obj["lon"] as? Number)?.toDouble() ?: continue
            if (!isValidCoord(lat, lon)) continue

            val display = (obj["display_name"] as? String).orEmpty()
            val parts = display.split(',').map { it.trim() }.filter { it.isNotBlank() }
            val name = (obj["name"] as? String)?.trim()?.takeIf { it.isNotBlank() }
                ?: parts.firstOrNull()
                ?: String.format("%.4f, %.4f", lat, lon)
            val subtitle = parts.filter { !it.equals(name, ignoreCase = true) }.take(3).joinToString(", ")

            val key = "${name.lowercase()}|${(lat * 1000).toInt()}|${(lon * 1000).toInt()}"
            if (!seenKeys.add(key)) continue
            val pt = NavGeoPoint(lat, lon)
            val dist = origin?.let { haversineMeters(it.latitude, it.longitude, lat, lon) }
            results.add(PlaceSearchResult(name = name, subtitle = subtitle, point = pt, distanceMeters = dist))
            if (results.size >= 6) break
        }
        return results
    }

    fun formatManeuverInstruction(
        type: String,
        modifier: String?,
        roadName: String,
        language: AppLanguage
    ): String {
        val cleanRoad = roadName.takeIf { it.isNotBlank() }
        val modId = when (modifier) {
            "left" -> "kiri"
            "sharp left" -> "tajam ke kiri"
            "slight left" -> "sedikit ke kiri"
            "right" -> "kanan"
            "sharp right" -> "tajam ke kanan"
            "slight right" -> "sedikit ke kanan"
            "uturn" -> "putar balik"
            "straight" -> "lurus"
            else -> ""
        }
        val modEn = when (modifier) {
            "left" -> "left"
            "sharp left" -> "sharp left"
            "slight left" -> "slight left"
            "right" -> "right"
            "sharp right" -> "sharp right"
            "slight right" -> "slight right"
            "uturn" -> "U-turn"
            "straight" -> "straight"
            else -> ""
        }

        if (language == AppLanguage.INDONESIAN) {
            val base = when (type) {
                "arrive" -> "Tiba di tujuan"
                "depart" -> if (modId.isNotEmpty()) "Mulai jalan ($modId)" else "Mulai ikuti rute"
                "roundabout", "rotary" -> "Masuk bundaran"
                "exit roundabout", "exit rotary" -> if (modId.isNotEmpty()) "Keluar bundaran ke $modId" else "Keluar bundaran"
                "fork" -> if (modId.contains("kiri")) "Ambil jalur kiri" else "Ambil jalur kanan"
                "off ramp" -> if (modId.isNotEmpty()) "Keluar jalur ke $modId" else "Keluar jalur"
                "merge" -> "Gabung ke lajur utama"
                "turn", "end of road", "new name", "continue" -> when {
                    modifier == "uturn" -> "Putar balik"
                    modId == "lurus" -> "Lurus terus"
                    modId.isNotEmpty() -> "Belok $modId"
                    else -> "Ikuti jalan"
                }
                else -> if (modId.isNotEmpty()) "Arah $modId" else "Lurus ikuti jalur"
            }
            return if (cleanRoad != null && type != "arrive") "$base • $cleanRoad" else base
        } else {
            val base = when (type) {
                "arrive" -> "Arrive at destination"
                "depart" -> if (modEn.isNotEmpty()) "Start heading ($modEn)" else "Start route"
                "roundabout", "rotary" -> "Enter roundabout"
                "exit roundabout", "exit rotary" -> "Exit roundabout"
                "fork" -> if (modEn.contains("left")) "Keep left at fork" else "Keep right at fork"
                "off ramp" -> if (modEn.isNotEmpty()) "Take exit ($modEn)" else "Take exit"
                "merge" -> "Merge onto main road"
                "turn", "end of road", "new name", "continue" -> when {
                    modifier == "uturn" -> "Make a U-turn"
                    modEn == "straight" -> "Continue straight"
                    modEn.isNotEmpty() -> "Turn $modEn"
                    else -> "Continue on road"
                }
                else -> if (modEn.isNotEmpty()) "Head $modEn" else "Continue ahead"
            }
            return if (cleanRoad != null && type != "arrive") "$base • $cleanRoad" else base
        }
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }

    fun bearingDegrees(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLambda = Math.toRadians(lon2 - lon1)
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }
}

class ConvoyRouteEngine {

    private var activeRoute: ActiveNavRouteState? = null
    private val announcedFarStepIdx = mutableSetOf<Int>()
    private val announcedNearStepIdx = mutableSetOf<Int>()
    private var announcedArrival = false
    private var lastRerouteRequestMs = 0L
    private var triedRoadUpgradeAfterFix = false

    fun currentRoute(): ActiveNavRouteState? = activeRoute

    fun clearRoute() {
        activeRoute = null
        announcedFarStepIdx.clear()
        announcedNearStepIdx.clear()
        announcedArrival = false
        lastRerouteRequestMs = 0L
        triedRoadUpgradeAfterFix = false
    }

    suspend fun buildRouteFromDestination(
        destLat: Double,
        destLon: Double,
        destName: String,
        waypoints: List<NavGeoPoint>,
        sourceUrl: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage
    ): ActiveNavRouteState = withContext(Dispatchers.IO) {
        val destination = NavGeoPoint(destLat, destLon)
        val finalName = destName.trim().ifBlank {
            String.format("%.4f, %.4f", destLat, destLon)
        }
        buildRouteInternal(
            destination = destination,
            finalName = finalName,
            waypoints = waypoints,
            sourceUrl = sourceUrl,
            originLat = originLat,
            originLon = originLon,
            language = language
        )
    }

    private fun buildRouteInternal(
        destination: NavGeoPoint,
        finalName: String,
        waypoints: List<NavGeoPoint>,
        sourceUrl: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage
    ): ActiveNavRouteState {
        val startLat = originLat ?: destination.latitude
        val startLon = originLon ?: destination.longitude
        val hasValidOrigin = originLat != null && originLon != null &&
            ConvoyRouteParser.isValidCoord(originLat, originLon)

        if (hasValidOrigin) {
            val osrmRoute = fetchOsrmRoute(
                origin = NavGeoPoint(startLat, startLon),
                waypoints = waypoints,
                destination = destination,
                destName = finalName,
                sourceUrl = sourceUrl,
                language = language
            )
            if (osrmRoute != null) {
                activeRoute = osrmRoute
                announcedFarStepIdx.clear()
                announcedNearStepIdx.clear()
                announcedArrival = false
                triedRoadUpgradeAfterFix = true
                return osrmRoute
            }
        }

        val fallbackPoints = buildList {
            if (hasValidOrigin) add(NavGeoPoint(startLat, startLon))
            addAll(waypoints)
            add(destination)
        }.ifEmpty { listOf(destination) }

        val directDist = if (hasValidOrigin) {
            ConvoyRouteParser.haversineMeters(startLat, startLon, destination.latitude, destination.longitude)
        } else {
            0.0
        }
        val instr = if (language == AppLanguage.INDONESIAN) {
            "Menuju $finalName"
        } else {
            "Head toward $finalName"
        }

        val fallback = ActiveNavRouteState(
            destinationName = finalName,
            destination = destination,
            waypoints = waypoints,
            polyline = fallbackPoints,
            steps = emptyList(),
            currentStepIndex = 0,
            nextInstruction = instr,
            nextManeuverType = "straight",
            nextManeuverModifier = null,
            distanceToNextTurnMeters = directDist,
            remainingDistanceMeters = directDist,
            remainingDurationSeconds = if (directDist > 0) directDist / 13.5 else 0.0,
            isOfflineFallback = true,
            arrived = false,
            sourceUrl = sourceUrl
        )
        activeRoute = fallback
        announcedFarStepIdx.clear()
        announcedNearStepIdx.clear()
        announcedArrival = false
        triedRoadUpgradeAfterFix = hasValidOrigin
        return fallback
    }

    suspend fun resolveAndBuildRoute(
        rawInput: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage
    ): Result<ActiveNavRouteState> = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty route link"))
        }

        // 1. Expand Google Maps short link (maps.app.goo.gl / goo.gl/maps) if needed
        val initialUrl = ConvoyRouteParser.extractFirstUrl(trimmed)
        var resolvedUrl = initialUrl ?: trimmed
        if (initialUrl != null && ConvoyRouteParser.isShortGoogleMapsUrl(initialUrl)) {
            resolvedUrl = expandShortMapsUrl(initialUrl)
        }

        // 2. Parse coordinates / waypoints / text destination
        var parsed = ConvoyRouteParser.parseGoogleMapsUrl(resolvedUrl)
        var destination = parsed.coordinates
        var destLabel = parsed.displayLabel ?: parsed.queryText

        // 3. If URL/text had only place name (no coordinates yet), geocode via Nominatim
        val queryText = parsed.queryText
        if (destination == null && !queryText.isNullOrBlank()) {
            val geocoded = geocodeWithNominatim(queryText)
            if (geocoded != null) {
                destination = geocoded.first
                if (destLabel.isNullOrBlank() || destLabel == queryText) {
                    destLabel = geocoded.second
                }
            }
        }

        if (destination == null) {
            return@withContext Result.failure(IllegalStateException("Could not resolve coordinates"))
        }

        val finalName = destLabel?.takeIf { it.isNotBlank() }
            ?: String.format("%.4f, %.4f", destination.latitude, destination.longitude)
        val built = buildRouteInternal(
            destination = destination,
            finalName = finalName,
            waypoints = parsed.intermediateWaypoints,
            sourceUrl = resolvedUrl,
            originLat = originLat,
            originLon = originLon,
            language = language
        )
        Result.success(built)
    }

    fun evaluateProgress(fix: LocalGpsFix, language: AppLanguage): NavProgressUpdate? {
        val current = activeRoute ?: return null
        val distToDest = ConvoyRouteParser.haversineMeters(
            fix.latitude, fix.longitude,
            current.destination.latitude, current.destination.longitude
        )

        if (distToDest <= 35.0) {
            val arrivedInstr = if (language == AppLanguage.INDONESIAN) {
                "Tiba di ${current.destinationName}"
            } else {
                "Arrived at ${current.destinationName}"
            }
            val updated = current.copy(
                nextInstruction = arrivedInstr,
                nextManeuverType = "arrive",
                nextManeuverModifier = null,
                distanceToNextTurnMeters = 0.0,
                remainingDistanceMeters = distToDest,
                remainingDurationSeconds = 0.0,
                arrived = true
            )
            activeRoute = updated
            val cue = if (!announcedArrival) {
                announcedArrival = true
                arrivedInstr
            } else null
            return NavProgressUpdate(routeState = updated, voiceCueToSpeak = cue)
        }

        if (current.steps.isEmpty()) {
            val estSpeedMps = max(8.0, fix.speedKmh / 3.6)
            val shouldFetchRoad = !triedRoadUpgradeAfterFix
            if (shouldFetchRoad) {
                triedRoadUpgradeAfterFix = true
            }
            val updated = current.copy(
                distanceToNextTurnMeters = distToDest,
                remainingDistanceMeters = distToDest,
                remainingDurationSeconds = distToDest / estSpeedMps
            )
            activeRoute = updated
            return NavProgressUpdate(routeState = updated, needsReroute = shouldFetchRoad)
        }

        var stepIdx = current.currentStepIndex.coerceIn(0, current.steps.lastIndex)
        while (stepIdx < current.steps.lastIndex) {
            val currLoc = current.steps[stepIdx].location
            val nextLoc = current.steps[stepIdx + 1].location
            val dCurr = ConvoyRouteParser.haversineMeters(fix.latitude, fix.longitude, currLoc.latitude, currLoc.longitude)
            val dNext = ConvoyRouteParser.haversineMeters(fix.latitude, fix.longitude, nextLoc.latitude, nextLoc.longitude)
            if (dNext < 45.0 || (stepIdx == 0 && dCurr > 80.0 && dNext < current.steps[stepIdx].distanceMeters)) {
                stepIdx++
            } else {
                break
            }
        }

        val targetStep = current.steps.getOrNull(stepIdx + 1) ?: current.steps[stepIdx]
        val distToTurn = ConvoyRouteParser.haversineMeters(
            fix.latitude, fix.longitude,
            targetStep.location.latitude, targetStep.location.longitude
        )

        var tailDist = distToTurn
        var tailDur = targetStep.durationSeconds
        for (i in (stepIdx + 1) until current.steps.size) {
            tailDist += current.steps[i].distanceMeters
            tailDur += current.steps[i].durationSeconds
        }
        val instr = if (language == AppLanguage.INDONESIAN) {
            targetStep.instructionId
        } else {
            targetStep.instructionEn
        }

        var cue: String? = null
        val cueStepKey = stepIdx + 1
        if (distToTurn in 120.0..280.0 && !announcedFarStepIdx.contains(cueStepKey)) {
            announcedFarStepIdx.add(cueStepKey)
            cue = if (language == AppLanguage.INDONESIAN) {
                "${distToTurn.toInt()} meter lagi, $instr"
            } else {
                "In ${distToTurn.toInt()} meters, $instr"
            }
        } else if (distToTurn <= 65.0 && !announcedNearStepIdx.contains(cueStepKey)) {
            announcedNearStepIdx.add(cueStepKey)
            cue = instr
        }

        // Check off-route distance (> 145m from closest polyline vertex, throttled to 35s)
        var minPolyDist = Double.MAX_VALUE
        for (pt in current.polyline) {
            val d = ConvoyRouteParser.haversineMeters(fix.latitude, fix.longitude, pt.latitude, pt.longitude)
            if (d < minPolyDist) minPolyDist = d
        }
        val nowMs = System.currentTimeMillis()
        val shouldReroute = !current.isOfflineFallback &&
            minPolyDist > 145.0 &&
            (nowMs - lastRerouteRequestMs) > 35_000L
        if (shouldReroute) {
            lastRerouteRequestMs = nowMs
        }

        val updated = current.copy(
            currentStepIndex = stepIdx,
            nextInstruction = instr,
            nextManeuverType = targetStep.maneuverType,
            nextManeuverModifier = targetStep.maneuverModifier,
            distanceToNextTurnMeters = distToTurn,
            remainingDistanceMeters = max(distToDest, tailDist),
            remainingDurationSeconds = tailDur
        )
        activeRoute = updated
        return NavProgressUpdate(routeState = updated, voiceCueToSpeak = cue, needsReroute = shouldReroute)
    }

    private fun expandShortMapsUrl(shortUrl: String): String {
        var current = shortUrl
        repeat(6) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 5000
                    readTimeout = 5000
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/120.0 Mobile Safari/537.36"
                    )
                }
                val code = conn.responseCode
                val location = conn.getHeaderField("Location")
                if (code in 300..399 && !location.isNullOrBlank()) {
                    current = URL(URL(current), location).toString()
                    if (!ConvoyRouteParser.isShortGoogleMapsUrl(current) &&
                        (current.contains("/maps/") || current.contains("!3d") || current.contains("@"))
                    ) {
                        return current
                    }
                } else {
                    // Sometimes Google short links return 200 HTML with og:url or maps URL inside body
                    val body = runCatching {
                        BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                    }.getOrNull().orEmpty()
                    val embeddedMapsUrl = Regex("""https://(www\.)?google\.[^"'\s<>]+/maps/[^"'\s<>]+""")
                        .find(body)?.value
                        ?.replace("\\u0026", "&")
                        ?.replace("&amp;", "&")
                    if (!embeddedMapsUrl.isNullOrBlank()) return embeddedMapsUrl
                    return current
                }
            } catch (_: Exception) {
                return current
            } finally {
                conn?.disconnect()
            }
        }
        return current
    }

    suspend fun searchPlaces(
        query: String,
        origin: NavGeoPoint? = null
    ): List<PlaceSearchResult> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()
        val photon = searchPhoton(clean, origin)
        if (photon.isNotEmpty()) return@withContext photon
        searchNominatimList(clean, origin)
    }

    private fun searchPhoton(query: String, origin: NavGeoPoint?): List<PlaceSearchResult> {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val bias = if (origin != null) "&lat=${origin.latitude}&lon=${origin.longitude}" else ""
            val url = URL("https://photon.komoot.io/api/?q=$encoded&limit=6$bias")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "KONVOX-Touring-App/2.0 (offline-mesh)")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            ConvoyRouteParser.parsePhotonSearchJson(body, origin)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun searchNominatimList(query: String, origin: NavGeoPoint?): List<PlaceSearchResult> {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=6&countrycodes=id")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "KONVOX-Touring-App/2.0 (offline-mesh)")
            }
            if (conn.responseCode != 200) return emptyList()
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            ConvoyRouteParser.parseNominatimSearchListJson(body, origin)
        } catch (_: Exception) {
            emptyList()
        } finally {
            conn?.disconnect()
        }
    }

    private fun geocodeWithNominatim(query: String): Pair<NavGeoPoint, String>? {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?q=$encoded&format=json&limit=1")
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "KONVOX-Touring-App/2.0 (offline-mesh)")
            }
            if (conn.responseCode != 200) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            ConvoyRouteParser.parseNominatimFirstResult(body)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun fetchOsrmRoute(
        origin: NavGeoPoint,
        waypoints: List<NavGeoPoint>,
        destination: NavGeoPoint,
        destName: String,
        sourceUrl: String,
        language: AppLanguage
    ): ActiveNavRouteState? {
        var conn: HttpURLConnection? = null
        return try {
            val allStops = buildList {
                add(origin)
                addAll(waypoints.take(4))
                add(destination)
            }
            val coordsParam = allStops.joinToString(";") { "${it.longitude},${it.latitude}" }
            val url = URL(
                "https://router.project-osrm.org/route/v1/driving/$coordsParam?overview=full&geometries=geojson&steps=true"
            )
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", "KONVOX-Touring-App/2.0")
            }
            if (conn.responseCode != 200) return null
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            ConvoyRouteParser.parseOsrmRouteJson(
                json = body,
                destinationName = destName,
                destination = destination,
                waypoints = waypoints,
                sourceUrl = sourceUrl,
                language = language
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

/**
 * Tiny dependency-free JSON reader so route parsing works cleanly in pure JVM tests without org.json stubs.
 */
internal object MiniJson {
    fun parse(input: String): Any? {
        var idx = 0
        val len = input.length

        fun skipWs() {
            while (idx < len && input[idx].isWhitespace()) idx++
        }

        fun parseString(): String {
            idx++ // skip '"'
            val sb = StringBuilder()
            while (idx < len) {
                val c = input[idx++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (idx >= len) break
                        when (val esc = input[idx++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (idx + 4 <= len) {
                                    val code = input.substring(idx, idx + 4).toIntOrNull(16)
                                    if (code != null) sb.append(code.toChar())
                                    idx += 4
                                }
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return sb.toString()
        }

        fun parseValue(): Any? {
            skipWs()
            if (idx >= len) return null
            return when (val c = input[idx]) {
                '{' -> {
                    idx++
                    val map = LinkedHashMap<String, Any?>()
                    skipWs()
                    if (idx < len && input[idx] == '}') {
                        idx++
                        return map
                    }
                    while (idx < len) {
                        skipWs()
                        val key = if (idx < len && input[idx] == '"') parseString() else break
                        skipWs()
                        if (idx < len && input[idx] == ':') idx++
                        map[key] = parseValue()
                        skipWs()
                        if (idx < len && input[idx] == ',') {
                            idx++
                        } else {
                            if (idx < len && input[idx] == '}') idx++
                            break
                        }
                    }
                    map
                }
                '[' -> {
                    idx++
                    val list = ArrayList<Any?>()
                    skipWs()
                    if (idx < len && input[idx] == ']') {
                        idx++
                        return list
                    }
                    while (idx < len) {
                        list.add(parseValue())
                        skipWs()
                        if (idx < len && input[idx] == ',') {
                            idx++
                        } else {
                            if (idx < len && input[idx] == ']') idx++
                            break
                        }
                    }
                    list
                }
                '"' -> parseString()
                't' -> { idx += 4; true }
                'f' -> { idx += 5; false }
                'n' -> { idx += 4; null }
                else -> {
                    val start = idx
                    while (idx < len && (input[idx].isDigit() || input[idx] in listOf('-', '+', '.', 'e', 'E'))) {
                        idx++
                    }
                    val token = input.substring(start, idx)
                    if (token.contains('.') || token.contains('e') || token.contains('E')) {
                        token.toDoubleOrNull()
                    } else {
                        token.toLongOrNull() ?: token.toDoubleOrNull()
                    }
                }
            }
        }

        return parseValue()
    }
}
