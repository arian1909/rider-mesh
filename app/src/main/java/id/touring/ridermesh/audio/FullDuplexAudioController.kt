package id.touring.ridermesh.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.os.Process
import android.speech.tts.TextToSpeech
import id.touring.ridermesh.ui.i18n.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.sin

/**
 * Coordinates Full-Duplex Capture + Playout + Built-In Auto Wind/Noise Reduction + Earcon/TTS Cues.
 */
class FullDuplexAudioController(
    private val context: Context,
    initialLanguage: AppLanguage = AppLanguage.defaultFromDevice(),
    private val onEncodedVoiceFrame: (seqNum: Int, opusBytes: ByteArray) -> Unit
) {
    val deviceRouter = AudioDeviceRouter(context)
    val dspProcessor = MotorcycleDspProcessor()
    val opusEngine = OpusCodecEngine()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var captureJob: Job? = null
    private var playoutJob: Job? = null

    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var currentLanguage: AppLanguage = initialLanguage
    private val earconQueue = ConcurrentLinkedQueue<ShortArray>()

    @Volatile
    var isMicMuted: Boolean = false

    @Volatile
    var voiceAlertsEnabled: Boolean = true

    @Volatile
    private var pausedByPhoneCall: Boolean = false

    private var outgoingSeq: Int = 0

    private val _localMicLevel = MutableStateFlow(0f)
    val localMicLevel: StateFlow<Float> = _localMicLevel.asStateFlow()

    private val _isTransmittingVoice = MutableStateFlow(false)
    val isTransmittingVoice: StateFlow<Boolean> = _isTransmittingVoice.asStateFlow()

    init {
        initTextToSpeech()
    }

    private fun initTextToSpeech() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    applyTtsLocale(currentLanguage)
                }
            }
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    fun setLanguage(language: AppLanguage) {
        currentLanguage = language
        applyTtsLocale(language)
    }

    private fun applyTtsLocale(language: AppLanguage) {
        val engine = tts ?: return
        try {
            val targetLocale = if (language == AppLanguage.INDONESIAN) {
                Locale.forLanguageTag("id-ID")
            } else {
                Locale.US
            }
            val res = engine.setLanguage(targetLocale)
            ttsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            if (!ttsReady) {
                engine.setLanguage(Locale.US)
                ttsReady = true
            }
            engine.setSpeechRate(1.06f)
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    fun setPausedForCellularCall(paused: Boolean) {
        pausedByPhoneCall = paused
    }

    @SuppressLint("MissingPermission")
    fun startFullDuplexSession() {
        if (captureJob?.isActive == true) return

        deviceRouter.startCommunicationRouting()
        dspProcessor.reset()
        opusEngine.clear()

        captureJob = scope.launch(Dispatchers.IO) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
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
                return@launch
            }

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return@launch
            }

            attachHardwareEffects(record.audioSessionId)
            val pcmBuf = ShortArray(MotorcycleDspProcessor.FRAME_SAMPLES)

            try {
                record.startRecording()
                playRisingEarcon()
                while (isActive) {
                    val read = record.read(pcmBuf, 0, pcmBuf.size)
                    if (read == pcmBuf.size) {
                        if (isMicMuted || pausedByPhoneCall) {
                            _localMicLevel.value = 0f
                            _isTransmittingVoice.value = false
                            continue
                        }
                        val result = dspProcessor.processCaptureFrame(pcmBuf)
                        _localMicLevel.value = result.normalizedLevel
                        _isTransmittingVoice.value = result.voiceActive

                        for (frame in result.framesToTransmit) {
                            val seq = (outgoingSeq++) and 0xFFFF
                            val opusBytes = opusEngine.encodeFrame(frame)
                            onEncodedVoiceFrame(seq, opusBytes)
                        }
                    } else {
                        delay(5)
                    }
                }
            } finally {
                _localMicLevel.value = 0f
                _isTransmittingVoice.value = false
                releaseHardwareEffects()
                try {
                    record.stop()
                } catch (_: Exception) {
                }
                record.release()
            }
        }

        playoutJob = scope.launch(Dispatchers.IO) {
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val minOutBuf = AudioTrack.getMinBufferSize(
                OpusCodecEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(OpusCodecEngine.FRAME_SAMPLES * 4)

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(OpusCodecEngine.SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minOutBuf)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .build()
            } catch (_: Exception) {
                return@launch
            }

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return@launch
            }

            val mixBuf = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
            try {
                track.play()
                var nextTickNs = System.nanoTime()
                val frameDurationNs = 20_000_000L

                while (isActive) {
                    if (!pausedByPhoneCall) {
                        val hasPeerAudio = opusEngine.mixNextPlayoutFrame(mixBuf)
                        val earconFrame = earconQueue.poll()

                        if (earconFrame != null) {
                            for (i in 0 until OpusCodecEngine.FRAME_SAMPLES) {
                                val combined = mixBuf[i].toInt() + earconFrame[i].toInt()
                                mixBuf[i] = combined.coerceIn(-32768, 32767).toShort()
                            }
                            track.write(mixBuf, 0, mixBuf.size)
                        } else if (hasPeerAudio) {
                            track.write(mixBuf, 0, mixBuf.size)
                        } else {
                            mixBuf.fill(0)
                            track.write(mixBuf, 0, mixBuf.size)
                        }
                    }

                    nextTickNs += frameDurationNs
                    val sleepMs = (nextTickNs - System.nanoTime()) / 1_000_000L
                    if (sleepMs > 1L) {
                        delay(sleepMs)
                    } else if (sleepMs < -60L) {
                        nextTickNs = System.nanoTime()
                    }
                }
            } finally {
                try {
                    track.stop()
                } catch (_: Exception) {
                }
                track.release()
            }
        }
    }

    fun stopFullDuplexSession() {
        captureJob?.cancel()
        playoutJob?.cancel()
        captureJob = null
        playoutJob = null
        opusEngine.clear()
        earconQueue.clear()
        deviceRouter.stopCommunicationRouting()
    }

    fun onIncomingPeerAudio(peerNodeId: String, seqNum: Int, opusPayload: ByteArray) {
        opusEngine.pushIncomingFrame(peerNodeId, seqNum, opusPayload)
    }

    fun announceRiderCue(spokenText: String, risingTone: Boolean = true) {
        if (risingTone) playRisingEarcon() else playDescendingEarcon()
        if (!voiceAlertsEnabled || !ttsReady || pausedByPhoneCall) return
        val params = Bundle().apply {
            putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.85f)
        }
        tts?.speak(spokenText, TextToSpeech.QUEUE_ADD, params, "cue_${System.currentTimeMillis()}")
    }

    fun playMuteToggleTone(muted: Boolean) {
        if (muted) {
            enqueueToneSequence(intArrayOf(520, 360), durationMsEach = 70)
        } else {
            enqueueToneSequence(intArrayOf(400, 640), durationMsEach = 70)
        }
    }

    fun playRisingEarcon() {
        enqueueToneSequence(intArrayOf(523, 659, 784), durationMsEach = 55)
    }

    fun playDescendingEarcon() {
        enqueueToneSequence(intArrayOf(659, 440), durationMsEach = 80)
    }

    private fun enqueueToneSequence(freqsHz: IntArray, durationMsEach: Int) {
        val samplesPerTone = (OpusCodecEngine.SAMPLE_RATE * durationMsEach) / 1000
        val totalSamples = samplesPerTone * freqsHz.size
        val allSamples = ShortArray(totalSamples)
        var cursor = 0
        for (freq in freqsHz) {
            for (i in 0 until samplesPerTone) {
                val env = sin(PI * i / samplesPerTone).toFloat()
                val wave = sin(2.0 * PI * freq * i / OpusCodecEngine.SAMPLE_RATE).toFloat()
                allSamples[cursor++] = (wave * env * 5800f).toInt().toShort()
            }
        }
        var offset = 0
        while (offset < totalSamples) {
            val chunk = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
            val copyLen = minOf(OpusCodecEngine.FRAME_SAMPLES, totalSamples - offset)
            System.arraycopy(allSamples, offset, chunk, 0, copyLen)
            earconQueue.offer(chunk)
            offset += OpusCodecEngine.FRAME_SAMPLES
        }
    }

    private fun attachHardwareEffects(sessionId: Int) {
        try {
            if (AcousticEchoCanceler.isAvailable()) {
                aec = AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                ns = NoiseSuppressor.create(sessionId)?.apply { enabled = true }
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(sessionId)?.apply { enabled = true }
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseHardwareEffects() {
        try {
            aec?.release()
            ns?.release()
            agc?.release()
        } catch (_: Exception) {
        }
        aec = null
        ns = null
        agc = null
    }

    fun destroy() {
        stopFullDuplexSession()
        deviceRouter.destroy()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        scope.cancel()
    }
}
