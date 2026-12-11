package id.touring.ridermesh.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.touring.ridermesh.audio.ActiveAudioGear
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.DiscoveredConvoy
import id.touring.ridermesh.system.ReadinessSnapshot
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.i18n.AppThemeMode
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import kotlin.math.sin

@Composable
fun HomeLobbyScreen(
    contentPadding: PaddingValues,
    strings: AppStrings,
    language: AppLanguage,
    themeMode: AppThemeMode,
    readiness: ReadinessSnapshot,
    riderName: String,
    bikeLabel: String,
    audioGear: ActiveAudioGear,
    isMicTesting: Boolean,
    micLevel: Float,
    micVoiceActive: Boolean,
    discoveredConvoys: List<DiscoveredConvoy>,
    lastConvoy: ConvoyConfig?,
    hasDismissedOemHint: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableWifi: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onOpenBluetoothPairing: () -> Unit,
    onEnableLocation: () -> Unit,
    onUnlockBatteryOptimization: () -> Unit,
    onOpenOemSettings: () -> Unit,
    onDismissOemHint: () -> Unit,
    onOpenGuide: () -> Unit,
    onUpdateProfile: (name: String, bike: String) -> Unit,
    onToggleMicTest: () -> Unit,
    onCreateConvoy: (name: String, pin: String) -> Unit,
    onJoinConvoy: (ConvoyConfig) -> Unit
) {
    val p = LocalRiderPalette.current
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showManualJoinDialog by remember { mutableStateOf(false) }
    var pinPromptTarget by remember { mutableStateOf<DiscoveredConvoy?>(null) }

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
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Brand Top Bar (Left weighted 1f + non-wrapping Guide pill -> NEVER squishes!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(p.heroCtaGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RiderMesh",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.appTagline,
                        fontSize = 12.sp,
                        color = p.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onOpenGuide() },
                    color = p.violetSoftBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, p.vividViolet.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            tint = p.vividViolet,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = strings.guideBtn,
                            color = p.vividViolet,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 2. Bilingual (ID / EN) & Theme (System / Light / Dark) Control Strip
            LanguageAndThemeBar(
                strings = strings,
                language = language,
                themeMode = themeMode,
                onSelectLanguage = onSelectLanguage,
                onSelectThemeMode = onSelectThemeMode
            )

            // 3. Automated System Readiness Banner / Checklist
            AutomatedReadinessCard(
                strings = strings,
                language = language,
                readiness = readiness,
                hasDismissedOemHint = hasDismissedOemHint,
                onRequestPermissions = onRequestPermissions,
                onEnableWifi = onEnableWifi,
                onEnableBluetooth = onEnableBluetooth,
                onEnableLocation = onEnableLocation,
                onUnlockBatteryOptimization = onUnlockBatteryOptimization,
                onOpenOemSettings = onOpenOemSettings,
                onDismissOemHint = onDismissOemHint
            )

            // 4. Eye-Catching Hero CTA: START TOURING CONVOY
            HeroCreateConvoyCard(
                strings = strings,
                onClick = {
                    if (!readiness.allPermissionsGranted) {
                        onRequestPermissions()
                    } else {
                        showCreateDialog = true
                    }
                }
            )

            // 5. Rejoin Last Convoy (1-Tap Quick Resume)
            if (lastConvoy != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clickable {
                            if (!readiness.allPermissionsGranted) {
                                onRequestPermissions()
                            } else {
                                onJoinConvoy(lastConvoy)
                            }
                        },
                    color = p.cardSurface,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.5.dp, p.electricCyan.copy(alpha = 0.55f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(p.blueSoftBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = p.electricBlue, modifier = Modifier.size(22.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.rejoinLastLabel,
                                color = p.electricCyan,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = "${lastConvoy.convoyName} • ${lastConvoy.convoyId}",
                                color = p.textPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.radarAccentGradient)
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = strings.joinBtn,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 6. Live Nearby Active Convoys Radar Card
            NearbyConvoysRadarCard(
                strings = strings,
                canScan = readiness.canStartMeshMinimum,
                discoveredConvoys = discoveredConvoys,
                onOpenManualCode = { showManualJoinDialog = true },
                onJoinClicked = { convoy ->
                    if (convoy.requiresPin) {
                        pinPromptTarget = convoy
                    } else {
                        onJoinConvoy(
                            ConvoyConfig(
                                convoyId = convoy.convoyId,
                                convoyName = convoy.convoyName,
                                pinCode = ""
                            )
                        )
                    }
                }
            )

            // 7. Rider Identity + Headset Auto-Router + Auto Noise Reduction Mic Studio
            RiderAndAudioStudioCard(
                strings = strings,
                riderName = riderName,
                bikeLabel = bikeLabel,
                audioGear = audioGear,
                isMicTesting = isMicTesting,
                micLevel = micLevel,
                micVoiceActive = micVoiceActive,
                onEditProfile = { showEditProfileDialog = true },
                onPairBluetooth = onOpenBluetoothPairing,
                onToggleMicTest = {
                    if (readiness.allPermissionsGranted) onToggleMicTest() else onRequestPermissions()
                }
            )
        }
    }

    // Dialog: Edit Rider Name & Bike
    if (showEditProfileDialog) {
        var nameInput by remember { mutableStateOf(riderName) }
        var bikeInput by remember { mutableStateOf(bikeLabel) }
        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            containerColor = p.cardSurface,
            title = { Text(strings.editProfileDialogTitle, color = p.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it.take(20) },
                        label = { Text(strings.nicknameFieldLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = bikeInput,
                        onValueChange = { bikeInput = it.take(16) },
                        label = { Text(strings.bikeFieldLabel) },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateProfile(nameInput, bikeInput)
                        showEditProfileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.electricBlue, contentColor = Color.White)
                ) {
                    Text(strings.saveBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text(strings.cancelBtn, color = p.textSecondary)
                }
            }
        )
    }

    // Dialog: Create Convoy
    if (showCreateDialog) {
        var groupName by remember(language) { mutableStateOf(strings.defaultConvoyName) }
        var groupPin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = p.cardSurface,
            title = { Text(strings.createDialogTitle, color = p.textPrimary, fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.createDialogDesc,
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = groupName,
                        onValueChange = { groupName = it.take(20) },
                        label = { Text(strings.convoyNameLabel) },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = groupPin,
                        onValueChange = { groupPin = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(strings.pinOptionalLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCreateDialog = false
                        onCreateConvoy(groupName, groupPin)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.brandOrange, contentColor = Color.White)
                ) {
                    Text(strings.startMeshNowBtn, fontWeight = FontWeight.ExtraBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text(strings.cancelBtn, color = p.textSecondary)
                }
            }
        )
    }

    // Dialog: Enter PIN for Protected Convoy
    pinPromptTarget?.let { target ->
        var enteredPin by remember { mutableStateOf("") }
        var pinError by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { pinPromptTarget = null },
            containerColor = p.cardSurface,
            title = { Text(strings.enterPinDialogTitle(target.convoyName), color = p.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = enteredPin,
                        onValueChange = {
                            enteredPin = it.filter { ch -> ch.isDigit() }.take(4)
                            pinError = false
                        },
                        label = { Text(strings.pin4DigitsLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = pinError
                    )
                    if (pinError) {
                        Text(strings.wrongPinError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val verifier = ConvoyConfig.computePinVerifier(target.convoyId, enteredPin)
                        if (verifier == target.pinVerifier) {
                            pinPromptTarget = null
                            onJoinConvoy(
                                ConvoyConfig(
                                    convoyId = target.convoyId,
                                    convoyName = target.convoyName,
                                    pinCode = enteredPin
                                )
                            )
                        } else {
                            pinError = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.electricBlue, contentColor = Color.White)
                ) {
                    Text(strings.joinBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pinPromptTarget = null }) {
                    Text(strings.cancelBtn, color = p.textSecondary)
                }
            }
        )
    }

    // Dialog: Manual Join by Code
    if (showManualJoinDialog) {
        var codeInput by remember { mutableStateOf("") }
        var pinInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualJoinDialog = false },
            containerColor = p.cardSurface,
            title = { Text(strings.manualJoinTitle, color = p.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.manualJoinDesc,
                        color = p.textSecondary,
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.uppercase().trim().take(6) },
                        label = { Text(strings.convoyCodeFieldLabel) },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { pinInput = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(strings.pinOptionalLabel) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = codeInput.length >= 3,
                    onClick = {
                        showManualJoinDialog = false
                        onJoinConvoy(
                            ConvoyConfig(
                                convoyId = codeInput.uppercase(),
                                convoyName = "${strings.codePrefix} $codeInput",
                                pinCode = pinInput
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = p.electricBlue, contentColor = Color.White)
                ) {
                    Text(strings.joinMeshBtn, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualJoinDialog = false }) {
                    Text(strings.cancelBtn, color = p.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun LanguageAndThemeBar(
    strings: AppStrings,
    language: AppLanguage,
    themeMode: AppThemeMode,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit
) {
    val p = LocalRiderPalette.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Language Pill Toggle: ID | EN
        Surface(
            color = p.cardSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
                AppLanguage.entries.forEach { lang ->
                    val selected = lang == language
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (selected) p.radarAccentGradient
                                else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                            )
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lang.shortLabel,
                            color = if (selected) Color.White else p.textSecondary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // Theme Mode Segmented Selector: System | Light | Dark
        Surface(
            modifier = Modifier.weight(1f),
            color = p.cardSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val options = listOf(
                    Triple(AppThemeMode.SYSTEM, Icons.Rounded.BrightnessAuto, strings.themeSystem),
                    Triple(AppThemeMode.LIGHT, Icons.Rounded.LightMode, strings.themeLight),
                    Triple(AppThemeMode.DARK, Icons.Rounded.DarkMode, strings.themeDark)
                )
                options.forEach { (mode, icon, label) ->
                    val selected = mode == themeMode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(
                                if (selected) {
                                    Brush.horizontalGradient(listOf(p.brandOrange, p.brandCrimson))
                                } else {
                                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                                }
                            )
                            .clickable { onSelectThemeMode(mode) }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (selected) Color.White else p.textSecondary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = label,
                                color = if (selected) Color.White else p.textSecondary,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCreateConvoyCard(
    strings: AppStrings,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(LocalRiderPalette.current.heroCtaGradient)
            .clickable { onClick() }
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.createConvoyTitle,
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.createConvoySubtitle,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        maxLines = 2
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Glassmorphic Feature Pills (Zero specific user count!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(strings.chipBikes, strings.chipFullDuplex, strings.chipOffline).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.22f))
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = tag,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyConvoysRadarCard(
    strings: AppStrings,
    canScan: Boolean,
    discoveredConvoys: List<DiscoveredConvoy>,
    onOpenManualCode: () -> Unit,
    onJoinClicked: (DiscoveredConvoy) -> Unit
) {
    val p = LocalRiderPalette.current
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val radarScale by pulseTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "radarScale"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(p.blueSoftBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = p.electricCyan,
                        modifier = Modifier
                            .size(22.dp)
                            .scale(if (canScan) radarScale else 1f)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.nearbyConvoysTitle,
                        color = p.textPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = strings.nearbyConvoysSub,
                        color = p.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenManualCode() },
                    color = p.blueSoftBg,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Key, contentDescription = null, tint = p.electricBlue, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.enterCodeBtn,
                            color = p.electricBlue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (discoveredConvoys.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(p.cardElevated)
                        .padding(vertical = 18.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .scale(if (canScan) radarScale else 1f)
                                .clip(CircleShape)
                                .background(if (canScan) p.electricCyan else p.amberAlert)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (canScan) strings.scanningNearby else strings.enablePermissionsToScan,
                            color = p.textSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
            } else {
                discoveredConvoys.forEach { convoy ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = p.cardElevated,
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.5.dp, p.electricCyan.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (convoy.requiresPin) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        contentDescription = null,
                                        tint = if (convoy.requiresPin) p.amberAlert else p.liveEmerald,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = convoy.convoyName,
                                        color = p.textPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${strings.riderPrefix}: ${convoy.sampleRiderName} • ${strings.codePrefix} ${convoy.convoyId}",
                                    color = p.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.radarAccentGradient)
                                    .clickable { onJoinClicked(convoy) }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = strings.joinBtn,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RiderAndAudioStudioCard(
    strings: AppStrings,
    riderName: String,
    bikeLabel: String,
    audioGear: ActiveAudioGear,
    isMicTesting: Boolean,
    micLevel: Float,
    micVoiceActive: Boolean,
    onEditProfile: () -> Unit,
    onPairBluetooth: () -> Unit,
    onToggleMicTest: () -> Unit
) {
    val p = LocalRiderPalette.current

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Rider Identity Tile with Colorful Gradient Avatar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.cardElevated)
                    .clickable { onEditProfile() }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(p.riderAvatarGradients.first())
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = riderName.trim().take(1).uppercase().ifBlank { "R" },
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.identityLabel,
                        color = p.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                    Text(
                        text = if (bikeLabel.isNotBlank()) "$riderName • $bikeLabel" else riderName,
                        color = p.textPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = p.orangeSoftBg,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = p.brandOrange, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.editBtn,
                            color = p.brandOrange,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // Headset / TWS Auto-Detection Row (Clean, zero text squeeze!)
            Surface(
                color = if (audioGear.isHeadsetConnected) p.emeraldSoftBg else p.orangeSoftBg,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    if (audioGear.isHeadsetConnected) p.liveEmerald.copy(alpha = 0.4f)
                    else p.amberAlert.copy(alpha = 0.4f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (audioGear.isHeadsetConnected) p.liveEmerald.copy(alpha = 0.2f)
                                else p.amberAlert.copy(alpha = 0.2f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.HeadsetMic,
                            contentDescription = null,
                            tint = if (audioGear.isHeadsetConnected) p.liveEmerald else p.amberAlert,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val title = when {
                            audioGear.isBluetooth -> "TWS / BT (${audioGear.deviceName})"
                            audioGear.isWired -> audioGear.deviceName
                            else -> strings.btDisconnectedTitle
                        }
                        Text(
                            text = title,
                            color = p.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (audioGear.isHeadsetConnected) strings.btConnectedHint else strings.btDisconnectedHint,
                            color = if (audioGear.isHeadsetConnected) p.liveEmerald else p.amberAlert,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    if (!audioGear.isHeadsetConnected) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { onPairBluetooth() },
                            color = p.brandOrange,
                            shape = RoundedCornerShape(11.dp)
                        ) {
                            Text(
                                text = strings.pairBtBtn,
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            // Built-in Auto Wind & Noise Reduction Badge + Live Multi-Bar Equalizer Test
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(p.violetSoftBg)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = p.vividViolet,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.autoNoiseBadge,
                    color = p.vividViolet,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onToggleMicTest() },
                color = p.cardElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (isMicTesting) p.electricCyan else p.cardBorder
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp, horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        if (isMicTesting) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = if (isMicTesting) p.brandCrimson else p.electricCyan,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isMicTesting) strings.testMicStop else strings.testMicStart,
                        color = p.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }
            }

            AnimatedVisibility(visible = isMicTesting) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpectrumBarsVisualizer(level = micLevel, active = micVoiceActive)
                    Text(
                        text = if (micVoiceActive) "🟢 ${strings.testMicDetected}" else "🔇 ${strings.testMicFiltering}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (micVoiceActive) p.liveEmerald else p.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
fun SpectrumBarsVisualizer(
    level: Float,
    active: Boolean,
    barCount: Int = 16
) {
    val p = LocalRiderPalette.current
    val barColors = listOf(p.liveEmerald, p.electricCyan, p.electricBlue, p.vividViolet, p.brandCrimson)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(p.cardElevated)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val waveShape = (0.45f + 0.55f * sin(Math.PI * (i + 1) / (barCount + 1))).toFloat()
            val barFraction = if (active) {
                (level * waveShape * 1.4f).coerceIn(0.18f, 1f)
            } else {
                (level * waveShape * 0.6f).coerceIn(0.12f, 0.28f)
            }
            val colorIdx = ((i.toFloat() / barCount) * barColors.size).toInt().coerceIn(0, barColors.lastIndex)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(barFraction)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) barColors[colorIdx] else p.textSecondary.copy(alpha = 0.35f))
            )
        }
    }
}

@Composable
private fun AutomatedReadinessCard(
    strings: AppStrings,
    language: AppLanguage,
    readiness: ReadinessSnapshot,
    hasDismissedOemHint: Boolean,
    onRequestPermissions: () -> Unit,
    onEnableWifi: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onEnableLocation: () -> Unit,
    onUnlockBatteryOptimization: () -> Unit,
    onOpenOemSettings: () -> Unit,
    onDismissOemHint: () -> Unit
) {
    val p = LocalRiderPalette.current

    if (readiness.isFullyReadyForRide && hasDismissedOemHint) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(p.readyBannerGradient)
                .border(1.dp, p.liveEmerald.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.liveEmerald.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = p.liveEmerald,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.readyBannerTitle,
                        color = p.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = strings.readyBannerSubtitle,
                        color = p.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
        }
        return
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, p.brandOrange.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.brandOrange, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.setupCardTitle,
                    color = p.textPrimary,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }

            if (!readiness.allPermissionsGranted) {
                SetupActionRow(
                    icon = Icons.Rounded.Security,
                    accent = p.vividViolet,
                    softBg = p.violetSoftBg,
                    title = strings.setupPermTitle,
                    subtitle = strings.setupPermSub,
                    actionLabel = strings.setupPermBtn,
                    onClick = onRequestPermissions
                )
            }

            if (!readiness.isWifiEnabled) {
                SetupActionRow(
                    icon = Icons.Rounded.Wifi,
                    accent = p.electricBlue,
                    softBg = p.blueSoftBg,
                    title = strings.setupWifiTitle,
                    subtitle = strings.setupWifiSub,
                    actionLabel = strings.setupWifiBtn,
                    onClick = onEnableWifi
                )
            }

            if (!readiness.isBluetoothEnabled) {
                SetupActionRow(
                    icon = Icons.Rounded.Bluetooth,
                    accent = p.electricCyan,
                    softBg = p.blueSoftBg,
                    title = strings.setupBtTitle,
                    subtitle = strings.setupBtSub,
                    actionLabel = strings.setupBtBtn,
                    onClick = onEnableBluetooth
                )
            }

            if (!readiness.isLocationEnabled) {
                SetupActionRow(
                    icon = Icons.Rounded.LocationOn,
                    accent = p.brandOrange,
                    softBg = p.orangeSoftBg,
                    title = strings.setupLocTitle,
                    subtitle = strings.setupLocSub,
                    actionLabel = strings.setupLocBtn,
                    onClick = onEnableLocation
                )
            }

            if (!readiness.isIgnoringBatteryOptimizations) {
                SetupActionRow(
                    icon = Icons.Rounded.BatterySaver,
                    accent = p.liveEmerald,
                    softBg = p.emeraldSoftBg,
                    title = strings.setupBatTitle,
                    subtitle = strings.setupBatSub,
                    actionLabel = strings.setupBatBtn,
                    onClick = onUnlockBatteryOptimization
                )
            }

            if (readiness.isFullyReadyForRide && !hasDismissedOemHint) {
                Surface(
                    color = p.cardElevated,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "💡 ${readiness.oemGuide.title(language)} (${readiness.oemGuide.brandName})",
                            color = p.amberAlert,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = readiness.oemGuide.steps(language),
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(onClick = onOpenOemSettings) {
                                Text(strings.openSettingsBtn, color = p.electricBlue, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = onDismissOemHint) {
                                Text(strings.doneConfiguredBtn, color = p.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SetupActionRow(
    icon: ImageVector,
    accent: Color,
    softBg: Color,
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Surface(
        color = p.cardElevated,
        shape = RoundedCornerShape(15.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(softBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(text = subtitle, color = p.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
                shape = RoundedCornerShape(11.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(actionLabel, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}
