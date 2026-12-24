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
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import kotlin.coroutines.resume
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
    val opusEngine = OpusCodecEngine(minStartBufferFrames = 3)

    private val txVoiceExecutor = Executors.newSingleThreadExecutor { r ->
        Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Exception) {
            }
            r.run()
        }, "konvox-voice-tx").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
        }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile
    private var sessionRunning = false
    private var captureThread: Thread? = null
    private var playoutThread: Thread? = null
    @Volatile
    private var lastTrackUnderrunCount: Int = 0

    private var aec: AcousticEchoCanceler? = null
    private var ns: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    private var tts: TextToSpeech? = null
    @Volatile
    private var ttsReady = false
    private var currentLanguage: AppLanguage = initialLanguage
    private val earconQueue = ConcurrentLinkedQueue<ShortArray>()
    private val pendingTtsCompletions = ConcurrentHashMap<String, (Boolean) -> Unit>()
    private val ttsSynthMutex = Mutex()
    @Volatile
    private var pendingCueOnInit: Pair<String, Boolean>? = null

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
                    tts?.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {}
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId != null) pendingTtsCompletions.remove(utteranceId)?.invoke(true)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId != null) pendingTtsCompletions.remove(utteranceId)?.invoke(false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (utteranceId != null) pendingTtsCompletions.remove(utteranceId)?.invoke(false)
                        }
                    })
                    applyTtsLocale(currentLanguage)
                    val deferred = pendingCueOnInit
                    pendingCueOnInit = null
                    if (deferred != null) {
                        announceRiderCue(deferred.first, risingTone = deferred.second, playEarcon = false)
                    }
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
            val targetPrefix = if (language == AppLanguage.INDONESIAN) setOf("id", "in") else setOf("en")
            val candidates = if (language == AppLanguage.INDONESIAN) {
                listOf(Locale.forLanguageTag("id-ID"), Locale("in", "ID"), Locale.US, Locale.ENGLISH)
            } else {
                listOf(Locale.US, Locale.ENGLISH, Locale.getDefault())
            }

            // Pick highest-quality OFFLINE voice matching the target language so blankspots never mute cues
            val bestOfflineVoice = try {
                engine.voices
                    ?.filter { v ->
                        val lang = v.locale?.language?.lowercase(Locale.US) ?: ""
                        lang in targetPrefix && !v.isNetworkConnectionRequired
                    }
                    ?.sortedWith(
                        compareByDescending<Voice> { it.quality }
                            .thenByDescending { v ->
                                val n = v.name.lowercase(Locale.US)
                                // Prefer warm neural local Google TTS voices when installed
                                ("idc" in n || "idd" in n || "ide" in n || "dfz" in n || "wavenet" in n || "neural" in n)
                            }
                    )
                    ?.firstOrNull()
            } catch (_: Exception) {
                null
            }

            var accepted = false
            if (bestOfflineVoice != null) {
                val res = engine.setVoice(bestOfflineVoice)
                accepted = (res == TextToSpeech.SUCCESS)
            }

            if (!accepted) {
                for (loc in candidates) {
                    val res = engine.setLanguage(loc)
                    if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                        accepted = true
                        break
                    }
                }
            }
            if (!accepted) {
                // Ensure TTS stays initialized even when device lacks offline id-ID data pack
                accepted = engine.setLanguage(Locale.US) >= TextToSpeech.LANG_AVAILABLE
            }
            ttsReady = accepted
            // Warm, natural cadence instead of fast robotic default
            engine.setSpeechRate(if (language == AppLanguage.INDONESIAN) 0.96f else 0.98f)
            engine.setPitch(0.97f)
        } catch (_: Exception) {
            ttsReady = false
        }
    }

    fun setPausedForCellularCall(paused: Boolean) {
        pausedByPhoneCall = paused
    }

    @SuppressLint("MissingPermission")
    fun startFullDuplexSession() {
        if (sessionRunning) return
        sessionRunning = true

        deviceRouter.startCommunicationRouting()
        dspProcessor.reset()
        opusEngine.clear()
        lastTrackUnderrunCount = 0

        captureThread = Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            val minBuf = AudioRecord.getMinBufferSize(
                MotorcycleDspProcessor.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(MotorcycleDspProcessor.FRAME_SAMPLES * 2 * 8)

            val record = try {
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                    MotorcycleDspProcessor.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuf
                )
            } catch (_: Exception) {
                return@Thread
            }

            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return@Thread
            }

            attachHardwareEffects(record.audioSessionId)
            val pcmBuf = ShortArray(MotorcycleDspProcessor.FRAME_SAMPLES)

            try {
                record.startRecording()
                playRisingEarcon()
                while (sessionRunning && !Thread.currentThread().isInterrupted) {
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
                            txVoiceExecutor.execute {
                                onEncodedVoiceFrame(seq, opusBytes)
                            }
                        }
                    } else {
                        try {
                            Thread.sleep(4L)
                        } catch (_: InterruptedException) {
                            break
                        }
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
        }, "konvox-audio-cap").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }

        playoutThread = Thread({
            try {
                Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            } catch (_: Exception) {
            }
            val minOutBuf = AudioTrack.getMinBufferSize(
                OpusCodecEngine.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(OpusCodecEngine.FRAME_SAMPLES * 2 * 8)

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
                    .build()
            } catch (_: Exception) {
                return@Thread
            }

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                return@Thread
            }

            val mixBuf = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
            try {
                track.play()

                while (sessionRunning && !Thread.currentThread().isInterrupted) {
                    if (!pausedByPhoneCall) {
                        val hasPeerAudio = opusEngine.mixNextPlayoutFrame(mixBuf)
                        val earconFrame = earconQueue.poll()

                        if (earconFrame != null) {
                            for (i in 0 until OpusCodecEngine.FRAME_SAMPLES) {
                                val duckedPeer = (mixBuf[i] * 0.35f).toInt()
                                val combined = duckedPeer + earconFrame[i].toInt()
                                mixBuf[i] = combined.coerceIn(-32768, 32767).toShort()
                            }
                            track.write(mixBuf, 0, mixBuf.size)
                        } else if (hasPeerAudio) {
                            track.write(mixBuf, 0, mixBuf.size)
                        } else {
                            mixBuf.fill(0)
                            track.write(mixBuf, 0, mixBuf.size)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                            lastTrackUnderrunCount = track.underrunCount
                        }
                    } else {
                        try {
                            Thread.sleep(20L)
                        } catch (_: InterruptedException) {
                            break
                        }
                    }
                }
            } finally {
                try {
                    track.stop()
                } catch (_: Exception) {
                }
                track.release()
            }
        }, "konvox-audio-play").apply {
            isDaemon = true
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun getAudioTrackUnderruns(): Int = lastTrackUnderrunCount

    fun stopFullDuplexSession() {
        sessionRunning = false
        captureThread?.interrupt()
        playoutThread?.interrupt()
        captureThread = null
        playoutThread = null
        opusEngine.clear()
        earconQueue.clear()
        deviceRouter.stopCommunicationRouting()
    }

    fun onIncomingPeerAudio(peerNodeId: String, seqNum: Int, opusPayload: ByteArray, fromRelay: Boolean = false) {
        opusEngine.pushIncomingFrame(peerNodeId, seqNum, opusPayload, fromRelay)
    }

    fun announceRiderCue(spokenText: String, risingTone: Boolean = true, playEarcon: Boolean = true) {
        if (playEarcon) {
            if (risingTone) playRisingEarcon() else playDescendingEarcon()
        }
        if (!voiceAlertsEnabled || pausedByPhoneCall || spokenText.isBlank()) return
        val engine = tts
        if (!ttsReady || engine == null) {
            pendingCueOnInit = spokenText to risingTone
            return
        }

        // Synthesize TTS sequentially into a temp WAV and mix directly into active AudioTrack earconQueue
        // so voice cues work identically across Bluetooth HFP/SCO/A2DP headsets in blankspots.
        scope.launch(Dispatchers.IO) {
            ttsSynthMutex.withLock {
                var samples = synthesizeTextToPcm16k(engine, spokenText)
                // If Indonesian offline pack failed/missing on device, retry with en-US offline voice so cues are never silent!
                if (samples.isEmpty() && currentLanguage == AppLanguage.INDONESIAN) {
                    try {
                        engine.setLanguage(Locale.US)
                        samples = synthesizeTextToPcm16k(engine, spokenText)
                        applyTtsLocale(currentLanguage)
                    } catch (_: Exception) {
                    }
                }
                if (samples.isNotEmpty()) {
                    enqueuePcmSamples(samples)
                    return@withLock
                }

                // Final fallback: speak on STREAM_VOICE_CALL (never STREAM_MUSIC, which HFP SCO mutes!)
                try {
                    val params = Bundle().apply {
                        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_VOICE_CALL)
                        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0.96f)
                    }
                    engine.speak(spokenText, TextToSpeech.QUEUE_ADD, params, "fb_${System.nanoTime()}")
                } catch (_: Exception) {
                }
            }
        }
    }

    private suspend fun synthesizeTextToPcm16k(engine: TextToSpeech, text: String): ShortArray {
        val uttId = "konvox_utt_${System.nanoTime()}"
        val wavFile = File(context.cacheDir, "$uttId.wav")
        return try {
            val synthOk = withTimeoutOrNull(4_500L) {
                suspendCancellableCoroutine<Boolean> { cont ->
                    pendingTtsCompletions[uttId] = { ok ->
                        if (cont.isActive) cont.resume(ok)
                    }
                    cont.invokeOnCancellation { pendingTtsCompletions.remove(uttId) }
                    val res = engine.synthesizeToFile(text, Bundle(), wavFile, uttId)
                    if (res != TextToSpeech.SUCCESS) {
                        pendingTtsCompletions.remove(uttId)
                        if (cont.isActive) cont.resume(false)
                    }
                }
            } ?: false

            if (synthOk && wavFile.exists() && wavFile.length() > 44L) {
                decodeWavTo16kMono(wavFile.readBytes())
            } else {
                ShortArray(0)
            }
        } catch (_: Exception) {
            ShortArray(0)
        } finally {
            try {
                wavFile.delete()
            } catch (_: Exception) {
            }
        }
    }

    private fun enqueuePcmSamples(samples: ShortArray) {
        var offset = 0
        while (offset < samples.size) {
            val chunk = ShortArray(OpusCodecEngine.FRAME_SAMPLES)
            val copyLen = minOf(OpusCodecEngine.FRAME_SAMPLES, samples.size - offset)
            System.arraycopy(samples, offset, chunk, 0, copyLen)
            earconQueue.offer(chunk)
            offset += OpusCodecEngine.FRAME_SAMPLES
        }
    }

    private fun decodeWavTo16kMono(wav: ByteArray): ShortArray {
        if (wav.size < 44) return ShortArray(0)
        if (wav[0] != 'R'.code.toByte() || wav[1] != 'I'.code.toByte() || wav[2] != 'F'.code.toByte() || wav[3] != 'F'.code.toByte()) {
            return ShortArray(0)
        }
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var sampleRate = OpusCodecEngine.SAMPLE_RATE
        var channels = 1
        var bitsPerSample = 16
        var dataOffset = -1
        var dataSize = 0

        var audioFmt = 1
        while (pos + 8 <= wav.size) {
            val id = String(wav, pos, 4, Charsets.US_ASCII)
            val chunkLen = buf.getInt(pos + 4).coerceAtLeast(0)
            val bodyStart = pos + 8
            if (id == "fmt " && bodyStart + 16 <= wav.size) {
                audioFmt = buf.getShort(bodyStart).toInt() and 0xFFFF
                if (audioFmt != 1 && audioFmt != 3) return ShortArray(0)
                channels = (buf.getShort(bodyStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                sampleRate = buf.getInt(bodyStart + 4).coerceAtLeast(8000)
                bitsPerSample = buf.getShort(bodyStart + 14).toInt() and 0xFFFF
            } else if (id == "data") {
                dataOffset = bodyStart
                dataSize = minOf(chunkLen, wav.size - bodyStart)
                break
            }
            val padded = if (chunkLen % 2 == 1) chunkLen + 1 else chunkLen
            pos = bodyStart + padded
        }

        if (dataOffset < 0 || dataSize <= 0) return ShortArray(0)
        val bytesPerSample = when {
            audioFmt == 1 && bitsPerSample == 16 -> 2
            audioFmt == 3 && bitsPerSample == 32 -> 4
            else -> return ShortArray(0)
        }
        val bytesPerFrame = channels * bytesPerSample
        val srcFrames = dataSize / bytesPerFrame
        if (srcFrames <= 0) return ShortArray(0)

        val mono = ShortArray(srcFrames)
        for (i in 0 until srcFrames) {
            var acc = 0.0
            val framePos = dataOffset + i * bytesPerFrame
            for (ch in 0 until channels) {
                acc += if (audioFmt == 3) {
                    (buf.getFloat(framePos + ch * 4).coerceIn(-1f, 1f) * 32767.0)
                } else {
                    buf.getShort(framePos + ch * 2).toDouble()
                }
            }
            mono[i] = (acc / channels).toInt().coerceIn(-32768, 32767).toShort()
        }

        if (sampleRate == OpusCodecEngine.SAMPLE_RATE) {
            return mono
        }

        val outFrames = ((srcFrames.toLong() * OpusCodecEngine.SAMPLE_RATE) / sampleRate).toInt().coerceAtLeast(1)
        val resampled = ShortArray(outFrames)
        val ratio = sampleRate.toDouble() / OpusCodecEngine.SAMPLE_RATE.toDouble()
        for (i in 0 until outFrames) {
            val srcIdx = i * ratio
            val i0 = srcIdx.toInt().coerceIn(0, srcFrames - 1)
            val i1 = (i0 + 1).coerceAtMost(srcFrames - 1)
            val frac = srcIdx - i0
            val interp = mono[i0] * (1.0 - frac) + mono[i1] * frac
            resampled[i] = (interp * 1.15).toInt().coerceIn(-32768, 32767).toShort()
        }
        return resampled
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
        txVoiceExecutor.shutdownNow()
        scope.cancel()
    }
}
