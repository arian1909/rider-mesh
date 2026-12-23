import CoreLocation
import Foundation

struct NavGeoPoint: Equatable {
    let latitude: Double
    let longitude: Double

    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }
}

struct NavRouteStep: Equatable {
    let instructionId: String
    let instructionEn: String
    let maneuverType: String
    let maneuverModifier: String?
    let roadName: String
    let distanceMeters: Double
    let durationSeconds: Double
    let location: NavGeoPoint
}

struct ActiveConvoyRoute: Equatable {
    let destinationName: String
    let destination: NavGeoPoint
    let waypoints: [NavGeoPoint]
    let polyline: [NavGeoPoint]
    let steps: [NavRouteStep]
    let currentStepIndex: Int
    let nextInstruction: String
    let nextManeuverType: String
    let nextManeuverModifier: String?
    let distanceToNextTurnMeters: Double
    let remainingDistanceMeters: Double
    let remainingDurationSeconds: Double
    let isOfflineFallback: Bool
    let arrived: Bool
    let sourceUrl: String
}

struct ParsedMapsDestination: Equatable {
    let coordinates: NavGeoPoint?
    let intermediateWaypoints: [NavGeoPoint]
    let queryText: String?
    let displayLabel: String?
}

struct NavProgressUpdate {
    let route: ActiveConvoyRoute
    let voiceCueToSpeak: String?
    let needsReroute: Bool
}

struct PlaceSearchResult: Identifiable, Equatable {
    var id: String { "\(name)|\(Int(point.latitude * 10000))|\(Int(point.longitude * 10000))" }
    let name: String
    let subtitle: String
    let point: NavGeoPoint
    let distanceMeters: Double?
}

enum ConvoyRouteParser {
    static func extractFirstUrl(from rawText: String) -> String? {
        guard let regex = try? NSRegularExpression(pattern: #"https?://[^\s<>\"']+"#, options: [.caseInsensitive]) else {
            return nil
        }
        let ns = rawText as NSString
        guard let m = regex.firstMatch(in: rawText, range: NSRange(location: 0, length: ns.length)) else {
            return nil
        }
        var found = ns.substring(with: m.range)
        while let last = found.last, [".", ",", ")", "]"].contains(last) {
            found.removeLast()
        }
        return found
    }

    static func isShortGoogleMapsUrl(_ url: String) -> Bool {
        let lower = url.lowercased()
        return lower.contains("maps.app.goo.gl") ||
            lower.contains("goo.gl/maps") ||
            lower.contains("g.co/kgs")
    }

    static func isValidCoord(lat: Double, lon: Double) -> Bool {
        (-89.9...89.9).contains(lat) && (-180.0...180.0).contains(lon) && !(lat == 0.0 && lon == 0.0)
    }

    static func parseGoogleMapsUrl(_ rawInput: String) -> ParsedMapsDestination {
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)

        if let rawCoord = matchRawCoord(trimmed) {
            return ParsedMapsDestination(
                coordinates: rawCoord,
                intermediateWaypoints: [],
                queryText: nil,
                displayLabel: String(format: "%.5f, %.5f", rawCoord.latitude, rawCoord.longitude)
            )
        }

        let targetUrl = extractFirstUrl(from: trimmed) ?? trimmed
        let decodedUrl = targetUrl.removingPercentEncoding ?? targetUrl

        var labelCandidate: String? = nil
        var queryCandidate: String? = nil
        var waypoints: [NavGeoPoint] = []

        // 1. Query parameters (?destination=, ?daddr=, ?q=, ?ll=)
        if let qIdx = targetUrl.firstIndex(of: "?") {
            let queryStr = String(targetUrl[targetUrl.index(after: qIdx)...])
            for pair in queryStr.split(separator: "&") {
                let parts = pair.split(separator: "=", maxSplits: 1)
                guard parts.count == 2 else { continue }
                let key = parts[0].lowercased()
                let rawVal = String(parts[1]).replacingOccurrences(of: "+", with: " ")
                let decoded = (rawVal.removingPercentEncoding ?? rawVal).trimmingCharacters(in: .whitespacesAndNewlines)
                guard !decoded.isEmpty else { continue }

                if ["destination", "daddr", "q", "query", "ll", "sll", "center"].contains(key) {
                    if let c = matchInlineCoord(decoded), ["destination", "daddr", "q", "query"].contains(key) {
                        return ParsedMapsDestination(
                            coordinates: c,
                            intermediateWaypoints: [],
                            queryText: decoded,
                            displayLabel: decoded
                        )
                    } else if ["destination", "daddr", "q", "query"].contains(key),
                              !decoded.lowercased().hasPrefix("http") {
                        queryCandidate = decoded
                        labelCandidate = decoded
                    }
                }
            }
        }

