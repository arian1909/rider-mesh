package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.SosAlertEvent
import id.touring.ridermesh.model.SosStateType
import id.touring.ridermesh.model.WaypointCategory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Compact 14-byte binary header for real-time cross-OS KONVOX hybrid packets.
 *
 * Byte layout:
 * - [0]      : Magic 0x52 ('R')
 * - [1]      : Protocol Version 0x01
 * - [2]      : Packet Type (0x01..0x0C)
 * - [3..10]  : Origin Node ID (8 ASCII hex chars)
 * - [11..12] : Sequence Number (uint16 big-endian, 0..65535)
 * - [13]     : [upper 4 bits = hopCount (1..15)] | [lower 4 bits = remainingTtl (0..15)]
 * - [14..N]  : Payload bytes (Big-Endian)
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
        const val DEFAULT_MAX_TTL = 5
        const val SOS_MAX_TTL = 8

        const val TYPE_AUDIO_OPUS: Byte = 0x01
        const val TYPE_HEARTBEAT: Byte = 0x02
        const val TYPE_PING: Byte = 0x03
        const val TYPE_PONG: Byte = 0x04
        const val TYPE_QUICK_ALERT: Byte = 0x05
        const val TYPE_BRIDGE_HELLO: Byte = 0x06

        // v2.0 Hybrid Extensions
        const val TYPE_GPS_TELEMETRY: Byte = 0x07
        const val TYPE_HAZARD_WAYPOINT: Byte = 0x08
        const val TYPE_SOS_CRASH_ALERT: Byte = 0x09
        const val TYPE_MUSIC_SYNC_CTRL: Byte = 0x0A
        const val TYPE_GPX_CHUNK: Byte = 0x0B
        const val TYPE_RIDER_STATUS: Byte = 0x0C
        const val TYPE_ROUTE_SYNC: Byte = 0x0D
        const val TYPE_AUDIO_BUNDLE: Byte = 0x0E

        const val ROUTE_ACTION_CLEAR: Int = 0
        const val ROUTE_ACTION_SET: Int = 1

        const val NO_COORD_E7: Int = Int.MIN_VALUE

        fun priorityRank(type: Byte): Int = when (type) {
            TYPE_SOS_CRASH_ALERT -> 0
            TYPE_AUDIO_OPUS, TYPE_AUDIO_BUNDLE -> 1
            TYPE_HAZARD_WAYPOINT, TYPE_QUICK_ALERT, TYPE_ROUTE_SYNC -> 2
            TYPE_RIDER_STATUS -> 3
            TYPE_MUSIC_SYNC_CTRL -> 4
            TYPE_GPS_TELEMETRY -> 5
            TYPE_HEARTBEAT, TYPE_PING, TYPE_PONG, TYPE_BRIDGE_HELLO -> 6
            else -> 7
        }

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
            audioGear: String,
            isRoadCaptain: Boolean = false
        ): ByteArray {
            val safeName = displayName.replace("|", " ").trim().take(24)
            val safeBike = bikeLabel.replace("|", " ").trim().take(18)
            val safeGear = audioGear.replace("|", " ").trim().take(14)
            val mutedFlag = if (isMuted) "1" else "0"
            val captainFlag = if (isRoadCaptain) "1" else "0"
            return "$safeName|$safeBike|${batteryPercent.coerceIn(0, 100)}|$mutedFlag|$safeGear|$captainFlag"
                .toByteArray(Charsets.UTF_8)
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
                    audioGear = parts[4].ifBlank { "Audio" },
                    isRoadCaptain = parts.getOrNull(5) == "1"
                )
            } catch (_: Exception) {
                null
            }
        }

        fun encodePingPayload(sentTimestampMs: Long, targetNodeId: String = ""): ByteArray {
            val normTarget = if (targetNodeId.isBlank()) "        " else normalizeNodeId(targetNodeId)
            val buf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
            buf.putLong(sentTimestampMs)
            buf.put(normTarget.toByteArray(Charsets.US_ASCII))
            return buf.array()
        }

        fun decodePingPayload(bytes: ByteArray): Pair<Long, String>? {
            if (bytes.size < 16) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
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

        fun encodeGpsPayload(fix: LocalGpsFix, statusFlags: Int = 0): ByteArray {
            val latE7 = (fix.latitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val lonE7 = (fix.longitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val speedDeci = (fix.speedKmh * 10f).roundToInt().coerceIn(0, 65535)
            val headingNorm = ((fix.headingDeg % 360f) + 360f) % 360f
            val headingDeci = (headingNorm * 10f).roundToInt().coerceIn(0, 3599)
            val alt = fix.altitudeMeters.coerceIn(-32768, 32767).toShort()
            val acc = fix.accuracyMeters.coerceIn(0, 255)

            val buf = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN)
            buf.putInt(latE7)
            buf.putInt(lonE7)
            buf.putShort(speedDeci.toShort())
            buf.putShort(headingDeci.toShort())
            buf.putShort(alt)
            buf.put((acc and 0xFF).toByte())
            buf.put((statusFlags and 0xFF).toByte())
            return buf.array()
        }

        fun decodeGpsPayload(bytes: ByteArray, timestampMs: Long = System.currentTimeMillis()): LocalGpsFix? {
            if (bytes.size < 16) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val lat = buf.int / 1e7
            val lon = buf.int / 1e7
            val speedKmh = (buf.short.toInt() and 0xFFFF) / 10f
            val headingDeg = (buf.short.toInt() and 0xFFFF) / 10f
            val alt = buf.short.toInt()
            val acc = buf.get().toInt() and 0xFF
            buf.get() // reserved statusFlags
            return LocalGpsFix(
                latitude = lat,
                longitude = lon,
                speedKmh = speedKmh,
                headingDeg = headingDeg,
                altitudeMeters = alt,
                accuracyMeters = acc,
                timestampMs = timestampMs
            )
        }

        fun encodeWaypointPayload(waypoint: ConvoyWaypoint): ByteArray {
            val safeSender = waypoint.senderName.replace("|", " ").trim().take(16).ifBlank { "Rider" }
            val safeLabel = waypoint.label.replace("|", " ").trim().take(18)
            val textBytes = "$safeSender|$safeLabel".toByteArray(Charsets.UTF_8)
            val latE7 = (waypoint.latitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val lonE7 = (waypoint.longitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val headingRaw = waypoint.headingDeg?.let {
                val norm = ((it % 360f) + 360f) % 360f
                (norm * 10f).roundToInt().coerceIn(0, 3599)
            } ?: 0xFFFF

            val buf = ByteBuffer.allocate(24 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
            buf.putInt(waypoint.waypointId)
            buf.put(waypoint.category.code)
            buf.put(waypoint.ttlMinutes.coerceIn(1, 255).toByte())
            buf.putInt(latE7)
            buf.putInt(lonE7)
            buf.putShort(headingRaw.toShort())
            buf.putLong(waypoint.createdAtEpochSec)
            buf.put(textBytes)
            return buf.array()
        }

        fun decodeWaypointPayload(bytes: ByteArray, originNodeId: String): ConvoyWaypoint? {
            if (bytes.size < 24) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val id = buf.int
            val cat = WaypointCategory.fromCode(buf.get()) ?: return null
            val ttlMin = buf.get().toInt() and 0xFF
            val lat = buf.int / 1e7
            val lon = buf.int / 1e7
            val headingRaw = buf.short.toInt() and 0xFFFF
            val heading = if (headingRaw == 0xFFFF) null else (headingRaw / 10f)
            val createdAt = buf.long
            val tail = String(bytes, 24, bytes.size - 24, Charsets.UTF_8)
            val parts = tail.split("|", limit = 2)
            val sender = parts.getOrNull(0)?.trim()?.ifBlank { "Rider" } ?: "Rider"
            val label = parts.getOrNull(1)?.trim() ?: ""

            return ConvoyWaypoint(
                waypointId = id,
                originNodeId = originNodeId,
                senderName = sender,
                category = cat,
                latitude = lat,
                longitude = lon,
                headingDeg = heading,
                ttlMinutes = ttlMin.coerceAtLeast(1),
                createdAtEpochSec = createdAt,
                label = label
            )
        }

        fun encodeSosPayload(event: SosAlertEvent): ByteArray {
            val safeSender = event.senderName.replace("|", " ").trim().take(18).ifBlank { "Rider" }
            val safeMed = event.medicalTag.replace("|", " ").trim().take(24)
            val text = if (safeMed.isBlank()) safeSender else "$safeSender|$safeMed"
            val textBytes = text.toByteArray(Charsets.UTF_8)
            val latE7 = (event.latitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val lonE7 = (event.longitude * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val peakGDeci = (event.peakGForce * 10f).roundToInt().coerceIn(0, 65535)
            val preSpeed = event.preImpactSpeedKmh.coerceIn(0, 65535)

            val buf = ByteBuffer.allocate(22 + textBytes.size).order(ByteOrder.BIG_ENDIAN)
            buf.put(event.state.code)
            buf.putInt(latE7)
            buf.putInt(lonE7)
            buf.putShort(peakGDeci.toShort())
            buf.putShort(preSpeed.toShort())
            buf.put(event.batteryPercent.coerceIn(0, 100).toByte())
            buf.putLong(event.timestampEpochSec)
            buf.put(textBytes)
            return buf.array()
        }

        fun decodeSosPayload(bytes: ByteArray, originNodeId: String): SosAlertEvent? {
            if (bytes.size < 22) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val state = SosStateType.fromCode(buf.get()) ?: return null
            val lat = buf.int / 1e7
            val lon = buf.int / 1e7
            val peakG = (buf.short.toInt() and 0xFFFF) / 10f
            val preSpeed = buf.short.toInt() and 0xFFFF
            val bat = buf.get().toInt() and 0xFF
            val ts = buf.long
            val tail = String(bytes, 22, bytes.size - 22, Charsets.UTF_8).split("|", limit = 2)
            val sender = tail.getOrNull(0)?.trim()?.ifBlank { "Rider" } ?: "Rider"
            val med = tail.getOrNull(1)?.trim() ?: ""

            return SosAlertEvent(
                originNodeId = originNodeId,
                senderName = sender,
                state = state,
                latitude = lat,
                longitude = lon,
                peakGForce = peakG,
                preImpactSpeedKmh = preSpeed,
                batteryPercent = bat,
                timestampEpochSec = ts,
                medicalTag = med
            )
        }

        fun encodeRiderStatusPayload(
            status: RiderStatusType,
            senderName: String,
            latitude: Double?,
            longitude: Double?,
            ttlMinutes: Int = 15
        ): ByteArray {
            val safeSender = senderName.replace("|", " ").trim().take(24).ifBlank { "Rider" }
            val senderBytes = safeSender.toByteArray(Charsets.UTF_8)
            val latE7 = latitude?.let { (it * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt() } ?: NO_COORD_E7
            val lonE7 = longitude?.let { (it * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt() } ?: NO_COORD_E7

            val buf = ByteBuffer.allocate(11 + senderBytes.size).order(ByteOrder.BIG_ENDIAN)
            buf.put(status.code)
            buf.putInt(latE7)
            buf.putInt(lonE7)
            buf.putShort(ttlMinutes.coerceIn(1, 65535).toShort())
            buf.put(senderBytes)
            return buf.array()
        }

        fun decodeRiderStatusPayload(bytes: ByteArray): DecodedRiderStatus? {
            if (bytes.size < 11) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val status = RiderStatusType.fromCode(buf.get()) ?: return null
            val latE7 = buf.int
            val lonE7 = buf.int
            val ttl = buf.short.toInt() and 0xFFFF
            val sender = String(bytes, 11, bytes.size - 11, Charsets.UTF_8).trim().ifBlank { "Rider" }
            val hasCoord = (latE7 != NO_COORD_E7 && lonE7 != NO_COORD_E7)
            return DecodedRiderStatus(
                status = status,
                senderName = sender,
                latitude = if (hasCoord) latE7 / 1e7 else null,
                longitude = if (hasCoord) lonE7 / 1e7 else null,
                ttlMinutes = ttl
            )
        }

        fun encodeRouteSyncPayload(sync: DecodedRouteSync): ByteArray {
            val safeName = sync.destName.replace("|", " ").trim().toByteArray(Charsets.UTF_8).let {
                if (it.size > 64) it.copyOf(64) else it
            }
            val safeUrl = sync.sourceUrl.trim().toByteArray(Charsets.UTF_8).let {
                if (it.size > 240) it.copyOf(240) else it
            }
            val wps = sync.waypoints.take(4)
            val totalLen = 14 + safeName.size + 1 + (wps.size * 8) + 2 + safeUrl.size
            val buf = ByteBuffer.allocate(totalLen).order(ByteOrder.BIG_ENDIAN)
            buf.put(sync.action.coerceIn(0, 1).toByte())
            buf.putInt((sync.routeRevision and 0xFFFFFFFFL).toInt())
            val dLat = (sync.destLat * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            val dLon = (sync.destLon * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt()
            buf.putInt(dLat)
            buf.putInt(dLon)
            buf.put(safeName.size.toByte())
            buf.put(safeName)
            buf.put(wps.size.toByte())
            for ((wLat, wLon) in wps) {
                buf.putInt((wLat * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt())
                buf.putInt((wLon * 1e7).roundToLong().coerceIn(Int.MIN_VALUE.toLong() + 1L, Int.MAX_VALUE.toLong()).toInt())
            }
            buf.putShort(safeUrl.size.toShort())
            buf.put(safeUrl)
            return buf.array()
        }

        fun decodeRouteSyncPayload(bytes: ByteArray): DecodedRouteSync? {
            if (bytes.size < 17) return null
            val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            val action = buf.get().toInt() and 0xFF
            val rev = buf.int.toLong() and 0xFFFFFFFFL
            val destLat = buf.int / 1e7
            val destLon = buf.int / 1e7
            val nameLen = buf.get().toInt() and 0xFF
            if (buf.remaining() < nameLen + 1) return null
            val nameBytes = ByteArray(nameLen)
            buf.get(nameBytes)
            val destName = String(nameBytes, Charsets.UTF_8).trim()
            val wpCount = (buf.get().toInt() and 0xFF).coerceAtMost(8)
            if (buf.remaining() < wpCount * 8 + 2) return null
            val waypoints = ArrayList<Pair<Double, Double>>(wpCount)
            repeat(wpCount) {
                val wLat = buf.int / 1e7
                val wLon = buf.int / 1e7
                waypoints.add(wLat to wLon)
            }
            val urlLen = buf.short.toInt() and 0xFFFF
            if (buf.remaining() < urlLen) return null
            val urlBytes = ByteArray(urlLen)
            buf.get(urlBytes)
            val sourceUrl = String(urlBytes, Charsets.UTF_8).trim()
            return DecodedRouteSync(
                action = action,
                routeRevision = rev,
                destLat = destLat,
                destLon = destLon,
                destName = destName,
                waypoints = waypoints,
                sourceUrl = sourceUrl
            )
        }

        fun encodeAudioBundlePayload(frames: List<ByteArray>): ByteArray {
            val clamped = frames.filter { it.isNotEmpty() && it.size <= 255 }.take(4)
            var size = 1
            for (f in clamped) size += 1 + f.size
            val out = ByteArray(size)
            out[0] = clamped.size.toByte()
            var offset = 1
            for (f in clamped) {
                out[offset++] = f.size.toByte()
                System.arraycopy(f, 0, out, offset, f.size)
                offset += f.size
            }
            return out
        }

        fun decodeAudioBundlePayload(bytes: ByteArray): List<ByteArray>? {
            if (bytes.isEmpty()) return null
            val count = bytes[0].toInt() and 0xFF
            if (count !in 1..4) return null
            val frames = ArrayList<ByteArray>(count)
            var offset = 1
            repeat(count) {
                if (offset >= bytes.size) return null
                val len = bytes[offset++].toInt() and 0xFF
                if (len == 0 || offset + len > bytes.size) return null
                frames.add(bytes.copyOfRange(offset, offset + len))
                offset += len
            }
            return frames
        }
    }

    data class DecodedRouteSync(
        val action: Int,
        val routeRevision: Long,
        val destLat: Double,
        val destLon: Double,
        val destName: String,
        val waypoints: List<Pair<Double, Double>> = emptyList(),
        val sourceUrl: String = ""
    )

    data class DecodedRiderStatus(
        val status: RiderStatusType,
        val senderName: String,
        val latitude: Double?,
        val longitude: Double?,
        val ttlMinutes: Int
    )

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
        val audioGear: String,
        val isRoadCaptain: Boolean = false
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
