package id.touring.ridermesh.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.platform.LocalContext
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
import id.touring.ridermesh.ui.icons.KonvoxBrandMark
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import id.touring.ridermesh.ui.icons.KonvoxVectorIcon
import id.touring.ridermesh.ui.icons.KonvoxWordmark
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
    verifiedEmail: String,
    isSignedIn: Boolean,
    audioGear: ActiveAudioGear,
    isMicTesting: Boolean,
    micLevel: Float,
    micVoiceActive: Boolean,
    discoveredConvoys: List<DiscoveredConvoy>,
    lastConvoy: ConvoyConfig?,
    hybridRelayEnabled: Boolean = true,
    hasDismissedOemHint: Boolean,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSetHybridRelayEnabled: (Boolean) -> Unit = {},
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
    onEditRegistration: () -> Unit,
    onSignOut: () -> Unit,
    onToggleMicTest: () -> Unit,
    onCreateConvoy: (name: String, pin: String) -> Unit,
    onJoinConvoy: (ConvoyConfig) -> Unit,
    onRefreshScan: () -> Unit
) {
    val p = LocalRiderPalette.current
    val context = LocalContext.current
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showManualJoinDialog by remember { mutableStateOf(false) }
    var showQrScannerDialog by remember { mutableStateOf(false) }
    var pinPromptTarget by remember { mutableStateOf<DiscoveredConvoy?>(null) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    BackHandler {
        when {
            pinPromptTarget != null -> pinPromptTarget = null
            showQrScannerDialog -> showQrScannerDialog = false
            showManualJoinDialog -> showManualJoinDialog = false
            showCreateDialog -> showCreateDialog = false
            showEditProfileDialog -> showEditProfileDialog = false
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2_200L) {
                    (context as? Activity)?.finish()
                } else {
                    lastBackPressMs = now
                    Toast.makeText(context, strings.backPressExitHint, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Stealth Metallic Top Bar (Custom KONVOX X/Y Ambigram Brand)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KonvoxBrandMark(size = 44.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    KonvoxWordmark(
                        fontSize = 21.sp,
                        color = p.textPrimary,
                        spurColor = p.accentSilver
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = strings.appTagline,
                        fontSize = 11.sp,
                        color = p.textSecondary,
                        maxLines = 2,
                        lineHeight = 14.5.sp
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onOpenGuide() },
                    color = p.cardSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.HelpOutline,
                            contentDescription = null,
                            tint = p.accentSilver,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = strings.guideBtn,
                            color = p.textPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 2. Bilingual (ID / EN) & Theme (System / Light / Dark) Switcher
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

            // 3b. Connection Mode Switcher: Full Offline vs Hybrid Data
            Card(
                colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, p.cardBorder)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strings.modeSelectorTitle,
                            color = p.textSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        )
                        Text(
                            text = if (hybridRelayEnabled) strings.modeHybridBtn else strings.modeOfflineBtn,
                            color = if (hybridRelayEnabled) p.liveTactical else p.accentSilver,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.5.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.cardElevated)
                            .border(1.dp, p.cardBorder, RoundedCornerShape(12.dp))
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val offlineSel = !hybridRelayEnabled
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (offlineSel) p.accentPrimary else Color.Transparent)
                                .clickable { onSetHybridRelayEnabled(false) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.modeOfflineBtn,
                                color = if (offlineSel) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (hybridRelayEnabled) p.accentPrimary else Color.Transparent)
                                .clickable { onSetHybridRelayEnabled(true) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = strings.modeHybridBtn,
                                color = if (hybridRelayEnabled) p.heroOnAccent else p.textSecondary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Text(
                        text = if (hybridRelayEnabled) strings.modeHybridDesc else strings.modeOfflineDesc,
                        color = p.textSecondary,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp
                    )
                }
            }

            // 4. Macho Silverstone Hero CTA: START TOURING CONVOY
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

            // 5. Rejoin Last Convoy
            if (lastConvoy != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            if (!readiness.allPermissionsGranted) {
                                onRequestPermissions()
                            } else {
                                // Check for active group first when rejoining so a returning Road Captain merges cleanly
                                onJoinConvoy(lastConvoy.copy(preferJoinExistingFirst = true))
                            }
                        },
                    color = p.cardSurface,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(p.silverSoftBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(21.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.rejoinLastLabel,
                                color = p.textSecondary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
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
                                .clip(RoundedCornerShape(11.dp))
                                .background(p.silverPillGradient)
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

            // 6. Nearby Active Convoys Radar Card
            NearbyConvoysRadarCard(
                strings = strings,
                canScan = readiness.canStartMeshMinimum,
                discoveredConvoys = discoveredConvoys,
                onRefreshScan = onRefreshScan,
                onOpenQrScanner = { showQrScannerDialog = true },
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

            // 7. Rider Identity + Cloud Account + Headset Auto-Router + Auto Noise Reduction Mic Studio
            RiderAndAudioStudioCard(
                strings = strings,
                riderName = riderName,
                bikeLabel = bikeLabel,
                verifiedEmail = verifiedEmail,
                isSignedIn = isSignedIn,
                audioGear = audioGear,
                isMicTesting = isMicTesting,
                micLevel = micLevel,
                micVoiceActive = micVoiceActive,
                onEditProfile = { showEditProfileDialog = true },
                onEditRegistration = onEditRegistration,
                onSignOut = onSignOut,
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
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent)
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
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent)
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

    // Dialog: Enter PIN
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
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent)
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
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent)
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

    if (showQrScannerDialog) {
        QrScannerDialog(
            strings = strings,
            onScannedConvoy = { scannedConfig ->
                showQrScannerDialog = false
                onJoinConvoy(scannedConfig)
            },
            onDismiss = { showQrScannerDialog = false }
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
        Surface(
            color = p.cardSurface,
            shape = RoundedCornerShape(13.dp),
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Row(modifier = Modifier.padding(3.dp)) {
                AppLanguage.entries.forEach { lang ->
                    val selected = lang == language
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) p.accentPrimary else Color.Transparent)
                            .clickable { onSelectLanguage(lang) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = lang.shortLabel,
                            color = if (selected) p.heroOnAccent else p.textSecondary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.weight(1f),
            color = p.cardSurface,
            shape = RoundedCornerShape(13.dp),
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
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) p.accentPrimary else Color.Transparent)
                            .clickable { onSelectThemeMode(mode) }
                            .padding(horizontal = 6.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (selected) p.heroOnAccent else p.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = label,
                                color = if (selected) p.heroOnAccent else p.textSecondary,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCreateConvoyCard(
    strings: AppStrings,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(p.heroCtaGradient)
            .border(1.dp, p.cardBorder, RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .padding(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.heroOnAccent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Hub,
                        contentDescription = null,
                        tint = p.heroOnAccent,
                        modifier = Modifier.size(25.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.createConvoyTitle,
                        color = p.heroOnAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp,
                        maxLines = 2,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = strings.createConvoySubtitle,
                        color = p.heroOnAccent.copy(alpha = 0.8f),
                        fontSize = 12.sp,
                        maxLines = 2,
                        lineHeight = 16.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(p.heroOnAccent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = p.heroOnAccent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // FlowRow guarantees zero clipped tags on narrow screens!
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(strings.chipFullDuplex, strings.tabMapRadar, "Auto Crash SOS", strings.chipOffline).forEach { tag ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(p.heroOnAccent.copy(alpha = 0.12f))
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = tag,
                            color = p.heroOnAccent,
                            fontSize = 10.5.sp,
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
    onRefreshScan: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenManualCode: () -> Unit,
    onJoinClicked: (DiscoveredConvoy) -> Unit
) {
    val p = LocalRiderPalette.current
    val pulseTransition = rememberInfiniteTransition(label = "radarPulse")
    val radarScale by pulseTransition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "radarScale"
    )

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(p.silverSoftBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = p.accentSilver,
                        modifier = Modifier
                            .size(21.dp)
                            .scale(if (canScan) radarScale else 1f)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = strings.nearbyConvoysTitle,
                        color = p.textPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.5.sp,
                        maxLines = 2
                    )
                    Text(
                        text = strings.nearbyConvoysSub,
                        color = p.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 2,
                        lineHeight = 14.sp
                    )
                }
                Spacer(Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onRefreshScan() },
                        color = p.cardElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = strings.refreshBtn,
                                tint = p.accentSilver,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenQrScanner() },
                        color = p.cardElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.QrCodeScanner,
                                contentDescription = strings.scanQrBtn,
                                tint = p.accentSilver,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "QR",
                                color = p.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenManualCode() },
                        color = p.cardElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = strings.enterCodeBtn,
                                color = p.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            if (discoveredConvoys.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.cardElevated)
                        .padding(vertical = 16.dp, horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .scale(if (canScan) radarScale else 1f)
                                .clip(CircleShape)
                                .background(if (canScan) p.liveTactical else p.amberTactical)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (canScan) strings.scanningNearby else strings.enablePermissionsToScan,
                            color = p.textSecondary,
                            fontSize = 12.5.sp
                        )
                    }
                }
            } else {
                discoveredConvoys.forEach { convoy ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = p.cardElevated,
                        shape = RoundedCornerShape(15.dp),
                        border = BorderStroke(1.dp, p.accentSlate.copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        if (convoy.requiresPin) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                        contentDescription = null,
                                        tint = if (convoy.requiresPin) p.amberTactical else p.liveTactical,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = convoy.convoyName,
                                        color = p.textPrimary,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 15.5.sp,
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
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.silverPillGradient)
                                    .clickable { onJoinClicked(convoy) }
                                    .padding(horizontal = 15.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = strings.joinBtn,
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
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
    verifiedEmail: String,
    isSignedIn: Boolean,
    audioGear: ActiveAudioGear,
    isMicTesting: Boolean,
    micLevel: Float,
    micVoiceActive: Boolean,
    onEditProfile: () -> Unit,
    onEditRegistration: () -> Unit,
    onSignOut: () -> Unit,
    onPairBluetooth: () -> Unit,
    onToggleMicTest: () -> Unit
) {
    val p = LocalRiderPalette.current

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(p.cardElevated)
                    .clickable { onEditProfile() }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(p.riderAvatarGradients.first()))
                        .border(1.dp, p.cardBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = riderName.trim().take(1).uppercase().ifBlank { "R" },
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 17.sp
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
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSignedIn && verifiedEmail.isNotBlank()) {
                        Text(
                            text = "${strings.regCloudSyncedBadge} • $verifiedEmail",
                            color = p.liveTactical,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            text = strings.regGuestLocalBadge,
                            color = p.amberTactical,
                            fontSize = 10.5.sp,
                            maxLines = 1
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    color = p.silverSoftBg,
                    shape = RoundedCornerShape(9.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = strings.editBtn,
                            color = p.textPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onEditRegistration() },
                    color = p.cardElevated,
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        KonvoxVectorIcon(
                            kind = if (isSignedIn) KonvoxIconKind.CLOUD_SYNC else KonvoxIconKind.SHIELD_CHECK,
                            tint = p.accentSilver,
                            size = 14.dp
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = strings.editRegistrationBtn,
                            color = p.textPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onSignOut() },
                    color = p.cardElevated,
                    shape = RoundedCornerShape(11.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Text(
                        text = strings.signOutBtn,
                        color = p.dangerTactical,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Surface(
                color = if (audioGear.isHeadsetConnected) p.tacticalGreenBg else p.cardElevated,
                shape = RoundedCornerShape(15.dp),
                border = BorderStroke(
                    1.dp,
                    if (audioGear.isHeadsetConnected) p.liveTactical.copy(alpha = 0.5f) else p.cardBorder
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
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(if (audioGear.isHeadsetConnected) p.liveTactical.copy(alpha = 0.2f) else p.bronzeSoftBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.HeadsetMic,
                            contentDescription = null,
                            tint = if (audioGear.isHeadsetConnected) p.liveTactical else p.amberTactical,
                            modifier = Modifier.size(19.dp)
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
                            fontSize = 13.5.sp,
                            maxLines = 2
                        )
                        Text(
                            text = if (audioGear.isHeadsetConnected) strings.btConnectedHint else strings.btDisconnectedHint,
                            color = if (audioGear.isHeadsetConnected) p.liveTactical else p.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    if (!audioGear.isHeadsetConnected) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.silverPillGradient)
                                .clickable { onPairBluetooth() }
                        ) {
                            Text(
                                text = strings.pairBtBtn,
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(p.slateSoftBg)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = strings.autoNoiseBadge,
                    color = p.textSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .clickable { onToggleMicTest() },
                color = p.cardElevated,
                shape = RoundedCornerShape(13.dp),
                border = BorderStroke(1.dp, if (isMicTesting) p.accentSilver else p.cardBorder)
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
                        tint = if (isMicTesting) p.dangerTactical else p.accentSilver,
                        modifier = Modifier.size(18.dp)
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
                        text = if (micVoiceActive) "● ${strings.testMicDetected}" else "○ ${strings.testMicFiltering}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (micVoiceActive) p.liveTactical else p.textSecondary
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
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(barFraction)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) p.accentSilver else p.textSecondary.copy(alpha = 0.35f))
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
                .clip(RoundedCornerShape(16.dp))
                .background(p.readyBannerGradient)
                .border(1.dp, p.liveTactical.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(horizontal = 15.dp, vertical = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(p.tacticalGreenBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = p.liveTactical, modifier = Modifier.size(19.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = strings.readyBannerTitle, color = p.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(text = strings.readyBannerSubtitle, color = p.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        return
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, p.amberTactical.copy(alpha = 0.6f))
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, contentDescription = null, tint = p.amberTactical, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(8.dp))
                Text(text = strings.setupCardTitle, color = p.textPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
            }

            if (!readiness.allPermissionsGranted) {
                SetupActionRow(Icons.Rounded.Security, strings.setupPermTitle, strings.setupPermSub, strings.setupPermBtn, onRequestPermissions)
            }
            if (!readiness.isWifiEnabled) {
                SetupActionRow(Icons.Rounded.Wifi, strings.setupWifiTitle, strings.setupWifiSub, strings.setupWifiBtn, onEnableWifi)
            }
            if (!readiness.isBluetoothEnabled) {
                SetupActionRow(Icons.Rounded.Bluetooth, strings.setupBtTitle, strings.setupBtSub, strings.setupBtBtn, onEnableBluetooth)
            }
            if (!readiness.isLocationEnabled) {
                SetupActionRow(Icons.Rounded.LocationOn, strings.setupLocTitle, strings.setupLocSub, strings.setupLocBtn, onEnableLocation)
            }
            if (!readiness.isIgnoringBatteryOptimizations) {
                SetupActionRow(Icons.Rounded.BatterySaver, strings.setupBatTitle, strings.setupBatSub, strings.setupBatBtn, onUnlockBatteryOptimization)
            }

            if (readiness.isFullyReadyForRide && !hasDismissedOemHint) {
                Surface(color = p.cardElevated, shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "${readiness.oemGuide.title(language)} (${readiness.oemGuide.brandName})",
                            color = p.amberTactical,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(text = readiness.oemGuide.steps(language), color = p.textSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onOpenOemSettings) {
                                Text(strings.openSettingsBtn, color = p.textPrimary, fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = onDismissOemHint) {
                                Text(strings.doneConfiguredBtn, color = p.liveTactical, fontWeight = FontWeight.Bold)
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
    title: String,
    subtitle: String,
    actionLabel: String,
    onClick: () -> Unit
) {
    val p = LocalRiderPalette.current
    Surface(color = p.cardElevated, shape = RoundedCornerShape(14.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(p.bronzeSoftBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = p.amberTactical, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(text = subtitle, color = p.textSecondary, fontSize = 11.sp, lineHeight = 15.sp)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onClick,
                colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(actionLabel, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, maxLines = 1, softWrap = false)
            }
        }
    }
}
