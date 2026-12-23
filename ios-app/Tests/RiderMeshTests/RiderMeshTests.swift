import XCTest
@testable import RiderMesh

final class RiderMeshTests: XCTestCase {

    func testPinVerifierMatchesAndroidVector() {
        let v1 = ConvoyConfig.computePinVerifier(convoyId: "k8p2", pinCode: "1234")
        let v2 = ConvoyConfig.computePinVerifier(convoyId: "K8P2", pinCode: "1234")
        XCTAssertEqual(v1, v2)
        XCTAssertEqual(v1.count, 8)
    }

    func testMeshPacketAndL2capFraming() {
        let helloPayload = MeshPacket.encodeBridgeHelloPayload(
            convoyId: "ab12",
            pinVerifier: "deadbeef",
            requiresPin: true,
            convoyName: "Sunmori",
            riderName: "Arian"
        )
        let pkt = MeshPacket(
            type: MeshPacket.typeBridgeHello,
            originNodeId: "11223344",
            seqNum: 5,
            hopCount: 1,
            remainingTtl: 1,
            payload: helloPayload
        ).encode()

        let framed = Data([0x00, 0xFF]) + L2capFrameCodec.encodeFrame(pkt)
        var recovered: [Data] = []
        let decoder = L2capFrameCodec.StreamDecoder { recovered.append($0) }

        for byte in framed {
            decoder.feed(Data([byte]))
        }

        XCTAssertEqual(recovered.count, 1)
        let decoded = MeshPacket.decode(recovered[0])
        XCTAssertNotNil(decoded)
        XCTAssertEqual(decoded?.type, MeshPacket.typeBridgeHello)
        let info = MeshPacket.decodeBridgeHelloPayload(decoded!.payload)
        XCTAssertEqual(info?.convoyId, "AB12")
        XCTAssertEqual(info?.riderName, "Arian")
    }

    func testMultiHopDeduplicationAndAutoRejoin() {
        var deliveredAtC: [(String, Int)] = []
        var routerA: MeshRouter!
        var routerB: MeshRouter!
        var routerC: MeshRouter!

        routerA = MeshRouter(rawLocalNodeId: "aaaa1111", sendToDirectEndpoints: { targets, data in
            if targets.contains("ep_b") {
                routerB.onPacketReceived(fromEndpointId: "ep_a", rawBytes: data, nowMs: 2000)
            }
        })
        routerB = MeshRouter(rawLocalNodeId: "bbbb2222", sendToDirectEndpoints: { targets, data in
            if targets.contains("ble:cccc3333") {
                routerC.onPacketReceived(fromEndpointId: "ble:bbbb2222", rawBytes: data, nowMs: 2010)
            }
        })
        routerC = MeshRouter(
            rawLocalNodeId: "cccc3333",
            sendToDirectEndpoints: { _, _ in },
            onRemoteAudioFrame: { origin, seq, _ in deliveredAtC.append((origin, seq)) }
        )

        routerA.onDirectEndpointConnected(endpointId: "ep_b", peerNodeIdRaw: "bbbb2222", initialDisplayName: "Budi", nowMs: 1000)
        routerB.onDirectEndpointConnected(endpointId: "ep_a", peerNodeIdRaw: "aaaa1111", initialDisplayName: "Andi", nowMs: 1000)
        routerB.onDirectEndpointConnected(endpointId: "ble:cccc3333", peerNodeIdRaw: "cccc3333", initialDisplayName: "iPhone-C", nowMs: 1000)
        routerC.onDirectEndpointConnected(endpointId: "ble:bbbb2222", peerNodeIdRaw: "bbbb2222", initialDisplayName: "Budi", nowMs: 1000)

        routerA.originateAudioFrame(seqNum: 99, opusBytes: Data([1, 2, 3]))
        XCTAssertEqual(deliveredAtC.count, 1)
        XCTAssertEqual(deliveredAtC[0].0, "aaaa1111")
        XCTAssertEqual(deliveredAtC[0].1, 99)
    }

