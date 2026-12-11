package id.touring.ridermesh.ui

import android.annotation.SuppressLint
import android.app.Application
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Strategy
import id.touring.ridermesh.audio.ActiveAudioGear
import id.touring.ridermesh.audio.AudioDeviceRouter
import id.touring.ridermesh.audio.MotorcycleDspProcessor
import id.touring.ridermesh.mesh.BleL2capBridge
import id.touring.ridermesh.mesh.NearbyMeshTransport
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.DiscoveredConvoy
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.system.MeshIntercomService
import id.touring.ridermesh.system.ReadinessSnapshot
import id.touring.ridermesh.system.RideSessionUiState
import id.touring.ridermesh.system.RiderPreferences
import id.touring.ridermesh.system.SystemReadinessManager
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

class RiderMeshViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val prefs = RiderPreferences(appContext)
    private val lobbyAudioRouter = AudioDeviceRouter(appContext)
    private val lobbyDsp = MotorcycleDspProcessor()

    val sessionState: StateFlow<RideSessionUiState> = MeshIntercomService.uiState

    private val _readiness = MutableStateFlow(SystemReadinessManager.inspect(appContext))
    val readiness: StateFlow<ReadinessSnapshot> = _readiness.asStateFlow()

    private val _language = MutableStateFlow(prefs.language)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _themeMode = MutableStateFlow(prefs.themeMode)
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private val _riderName = MutableStateFlow(prefs.riderName)
    val riderName: StateFlow<String> = _riderName.asStateFlow()

    private val _bikeLabel = MutableStateFlow(prefs.bikeLabel)
    val bikeLabel: StateFlow<String> = _bikeLabel.asStateFlow()

    private val _voiceAlertsEnabled = MutableStateFlow(prefs.voiceAlertsEnabled)
    val voiceAlertsEnabled: StateFlow<Boolean> = _voiceAlertsEnabled.asStateFlow()

    private val _twsMuteEnabled = MutableStateFlow(prefs.twsButtonMuteEnabled)
    val twsMuteEnabled: StateFlow<Boolean> = _twsMuteEnabled.asStateFlow()

    private val _hasDismissedOemHint = MutableStateFlow(prefs.hasDismissedOemHint)
    val hasDismissedOemHint: StateFlow<Boolean> = _hasDismissedOemHint.asStateFlow()

    private val _lastConvoy = MutableStateFlow(prefs.loadLastConvoy())
    val lastConvoy: StateFlow<ConvoyConfig?> = _lastConvoy.asStateFlow()

    val lobbyAudioGear: StateFlow<ActiveAudioGear> = lobbyAudioRouter.activeGear

    private val _isMicPreviewRunning = MutableStateFlow(false)
    val isMicPreviewRunning: StateFlow<Boolean> = _isMicPreviewRunning.asStateFlow()

    private val _micPreviewLevel = MutableStateFlow(0f)
    val micPreviewLevel: StateFlow<Float> = _micPreviewLevel.asStateFlow()

    private val _micPreviewVoiceDetected = MutableStateFlow(false)
    val micPreviewVoiceDetected: StateFlow<Boolean> = _micPreviewVoiceDetected.asStateFlow()

    private val _lobbyDiscoveredConvoys = MutableStateFlow<List<DiscoveredConvoy>>(emptyList())
    val lobbyDiscoveredConvoys: StateFlow<List<DiscoveredConvoy>> = _lobbyDiscoveredConvoys.asStateFlow()

    private val _isLobbyScanning = MutableStateFlow(false)

    private var micPreviewJob: Job? = null
    private val lobbySeenMap = ConcurrentHashMap<String, DiscoveredConvoy>()
    private val connectionsClient by lazy { Nearby.getConnectionsClient(appContext) }
    private val lobbyBleBridge by lazy {
        BleL2capBridge(appContext, prefs.nodeId)
    }

    init {
        viewModelScope.launch {
            lobbyBleBridge.discoveredConvoys.collect {
                publishLobbyConvoys()
            }
        }
    }

    private val lobbyDiscoveryCallback = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            val parts = info.endpointName.split("|")
            if (parts.size >= 7 && parts[0] == "RM1") {
                val peerNodeId = parts[2]
                if (peerNodeId.equals(prefs.nodeId, ignoreCase = true)) return
                val convoy = DiscoveredConvoy(
                    convoyId = parts[1].uppercase(),
                    convoyName = parts[5].ifBlank { "Touring" },
                    sampleRiderName = parts[6].ifBlank { "Rider" },
                    pinVerifier = parts[3],
                    requiresPin = parts[4] == "1",
                    lastSeenMs = System.currentTimeMillis()
                )
                lobbySeenMap[endpointId] = convoy
                publishLobbyConvoys()
            }
        }

        override fun onEndpointLost(endpointId: String) {
            lobbySeenMap.remove(endpointId)
            publishLobbyConvoys()
        }
    }

    fun refreshSystemReadiness() {
        val snap = SystemReadinessManager.inspect(appContext)
        _readiness.value = snap
        lobbyAudioRouter.refreshRouting()
        if (snap.canStartMeshMinimum && !sessionState.value.isRideActive) {
            startPassiveLobbyDiscovery()
        }
    }

    fun toggleLanguage() {
        val next = if (_language.value == AppLanguage.INDONESIAN) {
            AppLanguage.ENGLISH
        } else {
            AppLanguage.INDONESIAN
        }
        setLanguage(next)
    }

    fun setLanguage(lang: AppLanguage) {
        _language.value = lang
        prefs.language = lang
        MeshIntercomService.updateLanguage(lang)
    }

    fun cycleThemeMode() {
        val next = _themeMode.value.next()
        setThemeMode(next)
    }

    fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        prefs.themeMode = mode
    }

    fun updateProfile(newName: String, newBike: String) {
        _riderName.value = newName
        _bikeLabel.value = newBike
        prefs.riderName = newName
        prefs.bikeLabel = newBike
        MeshIntercomService.updateRiderIdentity(prefs.riderName, prefs.bikeLabel)
    }

    fun setVoiceAlerts(enabled: Boolean) {
        _voiceAlertsEnabled.value = enabled
        prefs.voiceAlertsEnabled = enabled
        MeshIntercomService.updateVoiceAlertsEnabled(enabled)
    }

    fun setTwsMuteToggle(enabled: Boolean) {
        _twsMuteEnabled.value = enabled
        prefs.twsButtonMuteEnabled = enabled
        MeshIntercomService.updateTwsButtonMuteEnabled(enabled)
    }

    fun dismissOemHint() {
        _hasDismissedOemHint.value = true
        prefs.hasDismissedOemHint = true
    }

    fun startPassiveLobbyDiscovery() {
        if (sessionState.value.isRideActive || _isLobbyScanning.value) return
        if (!_readiness.value.canStartMeshMinimum) return

        val options = DiscoveryOptions.Builder()
            .setStrategy(Strategy.P2P_CLUSTER)
            .build()

        _isLobbyScanning.value = true
        lobbyBleBridge.startPassiveLobbyScan()
        connectionsClient.startDiscovery(
            NearbyMeshTransport.SERVICE_ID,
            lobbyDiscoveryCallback,
            options
        ).addOnFailureListener {
            _isLobbyScanning.value = false
        }
    }

    fun stopPassiveLobbyDiscovery() {
        lobbyBleBridge.stopPassiveLobbyScan()
        if (!_isLobbyScanning.value) return
        try {
            connectionsClient.stopDiscovery()
        } catch (_: Exception) {
        }
        _isLobbyScanning.value = false
        lobbySeenMap.clear()
        _lobbyDiscoveredConvoys.value = emptyList()
    }

    @SuppressLint("MissingPermission")
    fun toggleLobbyMicPreview() {
        if (_isMicPreviewRunning.value) {
            stopLobbyMicPreview()
            return
        }
        if (!_readiness.value.allPermissionsGranted) return

        _isMicPreviewRunning.value = true
        lobbyAudioRouter.startCommunicationRouting()
        lobbyDsp.reset()

        micPreviewJob = viewModelScope.launch(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(
                MotorcycleDspProcessor.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(MotorcycleDspProcessor.FRAME_SAMPLES * 4)

            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    MotorcycleDspProcessor.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            } catch (_: Exception) {
                _isMicPreviewRunning.value = false
                return@launch
            }

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                _isMicPreviewRunning.value = false
                return@launch
            }

            val buf = ShortArray(MotorcycleDspProcessor.FRAME_SAMPLES)
            try {
                record.startRecording()
                while (isActive) {
                    val read = record.read(buf, 0, buf.size)
                    if (read == buf.size) {
                        val res = lobbyDsp.processCaptureFrame(buf)
                        _micPreviewLevel.value = res.normalizedLevel
                        _micPreviewVoiceDetected.value = res.voiceActive
                    }
                }
            } finally {
                _micPreviewLevel.value = 0f
                _micPreviewVoiceDetected.value = false
                _isMicPreviewRunning.value = false
                try {
                    record.stop()
                } catch (_: Exception) {
                }
                record.release()
                lobbyAudioRouter.stopCommunicationRouting()
            }
        }
    }

    fun stopLobbyMicPreview() {
        micPreviewJob?.cancel()
        micPreviewJob = null
        _isMicPreviewRunning.value = false
        _micPreviewLevel.value = 0f
        _micPreviewVoiceDetected.value = false
    }

    fun createAndStartConvoy(convoyName: String, pinCode: String) {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val randomCode = (1..4).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
        val config = ConvoyConfig(
            convoyId = randomCode,
            convoyName = convoyName.trim().ifBlank { "Touring" },
            pinCode = pinCode.trim()
        )
        launchConvoySession(config)
    }

    fun joinConvoy(config: ConvoyConfig) {
        launchConvoySession(config)
    }

    private fun launchConvoySession(config: ConvoyConfig) {
        stopLobbyMicPreview()
        stopPassiveLobbyDiscovery()
        prefs.saveLastConvoy(config)
        _lastConvoy.value = config
        MeshIntercomService.startRide(appContext, config)
    }

    fun stopActiveRide() {
        MeshIntercomService.stopRide(appContext)
        refreshSystemReadiness()
    }

    fun toggleRideMute() {
        MeshIntercomService.toggleMute(appContext)
    }

    fun sendQuickAlert(type: QuickAlertType) {
        MeshIntercomService.sendQuickAlert(type)
    }

    private fun publishLobbyConvoys() {
        val combined = lobbySeenMap.values.toList() + lobbyBleBridge.discoveredConvoys.value
        val deduplicated = combined
            .groupBy { it.convoyId }
            .map { (_, items) ->
                val head = items.first()
                head.copy(
                    sampleRiderName = items.map { it.sampleRiderName }.distinct().joinToString(", ").take(36)
                )
            }
            .sortedBy { it.convoyName }
        _lobbyDiscoveredConvoys.value = deduplicated
    }

    override fun onCleared() {
        stopLobbyMicPreview()
        stopPassiveLobbyDiscovery()
        lobbyBleBridge.destroy()
        lobbyAudioRouter.destroy()
        super.onCleared()
    }
}
