package id.touring.ridermesh.mesh

import id.touring.ridermesh.model.PeerConnectionState
import id.touring.ridermesh.model.QuickAlertType
import id.touring.ridermesh.model.RiderPeer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshRouterTest {

    @Test
    fun packetEncodeDecodeAndRelayHopCounting() {
        val samplePayload = byteArrayOf(10, 20, 30, 40, 50)
        val original = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_OPUS,
            originNodeId = "a1b2c3d4",
            seqNum = 4099,
            hopCount = 1,
            remainingTtl = 5,
            payload = samplePayload
        )
        val decoded = MeshPacket.decode(original.encode())
        assertNotNull(decoded)
        assertEquals(original, decoded)

        val relayed = decoded!!.prepareRelayCopy()
        assertNotNull(relayed)
        assertEquals(2, relayed!!.hopCount)
        assertEquals(4, relayed.remainingTtl)
        assertArrayEquals(samplePayload, relayed.payload)
    }

    @Test
    fun diamondMeshRelaysMultiHopAndPreventsDuplicateLoops() {
        // Simulate 4 nodes in a diamond: A <-> B, A <-> C, B <-> D, C <-> D
        // When A speaks, D receives packet via both B and C, but MUST decode it ONLY ONCE!
        val deliveredAtD = mutableListOf<Pair<Int, ByteArray>>()
        val relaysFromB = mutableListOf<Pair<Set<String>, ByteArray>>()
        val relaysFromC = mutableListOf<Pair<Set<String>, ByteArray>>()

        val routerB = MeshRouter(
            rawLocalNodeId = "bbbb2222",
            sendToDirectEndpoints = { targets, bytes -> relaysFromB += targets to bytes }
        )
        val routerC = MeshRouter(
            rawLocalNodeId = "cccc3333",
            sendToDirectEndpoints = { targets, bytes -> relaysFromC += targets to bytes }
        )
        val routerD = MeshRouter(
            rawLocalNodeId = "dddd4444",
            sendToDirectEndpoints = { _, _ -> },
            onRemoteAudioFrame = { _, seq, opus -> deliveredAtD += seq to opus }
        )

        routerB.onDirectEndpointConnected("ep_A", "aaaa1111", "Raka", 1000L)
        routerB.onDirectEndpointConnected("ep_D", "dddd4444", "Sweeper", 1000L)

        routerC.onDirectEndpointConnected("ep_A", "aaaa1111", "Raka", 1000L)
        routerC.onDirectEndpointConnected("ep_D", "dddd4444", "Sweeper", 1000L)

        routerD.onDirectEndpointConnected("ep_B", "bbbb2222", "Budi", 1000L)
        routerD.onDirectEndpointConnected("ep_C", "cccc3333", "Candra", 1000L)

        val packetFromA = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_OPUS,
            originNodeId = "aaaa1111",
            seqNum = 77,
            hopCount = 1,
            remainingTtl = 5,
            payload = byteArrayOf(1, 2, 3, 4)
        ).encode()

        // B and C both receive from A and relay to D
        routerB.onPacketReceived("ep_A", packetFromA, 1010L)
        routerC.onPacketReceived("ep_A", packetFromA, 1012L)

        assertEquals(1, relaysFromB.size)
        assertEquals(setOf("ep_D"), relaysFromB.first().first)
        assertEquals(1, relaysFromC.size)

        // D receives from B AND from C -> deduplicated to exactly 1 audio frame!
        routerD.onPacketReceived("ep_B", relaysFromB.first().second, 1015L)
        routerD.onPacketReceived("ep_C", relaysFromC.first().second, 1018L)

        assertEquals(1, deliveredAtD.size)
        assertEquals(77, deliveredAtD.first().first)

        val snapshotAtD = routerD.sweepAndSnapshotPeers(1020L)
        val peerA = snapshotAtD.first { it.nodeId == "aaaa1111" }
        assertEquals(PeerConnectionState.RELAYED_MULTI_HOP, peerA.connectionState)
        assertEquals(2, peerA.hopCount)
    }

    @Test
    fun dynamicOrderShuffleAndOutOfRangeAutoRejoinWorkSeamlessly() {
        val outOfRangeEvents = mutableListOf<RiderPeer>()
        val rejoinedEvents = mutableListOf<RiderPeer>()
        val receivedAlerts = mutableListOf<QuickAlertType>()

        val routerA = MeshRouter(
            rawLocalNodeId = "aaaa1111",
            sendToDirectEndpoints = { _, _ -> },
            onQuickAlertReceived = { _, _, alert -> receivedAlerts += alert },
            onPeerOutOfRange = { outOfRangeEvents += it },
            onPeerRejoined = { rejoinedEvents += it }
        )

        // Initially Rider E is directly behind Rider A (1 hop)
        routerA.onDirectEndpointConnected("ep_E", "eeee5555", "Eko", 1_000L)
        assertEquals(PeerConnectionState.DIRECT_1_HOP, routerA.sweepAndSnapshotPeers(1_500L).single().connectionState)

        // Scenario 1: Rider E drops behind a truck and disconnects directly, AND no relay arrives for >7.5s
        routerA.onDirectEndpointDisconnected("ep_E")
        val peersAfterLag = routerA.sweepAndSnapshotPeers(10_000L)
        assertEquals(1, outOfRangeEvents.size)
        assertEquals("Eko", outOfRangeEvents.single().displayName)
        assertEquals(PeerConnectionState.OUT_OF_RANGE_WAITING, peersAfterLag.single().connectionState)

        // Scenario 2: Rider E catches up to the back of Rider B (2 hops from A) -> instant auto-rejoin via relay!
        routerA.onDirectEndpointConnected("ep_B", "bbbb2222", "Budi", 11_000L)
        val relayedAlertFromE = MeshPacket(
            type = MeshPacket.TYPE_QUICK_ALERT,
            originNodeId = "eeee5555",
            seqNum = 9,
            hopCount = 2,
            remainingTtl = 4,
            payload = byteArrayOf(QuickAlertType.WAIT_FOR_ME.code)
        ).encode()
        routerA.onPacketReceived("ep_B", relayedAlertFromE, 12_000L)

        assertEquals(1, rejoinedEvents.size)
        assertEquals(QuickAlertType.WAIT_FOR_ME, receivedAlerts.single())
        val peerEViaRelay = routerA.sweepAndSnapshotPeers(12_100L).first { it.nodeId == "eeee5555" }
        assertEquals(PeerConnectionState.RELAYED_MULTI_HOP, peerEViaRelay.connectionState)

        // Scenario 3: Rider E overtakes everyone to the very front right next to A (1 hop again)!
        routerA.onDirectEndpointConnected("ep_E_new", "eeee5555", "Eko", 15_000L)
        val peerEAtFront = routerA.sweepAndSnapshotPeers(15_100L).first { it.nodeId == "eeee5555" }
        assertEquals(PeerConnectionState.DIRECT_1_HOP, peerEAtFront.connectionState)
        assertTrue(peerEAtFront.hopCount == 1)
    }

    @Test
    fun controlAlertsAreNotEvictedByOpusVoiceFloodAndDeliverOnce() {
        val alerts = mutableListOf<QuickAlertType>()
        val router = MeshRouter(
            rawLocalNodeId = "aaaa1111",
            sendToDirectEndpoints = { _, _ -> },
            onQuickAlertReceived = { _, _, alert -> alerts += alert }
        )
        router.onDirectEndpointConnected("ep_b", "bbbb2222", "Budi", 1_000L)

        // 1. Send quick alert seq=1
        val alertSeq1 = MeshPacket(
            type = MeshPacket.TYPE_QUICK_ALERT,
            originNodeId = "bbbb2222",
            seqNum = 1,
            hopCount = 1,
            remainingTtl = 5,
            payload = byteArrayOf(QuickAlertType.WAIT_FOR_ME.code)
        ).encode()
        router.onPacketReceived("ep_b", alertSeq1, 1_100L)
        assertEquals(1, alerts.size)

        // 2. Flood 500 Opus voice frames (previously evicted seq=1 from shared 320-slot ring!)
        for (audioSeq in 1..500) {
            val audioPkt = MeshPacket(
                type = MeshPacket.TYPE_AUDIO_OPUS,
                originNodeId = "bbbb2222",
                seqNum = audioSeq,
                hopCount = 1,
                remainingTtl = 3,
                payload = byteArrayOf(1, 2, 3)
            ).encode()
            router.onPacketReceived("ep_b", audioPkt, 1_100L + audioSeq * 20L)
        }

        // 3. Re-deliver same alert seq=1 via relay AFTER >10s -> MUST still be deduplicated!
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, alertSeq1, 12_000L)
        assertEquals(1, alerts.size)

        // 4. Re-originated identical alert within 4s cooldown even with new seq=2 -> MUST still deliver 1x!
        val alertSeq2 = MeshPacket(
            type = MeshPacket.TYPE_QUICK_ALERT,
            originNodeId = "bbbb2222",
            seqNum = 2,
            hopCount = 1,
            remainingTtl = 5,
            payload = byteArrayOf(QuickAlertType.WAIT_FOR_ME.code)
        ).encode()
        router.onPacketReceived("ep_b", alertSeq2, 1_500L)
        assertEquals(1, alerts.size)
    }

    @Test
    fun outOfRangeVoiceDoesNotSpamWhenMqttRelayContinuesOrRfFlaps() {
        val outOfRangeEvents = mutableListOf<RiderPeer>()
        val rejoinedEvents = mutableListOf<RiderPeer>()

        val router = MeshRouter(
            rawLocalNodeId = "aaaa1111",
            sendToDirectEndpoints = { _, _ -> },
            onPeerOutOfRange = { outOfRangeEvents += it },
            onPeerRejoined = { rejoinedEvents += it }
        )

        // Connected via direct Wi-Fi Direct
        router.onDirectEndpointConnected("wfd:bbbb2222", "bbbb2222", "Andi", 1_000L)
        router.onDirectEndpointDisconnected("wfd:bbbb2222")

        // Exceeds 7.5s local timeout -> announces out of range ONCE
        router.sweepAndSnapshotPeers(10_000L)
        assertEquals(1, outOfRangeEvents.size)

        // Ongoing MQTT telemetry packets every 2s MUST NOT reset out-of-range flag or cause repeated spam!
        val fakeGps = MeshPacket(
            type = MeshPacket.TYPE_GPS_TELEMETRY,
            originNodeId = "bbbb2222",
            seqNum = 10,
            hopCount = 1,
            remainingTtl = 4,
            payload = byteArrayOf(1, 2, 3, 4)
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, fakeGps, 12_000L)
        router.sweepAndSnapshotPeers(12_500L)
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, fakeGps.copyOf(), 14_000L)
        router.sweepAndSnapshotPeers(15_000L)
        assertEquals(1, outOfRangeEvents.size)

        // Even if peer flaps back briefly and disconnects within 45s cooldown -> must NOT spam out-of-range TTS!
        router.onDirectEndpointConnected("wfd:bbbb2222", "bbbb2222", "Andi", 20_000L)
        router.onDirectEndpointDisconnected("wfd:bbbb2222")
        router.sweepAndSnapshotPeers(30_000L)
        assertEquals(1, outOfRangeEvents.size)
        assertEquals(1, rejoinedEvents.size)
    }

    @Test
    fun captainRouteSyncRoundTripsBinaryAndBroadcastsOverMesh() {
        val sampleSync = MeshPacket.DecodedRouteSync(
            action = MeshPacket.ROUTE_ACTION_SET,
            routeRevision = 1797032100L,
            destLat = -6.7024123,
            destLon = 106.9942456,
            destName = "Puncak Pass",
            waypoints = listOf(-6.815 to 107.123),
            sourceUrl = "https://maps.app.goo.gl/test"
        )
        val payload = MeshPacket.encodeRouteSyncPayload(sampleSync)
        val decoded = MeshPacket.decodeRouteSyncPayload(payload)
        assertNotNull(decoded)
        assertEquals(MeshPacket.ROUTE_ACTION_SET, decoded!!.action)
        assertEquals("Puncak Pass", decoded.destName)
        assertEquals(sampleSync.destLat, decoded.destLat, 0.00001)
        assertEquals(1, decoded.waypoints.size)

        val memberReceived = mutableListOf<MeshPacket.DecodedRouteSync>()
        lateinit var captain: MeshRouter
        lateinit var member: MeshRouter

        captain = MeshRouter(
            rawLocalNodeId = "1111aaaa",
            sendToDirectEndpoints = { _, bytes ->
                member.onPacketReceived("wfd:captain", bytes, 5_000L)
            }
        )
        member = MeshRouter(
            rawLocalNodeId = "2222bbbb",
            sendToDirectEndpoints = { _, _ -> },
            onRouteSyncReceived = { _, _, sync ->
                memberReceived.add(sync)
            }
        )

        captain.onDirectEndpointConnected("wfd:member", "2222bbbb", "Budi", 4_000L)
        captain.originateRouteSync(sampleSync)

        assertEquals(1, memberReceived.size)
        assertEquals("Puncak Pass", memberReceived[0].destName)
        assertEquals(1797032100L, memberReceived[0].routeRevision)
    }

    @Test
    fun bundledRelayAudioEnforcesAntiEchoAndDeliversWhenRelayOnlyOrForced() {
        val frames = listOf(byteArrayOf(1, 2, 3, 4), byteArrayOf(5, 6, 7))
        val encodedPayload = MeshPacket.encodeAudioBundlePayload(frames)
        val decodedPayload = requireNotNull(MeshPacket.decodeAudioBundlePayload(encodedPayload))
        assertEquals(2, decodedPayload.size)
        assertEquals(4, decodedPayload[0].size)
        assertEquals(3, decodedPayload[1].size)

        val deliveredAudio = mutableListOf<Pair<Int, ByteArray>>()
        val router = MeshRouter(
            rawLocalNodeId = "1111aaaa",
            sendToDirectEndpoints = { _, _ -> },
            onRemoteAudioFrame = { _, seq, opus -> deliveredAudio += seq to opus }
        )

        // Peer is locally alive -> relay audio bundle MUST be dropped (anti-echo)!
        router.onDirectEndpointConnected("wfd:peer", "2222bbbb", "Budi", 1_000L)
        val bundle1 = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_BUNDLE,
            originNodeId = "2222bbbb",
            seqNum = 100,
            hopCount = 1,
            remainingTtl = 1,
            payload = encodedPayload
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, bundle1, 2_000L)
        assertEquals(0, deliveredAudio.size)

        // When manual test toggle allowRelayAudioWhileLocalAlive=true -> accepted even while local alive!
        router.allowRelayAudioWhileLocalAlive = true
        val bundle2 = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_BUNDLE,
            originNodeId = "2222bbbb",
            seqNum = 102,
            hopCount = 1,
            remainingTtl = 1,
            payload = encodedPayload
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, bundle2, 3_000L)
        assertEquals(2, deliveredAudio.size)
        assertEquals(102, deliveredAudio[0].first)
        assertEquals(103, deliveredAudio[1].first)

        // When peer drops out of local range (>7.5s silence), relay audio works even with toggle OFF!
        router.allowRelayAudioWhileLocalAlive = false
        router.onDirectEndpointDisconnected("wfd:peer")
        val bundle3 = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_BUNDLE,
            originNodeId = "2222bbbb",
            seqNum = 104,
            hopCount = 1,
            remainingTtl = 1,
            payload = encodedPayload
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, bundle3, 12_000L)
        assertEquals(4, deliveredAudio.size)

        // Verify TYPE_AUDIO_BUNDLE updates loss metrics (dropping seq 106..107 before 108) and routes through audio dedup
        val bundleWithGap = MeshPacket(
            type = MeshPacket.TYPE_AUDIO_BUNDLE,
            originNodeId = "2222bbbb",
            seqNum = 108,
            hopCount = 1,
            remainingTtl = 1,
            payload = encodedPayload
        ).encode()
        router.onPacketReceived(MeshRouter.INTERNET_RELAY_ENDPOINT_ID, bundleWithGap, 13_000L)
        assertEquals(6, deliveredAudio.size)
        val q = router.snapshotBandQuality(nowMs = 13_500L)
        assertEquals(0, q.totalPeers) // peer is relay-only (not counted as Wi-Fi Direct band peer)
    }
}
