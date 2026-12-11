import SwiftUI

enum KonvoxIconKind {
    case meshNodes
    case motoChevron
    case waitClock
    case hazardTriangle
    case fuelNozzle
    case pullOver
    case trafficSignal
    case wrenchCheck
    case regroupFlag
    case sosShield
    case radarCompass
    case tacticalMap
    case headsetGear
    case shieldCheck
    case googleG
    case cloudSync
    case closeX
}

/// Custom KONVOX hexagonal crest with X/Y dual-read ambigram (KONVOX / KONVOY).
struct KonvoxBrandMark: View {
    var size: CGFloat = 44
    let palette: RiderPalette

    var body: some View {
        let primaryArm = palette.isDark ? Color(hex: 0xEDF1F7) : Color(hex: 0xF3F6FA)
        let secondarySpur = palette.isDark ? Color(hex: 0x8C97A8) : Color(hex: 0xAEB7C4)
        let shieldTop = palette.isDark ? Color(hex: 0x232833) : Color(hex: 0x282E3A)
        let shieldBottom = palette.isDark ? Color(hex: 0x101319) : Color(hex: 0x12161D)
        let shieldBorder = palette.isDark ? Color(hex: 0x6B778A) : Color(hex: 0x556072)

        Canvas { ctx, sz in
            let w = sz.width
            let h = sz.height
            var hex = Path()
            hex.move(to: CGPoint(x: w * 0.50, y: h * 0.05))
            hex.addLine(to: CGPoint(x: w * 0.91, y: h * 0.27))
            hex.addLine(to: CGPoint(x: w * 0.91, y: h * 0.73))
            hex.addLine(to: CGPoint(x: w * 0.50, y: h * 0.95))
            hex.addLine(to: CGPoint(x: w * 0.09, y: h * 0.73))
            hex.addLine(to: CGPoint(x: w * 0.09, y: h * 0.27))
            hex.closeSubpath()

            ctx.fill(hex, with: .linearGradient(
                Gradient(colors: [shieldTop, shieldBottom]),
                startPoint: .zero,
                endPoint: CGPoint(x: 0, y: h)
            ))
            ctx.stroke(hex, with: .color(shieldBorder), style: StrokeStyle(lineWidth: w * 0.048, lineJoin: .miter))

            let strokeMain = w * 0.105
            let strokeSpur = w * 0.09

            var yArms = Path()
            yArms.move(to: CGPoint(x: w * 0.27, y: h * 0.28))
            yArms.addLine(to: CGPoint(x: w * 0.50, y: h * 0.52))
            yArms.addLine(to: CGPoint(x: w * 0.73, y: h * 0.28))
            ctx.stroke(yArms, with: .color(primaryArm), style: StrokeStyle(lineWidth: strokeMain, lineCap: .round, lineJoin: .round))

            var yStem = Path()
            yStem.move(to: CGPoint(x: w * 0.50, y: h * 0.52))
            yStem.addLine(to: CGPoint(x: w * 0.50, y: h * 0.80))
            ctx.stroke(yStem, with: .color(primaryArm.opacity(0.92)), style: StrokeStyle(lineWidth: strokeMain, lineCap: .round))

            var xSpurR = Path()
            xSpurR.move(to: CGPoint(x: w * 0.58, y: h * 0.59))
            xSpurR.addLine(to: CGPoint(x: w * 0.73, y: h * 0.76))
            ctx.stroke(xSpurR, with: .color(secondarySpur), style: StrokeStyle(lineWidth: strokeSpur, lineCap: .round))

            var xSpurL = Path()
            xSpurL.move(to: CGPoint(x: w * 0.42, y: h * 0.59))
            xSpurL.addLine(to: CGPoint(x: w * 0.27, y: h * 0.76))
            ctx.stroke(xSpurL, with: .color(secondarySpur.opacity(0.65)), style: StrokeStyle(lineWidth: strokeSpur * 0.85, lineCap: .round))

            let dotRect = CGRect(x: w * 0.445, y: h * 0.175, width: w * 0.11, height: h * 0.11)
            ctx.fill(Path(ellipseIn: dotRect), with: .color(palette.liveTactical))
        }
        .frame(width: size, height: size)
    }
}

