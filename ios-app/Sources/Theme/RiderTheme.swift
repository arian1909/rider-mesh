import SwiftUI

struct RiderPalette {
    let isDark: Bool
    let bgCanvas: Color
    let bgTopGlow: Color
    let cardSurface: Color
    let cardElevated: Color
    let cardBorder: Color
    let textPrimary: Color
    let textSecondary: Color
    let brandOrange: Color
    let brandCrimson: Color
    let electricBlue: Color
    let electricCyan: Color
    let vividViolet: Color
    let liveEmerald: Color
    let amberAlert: Color
    let dangerRed: Color
    let emeraldSoftBg: Color
    let blueSoftBg: Color
    let orangeSoftBg: Color
    let violetSoftBg: Color
    let dangerSoftBg: Color

    var heroCtaGradient: LinearGradient {
        LinearGradient(
            colors: [Color(hex: 0xFF6B00), Color(hex: 0xFF2E63), Color(hex: 0x8B5CF6)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    var activeMicGradient: LinearGradient {
        LinearGradient(
            colors: [Color(hex: 0x059669), Color(hex: 0x06B6D4), Color(hex: 0x2563EB)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    var mutedMicGradient: LinearGradient {
        LinearGradient(
            colors: [Color(hex: 0xDC2626), Color(hex: 0xE11D48)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    var radarAccentGradient: LinearGradient {
        LinearGradient(
            colors: [Color(hex: 0x2563EB), Color(hex: 0x06B6D4)],
            startPoint: .leading,
            endPoint: .trailing
        )
    }

    var readyBannerGradient: LinearGradient {
        if isDark {
            return LinearGradient(colors: [Color(hex: 0x064E3B), Color(hex: 0x0F3D5E)], startPoint: .leading, endPoint: .trailing)
        } else {
            return LinearGradient(colors: [Color(hex: 0xD1FAE5), Color(hex: 0xE0F2FE)], startPoint: .leading, endPoint: .trailing)
        }
    }

    static let avatarGradients: [[Color]] = [
        [Color(hex: 0xFF6B00), Color(hex: 0xFF2E63)],
        [Color(hex: 0x2563EB), Color(hex: 0x06B6D4)],
        [Color(hex: 0x7C3AED), Color(hex: 0xEC4899)],
        [Color(hex: 0x059669), Color(hex: 0x14B8A6)],
        [Color(hex: 0xD97706), Color(hex: 0xF59E0B)],
        [Color(hex: 0x4F46E5), Color(hex: 0x38BDF8)]
    ]

    static let dark = RiderPalette(
        isDark: true,
        bgCanvas: Color(hex: 0x080C18),
        bgTopGlow: Color(hex: 0x152244),
        cardSurface: Color(hex: 0x11192E),
        cardElevated: Color(hex: 0x192440),
        cardBorder: Color(hex: 0x273659),
        textPrimary: Color(hex: 0xF8FAFC),
        textSecondary: Color(hex: 0x9FB0CC),
        brandOrange: Color(hex: 0xFF7A18),
        brandCrimson: Color(hex: 0xFF3366),
        electricBlue: Color(hex: 0x3B82F6),
        electricCyan: Color(hex: 0x06B6D4),
        vividViolet: Color(hex: 0x8B5CF6),
        liveEmerald: Color(hex: 0x10B981),
        amberAlert: Color(hex: 0xF59E0B),
        dangerRed: Color(hex: 0xEF4444),
        emeraldSoftBg: Color(hex: 0x0A2E26),
        blueSoftBg: Color(hex: 0x102849),
        orangeSoftBg: Color(hex: 0x362010),
        violetSoftBg: Color(hex: 0x241845),
        dangerSoftBg: Color(hex: 0x3B131C)
    )

    static let light = RiderPalette(
        isDark: false,
        bgCanvas: Color(hex: 0xF2F6FC),
        bgTopGlow: Color(hex: 0xDCE8FF),
        cardSurface: Color(hex: 0xFFFFFF),
        cardElevated: Color(hex: 0xF1F5FB),
        cardBorder: Color(hex: 0xD8E2F0),
        textPrimary: Color(hex: 0x0F172A),
        textSecondary: Color(hex: 0x475569),
        brandOrange: Color(hex: 0xEA580C),
        brandCrimson: Color(hex: 0xE11D48),
        electricBlue: Color(hex: 0x2563EB),
        electricCyan: Color(hex: 0x0284C7),
        vividViolet: Color(hex: 0x7C3AED),
        liveEmerald: Color(hex: 0x059669),
        amberAlert: Color(hex: 0xD97706),
        dangerRed: Color(hex: 0xDC2626),
        emeraldSoftBg: Color(hex: 0xD1FAE5),
        blueSoftBg: Color(hex: 0xDBEAFE),
        orangeSoftBg: Color(hex: 0xFFEDD5),
        violetSoftBg: Color(hex: 0xEDE9FE),
        dangerSoftBg: Color(hex: 0xFEE2E2)
    )
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}
