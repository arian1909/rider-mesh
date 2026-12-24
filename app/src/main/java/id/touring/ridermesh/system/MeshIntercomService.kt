package id.touring.ridermesh.system

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import id.touring.ridermesh.MainActivity
import id.touring.ridermesh.audio.ActiveAudioGear
import id.touring.ridermesh.audio.FullDuplexAudioController
import id.touring.ridermesh.mesh.BleL2capBridge
import id.touring.ridermesh.mesh.MeshPacket
import id.touring.ridermesh.mesh.MeshRouter
import id.touring.ridermesh.mesh.WifiDirectMeshTransport
import id.touring.ridermesh.model.ActionNoticeBanner
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.DiscoveredConvoy
import id.touring.ridermesh.model.IncomingQuickAlert
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.NoticeTone
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer
import id.touring.ridermesh.model.RiderStatusBanner
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.SosAlertEvent
import id.touring.ridermesh.model.SosStateType
import id.touring.ridermesh.model.WaypointCategory
import id.touring.ridermesh.navigation.ActiveNavRouteState
import id.touring.ridermesh.navigation.ConvoyLocationEngine
import id.touring.ridermesh.navigation.ConvoyRouteEngine
import id.touring.ridermesh.navigation.GeoMath
import id.touring.ridermesh.navigation.NavGeoPoint
import id.touring.ridermesh.relay.EncryptedMqttRelayTransport
import id.touring.ridermesh.relay.KonvoxWssRelayTransport
import id.touring.ridermesh.safety.CrashCountdownUiState
import id.touring.ridermesh.safety.CrashDetectionMonitor
import id.touring.ridermesh.safety.HazardProximityEngine
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.StringsCatalog
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.random.Random

data class RideSessionUiState(
    val isRideActive: Boolean = false,
    val activeConvoy: ConvoyConfig? = null,
    val localNodeId: String = "",
    val riderName: String = "Rider",
    val bikeLabel: String = "",
    val peers: List<RiderPeer> = emptyList(),
    val discoveredConvoys: List<DiscoveredConvoy> = emptyList(),
    val isMicMuted: Boolean = false,
    val localMicLevel: Float = 0f,
    val isTransmittingVoice: Boolean = false,
    val voiceAlertsEnabled: Boolean = true,
    val twsButtonMuteEnabled: Boolean = true,
    val crashDetectionEnabled: Boolean = true,
    val activeAudioGear: ActiveAudioGear = ActiveAudioGear("Phone", "", false, false, false),
    val hardwareMeshCapability: String = "Offline Mesh P2P",
    val transportStatus: String = "Ready",
    val isRelayConnected: Boolean = false,
    val hybridRelayEnabled: Boolean = true,
    val forceVoiceRelay4g: Boolean = false,
    val relayStatusLabel: String = "RLY:OFF",
    val localGpsFix: LocalGpsFix? = null,
    val waypoints: List<ConvoyWaypoint> = emptyList(),
    val activeSosAlert: SosAlertEvent? = null,
    val latestStatusBanner: RiderStatusBanner? = null,
    val crashCountdown: CrashCountdownUiState = CrashCountdownUiState(),
    val latestQuickAlert: IncomingQuickAlert? = null,
    val latestActionNotice: ActionNoticeBanner? = null,
    val activeNavRoute: ActiveNavRouteState? = null,
    val isResolvingNavRoute: Boolean = false,
    val navRouteError: String? = null,
    val voiceDiagSummary: String = "",
    val recentEvents: List<String> = emptyList()
)

class MeshIntercomService : Service() {

