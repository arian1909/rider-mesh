import Foundation
import UIKit

/// Disk + RAM cached Slippy Tile fetcher (Carto Dark Matter / Positron + OSM fallback).
final class MapTileCacheManager {
    private let cacheRoot: URL
    private let memCache = NSCache<NSString, UIImage>()
    private var inFlight = Set<String>()
    private let lock = NSLock()

    init() {
        let base = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
            ?? FileManager.default.temporaryDirectory
        self.cacheRoot = base.appendingPathComponent("map_tiles_v2", isDirectory: true)
        try? FileManager.default.createDirectory(at: cacheRoot, withIntermediateDirectories: true)
        memCache.countLimit = 96
    }

    func getTileOrFetch(zoom: Int, x: Int, y: Int, isDark: Bool, onTileReady: @escaping () -> Void) -> UIImage? {
        let style = isDark ? "dark" : "light"
        let key = "\(style)/\(zoom)/\(x)_\(y)" as NSString
        if let cached = memCache.object(forKey: key) {
            return cached
        }
        let fileUrl = tileFileURL(style: style, z: zoom, x: x, y: y)
        if let data = try? Data(contentsOf: fileUrl), let img = UIImage(data: data) {
            memCache.setObject(img, forKey: key)
            return img
        }

        lock.lock()
        let keyStr = key as String
        if inFlight.contains(keyStr) {
            lock.unlock()
            return nil
        }
        inFlight.insert(keyStr)
        lock.unlock()

        Task { [weak self] in
            guard let self else { return }
            defer {
                self.lock.lock()
                self.inFlight.remove(keyStr)
                self.lock.unlock()
            }
            if let img = await self.downloadAndCache(style: style, z: zoom, x: x, y: y, isDark: isDark) {
                self.memCache.setObject(img, forKey: key)
                await MainActor.run { onTileReady() }
            }
        }
        return nil
    }

    func prefetchAreaAround(
        latitude: Double,
        longitude: Double,
        isDark: Bool,
        onProgress: @escaping (Int, Int) -> Void,
        onFinished: @escaping () -> Void
    ) {
        Task { [weak self] in
            guard let self else { return }
            let style = isDark ? "dark" : "light"
            var coords: [(Int, Int, Int)] = []
            for (z, radius) in [(12, 1), (13, 1), (14, 2)] {
                let (cx, cy) = GeoMath.tileXY(lat: latitude, lon: longitude, zoom: z)
                let maxIdx = (1 << z) - 1
                let countAxis = maxIdx + 1
                for dx in -radius...radius {
                    for dy in -radius...radius {
                        let tx = ((cx + dx) % countAxis + countAxis) % countAxis
                        let ty = min(maxIdx, max(0, cy + dy))
                        coords.append((z, tx, ty))
                    }
                }
            }
            let total = coords.count
            var done = 0
            await MainActor.run { onProgress(0, total) }
            for (z, x, y) in coords {
                let file = self.tileFileURL(style: style, z: z, x: x, y: y)
                if !FileManager.default.fileExists(atPath: file.path),
                   let img = await self.downloadAndCache(style: style, z: z, x: x, y: y, isDark: isDark) {
                    self.memCache.setObject(img, forKey: "\(style)/\(z)/\(x)_\(y)" as NSString)
                }
                done += 1
                let dSnap = done
                await MainActor.run { onProgress(dSnap, total) }
            }
            await MainActor.run { onFinished() }
        }
    }

    private func tileFileURL(style: String, z: Int, x: Int, y: Int) -> URL {
        let dir = cacheRoot.appendingPathComponent(style, isDirectory: true)
        if !FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir.appendingPathComponent("\(z)_\(x)_\(y).png")
    }

    private func downloadAndCache(style: String, z: Int, x: Int, y: Int, isDark: Bool) async -> UIImage? {
        let primary = isDark
            ? "https://a.basemaps.cartocdn.com/dark_all/\(z)/\(x)/\(y).png"
            : "https://a.basemaps.cartocdn.com/light_all/\(z)/\(x)/\(y).png"
        let fallback = "https://tile.openstreetmap.org/\(z)/\(x)/\(y).png"

        var bytes = await fetchBytes(primary)
        if bytes == nil {
            bytes = await fetchBytes(fallback)
        }
        guard let bytes, let img = UIImage(data: bytes) else { return nil }
        let fileUrl = tileFileURL(style: style, z: z, x: x, y: y)
        try? bytes.write(to: fileUrl, options: .atomic)
        return img
    }

    private func fetchBytes(_ urlStr: String) async -> Data? {
        guard let url = URL(string: urlStr) else { return nil }
        var req = URLRequest(url: url, timeoutInterval: 5)
        req.setValue("KONVOX-Touring/2.0 (ZeroServer-Hybrid)", forHTTPHeaderField: "User-Agent")
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200...299).contains(http.statusCode), !data.isEmpty else {
                return nil
            }
            return data
        } catch {
            return nil
        }
    }
}
