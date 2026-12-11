import MapKit
import SwiftUI

struct ConvoyRadarMapView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette

    @State private var showCompassRadar = false
    @State private var followSelf = true
    @State private var spanDegrees: Double = 0.025
    @State private var fitAllTick: Int = 0
    @State private var manualLat = -6.2088
    @State private var manualLon = 106.8456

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
                        TacticalAppleMapRepresentable(
                            viewModel: viewModel,
                            palette: palette,
                            followSelf: $followSelf,
                            spanDegrees: $spanDegrees,
                            fitAllTick: fitAllTick,
                            manualLat: $manualLat,
                            manualLon: $manualLon
                        )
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
                                    smallMapBtn("+") { spanDegrees = max(0.002, spanDegrees * 0.55) }
                                    smallMapBtn("-") { spanDegrees = min(1.5, spanDegrees * 1.75) }
                                }
                            }
                        }
                    }
                    .padding(8)
                }
                .frame(height: 340)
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
                            .overlay(RoundedCornerShapeButton(color: followSelf ? palette.liveTactical : palette.cardBorder))
                    }

                    Button {
                        followSelf = false
                        fitAllTick += 1
                    } label: {
                        Text(s.mapFitAllBtn)
                            .font(.caption.bold())
                            .foregroundColor(palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 9)
                            .overlay(RoundedCornerShapeButton(color: palette.cardBorder))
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

    private func RoundedCornerShapeButton(color: Color) -> some View {
        RoundedRectangle(cornerRadius: 11).stroke(color, lineWidth: 1)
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
                Text(label).font(.caption.bold()).foregroundColor(accent).lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 48)
            .background(palette.cardElevated)
            .cornerRadius(13)
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.cardBorder, lineWidth: 1))
        }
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

private final class KonvoxMapAnnotation: NSObject, MKAnnotation {
    enum MarkerKind {
        case selfRider
        case peerMesh
        case peerRelay
        case peerFrozen
        case hazard
        case regroup
    }

    @objc dynamic var coordinate: CLLocationCoordinate2D
    var title: String?
    let kind: MarkerKind
    let headingDeg: Double

    init(coordinate: CLLocationCoordinate2D, title: String?, kind: MarkerKind, headingDeg: Double) {
        self.coordinate = coordinate
        self.title = title
        self.kind = kind
        self.headingDeg = headingDeg
        super.init()
    }
}

private struct TacticalAppleMapRepresentable: UIViewRepresentable {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette
    @Binding var followSelf: Bool
    @Binding var spanDegrees: Double
    let fitAllTick: Int
    @Binding var manualLat: Double
    @Binding var manualLon: Double

    func makeCoordinator() -> Coordinator {
        Coordinator(self)
    }

    func makeUIView(context: Context) -> MKMapView {
        let map = MKMapView(frame: .zero)
        map.delegate = context.coordinator
        map.showsCompass = false
        map.showsScale = true
        map.isRotateEnabled = true
        map.isPitchEnabled = true
        let initial = CLLocationCoordinate2D(latitude: viewModel.localGpsFix?.latitude ?? manualLat, longitude: viewModel.localGpsFix?.longitude ?? manualLon)
        map.setRegion(MKCoordinateRegion(center: initial, span: MKCoordinateSpan(latitudeDelta: spanDegrees, longitudeDelta: spanDegrees)), animated: false)
        return map
    }