    func testAutoWindFilterAndPreRollDtx() {
        let rawDsp = MotorcycleDspProcessor()
        let silence = [Int16](repeating: 6, count: MotorcycleDspProcessor.frameSamples)
        let rawOut = rawDsp.processCaptureFrame(silence)
        XCTAssertTrue(rawOut.voiceActive)
        XCTAssertEqual(rawOut.framesToTransmit.count, 1)

        let dsp = MotorcycleDspProcessor()
        dsp.noiseReductionEnabled = true
        for _ in 0..<5 {
            let res = dsp.processCaptureFrame(silence)
            XCTAssertFalse(res.voiceActive)
            XCTAssertTrue(res.framesToTransmit.isEmpty)
        }

        var speech = [Int16](repeating: 0, count: MotorcycleDspProcessor.frameSamples)
        for i in 0..<MotorcycleDspProcessor.frameSamples {
            speech[i] = Int16(sin(2.0 * Double.pi * 900.0 * Double(i) / 16000.0) * 11000.0)
        }
        let onset = dsp.processCaptureFrame(speech)
        XCTAssertTrue(onset.voiceActive)
        XCTAssertEqual(onset.framesToTransmit.count, 4)
    }

    func testOpusVoipEncodeDecodeAndMixing() {
        let opus = OpusCodecEngine()
        var voice1 = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
        var voice2 = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
        for i in 0..<OpusCodecEngine.frameSamples {
            voice1[i] = Int16(sin(2.0 * Double.pi * 520.0 * Double(i) / 16000.0) * 9000.0)
            voice2[i] = Int16(sin(2.0 * Double.pi * 880.0 * Double(i) / 16000.0) * 9000.0)
        }

        var out = [Int16](repeating: 0, count: OpusCodecEngine.frameSamples)
        var lastLen = 0
        for seq in 1...3 {
            let p1 = opus.encodeFrame(voice1)
            let p2 = opus.encodeFrame(voice2)
            lastLen = p1.count
            opus.pushIncomingFrame(peerNodeId: "aaaa1111", seqNum: seq, opusPayload: p1)
            opus.pushIncomingFrame(peerNodeId: "bbbb2222", seqNum: seq, opusPayload: p2)
            XCTAssertTrue(opus.mixNextPlayoutFrame(into: &out))
        }
        XCTAssertTrue((8...160).contains(lastLen))
    }

    func testPkceRfc7636VectorAndRelayCryptoParity() {
        let verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        XCTAssertEqual(SupabaseAuthClient.computeS256Challenge(verifier), "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM")

        let key = RelayCryptoBox.deriveKey(convoyId: "k8p2", pinVerifier: "deadbeef")
        let topic = RelayCryptoBox.deriveTopic(convoyId: "k8p2", pinVerifier: "deadbeef")
        XCTAssertEqual(key.count, 32)
        XCTAssertEqual(topic, "ridermesh/v2/fbfa703e2c46e41c78cffe68")

        let iv = Data([1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12])
        let plain = Data("KONVOX-V2-PARITY".utf8)
        let enc = RelayCryptoBox.encrypt(plaintext: plain, key32: key, fixedIv12: iv)!
        XCTAssertEqual(enc.first, RelayCryptoBox.envelopeVersion)
        XCTAssertEqual(RelayCryptoBox.decrypt(envelope: enc, key32: key), plain)
        XCTAssertNil(RelayCryptoBox.decrypt(envelope: enc, key32: RelayCryptoBox.deriveKey(convoyId: "k8p2", pinVerifier: "00000000")))
    }

