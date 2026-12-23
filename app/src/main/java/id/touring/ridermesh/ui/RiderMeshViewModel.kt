package id.touring.ridermesh.ui

import android.annotation.SuppressLint
import android.app.Application
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.touring.ridermesh.audio.ActiveAudioGear
import id.touring.ridermesh.audio.AudioDeviceRouter
import id.touring.ridermesh.audio.MotorcycleDspProcessor
import id.touring.ridermesh.auth.AuthActionResult
import id.touring.ridermesh.auth.AuthSession
import id.touring.ridermesh.auth.RiderRegistrationProfile
import id.touring.ridermesh.auth.SupabaseAuthClient
import id.touring.ridermesh.mesh.BleL2capBridge
import id.touring.ridermesh.mesh.WifiDirectMeshTransport
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.DiscoveredConvoy
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.WaypointCategory
import id.touring.ridermesh.navigation.MapTileCacheManager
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
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.offline.OfflineManager
import org.maplibre.android.offline.OfflineRegion
import org.maplibre.android.offline.OfflineRegionError
import org.maplibre.android.offline.OfflineRegionStatus
import org.maplibre.android.offline.OfflineTilePyramidRegionDefinition
import kotlin.random.Random

class RiderMeshViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    val prefs = RiderPreferences(appContext)
    private val lobbyAudioRouter = AudioDeviceRouter(appContext)
    private val lobbyDsp = MotorcycleDspProcessor()
    val tileCacheManager = MapTileCacheManager(appContext)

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

    private val _bloodType = MutableStateFlow(prefs.bloodType)
    val bloodType: StateFlow<String> = _bloodType.asStateFlow()

    private val _emergencyContact = MutableStateFlow(prefs.emergencyContact)
    val emergencyContact: StateFlow<String> = _emergencyContact.asStateFlow()

    // Supabase Auth & Registration State
    private val initialSession = prefs.loadAuthSession()
    private val _isSignedIn = MutableStateFlow(initialSession != null)
    val isSignedIn: StateFlow<Boolean> = _isSignedIn.asStateFlow()

    private val _hasCompletedRegistration = MutableStateFlow(prefs.hasCompletedRegistration)
    val hasCompletedRegistration: StateFlow<Boolean> = _hasCompletedRegistration.asStateFlow()

    private val _isGuestMode = MutableStateFlow(prefs.isGuestMode)
    val isGuestMode: StateFlow<Boolean> = _isGuestMode.asStateFlow()

    private val _verifiedEmail = MutableStateFlow(initialSession?.email ?: "")
    val verifiedEmail: StateFlow<String> = _verifiedEmail.asStateFlow()

    private val _isAuthBusy = MutableStateFlow(false)
    val isAuthBusy: StateFlow<Boolean> = _isAuthBusy.asStateFlow()

    private val _awaitingOtpEmail = MutableStateFlow<String?>(null)
    val awaitingOtpEmail: StateFlow<String?> = _awaitingOtpEmail.asStateFlow()

    private val _googleProviderEnabled = MutableStateFlow<Boolean?>(null)
    val googleProviderEnabled: StateFlow<Boolean?> = _googleProviderEnabled.asStateFlow()

    private val _authErrorMessage = MutableStateFlow<String?>(null)
    val authErrorMessage: StateFlow<String?> = _authErrorMessage.asStateFlow()

    private val _authInfoMessage = MutableStateFlow<String?>(null)
    val authInfoMessage: StateFlow<String?> = _authInfoMessage.asStateFlow()

    private var lastPendingPassword: String = ""

    private val _voiceAlertsEnabled = MutableStateFlow(prefs.voiceAlertsEnabled)
    val voiceAlertsEnabled: StateFlow<Boolean> = _voiceAlertsEnabled.asStateFlow()

    private val _twsMuteEnabled = MutableStateFlow(prefs.twsButtonMuteEnabled)
    val twsMuteEnabled: StateFlow<Boolean> = _twsMuteEnabled.asStateFlow()

    private val _crashDetectionEnabled = MutableStateFlow(prefs.crashDetectionEnabled)
    val crashDetectionEnabled: StateFlow<Boolean> = _crashDetectionEnabled.asStateFlow()

    private val _hybridRelayEnabled = MutableStateFlow(prefs.hybridRelayEnabled)
    val hybridRelayEnabled: StateFlow<Boolean> = _hybridRelayEnabled.asStateFlow()

    private val _forceVoiceRelay4g = MutableStateFlow(prefs.forceVoiceRelay4g)
    val forceVoiceRelay4g: StateFlow<Boolean> = _forceVoiceRelay4g.asStateFlow()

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

    private val _tileCacheRevision = MutableStateFlow(0)
    val tileCacheRevision: StateFlow<Int> = _tileCacheRevision.asStateFlow()

    private val _isCachingArea = MutableStateFlow(false)
    val isCachingArea: StateFlow<Boolean> = _isCachingArea.asStateFlow()

    private val _cacheDone = MutableStateFlow(0)
    val cacheDone: StateFlow<Int> = _cacheDone.asStateFlow()

    private val _cacheTotal = MutableStateFlow(0)
    val cacheTotal: StateFlow<Int> = _cacheTotal.asStateFlow()

    private val _isLobbyScanning = MutableStateFlow(false)

    private var micPreviewJob: Job? = null
    private val lobbyWifiDirect by lazy { WifiDirectMeshTransport(appContext, prefs.nodeId) }
    private val lobbyBleBridge by lazy { BleL2capBridge(appContext, prefs.nodeId) }

    init {
        viewModelScope.launch {
            lobbyWifiDirect.discoveredConvoys.collect {
                publishLobbyConvoys()
            }
        }
        viewModelScope.launch {
            lobbyBleBridge.discoveredConvoys.collect {
                publishLobbyConvoys()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val googleOk = SupabaseAuthClient.isGoogleProviderEnabled()
            _googleProviderEnabled.value = googleOk
        }
    }

    fun ensureGoogleProviderReady(
        disabledMsg: String,
        onReady: () -> Unit
    ) {
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        if (_googleProviderEnabled.value == true) {
            onReady()
            return
        }
        _isAuthBusy.value = true
        viewModelScope.launch(Dispatchers.IO) {
            val enabledNow = SupabaseAuthClient.isGoogleProviderEnabled()
            _googleProviderEnabled.value = enabledNow
            _isAuthBusy.value = false
            if (enabledNow) {
                launch(Dispatchers.Main) { onReady() }
            } else {
                _authErrorMessage.value = SupabaseAuthClient.sanitizeErrorMessage(disabledMsg)
            }
        }
    }

    fun buildFallbackBrowserGoogleOAuthUrl(): String {
        val verifier = SupabaseAuthClient.generateCodeVerifier()
        prefs.pendingPkceVerifier = verifier
        val challenge = SupabaseAuthClient.computeS256Challenge(verifier)
        return SupabaseAuthClient.buildGooglePkceAuthorizeUrl(challenge)
    }

    fun signInWithGoogleIdToken(idToken: String, rawNonce: String) {
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val result = SupabaseAuthClient.signInWithGoogleIdToken(idToken, rawNonce)
            processAuthResult(result)
        }
    }

    fun markGoogleSsoUnavailableHint(msg: String) {
        _googleProviderEnabled.value = false
        _authErrorMessage.value = SupabaseAuthClient.sanitizeErrorMessage(msg)
    }

    fun onDeviceGmailPicked(email: String, infoMessage: String) {
        val clean = email.trim()
        if (clean.isNotBlank()) {
            _verifiedEmail.value = clean
            _authErrorMessage.value = null
            _authInfoMessage.value = infoMessage
        }
    }

    fun clearAuthFeedback() {
        _authErrorMessage.value = null
        _authInfoMessage.value = null
    }

    fun handleAuthDeepLinkCallback(callbackUri: String) {
        val oauthError = SupabaseAuthClient.extractOAuthErrorFromCallback(callbackUri)
        if (oauthError != null) {
            prefs.pendingPkceVerifier = null
            _authErrorMessage.value = oauthError
            _isAuthBusy.value = false
            return
        }
        val code = SupabaseAuthClient.extractAuthCodeFromCallback(callbackUri) ?: return
        val verifier = prefs.pendingPkceVerifier ?: return
        prefs.pendingPkceVerifier = null
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val result = SupabaseAuthClient.exchangePkceCode(code, verifier)
            processAuthResult(result)
        }
    }

    fun signInWithEmail(email: String, password: String) {
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val res = SupabaseAuthClient.signInWithEmailPassword(email, password)
            processAuthResult(res)
        }
    }

    fun signUpWithEmail(email: String, password: String) {
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        lastPendingPassword = password
        viewModelScope.launch(Dispatchers.IO) {
            val res = SupabaseAuthClient.signUpWithEmailPassword(email, password)
            processAuthResult(res)
        }
    }

    fun verifyOtp(email: String, code: String) {
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            val res = SupabaseAuthClient.verifyEmailOtp(email, code)
            processAuthResult(res)
        }
    }

    fun retrySignInAfterOtp(email: String) {
        val pwd = lastPendingPassword
        if (pwd.isBlank()) {
            _awaitingOtpEmail.value = null
            _authErrorMessage.value = null
            return
        }
        signInWithEmail(email, pwd)
    }

    fun resendSignupEmail(email: String, successNote: String) {
        _isAuthBusy.value = true
        _authErrorMessage.value = null
        _authInfoMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = SupabaseAuthClient.resendSignupConfirmation(email)) {
                is AuthActionResult.Success -> _authInfoMessage.value = successNote
                is AuthActionResult.Failure -> _authErrorMessage.value = res.message
                is AuthActionResult.NeedsOtpConfirmation -> Unit
            }
            _isAuthBusy.value = false
        }
    }

    fun cancelOtpFlow() {
        lastPendingPassword = ""
        _awaitingOtpEmail.value = null
        _authErrorMessage.value = null
        _authInfoMessage.value = null
    }

    fun continueAsOfflineGuest() {
        prefs.isGuestMode = true
        _isGuestMode.value = true
        _authErrorMessage.value = null
    }

    fun saveRegistrationForm(name: String, bike: String, bloodType: String, emergencyContact: String) {
        val cleanName = name.trim().ifBlank { "Rider" }
        val cleanBike = bike.trim()
        val cleanBlood = bloodType.trim().ifBlank { "-" }
        val cleanEmergency = emergencyContact.trim()

        val session = prefs.loadAuthSession()
        val profile = RiderRegistrationProfile(
            userId = session?.userId ?: "guest-${prefs.nodeId}",
            email = session?.email ?: "",
            displayName = cleanName,
            bikeModel = cleanBike,
            bloodType = cleanBlood,
            emergencyContact = cleanEmergency,
            authProvider = session?.authProvider ?: "offline_guest"
        )

        prefs.saveRegistrationProfile(profile)
        _riderName.value = cleanName
        _bikeLabel.value = cleanBike
        _bloodType.value = cleanBlood
        _emergencyContact.value = cleanEmergency
        _hasCompletedRegistration.value = true
        MeshIntercomService.updateRiderIdentity(cleanName, cleanBike)

        if (session != null) {
            _isAuthBusy.value = true
            viewModelScope.launch(Dispatchers.IO) {
                SupabaseAuthClient.upsertRiderProfile(profile, session.accessToken)
                _isAuthBusy.value = false
            }
        }
    }

    fun openEditRegistration() {
        _hasCompletedRegistration.value = false
    }

    fun canCancelEditRegistration(): Boolean = prefs.hasCompletedRegistration

    fun cancelEditRegistration() {
        if (prefs.hasCompletedRegistration) {
            _hasCompletedRegistration.value = true
        }
    }

    fun signOutAccount() {
        stopActiveRide()
        prefs.clearAuthAndRegistration()
        _isSignedIn.value = false
        _hasCompletedRegistration.value = false
        _isGuestMode.value = false
        _verifiedEmail.value = ""
        _awaitingOtpEmail.value = null
    }

    private suspend fun processAuthResult(result: AuthActionResult<AuthSession>) {
        when (result) {
            is AuthActionResult.Success -> {
                val session = result.data
                prefs.saveAuthSession(session)
                val cloudProfile = withContext(Dispatchers.IO) {
                    SupabaseAuthClient.fetchRiderProfile(session.userId, session.accessToken)
                }
                if (cloudProfile != null && cloudProfile.displayName.isNotBlank()) {
                    prefs.saveRegistrationProfile(cloudProfile)
                    _riderName.value = cloudProfile.displayName
                    _bikeLabel.value = cloudProfile.bikeModel
                    _bloodType.value = cloudProfile.bloodType
                    _emergencyContact.value = cloudProfile.emergencyContact
                    _hasCompletedRegistration.value = true
                    MeshIntercomService.updateRiderIdentity(cloudProfile.displayName, cloudProfile.bikeModel)
                } else {
                    val suggested = session.email.substringBefore("@").take(16).ifBlank { prefs.riderName }
                    _riderName.value = suggested
                    _hasCompletedRegistration.value = false
                }
                _verifiedEmail.value = session.email
                _awaitingOtpEmail.value = null
                lastPendingPassword = ""
                _authErrorMessage.value = null
                _authInfoMessage.value = null
                _isGuestMode.value = false
                _isSignedIn.value = true
                _isAuthBusy.value = false
            }

            is AuthActionResult.NeedsOtpConfirmation -> {
                _awaitingOtpEmail.value = result.email
                _isAuthBusy.value = false
            }

            is AuthActionResult.Failure -> {
                _authErrorMessage.value = result.message
                _isAuthBusy.value = false
            }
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
        val next = if (_language.value == AppLanguage.INDONESIAN) AppLanguage.ENGLISH else AppLanguage.INDONESIAN
        setLanguage(next)
    }

    fun setLanguage(lang: AppLanguage) {
        _language.value = lang
        prefs.language = lang
        MeshIntercomService.updateLanguage(lang)
    }

    fun cycleThemeMode() {
        setThemeMode(_themeMode.value.next())
    }

    fun setThemeMode(mode: AppThemeMode) {
        _themeMode.value = mode
        prefs.themeMode = mode
    }

    fun updateProfile(newName: String, newBike: String) {
        val session = prefs.loadAuthSession()
        val profile = RiderRegistrationProfile(
            userId = session?.userId ?: "guest-${prefs.nodeId}",
            email = session?.email ?: "",
            displayName = newName.trim().ifBlank { "Rider" },
            bikeModel = newBike.trim(),
            bloodType = _bloodType.value,
            emergencyContact = _emergencyContact.value,
            authProvider = session?.authProvider ?: "offline_guest"
        )
        prefs.saveRegistrationProfile(profile)
        _riderName.value = profile.displayName
        _bikeLabel.value = profile.bikeModel
        MeshIntercomService.updateRiderIdentity(profile.displayName, profile.bikeModel)
        if (session != null) {
            viewModelScope.launch(Dispatchers.IO) {
                SupabaseAuthClient.upsertRiderProfile(profile, session.accessToken)
            }
        }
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

    fun setCrashDetection(enabled: Boolean) {
        _crashDetectionEnabled.value = enabled
        prefs.crashDetectionEnabled = enabled
        MeshIntercomService.updateCrashDetectionEnabled(enabled)
    }

    fun setHybridRelayEnabled(enabled: Boolean) {
        _hybridRelayEnabled.value = enabled
        prefs.hybridRelayEnabled = enabled
        MeshIntercomService.updateHybridRelayEnabled(enabled)
    }

    fun setForceVoiceRelay4g(enabled: Boolean) {
        _forceVoiceRelay4g.value = enabled
        prefs.forceVoiceRelay4g = enabled
        MeshIntercomService.updateForceVoiceRelay4g(enabled)
    }

    fun dismissOemHint() {
        _hasDismissedOemHint.value = true
        prefs.hasDismissedOemHint = true
    }

    fun notifyTileReady() {
        _tileCacheRevision.value = _tileCacheRevision.value + 1
    }

    fun prefetchMapArea(lat: Double, lon: Double, isDark: Boolean) {
        if (_isCachingArea.value) return
        _isCachingArea.value = true
        _cacheDone.value = 0
        _cacheTotal.value = 100

        viewModelScope.launch(Dispatchers.Main) {
            try {
                MapLibre.getInstance(appContext)
                val styleUrl = if (isDark) {
                    "https://tiles.openfreemap.org/styles/dark"
                } else {
                    "https://tiles.openfreemap.org/styles/bright"
                }
                val bounds = LatLngBounds.from(
                    (lat + 0.045).coerceAtMost(85.0),
                    lon + 0.045,
                    (lat - 0.045).coerceAtLeast(-85.0),
                    lon - 0.045
                )
                val density = appContext.resources.displayMetrics.density
                val definition = OfflineTilePyramidRegionDefinition(styleUrl, bounds, 11.0, 14.0, density)
                val manager = OfflineManager.getInstance(appContext)
                manager.setOfflineMapboxTileCountLimit(20_000L)
                manager.createOfflineRegion(
                    definition,
                    "konvox_corridor".toByteArray(Charsets.UTF_8),
                    object : OfflineManager.CreateOfflineRegionCallback {
                        override fun onCreate(offlineRegion: OfflineRegion) {
                            offlineRegion.setObserver(object : OfflineRegion.OfflineRegionObserver {
                                override fun onStatusChanged(status: OfflineRegionStatus) {
                                    val req = status.requiredResourceCount.toInt().coerceAtLeast(1)
                                    val done = status.completedResourceCount.toInt().coerceAtMost(req)
                                    _cacheDone.value = done
                                    _cacheTotal.value = req
                                    if (status.isComplete) {
                                        offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                        _isCachingArea.value = false
                                        notifyTileReady()
                                    }
                                }

                                override fun onError(error: OfflineRegionError) {
                                    offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    _isCachingArea.value = false
                                }

                                override fun mapboxTileCountLimitExceeded(limit: Long) {
                                    offlineRegion.setDownloadState(OfflineRegion.STATE_INACTIVE)
                                    _isCachingArea.value = false
                                }
                            })
                            offlineRegion.setDownloadState(OfflineRegion.STATE_ACTIVE)
                        }

                        override fun onError(error: String) {
                            _isCachingArea.value = false
                        }
                    }
                )
            } catch (_: Exception) {
                _isCachingArea.value = false
            }
        }
    }

    fun startPassiveLobbyDiscovery() {
        if (sessionState.value.isRideActive || _isLobbyScanning.value) return
        if (!_readiness.value.canStartMeshMinimum) return

        _isLobbyScanning.value = true
        lobbyBleBridge.startPassiveLobbyScan()
        lobbyWifiDirect.startPassiveLobbyScan()
    }

    fun refreshPassiveLobbyDiscovery() {
        if (sessionState.value.isRideActive) return
        if (!_readiness.value.canStartMeshMinimum) return
        _isLobbyScanning.value = true
        lobbyBleBridge.refreshPassiveLobbyScan()
        lobbyWifiDirect.refreshLobbyScan()
        publishLobbyConvoys()
    }

    fun stopPassiveLobbyDiscovery() {
        lobbyBleBridge.stopPassiveLobbyScan()
        lobbyWifiDirect.stopPassiveLobbyScan()
        _isLobbyScanning.value = false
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
            pinCode = pinCode.trim(),
            isCreator = true
        )
        launchConvoySession(config)
    }

    fun joinConvoy(config: ConvoyConfig) {
        launchConvoySession(config.copy(isCreator = false))
    }

    private fun launchConvoySession(config: ConvoyConfig) {
        stopLobbyMicPreview()
        stopPassiveLobbyDiscovery()
        prefs.saveLastConvoy(config)
        _lastConvoy.value = config
        MeshIntercomService.startRide(appContext, config)
    }

    fun stopActiveRide() {
        if (sessionState.value.isRideActive) {
            MeshIntercomService.stopRide(appContext)
        }
        refreshSystemReadiness()
    }

    fun toggleRideMute() {
        MeshIntercomService.toggleMute(appContext)
    }

    fun sendQuickAlert(type: QuickAlertType) {
        MeshIntercomService.sendQuickAlert(type)
    }

    fun dropWaypoint(category: WaypointCategory) {
        MeshIntercomService.dropWaypoint(category)
    }

    fun sendRiderStatus(status: RiderStatusType) {
        MeshIntercomService.sendRiderStatus(status)
    }

    fun cancelCrashCountdown() {
        MeshIntercomService.cancelCrashCountdown()
    }

    fun triggerManualSos() {
        MeshIntercomService.triggerManualSos()
    }

    fun loadNavigationFromDestination(destLat: Double, destLon: Double, destName: String) {
        val convoy = sessionState.value.activeConvoy
        if (convoy != null && !convoy.isCreator) {
            MeshIntercomService.notifyCaptainOnlyRouteError(_language.value)
            return
        }
        MeshIntercomService.setNavigationFromDestination(destLat, destLon, destName, _language.value)
    }

    fun loadNavigationFromMapsLink(rawInput: String) {
        val convoy = sessionState.value.activeConvoy
        if (convoy != null && !convoy.isCreator) {
            MeshIntercomService.notifyCaptainOnlyRouteError(_language.value)
            return
        }
        MeshIntercomService.setNavigationFromMapsLink(rawInput, _language.value)
    }

    fun clearNavigationRoute() {
        MeshIntercomService.clearNavigationRoute()
    }

    private fun publishLobbyConvoys() {
        val combined = lobbyWifiDirect.discoveredConvoys.value + lobbyBleBridge.discoveredConvoys.value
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
        tileCacheManager.destroy()
        lobbyWifiDirect.destroy()
        lobbyBleBridge.destroy()
        lobbyAudioRouter.destroy()
        super.onCleared()
    }
}