    func updateUIView(_ map: MKMapView, context: Context) {
        context.coordinator.parent = self
        map.overrideUserInterfaceStyle = palette.isDark ? .dark : .light

        // Update annotations cleanly
        map.removeAnnotations(map.annotations)
        var newAnnots: [KonvoxMapAnnotation] = []

        for wp in viewModel.waypoints {
            let label: String
            switch wp.category {
            case .pothole: label = "POTHOLE"
            case .slipperyGravel: label = "HAZARD"
            case .roadClosed: label = "CLOSED"
            case .regroupPoint: label = "REGROUP"
            }
            newAnnots.append(KonvoxMapAnnotation(
                coordinate: CLLocationCoordinate2D(latitude: wp.latitude, longitude: wp.longitude),
                title: label,
                kind: wp.category.isHazard ? .hazard : .regroup,
                headingDeg: 0
            ))
        }

        for peer in viewModel.peers {
            guard let lat = peer.latitude, let lon = peer.longitude else { continue }
            let kind: KonvoxMapAnnotation.MarkerKind
            switch peer.connectionState {
            case .direct1Hop, .relayedMultiHop: kind = .peerMesh
            case .internetRelayOnly: kind = .peerRelay
            case .outOfRangeWaiting: kind = .peerFrozen
            }
            let title = peer.isLastSeenPinFrozen ? "\(peer.displayName) (Last)" : "\(peer.displayName) • \(Int(peer.speedKmh.rounded())) km/h"
            newAnnots.append(KonvoxMapAnnotation(
                coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                title: title,
                kind: kind,
                headingDeg: peer.headingDeg
            ))
        }

        if let fix = viewModel.localGpsFix {
            newAnnots.append(KonvoxMapAnnotation(
                coordinate: CLLocationCoordinate2D(latitude: fix.latitude, longitude: fix.longitude),
                title: viewModel.riderName,
                kind: .selfRider,
                headingDeg: fix.headingDeg
            ))
        }
        map.addAnnotations(newAnnots)

        // Update Crash SOS Overlay
        map.removeOverlays(map.overlays)
        if let sos = viewModel.activeSosAlert, sos.state != .cancelledOk {
            let circle = MKCircle(center: CLLocationCoordinate2D(latitude: sos.latitude, longitude: sos.longitude), radius: 90)
            map.addOverlay(circle)
        }

        if context.coordinator.lastFitAllTick != fitAllTick {
            context.coordinator.lastFitAllTick = fitAllTick
            if !newAnnots.isEmpty {
                map.showAnnotations(newAnnots, animated: true)
            }
            return
        }

        if followSelf, let fix = viewModel.localGpsFix {
            let target = CLLocationCoordinate2D(latitude: fix.latitude, longitude: fix.longitude)
            let region = MKCoordinateRegion(center: target, span: MKCoordinateSpan(latitudeDelta: spanDegrees, longitudeDelta: spanDegrees))
            context.coordinator.isProgrammaticCameraMove = true
            map.setRegion(region, animated: true)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                context.coordinator.isProgrammaticCameraMove = false
            }
        } else if abs(context.coordinator.lastSpan - spanDegrees) > 0.0005 {
            context.coordinator.lastSpan = spanDegrees
            var reg = map.region
            reg.span = MKCoordinateSpan(latitudeDelta: spanDegrees, longitudeDelta: spanDegrees)
            context.coordinator.isProgrammaticCameraMove = true
            map.setRegion(reg, animated: true)
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.35) {
                context.coordinator.isProgrammaticCameraMove = false
            }
        }
    }

    final class Coordinator: NSObject, MKMapViewDelegate {
        var parent: TacticalAppleMapRepresentable
        var lastFitAllTick = 0
        var lastSpan: Double = 0.025
        var isProgrammaticCameraMove = false

        init(_ parent: TacticalAppleMapRepresentable) {
            self.parent = parent
        }

        func mapView(_ mapView: MKMapView, regionDidChangeAnimated animated: Bool) {
            if isProgrammaticCameraMove { return }
            let center = mapView.region.center
            DispatchQueue.main.async {
                self.parent.followSelf = false
                self.parent.manualLat = center.latitude
                self.parent.manualLon = center.longitude
                self.parent.spanDegrees = mapView.region.span.latitudeDelta
                self.lastSpan = mapView.region.span.latitudeDelta
            }
        }

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            guard let ka = annotation as? KonvoxMapAnnotation else { return nil }
            let id = "konvox-pin"
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: id) ?? MKAnnotationView(annotation: ka, reuseIdentifier: id)
            view.annotation = ka
            view.canShowCallout = true
            view.image = renderMarkerImage(kind: ka.kind, headingDeg: ka.headingDeg)
            view.centerOffset = .zero
            return view
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let circle = overlay as? MKCircle {
                let r = MKCircleRenderer(circle: circle)
                r.fillColor = UIColor(red: 0.79, green: 0.33, blue: 0.33, alpha: 0.25)
                r.strokeColor = UIColor(red: 0.79, green: 0.33, blue: 0.33, alpha: 0.95)
                r.lineWidth = 2.5
                return r
            }
            return MKOverlayRenderer(overlay: overlay)
        }

        private func renderMarkerImage(kind: KonvoxMapAnnotation.MarkerKind, headingDeg: Double) -> UIImage {
            let sz = CGSize(width: 30, height: 30)
            let renderer = UIGraphicsImageRenderer(size: sz)
            return renderer.image { ctx in
                let cg = ctx.cgContext
                let cx = sz.width / 2
                let cy = sz.height / 2

                switch kind {
                case .hazard:
                    let path = UIBezierPath()
                    path.move(to: CGPoint(x: cx, y: 4))
                    path.addLine(to: CGPoint(x: 26, y: 24))
                    path.addLine(to: CGPoint(x: 4, y: 24))
                    path.close()
                    UIColor(red: 0.78, green: 0.59, blue: 0.24, alpha: 1).setFill()
                    UIColor(red: 0.04, green: 0.04, blue: 0.06, alpha: 1).setStroke()
                    path.lineWidth = 2
                    path.fill()
                    path.stroke()

                case .regroup:
                    let outer = UIBezierPath(ovalIn: CGRect(x: 5, y: 5, width: 20, height: 20))
                    UIColor(red: 0.68, green: 0.71, blue: 0.76, alpha: 1).setFill()
                    UIColor(red: 0.04, green: 0.04, blue: 0.06, alpha: 1).setStroke()
                    outer.lineWidth = 2
                    outer.fill()
                    outer.stroke()
                    let inner = UIBezierPath(ovalIn: CGRect(x: 11, y: 11, width: 8, height: 8))
                    UIColor.white.setFill()
                    inner.fill()

                case .selfRider, .peerMesh, .peerRelay, .peerFrozen:
                    cg.saveGState()
                    cg.translateBy(x: cx, y: cy)
                    cg.rotate(by: CGFloat(headingDeg * .pi / 180.0))
                    let p = UIBezierPath()
                    p.move(to: CGPoint(x: 0, y: -11))
                    p.addLine(to: CGPoint(x: 8.5, y: 9.5))
                    p.addLine(to: CGPoint(x: 0, y: 4.5))
                    p.addLine(to: CGPoint(x: -8.5, y: 9.5))
                    p.close()
                    let fill: UIColor
                    switch kind {
                    case .selfRider: fill = UIColor(red: 0.93, green: 0.95, blue: 0.97, alpha: 1)
                    case .peerMesh: fill = UIColor(red: 0.31, green: 0.62, blue: 0.46, alpha: 1)
                    case .peerRelay: fill = UIColor(red: 0.68, green: 0.71, blue: 0.76, alpha: 1)
                    case .peerFrozen: fill = UIColor(red: 0.78, green: 0.59, blue: 0.24, alpha: 1)
                    default: fill = .white
                    }
                    fill.setFill()
                    UIColor(red: 0.04, green: 0.04, blue: 0.06, alpha: 1).setStroke()
                    p.lineWidth = 1.8
                    p.fill()
                    p.stroke()
                    cg.restoreGState()
                }
            }
        }
    }
}