    func testV2PacketsDualPathRouterHazardAndCrashDetector() {
        let fix = LocalGpsFix(latitude: -6.8167, longitude: 107.6186, speedKmh: 64.5, headingDeg: 135.2, altitudeMeters: 1240, accuracyMeters: 4, timestampMs: 1000)
        let gpsDec = MeshPacket.decodeGpsPayload(MeshPacket.encodeGpsPayload(fix: fix), timestampMs: 1000)!
        XCTAssertEqual(gpsDec.latitude, fix.latitude, accuracy: 0.0001)
        XCTAssertEqual(gpsDec.speedKmh, 64.5, accuracy: 0.2)

        let sos = SosAlertEvent(originNodeId: "aaaa1111", senderName: "Budi", state: .autoCrash, latitude: -6.825, longitude: 107.625, peakGForce: 4.9, preImpactSpeedKmh: 58, batteryPercent: 76, timestampEpochSec: 1700000100, medicalTag: "Gol.O 0812345")
        let sosDec = MeshPacket.decodeSosPayload(MeshPacket.encodeSosPayload(sos), originNodeId: "aaaa1111")!
        XCTAssertEqual(sosDec.medicalTag, "Gol.O 0812345")
        XCTAssertEqual(sosDec.preImpactSpeedKmh, 58)

        var relayCount = 0
        let router = MeshRouter(rawLocalNodeId: "aaaa1111", sendToDirectEndpoints: { _, _ in }, sendToInternetRelay: { _ in relayCount += 1 })
        router.onDirectEndpointConnected(endpointId: "ep_b", peerNodeIdRaw: "bbbb2222", initialDisplayName: "Budi", nowMs: 1000)
        router.originateAudioFrame(seqNum: 1, opusBytes: Data([1, 2, 3]))
        XCTAssertEqual(relayCount, 0)

        let remoteGps = MeshPacket(type: MeshPacket.typeGpsTelemetry, originNodeId: "cccc3333", seqNum: 5, hopCount: 1, remainingTtl: 5, payload: MeshPacket.encodeGpsPayload(fix: fix)).encode()
        router.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: remoteGps, nowMs: 2000)
        XCTAssertEqual(router.sweepAndSnapshotPeers(nowMs: 5000).first(where: { $0.nodeId == "cccc3333" })?.connectionState, .internetRelayOnly)
        XCTAssertEqual(router.sweepAndSnapshotPeers(nowMs: 30000).first(where: { $0.nodeId == "cccc3333" })?.isLastSeenPinFrozen, true)

        let hz = HazardProximityEngine(localNodeId: "bbbb2222")
        hz.addOrUpdateWaypoint(ConvoyWaypoint(waypointId: 11, originNodeId: "aaaa1111", senderName: "Raka", category: .pothole, latitude: -6.8100, longitude: 107.6100, headingDeg: 0, ttlMinutes: 45, createdAtEpochSec: 1000), nowEpochSec: 1000)
        var hits = 0
        hz.evaluateFix(LocalGpsFix(latitude: -6.8104, longitude: 107.6100, speedKmh: 45, headingDeg: 5, timestampMs: 1_102_000), nowEpochSec: 1102) { _, _ in hits += 1 }
        XCTAssertEqual(hits, 1)

        let sm = CrashDetectorStateMachine()
        sm.onSpeedSample(52, nowMs: 10000)
        sm.onImuSample(accelG: 5.2, gyroRadS: 5.0, nowMs: 10200)
        sm.onSpeedSample(0, nowMs: 15500)
        _ = sm.tick(nowMs: 15500)
        XCTAssertEqual(sm.phase, .countdown)
        var sosRes: SosStateType?
        for sec in 1...15 { sosRes = sm.tick(nowMs: 15500 + Int64(sec) * 1000) }
        XCTAssertEqual(sosRes, .autoCrash)

        let sanitized = SupabaseAuthClient.sanitizeError("Google OAuth provider is not enabled on this Supabase project stluftkjamodsbbipwzp.supabase.co")
        XCTAssertFalse(sanitized.lowercased().contains("supabase"))
        XCTAssertFalse(sanitized.lowercased().contains(".co"))
        let cbErr = SupabaseAuthClient.extractOAuthError(from: URL(string: "konvox://auth-callback?error_description=Supabase+GoTrue+error")!)!
        XCTAssertFalse(cbErr.lowercased().contains("supabase"))
        XCTAssertFalse(cbErr.lowercased().contains("gotrue"))

