package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.ConvoyConfig
import id.touring.ridermesh.model.PeerConnectionState
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CrossOsBridgeTest {

    @Test
    fun pinVerifierAndBridgeHelloMatchCrossPlatformVector() {
        assertEquals(
            ConvoyConfig.computePinVerifier("k8p2", "1234"),
            ConvoyConfig.computePinVerifier("K8P2", "1234")
        )
        val helloBytes = MeshPacket.encodeBridgeHelloPayload(
            convoyId = "k8p2",
            pinVerifier = ConvoyConfig.computePinVerifier("K8P2", "1234"),
            requiresPin = true,
            convoyName = "Touring Puncak",
            riderName = "Arian"
        )
        val packet = MeshPacket(
            type = MeshPacket.TYPE_BRIDGE_HELLO,
            originNodeId = "12ab34cd",
            seqNum = 1,
            hopCount = 1,
            remainingTtl = 1,
            payload = helloBytes
        ).encode()

        val decoded = MeshPacket.decode(packet)
        assertNotNull(decoded)
        assertEquals(MeshPacket.TYPE_BRIDGE_HELLO, decoded!!.type)
        val hello = MeshPacket.decodeBridgeHelloPayload(decoded.payload)
        assertNotNull(hello)
        assertEquals("K8P2", hello!!.convoyId)
        assertEquals("Touring Puncak", hello.convoyName)
        assertEquals("Arian", hello.riderName)
        assertEquals(true, hello.requiresPin)
    }

    @Test
    fun l2capStreamDecoderHandlesSingleByteChunksBurstsAndGarbageResync() {
        val pkt1 = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_OPUS,
            originNodeId = "aaaa1111",
            seqNum = 11,
            hopCount = 1,
            remainingTtl = 5,
            payload = byteArrayOf(9, 8, 7, 6, 5)
        ).encode()
        val pkt2 = MeshPacket(
            type = MeshPacket.TYPE_QUICK_ALERT,
            originNodeId = "bbbb2222",
            seqNum = 12,
            hopCount = 2,
            remainingTtl = 4,
            payload = byteArrayOf(2)
        ).encode()

        val combined = byteArrayOf(0x00, 0x7F, 0x52, 0x00) + // Garbage prefix before real RM frame
            L2capFrameCodec.encodeFrame(pkt1) +
            L2capFrameCodec.encodeFrame(pkt2)

        val recovered = mutableListOf<ByteArray>()
        val decoder = L2capFrameCodec.StreamDecoder { recovered += it }

        // Drip-feed 1 byte at a time to stress-test fragmentation
        for (b in combined) {
            decoder.feed(byteArrayOf(b), 1)
        }

        assertEquals(2, recovered.size)
        assertArrayEquals(pkt1, recovered[0])
        assertArrayEquals(pkt2, recovered[1])
    }

    @Test
    fun mixedAndroidAndIphoneMeshRelaysAcrossBleL2capBridgeWithoutLoops() {
        // Topology: Android-1 <-> Android-2 <=[BLE L2CAP]=> iPhone-1 <-> iPhone-2
        val audioAtIphone2 = mutableListOf<Pair<String, Int>>()

        lateinit var routerA1: MeshRouter
        lateinit var routerA2: MeshRouter
        lateinit var routerI1: MeshRouter
        lateinit var routerI2: MeshRouter

        fun deliver(senderEpOnReceiver: String, targetRouter: MeshRouter, bytes: ByteArray) {
            targetRouter.onPacketReceived(senderEpOnReceiver, bytes, 2000L)
        }

        routerA1 = MeshRouter(
            rawLocalNodeId = "aaaa1111",
            sendToDirectEndpoints = { targets, bytes ->
                if ("ep_a2" in targets) deliver("ep_a1", routerA2, bytes)
            }
        )
        routerA2 = MeshRouter(
            rawLocalNodeId = "aaaa2222",
            sendToDirectEndpoints = { targets, bytes ->
                if ("ep_a1" in targets) deliver("ep_a2", routerA1, bytes)
                if ("ble:iiii1111" in targets) {
                    val framed = L2capFrameCodec.encodeFrame(bytes)
                    L2capFrameCodec.StreamDecoder { pkt ->
                        deliver("ble:aaaa2222", routerI1, pkt)
                    }.feed(framed, framed.size)
                }
            }
        )
        routerI1 = MeshRouter(
            rawLocalNodeId = "iiii1111",
            sendToDirectEndpoints = { targets, bytes ->
                if ("ble:aaaa2222" in targets) deliver("ble:iiii1111", routerA2, bytes)
                if ("mc_i2" in targets) deliver("mc_i1", routerI2, bytes)
            }
        )
        routerI2 = MeshRouter(
            rawLocalNodeId = "iiii2222",
            sendToDirectEndpoints = { targets, bytes ->
                if ("mc_i1" in targets) deliver("mc_i2", routerI1, bytes)
            },
            onRemoteAudioFrame = { origin, seq, _ -> audioAtIphone2 += origin to seq }
        )

        routerA1.onDirectEndpointConnected("ep_a2", "aaaa2222", "Android-2", 1000L)
        routerA2.onDirectEndpointConnected("ep_a1", "aaaa1111", "Android-1", 1000L)
        routerA2.onDirectEndpointConnected("ble:iiii1111", "iiii1111", "iPhone-1", 1000L)
        routerI1.onDirectEndpointConnected("ble:aaaa2222", "aaaa2222", "Android-2", 1000L)
        routerI1.onDirectEndpointConnected("mc_i2", "iiii2222", "iPhone-2", 1000L)
        routerI2.onDirectEndpointConnected("mc_i1", "iiii1111", "iPhone-1", 1000L)

        // Android-1 speaks -> must reach iPhone-2 in 3 hops (A1 -> A2 -> I1 -> I2) exactly once!
        routerA1.originateAudioFrame(42, byteArrayOf(1, 2, 3, 4))

        assertEquals(1, audioAtIphone2.size)
        assertEquals("aaaa1111" to 42, audioAtIphone2.single())

        val peerA1SeenAtI2 = routerI2.sweepAndSnapshotPeers(2100L).first { it.nodeId == "aaaa1111" }
        assertEquals(PeerConnectionState.RELAYED_MULTI_HOP, peerA1SeenAtI2.connectionState)
        assertEquals(3, peerA1SeenAtI2.hopCount)
    }
}
