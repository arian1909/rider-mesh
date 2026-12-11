package id.touring.ridermesh

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import id.touring.ridermesh.system.MeshIntercomService
import id.touring.ridermesh.system.SystemReadinessManager
import id.touring.ridermesh.ui.ActiveRideScreen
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
                val lobbyGear by viewModel.lobbyAudioGear.collectAsState()
                val isMicTesting by viewModel.isMicPreviewRunning.collectAsState()
                val micLevel by viewModel.micPreviewLevel.collectAsState()
                val micVoiceDetected by viewModel.micPreviewVoiceDetected.collectAsState()
                val discoveredConvoys by viewModel.lobbyDiscoveredConvoys.collectAsState()
                val lastConvoy by viewModel.lastConvoy.collectAsState()
                val hasDismissedOemHint by viewModel.hasDismissedOemHint.collectAsState()

                var showGuideDialog by rememberSaveable { mutableStateOf(false) }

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
                    if (sessionState.isRideActive) {
                        ActiveRideScreen(
                            contentPadding = innerPadding,
                            strings = strings,
                            language = language,
                            themeMode = themeMode,
                            state = sessionState,
                            onToggleLanguage = { viewModel.toggleLanguage() },
                            onCycleThemeMode = { viewModel.cycleThemeMode() },
                            onToggleMute = { viewModel.toggleRideMute() },
                            onSendQuickAlert = { viewModel.sendQuickAlert(it) },
                            onDismissAlertBanner = { MeshIntercomService.dismissQuickAlertBanner() },
                            onToggleVoiceAlerts = { viewModel.setVoiceAlerts(it) },
                            onToggleTwsMuteButton = { viewModel.setTwsMuteToggle(it) },
                            onStopRide = { viewModel.stopActiveRide() }
                        )
                    } else {
                        HomeLobbyScreen(
                            contentPadding = innerPadding,
                            strings = strings,
                            language = language,
                            themeMode = themeMode,
                            readiness = readiness,
                            riderName = riderName,
                            bikeLabel = bikeLabel,
                            audioGear = lobbyGear,
                            isMicTesting = isMicTesting,
                            micLevel = micLevel,
                            micVoiceActive = micVoiceDetected,
                            discoveredConvoys = discoveredConvoys,
                            lastConvoy = lastConvoy,
                            hasDismissedOemHint = hasDismissedOemHint,
                            onSelectLanguage = { viewModel.setLanguage(it) },
                            onSelectThemeMode = { viewModel.setThemeMode(it) },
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
                            onToggleMicTest = { viewModel.toggleLobbyMicPreview() },
                            onCreateConvoy = { name, pin -> viewModel.createAndStartConvoy(name, pin) },
                            onJoinConvoy = { config -> viewModel.joinConvoy(config) }
                        )
                    }

                    if (showGuideDialog) {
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
