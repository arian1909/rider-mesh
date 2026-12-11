package id.touring.ridermesh.mesh

import java.nio.ByteBuffer

/**
 * Compact 14-byte binary header for real-time multi-hop motorcycle mesh packets.
 *
 * Byte layout:
 * - [0]      : Magic 0x52 ('R')
 * - [1]      : Protocol Version 0x01
 * - [2]      : Packet Type (AUDIO=1, HEARTBEAT=2, PING=3, PONG=4, QUICK_ALERT=5)
 * - [3..10]  : Origin Node ID (8 ASCII chars, e.g. "7a3c91f0")
 * - [11..12] : Sequence Number (uint16 big-endian, 0..65535)
 * - [13]     : [upper 4 bits = hopCount (1..15)] | [lower 4 bits = remainingTtl (0..15)]
 * - [14..N]  : Payload bytes
 */
data class MeshPacket(
    val type: Byte,
    val originNodeId: String,
    val seqNum: Int,
    val hopCount: Int,
    val remainingTtl: Int,
    val payload: ByteArray
) {
    companion object {
        const val MAGIC: Byte = 0x52
        const val VERSION: Byte = 0x01
        const val HEADER_BYTES = 14
        const val NODE_ID_LEN = 8
        const val DEFAULT_MAX_TTL = 5 // Covers up to 6 bikes stretched in single-file chain

        const val TYPE_AUDIO_OPUS: Byte = 0x01
        const val TYPE_HEARTBEAT: Byte = 0x02
        const val TYPE_PING: Byte = 0x03
        const val TYPE_PONG: Byte = 0x04
        const val TYPE_QUICK_ALERT: Byte = 0x05
        const val TYPE_BRIDGE_HELLO: Byte = 0x06

        fun normalizeNodeId(raw: String): String {
            val cleaned = raw.lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
            return cleaned.padEnd(NODE_ID_LEN, '0').take(NODE_ID_LEN)
        }

        fun decode(rawBytes: ByteArray): MeshPacket? {
            if (rawBytes.size < HEADER_BYTES) return null
            if (rawBytes[0] != MAGIC || rawBytes[1] != VERSION) return null

            val type = rawBytes[2]
            val originId = String(rawBytes, 3, NODE_ID_LEN, Charsets.US_ASCII)
            val seq = ((rawBytes[11].toInt() and 0xFF) shl 8) or (rawBytes[12].toInt() and 0xFF)
            val hopTtl = rawBytes[13].toInt() and 0xFF
            val hopCount = (hopTtl ushr 4) and 0x0F
            val remainingTtl = hopTtl and 0x0F
            val payload = rawBytes.copyOfRange(HEADER_BYTES, rawBytes.size)

            return MeshPacket(
                type = type,
                originNodeId = originId,
                seqNum = seq,
                hopCount = hopCount.coerceAtLeast(1),
                remainingTtl = remainingTtl,
                payload = payload
            )
        }

        fun encodeHeartbeatPayload(
            displayName: String,
            bikeLabel: String,
            batteryPercent: Int,
            isMuted: Boolean,
            audioGear: String
        ): ByteArray {
            val safeName = displayName.replace("|", " ").trim().take(24)
            val safeBike = bikeLabel.replace("|", " ").trim().take(18)
            val safeGear = audioGear.replace("|", " ").trim().take(14)
            val mutedFlag = if (isMuted) "1" else "0"
            val text = "$safeName|$safeBike|${batteryPercent.coerceIn(0, 100)}|$mutedFlag|$safeGear"
            return text.toByteArray(Charsets.UTF_8)
        }

        fun decodeHeartbeatPayload(bytes: ByteArray): HeartbeatInfo? {
            return try {
                val parts = String(bytes, Charsets.UTF_8).split("|")
                if (parts.size < 5) return null
                HeartbeatInfo(
                    displayName = parts[0].ifBlank { "Rider" },
                    bikeLabel = parts[1],
                    batteryPercent = parts[2].toIntOrNull()?.coerceIn(0, 100) ?: 100,
                    isMuted = parts[3] == "1",
                    audioGear = parts[4].ifBlank { "Audio" }
                )
            } catch (_: Exception) {
                null
            }
        }

        fun encodePingPayload(sentTimestampMs: Long, targetNodeId: String = ""): ByteArray {
            val normTarget = if (targetNodeId.isBlank()) "        " else normalizeNodeId(targetNodeId)
            val buf = ByteBuffer.allocate(16)
            buf.putLong(sentTimestampMs)
            buf.put(normTarget.toByteArray(Charsets.US_ASCII))
            return buf.array()
        }

        fun decodePingPayload(bytes: ByteArray): Pair<Long, String>? {
            if (bytes.size < 16) return null
            val buf = ByteBuffer.wrap(bytes)
            val ts = buf.long
            val target = String(bytes, 8, 8, Charsets.US_ASCII).trim()
            return ts to target
        }

        fun encodeBridgeHelloPayload(
            convoyId: String,
            pinVerifier: String,
            requiresPin: Boolean,
            convoyName: String,
            riderName: String
        ): ByteArray {
            val safeConvoy = convoyName.replace("|", " ").trim().take(20).ifBlank { "Touring" }
            val safeRider = riderName.replace("|", " ").trim().take(18).ifBlank { "Rider" }
            val pinFlag = if (requiresPin) "1" else "0"
            return "${convoyId.uppercase()}|$pinVerifier|$pinFlag|$safeConvoy|$safeRider"
                .toByteArray(Charsets.UTF_8)
        }

        fun decodeBridgeHelloPayload(bytes: ByteArray): BridgeHelloInfo? {
            return try {
                val parts = String(bytes, Charsets.UTF_8).split("|")
                if (parts.size < 5) return null
                BridgeHelloInfo(
                    convoyId = parts[0].trim().uppercase(),
                    pinVerifier = parts[1].trim(),
                    requiresPin = parts[2] == "1",
                    convoyName = parts[3].ifBlank { "Touring" },
                    riderName = parts[4].ifBlank { "Rider" }
                )
            } catch (_: Exception) {
                null
            }
        }
    }

    data class BridgeHelloInfo(
        val convoyId: String,
        val pinVerifier: String,
        val requiresPin: Boolean,
        val convoyName: String,
        val riderName: String
    )

    data class HeartbeatInfo(
        val displayName: String,
        val bikeLabel: String,
        val batteryPercent: Int,
        val isMuted: Boolean,
        val audioGear: String
    )

    fun encode(): ByteArray {
        val normOrigin = normalizeNodeId(originNodeId)
        val out = ByteArray(HEADER_BYTES + payload.size)
        out[0] = MAGIC
        out[1] = VERSION
        out[2] = type
        val idBytes = normOrigin.toByteArray(Charsets.US_ASCII)
        System.arraycopy(idBytes, 0, out, 3, NODE_ID_LEN)
        out[11] = ((seqNum ushr 8) and 0xFF).toByte()
        out[12] = (seqNum and 0xFF).toByte()
        val clampedHop = hopCount.coerceIn(1, 15)
        val clampedTtl = remainingTtl.coerceIn(0, 15)
        out[13] = ((clampedHop shl 4) or clampedTtl).toByte()
        System.arraycopy(payload, 0, out, HEADER_BYTES, payload.size)
        return out
    }

    fun prepareRelayCopy(): MeshPacket? {
        if (remainingTtl <= 1) return null
        return copy(
            hopCount = (hopCount + 1).coerceAtMost(15),
            remainingTtl = remainingTtl - 1
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MeshPacket) return false
        return type == other.type &&
            originNodeId == other.originNodeId &&
            seqNum == other.seqNum &&
            hopCount == other.hopCount &&
            remainingTtl == other.remainingTtl &&
            payload.contentEquals(other.payload)
    }

    override fun hashCode(): Int {
        var result = type.toInt()
        result = 31 * result + originNodeId.hashCode()
        result = 31 * result + seqNum
        result = 31 * result + hopCount
        result = 31 * result + remainingTtl
        result = 31 * result + payload.contentHashCode()
        return result
    }
}
