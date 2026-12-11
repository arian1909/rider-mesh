package id.touring.ridermesh.mesh

/**
 * 4-byte stream framing for BLE L2CAP Connection-Oriented Channels (Android <-> iOS).
 *
 * Frame layout:
 * - [0]    : 0x52 ('R')
 * - [1]    : 0x4D ('M')
 * - [2..3] : uint16 big-endian packet length (14..1024)
 * - [4..]  : encoded [MeshPacket] bytes
 */
object L2capFrameCodec {
    const val FRAME_MAGIC_0: Byte = 0x52
    const val FRAME_MAGIC_1: Byte = 0x4D
    const val HEADER_BYTES = 4
    const val MAX_PACKET_BYTES = 1024

    fun encodeFrame(packetBytes: ByteArray): ByteArray {
        val len = packetBytes.size.coerceAtMost(MAX_PACKET_BYTES)
        val out = ByteArray(HEADER_BYTES + len)
        out[0] = FRAME_MAGIC_0
        out[1] = FRAME_MAGIC_1
        out[2] = ((len ushr 8) and 0xFF).toByte()
        out[3] = (len and 0xFF).toByte()
        System.arraycopy(packetBytes, 0, out, HEADER_BYTES, len)
        return out
    }

    class StreamDecoder(private val onFrame: (ByteArray) -> Unit) {
        private var buffer = ByteArray(2048)
        private var size = 0

        @Synchronized
        fun feed(chunk: ByteArray, length: Int = chunk.size) {
            if (length <= 0) return
            ensureCapacity(size + length)
            System.arraycopy(chunk, 0, buffer, size, length)
            size += length

            var offset = 0
            while (size - offset >= HEADER_BYTES) {
                if (buffer[offset] != FRAME_MAGIC_0 || buffer[offset + 1] != FRAME_MAGIC_1) {
                    offset++
                    continue
                }
                val pktLen = ((buffer[offset + 2].toInt() and 0xFF) shl 8) or
                    (buffer[offset + 3].toInt() and 0xFF)

                if (pktLen < MeshPacket.HEADER_BYTES || pktLen > MAX_PACKET_BYTES) {
                    // Corrupt magic alignment; skip 1 byte and resync
                    offset++
                    continue
                }

                val totalFrameBytes = HEADER_BYTES + pktLen
                if (size - offset < totalFrameBytes) {
                    break // Wait for remaining stream bytes
                }

                val framePayload = buffer.copyOfRange(offset + HEADER_BYTES, offset + totalFrameBytes)
                onFrame(framePayload)
                offset += totalFrameBytes
            }

            if (offset > 0) {
                val remaining = size - offset
                if (remaining > 0) {
                    System.arraycopy(buffer, offset, buffer, 0, remaining)
                }
                size = remaining
            }
        }

        @Synchronized
        fun reset() {
            size = 0
        }

        private fun ensureCapacity(needed: Int) {
            if (needed <= buffer.size) return
            var nextCap = buffer.size * 2
            while (nextCap < needed) nextCap *= 2
            buffer = buffer.copyOf(nextCap)
        }
    }
}