/// Geometric KONVO + vector X/Y ambigram glyph (reads both KONVOX and KONVOY).
struct KonvoxWordmark: View {
    var fontSize: CGFloat = 21
    var color: Color
    var spurColor: Color

    var body: some View {
        let glyphSize = fontSize * 0.88
        HStack(spacing: 1.5) {
            Text("KONVO")
                .font(.system(size: fontSize, weight: .black))
                .tracking(1.4)
                .foregroundColor(color)

            Canvas { ctx, sz in
                let w = sz.width
                let h = sz.height
                let mainStroke = w * 0.16
                let spurStroke = w * 0.135

                var yArms = Path()
                yArms.move(to: CGPoint(x: w * 0.14, y: h * 0.14))
                yArms.addLine(to: CGPoint(x: w * 0.50, y: h * 0.52))
                yArms.addLine(to: CGPoint(x: w * 0.86, y: h * 0.14))
                ctx.stroke(yArms, with: .color(color), style: StrokeStyle(lineWidth: mainStroke, lineCap: .round, lineJoin: .round))

                var stem = Path()
                stem.move(to: CGPoint(x: w * 0.50, y: h * 0.52))
                stem.addLine(to: CGPoint(x: w * 0.50, y: h * 0.90))
                ctx.stroke(stem, with: .color(color), style: StrokeStyle(lineWidth: mainStroke, lineCap: .round))

                var spurR = Path()
                spurR.move(to: CGPoint(x: w * 0.62, y: h * 0.61))
                spurR.addLine(to: CGPoint(x: w * 0.86, y: h * 0.88))
                ctx.stroke(spurR, with: .color(spurColor), style: StrokeStyle(lineWidth: spurStroke, lineCap: .round))

                var spurL = Path()
                spurL.move(to: CGPoint(x: w * 0.38, y: h * 0.61))
                spurL.addLine(to: CGPoint(x: w * 0.14, y: h * 0.88))
                ctx.stroke(spurL, with: .color(spurColor.opacity(0.55)), style: StrokeStyle(lineWidth: spurStroke * 0.8, lineCap: .round))
            }
            .frame(width: glyphSize, height: glyphSize)
        }
    }
}

struct KonvoxVectorIcon: View {
    let kind: KonvoxIconKind
    let tint: Color
    var size: CGFloat = 18