    companion object {
        private const val CHANNEL_ID = "konvox_touring_channel"
        private const val NOTIFICATION_ID = 7701

        const val ACTION_START_RIDE = "id.touring.ridermesh.ACTION_START_RIDE"
        const val ACTION_STOP_RIDE = "id.touring.ridermesh.ACTION_STOP_RIDE"
        const val ACTION_TOGGLE_MUTE = "id.touring.ridermesh.ACTION_TOGGLE_MUTE"

        const val EXTRA_CONVOY_ID = "extra_convoy_id"
        const val EXTRA_CONVOY_NAME = "extra_convoy_name"
        const val EXTRA_CONVOY_PIN = "extra_convoy_pin"
        const val EXTRA_IS_CREATOR = "extra_is_creator"
        const val EXTRA_PREFER_JOIN_FIRST = "extra_prefer_join_first"

        private val _uiState = MutableStateFlow(RideSessionUiState())
        val uiState: StateFlow<RideSessionUiState> = _uiState.asStateFlow()

        @Volatile
        private var instance: MeshIntercomService? = null

        private val routeEngine = ConvoyRouteEngine()
        private val navScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var captainRouteRevCounter: Long = 0L

        @Volatile
        private var activeCaptainRouteSync: MeshPacket.DecodedRouteSync? = null

        @Volatile
        private var lastAppliedCaptainRouteKey: String = ""

        fun setNavigationFromDestination(destLat: Double, destLon: Double, destName: String, language: AppLanguage) {
            val convoy = _uiState.value.activeConvoy
            if (convoy != null && !convoy.isCreator) {
                notifyCaptainOnlyRouteError(language)
                return
            }
            _uiState.update { it.copy(isResolvingNavRoute = true, navRouteError = null) }
            navScope.launch {
                val originFix = _uiState.value.localGpsFix
                val built = routeEngine.buildRouteFromDestination(
                    destLat = destLat,
                    destLon = destLon,
                    destName = destName.ifBlank { String.format("%.4f, %.4f", destLat, destLon) },
                    waypoints = emptyList(),
                    sourceUrl = "",
                    originLat = originFix?.latitude,
                    originLon = originFix?.longitude,
                    language = language
                )
                val nowRev = maxOf(System.currentTimeMillis() / 1000L, ++captainRouteRevCounter)
                captainRouteRevCounter = nowRev
                activeCaptainRouteSync = MeshPacket.DecodedRouteSync(
                    action = MeshPacket.ROUTE_ACTION_SET,
                    routeRevision = nowRev,
                    destLat = built.destination.latitude,
                    destLon = built.destination.longitude,
                    destName = built.destinationName,
                    waypoints = emptyList(),
                    sourceUrl = ""
                )
                _uiState.update {
                    it.copy(
                        activeNavRoute = built,
                        isResolvingNavRoute = false,
                        navRouteError = null
                    )
                }
                instance?.broadcastCaptainRouteIfNeeded()
                instance?.appendEventLog("[NAV] Route -> ${built.destinationName}")
            }
        }

        fun setNavigationFromMapsLink(rawInput: String, language: AppLanguage) {
            val trimmed = rawInput.trim()
            if (trimmed.isEmpty()) return
            val convoy = _uiState.value.activeConvoy
            if (convoy != null && !convoy.isCreator) {
                val hint = StringsCatalog.forLanguage(language).routeCaptainOnlyHint
                _uiState.update { it.copy(navRouteError = hint) }
                instance?.showActionNotice(
                    ActionNoticeBanner(
                        title = hint,
                        iconKind = KonvoxIconKind.TACTICAL_MAP,
                        tone = NoticeTone.AMBER
                    )
                )
                return
            }
            _uiState.update { it.copy(isResolvingNavRoute = true, navRouteError = null) }
            navScope.launch {
                val originFix = _uiState.value.localGpsFix
                val result = routeEngine.resolveAndBuildRoute(
                    rawInput = trimmed,
                    originLat = originFix?.latitude,
                    originLon = originFix?.longitude,
                    language = language
                )
                result.onSuccess { route ->
                    val nowRev = maxOf(System.currentTimeMillis() / 1000L, ++captainRouteRevCounter)
                    captainRouteRevCounter = nowRev
                    val sync = MeshPacket.DecodedRouteSync(
                        action = MeshPacket.ROUTE_ACTION_SET,
                        routeRevision = nowRev,
                        destLat = route.destination.latitude,
                        destLon = route.destination.longitude,
                        destName = route.destinationName,
                        waypoints = route.waypoints.map { it.latitude to it.longitude },
                        sourceUrl = route.sourceUrl
                    )
                    activeCaptainRouteSync = sync
                    _uiState.update {
                        it.copy(
                            activeNavRoute = route,
                            isResolvingNavRoute = false,
                            navRouteError = null
                        )
                    }
                    instance?.broadcastCaptainRouteIfNeeded()
                    instance?.appendEventLog("[NAV] Route -> ${route.destinationName}")
                }.onFailure {
                    _uiState.update {
                        it.copy(
                            isResolvingNavRoute = false,
                            navRouteError = StringsCatalog.forLanguage(language).routeParseError
                        )
                    }
                }
            }
        }

        fun clearNavigationRoute() {
            val convoy = _uiState.value.activeConvoy
            if (convoy != null && !convoy.isCreator) return
            routeEngine.clearRoute()
            val nowRev = maxOf(System.currentTimeMillis() / 1000L, ++captainRouteRevCounter)
            captainRouteRevCounter = nowRev
            if (convoy?.isCreator == true) {
                activeCaptainRouteSync = MeshPacket.DecodedRouteSync(
                    action = MeshPacket.ROUTE_ACTION_CLEAR,
                    routeRevision = nowRev,
                    destLat = 0.0,
                    destLon = 0.0,
                    destName = "",
                    waypoints = emptyList(),
                    sourceUrl = ""
                )
                instance?.broadcastCaptainRouteIfNeeded()
            } else {
                activeCaptainRouteSync = null
            }
            _uiState.update {
                it.copy(
                    activeNavRoute = null,
                    isResolvingNavRoute = false,
                    navRouteError = null
                )
            }
        }

        fun notifyCaptainOnlyRouteError(language: AppLanguage) {
            val hint = StringsCatalog.forLanguage(language).routeCaptainOnlyHint
            _uiState.update { it.copy(navRouteError = hint) }
            instance?.showActionNotice(
                ActionNoticeBanner(
                    title = hint,
                    iconKind = KonvoxIconKind.TACTICAL_MAP,
                    tone = NoticeTone.AMBER
                )
            )
        }

        fun startRide(context: Context, config: ConvoyConfig) {
            val intent = Intent(context, MeshIntercomService::class.java).apply {
                action = ACTION_START_RIDE
                putExtra(EXTRA_CONVOY_ID, config.convoyId)
                putExtra(EXTRA_CONVOY_NAME, config.convoyName)
                putExtra(EXTRA_CONVOY_PIN, config.pinCode)
                putExtra(EXTRA_IS_CREATOR, config.isCreator)
                putExtra(EXTRA_PREFER_JOIN_FIRST, config.preferJoinExistingFirst)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopRide(context: Context) {
            val inst = instance
            if (inst != null) {
                inst.terminateRideAndStop()
            } else {
                _uiState.update { it.copy(isRideActive = false, activeConvoy = null, peers = emptyList()) }
                context.stopService(Intent(context, MeshIntercomService::class.java))
            }
        }

        fun toggleMute(context: Context) {
            instance?.handleToggleMute() ?: run {
                val intent = Intent(context, MeshIntercomService::class.java).apply {
                    action = ACTION_TOGGLE_MUTE
                }
                context.startService(intent)
            }
        }

        fun sendQuickAlert(alertType: QuickAlertType) {
            instance?.handleOutgoingQuickAlert(alertType)
        }

        fun dropWaypoint(category: WaypointCategory) {
            instance?.handleDropWaypoint(category)
        }

        fun sendRiderStatus(status: RiderStatusType) {
            instance?.handleOutgoingRiderStatus(status)
        }

        fun cancelCrashCountdown() {
            instance?.handleCancelCrashCountdown()
        }

        fun triggerManualSos() {
            instance?.crashMonitor?.triggerManualSos()
        }

        fun dismissSosBanner() {
            _uiState.update { it.copy(activeSosAlert = null) }
        }

        fun dismissStatusBanner() {
            _uiState.update { it.copy(latestStatusBanner = null) }
        }

        fun updateRiderIdentity(name: String, bike: String) {
            _uiState.update { it.copy(riderName = name, bikeLabel = bike) }
        }

        fun updateLanguage(language: AppLanguage) {
            instance?.applyLanguage(language)
        }

        fun updateVoiceAlertsEnabled(enabled: Boolean) {
            _uiState.update { it.copy(voiceAlertsEnabled = enabled) }
            instance?.applyVoiceAlertsEnabled(enabled)
        }

        fun updateTwsButtonMuteEnabled(enabled: Boolean) {
            _uiState.update { it.copy(twsButtonMuteEnabled = enabled) }
        }

        fun updateCrashDetectionEnabled(enabled: Boolean) {
            _uiState.update { it.copy(crashDetectionEnabled = enabled) }
            instance?.applyCrashDetectionEnabled(enabled)
        }

        fun updateHybridRelayEnabled(enabled: Boolean) {
            _uiState.update {
                it.copy(
                    hybridRelayEnabled = enabled,
                    relayStatusLabel = if (enabled) it.relayStatusLabel else "RLY:OFF"
                )
            }
            instance?.applyHybridRelayEnabled(enabled)
        }

        fun updateForceVoiceRelay4g(enabled: Boolean) {
            _uiState.update { it.copy(forceVoiceRelay4g = enabled) }
            instance?.applyForceVoiceRelay4g(enabled)
        }

        fun dismissQuickAlertBanner() {
            _uiState.update { it.copy(latestQuickAlert = null) }
        }

        fun dismissActionNotice() {
            _uiState.update { it.copy(latestActionNotice = null) }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var prefs: RiderPreferences
    private lateinit var audioController: FullDuplexAudioController
    private lateinit var meshRouter: MeshRouter
    private lateinit var meshTransport: WifiDirectMeshTransport
    private lateinit var bleBridge: BleL2capBridge
    private lateinit var wssRelay: KonvoxWssRelayTransport
    private lateinit var mqttRelay: EncryptedMqttRelayTransport
    private val voiceBundleLock = Any()
    private val pendingRelayVoiceFrames = ArrayList<ByteArray>(2)
    private var pendingRelayVoiceBaseSeq: Int = 0
    private lateinit var locationEngine: ConvoyLocationEngine
    private lateinit var hazardEngine: HazardProximityEngine
    private lateinit var crashMonitor: CrashDetectionMonitor

    private var heartbeatJob: Job? = null
    private var uiSyncJob: Job? = null
    private var noticeClearJob: Job? = null
    private var lastOutgoingActionKey: String = ""
    private var lastOutgoingActionMs: Long = 0L
    private var wifiLock: WifiManager.WifiLock? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var mediaSession: MediaSessionCompat? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private fun currentStrings() = StringsCatalog.forLanguage(prefs.language)

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> audioController.setPausedForCellularCall(true)
            AudioManager.AUDIOFOCUS_GAIN -> {
                audioController.setPausedForCellularCall(false)
                audioController.deviceRouter.refreshRouting()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = RiderPreferences(this)
        createNotificationChannel()

        audioController = FullDuplexAudioController(
            context = this,
            initialLanguage = prefs.language,
            onEncodedVoiceFrame = { seq, opusBytes ->
                meshRouter.originateAudioFrame(seq, opusBytes)
                if (prefs.hybridRelayEnabled && wssRelay.isRelayConnected.value && meshRouter.shouldSendVoiceViaRelay()) {
                    val pairToSend: Pair<Int, List<ByteArray>>? = synchronized(voiceBundleLock) {
                        if (pendingRelayVoiceFrames.isEmpty()) {
                            pendingRelayVoiceBaseSeq = seq
                        }
                        pendingRelayVoiceFrames.add(opusBytes.copyOf())
                        if (pendingRelayVoiceFrames.size >= 2) {
                            val batch = pendingRelayVoiceFrames.toList()
                            val base = pendingRelayVoiceBaseSeq
                            pendingRelayVoiceFrames.clear()
                            base to batch
                        } else {
                            null
                        }
                    }
                    if (pairToSend != null) {
                        meshRouter.originateBundledAudioFrames(pairToSend.first, pairToSend.second)
                    }
                } else {
                    synchronized(voiceBundleLock) { pendingRelayVoiceFrames.clear() }
                }
            }
        ).apply {
            voiceAlertsEnabled = prefs.voiceAlertsEnabled
        }

        hazardEngine = HazardProximityEngine(localNodeId = prefs.nodeId)

        wssRelay = KonvoxWssRelayTransport(
            onRelayPacketReceived = { rawBytes ->
                meshRouter.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, rawBytes)
            }
        )

        mqttRelay = EncryptedMqttRelayTransport(
            localNodeId = prefs.nodeId,
            onRelayPacketReceived = { rawBytes ->
                if (prefs.hybridRelayEnabled && !wssRelay.isRelayConnected.value) {
                    meshRouter.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, rawBytes)
                }
            }
        )

        meshRouter = MeshRouter(
            rawLocalNodeId = prefs.nodeId,
            sendToDirectEndpoints = { targets, bytes ->
                val bleTargets = targets.filter { it.startsWith(BleL2capBridge.ENDPOINT_PREFIX) }.toSet()
                val wifiDirectTargets = targets.filterNot { it.startsWith(BleL2capBridge.ENDPOINT_PREFIX) }.toSet()
                if (wifiDirectTargets.isNotEmpty()) {
                    meshTransport.sendBytesToEndpoints(wifiDirectTargets, bytes)
                }
                if (bleTargets.isNotEmpty()) {
                    bleBridge.sendBytesToEndpoints(bleTargets, bytes)
                }
            },
            onRemoteAudioFrame = { originNodeId, seq, opus ->
                audioController.onIncomingPeerAudio(originNodeId, seq, opus, fromRelay = false)
            },
            onRemoteAudioFrameEx = { originNodeId, seq, opus, fromRelay ->
                audioController.onIncomingPeerAudio(originNodeId, seq, opus, fromRelay = fromRelay)
            },
            onQuickAlertReceived = { _, senderName, alertType ->
                val s = currentStrings()
                val incoming = IncomingQuickAlert(senderName = senderName, alertType = alertType)
                _uiState.update { it.copy(latestQuickAlert = incoming) }
                val spoken = alertType.spokenAnnouncement(s)
                appendEventLog("[ALERT] $senderName $spoken")
                vibrateNotice()
                audioController.announceRiderCue(s.ttsQuickAlertFrom(senderName, spoken), risingTone = true)
            },
            onPeerJoined = { peer ->
                val s = currentStrings()
                appendEventLog("[JOIN] ${s.ttsJoined(peer.displayName)}")
                audioController.announceRiderCue(s.ttsJoined(peer.displayName), risingTone = true)
            },
            onPeerOutOfRange = { peer ->
                val s = currentStrings()
                appendEventLog("[WAIT] ${s.ttsOutOfRange(peer.displayName)}")
                audioController.announceRiderCue(s.ttsOutOfRange(peer.displayName), risingTone = false)
            },
            onPeerRejoined = { peer ->
                val s = currentStrings()
                appendEventLog("[SYNC] ${s.ttsRejoined(peer.displayName)}")
                audioController.announceRiderCue(s.ttsRejoined(peer.displayName), risingTone = true)
            },
            sendToInternetRelay = { bytes ->
                if (prefs.hybridRelayEnabled) {
                    if (wssRelay.isRelayConnected.value) {
                        wssRelay.sendPacketBytes(bytes)
                    } else {
                        val isBundle = bytes.size >= MeshPacket.HEADER_BYTES && bytes[2] == MeshPacket.TYPE_AUDIO_BUNDLE
                        if (!isBundle) {
                            mqttRelay.sendPacketBytes(bytes)
                        }
                    }
                }
            },
            onWaypointReceived = { wp ->
                val active = hazardEngine.addOrUpdateWaypoint(wp)
                _uiState.update { it.copy(waypoints = active) }
                val s = currentStrings()
                val label = wp.category.label(s)
                appendEventLog("[PIN] ${wp.senderName}: $label")
                showActionNotice(
                    ActionNoticeBanner(
                        title = s.noticePinReceivedTitle(wp.senderName, label),
                        iconKind = wp.category.iconKind,
                        tone = if (wp.category.isHazard) NoticeTone.AMBER else NoticeTone.LIVE
                    )
                )
                vibrateNotice()
                audioController.announceRiderCue(
                    spokenText = s.ttsPinFrom(wp.senderName, label),
                    risingTone = !wp.category.isHazard
                )
            },
            onSosAlertReceived = { sos ->
                val s = currentStrings()
                if (sos.state == SosStateType.CANCELLED_OK) {
                    _uiState.update { state ->
                        val nextSos = if (state.activeSosAlert?.originNodeId == sos.originNodeId) null else state.activeSosAlert
                        state.copy(activeSosAlert = nextSos)
                    }
                    appendEventLog("[OK] ${sos.senderName}: SOS OK")
                } else {
                    _uiState.update { it.copy(activeSosAlert = sos) }
                    appendEventLog("[SOS] ${sos.senderName} (${sos.preImpactSpeedKmh} km/h)")
                    vibrateNotice()
                    audioController.announceRiderCue(s.ttsCrashIncoming(sos.senderName), risingTone = true)
                }
            },
            onRiderStatusReceived = { banner ->
                val s = currentStrings()
                _uiState.update { it.copy(latestStatusBanner = banner) }
                val spoken = banner.status.spokenText(s)
                appendEventLog("[STATUS] ${banner.senderName} $spoken")
                audioController.announceRiderCue(s.ttsStatusUpdate(banner.senderName, spoken), risingTone = true)
            },
            onRouteSyncReceived = { originNodeId, senderName, sync ->
                if (_uiState.value.activeConvoy?.isCreator == true) return@MeshRouter
                val key = "$originNodeId:${sync.routeRevision}:${sync.action}"
                if (key == lastAppliedCaptainRouteKey) return@MeshRouter
                lastAppliedCaptainRouteKey = key
                val s = currentStrings()
                val captainLabel = senderName.ifBlank { s.roadCaptainBadge }

                if (sync.action == MeshPacket.ROUTE_ACTION_CLEAR) {
                    routeEngine.clearRoute()
                    _uiState.update {
                        it.copy(
                            activeNavRoute = null,
                            isResolvingNavRoute = false,
                            navRouteError = null
                        )
                    }
                    val cue = s.ttsCaptainRouteCleared(captainLabel)
                    appendEventLog("[NAV] $cue")
                    audioController.announceRiderCue(cue, risingTone = false)
                } else {
                    _uiState.update { it.copy(isResolvingNavRoute = true, navRouteError = null) }
                    navScope.launch {
                        val fix = _uiState.value.localGpsFix
                        val built = routeEngine.buildRouteFromDestination(
                            destLat = sync.destLat,
                            destLon = sync.destLon,
                            destName = sync.destName,
                            waypoints = sync.waypoints.map { NavGeoPoint(it.first, it.second) },
                            sourceUrl = sync.sourceUrl,
                            originLat = fix?.latitude,
                            originLon = fix?.longitude,
                            language = prefs.language
                        )
                        _uiState.update {
                            it.copy(
                                activeNavRoute = built,
                                isResolvingNavRoute = false,
                                navRouteError = null
                            )
                        }
                        val cue = s.ttsCaptainRouteSet(captainLabel, built.destinationName)
                        appendEventLog("[NAV] $cue")
                        showActionNotice(
                            ActionNoticeBanner(
                                title = "${s.routeByCaptainBadge}: ${built.destinationName}",
                                iconKind = KonvoxIconKind.TACTICAL_MAP,
                                tone = NoticeTone.LIVE
                            )
                        )
                        vibrateNotice()
                        audioController.announceRiderCue(cue, risingTone = true)
                    }
                }
            }
        )

        locationEngine = ConvoyLocationEngine(
            context = this,
            onFixUpdated = { fix ->
                val s = currentStrings()
                val navUpdate = routeEngine.evaluateProgress(fix, prefs.language)
                _uiState.update {
                    it.copy(
                        localGpsFix = fix,
                        activeNavRoute = navUpdate?.routeState ?: it.activeNavRoute
                    )
                }
                crashMonitor.onGpsSpeedUpdated(fix.speedKmh)
                navUpdate?.voiceCueToSpeak?.let { cue ->
                    appendEventLog("[NAV] $cue")
                    audioController.announceRiderCue(cue, risingTone = true)
                }
                if (navUpdate?.needsReroute == true) {
                    val dest = navUpdate.routeState.destination
                    val wps = navUpdate.routeState.waypoints
                    val destName = navUpdate.routeState.destinationName
                    val srcUrl = navUpdate.routeState.sourceUrl
                    navScope.launch {
                        val refreshed = routeEngine.buildRouteFromDestination(
                            destLat = dest.latitude,
                            destLon = dest.longitude,
                            destName = destName,
                            waypoints = wps,
                            sourceUrl = srcUrl,
                            originLat = fix.latitude,
                            originLon = fix.longitude,
                            language = prefs.language
                        )
                        _uiState.update { it.copy(activeNavRoute = refreshed) }
                    }
                }
                hazardEngine.evaluateFix(fix) { wp, distMeters ->
                    vibrateNotice()
                    val cue = s.ttsHazardNearby(wp.senderName, wp.category.label(s), distMeters.roundToInt())
                    appendEventLog("[WARN] $cue")
                    audioController.announceRiderCue(cue, risingTone = false)
                }
            },
            onBroadcastDue = { fix ->
                meshRouter.originateGpsFix(fix)
            }
        )

        crashMonitor = CrashDetectionMonitor(
            context = this,
            onSosTriggered = { stateType, peakG, preSpeed ->
                val fix = _uiState.value.localGpsFix
                val event = SosAlertEvent(
                    originNodeId = prefs.nodeId,
                    senderName = prefs.riderName,
                    state = stateType,
                    latitude = fix?.latitude ?: 0.0,
                    longitude = fix?.longitude ?: 0.0,
                    peakGForce = peakG,
                    preImpactSpeedKmh = preSpeed,
                    batteryPercent = readBatteryPercent(),
                    timestampEpochSec = System.currentTimeMillis() / 1000L,
                    medicalTag = prefs.medicalSosTag
                )
                meshRouter.originateSosAlert(event)
                appendEventLog("[SOS] ${prefs.riderName} (${stateType.name})")
                vibrateNotice()
            },
            onCountdownStarted = {
                val s = currentStrings()
                vibrateNotice()
                audioController.announceRiderCue(s.sosCountdownTitle, risingTone = false)
            }
        ).apply {
            isEnabled = prefs.crashDetectionEnabled
        }

        meshTransport = WifiDirectMeshTransport(
            context = this,
            rawLocalNodeId = prefs.nodeId,
            onPeerConnected = { epId, peerNodeId, peerName ->
                meshRouter.onDirectEndpointConnected(epId, peerNodeId, peerName)
                sendImmediateHeartbeat()
                broadcastCaptainRouteIfNeeded()
                _uiState.value.localGpsFix?.let { meshRouter.originateGpsFix(it) }
            },
            onPeerDisconnected = { epId ->
                meshRouter.onDirectEndpointDisconnected(epId)
            },
            onPacketBytesReceived = { epId, bytes ->
                meshRouter.onPacketReceived(epId, bytes)
            }
        )

        bleBridge = BleL2capBridge(
            context = this,
            localNodeId = prefs.nodeId,
            onBridgePeerConnected = { epId, peerNodeId, peerName ->
                meshRouter.onDirectEndpointConnected(epId, peerNodeId, peerName)
                sendImmediateHeartbeat()
                broadcastCaptainRouteIfNeeded()
                _uiState.value.localGpsFix?.let { meshRouter.originateGpsFix(it) }
            },
            onBridgePeerDisconnected = { epId ->
                meshRouter.onDirectEndpointDisconnected(epId)
            },
            onBridgePacketReceived = { epId, bytes ->
                meshRouter.onPacketReceived(epId, bytes)
            }
        )

        _uiState.update {
            it.copy(
                localNodeId = prefs.nodeId,
                riderName = prefs.riderName,
                bikeLabel = prefs.bikeLabel,
                voiceAlertsEnabled = prefs.voiceAlertsEnabled,
                twsButtonMuteEnabled = prefs.twsButtonMuteEnabled,
                crashDetectionEnabled = prefs.crashDetectionEnabled,
                hybridRelayEnabled = prefs.hybridRelayEnabled,
                forceVoiceRelay4g = prefs.forceVoiceRelay4g,
                relayStatusLabel = "RLY:OFF",
                hardwareMeshCapability = meshTransport.hardwareMeshCapabilityLabel
            )
        }
        meshRouter.allowRelayAudioWhileLocalAlive = prefs.forceVoiceRelay4g

        startCollectors()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_RIDE -> {
                val id = intent.getStringExtra(EXTRA_CONVOY_ID)?.ifBlank { "TR01" } ?: "TR01"
                val name = intent.getStringExtra(EXTRA_CONVOY_NAME)?.ifBlank { "Touring" } ?: "Touring"
                val pin = intent.getStringExtra(EXTRA_CONVOY_PIN) ?: ""
                val isCreator = intent.getBooleanExtra(EXTRA_IS_CREATOR, false)
                val preferJoinFirst = intent.getBooleanExtra(EXTRA_PREFER_JOIN_FIRST, false)
                val config = ConvoyConfig(
                    convoyId = id,
                    convoyName = name,
                    pinCode = pin,
                    isCreator = isCreator,
                    preferJoinExistingFirst = preferJoinFirst
                )
                prefs.saveLastConvoy(config.copy(preferJoinExistingFirst = false))
                beginActiveRideSession(config)
            }
            ACTION_TOGGLE_MUTE -> handleToggleMute()
            ACTION_STOP_RIDE -> terminateRideAndStop()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun beginActiveRideSession(config: ConvoyConfig) {
        promoteToForeground(config.convoyName, connectedCount = 0, muted = false)
        acquirePowerAndWifiLocks()
        requestCommunicationAudioFocus()
        setupMediaButtonSession()

        meshRouter.clearAll()
        hazardEngine.clear()
        lastAppliedCaptainRouteKey = ""
        if (!config.isCreator) {
            routeEngine.clearRoute()
            activeCaptainRouteSync = null
        }
        audioController.isMicMuted = false
        audioController.startFullDuplexSession()
        meshTransport.startConvoyMesh(config, prefs.riderName)
        bleBridge.startConvoyBridge(config, prefs.riderName)
        if (prefs.hybridRelayEnabled) {
            wssRelay.startRelay(config.convoyId, config.pinVerifier)
            mqttRelay.startRelay(config.convoyId, config.pinVerifier)
        } else {
            wssRelay.stopRelay()
            mqttRelay.stopRelay()
        }
        locationEngine.start()
        crashMonitor.start()

        val startMsg = if (prefs.language == AppLanguage.INDONESIAN) {
            if (prefs.hybridRelayEnabled) "[LIVE] KONVOX '${config.convoyName}' aktif (Hybrid Mesh + Relay)"
            else "[LIVE] KONVOX '${config.convoyName}' aktif (100% Full Offline Mesh)"
        } else {
            if (prefs.hybridRelayEnabled) "[LIVE] KONVOX '${config.convoyName}' active (Hybrid Mesh + Relay)"
            else "[LIVE] KONVOX '${config.convoyName}' active (100% Full Offline Mesh)"
        }

        _uiState.update {
            it.copy(
                isRideActive = true,
                activeConvoy = config,
                isMicMuted = false,
                peers = emptyList(),
                waypoints = emptyList(),
                activeSosAlert = null,
                latestStatusBanner = null,
                activeNavRoute = if (config.isCreator) it.activeNavRoute else null,
                navRouteError = null,
                recentEvents = listOf(startMsg)
            )
        }

        if (config.isCreator) {
            broadcastCaptainRouteIfNeeded()
        }
        startHeartbeatAndSweepLoop()
    }

    private fun startHeartbeatAndSweepLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch(Dispatchers.Default) {
            var tick = 0
            while (isActive) {
                delay(500L)
                tick++
                val peersSnapshot = meshRouter.sweepAndSnapshotPeers()
                val activeWps = hazardEngine.snapshotActive()
                _uiState.update { it.copy(peers = peersSnapshot, waypoints = activeWps) }

                if (tick % 3 == 0) {
                    sendImmediateHeartbeat()
                    val q = meshRouter.snapshotBandQuality()
                    meshTransport.evaluateSmartBandFailover(q)
                    val freq = meshTransport.currentGroupFrequencyMhz()
                    val bandLabel = if (freq > 0) "${freq}MHz" else "?"
                    val st = audioController.opusEngine.snapshotStats()
                    val ur = audioController.getAudioTrackUnderruns()
                    val encMs = String.format(java.util.Locale.US, "%.1f", st.lastEncodeUs / 1000.0)
                    val rlyTag = computeRelayStatusLabel()
                    val diag = "$rlyTag • $bandLabel • RTT ${q.avgRttMs}ms • Loss ${q.maxAudioLossPct}% • Enc ${encMs}ms • Q${st.maxQueueDepth} • FEC${st.totalFecRecovered} • PLC${st.totalPlcFrames} • Drp${st.totalLateDropped} • UR$ur"
                    _uiState.update { it.copy(voiceDiagSummary = diag, relayStatusLabel = rlyTag) }
                    val activePeers = peersSnapshot.count {
                        it.connectionState != PeerConnectionState.OUT_OF_RANGE_WAITING
                    }
                    val convoyName = _uiState.value.activeConvoy?.convoyName ?: "KONVOX"
                    updateNotification(convoyName, activePeers, audioController.isMicMuted)
                }
                if (tick % 8 == 0) {
                    _uiState.value.localGpsFix?.let { meshRouter.originateGpsFix(it) }
                }
                if (tick % 12 == 0) {
                    broadcastCaptainRouteIfNeeded()
                }
            }
        }
    }

    private fun broadcastCaptainRouteIfNeeded() {
        if (_uiState.value.activeConvoy?.isCreator != true) return
        val sync = activeCaptainRouteSync ?: return
        meshRouter.originateRouteSync(sync)
    }

    private fun sendImmediateHeartbeat() {
        val gearBadge = audioController.deviceRouter.activeGear.value.shortBadge
        val isCreator = _uiState.value.activeConvoy?.isCreator == true
        meshRouter.originateHeartbeat(
            displayName = prefs.riderName,
            bikeLabel = prefs.bikeLabel,
            batteryPercent = readBatteryPercent(),
            isMuted = audioController.isMicMuted,
            audioGear = gearBadge,
            isRoadCaptain = isCreator
        )
    }

    private fun startCollectors() {
        uiSyncJob?.cancel()
        uiSyncJob = serviceScope.launch {
            launch {
                audioController.localMicLevel.collect { level ->
                    _uiState.update { it.copy(localMicLevel = level) }
                }
            }
            launch {
                audioController.isTransmittingVoice.collect { tx ->
                    _uiState.update { it.copy(isTransmittingVoice = tx) }
                }
            }
            launch {
                audioController.deviceRouter.activeGear.collect { gear ->
                    _uiState.update { it.copy(activeAudioGear = gear) }
                }
            }
            launch {
                meshTransport.transportStatusText.collect { status ->
                    _uiState.update { it.copy(transportStatus = status) }
                }
            }
            launch {
                meshTransport.discoveredConvoys.collect { list ->
                    _uiState.update { it.copy(discoveredConvoys = list) }
                }
            }
            launch {
                wssRelay.isRelayConnected.collect { wssUp ->
                    updateRelayStateSnapshot()
                    if (wssUp) {
                        sendImmediateHeartbeat()
                        broadcastCaptainRouteIfNeeded()
                        _uiState.value.localGpsFix?.let { meshRouter.originateGpsFix(it) }
                    }
                }
            }
            launch {
                mqttRelay.isRelayConnected.collect { connected ->
                    updateRelayStateSnapshot()
                    if (connected && !wssRelay.isRelayConnected.value) {
                        sendImmediateHeartbeat()
                        broadcastCaptainRouteIfNeeded()
                        _uiState.value.localGpsFix?.let { meshRouter.originateGpsFix(it) }
                    }
                }
            }
            launch {
                crashMonitor.countdownUi.collect { cd ->
                    _uiState.update { it.copy(crashCountdown = cd) }
                }
            }
        }
    }

    private fun handleToggleMute() {
        val nextMuted = !audioController.isMicMuted
        audioController.isMicMuted = nextMuted
        audioController.playMuteToggleTone(nextMuted)
        _uiState.update { it.copy(isMicMuted = nextMuted) }
        sendImmediateHeartbeat()
        vibrateNotice()

        val activePeers = _uiState.value.peers.count {
            it.connectionState != PeerConnectionState.OUT_OF_RANGE_WAITING
        }
        updateNotification(
            convoyName = _uiState.value.activeConvoy?.convoyName ?: "KONVOX",
            connectedCount = activePeers,
            muted = nextMuted
        )
    }

    private fun isDuplicateTap(actionKey: String): Boolean {
        val now = System.currentTimeMillis()
        if (actionKey == lastOutgoingActionKey && (now - lastOutgoingActionMs) < 1_500L) {
            return true
        }
        lastOutgoingActionKey = actionKey
        lastOutgoingActionMs = now
        return false
    }

    private fun handleOutgoingQuickAlert(alertType: QuickAlertType) {
        if (isDuplicateTap("alert:${alertType.name}")) return
        val s = currentStrings()
        meshRouter.originateQuickAlert(alertType)
        val label = alertType.buttonLabel(s)
        val tone = if (alertType == QuickAlertType.HAZARD_AHEAD) NoticeTone.DANGER else NoticeTone.AMBER
        showActionNotice(
            ActionNoticeBanner(
                title = s.noticeSentTitle(label),
                iconKind = alertType.iconKind,
                tone = tone
            )
        )
        audioController.announceRiderCue(s.ttsOutgoingConfirm(label), risingTone = alertType != QuickAlertType.HAZARD_AHEAD)
        vibrateNotice()
        appendEventLog("[ALERT] $label")
    }

    private fun handleDropWaypoint(category: WaypointCategory) {
        dropWaypointInternal(category, speakConfirmation = true)
    }

    private fun dropWaypointInternal(category: WaypointCategory, speakConfirmation: Boolean) {
        val s = currentStrings()
        val fix = _uiState.value.localGpsFix
        if (fix == null) {
            appendEventLog("[GPS] ${s.mapWaitingGpsFix}")
            showActionNotice(
                ActionNoticeBanner(
                    title = s.mapWaitingGpsFix,
                    subtitle = s.noticeGpsPendingSub,
                    iconKind = category.iconKind,
                    tone = NoticeTone.AMBER
                )
            )
            if (speakConfirmation) {
                audioController.announceRiderCue(s.mapWaitingGpsFix, risingTone = false)
            }
            vibrateNotice()
            return
        }
        val wp = ConvoyWaypoint(
            waypointId = Random.nextInt(1, Int.MAX_VALUE),
            originNodeId = prefs.nodeId,
            senderName = prefs.riderName,
            category = category,
            latitude = fix.latitude,
            longitude = fix.longitude,
            headingDeg = fix.headingDeg,
            ttlMinutes = if (category == WaypointCategory.REGROUP_POINT) 180 else 45,
            createdAtEpochSec = System.currentTimeMillis() / 1000L,
            label = ""
        )
        val active = hazardEngine.addOrUpdateWaypoint(wp)
        _uiState.update { it.copy(waypoints = active) }
        meshRouter.originateWaypoint(wp)
        val label = category.label(s)
        if (speakConfirmation) {
            showActionNotice(
                ActionNoticeBanner(
                    title = s.noticePinAddedTitle(label),
                    iconKind = category.iconKind,
                    tone = if (category.isHazard) NoticeTone.AMBER else NoticeTone.LIVE
                )
            )
            audioController.announceRiderCue(s.ttsPinDropped(label), risingTone = !category.isHazard)
        }
        vibrateNotice()
        appendEventLog("[PIN] $label")
    }

    private fun handleOutgoingRiderStatus(status: RiderStatusType) {
        if (isDuplicateTap("status:${status.name}")) return
        val s = currentStrings()
        val fix = _uiState.value.localGpsFix
        meshRouter.originateRiderStatus(
            status = status,
            senderName = prefs.riderName,
            latitude = fix?.latitude,
            longitude = fix?.longitude
        )
        val label = status.buttonLabel(s)
        showActionNotice(
            ActionNoticeBanner(
                title = s.noticeSentTitle(label),
                iconKind = status.iconKind,
                tone = if (status == RiderStatusType.RIDE_TO_REGROUP) NoticeTone.LIVE else NoticeTone.INFO
            )
        )
        audioController.announceRiderCue(s.ttsOutgoingConfirm(label), risingTone = true)
        vibrateNotice()
        appendEventLog("[STATUS] $label")
    }

    private fun showActionNotice(notice: ActionNoticeBanner) {
        noticeClearJob?.cancel()
        _uiState.update { it.copy(latestActionNotice = notice) }
        noticeClearJob = serviceScope.launch {
            delay(4000L)
            _uiState.update { state ->
                if (state.latestActionNotice?.id == notice.id) state.copy(latestActionNotice = null) else state
            }
        }
    }

    private fun handleCancelCrashCountdown() {
        val wasSent = crashMonitor.cancelCountdown()
        if (wasSent) {
            val fix = _uiState.value.localGpsFix
            meshRouter.originateSosAlert(
                SosAlertEvent(
                    originNodeId = prefs.nodeId,
                    senderName = prefs.riderName,
                    state = SosStateType.CANCELLED_OK,
                    latitude = fix?.latitude ?: 0.0,
                    longitude = fix?.longitude ?: 0.0,
                    peakGForce = 0f,
                    preImpactSpeedKmh = 0,
                    batteryPercent = readBatteryPercent(),
                    timestampEpochSec = System.currentTimeMillis() / 1000L
                )
            )
        }
    }

    private fun applyLanguage(language: AppLanguage) {
        audioController.setLanguage(language)
        if (_uiState.value.isRideActive) {
            val activePeers = _uiState.value.peers.count {
                it.connectionState != PeerConnectionState.OUT_OF_RANGE_WAITING
            }
            updateNotification(
                convoyName = _uiState.value.activeConvoy?.convoyName ?: "KONVOX",
                connectedCount = activePeers,
                muted = audioController.isMicMuted
            )
        }
    }

    private fun applyVoiceAlertsEnabled(enabled: Boolean) {
        prefs.voiceAlertsEnabled = enabled
        audioController.voiceAlertsEnabled = enabled
    }

    private fun applyCrashDetectionEnabled(enabled: Boolean) {
        prefs.crashDetectionEnabled = enabled
        crashMonitor.isEnabled = enabled
    }

    private fun computeRelayStatusLabel(): String = when {
        !prefs.hybridRelayEnabled -> "RLY:OFF"
        wssRelay.isRelayConnected.value -> "RLY:STB"
        mqttRelay.isRelayConnected.value -> "RLY:MQTT"
        else -> "RLY:OFF"
    }

    private fun updateRelayStateSnapshot() {
        val tag = computeRelayStatusLabel()
        val anyUp = prefs.hybridRelayEnabled && (wssRelay.isRelayConnected.value || mqttRelay.isRelayConnected.value)
        _uiState.update {
            it.copy(
                isRelayConnected = anyUp,
                hybridRelayEnabled = prefs.hybridRelayEnabled,
                relayStatusLabel = tag
            )
        }
    }

    private fun applyHybridRelayEnabled(enabled: Boolean) {
        prefs.hybridRelayEnabled = enabled
        synchronized(voiceBundleLock) { pendingRelayVoiceFrames.clear() }
        val convoy = _uiState.value.activeConvoy
        if (_uiState.value.isRideActive && convoy != null) {
            if (enabled) {
                wssRelay.startRelay(convoy.convoyId, convoy.pinVerifier)
                mqttRelay.startRelay(convoy.convoyId, convoy.pinVerifier)
            } else {
                wssRelay.stopRelay()
                mqttRelay.stopRelay()
            }
        }
        updateRelayStateSnapshot()
        appendEventLog(if (enabled) "[MODE] Hybrid Data ON" else "[MODE] Full Offline Mesh")
    }

    private fun applyForceVoiceRelay4g(enabled: Boolean) {
        prefs.forceVoiceRelay4g = enabled
        meshRouter.allowRelayAudioWhileLocalAlive = enabled
        synchronized(voiceBundleLock) { pendingRelayVoiceFrames.clear() }
    }

    private fun appendEventLog(message: String) {
        _uiState.update { state ->
            val updated = (listOf(message) + state.recentEvents).take(8)
            state.copy(recentEvents = updated)
        }
    }

    private fun setupMediaButtonSession() {
        if (mediaSession != null) return
        try {
            mediaSession = MediaSessionCompat(this, "KonvoxHelmetButton").apply {
                setCallback(object : MediaSessionCompat.Callback() {
                    override fun onMediaButtonEvent(mediaButtonEvent: Intent?): Boolean {
                        if (!_uiState.value.twsButtonMuteEnabled) return false
                        val keyEvent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                        } else {
                            @Suppress("DEPRECATION")
                            mediaButtonEvent?.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
                        }
                        if (keyEvent?.action == KeyEvent.ACTION_DOWN) {
                            when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_HEADSETHOOK,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_PLAY,
                                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                    handleToggleMute()
                                    return true
                                }
                            }
                        }
                        return super.onMediaButtonEvent(mediaButtonEvent)
                    }
                })
                setPlaybackState(
                    PlaybackStateCompat.Builder()
                        .setActions(PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE)
                        .setState(PlaybackStateCompat.STATE_PLAYING, 0L, 1f)
                        .build()
                )
                isActive = true
            }
        } catch (_: Exception) {
        }
    }

    private fun requestCommunicationAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        } catch (_: Exception) {
        }
    }

    private fun abandonCommunicationAudioFocus() {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioFocusRequest?.let {
            try {
                am.abandonAudioFocusRequest(it)
            } catch (_: Exception) {
            }
        }
        audioFocusRequest = null
    }

    @Suppress("DEPRECATION")
    private fun acquirePowerAndWifiLocks() {
        try {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KONVOX::TouringMeshWakeLock").apply {
                    setReferenceCounted(false)
                    acquire(10 * 60 * 60 * 1000L)
                }
            }
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "KONVOX::LowLatencyMeshLock").apply {
                    setReferenceCounted(false)
                    acquire()
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun releasePowerAndWifiLocks() {
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {
        }
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {
        }
        wakeLock = null
        wifiLock = null
    }

    private fun promoteToForeground(convoyName: String, connectedCount: Int, muted: Boolean) {
        val notification = buildNotification(convoyName, connectedCount, muted)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val hasLoc = ContextCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    this, Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
            val fgsTypes = if (hasLoc) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            }
            startForeground(NOTIFICATION_ID, notification, fgsTypes)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(convoyName: String, connectedCount: Int, muted: Boolean) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(convoyName, connectedCount, muted))
    }

    private fun buildNotification(convoyName: String, connectedCount: Int, muted: Boolean): Notification {
        val s = currentStrings()
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val muteIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, MeshIntercomService::class.java).apply { action = ACTION_TOGGLE_MUTE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, MeshIntercomService::class.java).apply { action = ACTION_STOP_RIDE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val micStatus = if (muted) s.notifMicMuted else s.notifMicActive
        val peerStatus = if (connectedCount == 0) s.notifSearchingPeers else s.notifPeersConnected(connectedCount)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_speakerphone)
            .setContentTitle("KONVOX • $convoyName")
            .setContentText("$peerStatus • $micStatus")
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                if (muted) s.notifUnmuteAction else s.notifMuteAction,
                muteIntent
            )
            .addAction(
                0,
                s.notifStopAction,
                stopIntent
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "KONVOX Hybrid Touring Intercom",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps offline mesh intercom and convoy radar active while screen is locked"
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun readBatteryPercent(): Int {
        return try {
            val bm = getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(1, 100)
        } catch (_: Exception) {
            100
        }
    }

    private fun vibrateNotice() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
        }
    }

    private fun terminateRideAndStop() {
        heartbeatJob?.cancel()
        heartbeatJob = null
        crashMonitor.stop()
        locationEngine.stop()
        wssRelay.stopRelay()
        mqttRelay.stopRelay()
        synchronized(voiceBundleLock) { pendingRelayVoiceFrames.clear() }
        bleBridge.stopConvoyBridge()
        meshTransport.stopConvoyMesh()
        meshRouter.clearAll()
        hazardEngine.clear()
        audioController.stopFullDuplexSession()
        abandonCommunicationAudioFocus()
        releasePowerAndWifiLocks()
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {
        }
        mediaSession = null

        _uiState.update {
            it.copy(
                isRideActive = false,
                activeConvoy = null,
                peers = emptyList(),
                waypoints = emptyList(),
                activeSosAlert = null,
                latestStatusBanner = null,
                crashCountdown = CrashCountdownUiState(),
                isMicMuted = false,
                isRelayConnected = false,
                relayStatusLabel = "RLY:OFF",
                latestQuickAlert = null,
                latestActionNotice = null
            )
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        heartbeatJob?.cancel()
        uiSyncJob?.cancel()
        crashMonitor.destroy()
        locationEngine.stop()
        wssRelay.destroy()
        mqttRelay.destroy()
        bleBridge.destroy()
        meshTransport.destroy()
        audioController.destroy()
        abandonCommunicationAudioFocus()
        releasePowerAndWifiLocks()
        try {
            mediaSession?.release()
        } catch (_: Exception) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
