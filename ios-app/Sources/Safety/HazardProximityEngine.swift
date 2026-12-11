import Foundation

/// Evaluates active road hazards against the rider's current GPS position & heading,
/// firing a helmet TTS warning once within 85m on a matching heading (±65 deg).
final class HazardProximityEngine {
    private let localNodeId: String
    private let alertRadiusMeters: Double
    private let maxHeadingDiffDeg: Double
    private let lock = NSLock()
    private var waypointsById: [Int: ConvoyWaypoint] = [:]
    private var announcedIds = Set<Int>()

    init(localNodeId: String, alertRadiusMeters: Double = 85.0, maxHeadingDiffDeg: Double = 65.0) {
        self.localNodeId = localNodeId.lowercased()
        self.alertRadiusMeters = alertRadiusMeters
        self.maxHeadingDiffDeg = maxHeadingDiffDeg
    }

    @discardableResult
    func addOrUpdateWaypoint(
        _ waypoint: ConvoyWaypoint,
        nowEpochSec: Int64 = Int64(Date().timeIntervalSince1970)
    ) -> [ConvoyWaypoint] {
        lock.lock()
        if let nearbyKey = waypointsById.first(where: { key, existing in
            key != waypoint.waypointId &&
                existing.category == waypoint.category &&
                GeoMath.haversineMeters(
                    lat1: existing.latitude, lon1: existing.longitude,
                    lat2: waypoint.latitude, lon2: waypoint.longitude
                ) <= 40.0
        })?.key, var existing = waypointsById[nearbyKey] {
            existing = ConvoyWaypoint(
                waypointId: existing.waypointId,
                originNodeId: existing.originNodeId,
                senderName: existing.senderName,
                category: existing.category,
                latitude: existing.latitude,
                longitude: existing.longitude,
                headingDeg: existing.headingDeg,
                ttlMinutes: max(existing.ttlMinutes, waypoint.ttlMinutes),
                createdAtEpochSec: max(existing.createdAtEpochSec, waypoint.createdAtEpochSec),
                label: existing.label,
                confirmCount: existing.confirmCount + 1
            )
            waypointsById[nearbyKey] = existing
        } else {
            waypointsById[waypoint.waypointId] = waypoint
        }
        let active = pruneExpiredLocked(nowEpochSec: nowEpochSec)
        lock.unlock()
        return active
    }

    func snapshotActive(nowEpochSec: Int64 = Int64(Date().timeIntervalSince1970)) -> [ConvoyWaypoint] {
        lock.lock()
        let active = pruneExpiredLocked(nowEpochSec: nowEpochSec)
        lock.unlock()
        return active
    }

    func evaluateFix(
        _ fix: LocalGpsFix,
        nowEpochSec: Int64? = nil,
        onApproachingHazard: (ConvoyWaypoint, Double) -> Void
    ) {
        let nowSec = nowEpochSec ?? (fix.timestampMs / 1000)
        lock.lock()
        let active = pruneExpiredLocked(nowEpochSec: nowSec)
        var pendingCallbacks: [(ConvoyWaypoint, Double)] = []
        for wp in active {
            guard wp.category.isHazard else { continue }
            guard wp.originNodeId.lowercased() != localNodeId else { continue }
            guard !announcedIds.contains(wp.waypointId) else { continue }

            let dist = GeoMath.haversineMeters(
                lat1: fix.latitude, lon1: fix.longitude,
                lat2: wp.latitude, lon2: wp.longitude
            )
            if dist <= alertRadiusMeters {
                let headingOk: Bool
                if fix.speedKmh < 5.0 || wp.headingDeg == nil {
                    headingOk = true
                } else if let wpHeading = wp.headingDeg {
                    headingOk = GeoMath.smallestAngleDiffDeg(fix.headingDeg, wpHeading) <= maxHeadingDiffDeg
                } else {
                    headingOk = true
                }
                if headingOk {
                    announcedIds.insert(wp.waypointId)
                    pendingCallbacks.append((wp, dist))
                }
            }
        }
        lock.unlock()

        for (wp, dist) in pendingCallbacks {
            onApproachingHazard(wp, dist)
        }
    }

    func clear() {
        lock.lock()
        waypointsById.removeAll()
        announcedIds.removeAll()
        lock.unlock()
    }

    private func pruneExpiredLocked(nowEpochSec: Int64) -> [ConvoyWaypoint] {
        waypointsById = waypointsById.filter { _, wp in
            nowEpochSec <= wp.createdAtEpochSec + Int64(wp.ttlMinutes * 60)
        }
        return Array(waypointsById.values).sorted { $0.createdAtEpochSec > $1.createdAtEpochSec }
    }
}
