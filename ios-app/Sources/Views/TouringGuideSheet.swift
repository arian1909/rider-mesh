import SwiftUI

struct TouringGuideSheet: View {
    let strings: AppStrings
    let palette: RiderPalette
    let onDismiss: () -> Void

    var body: some View {
        ZStack {
            palette.bgCanvas.ignoresSafeArea()
            ScrollView {
                VStack(spacing: 13) {
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            Text(strings.guideTitle)
                                .font(.title2.bold())
                                .foregroundColor(palette.heroOnAccent)
                            Text(strings.guideSubtitle)
                                .font(.caption)
                                .foregroundColor(palette.heroOnAccent.opacity(0.85))
                        }
                        Spacer()
                        Button(action: onDismiss) {
                            Image(systemName: "xmark")
                                .font(.body.bold())
                                .foregroundColor(palette.heroOnAccent)
                                .padding(10)
                                .background(palette.heroOnAccent.opacity(0.14))
                                .clipShape(Circle())
                        }
                    }
                    .padding(18)
                    .background(palette.heroCtaGradient)
                    .cornerRadius(20)

                    stepCard("1", icon: "headphones", accent: palette.liveTactical, softBg: palette.tacticalGreenBg, title: strings.guideStep1Title, body: strings.guideStep1Body)
                    stepCard("2", icon: "sparkles", accent: palette.accentPrimary, softBg: palette.silverSoftBg, title: strings.guideStep2Title, body: strings.guideStep2Body)
                    stepCard("3", icon: "point.3.connected.trianglepath.dotted", accent: palette.accentSlate, softBg: palette.slateSoftBg, title: strings.guideStep3Title, body: strings.guideStep3Body)
                    stepCard("4", icon: "iphone", accent: palette.amberTactical, softBg: palette.bronzeSoftBg, title: strings.guideStep4Title, body: strings.guideStep4Body)

                    Button(action: onDismiss) {
                        Text(strings.guideGotItBtn)
                            .font(.headline.bold())
                            .foregroundColor(palette.heroOnAccent)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 15)
                            .background(palette.accentPrimary)
                            .cornerRadius(15)
                    }
                    .padding(.top, 6)
                }
                .padding(18)
            }
        }
    }

    private func stepCard(_ num: String, icon: String, accent: Color, softBg: Color, title: String, body: String) -> some View {
        HStack(alignment: .top, spacing: 12) {
            Text(num)
                .font(.subheadline.bold())
                .foregroundColor(accent)
                .frame(width: 34, height: 34)
                .background(softBg)
                .clipShape(Circle())

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Image(systemName: icon)
                        .foregroundColor(accent)
                        .font(.subheadline.bold())
                    Text(title)
                        .font(.subheadline.bold())
                        .foregroundColor(palette.textPrimary)
                }
                Text(body)
                    .font(.caption)
                    .foregroundColor(palette.textSecondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(16)
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.cardBorder, lineWidth: 1))
    }
}
