import SwiftUI

struct ConvoyRadarMapView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette

    @State private var showCompassRadar = false
    @State private var followSelf = true
    @State private var zoom = 14
    @State private var manualLat = -6.2088
    @State private var manualLon = 106.8456
    @State private var dragAccum = CGSize.zero

    private var s: AppStrings { viewModel.strings }
    private var centerLat: Double {
        if followSelf, let fix = viewModel.localGpsFix { return fix.latitude }
        return manualLat
    }
    private var centerLon: Double {
        if followSelf, let fix = viewModel.localGpsFix { return fix.longitude }
        return manualLon
    }

    var body: some View {
        VStack(spacing: 12) {
            VStack(spacing: 10) {
                HStack(spacing: 8) {
                    modeToggle(icon: .tacticalMap, title: s.mapViewModeTile, selected: !showCompassRadar) {
                        showCompassRadar = false
                    }
                    modeToggle(icon: .radarCompass, title: s.mapViewModeRadar, selected: showCompassRadar) {
                        showCompassRadar = true
                    }
                }

                ZStack {
                    (palette.isDark ? Color(hex: 0x0E1117) : Color(hex: 0xDCE1EA))

                    if showCompassRadar {
                        compassCanvas
                    } else {
                        slippyMapCanvas
                    }

                    // Telemetry overlay badge
                    VStack {
                        HStack {
                            let fixText: String = {
                                if let fix = viewModel.localGpsFix {
                                    return "\(Int(fix.speedKmh.rounded())) km/h • +/-\(fix.accuracyMeters)m"
                                }
                                return s.mapWaitingGpsFix
                            }()
                            Text(fixText)
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(viewModel.localGpsFix != nil ? palette.textPrimary : palette.amberTactical)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(palette.bgCanvas.opacity(0.86))
                                .cornerRadius(9)
                                .overlay(RoundedRectangle(cornerRadius: 9).stroke(palette.cardBorder, lineWidth: 1))
                            Spacer()
                        }
                        Spacer()
                        if !showCompassRadar {
                            HStack {
                                Spacer()
                                VStack(spacing: 6) {
                                    smallMapBtn("+") { zoom = min(17, zoom + 1) }
                                    smallMapBtn("-") { zoom = max(10, zoom - 1) }
                                }
                            }
                        }
                    }
                    .padding(8)
                }
                .frame(height: 330)
                .cornerRadius(16)
                .clipped()

                HStack(spacing: 8) {
                    Button {
                        followSelf = true
                        if let fix = viewModel.localGpsFix {
                            manualLat = fix.latitude
                            manualLon = fix.longitude
                        }
                    } label: {
                        Text(s.mapFollowBtn)
                            .font(.caption.bold())
                            .foregroundColor(followSelf ? palette.liveTactical : palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .overlay(RoundedRectangle(cornerRadius: 11).stroke(followSelf ? palette.liveTactical : palette.cardBorder, lineWidth: 1))
                    }

                    Button {
                        var pts: [(Double, Double)] = []
                        if let f = viewModel.localGpsFix { pts.append((f.latitude, f.longitude)) }
                        for p in viewModel.peers {
                            if let lat = p.latitude, let lon = p.longitude { pts.append((lat, lon)) }
                        }
                        if !pts.isEmpty {
                            followSelf = false
                            manualLat = pts.map(\.0).reduce(0, +) / Double(pts.count)
                            manualLon = pts.map(\.1).reduce(0, +) / Double(pts.count)
                            zoom = 13
                        }
                    } label: {
                        Text(s.mapFitAllBtn)
                            .font(.caption.bold())
                            .foregroundColor(palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .overlay(RoundedRectangle(cornerRadius: 11).stroke(palette.cardBorder, lineWidth: 1))
                    }

                    Button {
                        viewModel.prefetchMapArea(lat: centerLat, lon: centerLon, isDark: palette.isDark)
                    } label: {
                        Text(viewModel.isCachingArea ? s.mapCachingProgress(viewModel.cacheDone, viewModel.cacheTotal) : s.mapCacheAreaBtn)
                            .font(.caption2.bold())
                            .foregroundColor(palette.textPrimary)
                            .lineLimit(1)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .background(palette.silverSoftBg)
                            .cornerRadius(11)
                    }
                    .disabled(viewModel.isCachingArea)
                }
            }
            .padding(12)
            .background(palette.cardSurface)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))

            // Hazard & Regroup Drop Pins
            VStack(alignment: .leading, spacing: 10) {
                Text(s.hazardDropTitle)
                    .font(.caption.bold())
                    .foregroundColor(palette.textSecondary)
                HStack(spacing: 8) {
                    tacticalPinButton(kind: .hazardTriangle, label: s.hazardPotholeLabel, accent: palette.amberTactical) {
                        viewModel.dropWaypoint(.pothole)
                    }
                    tacticalPinButton(kind: .hazardTriangle, label: s.hazardGravelLabel, accent: palette.amberTactical) {
                        viewModel.dropWaypoint(.slipperyGravel)
                    }
                }
                HStack(spacing: 8) {
                    tacticalPinButton(kind: .pullOver, label: s.hazardClosedLabel, accent: palette.dangerTactical) {
                        viewModel.dropWaypoint(.roadClosed)
                    }
                    tacticalPinButton(kind: .regroupFlag, label: s.setRegroupHereBtn, accent: palette.accentPrimary) {
                        viewModel.dropWaypoint(.regroupPoint)
                    }
                }
            }
            .padding(14)
            .background(palette.cardSurface)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))

            // 1-Tap Status Beacon & Manual SOS
            VStack(alignment: .leading, spacing: 10) {
                Text(s.riderStatusSectionTitle)
                    .font(.caption.bold())
                    .foregroundColor(palette.textSecondary)
                HStack(spacing: 8) {
                    tacticalPinButton(kind: .fuelNozzle, label: s.statusFuelBtn, accent: palette.textPrimary) {
                        viewModel.sendRiderStatus(.fuelStop)
                    }
                    tacticalPinButton(kind: .trafficSignal, label: s.statusTrafficBtn, accent: palette.amberTactical) {
                        viewModel.sendRiderStatus(.trafficHold)
                    }
                }
                HStack(spacing: 8) {
                    tacticalPinButton(kind: .wrenchCheck, label: s.statusCheckBtn, accent: palette.amberTactical) {
                        viewModel.sendRiderStatus(.bikeCheck)
                    }
                    tacticalPinButton(kind: .regroupFlag, label: s.statusRegroupBtn, accent: palette.liveTactical) {
                        viewModel.sendRiderStatus(.rideToRegroup)
                    }
                }

                Button {
                    viewModel.triggerManualSos()
                } label: {
                    HStack(spacing: 8) {
                        KonvoxVectorIcon(kind: .sosShield, tint: palette.dangerTactical, size: 18)
                        Text(s.manualSosBtn).font(.caption.bold()).foregroundColor(palette.dangerTactical)
                    }
                    .frame(maxWidth: .infinity)
                    .frame(height: 48)
                    .background(palette.dangerSoftBg)
                    .cornerRadius(14)
                    .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.dangerTactical, lineWidth: 1.4))
                }
            }
            .padding(14)
            .background(palette.cardSurface)
            .cornerRadius(20)
            .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private func modeToggle(icon: KonvoxIconKind, title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                KonvoxVectorIcon(kind: icon, tint: selected ? palette.heroOnAccent : palette.textSecondary, size: 15)
                Text(title)
                    .font(.caption.bold())
                    .foregroundColor(selected ? palette.heroOnAccent : palette.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 9)
            .background(selected ? palette.accentPrimary : palette.cardElevated)
            .cornerRadius(12)
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(selected ? palette.accentPrimary : palette.cardBorder, lineWidth: 1))
        }
    }

    private func smallMapBtn(_ symbol: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(symbol)
                .font(.headline.bold())
                .foregroundColor(palette.textPrimary)
                .frame(width: 34, height: 34)
                .background(palette.bgCanvas.opacity(0.88))
                .cornerRadius(9)
                .overlay(RoundedRectangle(cornerRadius: 9).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private func tacticalPinButton(kind: KonvoxIconKind, label: String, accent: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                KonvoxVectorIcon(kind: kind, tint: accent, size: 16)
                Text(label)
                    .font(.caption.bold())
                    .foregroundColor(accent)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 48)
            .background(palette.cardElevated)
            .cornerRadius(13)
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private var slippyMapCanvas: some View {
        let rev = viewModel.tileCacheRevision
        return Canvas { ctx, sz in
            _ = rev
            let w = Double(sz.width)
            let h = Double(sz.height)
            let (centerWX, centerWY) = GeoMath.latLonToWorldPixel(lat: centerLat, lon: centerLon, zoom: zoom)
            let axisCount = 1 << zoom

            // Tactical grid backdrop
            let step = 44.0
            for x in stride(from: 0.0, to: w, by: step) {
                var line = Path(); line.move(to: CGPoint(x: x, y: 0)); line.addLine(to: CGPoint(x: x, y: h))
                ctx.stroke(line, with: .color(palette.cardBorder.opacity(0.25)), lineWidth: 1)
            }
            for y in stride(from: 0.0, to: h, by: step) {
                var line = Path(); line.move(to: CGPoint(x: 0, y: y)); line.addLine(to: CGPoint(x: w, y: y))
                ctx.stroke(line, with: .color(palette.cardBorder.opacity(0.25)), lineWidth: 1)
            }

            let minTX = Int(floor((centerWX - w / 2.0) / GeoMath.tileSizePx))
            let maxTX = Int(floor((centerWX + w / 2.0) / GeoMath.tileSizePx))
            let minTY = max(0, Int(floor((centerWY - h / 2.0) / GeoMath.tileSizePx)))
            let maxTY = min(axisCount - 1, Int(floor((centerWY + h / 2.0) / GeoMath.tileSizePx)))

            ctx.drawLayer { layer in
                if palette.isDark {
                    layer.addFilter(.saturation(0.15))
                    layer.addFilter(.colorInvert())
                    layer.addFilter(.contrast(0.92))
                    layer.addFilter(.brightness(-0.04))
                } else {
                    layer.addFilter(.saturation(0.78))
                }
                for tx in minTX...maxTX {
                    let wx = ((tx % axisCount) + axisCount) % axisCount
                    for ty in minTY...maxTY {
                        if let uiImg = viewModel.tileImage(zoom: zoom, x: wx, y: ty, isDark: palette.isDark) {
                            let left = Double(tx) * GeoMath.tileSizePx - centerWX + w / 2.0
                            let top = Double(ty) * GeoMath.tileSizePx - centerWY + h / 2.0
                            layer.draw(Image(uiImage: uiImg), in: CGRect(x: left, y: top, width: GeoMath.tileSizePx + 1, height: GeoMath.tileSizePx + 1))
                        }
                    }
                }
            }

            func toScreen(_ lat: Double, _ lon: Double) -> CGPoint {
                let (px, py) = GeoMath.latLonToWorldPixel(lat: lat, lon: lon, zoom: zoom)
                return CGPoint(x: px - centerWX + w / 2.0, y: py - centerWY + h / 2.0)
            }

            for wp in viewModel.waypoints {
                let pt = toScreen(wp.latitude, wp.longitude)
                let col = wp.category.isHazard ? palette.amberTactical : palette.accentSilver
                ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 7, y: pt.y - 7, width: 14, height: 14)), with: .color(col))
            }

            for peer in viewModel.peers {
                guard let lat = peer.latitude, let lon = peer.longitude else { continue }
                let pt = toScreen(lat, lon)
                let col: Color = {
                    switch peer.connectionState {
                    case .direct1Hop, .relayedMultiHop: return palette.liveTactical
                    case .internetRelayOnly: return palette.accentSilver
                    case .outOfRangeWaiting: return palette.amberTactical
                    }
                }()
                drawChevron(ctx: &ctx, center: pt, headingDeg: peer.headingDeg, color: col, scale: 1.0)
                let txt = Text(peer.isLastSeenPinFrozen ? "\(peer.displayName) (Last)" : "\(peer.displayName) • \(Int(peer.speedKmh))km/h")
                    .font(.system(size: 10, weight: .bold))
                    .foregroundColor(palette.textPrimary)
                ctx.draw(txt, at: CGPoint(x: pt.x, y: pt.y + 18))
            }

            if let sos = viewModel.activeSosAlert, sos.state != .cancelledOk {
                let pt = toScreen(sos.latitude, sos.longitude)
                ctx.stroke(Path(ellipseIn: CGRect(x: pt.x - 16, y: pt.y - 16, width: 32, height: 32)), with: .color(palette.dangerTactical), lineWidth: 2.5)
            }

            if let fix = viewModel.localGpsFix {
                let pt = toScreen(fix.latitude, fix.longitude)
                drawChevron(ctx: &ctx, center: pt, headingDeg: fix.headingDeg, color: Color(hex: 0xEDF1F7), scale: 1.18)
            }
        }
        .gesture(
            DragGesture()
                .onChanged { val in
                    let dx = val.translation.width - dragAccum.width
                    let dy = val.translation.height - dragAccum.height
                    dragAccum = val.translation
                    followSelf = false
                    let n = Double(1 << zoom) * GeoMath.tileSizePx
                    let (cx, cy) = GeoMath.latLonToWorldPixel(lat: manualLat, lon: manualLon, zoom: zoom)
                    let nextX = min(n - 1, max(0, cx - dx))
                    let nextY = min(n - 1, max(0, cy - dy))
                    manualLon = (nextX / n) * 360.0 - 180.0
                    manualLat = atan(sinh(.pi * (1.0 - 2.0 * nextY / n))) * 180.0 / .pi
                }
                .onEnded { _ in dragAccum = .zero }
        )
    }

    private var compassCanvas: some View {
        Canvas { ctx, sz in
            let cx = sz.width / 2
            let cy = sz.height / 2
            let maxR = min(sz.width, sz.height) * 0.40

            for factor in [0.35, 0.70, 1.0] {
                let r = maxR * factor
                ctx.stroke(Path(ellipseIn: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2)), with: .color(palette.cardBorder.opacity(0.65)), lineWidth: 1.2)
            }

            drawChevron(ctx: &ctx, center: CGPoint(x: cx, y: cy), headingDeg: viewModel.localGpsFix?.headingDeg ?? 0, color: Color(hex: 0xEDF1F7), scale: 1.1)

            guard let fix = viewModel.localGpsFix else { return }
            var maxDist = 300.0
            for p in viewModel.peers {
                if let lat = p.latitude, let lon = p.longitude {
                    maxDist = max(maxDist, GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: lat, lon2: lon))
                }
            }
            for peer in viewModel.peers {
                guard let lat = peer.latitude, let lon = peer.longitude else { continue }
                let d = GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: lat, lon2: lon)
                let brg = GeoMath.initialBearingDeg(lat1: fix.latitude, lon1: fix.longitude, lat2: lat, lon2: lon) * .pi / 180.0
                let r = min(1.0, max(0.08, d / maxDist)) * maxR
                let pt = CGPoint(x: cx + r * sin(brg), y: cy - r * cos(brg))
                ctx.fill(Path(ellipseIn: CGRect(x: pt.x - 6, y: pt.y - 6, width: 12, height: 12)), with: .color(palette.liveTactical))
                ctx.draw(
                    Text("\(peer.displayName) (\(GeoMath.formatDistance(d)))").font(.system(size: 10, weight: .bold)).foregroundColor(palette.textPrimary),
                    at: CGPoint(x: pt.x, y: pt.y + 16)
                )
            }
        }
    }

    private func drawChevron(ctx: inout GraphicsContext, center: CGPoint, headingDeg: Double, color: Color, scale: Double) {
        let rad = headingDeg * .pi / 180.0
        let cosA = cos(rad)
        let sinA = sin(rad)
        func rot(_ x: Double, _ y: Double) -> CGPoint {
            CGPoint(x: center.x + (x * cosA - y * sinA) * scale, y: center.y + (x * sinA + y * cosA) * scale)
        }
        var p = Path()
        p.move(to: rot(0, -10))
        p.addLine(to: rot(7.5, 8))
        p.addLine(to: rot(0, 4))
        p.addLine(to: rot(-7.5, 8))
        p.closeSubpath()
        ctx.fill(p, with: .color(color))
        ctx.stroke(p, with: .color(Color(hex: 0x0A0B0E)), lineWidth: 1.4)
    }
}
