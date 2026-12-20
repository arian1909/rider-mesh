package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.ConvoyConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiDirectMeshTransportTest {

    @Test
    fun deriveNetworkNameMatchesAospDirectPatternAndStaysDeterministic() {
        val name1 = WifiDirectMeshTransport.deriveNetworkName("jhu6")
        val name2 = WifiDirectMeshTransport.deriveNetworkName(" JHU6 ")
        assertEquals(name1, name2)
        assertTrue("Expected DIRECT-KV- prefix, got $name1", Regex("^DIRECT-[A-Za-z0-9]{2}-.*").matches(name1))
        assertTrue("SSID length must stay <= 32, got ${name1.length}", name1.length <= 32)
    }

    @Test
    fun derivePassphraseSatisfiesWpa2LengthAndDiffersAcrossPins() {
        val p1 = WifiDirectMeshTransport.derivePassphrase("JHU6", "1234")
        val p2 = WifiDirectMeshTransport.derivePassphrase("jhu6", "1234")
        val p3 = WifiDirectMeshTransport.derivePassphrase("JHU6", "9999")
        assertEquals(p1, p2)
        assertNotEquals(p1, p3)
        assertTrue(p1.length in 8..63)
    }

    @Test
    fun controlFrameRoundTripsAndDoesNotCollideWithMeshPacketMagic() {
        val verifier = ConvoyConfig.computePinVerifier("JHU6", "1234")
        val frame = WifiDirectMeshTransport.encodeControlFrame(
            kind = WifiDirectMeshTransport.CTRL_HELLO_ACK,
            convoyId = "JHU6",
            pinVerifier = verifier,
            nodeId = "ab12cd34",
            riderName = "Arian|NMAX",
            frequencyMhz = 5180
        )
        assertTrue(WifiDirectMeshTransport.isControlFrame(frame))
        val decoded = WifiDirectMeshTransport.decodeControlFrame(frame)
        assertNotNull(decoded)
        assertEquals(WifiDirectMeshTransport.CTRL_HELLO_ACK, decoded!!.kind)
        assertEquals("JHU6", decoded.convoyId)
        assertEquals(verifier, decoded.pinVerifier)
        assertEquals("ab12cd34", decoded.nodeId)
        assertEquals("Arian NMAX", decoded.riderName)
        assertEquals(5180, decoded.frequencyMhz)

        val audioPkt = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_OPUS,
            originNodeId = "AB12CD34",
            seqNum = 42,
            hopCount = 1,
            remainingTtl = 5,
            payload = byteArrayOf(1, 2, 3, 4)
        ).encode()
        assertFalse(WifiDirectMeshTransport.isControlFrame(audioPkt))

        val cfg = ConvoyConfig(convoyId = "JHU6", convoyName = "Sunday Ride", pinCode = "1234", isCreator = true)
        val wifiQr = WifiDirectMeshTransport.wifiJoinQrPayload(cfg)
        assertTrue(wifiQr.startsWith("WIFI:T:WPA;S:DIRECT-KV-"))
        assertTrue(wifiQr.endsWith(";;"))
    }

    @Test
    fun adaptiveBandFailoverEnforcesMajorityVoteSustainCooldownAndAsymmetricRule() {
        // 1 of 3 peers degraded (minority) -> NEVER switch whole convoy
        val minorityBad = MeshRouter.BandQualityMetrics(totalPeers = 3, degradedPeers = 1, avgRttMs = 45, maxAudioLossPct = 20)
        assertEquals(
            null,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_5_GHZ,
                metrics = minorityBad,
                nowMs = 300_000L,
                lastSwitchMs = 0L,
                sustainedDegradedSinceMs = 200_000L
            )
        )

        // Majority bad (2 of 3), but only for 8s (< 12s sustain) -> hold
        val majorityBad = MeshRouter.BandQualityMetrics(totalPeers = 3, degradedPeers = 2, avgRttMs = 175, maxAudioLossPct = 26)
        assertEquals(
            null,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_5_GHZ,
                metrics = majorityBad,
                nowMs = 308_000L,
                lastSwitchMs = 0L,
                sustainedDegradedSinceMs = 300_000L
            )
        )

        // Sustained >= 12s -> downgrade 5 GHz -> 2.4 GHz
        assertEquals(
            WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_24_GHZ,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_5_GHZ,
                metrics = majorityBad,
                nowMs = 313_000L,
                lastSwitchMs = 0L,
                sustainedDegradedSinceMs = 300_000L
            )
        )

        // Asymmetric rule: if on 2.4 GHz and audio is healthy, stay on 2.4 GHz (don't break what works!)
        val clean24 = MeshRouter.BandQualityMetrics(totalPeers = 3, degradedPeers = 0, avgRttMs = 28, maxAudioLossPct = 0)
        assertEquals(
            null,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_24_GHZ,
                metrics = clean24,
                nowMs = 700_000L,
                lastSwitchMs = 313_000L,
                sustainedDegradedSinceMs = 0L
            )
        )

        // Inside 3-minute cooldown -> blocked even under heavy interference
        assertEquals(
            null,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_24_GHZ,
                metrics = majorityBad,
                nowMs = 400_000L,
                lastSwitchMs = 313_000L,
                sustainedDegradedSinceMs = 380_000L
            )
        )

        // After 3-minute cooldown AND >= 14s sustained heavy 2.4 GHz interference -> switch back to 5 GHz
        assertEquals(
            WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_5_GHZ,
            WifiDirectMeshTransport.decideAdaptiveBandSwitch(
                currentBand = WifiDirectMeshTransport.Companion.ActiveRadioBand.BAND_24_GHZ,
                metrics = majorityBad,
                nowMs = 520_000L,
                lastSwitchMs = 313_000L,
                sustainedDegradedSinceMs = 500_000L
            )
        )
    }
}
