package id.touring.ridermesh.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class ActiveAudioGear(
    val shortBadge: String,
    val deviceName: String,
    val isBluetooth: Boolean,
    val isWired: Boolean,
    val isHeadsetConnected: Boolean
)

/**
 * Automatically detects and routes full-duplex voice audio to whatever device each rider wears:
 * TWS earbuds, Helmet Bluetooth Intercom, Wired Headset, or Phone Speaker/Mic fallback.
 */
class AudioDeviceRouter(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _activeGear = MutableStateFlow(inspectCurrentGear())
    val activeGear: StateFlow<ActiveAudioGear> = _activeGear.asStateFlow()

    private var isRoutingActive = false
    private var scoReceiverRegistered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            refreshRouting()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            refreshRouting()
        }
    }

    private val legacyScoReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED) {
                _activeGear.value = inspectCurrentGear()
            }
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(deviceCallback, mainHandler)
    }

    fun startCommunicationRouting() {
        isRoutingActive = true
        try {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        } catch (_: Exception) {
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            applyModernCommunicationDevice()
        } else {
            applyLegacyScoRouting()
        }
        _activeGear.value = inspectCurrentGear()
    }

    fun stopCommunicationRouting() {
        isRoutingActive = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                audioManager.clearCommunicationDevice()
            } catch (_: Exception) {
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                if (audioManager.isBluetoothScoOn) {
                    audioManager.isBluetoothScoOn = false
                    audioManager.stopBluetoothSco()
                }
            } catch (_: Exception) {
            }
            if (scoReceiverRegistered) {
                try {
                    context.unregisterReceiver(legacyScoReceiver)
                } catch (_: Exception) {
                }
                scoReceiverRegistered = false
            }
        }

        try {
            audioManager.mode = AudioManager.MODE_NORMAL
        } catch (_: Exception) {
        }
        _activeGear.value = inspectCurrentGear()
    }

    fun refreshRouting() {
        if (isRoutingActive) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                applyModernCommunicationDevice()
            } else {
                applyLegacyScoRouting()
            }
        }
        _activeGear.value = inspectCurrentGear()
    }

    fun destroy() {
        stopCommunicationRouting()
        try {
            audioManager.unregisterAudioDeviceCallback(deviceCallback)
        } catch (_: Exception) {
        }
    }

    private fun applyModernCommunicationDevice() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            val available = audioManager.availableCommunicationDevices
            val preferred = available.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET
            } ?: available.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            } ?: available.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            } ?: available.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            }

            if (preferred != null && audioManager.communicationDevice?.id != preferred.id) {
                audioManager.setCommunicationDevice(preferred)
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    @Suppress("DEPRECATION")
    private fun applyLegacyScoRouting() {
        try {
            if (!scoReceiverRegistered) {
                context.registerReceiver(
                    legacyScoReceiver,
                    IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
                )
                scoReceiverRegistered = true
            }
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val hasBt = outputs.any {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
            val hasWired = outputs.any {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }

            when {
                hasBt -> {
                    audioManager.isSpeakerphoneOn = false
                    audioManager.startBluetoothSco()
                    audioManager.isBluetoothScoOn = true
                }
                hasWired -> {
                    audioManager.isBluetoothScoOn = false
                    audioManager.isSpeakerphoneOn = false
                }
                else -> {
                    audioManager.isBluetoothScoOn = false
                    audioManager.isSpeakerphoneOn = true
                }
            }
        } catch (_: Exception) {
        }
    }

    fun inspectCurrentGear(): ActiveAudioGear {
        return try {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            val btDevice = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                    it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
            }
            val wiredDevice = outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
            }

            when {
                btDevice != null -> {
                    val productName = btDevice.productName?.toString()?.trim()
                        ?.takeIf { it.isNotBlank() && !it.equals(Build.MODEL, ignoreCase = true) }
                        ?: "Bluetooth Headset"
                    ActiveAudioGear(
                        shortBadge = "TWS/BT",
                        deviceName = productName,
                        isBluetooth = true,
                        isWired = false,
                        isHeadsetConnected = true
                    )
                }
                wiredDevice != null -> {
                    ActiveAudioGear(
                        shortBadge = "Wired",
                        deviceName = "Wired Headset",
                        isBluetooth = false,
                        isWired = true,
                        isHeadsetConnected = true
                    )
                }
                else -> {
                    ActiveAudioGear(
                        shortBadge = "Phone",
                        deviceName = "",
                        isBluetooth = false,
                        isWired = false,
                        isHeadsetConnected = false
                    )
                }
            }
        } catch (_: Exception) {
            ActiveAudioGear("Phone", "", false, false, false)
        }
    }
}
