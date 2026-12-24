package id.touring.ridermesh.relay

import id.touring.ridermesh.mesh.MeshPacket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Pure RFC 6455 WebSocket wire codec (client masked frames + server frame decoder)
 * with zero Android framework dependency for JVM unit testing.
 */
object WsFrameCodec {
    const val OPCODE_BINARY = 0x2
    const val OPCODE_CLOSE = 0x8
    const val OPCODE_PING = 0x9
    const val OPCODE_PONG = 0xA
    const val MAX_FRAME_BYTES = 4096

    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private const val B64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val secureRandom = SecureRandom()

    fun base64Encode(data: ByteArray): String {
        val sb = StringBuilder(((data.size + 2) / 3) * 4)
        var i = 0
        while (i < data.size) {
            val b0 = data[i].toInt() and 0xFF
            val has1 = i + 1 < data.size
            val has2 = i + 2 < data.size
            val b1 = if (has1) data[i + 1].toInt() and 0xFF else 0
            val b2 = if (has2) data[i + 2].toInt() and 0xFF else 0

            val triple = (b0 shl 16) or (b1 shl 8) or b2
            sb.append(B64_CHARS[(triple ushr 18) and 0x3F])
            sb.append(B64_CHARS[(triple ushr 12) and 0x3F])
            sb.append(if (has1) B64_CHARS[(triple ushr 6) and 0x3F] else '=')
            sb.append(if (has2) B64_CHARS[triple and 0x3F] else '=')
            i += 3
        }
        return sb.toString()
    }

    fun generateClientKey(): String {
        val nonce = ByteArray(16)
        secureRandom.nextBytes(nonce)
        return base64Encode(nonce)
    }

    fun computeAcceptKey(clientKeyBase64: String): String {
        val sha1 = MessageDigest.getInstance("SHA-1")
            .digest((clientKeyBase64.trim() + WS_GUID).toByteArray(Charsets.ISO_8859_1))
        return base64Encode(sha1)
    }

