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
    let accentPrimary: Color
    let accentSilver: Color
    let accentSlate: Color
    let liveTactical: Color
    let amberTactical: Color
    let dangerTactical: Color
    let heroOnAccent: Color
    let tacticalGreenBg: Color
    let slateSoftBg: Color
    let bronzeSoftBg: Color
    let silverSoftBg: Color
    let dangerSoftBg: Color

    var heroCtaGradient: LinearGradient {
        if isDark {
            return LinearGradient(
                colors: [Color(hex: 0xD8DEE9), Color(hex: 0x9AA3B2), Color(hex: 0x6E7785)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        } else {
            return LinearGradient(
                colors: [Color(hex: 0x2D333E), Color(hex: 0x1B1F27), Color(hex: 0x101217)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        }
    }

    var activeMicGradient: LinearGradient {
        LinearGradient(
            colors: [Color(hex: 0x2A313D), Color(hex: 0x1C212A), Color(hex: 0x12151B)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    var mutedMicGradient: LinearGradient {
        if isDark {
            return LinearGradient(colors: [Color(hex: 0x5A2529), Color(hex: 0x3A181B)], startPoint: .topLeading, endPoint: .bottomTrailing)
        } else {
            return LinearGradient(colors: [Color(hex: 0x8C2D32), Color(hex: 0x642024)], startPoint: .topLeading, endPoint: .bottomTrailing)
        }
    }

    var silverPillGradient: LinearGradient {
        LinearGradient(
            colors: isDark ? [Color(hex: 0x4B5563), Color(hex: 0x303642)] : [Color(hex: 0x374151), Color(hex: 0x1F2937)],
            startPoint: .leading,
            endPoint: .trailing
        )
    }

    var readyBannerGradient: LinearGradient {
        if isDark {
            return LinearGradient(colors: [Color(hex: 0x181D25), Color(hex: 0x12151B)], startPoint: .leading, endPoint: .trailing)
        } else {
            return LinearGradient(colors: [Color(hex: 0xF0F2F5), Color(hex: 0xE4E8EE)], startPoint: .leading, endPoint: .trailing)
        }
    }

    static let avatarGradients: [[Color]] = [
        [Color(hex: 0x4B5563), Color(hex: 0x1F2937)],
        [Color(hex: 0x64748B), Color(hex: 0x334155)],
        [Color(hex: 0x52525B), Color(hex: 0x27272A)],
        [Color(hex: 0x3F4E4F), Color(hex: 0x2C3639)],
        [Color(hex: 0x57534E), Color(hex: 0x292524)],
        [Color(hex: 0x475569), Color(hex: 0x1E293B)]
    ]

    static let dark = RiderPalette(
        isDark: true,
        bgCanvas: Color(hex: 0x0A0B0E),
        bgTopGlow: Color(hex: 0x171A21),
        cardSurface: Color(hex: 0x13161C),
        cardElevated: Color(hex: 0x1B1F27),
        cardBorder: Color(hex: 0x2B313D),
        textPrimary: Color(hex: 0xF1F3F6),
        textSecondary: Color(hex: 0x9CA3AF),
        accentPrimary: Color(hex: 0xD1D5DB),
        accentSilver: Color(hex: 0xAEB6C2),
        accentSlate: Color(hex: 0x7D899B),
        liveTactical: Color(hex: 0x4E9F76),
        amberTactical: Color(hex: 0xC8963E),
        dangerTactical: Color(hex: 0xC95454),
        heroOnAccent: Color(hex: 0x0D0F13),
        tacticalGreenBg: Color(hex: 0x12231B),
        slateSoftBg: Color(hex: 0x1E242E),
        bronzeSoftBg: Color(hex: 0x272014),
        silverSoftBg: Color(hex: 0x222731),
        dangerSoftBg: Color(hex: 0x2B1719)
    )

    static let light = RiderPalette(
        isDark: false,
        bgCanvas: Color(hex: 0xE7EAEF),
        bgTopGlow: Color(hex: 0xD7DCE4),
        cardSurface: Color(hex: 0xF6F7F9),
        cardElevated: Color(hex: 0xEBEEF3),
        cardBorder: Color(hex: 0xCBD2DC),
        textPrimary: Color(hex: 0x111318),
        textSecondary: Color(hex: 0x4B5563),
        accentPrimary: Color(hex: 0x1F242D),
        accentSilver: Color(hex: 0x525B6B),
        accentSlate: Color(hex: 0x3E4959),
        liveTactical: Color(hex: 0x2E7D58),
        amberTactical: Color(hex: 0x9A6B21),
        dangerTactical: Color(hex: 0xB33939),
        heroOnAccent: Color(hex: 0xF8FAFC),
        tacticalGreenBg: Color(hex: 0xDCEBE2),
        slateSoftBg: Color(hex: 0xDDE2EA),
        bronzeSoftBg: Color(hex: 0xEFE5D3),
        silverSoftBg: Color(hex: 0xE1E5EC),
        dangerSoftBg: Color(hex: 0xF2DCDC)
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
