package id.touring.ridermesh.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.touring.ridermesh.mesh.WifiDirectMeshTransport
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.NoticeTone
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.WaypointCategory
import id.touring.ridermesh.navigation.GeoMath
import id.touring.ridermesh.navigation.MapTileCacheManager
import id.touring.ridermesh.system.RideSessionUiState
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.i18n.AppThemeMode
import id.touring.ridermesh.ui.icons.KonvoxBrandMark
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import id.touring.ridermesh.ui.icons.KonvoxVectorIcon
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ActiveRideScreen(
    contentPadding: PaddingValues,
    strings: AppStrings,
    language: AppLanguage,
    themeMode: AppThemeMode,
    state: RideSessionUiState,
    tileCacheManager: MapTileCacheManager,
    tileCacheRevision: Int,
    isCachingArea: Boolean,
    cacheDone: Int,
    cacheTotal: Int,
    onToggleLanguage: () -> Unit,
    onCycleThemeMode: () -> Unit,
    onToggleMute: () -> Unit,
    onSendQuickAlert: (QuickAlertType) -> Unit,
    onDismissAlertBanner: () -> Unit,
    onDismissActionNotice: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onDropWaypoint: (WaypointCategory) -> Unit,
    onSendRiderStatus: (RiderStatusType) -> Unit,
    onTriggerManualSos: () -> Unit,
    onCancelCrashCountdown: () -> Unit,
    onDismissSosBanner: () -> Unit,
    onDismissStatusBanner: () -> Unit,
    onTileReady: () -> Unit,
    onRequestCacheArea: (lat: Double, lon: Double, isDark: Boolean) -> Unit,
    onToggleVoiceAlerts: (Boolean) -> Unit,
    onToggleTwsMuteButton: (Boolean) -> Unit,
    onToggleCrashDetection: (Boolean) -> Unit,
    onSetHybridRelayEnabled: (Boolean) -> Unit = {},
    onToggleForceVoiceRelay4g: (Boolean) -> Unit = {},
    onLoadNavigationRoute: (String) -> Unit = {},
    onSelectSearchDestination: (lat: Double, lon: Double, name: String) -> Unit = { _, _, _ -> },
    onClearNavigationRoute: () -> Unit = {},
    onStopRide: () -> Unit
) {
    val p = LocalRiderPalette.current
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Intercom, 1 = Map & Radar
    var showQrModal by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var showRideSettings by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showQrModal -> showQrModal = false
            showStopConfirm -> showStopConfirm = false
            showRideSettings -> showRideSettings = false
            activeTab != 0 -> activeTab = 0
            else -> showStopConfirm = true
        }
    }

    val connectedPeersCount = state.peers.count {
        it.connectionState != PeerConnectionState.OUT_OF_RANGE_WAITING
    }
    val waitingPeersCount = state.peers.count {
        it.connectionState == PeerConnectionState.OUT_OF_RANGE_WAITING
    }

    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val livePulse by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orbScale"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(p.bgTopGlow, p.bgCanvas, p.bgCanvas)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Stealth Metallic Cockpit Header with KONVOX Emblem
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KonvoxBrandMark(size = 40.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.activeConvoy?.convoyName ?: "KONVOX",
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val pinText = state.activeConvoy?.pinCode
                                ?.takeIf { it.isNotBlank() }
                                ?.let { strings.pinBadge(it) }
                                ?: strings.noPinBadge
                            Text(
                                text = "${strings.codePrefix} ${state.activeConvoy?.convoyId ?: "-"} • $pinText",
                                color = p.accentSilver,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                modifier = Modifier
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onToggleLanguage() },
                                color = p.cardElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, p.cardBorder)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = language.shortLabel,
                                        color = p.textPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onCycleThemeMode() },
                                color = p.cardElevated,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, p.cardBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val themeIcon = when (themeMode) {
                                        AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                        AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                        AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                    }
                                    Icon(themeIcon, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(18.dp))
                                }
                            }

                            Surface(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showQrModal = true },
                                color = p.silverSoftBg,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, p.cardBorder)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Rounded.QrCode2, contentDescription = strings.inviteQrTitle, tint = p.textPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = p.tacticalGreenBg,
                            shape = RoundedCornerShape(9.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.HeadsetMic, contentDescription = null, tint = p.liveTactical, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = state.activeAudioGear.shortBadge,
                                    color = p.liveTactical,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        val isSelfCaptain = state.activeConvoy?.isCreator == true
                        val peerCaptain = state.peers.firstOrNull { it.isRoadCaptain }
                        val captainText = when {
                            isSelfCaptain -> "${strings.roadCaptainBadge} • ${strings.youSuffix}"
                            peerCaptain != null -> "${strings.roadCaptainBadge} • ${peerCaptain.displayName}"
                            else -> null
                        }
                        if (captainText != null) {
                            Surface(
                                color = p.bronzeSoftBg,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, p.amberTactical.copy(alpha = 0.55f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    KonvoxVectorIcon(
                                        kind = KonvoxIconKind.MOTO_CHEVRON,
                                        tint = p.amberTactical,
                                        size = 12.dp
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = captainText,
                                        color = p.amberTactical,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        if (state.hybridRelayEnabled) {
                            val rlyColor = when (state.relayStatusLabel) {
                                "RLY:STB" -> p.liveTactical
                                "RLY:MQTT" -> p.amberTactical
                                else -> p.textSecondary
                            }
                            Surface(
                                color = p.cardElevated,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, rlyColor.copy(alpha = 0.55f))
                            ) {
                                Text(
                                    text = state.relayStatusLabel,
                                    color = rlyColor,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }

                    // 1-Tap Connectivity Mode Switcher: Full Offline vs Hybrid Data
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(p.cardElevated)
                            .border(1.dp, p.cardBorder, RoundedCornerShape(11.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val offlineSel = !state.hybridRelayEnabled
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (offlineSel) p.accentPrimary else Color.Transparent)
                                .clickable { onSetHybridRelayEnabled(false) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.modeOfflineBtn,
                                color = if (offlineSel) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (state.hybridRelayEnabled) p.accentPrimary else Color.Transparent)
                                .clickable { onSetHybridRelayEnabled(true) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.modeHybridBtn,
                                color = if (state.hybridRelayEnabled) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 2. 2-Tab Cockpit Switcher: KOKPIT & PETA | TIM & OPSI
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(p.cardSurface)
                    .border(1.dp, p.cardBorder, RoundedCornerShape(15.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                RideTabChip(
                    modifier = Modifier.weight(1f),
                    icon = KonvoxIconKind.TACTICAL_MAP,
                    label = strings.tabCockpit,
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 }
                )
                RideTabChip(
                    modifier = Modifier.weight(1f),
                    icon = KonvoxIconKind.HEADSET_GEAR,
                    label = strings.tabConvoySetup,
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 }
                )
            }

            // Action Confirmation / Hazard Feedback HUD Banner (works on all buttons)
            AnimatedVisibility(visible = state.latestActionNotice != null) {
                state.latestActionNotice?.let { notice ->
                    val (bgCol, accentCol) = when (notice.tone) {
                        NoticeTone.LIVE -> p.tacticalGreenBg to p.liveTactical
                        NoticeTone.AMBER -> p.bronzeSoftBg to p.amberTactical
                        NoticeTone.DANGER -> p.dangerSoftBg to p.dangerTactical
                        NoticeTone.INFO -> p.silverSoftBg to p.accentSilver
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissActionNotice() },
                        color = bgCol,
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.2.dp, accentCol)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KonvoxVectorIcon(notice.iconKind, accentCol, 18.dp)
                            Spacer(Modifier.width(9.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = notice.title,
                                    color = p.textPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp
                                )
                                if (notice.subtitle.isNotBlank()) {
                                    Text(
                                        text = notice.subtitle,
                                        color = p.textSecondary,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            KonvoxVectorIcon(KonvoxIconKind.CLOSE_X, p.textSecondary, 12.dp)
                        }
                    }
                }
            }

            // 3. Emergency Incoming SOS Banner
            AnimatedVisibility(visible = state.activeSosAlert != null) {
                state.activeSosAlert?.let { sos ->
                    val distStr = state.localGpsFix?.let { fix ->
                        GeoMath.formatDistance(GeoMath.haversineMeters(fix.latitude, fix.longitude, sos.latitude, sos.longitude))
                    } ?: "-"
                    val medSuffix = if (sos.medicalTag.isNotBlank()) " • ${sos.medicalTag}" else ""
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = p.dangerSoftBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(2.dp, p.dangerTactical)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                KonvoxVectorIcon(KonvoxIconKind.SOS_SHIELD, p.dangerTactical, 22.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.sosActiveBannerTitle(sos.senderName),
                                    color = p.dangerTactical,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 13.sp,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = strings.sosActiveBannerSub(distStr, sos.preImpactSpeedKmh, medSuffix),
                                color = p.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { activeTab = 0 },
                                    colors = ButtonDefaults.buttonColors(containerColor = p.dangerTactical, contentColor = Color.White),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(strings.tabMapRadar, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                }
                                OutlinedButton(
                                    onClick = onDismissSosBanner,
                                    border = BorderStroke(1.dp, p.dangerTactical),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(strings.sosDismissBtn, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 11.5.sp)
                                }
                            }
                        }
                    }
                }
            }

            // 4. Incoming Quick Alert or Status Banner
            AnimatedVisibility(visible = state.latestQuickAlert != null) {
                state.latestQuickAlert?.let { alert ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissAlertBanner() },
                        color = p.bronzeSoftBg,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.5.dp, p.amberTactical)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(15.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            KonvoxVectorIcon(alert.alertType.iconKind, p.amberTactical, 22.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.signalFromPrefix(alert.senderName),
                                    color = p.amberTactical,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 11.5.sp
                                )
                                Text(
                                    text = "${alert.senderName} ${alert.alertType.spokenAnnouncement(strings)}!",
                                    color = p.textPrimary,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.5.sp
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = p.cardSurface,
                                shape = RoundedCornerShape(9.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    KonvoxVectorIcon(KonvoxIconKind.CLOSE_X, p.textPrimary, 11.dp)
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = strings.closeBtn,
                                        color = p.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = state.latestStatusBanner != null) {
                state.latestStatusBanner?.let { st ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismissStatusBanner() },
                        color = p.slateSoftBg,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, p.accentSilver)
                    ) {
                        Row(
                            modifier = Modifier.padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            KonvoxVectorIcon(st.status.iconKind, p.accentSilver, 19.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${st.senderName} ${st.status.spokenText(strings)}",
                                color = p.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            KonvoxVectorIcon(KonvoxIconKind.CLOSE_X, p.textSecondary, 13.dp)
                        }
                    }
                }
            }

            if (activeTab == 0) {
                // COCKPIT & LIVE MAP TAB: Always-visible Tactical Intercom Dock + Map + Quick Signals
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (state.isMicMuted) p.mutedMicGradient else p.activeMicGradient)
                        .border(
                            width = 1.4.dp,
                            color = when {
                                state.isMicMuted -> p.dangerTactical
                                state.isTransmittingVoice -> p.liveTactical
                                else -> p.cardBorder
                            },
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable { onToggleMute() },
                    color = Color.Transparent,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .scale(if (!state.isMicMuted && state.isTransmittingVoice) livePulse else 1f)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        state.isMicMuted -> p.dangerTactical.copy(alpha = 0.25f)
                                        state.isTransmittingVoice -> p.liveTactical.copy(alpha = 0.28f)
                                        else -> Color.White.copy(alpha = 0.14f)
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = when {
                                    state.isMicMuted -> Color(0xFFFCA5A5)
                                    state.isTransmittingVoice -> Color(0xFF6EE7B7)
                                    else -> Color(0xFFE5E7EB)
                                },
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = when {
                                    state.isMicMuted -> strings.micMutedTitle
                                    state.isTransmittingVoice -> strings.micSpeakingTitle
                                    else -> strings.micOpenTitle
                                },
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!state.isMicMuted) {
                                CockpitVoiceWaveBar(
                                    level = state.localMicLevel,
                                    speaking = state.isTransmittingVoice,
                                    accent = if (state.isTransmittingVoice) p.liveTactical else Color(0xFF9CA3AF)
                                )
                            } else {
                                Text(
                                    text = strings.micMutedHint,
                                    color = Color(0xFFD1D5DB),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { activeTab = 1 },
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "${connectedPeersCount + 1} Rider",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                ConvoyRadarMapSection(
                    strings = strings,
                    riderName = state.riderName,
                    isRoadCaptain = state.activeConvoy?.isCreator == true,
                    localFix = state.localGpsFix,
                    peers = state.peers,
                    waypoints = state.waypoints,
                    activeSosAlert = state.activeSosAlert,
                    activeNavRoute = state.activeNavRoute,
                    isResolvingNavRoute = state.isResolvingNavRoute,
                    navRouteError = state.navRouteError,
                    tileCacheManager = tileCacheManager,
                    tileCacheRevision = tileCacheRevision,
                    isCachingArea = isCachingArea,
                    cacheDone = cacheDone,
                    cacheTotal = cacheTotal,
                    onTileReady = onTileReady,
                    onRequestCacheArea = onRequestCacheArea,
                    onDropWaypoint = onDropWaypoint,
                    onSendRiderStatus = onSendRiderStatus,
                    onTriggerManualSos = onTriggerManualSos,
                    onLoadNavigationRoute = onLoadNavigationRoute,
                    onSelectSearchDestination = onSelectSearchDestination,
                    onClearNavigationRoute = onClearNavigationRoute
                )

                // Quick Voice Signals Card directly accessible on Cockpit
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
                            text = strings.quickSignalsTitle,
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.WAIT_FOR_ME.iconKind,
                                label = QuickAlertType.WAIT_FOR_ME.buttonLabel(strings),
                                accent = p.amberTactical,
                                onClick = { onSendQuickAlert(QuickAlertType.WAIT_FOR_ME) }
                            )
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.HAZARD_AHEAD.iconKind,
                                label = QuickAlertType.HAZARD_AHEAD.buttonLabel(strings),
                                accent = p.dangerTactical,
                                onClick = { onSendQuickAlert(QuickAlertType.HAZARD_AHEAD) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.NEED_FUEL.iconKind,
                                label = QuickAlertType.NEED_FUEL.buttonLabel(strings),
                                accent = p.textPrimary,
                                onClick = { onSendQuickAlert(QuickAlertType.NEED_FUEL) }
                            )
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.PULL_OVER.iconKind,
                                label = QuickAlertType.PULL_OVER.buttonLabel(strings),
                                accent = p.textPrimary,
                                onClick = { onSendQuickAlert(QuickAlertType.PULL_OVER) }
                            )
                        }
                    }
                }
            } else {
                // CONVOY & SETUP TAB: Full Open-Mic Orb + Roster + Quick Voice Signals
                // Macho Gunmetal / Carbon Stealth Open-Mic Orb
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (state.isMicMuted) p.mutedMicGradient else p.activeMicGradient)
                        .border(
                            width = 1.5.dp,
                            color = when {
                                state.isMicMuted -> p.dangerTactical
                                state.isTransmittingVoice -> p.liveTactical
                                else -> p.cardBorder
                            },
                            shape = RoundedCornerShape(24.dp)
                        )
                        .clickable { onToggleMute() }
                        .padding(vertical = 22.dp, horizontal = 18.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(90.dp)
                                    .scale(if (!state.isMicMuted) livePulse else 1f)
                                    .clip(CircleShape)
                                    .background(
                                        if (state.isMicMuted) p.dangerTactical.copy(alpha = 0.2f)
                                        else if (state.isTransmittingVoice) p.liveTactical.copy(alpha = 0.25f)
                                        else Color.White.copy(alpha = 0.08f)
                                    )
                            )
                            Box(
                                modifier = Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (state.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                    contentDescription = null,
                                    tint = when {
                                        state.isMicMuted -> Color(0xFFFCA5A5)
                                        state.isTransmittingVoice -> Color(0xFF6EE7B7)
                                        else -> Color(0xFFE5E7EB)
                                    },
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                        }

                        Text(
                            text = when {
                                state.isMicMuted -> strings.micMutedTitle
                                state.isTransmittingVoice -> strings.micSpeakingTitle
                                else -> strings.micOpenTitle
                            },
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = if (state.isMicMuted) strings.micMutedHint else strings.micOpenHint,
                            color = Color(0xFFD1D5DB),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(strings.autoNoiseBadge, color = Color(0xFFAEB6C2), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (!state.isMicMuted) {
                            CockpitVoiceWaveBar(
                                level = state.localMicLevel,
                                speaking = state.isTransmittingVoice,
                                accent = if (state.isTransmittingVoice) p.liveTactical else Color(0xFF9CA3AF)
                            )
                        }
                    }
                }

                // Convoy Telemetry Roster Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = strings.convoyMembersTitle(connectedPeersCount + 1),
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.5.sp,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (waitingPeersCount > 0) {
                                Surface(color = p.bronzeSoftBg, shape = RoundedCornerShape(9.dp)) {
                                    Text(
                                        text = strings.laggingCountBadge(waitingPeersCount),
                                        color = p.amberTactical,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        SelfRiderRow(state = state, strings = strings)

                        if (state.peers.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(p.cardElevated)
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = strings.waitingFriendsEmpty(state.activeConvoy?.convoyName ?: "KONVOX"),
                                    color = p.textSecondary,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                    lineHeight = 18.sp
                                )
                            }
                        } else {
                            state.peers.forEach { peer ->
                                PeerRiderRow(peer = peer, localFix = state.localGpsFix, strings = strings)
                            }
                        }
                    }
                }

                // Custom Vector Zero-Emoji 1-Tap Quick Voice Signals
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
                            text = strings.quickSignalsTitle,
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.WAIT_FOR_ME.iconKind,
                                label = QuickAlertType.WAIT_FOR_ME.buttonLabel(strings),
                                accent = p.amberTactical,
                                onClick = { onSendQuickAlert(QuickAlertType.WAIT_FOR_ME) }
                            )
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.HAZARD_AHEAD.iconKind,
                                label = QuickAlertType.HAZARD_AHEAD.buttonLabel(strings),
                                accent = p.dangerTactical,
                                onClick = { onSendQuickAlert(QuickAlertType.HAZARD_AHEAD) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.NEED_FUEL.iconKind,
                                label = QuickAlertType.NEED_FUEL.buttonLabel(strings),
                                accent = p.textPrimary,
                                onClick = { onSendQuickAlert(QuickAlertType.NEED_FUEL) }
                            )
                            QuickAlertTile(
                                modifier = Modifier.weight(1f),
                                iconKind = QuickAlertType.PULL_OVER.iconKind,
                                label = QuickAlertType.PULL_OVER.buttonLabel(strings),
                                accent = p.textPrimary,
                                onClick = { onSendQuickAlert(QuickAlertType.PULL_OVER) }
                            )
                        }
                    }
                }
            }

            // 6. Audio Alerts, Headset & Crash SOS Controls
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRideSettings = !showRideSettings }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.rideOptionsTitle,
                            color = p.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            if (showRideSettings) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = p.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = showRideSettings) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.voiceAlertsToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(strings.voiceAlertsToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = state.voiceAlertsEnabled, onCheckedChange = onToggleVoiceAlerts)
                            }

                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.twsButtonToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(strings.twsButtonToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = state.twsButtonMuteEnabled, onCheckedChange = onToggleTwsMuteButton)
                            }

                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.crashDetectionToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(strings.crashDetectionToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = state.crashDetectionEnabled, onCheckedChange = onToggleCrashDetection)
                            }

                            if (state.hybridRelayEnabled) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(strings.voiceRelayToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(strings.voiceRelayToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Switch(checked = state.forceVoiceRelay4g, onCheckedChange = onToggleForceVoiceRelay4g)
                                }
                            }
                        }
                    }
                }
            }

            // 7. Optimized Tactical Activity Log Card
            if (state.recentEvents.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                KonvoxVectorIcon(KonvoxIconKind.MESH_NODES, p.accentSilver, 15.dp)
                                Text(
                                    text = strings.meshActivityLogTitle,
                                    color = p.textPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                            Surface(
                                color = p.silverSoftBg,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "${state.recentEvents.size}",
                                    color = p.accentSilver,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                        if (state.voiceDiagSummary.isNotBlank()) {
                            Surface(
                                color = p.cardElevated,
                                shape = RoundedCornerShape(9.dp),
                                border = BorderStroke(1.dp, p.cardBorder.copy(alpha = 0.6f))
                            ) {
                                Text(
                                    text = state.voiceDiagSummary,
                                    color = p.accentSilver,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 9.dp, vertical = 6.dp)
                                )
                            }
                        }

                        state.recentEvents.take(4).forEach { rawEvent ->
                            val parsed = parseActivityLogEntry(rawEvent)
                            val tint = when (parsed.level) {
                                "LIVE" -> p.liveTactical
                                "DANGER" -> p.dangerTactical
                                "AMBER" -> p.amberTactical
                                else -> p.accentSilver
                            }
                            Surface(
                                color = p.cardElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, p.cardBorder.copy(alpha = 0.7f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 11.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(tint.copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        KonvoxVectorIcon(parsed.iconKind, tint, 14.dp)
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        Text(
                                            text = parsed.tagLabel,
                                            color = tint,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                        Text(
                                            text = parsed.message,
                                            color = p.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 8. End Ride Button
            OutlinedButton(
                onClick = { showStopConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.5.dp, p.dangerTactical)
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = null, tint = p.dangerTactical)
                Spacer(Modifier.width(8.dp))
                Text(strings.endTouringBtn, color = p.dangerTactical, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }

        // Full-Screen 15-Second Auto Crash SOS Countdown Overlay
        if (state.crashCountdown.isCountingDown) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xF01C0B0D))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    KonvoxVectorIcon(KonvoxIconKind.SOS_SHIELD, Color(0xFFFCA5A5), 64.dp)
                    Text(
                        text = strings.sosCountdownTitle,
                        color = Color.White,
                        fontWeight = FontWeight.Black,
                        fontSize = 22.sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${state.crashCountdown.remainingSeconds}",
                        color = Color(0xFFFCA5A5),
                        fontWeight = FontWeight.Black,
                        fontSize = 68.sp
                    )
                    Text(
                        text = strings.sosCountdownDesc(state.crashCountdown.remainingSeconds),
                        color = Color(0xFFE5E7EB),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = onCancelCrashCountdown,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = p.liveTactical,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                    ) {
                        Text(strings.sosCancelSafeBtn, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                    OutlinedButton(
                        onClick = onTriggerManualSos,
                        border = BorderStroke(1.5.dp, Color(0xFFFCA5A5)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.sosSendNowBtn, color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    if (showQrModal) {
        val convoy = state.activeConvoy
        var qrModeWifiBridge by remember { mutableStateOf(false) }
        val qrBitmap = remember(convoy, qrModeWifiBridge) {
            convoy?.let {
                val payload = if (qrModeWifiBridge) {
                    WifiDirectMeshTransport.wifiJoinQrPayload(it)
                } else {
                    it.toQrPayload()
                }
                QrCodeHelper.generateQrBitmap(payload, 460)
            }
        }
        AlertDialog(
            onDismissRequest = { showQrModal = false },
            containerColor = p.cardSurface,
            title = { Text(strings.inviteQrTitle, color = p.textPrimary, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.cardElevated)
                            .border(1.dp, p.cardBorder, RoundedCornerShape(12.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (!qrModeWifiBridge) p.accentPrimary else Color.Transparent)
                                .clickable { qrModeWifiBridge = false }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.qrModeRoomBtn,
                                color = if (!qrModeWifiBridge) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (qrModeWifiBridge) p.accentPrimary else Color.Transparent)
                                .clickable { qrModeWifiBridge = true }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.qrModeWifiBridgeBtn,
                                color = if (qrModeWifiBridge) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    Text(
                        text = if (qrModeWifiBridge) strings.qrWifiBridgeHint else strings.inviteQrDesc(convoy?.convoyName ?: "KONVOX"),
                        color = p.textSecondary,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center
                    )
                    if (!qrModeWifiBridge) {
                        Text(convoy?.convoyId ?: "-", color = p.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, letterSpacing = 4.sp)
                        if (convoy?.isPinProtected == true) {
                            Text(strings.pinBadge(convoy.pinCode), color = p.amberTactical, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        }
                    } else if (convoy != null) {
                        Text(
                            text = WifiDirectMeshTransport.deriveNetworkName(convoy.convoyId),
                            color = p.accentSilver,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR",
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, p.cardBorder, RoundedCornerShape(14.dp))
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showQrModal = false },
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent)
                ) {
                    Text(strings.closeBtn, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            containerColor = p.cardSurface,
            title = { Text(strings.endConfirmTitle, color = p.textPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(strings.endConfirmDesc, color = p.textSecondary, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirm = false
                        onStopRide()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.dangerTactical, contentColor = Color.White)
                ) {
                    Text(strings.endConfirmYes, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(strings.endConfirmKeepRiding, color = p.textPrimary, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun RideTabChip(
    modifier: Modifier = Modifier,
    icon: KonvoxIconKind,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) p.accentPrimary else Color.Transparent)
            .clickable { onClick() }
            .padding(vertical = 10.dp, horizontal = 8.dp),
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
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CockpitVoiceWaveBar(level: Float, speaking: Boolean, accent: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.76f)
            .height(22.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.25f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val count = 14
        for (i in 0 until count) {
            val arch = (0.4f + 0.6f * kotlin.math.sin(Math.PI * (i + 1) / (count + 1))).toFloat()
            val h = if (speaking) (level * arch * 1.5f).coerceIn(0.22f, 1f) else 0.2f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height((14 * h).dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(accent.copy(alpha = if (speaking) 0.95f else 0.4f))
            )
        }
    }
}

@Composable
private fun SelfRiderRow(state: RideSessionUiState, strings: AppStrings) {
    val p = LocalRiderPalette.current
    Surface(
        color = p.cardElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, if (state.isTransmittingVoice && !state.isMicMuted) p.liveTactical else Color.Transparent)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(p.riderAvatarGradients.first())),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = state.riderName.trim().take(1).uppercase().ifBlank { "R" },
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val label = if (state.bikeLabel.isNotBlank()) "${state.riderName} (${state.bikeLabel})" else state.riderName
                    Text(
                        text = "$label • ${strings.youSuffix}",
                        color = p.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (state.activeConvoy?.isCreator == true) {
                        Surface(
                            color = p.bronzeSoftBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, p.amberTactical.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = strings.roadCaptainBadge,
                                color = p.amberTactical,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                val speedSuffix = state.localGpsFix?.let { " • ${it.speedKmh.roundToInt()} km/h" } ?: ""
                Text(
                    text = if (state.isMicMuted) strings.notifMicMuted else "${strings.gearActiveSuffix(state.activeAudioGear.shortBadge)}$speedSuffix",
                    color = if (state.isMicMuted) p.dangerTactical else p.liveTactical,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (state.isTransmittingVoice && !state.isMicMuted) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = p.liveTactical)
            }
        }
    }
}

@Composable
private fun PeerRiderRow(peer: RiderPeer, localFix: LocalGpsFix?, strings: AppStrings) {
    val p = LocalRiderPalette.current
    val isWaiting = peer.connectionState == PeerConnectionState.OUT_OF_RANGE_WAITING
    val isRelay = peer.connectionState == PeerConnectionState.RELAYED_MULTI_HOP
    val isInternetOnly = peer.connectionState == PeerConnectionState.INTERNET_RELAY_ONLY

    val avatarColors = remember(peer.nodeId, p) {
        val idx = (abs(peer.nodeId.hashCode()) % (p.riderAvatarGradients.size - 1)) + 1
        p.riderAvatarGradients[idx]
    }

    val borderColor = when {
        peer.isSpeaking -> p.liveTactical
        isWaiting -> p.amberTactical.copy(alpha = 0.6f)
        isInternetOnly || isRelay -> p.accentSlate.copy(alpha = 0.6f)
        else -> Color.Transparent
    }

    val distBadge = if (localFix != null && peer.latitude != null && peer.longitude != null) {
        " • ${GeoMath.formatDistance(GeoMath.haversineMeters(localFix.latitude, localFix.longitude, peer.latitude, peer.longitude))}"
    } else ""

    Surface(
        color = if (isWaiting) p.bronzeSoftBg else p.cardElevated,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, borderColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(avatarColors)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = peer.displayName.take(1).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val title = if (peer.bikeLabel.isNotBlank()) "${peer.displayName} • ${peer.bikeLabel}" else peer.displayName
                    Text(
                        text = "$title$distBadge",
                        color = p.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (peer.isRoadCaptain) {
                        Surface(
                            color = p.bronzeSoftBg,
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, p.amberTactical.copy(alpha = 0.6f))
                        ) {
                            Text(
                                text = strings.roadCaptainBadge,
                                color = p.amberTactical,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                val rttTag = if (peer.rttMs > 0 && !isWaiting && !isInternetOnly) " • ${peer.rttMs}ms" else ""
                val hopDescription = when (peer.connectionState) {
                    PeerConnectionState.DIRECT_1_HOP -> strings.direct1Hop(rttTag, peer.audioGear)
                    PeerConnectionState.RELAYED_MULTI_HOP -> {
                        val via = peer.viaPeerName?.let { " via $it" } ?: ""
                        strings.relayMultiHop(peer.hopCount, via, rttTag)
                    }
                    PeerConnectionState.INTERNET_RELAY_ONLY -> "${strings.internetRelayOnly} • ${peer.speedKmh.roundToInt()} km/h"
                    PeerConnectionState.OUT_OF_RANGE_WAITING ->
                        if (peer.isLastSeenPinFrozen) "${strings.outOfRangeWaiting} (${strings.lastSeenPinFrozen})" else strings.outOfRangeWaiting
                }
                Text(
                    text = hopDescription,
                    color = when {
                        isWaiting -> p.amberTactical
                        isInternetOnly || isRelay -> p.accentSilver
                        else -> p.liveTactical
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (peer.isMuted && !isWaiting && !isInternetOnly) {
                    Icon(Icons.Rounded.MicOff, contentDescription = "Muted", tint = p.dangerTactical, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                } else if (peer.isSpeaking) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = "Speaking", tint = p.liveTactical, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                }

                if (!isWaiting) {
                    Icon(
                        Icons.Rounded.BatteryStd,
                        contentDescription = null,
                        tint = if (peer.batteryPercent <= 20) p.dangerTactical else p.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${peer.batteryPercent}%",
                        color = if (peer.batteryPercent <= 20) p.dangerTactical else p.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickAlertTile(
    modifier: Modifier = Modifier,
    iconKind: KonvoxIconKind,
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Surface(
        modifier = modifier
            .height(52.dp)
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
            KonvoxVectorIcon(kind = iconKind, tint = accent, size = 16.dp)
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                color = accent,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.5.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private data class ParsedActivityLog(
    val tagLabel: String,
    val message: String,
    val iconKind: KonvoxIconKind,
    val level: String
)

private fun parseActivityLogEntry(raw: String): ParsedActivityLog {
    val trimmed = raw.trim()
    val closeBracket = if (trimmed.startsWith("[")) trimmed.indexOf(']') else -1
    val tag = if (closeBracket > 1) trimmed.substring(1, closeBracket).uppercase() else "INFO"
    val body = if (closeBracket > 1 && closeBracket + 1 < trimmed.length) {
        trimmed.substring(closeBracket + 1).trim()
    } else {
        trimmed
    }
    return when (tag) {
        "LIVE" -> ParsedActivityLog("LIVE", body, KonvoxIconKind.MESH_NODES, "LIVE")
        "JOIN", "SYNC" -> ParsedActivityLog("MESH", body, KonvoxIconKind.MESH_NODES, "LIVE")
        "ALERT", "WARN" -> ParsedActivityLog("SINYAL", body, KonvoxIconKind.HAZARD_TRIANGLE, "AMBER")
        "SOS" -> ParsedActivityLog("SOS", body, KonvoxIconKind.SOS_SHIELD, "DANGER")
        "STATUS" -> ParsedActivityLog("STATUS", body, KonvoxIconKind.TRAFFIC_SIGNAL, "INFO")
        "PIN", "GPS" -> ParsedActivityLog("LOKASI", body, KonvoxIconKind.TACTICAL_MAP, "INFO")
        "WAIT" -> ParsedActivityLog("JARAK", body, KonvoxIconKind.WAIT_CLOCK, "AMBER")
        else -> ParsedActivityLog(tag, body, KonvoxIconKind.MESH_NODES, "INFO")
    }
}
