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
}