    fun encodeClientFrame(
        opcode: Int,
        payload: ByteArray,
        maskKey4: ByteArray? = null
    ): ByteArray {
        val mask = maskKey4?.takeIf { it.size == 4 } ?: ByteArray(4).also { secureRandom.nextBytes(it) }
        val len = payload.size
        require(len <= 65_535) { "Frame payload too large: $len" }

        val headerLen = if (len <= 125) 2 else 4
        val out = ByteArray(headerLen + 4 + len)
        out[0] = (0x80 or (opcode and 0x0F)).toByte()
        var pos = 1
        if (len <= 125) {
            out[pos++] = (0x80 or len).toByte()
        } else {
            out[pos++] = (0x80 or 126).toByte()
            out[pos++] = ((len ushr 8) and 0xFF).toByte()
            out[pos++] = (len and 0xFF).toByte()
        }
        System.arraycopy(mask, 0, out, pos, 4)
        pos += 4
        for (i in 0 until len) {
            out[pos + i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
        }
        return out
    }

    data class DecodedFrame(val opcode: Int, val payload: ByteArray)

    class ServerFrameDecoder(
        private val onFrame: (opcode: Int, payload: ByteArray) -> Unit
    ) {
        private var buf = ByteArray(0)

        fun feed(chunk: ByteArray, length: Int = chunk.size) {
            if (length <= 0) return
            val merged = ByteArray(buf.size + length)
            System.arraycopy(buf, 0, merged, 0, buf.size)
            System.arraycopy(chunk, 0, merged, buf.size, length)
            buf = merged
            drain()
        }

        private fun drain() {
            var offset = 0
            while (buf.size - offset >= 2) {
                val b0 = buf[offset].toInt() and 0xFF
                val b1 = buf[offset + 1].toInt() and 0xFF
                val opcode = b0 and 0x0F
                val masked = (b1 and 0x80) != 0
                var len = (b1 and 0x7F).toLong()
                var headerSize = 2

                if (len == 126L) {
                    if (buf.size - offset < 4) break
                    len = (((buf[offset + 2].toInt() and 0xFF) shl 8) or
                        (buf[offset + 3].toInt() and 0xFF)).toLong()
                    headerSize = 4
                } else if (len == 127L) {
                    if (buf.size - offset < 10) break
                    var v = 0L
                    for (i in 0 until 8) {
                        v = (v shl 8) or (buf[offset + 2 + i].toInt() and 0xFF).toLong()
                    }
                    len = v
                    headerSize = 10
                }

                if (len < 0L || len > MAX_FRAME_BYTES.toLong()) {
                    buf = ByteArray(0)
                    return
                }

                val maskLen = if (masked) 4 else 0
                val totalFrameSize = headerSize + maskLen + len.toInt()
                if (buf.size - offset < totalFrameSize) break

                val payloadStart = offset + headerSize + maskLen
                val payload = ByteArray(len.toInt())
                if (masked) {
                    val maskOffset = offset + headerSize
                    for (i in payload.indices) {
                        payload[i] = (buf[payloadStart + i].toInt() xor buf[maskOffset + (i and 3)].toInt()).toByte()
                    }
                } else if (payload.isNotEmpty()) {
                    System.arraycopy(buf, payloadStart, payload, 0, payload.size)
                }

                offset += totalFrameSize
                onFrame(opcode, payload)
            }

            if (offset > 0) {
                buf = if (offset >= buf.size) ByteArray(0) else buf.copyOfRange(offset, buf.size)
            }
        }
    }
}

/**
 * Primary KONVOX E2E-encrypted WebSocket-over-TLS relay transport (`wss://konvox.yankers.my.id/ws/<roomHex>`).
 * Relays non-voice telemetry/routes/SOS and, when triggered by MeshRouter, bundled Opus audio (`0x0E`).
 * Drops queued stale audio bundles older than 180 ms to prevent latency buildup.
 */
class KonvoxWssRelayTransport(
    private val relayHost: String = DEFAULT_RELAY_HOST,
    private val relayPort: Int = DEFAULT_RELAY_PORT,
    private val onRelayPacketReceived: (rawMeshBytes: ByteArray) -> Unit
) {
    companion object {
        const val DEFAULT_RELAY_HOST = "konvox.yankers.my.id"
        const val DEFAULT_RELAY_PORT = 443
        private const val MAX_TX_QUEUE = 64
        private const val AUDIO_BUNDLE_MAX_AGE_MS = 350L
        private const val KEEPALIVE_PING_MS = 25_000L
    }

    private data class QueuedFrame(
        val bytes: ByteArray,
        val isAudioBundle: Boolean,
        val enqueuedAtMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _isRelayConnected = MutableStateFlow(false)
    val isRelayConnected: StateFlow<Boolean> = _isRelayConnected.asStateFlow()

    @Volatile
    private var activeRoomHex: String = ""

    @Volatile
    private var activeKey: ByteArray? = null

    @Volatile
    private var socket: SSLSocket? = null

    @Volatile
    private var outputStream: OutputStream? = null

    @Volatile
    private var running = false

    private val writeLock = Any()
    private val txLock = Any()
    private val txQueue = ArrayDeque<QueuedFrame>()
    private val txSignal = Channel<Unit>(Channel.CONFLATED)

    private var workerJob: Job? = null
    private var pingJob: Job? = null
    private var writerJob: Job? = null

    fun startRelay(convoyId: String, pinVerifier: String) {
        stopRelay()
        activeKey = RelayCryptoBox.deriveKey(convoyId, pinVerifier)
        activeRoomHex = RelayCryptoBox.deriveRoomHex(convoyId, pinVerifier)
        running = true

        workerJob = scope.launch {
            var backoffMs = 2_000L
            while (isActive && running) {
                val connectedCleanly = connectAndListen(activeRoomHex)
                closeSocket()
                _isRelayConnected.value = false
                if (!running || !isActive) break
                backoffMs = if (connectedCleanly) 2_000L else (backoffMs * 2L).coerceAtMost(20_000L)
                delay(backoffMs)
            }
        }
    }

    fun sendPacketBytes(rawMeshBytes: ByteArray): Boolean {
        if (!_isRelayConnected.value || !running) return false
        val key = activeKey ?: return false
        if (rawMeshBytes.size >= MeshPacket.HEADER_BYTES && rawMeshBytes[2] == MeshPacket.TYPE_AUDIO_OPUS) {
            return false // Raw 20ms mesh audio never goes to internet relay; only 0x0E bundles do!
        }

        val isAudioBundle = rawMeshBytes.size >= MeshPacket.HEADER_BYTES &&
            rawMeshBytes[2] == MeshPacket.TYPE_AUDIO_BUNDLE
        val encrypted = RelayCryptoBox.encrypt(rawMeshBytes, key)
        if (encrypted.size > 2048) return false

        val nowMs = System.currentTimeMillis()
        synchronized(txLock) {
            if (txQueue.size >= MAX_TX_QUEUE) {
                val dropIdx = txQueue.indexOfFirst { it.isAudioBundle }
                if (dropIdx >= 0) {
                    txQueue.removeAt(dropIdx)
                } else if (isAudioBundle) {
                    return false
                } else {
                    txQueue.removeFirstOrNull()
                }
            }
            txQueue.addLast(QueuedFrame(encrypted, isAudioBundle, nowMs))
        }
        txSignal.trySend(Unit)
        return true
    }

    fun stopRelay() {
        running = false
        txSignal.trySend(Unit)
        workerJob?.cancel()
        workerJob = null
        pingJob?.cancel()
        pingJob = null
        writerJob?.cancel()
        writerJob = null
        synchronized(txLock) {
            txQueue.clear()
        }
        try {
            if (_isRelayConnected.value) {
                writeRawFrame(WsFrameCodec.encodeClientFrame(WsFrameCodec.OPCODE_CLOSE, ByteArray(0)))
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

    private fun connectAndListen(roomHex: String): Boolean {
        if (roomHex.length != 24) return false
        var didConnect = false
        try {
            val sslSock = (SSLSocketFactory.getDefault().createSocket() as SSLSocket).apply {
                connect(InetSocketAddress(relayHost, relayPort), 6_000)
                tcpNoDelay = true
                soTimeout = 75_000
                startHandshake()
            }
            socket = sslSock
            val out = sslSock.outputStream
            val input = sslSock.inputStream
            outputStream = out

            val clientKey = WsFrameCodec.generateClientKey()
            val expectedAccept = WsFrameCodec.computeAcceptKey(clientKey)
            val req = buildString {
                append("GET /ws/").append(roomHex).append(" HTTP/1.1\r\n")
                append("Host: ").append(relayHost).append("\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Key: ").append(clientKey).append("\r\n")
                append("Sec-WebSocket-Version: 13\r\n")
                append("\r\n")
            }
            synchronized(writeLock) {
                out.write(req.toByteArray(Charsets.ISO_8859_1))
                out.flush()
            }

            val headerBytes = readHttpHeaders(input) ?: return false
            val headerText = headerBytes.toString(Charsets.ISO_8859_1)
            val lines = headerText.split("\r\n")
            val statusLine = lines.firstOrNull().orEmpty()
            if (!statusLine.startsWith("HTTP/1.1 101")) return false

            val acceptHeader = lines
                .firstOrNull { it.startsWith("sec-websocket-accept:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
            if (acceptHeader != expectedAccept) return false

            didConnect = true
            _isRelayConnected.value = true
            startWriterLoop()
            startKeepAliveLoop()

            val key = activeKey ?: return true
            val decoder = WsFrameCodec.ServerFrameDecoder { opcode, payload ->
                when (opcode) {
                    WsFrameCodec.OPCODE_BINARY -> {
                        val plain = RelayCryptoBox.decrypt(payload, key) ?: return@ServerFrameDecoder
                        onRelayPacketReceived(plain)
                    }
                    WsFrameCodec.OPCODE_PING -> {
                        writeRawFrame(WsFrameCodec.encodeClientFrame(WsFrameCodec.OPCODE_PONG, payload))
                    }
                    WsFrameCodec.OPCODE_CLOSE -> {
                        closeSocket()
                    }
                }
            }

            val buf = ByteArray(4096)
            while (running && !sslSock.isClosed) {
                val read = input.read(buf)
                if (read <= 0) break
                decoder.feed(buf, read)
            }
        } catch (_: Exception) {
        } finally {
            pingJob?.cancel()
            pingJob = null
            writerJob?.cancel()
            writerJob = null
        }
        return didConnect
    }

    private fun readHttpHeaders(input: InputStream): ByteArray? {
        val baos = ByteArrayOutputStream(512)
        var state = 0
        while (baos.size() < 4096) {
            val b = input.read()
            if (b < 0) return null
            baos.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else if (b == '\r'.code) 1 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) return baos.toByteArray() else if (b == '\r'.code) 1 else 0
                else -> 0
            }
        }
        return null
    }

    private fun startWriterLoop() {
        writerJob?.cancel()
        writerJob = scope.launch {
            while (isActive && running && _isRelayConnected.value) {
                val item = synchronized(txLock) {
                    if (txQueue.isEmpty()) null else txQueue.removeFirst()
                }
                if (item == null) {
                    txSignal.receive()
                    continue
                }
                if (item.isAudioBundle && (System.currentTimeMillis() - item.enqueuedAtMs) > AUDIO_BUNDLE_MAX_AGE_MS) {
                    continue // Drop stale audio bundle instead of accumulating lag
                }
                val wsFrame = WsFrameCodec.encodeClientFrame(WsFrameCodec.OPCODE_BINARY, item.bytes)
                if (!writeRawFrame(wsFrame)) {
                    closeSocket()
                    break
                }
            }
        }
    }

    private fun startKeepAliveLoop() {
        pingJob?.cancel()
        pingJob = scope.launch {
            while (isActive && running && _isRelayConnected.value) {
                delay(KEEPALIVE_PING_MS)
                if (!writeRawFrame(WsFrameCodec.encodeClientFrame(WsFrameCodec.OPCODE_PING, ByteArray(0)))) {
                    closeSocket()
                    break
                }
            }
        }
    }

    private fun writeRawFrame(bytes: ByteArray): Boolean {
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