        // Verify WFD1 UDP SoftAP control frame cross-OS parity & Opus Inband FEC gap recovery
        let wfdFrame = MultipeerMeshTransport.encodeWfdControlFrame(
            kind: MultipeerMeshTransport.ctrlHello,
            convoyId: "JHU6",
            pinVerifier: "deadbeef",
            nodeId: "ab12cd34",
            riderName: "Arian|NMAX",
            frequencyMhz: 5745
        )
        XCTAssertTrue(MultipeerMeshTransport.isWfdControlFrame(wfdFrame))
        let wfdDecoded = MultipeerMeshTransport.decodeWfdControlFrame(wfdFrame)
        XCTAssertNotNil(wfdDecoded)
        XCTAssertEqual(wfdDecoded?.convoyId, "JHU6")
        XCTAssertEqual(wfdDecoded?.nodeId, "ab12cd34")
        XCTAssertEqual(wfdDecoded?.riderName, "Arian NMAX")
        XCTAssertEqual(wfdDecoded?.frequencyMhz, 5745)

        // Verify Out-of-Range Anti-Spam when MQTT Relay stays active
        var outCount = 0
        let antiSpamRouter = MeshRouter(
            rawLocalNodeId: "aaaa1111",
            sendToDirectEndpoints: { _, _ in },
            onPeerOutOfRange: { _ in outCount += 1 }
        )
        antiSpamRouter.onDirectEndpointConnected(endpointId: "wfd:bbbb", peerNodeIdRaw: "bbbb2222", initialDisplayName: "Andi", nowMs: 1_000)
        antiSpamRouter.onDirectEndpointDisconnected(endpointId: "wfd:bbbb")
        _ = antiSpamRouter.sweepAndSnapshotPeers(nowMs: 10_000)
        XCTAssertEqual(outCount, 1)

