package id.touring.ridermesh.ui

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
import androidx.compose.material.icons.rounded.Hub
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
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer
import id.touring.ridermesh.system.RideSessionUiState
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.i18n.AppThemeMode
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import kotlin.math.abs

@Composable
fun ActiveRideScreen(
    contentPadding: PaddingValues,
    strings: AppStrings,
    language: AppLanguage,
    themeMode: AppThemeMode,
    state: RideSessionUiState,
    onToggleLanguage: () -> Unit,
    onCycleThemeMode: () -> Unit,
    onToggleMute: () -> Unit,
    onSendQuickAlert: (QuickAlertType) -> Unit,
    onDismissAlertBanner: () -> Unit,
    onToggleVoiceAlerts: (Boolean) -> Unit,
    onToggleTwsMuteButton: (Boolean) -> Unit,
    onStopRide: () -> Unit
) {
    val p = LocalRiderPalette.current
    var showQrModal by remember { mutableStateOf(false) }
    var showStopConfirm by remember { mutableStateOf(false) }
    var showRideSettings by remember { mutableStateOf(false) }

    val connectedPeersCount = state.peers.count {
        it.connectionState != PeerConnectionState.OUT_OF_RANGE_WAITING
    }
    val waitingPeersCount = state.peers.count {
        it.connectionState == PeerConnectionState.OUT_OF_RANGE_WAITING
    }

    val pulseTransition = rememberInfiniteTransition(label = "micPulse")
    val livePulse by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.14f,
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Vibrant Cockpit Header Card (With Quick Language, Theme, and QR Invite Controls)
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(22.dp),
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
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.radarAccentGradient),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Hub, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.activeConvoy?.convoyName ?: "RiderMesh",
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val pinText = state.activeConvoy?.pinCode
                                ?.takeIf { it.isNotBlank() }
                                ?.let { strings.pinBadge(it) }
                                ?: strings.noPinBadge
                            Text(
                                text = "${strings.codePrefix} ${state.activeConvoy?.convoyId ?: "-"} • $pinText",
                                color = p.electricCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(6.dp))

                        // Language Quick Pill
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { onToggleLanguage() },
                            color = p.cardElevated,
                            shape = RoundedCornerShape(11.dp),
                            border = BorderStroke(1.dp, p.cardBorder)
                        ) {
                            Text(
                                text = language.shortLabel,
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                        Spacer(Modifier.width(6.dp))

                        // Theme Quick Cycle Button
                        IconButton(
                            onClick = onCycleThemeMode,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(p.cardElevated)
                        ) {
                            val themeIcon = when (themeMode) {
                                AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                AppThemeMode.DARK -> Icons.Rounded.DarkMode
                            }
                            Icon(themeIcon, contentDescription = null, tint = p.brandOrange, modifier = Modifier.size(19.dp))
                        }
                        Spacer(Modifier.width(6.dp))

                        // QR Invite Button
                        IconButton(
                            onClick = { showQrModal = true },
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(p.blueSoftBg)
                        ) {
                            Icon(Icons.Rounded.QrCode2, contentDescription = strings.inviteQrTitle, tint = p.electricBlue, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Audio Gear + Auto Noise Reduction Status Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = p.emeraldSoftBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.HeadsetMic, contentDescription = null, tint = p.liveEmerald, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = state.activeAudioGear.shortBadge,
                                    color = p.liveEmerald,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Surface(
                            modifier = Modifier.weight(1f),
                            color = p.violetSoftBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = p.vividViolet, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = strings.autoNoiseBadge,
                                    color = p.vividViolet,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 2. Incoming Quick Alert Banner
            AnimatedVisibility(visible = state.latestQuickAlert != null) {
                state.latestQuickAlert?.let { alert ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(
                                Brush.horizontalGradient(listOf(p.brandOrange, p.brandCrimson))
                            )
                            .clickable { onDismissAlertBanner() }
                            .padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${alert.alertType.emoji} ${strings.signalFromPrefix(alert.senderName)}",
                                    color = Color.White.copy(alpha = 0.9f),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = "${alert.senderName} ${alert.alertType.spokenAnnouncement(strings)}!",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = "${strings.closeBtn} ✕",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. Eye-Catching Animated Gradient Open-Mic Cockpit Card
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        if (state.isMicMuted) p.mutedMicGradient else p.activeMicGradient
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
                        // Outer animated pulse halo
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .scale(if (!state.isMicMuted) livePulse else 1f)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (state.isTransmittingVoice) 0.28f else 0.14f))
                        )
                        // Inner crisp icon orb
                        Box(
                            modifier = Modifier
                                .size(70.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (state.isMicMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(36.dp)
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
                        fontSize = 19.sp,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = if (state.isMicMuted) strings.micMutedHint else strings.micOpenHint,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center
                    )

                    if (!state.isMicMuted) {
                        CockpitVoiceWaveBar(
                            level = state.localMicLevel,
                            speaking = state.isTransmittingVoice
                        )
                    }
                }
            }

            // 4. Multi-Color Convoy Telemetry Roster Card
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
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
                            fontSize = 16.sp,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (waitingPeersCount > 0) {
                            Surface(
                                color = p.orangeSoftBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    text = strings.laggingCountBadge(waitingPeersCount),
                                    color = p.amberAlert,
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
                                .clip(RoundedCornerShape(16.dp))
                                .background(p.cardElevated)
                                .padding(16.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.waitingFriendsEmpty(state.activeConvoy?.convoyName ?: "RiderMesh"),
                                color = p.textSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                lineHeight = 18.sp
                            )
                        }
                    } else {
                        state.peers.forEach { peer ->
                            PeerRiderRow(peer = peer, strings = strings)
                        }
                    }
                }
            }

            // 5. Color-Coded 1-Tap Quick Voice Signals (Wait Up, Hazard, Fuel, Pull Over)
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(15.dp),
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
                            emoji = QuickAlertType.WAIT_FOR_ME.emoji,
                            label = QuickAlertType.WAIT_FOR_ME.buttonLabel(strings),
                            accent = p.amberAlert,
                            softBg = p.orangeSoftBg,
                            onClick = { onSendQuickAlert(QuickAlertType.WAIT_FOR_ME) }
                        )
                        QuickAlertTile(
                            modifier = Modifier.weight(1f),
                            emoji = QuickAlertType.HAZARD_AHEAD.emoji,
                            label = QuickAlertType.HAZARD_AHEAD.buttonLabel(strings),
                            accent = p.brandCrimson,
                            softBg = p.dangerSoftBg,
                            onClick = { onSendQuickAlert(QuickAlertType.HAZARD_AHEAD) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuickAlertTile(
                            modifier = Modifier.weight(1f),
                            emoji = QuickAlertType.NEED_FUEL.emoji,
                            label = QuickAlertType.NEED_FUEL.buttonLabel(strings),
                            accent = p.electricBlue,
                            softBg = p.blueSoftBg,
                            onClick = { onSendQuickAlert(QuickAlertType.NEED_FUEL) }
                        )
                        QuickAlertTile(
                            modifier = Modifier.weight(1f),
                            emoji = QuickAlertType.PULL_OVER.emoji,
                            label = QuickAlertType.PULL_OVER.buttonLabel(strings),
                            accent = p.vividViolet,
                            softBg = p.violetSoftBg,
                            onClick = { onSendQuickAlert(QuickAlertType.PULL_OVER) }
                        )
                    }
                }
            }

            // 6. Clean Audio Alerts & TWS Button Preferences (No manual wind-filter clutter!)
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(modifier = Modifier.padding(15.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showRideSettings = !showRideSettings }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.vividViolet, modifier = Modifier.size(20.dp))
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.voiceAlertsToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(strings.voiceAlertsToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = state.voiceAlertsEnabled, onCheckedChange = onToggleVoiceAlerts)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(strings.twsButtonToggleTitle, color = p.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    Text(strings.twsButtonToggleSub, color = p.textSecondary, fontSize = 11.sp)
                                }
                                Spacer(Modifier.width(8.dp))
                                Switch(checked = state.twsButtonMuteEnabled, onCheckedChange = onToggleTwsMuteButton)
                            }
                        }
                    }
                }
            }

            // 7. Compact Mesh Event Log
            if (state.recentEvents.isNotEmpty()) {
                Surface(
                    color = p.cardSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(13.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(strings.meshActivityLogTitle, color = p.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        state.recentEvents.take(3).forEach { ev ->
                            Text(text = ev, color = p.textPrimary, fontSize = 12.sp)
                        }
                    }
                }
            }

            // 8. End Touring Session Button
            OutlinedButton(
                onClick = { showStopConfirm = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.5.dp, p.dangerRed)
            ) {
                Icon(Icons.Rounded.CallEnd, contentDescription = null, tint = p.dangerRed)
                Spacer(Modifier.width(8.dp))
                Text(strings.endTouringBtn, color = p.dangerRed, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }

    // QR & Code Modal
    if (showQrModal) {
        val convoy = state.activeConvoy
        val qrBitmap = remember(convoy) {
            convoy?.let { QrCodeHelper.generateQrBitmap(it.toQrPayload(), 460) }
        }
        AlertDialog(
            onDismissRequest = { showQrModal = false },
            containerColor = p.cardSurface,
            title = {
                Text(
                    text = strings.inviteQrTitle,
                    color = p.textPrimary,
                    fontWeight = FontWeight.ExtraBold
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = strings.inviteQrDesc(convoy?.convoyName ?: "RiderMesh"),
                        color = p.textSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = convoy?.convoyId ?: "-",
                        color = p.electricBlue,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 32.sp,
                        letterSpacing = 4.sp
                    )
                    if (convoy?.isPinProtected == true) {
                        Text(
                            text = strings.pinBadge(convoy.pinCode),
                            color = p.brandOrange,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                    }
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "QR",
                            modifier = Modifier
                                .size(190.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .border(1.dp, p.cardBorder, RoundedCornerShape(16.dp))
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { showQrModal = false },
                    colors = ButtonDefaults.buttonColors(containerColor = p.electricBlue, contentColor = Color.White)
                ) {
                    Text(strings.closeBtn, fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Confirm End Session
    if (showStopConfirm) {
        AlertDialog(
            onDismissRequest = { showStopConfirm = false },
            containerColor = p.cardSurface,
            title = { Text(strings.endConfirmTitle, color = p.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = strings.endConfirmDesc,
                    color = p.textSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStopConfirm = false
                        onStopRide()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.dangerRed, contentColor = Color.White)
                ) {
                    Text(strings.endConfirmYes, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showStopConfirm = false }) {
                    Text(strings.endConfirmKeepRiding, color = p.electricBlue, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun CockpitVoiceWaveBar(level: Float, speaking: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth(0.76f)
            .height(22.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(Color.Black.copy(alpha = 0.22f))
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
                    .background(Color.White.copy(alpha = if (speaking) 0.95f else 0.35f))
            )
        }
    }
}

@Composable
private fun SelfRiderRow(state: RideSessionUiState, strings: AppStrings) {
    val p = LocalRiderPalette.current
    Surface(
        color = p.cardElevated,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = 1.5.dp,
            color = if (state.isTransmittingVoice && !state.isMicMuted) p.liveEmerald else Color.Transparent
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(p.riderAvatarGradients.first())),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = state.riderName.trim().take(1).uppercase().ifBlank { "R" },
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val label = if (state.bikeLabel.isNotBlank()) "${state.riderName} (${state.bikeLabel})" else state.riderName
                Text(
                    text = "$label • ${strings.youSuffix}",
                    color = p.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.isMicMuted) strings.notifMicMuted else "🎧 ${strings.gearActiveSuffix(state.activeAudioGear.shortBadge)}",
                    color = if (state.isMicMuted) p.dangerRed else p.liveEmerald,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (state.isTransmittingVoice && !state.isMicMuted) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = p.liveEmerald)
            }
        }
    }
}

@Composable
private fun PeerRiderRow(peer: RiderPeer, strings: AppStrings) {
    val p = LocalRiderPalette.current
    val isWaiting = peer.connectionState == PeerConnectionState.OUT_OF_RANGE_WAITING
    val isRelay = peer.connectionState == PeerConnectionState.RELAYED_MULTI_HOP

    val avatarColors = remember(peer.nodeId, p) {
        val idx = (abs(peer.nodeId.hashCode()) % (p.riderAvatarGradients.size - 1)) + 1
        p.riderAvatarGradients[idx]
    }

    val borderColor = when {
        peer.isSpeaking -> p.liveEmerald
        isWaiting -> p.amberAlert.copy(alpha = 0.6f)
        isRelay -> p.electricCyan.copy(alpha = 0.5f)
        else -> Color.Transparent
    }

    Surface(
        color = if (isWaiting) p.orangeSoftBg else p.cardElevated,
        shape = RoundedCornerShape(16.dp),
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        if (isWaiting) Brush.linearGradient(listOf(p.amberAlert, p.brandOrange))
                        else Brush.linearGradient(avatarColors)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = peer.displayName.take(1).uppercase(),
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                val title = if (peer.bikeLabel.isNotBlank()) "${peer.displayName} • ${peer.bikeLabel}" else peer.displayName
                Text(
                    text = title,
                    color = p.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                val rttTag = if (peer.rttMs > 0 && !isWaiting) " • ${peer.rttMs}ms" else ""
                val hopDescription = when (peer.connectionState) {
                    PeerConnectionState.DIRECT_1_HOP -> "🟢 ${strings.direct1Hop(rttTag, peer.audioGear)}"
                    PeerConnectionState.RELAYED_MULTI_HOP -> {
                        val via = peer.viaPeerName?.let { " via $it" } ?: ""
                        "🔵 ${strings.relayMultiHop(peer.hopCount, via, rttTag)}"
                    }
                    PeerConnectionState.OUT_OF_RANGE_WAITING -> "⏳ ${strings.outOfRangeWaiting}"
                }
                Text(
                    text = hopDescription,
                    color = when {
                        isWaiting -> p.amberAlert
                        isRelay -> p.electricCyan
                        else -> p.liveEmerald
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (peer.isMuted && !isWaiting) {
                    Icon(Icons.Rounded.MicOff, contentDescription = "Muted", tint = p.dangerRed, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                } else if (peer.isSpeaking) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = "Speaking", tint = p.liveEmerald, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                }

                if (!isWaiting) {
                    Icon(
                        Icons.Rounded.BatteryStd,
                        contentDescription = null,
                        tint = if (peer.batteryPercent <= 20) p.dangerRed else p.textSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "${peer.batteryPercent}%",
                        color = if (peer.batteryPercent <= 20) p.dangerRed else p.textSecondary,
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
    emoji: String,
    label: String,
    accent: Color,
    softBg: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(15.dp))
            .clickable { onClick() },
        color = softBg,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(text = emoji, fontSize = 17.sp)
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = accent,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
