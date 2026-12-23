package id.touring.ridermesh.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.RiderPeer
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.SosAlertEvent
import id.touring.ridermesh.model.SosStateType
import id.touring.ridermesh.model.WaypointCategory
import id.touring.ridermesh.navigation.ActiveNavRouteState
import id.touring.ridermesh.navigation.ConvoyRouteEngine
import id.touring.ridermesh.navigation.GeoMath
import id.touring.ridermesh.navigation.MapTileCacheManager
import id.touring.ridermesh.navigation.NavGeoPoint
import id.touring.ridermesh.navigation.PlaceSearchResult
import kotlinx.coroutines.delay
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import id.touring.ridermesh.ui.icons.KonvoxVectorIcon
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import kotlin.math.roundToInt

private const val STYLE_OPENFREEMAP_BRIGHT = "https://tiles.openfreemap.org/styles/bright"
private const val STYLE_OPENFREEMAP_DARK = "https://tiles.openfreemap.org/styles/dark"

private const val SRC_KONVOX_ROUTE = "konvox-route-src"
private const val LYR_KONVOX_ROUTE_CASING = "konvox-route-casing"
private const val LYR_KONVOX_ROUTE = "konvox-route-layer"
private const val SRC_KONVOX_MARKERS = "konvox-markers-src"
private const val SRC_KONVOX_SOS = "konvox-sos-src"
private const val LYR_KONVOX_SOS_HALO = "konvox-sos-halo"
private const val LYR_KONVOX_SOS_RING = "konvox-sos-ring"
private const val LYR_KONVOX_MARKERS = "konvox-markers-layer"