        // 2. /maps/dir/... segments and /maps/place/...
        var dirStops: [String] = []
        if let dirRange = decodedUrl.range(of: "/maps/dir/", options: .caseInsensitive) {
            let afterDir = String(decodedUrl[dirRange.upperBound...])
                .components(separatedBy: "?").first?
                .components(separatedBy: "#").first ?? ""
            for seg in afterDir.split(separator: "/") {
                let clean = String(seg).replacingOccurrences(of: "+", with: " ").trimmingCharacters(in: .whitespacesAndNewlines)
                if clean.isEmpty { continue }
                if clean.hasPrefix("@") || clean.hasPrefix("data=") || clean.hasPrefix("am=") { break }
                dirStops.append(clean)
            }
            if let lastStop = dirStops.last {
                for i in 0..<(dirStops.count - 1) {
                    if i == 0 { continue }
                    if let c = matchInlineCoord(dirStops[i]) { waypoints.append(c) }
                }
                if let lastCoord = matchInlineCoord(lastStop) {
                    return ParsedMapsDestination(
                        coordinates: lastCoord,
                        intermediateWaypoints: waypoints,
                        queryText: nil,
                        displayLabel: labelCandidate ?? String(format: "%.4f, %.4f", lastCoord.latitude, lastCoord.longitude)
                    )
                } else {
                    labelCandidate = lastStop
                    if queryCandidate == nil { queryCandidate = lastStop }
                }
            }
        } else if let placeRange = decodedUrl.range(of: "/maps/place/", options: .caseInsensitive) {
            let seg = String(decodedUrl[placeRange.upperBound...])
                .components(separatedBy: "/").first?
                .components(separatedBy: "?").first?
                .replacingOccurrences(of: "+", with: " ")
                .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            if !seg.isEmpty && !seg.hasPrefix("@") {
                labelCandidate = seg
                if queryCandidate == nil { queryCandidate = seg }
            }
        }

        // 3. Protobuf !3d<lat>!4d<lon> (LAST match is final destination)
        let protoMatches = matchAllProtoCoords(in: decodedUrl)
        if let destCoord = protoMatches.last {
            let intermediates: [NavGeoPoint]
            if protoMatches.count > 2 && dirStops.count > 2 {
                intermediates = Array(protoMatches[1..<(protoMatches.count - 1)])
            } else {
                intermediates = waypoints
            }
            return ParsedMapsDestination(
                coordinates: destCoord,
                intermediateWaypoints: intermediates,
                queryText: queryCandidate,
                displayLabel: labelCandidate ?? String(format: "%.4f, %.4f", destCoord.latitude, destCoord.longitude)
            )
        }

        // 4. @lat,lon fallback
        if let atCoord = matchAtCoord(in: decodedUrl) {
            return ParsedMapsDestination(
                coordinates: atCoord,
                intermediateWaypoints: waypoints,
                queryText: queryCandidate,
                displayLabel: labelCandidate ?? String(format: "%.4f, %.4f", atCoord.latitude, atCoord.longitude)
            )
        }