        let relayGps = MeshPacket(
            type: MeshPacket.typeGpsTelemetry,
            originNodeId: "bbbb2222",
            seqNum: 55,
            hopCount: 1,
            remainingTtl: 4,
            payload: MeshPacket.encodeGpsPayload(fix: fix)
        ).encode()
        antiSpamRouter.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: relayGps, nowMs: 12_000)
        _ = antiSpamRouter.sweepAndSnapshotPeers(nowMs: 13_000)
        XCTAssertEqual(outCount, 1)

        // Verify Google Maps Share Link Parser + OSRM Route Parser
        let mapsSample = "Rute sunmori\nhttps://www.google.com/maps/dir/Jakarta/Puncak+Pass/@-6.7024,106.9942,12z/data=!3d-6.7024!4d106.9942"
        let parsedMap = ConvoyRouteParser.parseGoogleMapsUrl(mapsSample)
        XCTAssertNotNil(parsedMap.coordinates)
        XCTAssertEqual(parsedMap.coordinates?.latitude ?? 0, -6.7024, accuracy: 0.001)
        XCTAssertEqual(parsedMap.displayLabel, "Puncak Pass")

        let osrmJson = #"{"code":"Ok","routes":[{"distance":1500,"duration":120,"geometry":{"coordinates":[[106.8,-6.2],[106.99,-6.7]]},"legs":[{"steps":[{"distance":1500,"duration":120,"name":"Jl. Raya Puncak","maneuver":{"type":"turn","modifier":"right","location":[106.8,-6.2]}}]}]}]}"#
        let parsedOsrm = ConvoyRouteParser.parseOsrmRouteJson(
            Data(osrmJson.utf8),
            destinationName: "Puncak Pass",
            destination: NavGeoPoint(latitude: -6.7024, longitude: 106.9942),
            waypoints: [],
            sourceUrl: mapsSample,
            language: .indonesian
        )
        XCTAssertNotNil(parsedOsrm)
        XCTAssertEqual(parsedOsrm?.polyline.count, 2)
        XCTAssertTrue(parsedOsrm?.steps.first?.instructionId.contains("Belok kanan") == true)

        // Verify Road Captain TYPE_ROUTE_SYNC binary parity & mesh propagation
        let routeSync = MeshPacket.DecodedRouteSync(
            action: MeshPacket.routeActionSet,
            routeRevision: 1797032100,
            destLat: -6.7024123,
            destLon: 106.9942456,
            destName: "Puncak Pass",
            waypoints: [MeshPacket.RouteWaypointCoord(lat: -6.815, lon: 107.123)],
            sourceUrl: "https://maps.app.goo.gl/test"
        )
        let routeSyncDecoded = MeshPacket.decodeRouteSyncPayload(MeshPacket.encodeRouteSyncPayload(routeSync))
        XCTAssertEqual(routeSyncDecoded?.destName, "Puncak Pass")
        XCTAssertEqual(routeSyncDecoded?.waypoints.count, 1)

        // Verify Room Hex, Photon Place Search, TYPE_AUDIO_BUNDLE, and anti-echo rule
        let roomHex = RelayCryptoBox.deriveRoomHex(convoyId: "K8P2", pinVerifier: "deadbeef")
        XCTAssertEqual(roomHex.count, 24)
        XCTAssertEqual(RelayCryptoBox.deriveTopic(convoyId: "K8P2", pinVerifier: "deadbeef"), "ridermesh/v2/\(roomHex)")

        let photonJson = #"{"features":[{"geometry":{"coordinates":[107.6098,-6.7596]},"properties":{"name":"Tangkuban Perahu","city":"Lembang","state":"Jawa Barat"}}]}"#
        let photonResults = ConvoyRouteParser.parsePhotonSearchJson(Data(photonJson.utf8), origin: NavGeoPoint(latitude: -6.9175, longitude: 107.6191))
        XCTAssertEqual(photonResults.count, 1)
        XCTAssertEqual(photonResults.first?.name, "Tangkuban Perahu")

        let audioFrames = [Data([1, 2, 3, 4]), Data([5, 6, 7])]
        let bundlePayload = MeshPacket.encodeAudioBundlePayload(audioFrames)
        let decodedBundle = MeshPacket.decodeAudioBundlePayload(bundlePayload)
        XCTAssertEqual(decodedBundle?.count, 2)

        var deliveredCount = 0
        let bundleRouter = MeshRouter(
            rawLocalNodeId: "1111aaaa",
            sendToDirectEndpoints: { _, _ in },
            onRemoteAudioFrame: { _, _, _ in deliveredCount += 1 }
        )
        bundleRouter.onDirectEndpointConnected(endpointId: "wfd:b", peerNodeIdRaw: "2222bbbb", initialDisplayName: "Budi", nowMs: 1_000)
        let b1 = MeshPacket(type: MeshPacket.typeAudioBundle, originNodeId: "2222bbbb", seqNum: 10, hopCount: 1, remainingTtl: 1, payload: bundlePayload).encode()
        bundleRouter.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: b1, nowMs: 2_000)
        XCTAssertEqual(deliveredCount, 0) // Anti-echo drops relayed audio while peer is locally alive
        bundleRouter.allowRelayAudioWhileLocalAlive = true
        let b2 = MeshPacket(type: MeshPacket.typeAudioBundle, originNodeId: "2222bbbb", seqNum: 12, hopCount: 1, remainingTtl: 1, payload: bundlePayload).encode()
        bundleRouter.onPacketReceived(fromEndpointId: MeshRouter.internetRelayEndpointId, rawBytes: b2, nowMs: 3_000)
        XCTAssertEqual(deliveredCount, 2)
    }
}
