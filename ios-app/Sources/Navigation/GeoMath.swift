import Foundation

enum GeoMath {
    static let earthRadiusM = 6_371_000.0
    static let tileSizePx = 256.0

    static func haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Double {
        let dLat = (lat2 - lat1) * .pi / 180.0
        let dLon = (lon2 - lon1) * .pi / 180.0
        let rLat1 = lat1 * .pi / 180.0
        let rLat2 = lat2 * .pi / 180.0
        let sLat = sin(dLat / 2.0)
        let sLon = sin(dLon / 2.0)
        let a = sLat * sLat + cos(rLat1) * cos(rLat2) * sLon * sLon
        let c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
        return earthRadiusM * c
    }

    static func initialBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double) -> Double {
        let phi1 = lat1 * .pi / 180.0
        let phi2 = lat2 * .pi / 180.0
        let dLambda = (lon2 - lon1) * .pi / 180.0
        let y = sin(dLambda) * cos(phi2)
        let x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        let deg = atan2(y, x) * 180.0 / .pi
        return (deg + 360.0).truncatingRemainder(dividingBy: 360.0)
    }

    static func smallestAngleDiffDeg(_ a: Double, _ b: Double) -> Double {
        var diff = abs(a - b).truncatingRemainder(dividingBy: 360.0)
        if diff > 180.0 { diff = 360.0 - diff }
        return diff
    }

    static func formatDistance(_ meters: Double) -> String {
        let rounded = Int(max(0.0, meters))
        if rounded < 1000 {
            return "\(rounded) m"
        } else {
            return String(format: "%.1f km", meters / 1000.0)
        }
    }

    static func latLonToWorldPixel(lat: Double, lon: Double, zoom: Int) -> (Double, Double) {
        let clampedLat = min(85.0511, max(-85.0511, lat))
        let latRad = clampedLat * .pi / 180.0
        let n = Double(1 << zoom)
        let x = ((lon + 180.0) / 360.0) * n * tileSizePx
        let y = ((1.0 - log(tan(latRad) + 1.0 / cos(latRad)) / .pi) / 2.0) * n * tileSizePx
        return (x, y)
    }

    static func tileXY(lat: Double, lon: Double, zoom: Int) -> (Int, Int) {
        let (px, py) = latLonToWorldPixel(lat: lat, lon: lon, zoom: zoom)
        let maxTile = (1 << zoom) - 1
        let tx = min(maxTile, max(0, Int(floor(px / tileSizePx))))
        let ty = min(maxTile, max(0, Int(floor(py / tileSizePx))))
        return (tx, ty)
    }
}