        let plain = queryCandidate ?? labelCandidate ?? (!trimmed.lowercased().hasPrefix("http") && trimmed.count >= 2 ? trimmed : nil)
        return ParsedMapsDestination(coordinates: nil, intermediateWaypoints: [], queryText: plain, displayLabel: plain)
    }

    static func parseOsrmRouteJson(
        _ data: Data,
        destinationName: String,
        destination: NavGeoPoint,
        waypoints: [NavGeoPoint],
        sourceUrl: String,
        language: AppLanguage
    ) -> ActiveConvoyRoute? {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              root["code"] as? String == "Ok",
              let routes = root["routes"] as? [[String: Any]],
              let first = routes.first else {
            return nil
        }

        let totalDist = (first["distance"] as? NSNumber)?.doubleValue ?? 0
        let totalDur = (first["duration"] as? NSNumber)?.doubleValue ?? 0
        let geom = first["geometry"] as? [String: Any]
        let coords = geom?["coordinates"] as? [[Any]] ?? []
        let polyline: [NavGeoPoint] = coords.compactMap { pair in
            guard pair.count >= 2,
                  let lon = (pair[0] as? NSNumber)?.doubleValue,
                  let lat = (pair[1] as? NSNumber)?.doubleValue else { return nil }
            return NavGeoPoint(latitude: lat, longitude: lon)
        }
        guard !polyline.isEmpty else { return nil }

        var parsedSteps: [NavRouteStep] = []
        let legs = first["legs"] as? [[String: Any]] ?? []
        for leg in legs {
            let steps = leg["steps"] as? [[String: Any]] ?? []
            for st in steps {
                let man = st["maneuver"] as? [String: Any] ?? [:]
                let mType = (man["type"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? "continue"
                let mMod = man["modifier"] as? String
                let locArr = man["location"] as? [Any]
                let lon = (locArr?.first as? NSNumber)?.doubleValue ?? destination.longitude
                let lat = (locArr?.count ?? 0 > 1 ? (locArr?[1] as? NSNumber)?.doubleValue : nil) ?? destination.latitude
                let road = (st["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
                let dist = (st["distance"] as? NSNumber)?.doubleValue ?? 0
                let dur = (st["duration"] as? NSNumber)?.doubleValue ?? 0
                parsedSteps.append(NavRouteStep(
                    instructionId: formatManeuverInstruction(type: mType, modifier: mMod, roadName: road, language: .indonesian),
                    instructionEn: formatManeuverInstruction(type: mType, modifier: mMod, roadName: road, language: .english),
                    maneuverType: mType,
                    maneuverModifier: mMod,
                    roadName: road,
                    distanceMeters: dist,
                    durationSeconds: dur,
                    location: NavGeoPoint(latitude: lat, longitude: lon)
                ))
            }
        }

        let firstStep = parsedSteps.first
        let firstInstr: String
        if let firstStep {
            firstInstr = language == .indonesian ? firstStep.instructionId : firstStep.instructionEn
        } else {
            firstInstr = language == .indonesian ? "Menuju \(destinationName)" : "Head toward \(destinationName)"
        }

        return ActiveConvoyRoute(
            destinationName: destinationName,
            destination: destination,
            waypoints: waypoints,
            polyline: polyline,
            steps: parsedSteps,
            currentStepIndex: 0,
            nextInstruction: firstInstr,
            nextManeuverType: firstStep?.maneuverType ?? "depart",
            nextManeuverModifier: firstStep?.maneuverModifier,
            distanceToNextTurnMeters: firstStep?.distanceMeters ?? totalDist,
            remainingDistanceMeters: totalDist,
            remainingDurationSeconds: totalDur,
            isOfflineFallback: false,
            arrived: false,
            sourceUrl: sourceUrl
        )
    }

    static func parsePhotonSearchJson(_ data: Data, origin: NavGeoPoint? = nil) -> [PlaceSearchResult] {
        guard let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let features = root["features"] as? [[String: Any]] else {
            return []
        }
        var results: [PlaceSearchResult] = []
        var seen = Set<String>()
        for feat in features {
            guard let geom = feat["geometry"] as? [String: Any],
                  let coords = geom["coordinates"] as? [Any],
                  coords.count >= 2,
                  let lon = (coords[0] as? NSNumber)?.doubleValue,
                  let lat = (coords[1] as? NSNumber)?.doubleValue,
                  isValidCoord(lat: lat, lon: lon) else { continue }
            let props = feat["properties"] as? [String: Any] ?? [:]
            let rawName = (props["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let street = (props["street"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let city = ((props["city"] as? String) ?? (props["county"] as? String) ?? (props["district"] as? String) ?? "")
                .trimmingCharacters(in: .whitespacesAndNewlines)
            let state = (props["state"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let country = (props["country"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)

            let name: String = !rawName.isEmpty ? rawName : (!street.isEmpty ? street : (!city.isEmpty ? city : String(format: "%.4f, %.4f", lat, lon)))
            var subParts: [String] = []
            for candidate in [street, city, state, country] {
                if !candidate.isEmpty && candidate.lowercased() != name.lowercased() && !subParts.contains(candidate) {
                    subParts.append(candidate)
                }
            }
            let key = "\(name.lowercased())|\(Int(lat * 1000))|\(Int(lon * 1000))"
            guard seen.insert(key).inserted else { continue }
            let pt = NavGeoPoint(latitude: lat, longitude: lon)
            let dist = origin.map { GeoMath.haversineMeters(lat1: $0.latitude, lon1: $0.longitude, lat2: lat, lon2: lon) }
            results.append(PlaceSearchResult(name: name, subtitle: subParts.prefix(3).joined(separator: ", "), point: pt, distanceMeters: dist))
            if results.count >= 6 { break }
        }
        return results
    }

    static func parseNominatimSearchListJson(_ data: Data, origin: NavGeoPoint? = nil) -> [PlaceSearchResult] {
        guard let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]] else {
            return []
        }
        var results: [PlaceSearchResult] = []
        var seen = Set<String>()
        for obj in arr {
            let lat = (obj["lat"] as? String).flatMap(Double.init) ?? (obj["lat"] as? NSNumber)?.doubleValue
            let lon = (obj["lon"] as? String).flatMap(Double.init) ?? (obj["lon"] as? NSNumber)?.doubleValue
            guard let lat, let lon, isValidCoord(lat: lat, lon: lon) else { continue }
            let display = obj["display_name"] as? String ?? ""
            let parts = display.split(separator: ",").map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }.filter { !$0.isEmpty }
            let rawName = (obj["name"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let name = !rawName.isEmpty ? rawName : (parts.first ?? String(format: "%.4f, %.4f", lat, lon))
            let subtitle = parts.filter { $0.lowercased() != name.lowercased() }.prefix(3).joined(separator: ", ")
            let key = "\(name.lowercased())|\(Int(lat * 1000))|\(Int(lon * 1000))"
            guard seen.insert(key).inserted else { continue }
            let pt = NavGeoPoint(latitude: lat, longitude: lon)
            let dist = origin.map { GeoMath.haversineMeters(lat1: $0.latitude, lon1: $0.longitude, lat2: lat, lon2: lon) }
            results.append(PlaceSearchResult(name: name, subtitle: subtitle, point: pt, distanceMeters: dist))
            if results.count >= 6 { break }
        }
        return results
    }

    static func formatManeuverInstruction(
        type: String,
        modifier: String?,
        roadName: String,
        language: AppLanguage
    ) -> String {
        let cleanRoad = roadName.trimmingCharacters(in: .whitespacesAndNewlines)
        let modId: String = {
            switch modifier {
            case "left": return "kiri"
            case "sharp left": return "tajam ke kiri"
            case "slight left": return "sedikit ke kiri"
            case "right": return "kanan"
            case "sharp right": return "tajam ke kanan"
            case "slight right": return "sedikit ke kanan"
            case "uturn": return "putar balik"
            case "straight": return "lurus"
            default: return ""
            }
        }()
        let modEn: String = {
            switch modifier {
            case "left": return "left"
            case "sharp left": return "sharp left"
            case "slight left": return "slight left"
            case "right": return "right"
            case "sharp right": return "sharp right"
            case "slight right": return "slight right"
            case "uturn": return "U-turn"
            case "straight": return "straight"
            default: return ""
            }
        }()

        if language == .indonesian {
            let base: String
            switch type {
            case "arrive": base = "Tiba di tujuan"
            case "depart": base = modId.isEmpty ? "Mulai ikuti rute" : "Mulai jalan (\(modId))"
            case "roundabout", "rotary": base = "Masuk bundaran"
            case "exit roundabout", "exit rotary": base = modId.isEmpty ? "Keluar bundaran" : "Keluar bundaran ke \(modId)"
            case "fork": base = modId.contains("kiri") ? "Ambil jalur kiri" : "Ambil jalur kanan"
            case "off ramp": base = modId.isEmpty ? "Keluar jalur" : "Keluar jalur ke \(modId)"
            case "merge": base = "Gabung ke lajur utama"
            case "turn", "end of road", "new name", "continue":
                if modifier == "uturn" { base = "Putar balik" }
                else if modId == "lurus" { base = "Lurus terus" }
                else if !modId.isEmpty { base = "Belok \(modId)" }
                else { base = "Ikuti jalan" }
            default: base = modId.isEmpty ? "Lurus ikuti jalur" : "Arah \(modId)"
            }
            return (!cleanRoad.isEmpty && type != "arrive") ? "\(base) • \(cleanRoad)" : base
        } else {
            let base: String
            switch type {
            case "arrive": base = "Arrive at destination"
            case "depart": base = modEn.isEmpty ? "Start route" : "Start heading (\(modEn))"
            case "roundabout", "rotary": base = "Enter roundabout"
            case "exit roundabout", "exit rotary": base = "Exit roundabout"
            case "fork": base = modEn.contains("left") ? "Keep left at fork" : "Keep right at fork"
            case "off ramp": base = modEn.isEmpty ? "Take exit" : "Take exit (\(modEn))"
            case "merge": base = "Merge onto main road"
            case "turn", "end of road", "new name", "continue":
                if modifier == "uturn" { base = "Make a U-turn" }
                else if modEn == "straight" { base = "Continue straight" }
                else if !modEn.isEmpty { base = "Turn \(modEn)" }
                else { base = "Continue on road" }
            default: base = modEn.isEmpty ? "Continue ahead" : "Head \(modEn)"
            }
            return (!cleanRoad.isEmpty && type != "arrive") ? "\(base) • \(cleanRoad)" : base
        }
    }

    // MARK: - Regex helpers
    private static func matchRawCoord(_ text: String) -> NavGeoPoint? {
        guard let regex = try? NSRegularExpression(pattern: #"^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$"#) else { return nil }
        let ns = text as NSString
        guard let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)),
              let lat = Double(ns.substring(with: m.range(at: 1))),
              let lon = Double(ns.substring(with: m.range(at: 2))),
              isValidCoord(lat: lat, lon: lon) else { return nil }
        return NavGeoPoint(latitude: lat, longitude: lon)
    }

    private static func matchInlineCoord(_ text: String) -> NavGeoPoint? {
        guard let regex = try? NSRegularExpression(pattern: #"(-?\d{1,2}\.\d{3,})\s*,\s*(-?\d{1,3}\.\d{3,})"#) else { return nil }
        let ns = text as NSString
        guard let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)),
              let lat = Double(ns.substring(with: m.range(at: 1))),
              let lon = Double(ns.substring(with: m.range(at: 2))),
              isValidCoord(lat: lat, lon: lon) else { return nil }
        return NavGeoPoint(latitude: lat, longitude: lon)
    }

    private static func matchAllProtoCoords(in text: String) -> [NavGeoPoint] {
        guard let regex = try? NSRegularExpression(pattern: #"!3d(-?\d{1,2}\.\d+)!4d(-?\d{1,3}\.\d+)"#) else { return [] }
        let ns = text as NSString
        return regex.matches(in: text, range: NSRange(location: 0, length: ns.length)).compactMap { m in
            guard let lat = Double(ns.substring(with: m.range(at: 1))),
                  let lon = Double(ns.substring(with: m.range(at: 2))),
                  isValidCoord(lat: lat, lon: lon) else { return nil }
            return NavGeoPoint(latitude: lat, longitude: lon)
        }
    }

    private static func matchAtCoord(in text: String) -> NavGeoPoint? {
        guard let regex = try? NSRegularExpression(pattern: #"@(-?\d{1,2}\.\d+),(-?\d{1,3}\.\d+)"#) else { return nil }
        let ns = text as NSString
        guard let m = regex.firstMatch(in: text, range: NSRange(location: 0, length: ns.length)),
              let lat = Double(ns.substring(with: m.range(at: 1))),
              let lon = Double(ns.substring(with: m.range(at: 2))),
              isValidCoord(lat: lat, lon: lon) else { return nil }
        return NavGeoPoint(latitude: lat, longitude: lon)
    }
}

final class ConvoyRouteEngine {
    private(set) var activeRoute: ActiveConvoyRoute? = nil
    private var announcedFarSteps = Set<Int>()
    private var announcedNearSteps = Set<Int>()
    private var announcedArrival = false
    private var lastRerouteRequestMs: Int64 = 0
    private var triedRoadUpgradeAfterFix = false

    func clearRoute() {
        activeRoute = nil
        announcedFarSteps.removeAll()
        announcedNearSteps.removeAll()
        announcedArrival = false
        lastRerouteRequestMs = 0
        triedRoadUpgradeAfterFix = false
    }

    func buildRouteFromDestination(
        destLat: Double,
        destLon: Double,
        destName: String,
        waypoints: [NavGeoPoint],
        sourceUrl: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage,
        completion: @escaping (ActiveConvoyRoute) -> Void
    ) {
        DispatchQueue.global(qos: .userInitiated).async {
            let finalDest = NavGeoPoint(latitude: destLat, longitude: destLon)
            let cleaned = destName.trimmingCharacters(in: .whitespacesAndNewlines)
            let finalName = cleaned.isEmpty ? String(format: "%.4f, %.4f", destLat, destLon) : cleaned
            let built = self.buildRouteInternalSync(
                destination: finalDest,
                finalName: finalName,
                waypoints: waypoints,
                sourceUrl: sourceUrl,
                originLat: originLat,
                originLon: originLon,
                language: language
            )
            completion(built)
        }
    }

    private func buildRouteInternalSync(
        destination: NavGeoPoint,
        finalName: String,
        waypoints: [NavGeoPoint],
        sourceUrl: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage
    ) -> ActiveConvoyRoute {
        let hasOrigin = originLat != nil && originLon != nil &&
            ConvoyRouteParser.isValidCoord(lat: originLat!, lon: originLon!)

        if hasOrigin, let oLat = originLat, let oLon = originLon {
            if let osrm = fetchOsrmSync(
                origin: NavGeoPoint(latitude: oLat, longitude: oLon),
                waypoints: waypoints,
                destination: destination,
                destName: finalName,
                sourceUrl: sourceUrl,
                language: language
            ) {
                activeRoute = osrm
                announcedFarSteps.removeAll()
                announcedNearSteps.removeAll()
                announcedArrival = false
                triedRoadUpgradeAfterFix = true
                return osrm
            }
        }

        var fallbackPoly: [NavGeoPoint] = []
        if hasOrigin, let oLat = originLat, let oLon = originLon {
            fallbackPoly.append(NavGeoPoint(latitude: oLat, longitude: oLon))
        }
        fallbackPoly.append(contentsOf: waypoints)
        fallbackPoly.append(destination)
        let directDist = (hasOrigin && originLat != nil && originLon != nil)
            ? GeoMath.haversineMeters(lat1: originLat!, lon1: originLon!, lat2: destination.latitude, lon2: destination.longitude)
            : 0
        let instr = language == .indonesian ? "Menuju \(finalName)" : "Head toward \(finalName)"
        let fallback = ActiveConvoyRoute(
            destinationName: finalName,
            destination: destination,
            waypoints: waypoints,
            polyline: fallbackPoly,
            steps: [],
            currentStepIndex: 0,
            nextInstruction: instr,
            nextManeuverType: "straight",
            nextManeuverModifier: nil,
            distanceToNextTurnMeters: directDist,
            remainingDistanceMeters: directDist,
            remainingDurationSeconds: directDist > 0 ? directDist / 13.5 : 0,
            isOfflineFallback: true,
            arrived: false,
            sourceUrl: sourceUrl
        )
        activeRoute = fallback
        announcedFarSteps.removeAll()
        announcedNearSteps.removeAll()
        announcedArrival = false
        triedRoadUpgradeAfterFix = hasOrigin
        return fallback
    }

    func resolveAndBuildRoute(
        rawInput: String,
        originLat: Double?,
        originLon: Double?,
        language: AppLanguage,
        completion: @escaping (Result<ActiveConvoyRoute, Error>) -> Void
    ) {
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            completion(.failure(NSError(domain: "ConvoyRoute", code: 1)))
            return
        }

        DispatchQueue.global(qos: .userInitiated).async {
            let initialUrl = ConvoyRouteParser.extractFirstUrl(from: trimmed)
            var resolvedUrl = initialUrl ?? trimmed
            if let initialUrl, ConvoyRouteParser.isShortGoogleMapsUrl(initialUrl) {
                resolvedUrl = self.expandShortUrlSync(initialUrl)
            }

            let parsed = ConvoyRouteParser.parseGoogleMapsUrl(resolvedUrl)
            var destination = parsed.coordinates
            var destLabel = parsed.displayLabel ?? parsed.queryText

            if destination == nil, let q = parsed.queryText, !q.isEmpty {
                if let geo = self.geocodeNominatimSync(q) {
                    destination = geo.0
                    if destLabel == nil || destLabel == q {
                        destLabel = geo.1
                    }
                }
            }

            guard let finalDest = destination else {
                completion(.failure(NSError(domain: "ConvoyRoute", code: 2)))
                return
            }

            let finalName = (destLabel?.isEmpty == false ? destLabel! : String(format: "%.4f, %.4f", finalDest.latitude, finalDest.longitude))
            let built = self.buildRouteInternalSync(
                destination: finalDest,
                finalName: finalName,
                waypoints: parsed.intermediateWaypoints,
                sourceUrl: resolvedUrl,
                originLat: originLat,
                originLon: originLon,
                language: language
            )
            completion(.success(built))
        }
    }

    func evaluateProgress(fix: LocalGpsFix, language: AppLanguage) -> NavProgressUpdate? {
        guard let current = activeRoute else { return nil }
        let distToDest = GeoMath.haversineMeters(
            lat1: fix.latitude, lon1: fix.longitude,
            lat2: current.destination.latitude, lon2: current.destination.longitude
        )

        if distToDest <= 35.0 {
            let arrivedText = language == .indonesian
                ? "Tiba di \(current.destinationName)"
                : "Arrived at \(current.destinationName)"
            let updated = ActiveConvoyRoute(
                destinationName: current.destinationName,
                destination: current.destination,
                waypoints: current.waypoints,
                polyline: current.polyline,
                steps: current.steps,
                currentStepIndex: current.currentStepIndex,
                nextInstruction: arrivedText,
                nextManeuverType: "arrive",
                nextManeuverModifier: nil,
                distanceToNextTurnMeters: 0,
                remainingDistanceMeters: distToDest,
                remainingDurationSeconds: 0,
                isOfflineFallback: current.isOfflineFallback,
                arrived: true,
                sourceUrl: current.sourceUrl
            )
            activeRoute = updated
            var cue: String? = nil
            if !announcedArrival {
                announcedArrival = true
                cue = arrivedText
            }
            return NavProgressUpdate(route: updated, voiceCueToSpeak: cue, needsReroute: false)
        }

        if current.steps.isEmpty {
            let spd = max(8.0, Double(fix.speedKmh) / 3.6)
            let shouldFetchRoad = !triedRoadUpgradeAfterFix
            if shouldFetchRoad {
                triedRoadUpgradeAfterFix = true
            }
            let updated = ActiveConvoyRoute(
                destinationName: current.destinationName,
                destination: current.destination,
                waypoints: current.waypoints,
                polyline: current.polyline,
                steps: [],
                currentStepIndex: 0,
                nextInstruction: current.nextInstruction,
                nextManeuverType: "straight",
                nextManeuverModifier: nil,
                distanceToNextTurnMeters: distToDest,
                remainingDistanceMeters: distToDest,
                remainingDurationSeconds: distToDest / spd,
                isOfflineFallback: current.isOfflineFallback,
                arrived: false,
                sourceUrl: current.sourceUrl
            )
            activeRoute = updated
            return NavProgressUpdate(route: updated, voiceCueToSpeak: nil, needsReroute: shouldFetchRoad)
        }

        var stepIdx = min(max(0, current.currentStepIndex), current.steps.count - 1)
        while stepIdx < current.steps.count - 1 {
            let currLoc = current.steps[stepIdx].location
            let nextLoc = current.steps[stepIdx + 1].location
            let dCurr = GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: currLoc.latitude, lon2: currLoc.longitude)
            let dNext = GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: nextLoc.latitude, lon2: nextLoc.longitude)
            if dNext < 45.0 || (stepIdx == 0 && dCurr > 80.0 && dNext < current.steps[stepIdx].distanceMeters) {
                stepIdx += 1
            } else {
                break
            }
        }

        let targetStep = (stepIdx + 1 < current.steps.count) ? current.steps[stepIdx + 1] : current.steps[stepIdx]
        let distToTurn = GeoMath.haversineMeters(
            lat1: fix.latitude, lon1: fix.longitude,
            lat2: targetStep.location.latitude, lon2: targetStep.location.longitude
        )

        var tailDist = distToTurn
        var tailDur = targetStep.durationSeconds
        for i in (stepIdx + 1)..<current.steps.count {
            tailDist += current.steps[i].distanceMeters
            tailDur += current.steps[i].durationSeconds
        }

        let instr = language == .indonesian ? targetStep.instructionId : targetStep.instructionEn
        var cue: String? = nil
        let key = stepIdx + 1
        if (120.0...280.0).contains(distToTurn) && !announcedFarSteps.contains(key) {
            announcedFarSteps.insert(key)
            cue = language == .indonesian ? "\(Int(distToTurn)) meter lagi, \(instr)" : "In \(Int(distToTurn)) meters, \(instr)"
        } else if distToTurn <= 65.0 && !announcedNearSteps.contains(key) {
            announcedNearSteps.insert(key)
            cue = instr
        }

        var minPolyDist = Double.greatestFiniteMagnitude
        for pt in current.polyline {
            let d = GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: pt.latitude, lon2: pt.longitude)
            if d < minPolyDist { minPolyDist = d }
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000.0)
        let shouldReroute = !current.isOfflineFallback && minPolyDist > 145.0 && (nowMs - lastRerouteRequestMs) > 35_000
        if shouldReroute {
            lastRerouteRequestMs = nowMs
        }

        let updated = ActiveConvoyRoute(
            destinationName: current.destinationName,
            destination: current.destination,
            waypoints: current.waypoints,
            polyline: current.polyline,
            steps: current.steps,
            currentStepIndex: stepIdx,
            nextInstruction: instr,
            nextManeuverType: targetStep.maneuverType,
            nextManeuverModifier: targetStep.maneuverModifier,
            distanceToNextTurnMeters: distToTurn,
            remainingDistanceMeters: max(distToDest, tailDist),
            remainingDurationSeconds: tailDur,
            isOfflineFallback: current.isOfflineFallback,
            arrived: false,
            sourceUrl: current.sourceUrl
        )
        activeRoute = updated
        return NavProgressUpdate(route: updated, voiceCueToSpeak: cue, needsReroute: shouldReroute)
    }

    // MARK: - Sync HTTP Helpers (called on background DispatchQueue)
    private final class RedirectBlocker: NSObject, URLSessionTaskDelegate {
        func urlSession(
            _ session: URLSession,
            task: URLSessionTask,
            willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest,
            completionHandler: @escaping (URLRequest?) -> Void
        ) {
            completionHandler(nil)
        }
    }

    private func expandShortUrlSync(_ shortUrl: String) -> String {
        var current = shortUrl
        let delegate = RedirectBlocker()
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 5
        let session = URLSession(configuration: config, delegate: delegate, delegateQueue: nil)
        defer { session.invalidateAndCancel() }

        for _ in 0..<6 {
            guard let url = URL(string: current) else { break }
            var req = URLRequest(url: url)
            req.setValue("Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 Mobile/15E148", forHTTPHeaderField: "User-Agent")

            let sem = DispatchSemaphore(value: 0)
            var nextLoc: String? = nil
            var bodyStr: String? = nil
            session.dataTask(with: req) { data, resp, _ in
                if let http = resp as? HTTPURLResponse {
                    nextLoc = http.allHeaderFields["Location"] as? String
                        ?? http.allHeaderFields["location"] as? String
                }
                if let data {
                    bodyStr = String(data: data, encoding: .utf8)
                }
                sem.signal()
            }.resume()
            _ = sem.wait(timeout: .now() + 5.5)

            if let loc = nextLoc, !loc.isEmpty, let resolved = URL(string: loc, relativeTo: url)?.absoluteString {
                current = resolved
                if !ConvoyRouteParser.isShortGoogleMapsUrl(current) &&
                    (current.contains("/maps/") || current.contains("!3d") || current.contains("@")) {
                    return current
                }
            } else {
                if let body = bodyStr,
                   let regex = try? NSRegularExpression(pattern: #"https://(www\.)?google\.[^\"'\s<>]+/maps/[^\"'\s<>]+"#) {
                    let ns = body as NSString
                    if let m = regex.firstMatch(in: body, range: NSRange(location: 0, length: ns.length)) {
                        let found = ns.substring(with: m.range)
                            .replacingOccurrences(of: "\\u0026", with: "&")
                            .replacingOccurrences(of: "&amp;", with: "&")
                        return found
                    }
                }
                break
            }
        }
        return current
    }

    func searchPlaces(query: String, origin: NavGeoPoint?, completion: @escaping ([PlaceSearchResult]) -> Void) {
        let clean = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard clean.count >= 2 else {
            completion([])
            return
        }
        DispatchQueue.global(qos: .userInitiated).async {
            let photon = self.searchPhotonSync(clean, origin: origin)
            if !photon.isEmpty {
                completion(photon)
                return
            }
            completion(self.searchNominatimListSync(clean, origin: origin))
        }
    }

    private func searchPhotonSync(_ query: String, origin: NavGeoPoint?) -> [PlaceSearchResult] {
        guard let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) else { return [] }
        let bias = origin.map { "&lat=\($0.latitude)&lon=\($0.longitude)" } ?? ""
        guard let url = URL(string: "https://photon.komoot.io/api/?q=\(enc)&limit=6\(bias)") else { return [] }
        var req = URLRequest(url: url, timeoutInterval: 5)
        req.setValue("KONVOX-Touring-iOS/2.0 (offline-mesh)", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var resData: Data? = nil
        URLSession.shared.dataTask(with: req) { data, resp, _ in
            if (resp as? HTTPURLResponse)?.statusCode == 200 { resData = data }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 5.5)
        guard let data = resData else { return [] }
        return ConvoyRouteParser.parsePhotonSearchJson(data, origin: origin)
    }

    private func searchNominatimListSync(_ query: String, origin: NavGeoPoint?) -> [PlaceSearchResult] {
        guard let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "https://nominatim.openstreetmap.org/search?q=\(enc)&format=json&limit=6&countrycodes=id") else {
            return []
        }
        var req = URLRequest(url: url, timeoutInterval: 6)
        req.setValue("KONVOX-Touring-iOS/2.0 (offline-mesh)", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var resData: Data? = nil
        URLSession.shared.dataTask(with: req) { data, resp, _ in
            if (resp as? HTTPURLResponse)?.statusCode == 200 { resData = data }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 6.5)
        guard let data = resData else { return [] }
        return ConvoyRouteParser.parseNominatimSearchListJson(data, origin: origin)
    }

    private func geocodeNominatimSync(_ query: String) -> (NavGeoPoint, String)? {
        guard let enc = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed),
              let url = URL(string: "https://nominatim.openstreetmap.org/search?q=\(enc)&format=json&limit=1") else {
            return nil
        }
        var req = URLRequest(url: url, timeoutInterval: 6)
        req.setValue("KONVOX-Touring-iOS/2.0 (offline-mesh)", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var resData: Data? = nil
        URLSession.shared.dataTask(with: req) { data, resp, _ in
            if (resp as? HTTPURLResponse)?.statusCode == 200 {
                resData = data
            }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 6.5)

        guard let data = resData,
              let arr = try? JSONSerialization.jsonObject(with: data) as? [[String: Any]],
              let first = arr.first else { return nil }
        let lat = (first["lat"] as? String).flatMap(Double.init) ?? (first["lat"] as? NSNumber)?.doubleValue
        let lon = (first["lon"] as? String).flatMap(Double.init) ?? (first["lon"] as? NSNumber)?.doubleValue
        guard let lat, let lon, ConvoyRouteParser.isValidCoord(lat: lat, lon: lon) else { return nil }
        let name = (first["name"] as? String).flatMap { $0.isEmpty ? nil : $0 }
            ?? (first["display_name"] as? String)?.components(separatedBy: ",").first?.trimmingCharacters(in: .whitespacesAndNewlines)
            ?? String(format: "%.4f, %.4f", lat, lon)
        return (NavGeoPoint(latitude: lat, longitude: lon), name)
    }

    private func fetchOsrmSync(
        origin: NavGeoPoint,
        waypoints: [NavGeoPoint],
        destination: NavGeoPoint,
        destName: String,
        sourceUrl: String,
        language: AppLanguage
    ) -> ActiveConvoyRoute? {
        var stops = [origin]
        stops.append(contentsOf: waypoints.prefix(4))
        stops.append(destination)
        let coordStr = stops.map { "\($0.longitude),\($0.latitude)" }.joined(separator: ";")
        guard let url = URL(string: "https://router.project-osrm.org/route/v1/driving/\(coordStr)?overview=full&geometries=geojson&steps=true") else {
            return nil
        }
        var req = URLRequest(url: url, timeoutInterval: 7)
        req.setValue("KONVOX-Touring-iOS/2.0", forHTTPHeaderField: "User-Agent")
        let sem = DispatchSemaphore(value: 0)
        var resData: Data? = nil
        URLSession.shared.dataTask(with: req) { data, resp, _ in
            if (resp as? HTTPURLResponse)?.statusCode == 200 {
                resData = data
            }
            sem.signal()
        }.resume()
        _ = sem.wait(timeout: .now() + 7.5)

        guard let data = resData else { return nil }
        return ConvoyRouteParser.parseOsrmRouteJson(
            data,
            destinationName: destName,
            destination: destination,
            waypoints: waypoints,
            sourceUrl: sourceUrl,
            language: language
        )
    }
}
