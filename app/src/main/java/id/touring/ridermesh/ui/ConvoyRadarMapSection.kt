package id.touring.ridermesh.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sinh

@Composable
fun ConvoyRadarMapSection(
    strings: AppStrings,
    riderName: String,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSosAlert: SosAlertEvent?,
    tileCacheManager: MapTileCacheManager,
    tileCacheRevision: Int,
    isCachingArea: Boolean,
    cacheDone: Int,
    cacheTotal: Int,
    onTileReady: () -> Unit,
    onRequestCacheArea: (lat: Double, lon: Double, isDark: Boolean) -> Unit,
    onDropWaypoint: (WaypointCategory) -> Unit,
    onSendRiderStatus: (RiderStatusType) -> Unit,
    onTriggerManualSos: () -> Unit
) {
    val p = LocalRiderPalette.current
    var showCompassRadar by remember { mutableStateOf(false) }
    var followSelf by remember { mutableStateOf(true) }
    var zoom by remember { mutableIntStateOf(14) }
    var manualLat by remember { mutableDoubleStateOf(localFix?.latitude ?: -6.2088) }
    var manualLon by remember { mutableDoubleStateOf(localFix?.longitude ?: 106.8456) }

    val centerLat = if (followSelf && localFix != null) localFix.latitude else manualLat
    val centerLon = if (followSelf && localFix != null) localFix.longitude else manualLon

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Map / Compass Switcher + Zoom & Offline Cache Controls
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

                // Viewport Canvas
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(330.dp)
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
                        SlippyTacticalMapCanvas(
                            centerLat = centerLat,
                            centerLon = centerLon,
                            zoom = zoom,
                            riderName = riderName,
                            localFix = localFix,
                            peers = peers,
                            waypoints = waypoints,
                            activeSos = activeSosAlert,
                            isDark = p.isDark,
                            tileCacheManager = tileCacheManager,
                            tileCacheRevision = tileCacheRevision,
                            onTileReady = onTileReady,
                            onPanDelta = { dxPx, dyPx ->
                                followSelf = false
                                val n = (1 shl zoom) * GeoMath.TILE_SIZE_PX
                                val (cx, cy) = GeoMath.latLonToWorldPixel(manualLat, manualLon, zoom)
                                val nextX = (cx - dxPx).coerceIn(0.0, n - 1.0)
                                val nextY = (cy - dyPx).coerceIn(0.0, n - 1.0)
                                manualLon = (nextX / n) * 360.0 - 180.0
                                val latRad = atan(sinh(PI * (1.0 - 2.0 * nextY / n)))
                                manualLat = Math.toDegrees(latRad)
                            },
                            liveColor = p.liveTactical,
                            silverColor = p.accentSilver,
                            amberColor = p.amberTactical,
                            dangerColor = p.dangerTactical,
                            gridColor = p.cardBorder,
                            textColor = p.textPrimary
                        )
                    }

                    // Top-left telemetry pill inside viewport
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp),
                        color = p.bgCanvas.copy(alpha = 0.86f),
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

                    // Bottom-right Zoom controls in map mode
                    if (!showCompassRadar) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SmallMapBtn("+") { zoom = (zoom + 1).coerceAtMost(17) }
                            SmallMapBtn("-") { zoom = (zoom - 1).coerceAtLeast(10) }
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
                            val coords = buildList {
                                localFix?.let { add(it.latitude to it.longitude) }
                                peers.forEach { if (it.latitude != null && it.longitude != null) add(it.latitude to it.longitude) }
                            }
                            if (coords.isNotEmpty()) {
                                followSelf = false
                                manualLat = coords.map { it.first }.average()
                                manualLon = coords.map { it.second }.average()
                                zoom = 13
                            }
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
                fontWeight = FontWeight.ExtraBold,
                fontSize = 11.5.sp,
                maxLines = 1,
                softWrap = false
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
private fun SlippyTacticalMapCanvas(
    centerLat: Double,
    centerLon: Double,
    zoom: Int,
    riderName: String,
    localFix: LocalGpsFix?,
    peers: List<RiderPeer>,
    waypoints: List<ConvoyWaypoint>,
    activeSos: SosAlertEvent?,
    isDark: Boolean,
    tileCacheManager: MapTileCacheManager,
    tileCacheRevision: Int,
    onTileReady: () -> Unit,
    onPanDelta: (Float, Float) -> Unit,
    liveColor: Color,
    silverColor: Color,
    amberColor: Color,
    dangerColor: Color,
    gridColor: Color,
    textColor: Color
) {
    val labelPaint = remember(textColor) {
        Paint().apply {
            isAntiAlias = true
            color = textColor.toArgb()
            textSize = 27f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    val tileColorFilter = remember(isDark) {
        if (isDark) {
            val r = -0.88f * 0.299f
            val g = -0.88f * 0.587f
            val b = -0.88f * 0.114f
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        r, g, b, 0f, 242f,
                        r, g, b, 0f, 245f,
                        r, g, b, 0f, 250f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else {
            val m = ColorMatrix().apply { setToSaturation(0.78f) }
            ColorFilter.colorMatrix(m)
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(zoom) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onPanDelta(dragAmount.x, dragAmount.y)
                }
            }
    ) {
        // Trigger recomposition on newly fetched tiles
        @Suppress("UNUSED_EXPRESSION")
        tileCacheRevision

        val w = size.width
        val h = size.height
        val (centerWorldX, centerWorldY) = GeoMath.latLonToWorldPixel(centerLat, centerLon, zoom)
        val tileCountAxis = 1 shl zoom

        // 1. Tactical Silverstone grid fallback under tiles
        val step = 52f
        var gx = 0f
        while (gx < w) {
            drawLine(gridColor.copy(alpha = 0.25f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
            gx += step
        }
        var gy = 0f
        while (gy < h) {
            drawLine(gridColor.copy(alpha = 0.25f), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += step
        }

        // 2. Draw visible Slippy Map Tiles
        val minTileX = floor((centerWorldX - w / 2.0) / GeoMath.TILE_SIZE_PX).toInt()
        val maxTileX = floor((centerWorldX + w / 2.0) / GeoMath.TILE_SIZE_PX).toInt()
        val minTileY = floor((centerWorldY - h / 2.0) / GeoMath.TILE_SIZE_PX).toInt().coerceAtLeast(0)
        val maxTileY = floor((centerWorldY + h / 2.0) / GeoMath.TILE_SIZE_PX).toInt().coerceAtMost(tileCountAxis - 1)

        for (tx in minTileX..maxTileX) {
            val wrappedX = ((tx % tileCountAxis) + tileCountAxis) % tileCountAxis
            for (ty in minTileY..maxTileY) {
                val bmp = tileCacheManager.getTileOrFetch(zoom, wrappedX, ty, isDark, onTileReady)
                if (bmp != null) {
                    val left = (tx * GeoMath.TILE_SIZE_PX - centerWorldX + w / 2.0).roundToInt()
                    val top = (ty * GeoMath.TILE_SIZE_PX - centerWorldY + h / 2.0).roundToInt()
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(GeoMath.TILE_SIZE_PX.toInt() + 1, GeoMath.TILE_SIZE_PX.toInt() + 1),
                        colorFilter = tileColorFilter
                    )
                }
            }
        }

        fun toScreen(lat: Double, lon: Double): Offset {
            val (px, py) = GeoMath.latLonToWorldPixel(lat, lon, zoom)
            return Offset((px - centerWorldX + w / 2.0).toFloat(), (py - centerWorldY + h / 2.0).toFloat())
        }

        // 3. Draw Waypoints (Hazards + Regroup Point)
        for (wp in waypoints) {
            val pt = toScreen(wp.latitude, wp.longitude)
            val wpColor = if (wp.category.isHazard) amberColor else silverColor
            if (wp.category.isHazard) {
                val tri = Path().apply {
                    moveTo(pt.x, pt.y - 16f)
                    lineTo(pt.x + 14f, pt.y + 11f)
                    lineTo(pt.x - 14f, pt.y + 11f)
                    close()
                }
                drawPath(tri, color = wpColor)
            } else {
                drawCircle(wpColor, radius = 14f, center = pt)
                drawCircle(Color.White, radius = 5f, center = pt)
            }
            drawContext.canvas.nativeCanvas.drawText(wp.category.labelNameShort(), pt.x, pt.y + 34f, labelPaint)
        }

        // 4. Draw Remote Peers & Last-Seen Frozen Pins
        for (peer in peers) {
            val lat = peer.latitude ?: continue
            val lon = peer.longitude ?: continue
            val pt = toScreen(lat, lon)
            val markerColor = when (peer.connectionState) {
                PeerConnectionState.DIRECT_1_HOP,
                PeerConnectionState.RELAYED_MULTI_HOP -> liveColor
                PeerConnectionState.INTERNET_RELAY_ONLY -> silverColor
                PeerConnectionState.OUT_OF_RANGE_WAITING -> amberColor
            }
            if (peer.isLastSeenPinFrozen) {
                drawCircle(
                    color = amberColor,
                    radius = 22f,
                    center = pt,
                    style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                )
            }
            drawDirectionalChevron(pt, peer.headingDeg.toDouble(), markerColor, scale = 1.0f)
            val tag = if (peer.isLastSeenPinFrozen) {
                "${peer.displayName} (Last)"
            } else {
                "${peer.displayName} • ${peer.speedKmh.roundToInt()} km/h"
            }
            drawContext.canvas.nativeCanvas.drawText(tag, pt.x, pt.y + 38f, labelPaint)
        }

        // 5. Active SOS Crash Marker
        if (activeSos != null && activeSos.state != SosStateType.CANCELLED_OK) {
            val pt = toScreen(activeSos.latitude, activeSos.longitude)
            drawCircle(dangerColor.copy(alpha = 0.25f), radius = 44f, center = pt)
            drawCircle(dangerColor, radius = 22f, center = pt, style = Stroke(4f))
            drawContext.canvas.nativeCanvas.drawText("SOS: ${activeSos.senderName}", pt.x, pt.y - 30f, labelPaint)
        }

        // 6. Self Position Chevron
        localFix?.let { fix ->
            val pt = toScreen(fix.latitude, fix.longitude)
            drawCircle(Color.White.copy(alpha = 0.22f), radius = 26f, center = pt)
            drawDirectionalChevron(pt, fix.headingDeg.toDouble(), Color(0xFFEDF1F7), scale = 1.18f)
            drawContext.canvas.nativeCanvas.drawText(riderName, pt.x, pt.y + 40f, labelPaint)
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

    val tileColorFilter = remember(isDark) {
        if (isDark) {
            val r = -0.88f * 0.299f
            val g = -0.88f * 0.587f
            val b = -0.88f * 0.114f
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        r, g, b, 0f, 242f,
                        r, g, b, 0f, 245f,
                        r, g, b, 0f, 250f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else {
            val m = ColorMatrix().apply { setToSaturation(0.78f) }
            ColorFilter.colorMatrix(m)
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

        // Cardinal labels
        drawContext.canvas.nativeCanvas.drawText("N", cx, cy - maxRadius - 12f, labelPaint)
        drawContext.canvas.nativeCanvas.drawText("S", cx, cy + maxRadius + 28f, labelPaint)

        // Self dot at center
        drawDirectionalChevron(Offset(cx, cy), localFix?.headingDeg?.toDouble() ?: 0.0, Color(0xFFEDF1F7), scale = 1.15f)

        if (localFix == null) return@Canvas

        // Dynamically scale outer ring to farthest known object (min 300m)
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
