import Combine
import CoreLocation
import Foundation

final class ConvoyLocationEngine: NSObject, CLLocationManagerDelegate {
    static let movingBroadcastIntervalMs: Int64 = 2_500
    static let stationaryBroadcastIntervalMs: Int64 = 8_000
    static let minDisplacementM: Double = 12.0

    @Published private(set) var latestFix: LocalGpsFix?

    private let manager = CLLocationManager()
    private let onFixUpdated: (LocalGpsFix) -> Void
    private let onBroadcastDue: (LocalGpsFix) -> Void

    private var isStarted = false
    private var lastBroadcastMs: Int64 = 0
    private var lastBroadcastLat: Double = 0
    private var lastBroadcastLon: Double = 0

    init(
        onFixUpdated: @escaping (LocalGpsFix) -> Void,
        onBroadcastDue: @escaping (LocalGpsFix) -> Void
    ) {
        self.onFixUpdated = onFixUpdated
        self.onBroadcastDue = onBroadcastDue
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBestForNavigation
        manager.activityType = .automotiveNavigation
        manager.distanceFilter = 4
        manager.pausesLocationUpdatesAutomatically = false
    }

    func requestPermissionIfNeeded() {
        let status = manager.authorizationStatus
        if status == .notDetermined {
            manager.requestWhenInUseAuthorization()
        }
    }

    func start() {
        guard !isStarted else { return }
        requestPermissionIfNeeded()
        isStarted = true
        manager.allowsBackgroundLocationUpdates = true
        manager.startUpdatingLocation()
    }

    func stop() {
        guard isStarted else { return }
        isStarted = false
        manager.stopUpdatingLocation()
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let loc = locations.last, loc.horizontalAccuracy >= 0 else { return }
        let nowMs = OpusCodecEngine.currentTimeMs()
        let prev = latestFix
        let speedKmh = loc.speed >= 0 ? min(280.0, loc.speed * 3.6) : 0.0
        let heading: Double = {
            if loc.course >= 0 { return loc.course }
            if let prev,
               GeoMath.haversineMeters(lat1: prev.latitude, lon1: prev.longitude, lat2: loc.coordinate.latitude, lon2: loc.coordinate.longitude) >= 4.0 {
                return GeoMath.initialBearingDeg(lat1: prev.latitude, lon1: prev.longitude, lat2: loc.coordinate.latitude, lon2: loc.coordinate.longitude)
            }
            return prev?.headingDeg ?? 0
        }()

        let fix = LocalGpsFix(
            latitude: loc.coordinate.latitude,
            longitude: loc.coordinate.longitude,
            speedKmh: speedKmh,
            headingDeg: heading,
            altitudeMeters: Int(loc.altitude.rounded()),
            accuracyMeters: max(1, Int(loc.horizontalAccuracy.rounded())),
            timestampMs: nowMs
        )
        DispatchQueue.main.async { self.latestFix = fix }
        onFixUpdated(fix)

        let interval = speedKmh >= 8.0 ? Self.movingBroadcastIntervalMs : Self.stationaryBroadcastIntervalMs
        let moved = lastBroadcastMs == 0 ? 999.0 : GeoMath.haversineMeters(
            lat1: lastBroadcastLat, lon1: lastBroadcastLon,
            lat2: fix.latitude, lon2: fix.longitude
        )
        if nowMs - lastBroadcastMs >= interval || moved >= Self.minDisplacementM {
            lastBroadcastMs = nowMs
            lastBroadcastLat = fix.latitude
            lastBroadcastLon = fix.longitude
            onBroadcastDue(fix)
        }
    }
}
