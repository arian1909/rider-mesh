package id.touring.ridermesh.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.Typeface
import android.view.MotionEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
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
import id.touring.ridermesh.navigation.GeoMath
import id.touring.ridermesh.navigation.MapTileCacheManager
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import id.touring.ridermesh.ui.icons.KonvoxVectorIcon
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val STYLE_OPENFREEMAP_BRIGHT = "https://tiles.openfreemap.org/styles/bright"
private const val STYLE_OPENFREEMAP_DARK = "https://tiles.openfreemap.org/styles/dark"

private const val SRC_KONVOX_MARKERS = "konvox-markers-src"
private const val SRC_KONVOX_SOS = "konvox-sos-src"
private const val LYR_KONVOX_SOS_HALO = "konvox-sos-halo"
private const val LYR_KONVOX_SOS_RING = "konvox-sos-ring"
private const val LYR_KONVOX_MARKERS = "konvox-markers-layer"

@Composable
fun ConvoyRadarMapSection(
    strings: AppStrings,
    riderName: String,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSosAlert: SosAlertEvent?,
    @Suppress("UNUSED_PARAMETER") tileCacheManager: MapTileCacheManager,
    @Suppress("UNUSED_PARAMETER") tileCacheRevision: Int,
    isCachingArea: Boolean,
    cacheDone: Int,
    cacheTotal: Int,
    @Suppress("UNUSED_PARAMETER") onTileReady: () -> Unit,
    onRequestCacheArea: (lat: Double, lon: Double, isDark: Boolean) -> Unit,
    onDropWaypoint: (WaypointCategory) -> Unit,
    onSendRiderStatus: (RiderStatusType) -> Unit,
    onTriggerManualSos: () -> Unit
) {
    val p = LocalRiderPalette.current
    var showCompassRadar by remember { mutableStateOf(false) }
    var followSelf by remember { mutableStateOf(true) }
    var zoomLevel by remember { mutableDoubleStateOf(15.0) }
    var fitAllTick by remember { mutableIntStateOf(0) }
    var manualLat by remember { mutableDoubleStateOf(localFix?.latitude ?: -6.2088) }
    var manualLon by remember { mutableDoubleStateOf(localFix?.longitude ?: 106.8456) }

    val centerLat = if (followSelf && localFix != null) localFix.latitude else manualLat
    val centerLon = if (followSelf && localFix != null) localFix.longitude else manualLon

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Map / Compass Switcher + MapLibre Vector Viewport + Offline Cache Controls
        Card(
            colors = CardDefaults.cardColors(containerColor = p.cardSurface),
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ModeTogglePill(
                        modifier = Modifier.weight(1f),
                        icon = KonvoxIconKind.TACTICAL_MAP,
                        label = strings.mapViewModeTile,
                        selected = !showCompassRadar,
                        onClick = { showCompassRadar = false }
                    )
                    ModeTogglePill(
                        modifier = Modifier.weight(1f),
                        icon = KonvoxIconKind.RADAR_COMPASS,
                        label = strings.mapViewModeRadar,
                        selected = showCompassRadar,
                        onClick = { showCompassRadar = true }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (p.isDark) Color(0xFF0E1117) else Color(0xFFDCE1EA))
                ) {
                    if (showCompassRadar) {
                        MinimalistCompassCanvas(
                            localFix = localFix,
                            peers = peers,
                            waypoints = waypoints,
                            activeSos = activeSosAlert,
                            isDark = p.isDark,
                            liveColor = p.liveTactical,
                            silverColor = p.accentSilver,
                            amberColor = p.amberTactical,
                            dangerColor = p.dangerTactical,
                            gridColor = p.cardBorder
                        )
                    } else {
                        MapLibreVectorMapView(
                            centerLat = centerLat,
                            centerLon = centerLon,
                            zoomLevel = zoomLevel,
                            followSelf = followSelf,
                            fitAllTick = fitAllTick,
                            isDark = p.isDark,
                            riderName = riderName,
                            localFix = localFix,
                            peers = peers,
                            waypoints = waypoints,
                            activeSos = activeSosAlert,
                            liveColor = p.liveTactical,
                            silverColor = p.accentSilver,
                            amberColor = p.amberTactical,
                            dangerColor = p.dangerTactical,
                            textColor = p.textPrimary,
                            onUserGestureUnfollow = { lat, lon, z ->
                                followSelf = false
                                manualLat = lat
                                manualLon = lon
                                zoomLevel = z
                            }
                        )
                    }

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

                    // Bottom-right Zoom controls in vector map mode
                    if (!showCompassRadar) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SmallMapBtn("+") { zoomLevel = (zoomLevel + 1.0).coerceAtMost(18.5) }
                            SmallMapBtn("-") { zoomLevel = (zoomLevel - 1.0).coerceAtLeast(5.0) }
                        }
                    }
                }

                // Controls strip: Follow / Fit All / Cache Area
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            followSelf = true
                            localFix?.let {
                                manualLat = it.latitude
                                manualLon = it.longitude
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, if (followSelf) p.liveTactical else p.cardBorder)
                    ) {
                        Text(
                            text = strings.mapFollowBtn,
                            color = if (followSelf) p.liveTactical else p.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            followSelf = false
                            fitAllTick++
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Text(
                            text = strings.mapFitAllBtn,
                            color = p.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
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
                        shape = RoundedCornerShape(11.dp),
                        modifier = Modifier.weight(1.25f)
                    ) {
                        Text(
                            text = if (isCachingArea) strings.mapCachingProgress(cacheDone, cacheTotal) else strings.mapCacheAreaBtn,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // 2. GPS Road Hazard & Regroup Pin Controls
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
                    text = strings.hazardDropTitle,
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
                        icon = WaypointCategory.POTHOLE.iconKind,
                        label = WaypointCategory.POTHOLE.label(strings),
                        accent = p.amberTactical,
                        onClick = { onDropWaypoint(WaypointCategory.POTHOLE) }
                    )
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = WaypointCategory.SLIPPERY_GRAVEL.iconKind,
                        label = WaypointCategory.SLIPPERY_GRAVEL.label(strings),
                        accent = p.amberTactical,
                        onClick = { onDropWaypoint(WaypointCategory.SLIPPERY_GRAVEL) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = WaypointCategory.ROAD_CLOSED.iconKind,
                        label = WaypointCategory.ROAD_CLOSED.label(strings),
                        accent = p.dangerTactical,
                        onClick = { onDropWaypoint(WaypointCategory.ROAD_CLOSED) }
                    )
                    TacticalPinButton(
                        modifier = Modifier.weight(1f),
                        icon = WaypointCategory.REGROUP_POINT.iconKind,
                        label = strings.setRegroupHereBtn,
                        accent = p.accentPrimary,
                        onClick = { onDropWaypoint(WaypointCategory.REGROUP_POINT) }
                    )
                }
            }
        }

        // 3. 1-Tap Long-Range Rider Status Beacon & Manual SOS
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
    zoomLevel: Double,
    followSelf: Boolean,
    fitAllTick: Int,
    isDark: Boolean,
    riderName: String,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSos: SosAlertEvent?,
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

    LaunchedEffect(loadedStyle, riderName, localFix, peers, waypoints, activeSos) {
        val style = loadedStyle ?: return@LaunchedEffect
        val markerSource = style.getSourceAs<GeoJsonSource>(SRC_KONVOX_MARKERS)
        val sosSource = style.getSourceAs<GeoJsonSource>(SRC_KONVOX_SOS)

        val features = mutableListOf<Feature>()
        waypoints.forEach { wp ->
            val iconId = if (wp.category.isHazard) "konvox_hazard" else "konvox_regroup"
            features += Feature.fromGeometry(Point.fromLngLat(wp.longitude, wp.latitude)).apply {
                addStringProperty("icon", iconId)
                addNumberProperty("heading", 0.0)
                addStringProperty("label", wp.category.labelNameShort())
            }
        }

        peers.forEach { peer ->
            val lat = peer.latitude ?: return@forEach
            val lon = peer.longitude ?: return@forEach
            val iconId = when (peer.connectionState) {
                PeerConnectionState.DIRECT_1_HOP,
                PeerConnectionState.RELAYED_MULTI_HOP -> "konvox_peer_mesh"
                PeerConnectionState.INTERNET_RELAY_ONLY -> "konvox_peer_relay"
                PeerConnectionState.OUT_OF_RANGE_WAITING -> "konvox_peer_frozen"
            }
            val label = if (peer.isLastSeenPinFrozen) {
                "${peer.displayName} (Last)"
            } else {
                "${peer.displayName} • ${peer.speedKmh.roundToInt()} km/h"
            }
            features += Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply {
                addStringProperty("icon", iconId)
                addNumberProperty("heading", peer.headingDeg.toDouble())
                addStringProperty("label", label)
            }
        }

        localFix?.let { fix ->
            features += Feature.fromGeometry(Point.fromLngLat(fix.longitude, fix.latitude)).apply {
                addStringProperty("icon", "konvox_self")
                addNumberProperty("heading", fix.headingDeg.toDouble())
                addStringProperty("label", riderName)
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

    LaunchedEffect(mapInstance, followSelf, localFix, zoomLevel) {
        val map = mapInstance ?: return@LaunchedEffect
        val tgt = if (followSelf && localFix != null) {
            LatLng(localFix.latitude, localFix.longitude)
        } else {
            map.cameraPosition.target ?: LatLng(centerLat, centerLon)
        }
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(tgt, zoomLevel), 320)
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
    style.addImage("konvox_peer_mesh", buildChevronBitmap(liveColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_peer_relay", buildChevronBitmap(silverColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_peer_frozen", buildChevronBitmap(amberColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 68))
    style.addImage("konvox_hazard", buildHazardBitmap(amberColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 60))
    style.addImage("konvox_regroup", buildRegroupBitmap(silverColor.toArgb(), Color(0xFF0A0B0E).toArgb(), sizePx = 60))

    if (style.getSource(SRC_KONVOX_SOS) == null) {
        style.addSource(GeoJsonSource(SRC_KONVOX_SOS))
    }
    if (style.getSource(SRC_KONVOX_MARKERS) == null) {
        style.addSource(GeoJsonSource(SRC_KONVOX_MARKERS))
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
private fun ModeTogglePill(
    modifier: Modifier = Modifier,
    icon: KonvoxIconKind,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
        color = if (selected) p.accentPrimary else p.cardElevated,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) p.accentPrimary else p.cardBorder)
    ) {
        Row(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            KonvoxVectorIcon(
                kind = icon,
                tint = if (selected) p.heroOnAccent else p.textSecondary,
                size = 15.dp
            )
            Spacer(Modifier.width(6.dp))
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

@Composable
private fun MinimalistCompassCanvas(
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSos: SosAlertEvent?,
    isDark: Boolean,
    liveColor: Color,
    silverColor: Color,
    amberColor: Color,
    dangerColor: Color,
    gridColor: Color
) {
    val labelPaint = remember(isDark) {
        Paint().apply {
            isAntiAlias = true
            color = if (isDark) 0xFFF1F3F6.toInt() else 0xFF111318.toInt()
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val maxRadius = (minOf(size.width, size.height) * 0.41f)

        listOf(0.35f, 0.70f, 1.0f).forEach { factor ->
            drawCircle(
                color = gridColor.copy(alpha = 0.65f),
                radius = maxRadius * factor,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5f)
            )
        }
        drawLine(gridColor.copy(alpha = 0.45f), Offset(cx - maxRadius, cy), Offset(cx + maxRadius, cy), strokeWidth = 1f)
        drawLine(gridColor.copy(alpha = 0.45f), Offset(cx, cy - maxRadius), Offset(cx, cy + maxRadius), strokeWidth = 1f)

        drawContext.canvas.nativeCanvas.drawText("N", cx, cy - maxRadius - 12f, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("S", cx, cy + maxRadius + 28f, labelPaint)

        drawDirectionalChevron(Offset(cx, cy), localFix?.headingDeg?.toDouble() ?: 0.0, Color(0xFFEDF1F7), scale = 1.15f)

        if (localFix == null) return@Canvas

        var maxDist = 300.0
        peers.forEach { p ->
            if (p.latitude != null && p.longitude != null) {
                maxDist = max(maxDist, GeoMath.haversineMeters(localFix.latitude, localFix.longitude, p.latitude, p.longitude))
            }
        }
        waypoints.forEach { wp ->
            maxDist = max(maxDist, GeoMath.haversineMeters(localFix.latitude, localFix.longitude, wp.latitude, wp.longitude))
        }

        drawContext.canvas.nativeCanvas.drawText(GeoMath.formatDistance(maxDist), cx + maxRadius - 36f, cy - 8f, labelPaint)

        fun plotPolar(lat: Double, lon: Double): Offset {
            val d = GeoMath.haversineMeters(localFix.latitude, localFix.longitude, lat, lon)
            val brgRad = Math.toRadians(GeoMath.initialBearingDeg(localFix.latitude, localFix.longitude, lat, lon))
            val r = ((d / maxDist).coerceIn(0.08, 1.0) * maxRadius).toFloat()
            return Offset(cx + (r * sin(brgRad)).toFloat(), cy - (r * cos(brgRad)).toFloat())
        }

        for (wp in waypoints) {
            val pt = plotPolar(wp.latitude, wp.longitude)
            val c = if (wp.category.isHazard) amberColor else silverColor
            drawCircle(c, radius = 9f, center = pt)
        }

        for (peer in peers) {
            val lat = peer.latitude ?: continue
            val lon = peer.longitude ?: continue
            val pt = plotPolar(lat, lon)
            val dist = GeoMath.haversineMeters(localFix.latitude, localFix.longitude, lat, lon)
            val markerColor = when (peer.connectionState) {
                PeerConnectionState.DIRECT_1_HOP,
                PeerConnectionState.RELAYED_MULTI_HOP -> liveColor
                PeerConnectionState.INTERNET_RELAY_ONLY -> silverColor
                PeerConnectionState.OUT_OF_RANGE_WAITING -> amberColor
            }
            drawCircle(markerColor, radius = 11f, center = pt)
            drawContext.canvas.nativeCanvas.drawText(
                "${peer.displayName} (${GeoMath.formatDistance(dist)})",
                pt.x,
                pt.y + 30f,
                labelPaint
            )
        }

        if (activeSos != null && activeSos.state != SosStateType.CANCELLED_OK) {
            val pt = plotPolar(activeSos.latitude, activeSos.longitude)
            drawCircle(dangerColor.copy(alpha = 0.25f), radius = 26f, center = pt)
            drawCircle(dangerColor, radius = 12f, center = pt)
            drawContext.canvas.nativeCanvas.drawText("SOS ${activeSos.senderName}", pt.x, pt.y - 18f, labelPaint)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDirectionalChevron(
    center: Offset,
    headingDeg: Double,
    color: Color,
    scale: Float
) {
    val rad = Math.toRadians(headingDeg)
    val cosA = cos(rad).toFloat()
    val sinA = sin(rad).toFloat()
    fun rot(x: Float, y: Float): Offset = Offset(
        center.x + (x * cosA - y * sinA) * scale,
        center.y + (x * sinA + y * cosA) * scale
    )
    val path = Path().apply {
        moveTo(rot(0f, -15f).x, rot(0f, -15f).y)
        lineTo(rot(11f, 12f).x, rot(11f, 12f).y)
        lineTo(rot(0f, 6f).x, rot(0f, 6f).y)
        lineTo(rot(-11f, 12f).x, rot(-11f, 12f).y)
        close()
    }
    drawPath(path, color = color)
    drawPath(path, color = Color(0xFF0A0B0E), style = Stroke(width = 2.2f))
}

private fun WaypointCategory.labelNameShort(): String = when (this) {
    WaypointCategory.POTHOLE -> "POTHOLE"
    WaypointCategory.SLIPPERY_GRAVEL -> "HAZARD"
    WaypointCategory.ROAD_CLOSED -> "CLOSED"
    WaypointCategory.REGROUP_POINT -> "REGROUP"
}
