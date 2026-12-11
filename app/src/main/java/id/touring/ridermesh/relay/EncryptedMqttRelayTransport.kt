package id.touring.ridermesh.relay

import id.touring.ridermesh.mesh.MeshPacket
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
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Zero-hosting encrypted MQTT over TLS (port 8883) relay for non-voice telemetry/map/SOS packets.
 * Automatically fails over across public brokers and degrades silently in cellular blankspots.
 */
class EncryptedMqttRelayTransport(
    private val localNodeId: String,
    private val onRelayPacketReceived: (rawMeshBytes: ByteArray) -> Unit
) {
    companion object {
        private val PUBLIC_BROKERS = listOf(
            "broker.emqx.io",
            "broker.hivemq.com",
            "test.mosquitto.org"
        )
        private const val MQTT_TLS_PORT = 8883
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _isRelayConnected = MutableStateFlow(false)
    val isRelayConnected: StateFlow<Boolean> = _isRelayConnected.asStateFlow()

    @Volatile
    private var activeTopic: String = ""

    @Volatile
    private var activeKey: ByteArray? = null

    @Volatile
    private var socket: SSLSocket? = null

    @Volatile
    private var outputStream: OutputStream? = null

    private val writeLock = Any()
    private var workerJob: Job? = null
    private var pingJob: Job? = null
    private var running = false

    fun startRelay(convoyId: String, pinVerifier: String) {
        stopRelay()
        activeKey = RelayCryptoBox.deriveKey(convoyId, pinVerifier)
        activeTopic = RelayCryptoBox.deriveTopic(convoyId, pinVerifier)
        running = true

        workerJob = scope.launch {
            var brokerIdx = 0
            var backoffMs = 2_500L

            while (isActive && running) {
                val host = PUBLIC_BROKERS[brokerIdx % PUBLIC_BROKERS.size]
                val connectedCleanly = connectAndListen(host)
                closeSocket()
                _isRelayConnected.value = false

                if (!running || !isActive) break
                backoffMs = if (connectedCleanly) 2_500L else (backoffMs * 2L).coerceAtMost(20_000L)
                brokerIdx++
                delay(backoffMs)
            }
        }
    }

    fun sendPacketBytes(rawMeshBytes: ByteArray) {
        if (!_isRelayConnected.value) return
        val key = activeKey ?: return
        val topic = activeTopic
        if (topic.isBlank()) return
        if (rawMeshBytes.size >= MeshPacket.HEADER_BYTES && rawMeshBytes[2] == MeshPacket.TYPE_AUDIO_OPUS) {
            return // Voice stays 100% offline mesh!
        }

        val encrypted = RelayCryptoBox.encrypt(rawMeshBytes, key)
        val frame = MqttWireCodec.encodePublishQos0(topic, encrypted)
        scope.launch {
            writeFrame(frame)
        }
    }

    fun stopRelay() {
        running = false
        workerJob?.cancel()
        workerJob = null
        pingJob?.cancel()
        pingJob = null
        try {
            if (_isRelayConnected.value) {
                writeFrame(MqttWireCodec.encodeDisconnect())
            }
        } catch (_: Exception) {
        }
        closeSocket()
        _isRelayConnected.value = false
    }

    fun destroy() {
        stopRelay()
        scope.cancel()
    }

    private fun connectAndListen(host: String): Boolean {
        var didConnect = false
        try {
            val sslSock = (SSLSocketFactory.getDefault().createSocket() as SSLSocket).apply {
                connect(InetSocketAddress(host, MQTT_TLS_PORT), 6500)
                soTimeout = 55_000
                startHandshake()
            }
            socket = sslSock
            val out = sslSock.outputStream
            val input: InputStream = sslSock.inputStream
            outputStream = out

            val clientId = "kvx-${localNodeId}-${(System.currentTimeMillis() and 0xFFFF)}"
            writeFrame(MqttWireCodec.encodeConnect(clientId, keepAliveSec = 40))

            val key = activeKey ?: return false
            val topic = activeTopic

            val decoder = MqttWireCodec.StreamDecoder { frame ->
                when (frame.packetType) {
                    MqttWireCodec.PACKET_CONNACK -> {
                        if (frame.body.size >= 2 && frame.body[1].toInt() == 0) {
                            didConnect = true
                            _isRelayConnected.value = true
                            writeFrame(MqttWireCodec.encodeSubscribe(packetId = 1, topic = topic))
                            startKeepAliveLoop()
                        }
                    }

                    MqttWireCodec.PACKET_PUBLISH -> {
                        val pub = MqttWireCodec.parsePublishBody(frame.flags, frame.body) ?: return@StreamDecoder
                        if (pub.topic == topic) {
                            val plaintext = RelayCryptoBox.decrypt(pub.payload, key) ?: return@StreamDecoder
                            onRelayPacketReceived(plaintext)
                        }
                    }
                }
            }

            val buf = ByteArray(4096)
            while (running && !sslSock.isClosed) {
                val read = input.read(buf)
                if (read <= 0) break
                decoder.feed(buf.copyOfRange(0, read))
            }
        } catch (_: Exception) {
        } finally {
            pingJob?.cancel()
            pingJob = null
        }
        return didConnect
    }

    private fun startKeepAliveLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && running && _isRelayConnected.value) {
                delay(28_000L)
                if (!writeFrame(MqttWireCodec.encodePingReq())) {
                    closeSocket()
                    break
                }
            }
        }
    }

    private fun writeFrame(bytes: ByteArray): Boolean {
        return synchronized(writeLock) {
            try {
                val out = outputStream ?: return false
                out.write(bytes)
                out.flush()
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun closeSocket() {
        synchronized(writeLock) {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
            socket = null
            outputStream = null
        }
    }
}
