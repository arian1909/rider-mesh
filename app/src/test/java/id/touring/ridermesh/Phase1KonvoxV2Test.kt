package id.touring.ridermesh

import id.touring.ridermesh.auth.SupabaseAuthClient
import id.touring.ridermesh.mesh.MeshPacket
import id.touring.ridermesh.mesh.MeshRouter
import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.RiderStatusType
import id.touring.ridermesh.model.SosAlertEvent
import id.touring.ridermesh.model.SosStateType
import id.touring.ridermesh.model.WaypointCategory
import id.touring.ridermesh.navigation.GeoMath
import id.touring.ridermesh.relay.MqttWireCodec
import id.touring.ridermesh.relay.RelayCryptoBox
import id.touring.ridermesh.relay.WsFrameCodec
import id.touring.ridermesh.safety.CrashDetectorStateMachine
import id.touring.ridermesh.safety.HazardProximityEngine
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1KonvoxV2Test {

    @Test
    fun qrPayloadSupportsKonvoxV2AndLegacyV1() {
        val cfg = ConvoyConfig(convoyId = "K8P2", convoyName = "Lembang", pinCode = "1234")
        val qr = cfg.toQrPayload()
        assertTrue(qr.startsWith("KONVOX|2|"))
        assertEquals(cfg, ConvoyConfig.fromQrPayload(qr))
        assertEquals(cfg, ConvoyConfig.fromQrPayload("RIDERMESH|1|K8P2|Lembang|1234"))
    }

    @Test
    fun pkceChallengeMatchesRfc7636TestVector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        val expected = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"
        assertEquals(expected, SupabaseAuthClient.computeS256Challenge(verifier))
    }

    @Test
    fun relayCryptoBoxEncryptDecryptAndTopicDerivation() {
        val key = RelayCryptoBox.deriveKey("k8p2", "deadbeef")
        val topic = RelayCryptoBox.deriveTopic("k8p2", "deadbeef")
        assertEquals(32, key.size)
        assertEquals("ridermesh/v2/fbfa703e2c46e41c78cffe68", topic)
        assertEquals(topic, RelayCryptoBox.deriveTopic("K8P2", "DEADBEEF"))

        val iv = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12)
        val plain = "KONVOX-V2-PARITY".toByteArray(Charsets.UTF_8)
        val enc = RelayCryptoBox.encrypt(plain, key, fixedIv12 = iv)
        assertEquals(RelayCryptoBox.ENVELOPE_VERSION, enc[0])
        val dec = RelayCryptoBox.decrypt(enc, key)
        assertArrayEquals(plain, dec)

        val wrongKey = RelayCryptoBox.deriveKey("k8p2", "00000000")
        assertNull(RelayCryptoBox.decrypt(enc, wrongKey))
    }

    @Test
    fun meshPacketV2ExtensionsRoundTrip() {
        val fix = LocalGpsFix(latitude = -6.8167, longitude = 107.6186, speedKmh = 64.5f, headingDeg = 135.2f, altitudeMeters = 1240, accuracyMeters = 4, timestampMs = 1000L)
        val gpsPkt = MeshPacket(MeshPacket.TYPE_GPS_TELEMETRY, "aaaa1111", 12, 1, 5, MeshPacket.encodeGpsPayload(fix))
        val gpsDec = MeshPacket.decodeGpsPayload(MeshPacket.decode(gpsPkt.encode())!!.payload, timestampMs = 1000L)!!
        assertEquals(fix.latitude, gpsDec.latitude, 0.0001)
        assertEquals(fix.longitude, gpsDec.longitude, 0.0001)
        assertEquals(64.5f, gpsDec.speedKmh, 0.2f)
        assertEquals(1240, gpsDec.altitudeMeters)

        val wp = ConvoyWaypoint(901, "aaaa1111", "Raka", WaypointCategory.SLIPPERY_GRAVEL, -6.82, 107.62, 90f, 45, 1700000000L, "")
        val wpEnc = MeshPacket.encodeWaypointPayload(wp)
        val wpDec = MeshPacket.decodeWaypointPayload(wpEnc, "aaaa1111")!!
        assertEquals(901, wpDec.waypointId)
        assertEquals(WaypointCategory.SLIPPERY_GRAVEL, wpDec.category)
        assertEquals("Raka", wpDec.senderName)

        val sos = SosAlertEvent("aaaa1111", "Budi", SosStateType.AUTO_CRASH, -6.825, 107.625, 4.9f, 58, 76, 1700000100L, "Gol.O 0812345")
        val sosDec = MeshPacket.decodeSosPayload(MeshPacket.encodeSosPayload(sos), "aaaa1111")!!
        assertEquals(SosStateType.AUTO_CRASH, sosDec.state)
        assertEquals("Budi", sosDec.senderName)
        assertEquals("Gol.O 0812345", sosDec.medicalTag)
        assertEquals(58, sosDec.preImpactSpeedKmh)

        val stBytes = MeshPacket.encodeRiderStatusPayload(RiderStatusType.FUEL_STOP, "Andi", -6.83, 107.63)
        val stDec = MeshPacket.decodeRiderStatusPayload(stBytes)!!
        assertEquals(RiderStatusType.FUEL_STOP, stDec.status)
        assertEquals("Andi", stDec.senderName)
        assertEquals(-6.83, stDec.latitude!!, 0.0001)
    }

    @Test
    fun mqttWireCodecStreamDecodesPublishedPayload() {
        val topic = "ridermesh/v2/abc123"
        val body = byteArrayOf(0xA2.toByte(), 0x01, 0x02, 0x03)
        val pubFrame = MqttWireCodec.encodePublishQos0(topic, body)
        val connectFrame = MqttWireCodec.encodeConnect("kvx-1", 40)
        assertEquals((MqttWireCodec.PACKET_CONNECT shl 4).toByte(), connectFrame[0])

        val decoded = mutableListOf<MqttWireCodec.PublishedMessage>()
        val decoder = MqttWireCodec.StreamDecoder { f ->
            if (f.packetType == MqttWireCodec.PACKET_PUBLISH) {
                MqttWireCodec.parsePublishBody(f.flags, f.body)?.let { decoded += it }
            }
        }
        decoder.feed(pubFrame.copyOfRange(0, 4))
        decoder.feed(pubFrame.copyOfRange(4, pubFrame.size))
        assertEquals(1, decoded.size)
        assertEquals(topic, decoded[0].topic)
        assertArrayEquals(body, decoded[0].payload)
    }

    @Test
    fun dualPathRouterKeepsVoiceOfflineAndBridgesTelemetryWithLastSeenFreeze() {
        val relaySent = mutableListOf<ByteArray>()
        val meshSent = mutableListOf<Pair<Set<String>, ByteArray>>()
        val receivedWaypoints = mutableListOf<ConvoyWaypoint>()

        val router = MeshRouter(
            rawLocalNodeId = "aaaa1111",
            sendToDirectEndpoints = { t, b -> meshSent += t to b },
            sendToInternetRelay = { b -> relaySent += b },
            onWaypointReceived = { receivedWaypoints += it }
        )

        router.onDirectEndpointConnected("ep_b", "bbbb2222", "Budi", nowMs = 1_000L)
        router.originateAudioFrame(1, byteArrayOf(9, 8, 7))
        assertEquals(1, meshSent.size)
        assertEquals(0, relaySent.size) // Audio strictly NEVER goes to internet relay!

        // Remote peer sends GPS via MQTT relay only
        val remoteGps = MeshPacket(
            MeshPacket.TYPE_GPS_TELEMETRY,
            "cccc3333",
            10,
            1,
            5,
            MeshPacket.encodeGpsPayload(LocalGpsFix(-6.81, 107.61, 45f, 180f, 900, 5, 2_000L))
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, remoteGps, nowMs = 2_000L)

        val snapRelay = router.sweepAndSnapshotPeers(nowMs = 5_000L)
        val cRelay = snapRelay.first { it.nodeId == "cccc3333" }
        assertEquals(PeerConnectionState.INTERNET_RELAY_ONLY, cRelay.connectionState)
        assertFalse(cRelay.isLastSeenPinFrozen)

        // After relay timeout expires without local link -> OUT_OF_RANGE_WAITING with frozen Last-Seen Pin!
        val snapFrozen = router.sweepAndSnapshotPeers(nowMs = 30_000L)
        val cFrozen = snapFrozen.first { it.nodeId == "cccc3333" }
        assertEquals(PeerConnectionState.OUT_OF_RANGE_WAITING, cFrozen.connectionState)
        assertTrue(cFrozen.isLastSeenPinFrozen)
        assertEquals(-6.81, cFrozen.latitude!!, 0.001)
    }

    @Test
    fun hazardProximityTriggersWithin85MetersDirectionalOnly() {
        val engine = HazardProximityEngine(localNodeId = "bbbb2222")
        // Hazard pinned heading North (0 deg)
        val wp = ConvoyWaypoint(11, "aaaa1111", "Raka", WaypointCategory.POTHOLE, -6.8100, 107.6100, 0f, 45, 1_000L)
        engine.addOrUpdateWaypoint(wp, nowEpochSec = 1_000L)

        // Approaching from ~45m south heading South (180 deg, opposite lane) -> ignored
        val oncomingFix = LocalGpsFix(-6.8104, 107.6100, speedKmh = 45f, headingDeg = 180f, timestampMs = 1_100_000L)
        var triggerCount = 0
        engine.evaluateFix(oncomingFix, nowEpochSec = 1_100L) { _, _ -> triggerCount++ }
        assertEquals(0, triggerCount)

        // Approaching from ~45m south heading North (5 deg, same direction) -> fires once!
        val sameDirFix = LocalGpsFix(-6.8104, 107.6100, speedKmh = 45f, headingDeg = 5f, timestampMs = 1_102_000L)
        engine.evaluateFix(sameDirFix, nowEpochSec = 1_102L) { _, dist ->
            assertTrue(dist <= 85.0)
            triggerCount++
        }
        assertEquals(1, triggerCount)
    }

    @Test
    fun crashDetectorRejectsParkingDropAndPotholeButTriggersOnTrueCrash() {
        val sm = CrashDetectorStateMachine()
        // 1. Stationary parking-lot phone drop (0 km/h) -> ignored
        sm.onSpeedSample(0f, 1_000L)
        sm.onImuSample(accelG = 5.5f, gyroRadS = 6.0f, nowMs = 1_200L)
        assertEquals(CrashDetectorStateMachine.Phase.MONITORING, sm.phase)

        // 2. Pothole while continuing to ride -> rejected after 5s because speed stays > 5 km/h
        sm.onSpeedSample(48f, 2_000L)
        sm.onImuSample(accelG = 4.4f, gyroRadS = 4.0f, nowMs = 2_200L)
        assertEquals(CrashDetectorStateMachine.Phase.VERIFYING_STILLNESS, sm.phase)
        sm.onSpeedSample(42f, 7_500L)
        assertNull(sm.tick(7_500L))
        assertEquals(CrashDetectorStateMachine.Phase.MONITORING, sm.phase)

        // 3. Real crash: 52 km/h -> impact + tumble -> speed 0 km/h for 5s -> 15s countdown -> AUTO_CRASH
        sm.onSpeedSample(52f, 10_000L)
        sm.onImuSample(accelG = 5.2f, gyroRadS = 5.0f, nowMs = 10_200L)
        sm.onSpeedSample(0f, 15_500L)
        sm.tick(15_500L)
        assertEquals(CrashDetectorStateMachine.Phase.COUNTDOWN, sm.phase)

        var triggered: SosStateType? = null
        for (sec in 1..15) {
            triggered = sm.tick(15_500L + sec * 1_000L)
        }
        assertEquals(SosStateType.AUTO_CRASH, triggered)
        assertTrue(GeoMath.haversineMeters(-6.8, 107.6, -6.8, 107.6) < 0.01)
    }

    @Test
    fun authErrorSanitizerRedactsSupabaseAndHostDetails() {
        val leakMsg = "Google OAuth provider is not enabled on this Supabase project stluftkjamodsbbipwzp.supabase.co"
        val cleaned = SupabaseAuthClient.sanitizeErrorMessage(leakMsg)
        assertFalse(cleaned.lowercase().contains("supabase"))
        assertFalse(cleaned.lowercase().contains(".co"))

        val callbackErr = SupabaseAuthClient.extractOAuthErrorFromCallback(
            "konvox://auth-callback?error=access_denied&error_description=Supabase+GoTrue+error"
        )!!
        assertFalse(callbackErr.lowercase().contains("supabase"))
        assertFalse(callbackErr.lowercase().contains("gotrue"))
    }

    @Test
    fun wsFrameCodecAndRoomHexConformToRfc6455() {
        // RFC 6455 Section 1.3 test vector
        assertEquals(
            "s3pPLMBiTxaQ9kYGzzhZRbK+xOo=",
            WsFrameCodec.computeAcceptKey("dGhlIHNhbXBsZSBub25jZQ==")
        )
        val roomHex = RelayCryptoBox.deriveRoomHex("K8P2", "deadbeef")
        assertEquals(24, roomHex.length)
        assertEquals("ridermesh/v2/$roomHex", RelayCryptoBox.deriveTopic("K8P2", "deadbeef"))

        // Encode masked client binary frame (126-byte extended payload) & decode via ServerFrameDecoder split into chunks
        val payload = ByteArray(200) { (it * 7).toByte() }
        val encoded = WsFrameCodec.encodeClientFrame(
            opcode = WsFrameCodec.OPCODE_BINARY,
            payload = payload,
            maskKey4 = byteArrayOf(0x11, 0x22, 0x33, 0x44)
        )
        val received = mutableListOf<Pair<Int, ByteArray>>()
        val decoder = WsFrameCodec.ServerFrameDecoder { op, bytes -> received += op to bytes }
        decoder.feed(encoded.copyOfRange(0, 5))
        decoder.feed(encoded.copyOfRange(5, encoded.size))
        assertEquals(1, received.size)
        assertEquals(WsFrameCodec.OPCODE_BINARY, received[0].first)
        assertTrue(payload.contentEquals(received[0].second))
    }
}
