package id.touring.ridermesh.relay

import java.io.ByteArrayOutputStream

/**
 * Minimal self-contained MQTT v3.1.1 binary packet encoder & stream decoder (QoS 0).
 */
object MqttWireCodec {
    const val PACKET_CONNECT = 1
    const val PACKET_CONNACK = 2
    const val PACKET_PUBLISH = 3
    const val PACKET_SUBSCRIBE = 8
    const val PACKET_SUBACK = 9
    const val PACKET_PINGREQ = 12
    const val PACKET_PINGRESP = 13
    const val PACKET_DISCONNECT = 14

    data class Frame(
        val packetType: Int,
        val flags: Int,
        val body: ByteArray
    )

    data class PublishedMessage(
        val topic: String,
        val payload: ByteArray
    )

    fun encodeConnect(clientId: String, keepAliveSec: Int = 45): ByteArray {
        val idBytes = clientId.toByteArray(Charsets.UTF_8)
        val vh = ByteArrayOutputStream()
        // Protocol Name "MQTT"
        vh.write(0); vh.write(4)
        vh.write("MQTT".toByteArray(Charsets.US_ASCII))
        vh.write(4) // Protocol Level 3.1.1
        vh.write(0x02) // Clean session
        vh.write((keepAliveSec ushr 8) and 0xFF)
        vh.write(keepAliveSec and 0xFF)
        // ClientId UTF-8
        vh.write((idBytes.size ushr 8) and 0xFF)
        vh.write(idBytes.size and 0xFF)
        vh.write(idBytes)

        return wrapPacket(PACKET_CONNECT shl 4, vh.toByteArray())
    }

    fun encodeSubscribe(packetId: Int, topic: String): ByteArray {
        val topicBytes = topic.toByteArray(Charsets.UTF_8)
        val body = ByteArrayOutputStream()
        body.write((packetId ushr 8) and 0xFF)
        body.write(packetId and 0xFF)
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(0) // QoS 0
        return wrapPacket((PACKET_SUBSCRIBE shl 4) or 0x02, body.toByteArray())
    }

    fun encodePublishQos0(topic: String, payload: ByteArray): ByteArray {
        val topicBytes = topic.toByteArray(Charsets.UTF_8)
        val body = ByteArrayOutputStream(2 + topicBytes.size + payload.size)
        body.write((topicBytes.size ushr 8) and 0xFF)
        body.write(topicBytes.size and 0xFF)
        body.write(topicBytes)
        body.write(payload)
        return wrapPacket(PACKET_PUBLISH shl 4, body.toByteArray())
    }

    fun encodePingReq(): ByteArray = byteArrayOf((PACKET_PINGREQ shl 4).toByte(), 0x00)

    fun encodeDisconnect(): ByteArray = byteArrayOf((PACKET_DISCONNECT shl 4).toByte(), 0x00)

    fun parsePublishBody(flags: Int, body: ByteArray): PublishedMessage? {
        if (body.size < 2) return null
        val topicLen = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
        var offset = 2 + topicLen
        if (offset > body.size) return null
        val topic = String(body, 2, topicLen, Charsets.UTF_8)
        val qos = (flags ushr 1) and 0x03
        if (qos > 0) {
            if (offset + 2 > body.size) return null
            offset += 2
        }
        val payload = body.copyOfRange(offset, body.size)
        return PublishedMessage(topic = topic, payload = payload)
    }

    private fun wrapPacket(headerByte: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(5 + body.size)
        out.write(headerByte and 0xFF)
        var rem = body.size
        do {
            var digit = rem % 128
            rem /= 128
            if (rem > 0) digit = digit or 0x80
            out.write(digit)
        } while (rem > 0)
        out.write(body)
        return out.toByteArray()
    }

    class StreamDecoder(private val onFrame: (Frame) -> Unit) {
        private var buffer = ByteArray(0)

        @Synchronized
        fun feed(chunk: ByteArray) {
            if (chunk.isEmpty()) return
            val merged = ByteArray(buffer.size + chunk.size)
            System.arraycopy(buffer, 0, merged, 0, buffer.size)
            System.arraycopy(chunk, 0, merged, buffer.size, chunk.size)
            buffer = merged

            var pos = 0
            while (pos + 2 <= buffer.size) {
                val first = buffer[pos].toInt() and 0xFF
                var multiplier = 1
                var remLen = 0
                var lenIdx = pos + 1
                var completeLen = true

                while (true) {
                    if (lenIdx >= buffer.size) {
                        completeLen = false
                        break
                    }
                    val enc = buffer[lenIdx].toInt() and 0xFF
                    remLen += (enc and 0x7F) * multiplier
                    lenIdx++
                    if ((enc and 0x80) == 0) break
                    multiplier *= 128
                    if (multiplier > 128 * 128 * 128) {
                        reset()
                        return
                    }
                }

                if (!completeLen) break
                val totalEnd = lenIdx + remLen
                if (totalEnd > buffer.size) break

                val body = buffer.copyOfRange(lenIdx, totalEnd)
                onFrame(Frame(packetType = (first ushr 4) and 0x0F, flags = first and 0x0F, body = body))
                pos = totalEnd
            }

            if (pos > 0) {
                buffer = buffer.copyOfRange(pos, buffer.size)
            }
        }

        @Synchronized
        fun reset() {
            buffer = ByteArray(0)
        }
    }
}