    var body: some View {
        Canvas { ctx, sz in
            let w = sz.width
            let h = sz.height
            let stroke = max(1.6, w * 0.11)
            let roundStyle = StrokeStyle(lineWidth: stroke, lineCap: .round, lineJoin: .round)

            switch kind {
            case .meshNodes:
                let top = CGPoint(x: w * 0.50, y: h * 0.20)
                let left = CGPoint(x: w * 0.20, y: h * 0.76)
                let right = CGPoint(x: w * 0.80, y: h * 0.76)
                var edges = Path()
                edges.move(to: top); edges.addLine(to: left); edges.addLine(to: right); edges.closeSubpath()
                ctx.stroke(edges, with: .color(tint.opacity(0.75)), lineWidth: stroke * 0.85)
                let r = w * 0.12
                for pt in [top, left, right] {
                    ctx.fill(Path(ellipseIn: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)), with: .color(tint))
                }

            case .motoChevron:
                var chev = Path()
                chev.move(to: CGPoint(x: w * 0.50, y: h * 0.12))
                chev.addLine(to: CGPoint(x: w * 0.84, y: h * 0.84))
                chev.addLine(to: CGPoint(x: w * 0.50, y: h * 0.66))
                chev.addLine(to: CGPoint(x: w * 0.16, y: h * 0.84))
                chev.closeSubpath()
                ctx.fill(chev, with: .color(tint))

            case .waitClock:
                ctx.stroke(Path(ellipseIn: CGRect(x: w * 0.14, y: h * 0.16, width: w * 0.72, height: h * 0.72)), with: .color(tint), style: roundStyle)
                var hands = Path()
                hands.move(to: CGPoint(x: w * 0.50, y: h * 0.30))
                hands.addLine(to: CGPoint(x: w * 0.50, y: h * 0.52))
                hands.addLine(to: CGPoint(x: w * 0.68, y: h * 0.60))
                ctx.stroke(hands, with: .color(tint), style: roundStyle)

            case .hazardTriangle:
                var tri = Path()
                tri.move(to: CGPoint(x: w * 0.50, y: h * 0.14))
                tri.addLine(to: CGPoint(x: w * 0.88, y: h * 0.84))
                tri.addLine(to: CGPoint(x: w * 0.12, y: h * 0.84))
                tri.closeSubpath()
                ctx.stroke(tri, with: .color(tint), style: roundStyle)
                var bar = Path()
                bar.move(to: CGPoint(x: w * 0.50, y: h * 0.39))
                bar.addLine(to: CGPoint(x: w * 0.50, y: h * 0.61))
                ctx.stroke(bar, with: .color(tint), style: roundStyle)
                let dr = stroke * 0.58
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.50 - dr, y: h * 0.73 - dr, width: dr * 2, height: dr * 2)), with: .color(tint))

            case .fuelNozzle:
                let bodyRect = RoundedRectangle(cornerRadius: w * 0.08).path(in: CGRect(x: w * 0.20, y: h * 0.22, width: w * 0.42, height: h * 0.62))
                ctx.stroke(bodyRect, with: .color(tint), style: roundStyle)
                ctx.fill(Path(CGRect(x: w * 0.28, y: h * 0.32, width: w * 0.26, height: h * 0.16)), with: .color(tint))
                var hose = Path()
                hose.move(to: CGPoint(x: w * 0.62, y: h * 0.36))
                hose.addLine(to: CGPoint(x: w * 0.78, y: h * 0.42))
                hose.addLine(to: CGPoint(x: w * 0.78, y: h * 0.76))
                hose.addLine(to: CGPoint(x: w * 0.68, y: h * 0.76))
                ctx.stroke(hose, with: .color(tint), style: roundStyle)

            case .pullOver:
                var oct = Path()
                oct.move(to: CGPoint(x: w * 0.34, y: h * 0.14))
                oct.addLine(to: CGPoint(x: w * 0.66, y: h * 0.14))
                oct.addLine(to: CGPoint(x: w * 0.86, y: h * 0.34))
                oct.addLine(to: CGPoint(x: w * 0.86, y: h * 0.66))
                oct.addLine(to: CGPoint(x: w * 0.66, y: h * 0.86))
                oct.addLine(to: CGPoint(x: w * 0.34, y: h * 0.86))
                oct.addLine(to: CGPoint(x: w * 0.14, y: h * 0.66))
                oct.addLine(to: CGPoint(x: w * 0.14, y: h * 0.34))
                oct.closeSubpath()
                ctx.stroke(oct, with: .color(tint), style: roundStyle)
                var bar = Path()
                bar.move(to: CGPoint(x: w * 0.36, y: h * 0.50))
                bar.addLine(to: CGPoint(x: w * 0.64, y: h * 0.50))
                ctx.stroke(bar, with: .color(tint), style: roundStyle)

            case .trafficSignal:
                let box = RoundedRectangle(cornerRadius: w * 0.12).path(in: CGRect(x: w * 0.33, y: h * 0.12, width: w * 0.34, height: h * 0.76))
                ctx.stroke(box, with: .color(tint), style: roundStyle)
                let lr = w * 0.065
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.50 - lr, y: h * 0.30 - lr, width: lr * 2, height: lr * 2)), with: .color(tint))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.50 - lr, y: h * 0.50 - lr, width: lr * 2, height: lr * 2)), with: .color(tint.opacity(0.5)))
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.50 - lr, y: h * 0.70 - lr, width: lr * 2, height: lr * 2)), with: .color(tint.opacity(0.35)))

            case .wrenchCheck:
                var handle = Path()
                handle.move(to: CGPoint(x: w * 0.24, y: h * 0.76))
                handle.addLine(to: CGPoint(x: w * 0.60, y: h * 0.40))
                ctx.stroke(handle, with: .color(tint), style: roundStyle)
                ctx.stroke(Path(ellipseIn: CGRect(x: w * 0.54, y: h * 0.14, width: w * 0.32, height: h * 0.32)), with: .color(tint), style: roundStyle)

            case .regroupFlag:
                var pole = Path()
                pole.move(to: CGPoint(x: w * 0.28, y: h * 0.16))
                pole.addLine(to: CGPoint(x: w * 0.28, y: h * 0.86))
                ctx.stroke(pole, with: .color(tint), style: roundStyle)
                var flag = Path()
                flag.move(to: CGPoint(x: w * 0.28, y: h * 0.18))
                flag.addLine(to: CGPoint(x: w * 0.80, y: h * 0.32))
                flag.addLine(to: CGPoint(x: w * 0.28, y: h * 0.50))
                flag.closeSubpath()
                ctx.fill(flag, with: .color(tint))

            case .sosShield:
                var shield = Path()
                shield.move(to: CGPoint(x: w * 0.50, y: h * 0.12))
                shield.addLine(to: CGPoint(x: w * 0.84, y: h * 0.26))
                shield.addLine(to: CGPoint(x: w * 0.80, y: h * 0.62))
                shield.addLine(to: CGPoint(x: w * 0.50, y: h * 0.88))
                shield.addLine(to: CGPoint(x: w * 0.20, y: h * 0.62))
                shield.addLine(to: CGPoint(x: w * 0.16, y: h * 0.26))
                shield.closeSubpath()
                ctx.stroke(shield, with: .color(tint), style: roundStyle)
                var cross = Path()
                cross.move(to: CGPoint(x: w * 0.50, y: h * 0.34)); cross.addLine(to: CGPoint(x: w * 0.50, y: h * 0.62))
                cross.move(to: CGPoint(x: w * 0.36, y: h * 0.48)); cross.addLine(to: CGPoint(x: w * 0.64, y: h * 0.48))
                ctx.stroke(cross, with: .color(tint), style: roundStyle)

            case .radarCompass:
                ctx.stroke(Path(ellipseIn: CGRect(x: w * 0.10, y: h * 0.10, width: w * 0.80, height: h * 0.80)), with: .color(tint.opacity(0.45)), lineWidth: stroke * 0.85)
                ctx.stroke(Path(ellipseIn: CGRect(x: w * 0.28, y: h * 0.28, width: w * 0.44, height: h * 0.44)), with: .color(tint.opacity(0.7)), lineWidth: stroke * 0.75)
                var needle = Path()
                needle.move(to: CGPoint(x: w * 0.50, y: h * 0.50)); needle.addLine(to: CGPoint(x: w * 0.76, y: h * 0.24))
                ctx.stroke(needle, with: .color(tint), style: roundStyle)
                let cr = w * 0.08
                ctx.fill(Path(ellipseIn: CGRect(x: w * 0.50 - cr, y: h * 0.50 - cr, width: cr * 2, height: cr * 2)), with: .color(tint))

            case .tacticalMap:
                var map = Path()
                map.move(to: CGPoint(x: w * 0.14, y: h * 0.24))
                map.addLine(to: CGPoint(x: w * 0.38, y: h * 0.16))
                map.addLine(to: CGPoint(x: w * 0.62, y: h * 0.28))
                map.addLine(to: CGPoint(x: w * 0.86, y: h * 0.20))
                map.addLine(to: CGPoint(x: w * 0.86, y: h * 0.76))
                map.addLine(to: CGPoint(x: w * 0.62, y: h * 0.84))
                map.addLine(to: CGPoint(x: w * 0.38, y: h * 0.72))
                map.addLine(to: CGPoint(x: w * 0.14, y: h * 0.80))
                map.closeSubpath()
                ctx.stroke(map, with: .color(tint), style: roundStyle)

            case .headsetGear:
                var band = Path()
                band.addArc(center: CGPoint(x: w * 0.50, y: h * 0.50), radius: w * 0.31, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
                ctx.stroke(band, with: .color(tint), style: roundStyle)
                ctx.fill(RoundedRectangle(cornerRadius: w * 0.06).path(in: CGRect(x: w * 0.14, y: h * 0.46, width: w * 0.16, height: h * 0.30)), with: .color(tint))
                ctx.fill(RoundedRectangle(cornerRadius: w * 0.06).path(in: CGRect(x: w * 0.70, y: h * 0.46, width: w * 0.16, height: h * 0.30)), with: .color(tint))

            case .shieldCheck:
                var shield = Path()
                shield.move(to: CGPoint(x: w * 0.50, y: h * 0.12))
                shield.addLine(to: CGPoint(x: w * 0.84, y: h * 0.25))
                shield.addLine(to: CGPoint(x: w * 0.78, y: h * 0.64))
                shield.addLine(to: CGPoint(x: w * 0.50, y: h * 0.88))
                shield.addLine(to: CGPoint(x: w * 0.22, y: h * 0.64))
                shield.addLine(to: CGPoint(x: w * 0.16, y: h * 0.25))
                shield.closeSubpath()
                ctx.stroke(shield, with: .color(tint), style: roundStyle)
                var chk = Path()
                chk.move(to: CGPoint(x: w * 0.34, y: h * 0.50))
                chk.addLine(to: CGPoint(x: w * 0.46, y: h * 0.62))
                chk.addLine(to: CGPoint(x: w * 0.68, y: h * 0.38))
                ctx.stroke(chk, with: .color(tint), style: roundStyle)

            case .googleG:
                var gArc = Path()
                gArc.addArc(center: CGPoint(x: w * 0.50, y: h * 0.50), radius: w * 0.32, startAngle: .degrees(35), endAngle: .degrees(325), clockwise: false)
                ctx.stroke(gArc, with: .color(tint), style: StrokeStyle(lineWidth: stroke * 1.15, lineCap: .round))
                var bar = Path()
                bar.move(to: CGPoint(x: w * 0.52, y: h * 0.50))
                bar.addLine(to: CGPoint(x: w * 0.82, y: h * 0.50))
                bar.addLine(to: CGPoint(x: w * 0.82, y: h * 0.66))
                ctx.stroke(bar, with: .color(tint), style: StrokeStyle(lineWidth: stroke * 1.15, lineCap: .round, lineJoin: .round))

            case .cloudSync:
                var cloud = Path()
                cloud.addArc(center: CGPoint(x: w * 0.48, y: h * 0.46), radius: w * 0.24, startAngle: .degrees(180), endAngle: .degrees(360), clockwise: false)
                ctx.stroke(cloud, with: .color(tint), style: roundStyle)
                var base = Path()
                base.move(to: CGPoint(x: w * 0.22, y: h * 0.68))
                base.addLine(to: CGPoint(x: w * 0.78, y: h * 0.68))
                ctx.stroke(base, with: .color(tint), style: roundStyle)

            case .closeX:
                var xPath = Path()
                xPath.move(to: CGPoint(x: w * 0.24, y: h * 0.24)); xPath.addLine(to: CGPoint(x: w * 0.76, y: h * 0.76))
                xPath.move(to: CGPoint(x: w * 0.76, y: h * 0.24)); xPath.addLine(to: CGPoint(x: w * 0.24, y: h * 0.76))
                ctx.stroke(xPath, with: .color(tint), style: roundStyle)
            }
        }
        .frame(width: size, height: size)
    }
}
