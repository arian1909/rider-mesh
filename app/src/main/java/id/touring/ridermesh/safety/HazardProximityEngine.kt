package id.touring.ridermesh.safety

import id.touring.ridermesh.model.ConvoyWaypoint
import id.touring.ridermesh.model.LocalGpsFix
import id.touring.ridermesh.navigation.GeoMath

/**
 * Evaluates active road hazards against the rider's current GPS position & heading,
 * triggering a helmet TTS cue once when approaching within 85m on a matching heading (±65 deg).
 */
class HazardProximityEngine(
    private val localNodeId: String,
    private val alertRadiusMeters: Double = 85.0,
    private val maxHeadingDiffDeg: Double = 65.0
) {
    private val waypointsById = LinkedHashMap<Int, ConvoyWaypoint>()
    private val announcedIds = HashSet<Int>()

    @Synchronized
    fun addOrUpdateWaypoint(
        waypoint: ConvoyWaypoint,
        nowEpochSec: Long = System.currentTimeMillis() / 1000L
    ): List<ConvoyWaypoint> {
        // Auto-merge nearby duplicate hazard/waypoint reports (< 40m, same category)
        val nearbyEntry = waypointsById.entries.firstOrNull { (id, existing) ->
            id != waypoint.waypointId &&
                existing.category == waypoint.category &&
                GeoMath.haversineMeters(
                    existing.latitude, existing.longitude,
                    waypoint.latitude, waypoint.longitude
                ) <= 40.0
        }
        if (nearbyEntry != null) {
            val existing = nearbyEntry.value
            waypointsById[nearbyEntry.key] = existing.copy(
                createdAtEpochSec = maxOf(existing.createdAtEpochSec, waypoint.createdAtEpochSec),
                confirmCount = existing.confirmCount + 1
            )
        } else {
            waypointsById[waypoint.waypointId] = waypoint
        }
        return snapshotActive(nowEpochSec)
    }

    @Synchronized
    fun snapshotActive(nowEpochSec: Long = System.currentTimeMillis() / 1000L): List<ConvoyWaypoint> {
        val it = waypointsById.entries.iterator()
        while (it.hasNext()) {
            val wp = it.next().value
            val expiresAt = wp.createdAtEpochSec + (wp.ttlMinutes * 60L)
            if (nowEpochSec > expiresAt) {
                it.remove()
            }
        }
        return waypointsById.values.toList()
    }

    @Synchronized
    fun evaluateFix(
        fix: LocalGpsFix,
        nowEpochSec: Long = fix.timestampMs / 1000L,
        onApproachingHazard: (waypoint: ConvoyWaypoint, distanceMeters: Double) -> Unit
    ) {
        val active = snapshotActive(nowEpochSec)
        for (wp in active) {
            if (!wp.category.isHazard) continue
            if (wp.originNodeId.equals(localNodeId, ignoreCase = true)) continue
            if (announcedIds.contains(wp.waypointId)) continue

            val dist = GeoMath.haversineMeters(fix.latitude, fix.longitude, wp.latitude, wp.longitude)
            if (dist <= alertRadiusMeters) {
                val headingOk = if (fix.speedKmh < 5f || wp.headingDeg == null) {
                    true
                } else {
                    GeoMath.smallestAngleDiffDeg(fix.headingDeg.toDouble(), wp.headingDeg.toDouble()) <= maxHeadingDiffDeg
                }
                if (headingOk) {
                    announcedIds.add(wp.waypointId)
                    onApproachingHazard(wp, dist)
                }
            }
        }
    }

    @Synchronized
    fun clear() {
        waypointsById.clear()
        announcedIds.clear()
    }
}