@Composable
fun ConvoyRadarMapSection(
    strings: AppStrings,
    riderName: String,
    isRoadCaptain: Boolean = false,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSosAlert: SosAlertEvent?,
    activeNavRoute: ActiveNavRouteState? = null,
    isResolvingNavRoute: Boolean = false,
    navRouteError: String? = null,
    @Suppress("UNUSED_PARAMETER") tileCacheManager: MapTileCacheManager,
    @Suppress("UNUSED_PARAMETER") tileCacheRevision: Int,
    isCachingArea: Boolean,
    cacheDone: Int,
    cacheTotal: Int,
    @Suppress("UNUSED_PARAMETER") onTileReady: () -> Unit,
    onRequestCacheArea: (lat: Double, lon: Double, isDark: Boolean) -> Unit,
    @Suppress("UNUSED_PARAMETER") onDropWaypoint: (WaypointCategory) -> Unit,
    onSendRiderStatus: (RiderStatusType) -> Unit,
    onTriggerManualSos: () -> Unit,
    onLoadNavigationRoute: (String) -> Unit = {},
    onSelectSearchDestination: (lat: Double, lon: Double, name: String) -> Unit = { _, _, _ -> },
    onClearNavigationRoute: () -> Unit = {}
) {
    val p = LocalRiderPalette.current
    val ctx = LocalContext.current
    var followSelf by remember { mutableStateOf(true) }
    var fitAllMode by remember { mutableStateOf(false) }
    var hasAutoFittedPeers by remember { mutableStateOf(false) }
    var focusedPeerId by remember { mutableStateOf<String?>(null) }
    var headingUp by remember { mutableStateOf(false) }
    var expandedMap by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableDoubleStateOf(15.2) }
    var fitAllTick by remember { mutableIntStateOf(0) }
    var manualLat by remember { mutableDoubleStateOf(localFix?.latitude ?: -6.2088) }
    var manualLon by remember { mutableDoubleStateOf(localFix?.longitude ?: 106.8456) }
    var showRouteDialog by remember { mutableStateOf(false) }
    var routeDialogTab by remember(showRouteDialog) { mutableIntStateOf(0) } // 0 = Search Place, 1 = Maps Link
    var routeInputDraft by remember(showRouteDialog) { mutableStateOf(activeNavRoute?.sourceUrl ?: "") }
    var placeSearchQuery by remember(showRouteDialog) { mutableStateOf("") }
    var placeSearchResults by remember(showRouteDialog) { mutableStateOf<List<PlaceSearchResult>>(emptyList()) }
    var isSearchingPlaces by remember(showRouteDialog) { mutableStateOf(false) }
    var placeSearchAttempted by remember(showRouteDialog) { mutableStateOf(false) }
    val placeSearchEngine = remember { ConvoyRouteEngine() }

    LaunchedEffect(showRouteDialog, routeDialogTab, placeSearchQuery) {
        if (!showRouteDialog || routeDialogTab != 0) return@LaunchedEffect
        val q = placeSearchQuery.trim()
        if (q.length < 2) {
            placeSearchResults = emptyList()
            isSearchingPlaces = false
            placeSearchAttempted = false
            return@LaunchedEffect
        }
        isSearchingPlaces = true
        delay(450L)
        val origin = localFix?.let { NavGeoPoint(it.latitude, it.longitude) }
        val found = placeSearchEngine.searchPlaces(q, origin)
        placeSearchResults = found
        isSearchingPlaces = false
        placeSearchAttempted = true
    }

    LaunchedEffect(activeNavRoute?.destination?.latitude, activeNavRoute?.destination?.longitude) {
        if (activeNavRoute != null) {
            fitAllMode = true
            followSelf = false
            fitAllTick++
        }
    }

    val peersWithGps = peers.filter { it.latitude != null && it.longitude != null }
    LaunchedEffect(peersWithGps.size) {
        if (peersWithGps.isNotEmpty() && !hasAutoFittedPeers) {
            hasAutoFittedPeers = true
            fitAllMode = true
            followSelf = false
            focusedPeerId = null
            fitAllTick++
        } else if (peersWithGps.isNotEmpty() && fitAllMode) {
            fitAllTick++
        }
    }

    val focusedPeer = peers.firstOrNull { it.nodeId == focusedPeerId && it.latitude != null && it.longitude != null }
    val centerLat = when {
        focusedPeer?.latitude != null -> focusedPeer.latitude
        followSelf && localFix != null -> localFix.latitude
        else -> manualLat
    }
    val centerLon = when {
        focusedPeer?.longitude != null -> focusedPeer.longitude
        followSelf && localFix != null -> localFix.longitude
        else -> manualLon
    }
    val activeBearing = when {
        headingUp && focusedPeer != null -> focusedPeer.headingDeg.toDouble()
        headingUp && followSelf && localFix != null -> localFix.headingDeg.toDouble()
        else -> 0.0
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Live Convoy Vector Map + Teammate Focus Strip + Offline Cache Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = p.cardSurface),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (peersWithGps.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    focusedPeerId = null
                                    followSelf = false
                                    fitAllMode = true
                                    fitAllTick++
                                },
                            color = if (fitAllMode && focusedPeerId == null) p.accentPrimary else p.cardElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (fitAllMode && focusedPeerId == null) p.accentPrimary else p.cardBorder)
                        ) {
                            Text(
                                text = "${strings.mapFitAllBtn} (${peersWithGps.size + if (localFix != null) 1 else 0})",
                                color = if (fitAllMode && focusedPeerId == null) p.heroOnAccent else p.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        val selfSelected = focusedPeerId == null && followSelf
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    focusedPeerId = null
                                    fitAllMode = false
                                    followSelf = true
                                    localFix?.let {
                                        manualLat = it.latitude
                                        manualLon = it.longitude
                                    }
                                },
                            color = if (selfSelected) p.accentPrimary else p.cardElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, if (selfSelected) p.accentPrimary else p.cardBorder)
                        ) {
                            val selfTag = if (isRoadCaptain) "RC • ${strings.focusSelfChip}" else strings.focusSelfChip
                            Text(
                                text = "$selfTag • ${(localFix?.speedKmh ?: 0f).roundToInt()} km/j",
                                color = if (selfSelected) p.heroOnAccent else p.textPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        peersWithGps.forEach { peer ->
                            val isSelected = focusedPeerId == peer.nodeId
                            val distStr = localFix?.let { fix ->
                                GeoMath.formatDistance(GeoMath.haversineMeters(fix.latitude, fix.longitude, peer.latitude!!, peer.longitude!!))
                            } ?: "-"
                            val tint = when {
                                peer.isRoadCaptain -> p.amberTactical
                                peer.connectionState == PeerConnectionState.DIRECT_1_HOP ||
                                    peer.connectionState == PeerConnectionState.RELAYED_MULTI_HOP -> p.liveTactical
                                peer.connectionState == PeerConnectionState.INTERNET_RELAY_ONLY -> p.accentSilver
                                else -> p.amberTactical
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        focusedPeerId = peer.nodeId
                                        fitAllMode = false
                                        followSelf = false
                                    },
                                color = if (isSelected) tint.copy(alpha = 0.22f) else p.cardElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (isSelected) tint else p.cardBorder)
                            ) {
                                val rcPrefix = if (peer.isRoadCaptain) "RC • " else ""
                                Text(
                                    text = "$rcPrefix${peer.displayName} • $distStr",
                                    color = p.textPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                if (activeNavRoute != null) {
                    val distLeftStr = GeoMath.formatDistance(activeNavRoute.remainingDistanceMeters)
                    val etaMin = maxOf(1, (activeNavRoute.remainingDurationSeconds / 60.0).roundToInt())
                    val etaStr = if (etaMin >= 60) "${etaMin / 60}j ${etaMin % 60}m" else "${etaMin}m"
                    val nextTurnDist = GeoMath.formatDistance(activeNavRoute.distanceToNextTurnMeters)
                    Surface(
                        color = p.cardElevated,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, if (activeNavRoute.arrived) p.liveTactical else p.accentSilver.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(p.liveTactical.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = maneuverSymbolFor(activeNavRoute.nextManeuverType, activeNavRoute.nextManeuverModifier),
                                    color = p.liveTactical,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 18.sp
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                if (!isRoadCaptain) {
                                    Text(
                                        text = strings.routeByCaptainBadge,
                                        color = p.amberTactical,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = if (activeNavRoute.arrived) strings.routeArrivedText else "$nextTurnDist • ${activeNavRoute.nextInstruction}",
                                    color = p.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    append(activeNavRoute.destinationName)
                                    append(" • ")
                                    append(strings.routeRemainingLabel(distLeftStr, etaStr))
                                    if (activeNavRoute.isOfflineFallback) {
                                        append(" (${strings.routeOfflineFallbackTag})")
                                    }
                                }
                                Text(
                                    text = sub,
                                    color = p.textSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isRoadCaptain) {
                                Surface(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onClearNavigationRoute() },
                                    color = p.bgCanvas,
                                    border = BorderStroke(1.dp, p.cardBorder),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "×",
                                        color = p.textSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (isResolvingNavRoute) {
                    Surface(
                        color = p.cardElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.accentSilver)
                            Text(strings.routeResolving, color = p.textSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (expandedMap) 470.dp else 330.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (p.isDark) Color(0xFF0E1117) else Color(0xFFDCE1EA))
                ) {
                    MapLibreVectorMapView(
                        centerLat = centerLat,
                        centerLon = centerLon,
                        bearingDeg = activeBearing,
                        headingUp = headingUp,
                        zoomLevel = zoomLevel,
                        followTarget = (followSelf || focusedPeer != null) && !fitAllMode,
                        fitAllTick = fitAllTick,
                        isDark = p.isDark,
                        riderName = riderName,
                        isRoadCaptain = isRoadCaptain,
                        localFix = localFix,
                        peers = peers,
                        waypoints = waypoints,
                        activeSos = activeSosAlert,
                        activeNavRoute = activeNavRoute,
                        liveColor = p.liveTactical,
                        silverColor = p.accentSilver,
                        amberColor = p.amberTactical,
                        dangerColor = p.dangerTactical,
                        textColor = p.textPrimary,
                        onUserGestureUnfollow = { lat, lon, z ->
                            followSelf = false
                            fitAllMode = false
                            focusedPeerId = null
                            manualLat = lat
                            manualLon = lon
                            zoomLevel = z
                        }
                    )

                    // Top-left telemetry pill inside viewport
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        color = p.bgCanvas.copy(alpha = 0.88f),
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        val fixText = if (localFix != null) {
                            "${localFix.speedKmh.roundToInt()} km/h • +/-${localFix.accuracyMeters}m"
                        } else {
                            strings.mapWaitingGpsFix
                        }
                        Text(
                            text = fixText,
                            color = if (localFix != null) p.textPrimary else p.amberTactical,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }

                    // Top-right Heading-Up + Expand pills
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { headingUp = !headingUp },
                            color = if (headingUp) p.accentPrimary else p.bgCanvas.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, if (headingUp) p.accentPrimary else p.cardBorder)
                        ) {
                            Text(
                                text = if (headingUp) strings.mapHeadingUpBtn else strings.mapNorthUpBtn,
                                color = if (headingUp) p.heroOnAccent else p.textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(9.dp))
                                .clickable { expandedMap = !expandedMap },
                            color = p.bgCanvas.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, p.cardBorder)
                        ) {
                            Text(
                                text = if (expandedMap) strings.mapCompactBtn else strings.mapExpandBtn,
                                color = p.textPrimary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }

                    // Bottom-right Zoom controls
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SmallMapBtn("+") {
                            fitAllMode = false
                            zoomLevel = (zoomLevel + 1.0).coerceAtMost(18.5)
                        }
                        SmallMapBtn("-") {
                            fitAllMode = false
                            zoomLevel = (zoomLevel - 1.0).coerceAtLeast(5.0)
                        }
                    }
                }

                // Controls strip: Follow / Fit All / Route Link / Cache Area
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            focusedPeerId = null
                            fitAllMode = false
                            followSelf = true
                            localFix?.let {
                                manualLat = it.latitude
                                manualLon = it.longitude
                            }
                        },
                        modifier = Modifier.weight(0.9f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, if (followSelf && focusedPeerId == null && !fitAllMode) p.liveTactical else p.cardBorder)
                    ) {
                        Text(
                            text = strings.mapFollowBtn,
                            color = if (followSelf && focusedPeerId == null && !fitAllMode) p.liveTactical else p.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            focusedPeerId = null
                            followSelf = false
                            fitAllMode = true
                            fitAllTick++
                        },
                        modifier = Modifier.weight(0.9f),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, if (fitAllMode) p.liveTactical else p.cardBorder)
                    ) {
                        Text(
                            text = strings.mapFitAllBtn,
                            color = if (fitAllMode) p.liveTactical else p.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    if (isRoadCaptain) {
                        Button(
                            onClick = { showRouteDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (activeNavRoute != null) p.liveTactical.copy(alpha = 0.22f) else p.silverSoftBg,
                                contentColor = if (activeNavRoute != null) p.liveTactical else p.textPrimary
                            ),
                            border = BorderStroke(1.dp, if (activeNavRoute != null) p.liveTactical else p.cardBorder),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                            shape = RoundedCornerShape(11.dp),
                            modifier = Modifier.weight(1.1f)
                        ) {
                            Text(
                                text = strings.routeBtn,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Button(
                        onClick = {
                            onRequestCacheArea(centerLat, centerLon, p.isDark)
                        },
                        enabled = !isCachingArea,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.silverSoftBg,
                            contentColor = p.textPrimary
                        ),
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1.1f)
                    ) {
                        Text(
                            text = if (isCachingArea) strings.mapCachingProgress(cacheDone, cacheTotal) else strings.mapCacheAreaBtn,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        if (showRouteDialog) {
            AlertDialog(
                onDismissRequest = { showRouteDialog = false },
                containerColor = p.cardSurface,
                title = {
                    Text(
                        text = strings.routeDialogTitle,
                        color = p.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // 2-Tab Selector: Search Place | Maps Link
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.cardElevated)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            listOf(strings.routeTabSearch, strings.routeTabLink).forEachIndexed { idx, label ->
                                val selected = routeDialogTab == idx
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(if (selected) p.accentPrimary else Color.Transparent)
                                        .clickable { routeDialogTab = idx }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) p.heroOnAccent else p.textSecondary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (routeDialogTab == 0) {
                            OutlinedTextField(
                                value = placeSearchQuery,
                                onValueChange = { placeSearchQuery = it },
                                placeholder = { Text(strings.routeSearchPlaceholder, fontSize = 12.sp) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (isSearchingPlaces) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = p.accentSilver
                                    )
                                    Text(strings.routeSearching, color = p.textSecondary, fontSize = 12.sp)
                                }
                            } else if (placeSearchResults.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    placeSearchResults.forEach { place ->
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onSelectSearchDestination(
                                                        place.point.latitude,
                                                        place.point.longitude,
                                                        place.name
                                                    )
                                                    showRouteDialog = false
                                                },
                                            color = p.cardElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(1.dp, p.cardBorder)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = place.name,
                                                        color = p.textPrimary,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (place.subtitle.isNotBlank()) {
                                                        Text(
                                                            text = place.subtitle,
                                                            color = p.textSecondary,
                                                            fontSize = 10.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                                place.distanceMeters?.let { dist ->
                                                    Text(
                                                        text = GeoMath.formatDistance(dist),
                                                        color = p.accentSilver,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else if (placeSearchAttempted) {
                                Text(strings.routeSearchEmpty, color = p.textSecondary, fontSize = 11.5.sp)
                            }
                            if (activeNavRoute != null) {
                                OutlinedButton(
                                    onClick = {
                                        onClearNavigationRoute()
                                        showRouteDialog = false
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, p.dangerTactical),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(strings.routeClearBtn, color = p.dangerTactical, fontSize = 11.5.sp)
                                }
                            }
                        } else {
                            Text(
                                text = strings.routeDialogHint,
                                color = p.textSecondary,
                                fontSize = 12.sp
                            )
                            OutlinedTextField(
                                value = routeInputDraft,
                                onValueChange = { routeInputDraft = it },
                                placeholder = { Text("https://maps.app.goo.gl/...", fontSize = 12.sp) },
                                singleLine = false,
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                        if (clip.isNotBlank()) routeInputDraft = clip
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(strings.routePasteBtn, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                                if (activeNavRoute != null) {
                                    OutlinedButton(
                                        onClick = {
                                            onClearNavigationRoute()
                                            showRouteDialog = false
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, p.dangerTactical)
                                    ) {
                                        Text(strings.routeClearBtn, color = p.dangerTactical, fontSize = 11.5.sp)
                                    }
                                }
                            }
                        }

                        if (!navRouteError.isNullOrBlank()) {
                            Text(navRouteError, color = p.dangerTactical, fontSize = 11.5.sp)
                        }
                    }
                },
                confirmButton = {
                    if (routeDialogTab == 1) {
                        Button(
                            onClick = {
                                if (routeInputDraft.isNotBlank()) {
                                    onLoadNavigationRoute(routeInputDraft)
                                    showRouteDialog = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = p.liveTactical, contentColor = Color(0xFF0A0B0E))
                        ) {
                            Text(strings.routeStartBtn, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRouteDialog = false }) {
                        Text(strings.cancelBtn, color = p.textSecondary)
                    }
                }
            )
        }

        // 2. 1-Tap Long-Range Rider Status Beacon & Manual SOS
        Card(
            colors = CardDefaults.cardColors(containerColor = p.cardSurface),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.riderStatusSectionTitle,
                    color = p.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = RiderStatusType.FUEL_STOP.iconKind,
                        label = RiderStatusType.FUEL_STOP.buttonLabel(strings),
                        accent = p.textPrimary,
                        onClick = { onSendRiderStatus(RiderStatusType.FUEL_STOP) }
                    )
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = RiderStatusType.TRAFFIC_HOLD.iconKind,
                        label = RiderStatusType.TRAFFIC_HOLD.buttonLabel(strings),
                        accent = p.amberTactical,
                        onClick = { onSendRiderStatus(RiderStatusType.TRAFFIC_HOLD) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = RiderStatusType.BIKE_CHECK.iconKind,
                        label = RiderStatusType.BIKE_CHECK.buttonLabel(strings),
                        accent = p.amberTactical,
                        onClick = { onSendRiderStatus(RiderStatusType.BIKE_CHECK) }
                    )
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = RiderStatusType.RIDE_TO_REGROUP.iconKind,
                        label = RiderStatusType.RIDE_TO_REGROUP.buttonLabel(strings),
                        accent = p.liveTactical,
                        onClick = { onSendRiderStatus(RiderStatusType.RIDE_TO_REGROUP) }
                    )
                }

                Button(
                    onClick = onTriggerManualSos,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = p.dangerSoftBg,
                        contentColor = p.dangerTactical
                    ),
                    border = BorderStroke(1.4.dp, p.dangerTactical),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    KonvoxVectorIcon(KonvoxIconKind.SOS_SHIELD, p.dangerTactical, 18.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(strings.manualSosBtn, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun MapLibreVectorMapView(
    centerLat: Double,
    centerLon: Double,
    bearingDeg: Double,
    headingUp: Boolean,
    zoomLevel: Double,
    followTarget: Boolean,
    fitAllTick: Int,
    isDark: Boolean,
    riderName: String,
    isRoadCaptain: Boolean,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSos: SosAlertEvent?,
    activeNavRoute: ActiveNavRouteState?,
    liveColor: Color,
    silverColor: Color,
    amberColor: Color,
    dangerColor: Color,
    textColor: Color,
    onUserGestureUnfollow: (Double, Double, Double) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val styleUrl = if (isDark) STYLE_OPENFREEMAP_DARK else STYLE_OPENFREEMAP_BRIGHT

    remember(context) { MapLibre.getInstance(context.applicationContext) }
    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            setOnTouchListener { view, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN ->
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }
    var mapInstance by remember { mutableStateOf<MapLibreMap?>(null) }
    var loadedStyle by remember { mutableStateOf<Style?>(null) }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onPause()
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            mapInstance = map
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isRotateGesturesEnabled = true
                isTiltGesturesEnabled = true
            }
            map.addOnCameraMoveStartedListener { reason ->
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    val cam = map.cameraPosition
                    cam.target?.let { tgt ->
                        onUserGestureUnfollow(tgt.latitude, tgt.longitude, cam.zoom)
                    }
                }
            }
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(centerLat, centerLon), zoomLevel))
        }
    }

    LaunchedEffect(mapInstance, styleUrl) {
        val map = mapInstance ?: return@LaunchedEffect
        loadedStyle = null
        map.setStyle(styleUrl) { style ->
            installKonvoxVectorLayers(
                style = style,
                isDark = isDark,
                liveColor = liveColor,
                silverColor = silverColor,
                amberColor = amberColor,
                dangerColor = dangerColor,
                textColor = textColor
            )
            loadedStyle = style
        }
    }

    LaunchedEffect(loadedStyle, riderName, isRoadCaptain, localFix, peers, waypoints, activeSos, activeNavRoute) {
        val style = loadedStyle ?: return@LaunchedEffect
        val routeSource = style.getSourceAs<GeoJsonSource>(SRC_KONVOX_ROUTE)
        val markerSource = style.getSourceAs<GeoJsonSource>(SRC_KONVOX_MARKERS)
        val sosSource = style.getSourceAs<GeoJsonSource>(SRC_KONVOX_SOS)

        if (activeNavRoute != null && activeNavRoute.polyline.size >= 2) {
            val pts = activeNavRoute.polyline.map { Point.fromLngLat(it.longitude, it.latitude) }
            routeSource?.setGeoJson(Feature.fromGeometry(LineString.fromLngLats(pts)))
        } else {
            routeSource?.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        }

        val features = mutableListOf<Feature>()
        activeNavRoute?.let { nav ->
            features += Feature.fromGeometry(Point.fromLngLat(nav.destination.longitude, nav.destination.latitude)).apply {
                addStringProperty("icon", "konvox_dest")
                addNumberProperty("heading", 0.0)
                addStringProperty("label", nav.destinationName.take(26))
            }
        }
        waypoints.forEach { wp ->
            val iconId = if (wp.category.isHazard) "konvox_hazard" else "konvox_regroup"
            val suffix = if (wp.confirmCount > 1) " x${wp.confirmCount}" else ""
            features += Feature.fromGeometry(Point.fromLngLat(wp.longitude, wp.latitude)).apply {
                addStringProperty("icon", iconId)
                addNumberProperty("heading", 0.0)
                addStringProperty("label", "${wp.category.labelNameShort()}$suffix")
            }
        }

        peers.forEach { peer ->
            val lat = peer.latitude ?: return@forEach
            val lon = peer.longitude ?: return@forEach
            val iconId = when {
                peer.isRoadCaptain -> "konvox_captain"
                peer.connectionState == PeerConnectionState.DIRECT_1_HOP ||
                    peer.connectionState == PeerConnectionState.RELAYED_MULTI_HOP -> "konvox_peer_mesh"
                peer.connectionState == PeerConnectionState.INTERNET_RELAY_ONLY -> "konvox_peer_relay"
                else -> "konvox_peer_frozen"
            }
            val rcPrefix = if (peer.isRoadCaptain) "Road Captain • " else ""
            val label = if (peer.isLastSeenPinFrozen) {
                "$rcPrefix${peer.displayName} (Last)"
            } else {
                "$rcPrefix${peer.displayName} • ${peer.speedKmh.roundToInt()} km/h"
            }
            features += Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply {
                addStringProperty("icon", iconId)
                addNumberProperty("heading", peer.headingDeg.toDouble())
                addStringProperty("label", label)
            }
        }

        localFix?.let { fix ->
            features += Feature.fromGeometry(Point.fromLngLat(fix.longitude, fix.latitude)).apply {
                addStringProperty("icon", if (isRoadCaptain) "konvox_captain" else "konvox_self")
                addNumberProperty("heading", fix.headingDeg.toDouble())
                addStringProperty("label", if (isRoadCaptain) "Road Captain • $riderName" else riderName)
            }
        }
        markerSource?.setGeoJson(FeatureCollection.fromFeatures(features))

        val sosFeatures = if (activeSos != null && activeSos.state != SosStateType.CANCELLED_OK) {
            listOf(
                Feature.fromGeometry(Point.fromLngLat(activeSos.longitude, activeSos.latitude)).apply {
                    addStringProperty("label", "SOS: ${activeSos.senderName}")
                }
            )
        } else {
            emptyList()
        }
        sosSource?.setGeoJson(FeatureCollection.fromFeatures(sosFeatures))
    }

    LaunchedEffect(mapInstance, followTarget, centerLat, centerLon, bearingDeg, headingUp, zoomLevel) {
        val map = mapInstance ?: return@LaunchedEffect
        val tgt = if (followTarget) {
            LatLng(centerLat, centerLon)
        } else {
            map.cameraPosition.target ?: LatLng(centerLat, centerLon)
        }
        val camPos = CameraPosition.Builder()
            .target(tgt)
            .zoom(zoomLevel)
            .bearing(if (headingUp) bearingDeg else 0.0)
            .tilt(if (headingUp) 32.0 else 0.0)
            .build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(camPos), 320)
    }

    LaunchedEffect(fitAllTick) {
        if (fitAllTick <= 0) return@LaunchedEffect
        val map = mapInstance ?: return@LaunchedEffect
        val pts = buildList {
            localFix?.let { add(LatLng(it.latitude, it.longitude)) }
            peers.forEach { p ->
                if (p.latitude != null && p.longitude != null) {
                    add(LatLng(p.latitude, p.longitude))
                }
            }
            waypoints.forEach { add(LatLng(it.latitude, it.longitude)) }
            activeNavRoute?.let { nav ->
                add(LatLng(nav.destination.latitude, nav.destination.longitude))
                nav.polyline.firstOrNull()?.let { add(LatLng(it.latitude, it.longitude)) }
            }
        }
        if (pts.size >= 2) {
            val bounds = LatLngBounds.Builder().includes(pts).build()
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, 72), 450)
        } else if (pts.size == 1) {
            map.animateCamera(CameraUpdateFactory.newLatLngZoom(pts.first(), 15.0), 400)
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = Modifier.fillMaxSize()
    )
}

private fun installKonvoxVectorLayers(
    style: Style,
    isDark: Boolean,
    liveColor: Color,
    silverColor: Color,
    amberColor: Color,
    dangerColor: Color,
    textColor: Color
) {
    style.addImage("konvox_self", buildChevronBitmap(Color(0xFFEDF1F7).toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 76))
    style.addImage("konvox_captain", buildChevronBitmap(amberColor.toArgb(), Color(0xFFEDF1F7).toArgb(), sizePx = 82))
    style.addImage("konvox_peer_mesh", buildChevronBitmap(liveColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_peer_relay", buildChevronBitmap(silverColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_peer_frozen", buildChevronBitmap(amberColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_hazard", buildHazardBitmap(amberColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 60))
    style.addImage("konvox_regroup", buildRegroupBitmap(silverColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 60))
    style.addImage("konvox_dest", buildRegroupBitmap(liveColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 74))

    if (style.getSource(SRC_KONVOX_ROUTE) == null) {
        style.addSource(GeoJsonSource(SRC_KONVOX_ROUTE))
    }
    if (style.getSource(SRC_KONVOX_SOS) == null) {
        style.addSource(GeoJsonSource(SRC_KONVOX_SOS))
    }
    if (style.getSource(SRC_KONVOX_MARKERS) == null) {
        style.addSource(GeoJsonSource(SRC_KONVOX_MARKERS))
    }

    if (style.getLayer(LYR_KONVOX_ROUTE_CASING) == null) {
        style.addLayer(
            LineLayer(LYR_KONVOX_ROUTE_CASING, SRC_KONVOX_ROUTE).withProperties(
                PropertyFactory.lineWidth(8.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(if (isDark) 0xFF0A0E14.toInt() else 0xFF1F2733.toInt())
            )
        )
    }
    if (style.getLayer(LYR_KONVOX_ROUTE) == null) {
        style.addLayer(
            LineLayer(LYR_KONVOX_ROUTE, SRC_KONVOX_ROUTE).withProperties(
                PropertyFactory.lineWidth(4.5f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineColor(liveColor.toArgb())
            )
        )
    }

    if (style.getLayer(LYR_KONVOX_SOS_HALO) == null) {
        style.addLayer(
            CircleLayer(LYR_KONVOX_SOS_HALO, SRC_KONVOX_SOS).withProperties(
                PropertyFactory.circleRadius(24f),
                PropertyFactory.circleColor(dangerColor.toArgb()),
                PropertyFactory.circleStrokeWidth(2.5f),
                PropertyFactory.circleStrokeColor(Color.White.toArgb())
            )
        )
    }
    if (style.getLayer(LYR_KONVOX_SOS_RING) == null) {
        style.addLayer(
            SymbolLayer(LYR_KONVOX_SOS_RING, SRC_KONVOX_SOS).withProperties(
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(12f),
                PropertyFactory.textColor(Color.White.toArgb()),
                PropertyFactory.textHaloColor(dangerColor.toArgb()),
                PropertyFactory.textHaloWidth(2f),
                PropertyFactory.textOffset(arrayOf(0f, -2.1f)),
                PropertyFactory.textAllowOverlap(true)
            )
        )
    }
    if (style.getLayer(LYR_KONVOX_MARKERS) == null) {
        val haloColor = if (isDark) 0xFF0D1016.toInt() else 0xFFFFFFFF.toInt()
        style.addLayer(
            SymbolLayer(LYR_KONVOX_MARKERS, SRC_KONVOX_MARKERS).withProperties(
                PropertyFactory.iconImage(Expression.get("icon")),
                PropertyFactory.iconRotate(Expression.get("heading")),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.iconSize(0.55f),
                PropertyFactory.textField(Expression.get("label")),
                PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                PropertyFactory.textSize(11.5f),
                PropertyFactory.textColor(textColor.toArgb()),
                PropertyFactory.textHaloColor(haloColor),
                PropertyFactory.textHaloWidth(1.8f),
                PropertyFactory.textOffset(arrayOf(0f, 1.85f)),
                PropertyFactory.textAllowOverlap(false)
            )
        )
    }
}

private fun buildChevronBitmap(fillArgb: Int, strokeArgb: Int, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val cx = sizePx / 2f
    val cy = sizePx / 2f
    val s = sizePx * 0.38f

    val path = AndroidPath().apply {
        moveTo(cx, cy - s)
        lineTo(cx + s * 0.78f, cy + s * 0.85f)
        lineTo(cx, cy + s * 0.42f)
        lineTo(cx - s * 0.78f, cy + s * 0.85f)
        close()
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillArgb
        style = Paint.Style.FILL
    }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strokeArgb
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.08f
        strokeJoin = Paint.Join.ROUND
    }
    c.drawPath(path, fill)
    c.drawPath(path, stroke)
    return bmp
}

private fun buildHazardBitmap(fillArgb: Int, strokeArgb: Int, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val cx = sizePx / 2f
    val r = sizePx * 0.38f
    val path = AndroidPath().apply {
        moveTo(cx, cx - r)
        lineTo(cx + r * 0.92f, cx + r * 0.78f)
        lineTo(cx - r * 0.92f, cx + r * 0.78f)
        close()
    }
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillArgb; style = Paint.Style.FILL }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strokeArgb; style = Paint.Style.STROKE; strokeWidth = sizePx * 0.08f }
    c.drawPath(path, fill)
    c.drawPath(path, stroke)
    return bmp
}

private fun buildRegroupBitmap(fillArgb: Int, strokeArgb: Int, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = AndroidCanvas(bmp)
    val cx = sizePx / 2f
    val r = sizePx * 0.32f
    c.drawCircle(cx, cx, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fillArgb; style = Paint.Style.FILL })
    c.drawCircle(cx, cx, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = strokeArgb; style = Paint.Style.STROKE; strokeWidth = sizePx * 0.07f })
    c.drawCircle(cx, cx, r * 0.42f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); style = Paint.Style.FILL })
    return bmp
}

@Composable
private fun SmallMapBtn(symbol: String, onClick: () -> Unit) {
    val p = LocalRiderPalette.current
    Surface(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable { onClick() },
        color = p.bgCanvas.copy(alpha = 0.88f),
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(symbol, color = p.textPrimary, fontWeight = FontWeight.Black, fontSize = 16.sp)
        }
    }
}

@Composable
private fun TacticalPinButton(
    modifier: Modifier = Modifier,
    icon: KonvoxIconKind,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(13.dp))
            .clickable { onClick() },
        color = p.cardElevated,
        shape = RoundedCornerShape(13.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            KonvoxVectorIcon(kind = icon, tint = accent, size = 16.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun maneuverSymbolFor(type: String, modifier: String?): String {
    if (type == "arrive") return "⚑"
    return when (modifier) {
        "left", "sharp left", "slight left" -> "↰"
        "right", "sharp right", "slight right" -> "↱"
        "uturn" -> "↶"
        else -> "↑"
    }
}

private fun WaypointCategory.labelNameShort(): String = when (this) {
    WaypointCategory.POTHOLE -> "POTHOLE"
    WaypointCategory.SLIPPERY_GRAVEL -> "HAZARD"
    WaypointCategory.ROAD_CLOSED -> "CLOSED"
    WaypointCategory.REGROUP_POINT -> "REGROUP"
}
