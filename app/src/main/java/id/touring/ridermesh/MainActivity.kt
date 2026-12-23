package id.touring.ridermesh

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import id.touring.ridermesh.auth.SupabaseAuthClient
import kotlinx.coroutines.launch
import id.touring.ridermesh.system.MeshIntercomService
import id.touring.ridermesh.system.SystemReadinessManager
import id.touring.ridermesh.ui.ActiveRideScreen
import id.touring.ridermesh.ui.AuthAndRegistrationScreen
import id.touring.ridermesh.ui.HomeLobbyScreen
import id.touring.ridermesh.ui.RiderMeshViewModel
import id.touring.ridermesh.ui.TouringGuideDialog
import id.touring.ridermesh.ui.i18n.AppThemeMode
import id.touring.ridermesh.ui.i18n.StringsCatalog
import id.touring.ridermesh.ui.theme.LocalRiderPalette
import id.touring.ridermesh.ui.theme.RiderMeshTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RiderMeshViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val language by viewModel.language.collectAsState()
            val strings = remember(language) { StringsCatalog.forLanguage(language) }

            val systemDark = isSystemInDarkTheme()
            val effectiveDark = when (themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            LaunchedEffect(effectiveDark) {
                if (effectiveDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                }
            }

            RiderMeshTheme(themeMode = themeMode) {
                val palette = LocalRiderPalette.current
                val sessionState by viewModel.sessionState.collectAsState()
                val readiness by viewModel.readiness.collectAsState()
                val riderName by viewModel.riderName.collectAsState()
                val bikeLabel by viewModel.bikeLabel.collectAsState()
                val bloodType by viewModel.bloodType.collectAsState()
                val emergencyContact by viewModel.emergencyContact.collectAsState()

                val isSignedIn by viewModel.isSignedIn.collectAsState()
                val hasCompletedRegistration by viewModel.hasCompletedRegistration.collectAsState()
                val isGuestMode by viewModel.isGuestMode.collectAsState()
                val verifiedEmail by viewModel.verifiedEmail.collectAsState()
                val isAuthBusy by viewModel.isAuthBusy.collectAsState()
                val awaitingOtpEmail by viewModel.awaitingOtpEmail.collectAsState()
                val googleProviderEnabled by viewModel.googleProviderEnabled.collectAsState()
                val authErrorMessage by viewModel.authErrorMessage.collectAsState()
                val authInfoMessage by viewModel.authInfoMessage.collectAsState()

                val lobbyGear by viewModel.lobbyAudioGear.collectAsState()
                val isMicTesting by viewModel.isMicPreviewRunning.collectAsState()
                val micLevel by viewModel.micPreviewLevel.collectAsState()
                val micVoiceDetected by viewModel.micPreviewVoiceDetected.collectAsState()
                val discoveredConvoys by viewModel.lobbyDiscoveredConvoys.collectAsState()
                val lastConvoy by viewModel.lastConvoy.collectAsState()
                val hasDismissedOemHint by viewModel.hasDismissedOemHint.collectAsState()
                val hybridRelayEnabled by viewModel.hybridRelayEnabled.collectAsState()

                val tileCacheRevision by viewModel.tileCacheRevision.collectAsState()
                val isCachingArea by viewModel.isCachingArea.collectAsState()
                val cacheDone by viewModel.cacheDone.collectAsState()
                val cacheTotal by viewModel.cacheTotal.collectAsState()

                var showGuideDialog by rememberSaveable { mutableStateOf(false) }

                val uiScope = rememberCoroutineScope()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    viewModel.refreshSystemReadiness()
                }

                val settingsReturnLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartActivityForResult()
                ) {
                    viewModel.refreshSystemReadiness()
                }

                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_RESUME -> viewModel.refreshSystemReadiness()
                            Lifecycle.Event.ON_PAUSE -> viewModel.stopLobbyMicPreview()
                            else -> Unit
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                Scaffold(containerColor = palette.bgCanvas) { innerPadding ->
                    when {
                        sessionState.isRideActive -> {
                            ActiveRideScreen(
                                contentPadding = innerPadding,
                                strings = strings,
                                language = language,
                                themeMode = themeMode,
                                state = sessionState,
                                tileCacheManager = viewModel.tileCacheManager,
                                tileCacheRevision = tileCacheRevision,
                                isCachingArea = isCachingArea,
                                cacheDone = cacheDone,
                                cacheTotal = cacheTotal,
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onCycleThemeMode = { viewModel.cycleThemeMode() },
                                onToggleMute = { viewModel.toggleRideMute() },
                                onSendQuickAlert = { viewModel.sendQuickAlert(it) },
                                onDismissAlertBanner = { MeshIntercomService.dismissQuickAlertBanner() },
                                onDismissActionNotice = { MeshIntercomService.dismissActionNotice() },
                                onDropWaypoint = { viewModel.dropWaypoint(it) },
                                onSendRiderStatus = { viewModel.sendRiderStatus(it) },
                                onTriggerManualSos = { viewModel.triggerManualSos() },
                                onCancelCrashCountdown = { viewModel.cancelCrashCountdown() },
                                onDismissSosBanner = { MeshIntercomService.dismissSosBanner() },
                                onDismissStatusBanner = { MeshIntercomService.dismissStatusBanner() },
                                onTileReady = { viewModel.notifyTileReady() },
                                onRequestCacheArea = { lat, lon, isDark ->
                                    viewModel.prefetchMapArea(lat, lon, isDark)
                                },
                                onToggleVoiceAlerts = { viewModel.setVoiceAlerts(it) },
                                onToggleTwsMuteButton = { viewModel.setTwsMuteToggle(it) },
                                onToggleCrashDetection = { viewModel.setCrashDetection(it) },
                                onSetHybridRelayEnabled = { viewModel.setHybridRelayEnabled(it) },
                                onToggleForceVoiceRelay4g = { viewModel.setForceVoiceRelay4g(it) },
                                onLoadNavigationRoute = { viewModel.loadNavigationFromMapsLink(it) },
                                onSelectSearchDestination = { lat, lon, name ->
                                    viewModel.loadNavigationFromDestination(lat, lon, name)
                                },
                                onClearNavigationRoute = { viewModel.clearNavigationRoute() },
                                onStopRide = { viewModel.stopActiveRide() }
                            )
                        }

                        !isGuestMode && (!isSignedIn || !hasCompletedRegistration) -> {
                            AuthAndRegistrationScreen(
                                contentPadding = innerPadding,
                                strings = strings,
                                language = language,
                                themeMode = themeMode,
                                isSignedIn = isSignedIn,
                                isBusy = isAuthBusy,
                                awaitingOtpForEmail = awaitingOtpEmail,
                                verifiedEmail = verifiedEmail,
                                googleProviderEnabled = googleProviderEnabled,
                                authErrorMessage = authErrorMessage,
                                authInfoMessage = authInfoMessage,
                                initialName = riderName,
                                initialBike = bikeLabel,
                                initialBloodType = bloodType,
                                initialEmergencyContact = emergencyContact,
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                onCycleThemeMode = { viewModel.cycleThemeMode() },
                                onStartGoogleSso = {
                                    viewModel.ensureGoogleProviderReady(strings.authGoogleDisabledNote) {
                                        uiScope.launch {
                                            val rawNonce = SupabaseAuthClient.generateCodeVerifier()
                                            val hashedNonce = SupabaseAuthClient.computeSha256Hex(rawNonce)
                                            try {
                                                val credMgr = CredentialManager.create(this@MainActivity)
                                                val googleOpt = GetSignInWithGoogleOption.Builder(
                                                    SupabaseAuthClient.GOOGLE_WEB_CLIENT_ID
                                                )
                                                    .setNonce(hashedNonce)
                                                    .build()
                                                val req = GetCredentialRequest.Builder()
                                                    .addCredentialOption(googleOpt)
                                                    .build()
                                                val result = credMgr.getCredential(this@MainActivity, req)
                                                val cred = result.credential
                                                if (cred is CustomCredential &&
                                                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                                                ) {
                                                    val googleCred = GoogleIdTokenCredential.createFrom(cred.data)
                                                    viewModel.signInWithGoogleIdToken(googleCred.idToken, rawNonce)
                                                } else {
                                                    val fallbackUrl = viewModel.buildFallbackBrowserGoogleOAuthUrl()
                                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)))
                                                }
                                            } catch (_: GetCredentialCancellationException) {
                                                // User dismissed bottom sheet intentionally
                                            } catch (_: Exception) {
                                                try {
                                                    val fallbackUrl = viewModel.buildFallbackBrowserGoogleOAuthUrl()
                                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)))
                                                } catch (_: Exception) {
                                                }
                                            }
                                        }
                                    }
                                },
                                onEmailSignIn = { e, p -> viewModel.signInWithEmail(e, p) },
                                onEmailSignUp = { e, p -> viewModel.signUpWithEmail(e, p) },
                                onVerifyOtp = { e, c -> viewModel.verifyOtp(e, c) },
                                onRetryConfirmedSignIn = { e -> viewModel.retrySignInAfterOtp(e) },
                                onResendVerification = { e -> viewModel.resendSignupEmail(e, strings.authEmailResentNote) },
                                onClearAuthFeedback = { viewModel.clearAuthFeedback() },
                                onCancelOtp = { viewModel.cancelOtpFlow() },
                                onContinueGuestOffline = { viewModel.continueAsOfflineGuest() },
                                onSaveRegistration = { n, b, blood, emerg ->
                                    viewModel.saveRegistrationForm(n, b, blood, emerg)
                                },
                                canReturnToLobby = viewModel.canCancelEditRegistration(),
                                onReturnToLobby = { viewModel.cancelEditRegistration() }
                            )
                        }

                        else -> {
                            HomeLobbyScreen(
                                contentPadding = innerPadding,
                                strings = strings,
                                language = language,
                                themeMode = themeMode,
                                readiness = readiness,
                                riderName = riderName,
                                bikeLabel = bikeLabel,
                                verifiedEmail = verifiedEmail,
                                isSignedIn = isSignedIn,
                                audioGear = lobbyGear,
                                isMicTesting = isMicTesting,
                                micLevel = micLevel,
                                micVoiceActive = micVoiceDetected,
                                discoveredConvoys = discoveredConvoys,
                                lastConvoy = lastConvoy,
                                hybridRelayEnabled = hybridRelayEnabled,
                                hasDismissedOemHint = hasDismissedOemHint,
                                onSelectLanguage = { viewModel.setLanguage(it) },
                                onSelectThemeMode = { viewModel.setThemeMode(it) },
                                onSetHybridRelayEnabled = { viewModel.setHybridRelayEnabled(it) },
                                onRequestPermissions = {
                                    permissionLauncher.launch(
                                        SystemReadinessManager.requiredRuntimePermissions().toTypedArray()
                                    )
                                },
                                onEnableWifi = {
                                    safeLaunchIntent(SystemReadinessManager.buildWifiToggleIntent()) {
                                        settingsReturnLauncher.launch(it)
                                    }
                                },
                                onEnableBluetooth = {
                                    val btPrompt = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                                    try {
                                        settingsReturnLauncher.launch(btPrompt)
                                    } catch (_: Exception) {
                                        safeLaunchIntent(SystemReadinessManager.buildBluetoothSettingsIntent()) {
                                            settingsReturnLauncher.launch(it)
                                        }
                                    }
                                },
                                onOpenBluetoothPairing = {
                                    safeLaunchIntent(SystemReadinessManager.buildBluetoothSettingsIntent()) {
                                        settingsReturnLauncher.launch(it)
                                    }
                                },
                                onEnableLocation = {
                                    safeLaunchIntent(SystemReadinessManager.buildLocationSettingsIntent()) {
                                        settingsReturnLauncher.launch(it)
                                    }
                                },
                                onUnlockBatteryOptimization = {
                                    safeLaunchIntent(
                                        SystemReadinessManager.buildIgnoreBatteryOptimizationIntent(this@MainActivity)
                                    ) {
                                        settingsReturnLauncher.launch(it)
                                    }
                                },
                                onOpenOemSettings = {
                                    SystemReadinessManager.openOemBackgroundSettings(this@MainActivity)
                                },
                                onDismissOemHint = { viewModel.dismissOemHint() },
                                onOpenGuide = { showGuideDialog = true },
                                onUpdateProfile = { name, bike -> viewModel.updateProfile(name, bike) },
                                onEditRegistration = { viewModel.openEditRegistration() },
                                onSignOut = { viewModel.signOutAccount() },
                                onToggleMicTest = { viewModel.toggleLobbyMicPreview() },
                                onCreateConvoy = { name, pin -> viewModel.createAndStartConvoy(name, pin) },
                                onJoinConvoy = { config -> viewModel.joinConvoy(config) },
                                onRefreshScan = { viewModel.refreshPassiveLobbyDiscovery() }
                            )
                        }
                    }

                    if (showGuideDialog) {
                        BackHandler { showGuideDialog = false }
                        TouringGuideDialog(
                            strings = strings,
                            language = language,
                            oemGuide = readiness.oemGuide,
                            onOpenOemSettings = {
                                SystemReadinessManager.openOemBackgroundSettings(this@MainActivity)
                            },
                            onDismiss = { showGuideDialog = false }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
            if (!sharedText.isNullOrBlank()) {
                viewModel.loadNavigationFromMapsLink(sharedText)
            }
            return
        }
        val data = intent.data ?: return
        if (data.scheme == "konvox" && data.host == "auth-callback") {
            viewModel.handleAuthDeepLinkCallback(data.toString())
        }
    }

    private fun safeLaunchIntent(intent: Intent, launcher: (Intent) -> Unit) {
        try {
            launcher(intent)
        } catch (_: Exception) {
            try {
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }
}
