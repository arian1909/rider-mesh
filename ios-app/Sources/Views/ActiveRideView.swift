import CoreImage.CIFilterBuiltins
import SwiftUI

struct ActiveRideView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette

    @State private var activeTab = 0 // 0 = Intercom, 1 = Map & Radar
    @State private var showQrSheet = false
    @State private var showStopConfirm = false
    @State private var showOptions = false

    private var s: AppStrings { viewModel.strings }
    private var connectedCount: Int {
        viewModel.peers.filter { $0.connectionState != .outOfRangeWaiting }.count
    }
    private var waitingCount: Int {
        viewModel.peers.filter { $0.connectionState == .outOfRangeWaiting }.count
    }

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [palette.bgTopGlow, palette.bgCanvas, palette.bgCanvas],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 12) {
                    headerCard
                    tabSwitcherBar

                    if let notice = viewModel.latestActionNotice {
                        actionNoticeBannerView(notice)
                    }

                    if let sos = viewModel.activeSosAlert {
                        sosBannerView(sos)
                    }

                    if let alert = viewModel.latestQuickAlert {
                        Button {
                            viewModel.dismissAlertBanner()
                        } label: {
                            HStack(spacing: 10) {
                                KonvoxVectorIcon(kind: alert.alertType.iconKind, tint: palette.amberTactical, size: 22)
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(alert.senderName.uppercased())
                                        .font(.caption.bold())
                                        .foregroundColor(palette.amberTactical)
                                    Text("\(alert.senderName) \(alert.alertType.spokenAnnouncement(s))!")
                                        .font(.subheadline.bold())
                                        .foregroundColor(palette.textPrimary)
                                }
                                Spacer()
                                HStack(spacing: 4) {
                                    KonvoxVectorIcon(kind: .closeX, tint: palette.textPrimary, size: 11)
                                    Text(s.closeBtn).font(.caption.bold()).foregroundColor(palette.textPrimary)
                                }
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(palette.cardSurface)
                                .cornerRadius(9)
                            }
                            .padding(15)
                            .background(palette.bronzeSoftBg)
                            .cornerRadius(18)
                            .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.amberTactical, lineWidth: 1.5))
                        }
                    }

                    if let statusBanner = viewModel.latestStatusBanner {
                        Button {
                            viewModel.dismissStatusBanner()
                        } label: {
                            HStack(spacing: 10) {
                                KonvoxVectorIcon(kind: statusBanner.status.iconKind, tint: palette.accentSilver, size: 19)
                                Text("\(statusBanner.senderName) \(statusBanner.status.spokenText(s))")
                                    .font(.caption.bold())
                                    .foregroundColor(palette.textPrimary)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                KonvoxVectorIcon(kind: .closeX, tint: palette.textSecondary, size: 12)
                            }
                            .padding(13)
                            .background(palette.slateSoftBg)
                            .cornerRadius(16)
                            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.accentSilver, lineWidth: 1))
                        }
                    }

                    if activeTab == 0 {
                        cockpitIntercomDock
                        ConvoyRadarMapView(viewModel: viewModel, palette: palette)
                        quickAlertsCard
                    } else {
                        openMicCockpitCard
                        rosterCard
                        quickAlertsCard
                    }

                    optionsCard

                    if !viewModel.recentEvents.isEmpty {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                HStack(spacing: 7) {
                                    KonvoxVectorIcon(kind: .meshNodes, tint: palette.accentSilver, size: 15)
                                    Text(s.meshActivityLogTitle)
                                        .font(.caption.bold())
                                        .foregroundColor(palette.textPrimary)
                                }
                                Spacer()
                                Text("\(viewModel.recentEvents.count)")
                                    .font(.caption2.bold())
                                    .foregroundColor(palette.accentSilver)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 3)
                                    .background(palette.silverSoftBg)
                                    .cornerRadius(8)
                            }
                            if viewModel.hybridRelayEnabled {
                                let rlyColor: Color = {
                                    switch viewModel.relayStatusLabel {
                                    case "RLY:STB": return palette.liveTactical
                                    case "RLY:MQTT": return palette.amberTactical
                                    default: return palette.textSecondary
                                    }
                                }()
                                Text("\(viewModel.relayStatusLabel) • \(s.modeHybridBtn)")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundColor(rlyColor)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .padding(.horizontal, 9)
                                    .padding(.vertical, 5)
                                    .background(palette.cardElevated)
                                    .cornerRadius(9)
                            }
                            ForEach(viewModel.recentEvents.prefix(4), id: \.self) { rawEvent in
                                let parsed = parseActivityLogEntry(rawEvent)
                                let tint: Color = {
                                    switch parsed.level {
                                    case "LIVE": return palette.liveTactical
                                    case "DANGER": return palette.dangerTactical
                                    case "AMBER": return palette.amberTactical
                                    default: return palette.accentSilver
                                    }
                                }()
                                HStack(spacing: 9) {
                                    KonvoxVectorIcon(kind: parsed.iconKind, tint: tint, size: 14)
                                        .frame(width: 26, height: 26)
                                        .background(tint.opacity(0.16))
                                        .cornerRadius(8)
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(parsed.tagLabel)
                                            .font(.system(size: 10, weight: .heavy))
                                            .foregroundColor(tint)
                                        Text(parsed.message)
                                            .font(.caption)
                                            .foregroundColor(palette.textPrimary)
                                            .lineLimit(2)
                                    }
                                    Spacer(minLength: 0)
                                }
                                .padding(.horizontal, 11)
                                .padding(.vertical, 8)
                                .background(palette.cardElevated)
                                .cornerRadius(12)
                                .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder.opacity(0.7), lineWidth: 1))
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(14)
                        .background(palette.cardSurface)
                        .cornerRadius(20)
                        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
                    }

                    Button {
                        showStopConfirm = true
                    } label: {
                        HStack {
                            Image(systemName: "phone.down.fill")
                            Text(s.endTouringBtn).font(.subheadline.bold())
                        }
                        .foregroundColor(palette.dangerTactical)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.dangerTactical, lineWidth: 1.5))
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
            }

            // Full-Screen 15s Auto Crash Countdown Overlay
            if viewModel.crashCountdown.isCountingDown {
                ZStack {
                    Color(hex: 0x1C0B0D).opacity(0.95).ignoresSafeArea()
                    VStack(spacing: 18) {
                        KonvoxVectorIcon(kind: .sosShield, tint: Color(hex: 0xFCA5A5), size: 64)
                        Text(s.sosCountdownTitle)
                            .font(.title2.bold())
                            .foregroundColor(.white)
                            .multilineTextAlignment(.center)
                        Text("\(viewModel.crashCountdown.remainingSeconds)")
                            .font(.system(size: 68, weight: .black))
                            .foregroundColor(Color(hex: 0xFCA5A5))
                        Text(s.sosCountdownDesc(viewModel.crashCountdown.remainingSeconds))
                            .font(.subheadline)
                            .foregroundColor(Color(hex: 0xE5E7EB))
                            .multilineTextAlignment(.center)
                        Button {
                            viewModel.cancelCrashCountdown()
                        } label: {
                            Text(s.sosCancelSafeBtn)
                                .font(.headline.bold())
                                .foregroundColor(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 62)
                                .background(palette.liveTactical)
                                .cornerRadius(18)
                        }
                        Button {
                            viewModel.triggerManualSos()
                        } label: {
                            Text(s.sosSendNowBtn)
                                .font(.subheadline.bold())
                                .foregroundColor(Color(hex: 0xFCA5A5))
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .overlay(RoundedRectangle(cornerRadius: 14).stroke(Color(hex: 0xFCA5A5), lineWidth: 1.5))
                        }
                    }
                    .padding(24)
                }
            }
        }
        .sheet(isPresented: $showQrSheet) { qrInviteSheet }
        .alert(s.endConfirmTitle, isPresented: $showStopConfirm) {
            Button(s.endConfirmYes, role: .destructive) { viewModel.stopRide() }
            Button(s.endConfirmKeepRiding, role: .cancel) {}
        } message: {
            Text(s.endConfirmDesc)
        }
    }

    private var headerCard: some View {
        VStack(spacing: 10) {
            HStack(spacing: 10) {
                KonvoxBrandMark(size: 42, palette: palette)

                VStack(alignment: .leading, spacing: 2) {
                    Text(viewModel.activeConvoy?.convoyName ?? "KONVOX")
                        .font(.headline.bold())
                        .foregroundColor(palette.textPrimary)
                        .lineLimit(1)
                    let pinLabel = viewModel.activeConvoy?.pinCode.isEmpty == false
                        ? "\(s.pinPrefix) \(viewModel.activeConvoy?.pinCode ?? "")"
                        : s.noPinBadge
                    Text("\(s.codePrefix) \(viewModel.activeConvoy?.convoyId ?? "-") • \(pinLabel)")
                        .font(.caption.bold())
                        .foregroundColor(palette.accentSilver)
                }
                Spacer()

                HStack(spacing: 6) {
                    Button { viewModel.toggleLanguage() } label: {
                        Text(viewModel.language.shortLabel)
                            .font(.caption.bold())
                            .foregroundColor(palette.textPrimary)
                            .padding(.horizontal, 10)
                            .frame(height: 34)
                            .background(palette.cardElevated)
                            .cornerRadius(10)
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }

                    Button { viewModel.cycleThemeMode() } label: {
                        let icon = viewModel.themeMode == .system ? "circle.lefthalf.filled" : (viewModel.themeMode == .light ? "sun.max.fill" : "moon.fill")
                        Image(systemName: icon)
                            .foregroundColor(palette.accentSilver)
                            .frame(width: 34, height: 34)
                            .background(palette.cardElevated)
                            .cornerRadius(10)
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }

                    Button { showQrSheet = true } label: {
                        Image(systemName: "qrcode")
                            .foregroundColor(palette.textPrimary)
                            .frame(width: 34, height: 34)
                            .background(palette.silverSoftBg)
                            .cornerRadius(10)
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }
                }
            }

            HStack(spacing: 8) {
                HStack(spacing: 4) {
                    Image(systemName: "headphones").font(.caption2)
                    Text(viewModel.audioGear.shortBadge).font(.caption2.bold())
                }
                .foregroundColor(palette.liveTactical)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(palette.tacticalGreenBg)
                .cornerRadius(9)

                let isSelfCaptain = viewModel.activeConvoy?.isCreator == true
                let peerCaptain = viewModel.peers.first { $0.isRoadCaptain }
                if isSelfCaptain || peerCaptain != nil {
                    let capText = isSelfCaptain
                        ? "\(s.roadCaptainBadge) • \(s.youSuffix)"
                        : "\(s.roadCaptainBadge) • \(peerCaptain?.displayName ?? "")"
                    HStack(spacing: 5) {
                        KonvoxVectorIcon(kind: .motoChevron, tint: palette.amberTactical, size: 12)
                        Text(capText)
                            .font(.system(size: 11, weight: .heavy))
                            .lineLimit(1)
                    }
                    .foregroundColor(palette.amberTactical)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(palette.bronzeSoftBg)
                    .cornerRadius(9)
                    .overlay(RoundedRectangle(cornerRadius: 9).stroke(palette.amberTactical.opacity(0.55), lineWidth: 1))
                }
                Spacer(minLength: 0)
                if viewModel.hybridRelayEnabled {
                    let rlyColor: Color = {
                        switch viewModel.relayStatusLabel {
                        case "RLY:STB": return palette.liveTactical
                        case "RLY:MQTT": return palette.amberTactical
                        default: return palette.textSecondary
                        }
                    }()
                    Text(viewModel.relayStatusLabel)
                        .font(.system(size: 10, weight: .heavy))
                        .foregroundColor(rlyColor)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 5)
                        .background(palette.cardElevated)
                        .cornerRadius(9)
                        .overlay(RoundedRectangle(cornerRadius: 9).stroke(rlyColor.opacity(0.55), lineWidth: 1))
                }
            }

            HStack(spacing: 3) {
                Button {
                    viewModel.setHybridRelayEnabled(false)
                } label: {
                    Text(s.modeOfflineBtn)
                        .font(.system(size: 11, weight: .heavy))
                        .foregroundColor(!viewModel.hybridRelayEnabled ? palette.heroOnAccent : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                        .background(!viewModel.hybridRelayEnabled ? palette.accentPrimary : Color.clear)
                        .cornerRadius(8)
                }
                Button {
                    viewModel.setHybridRelayEnabled(true)
                } label: {
                    Text(s.modeHybridBtn)
                        .font(.system(size: 11, weight: .heavy))
                        .foregroundColor(viewModel.hybridRelayEnabled ? palette.heroOnAccent : palette.textSecondary)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 6)
                        .background(viewModel.hybridRelayEnabled ? palette.accentPrimary : Color.clear)
                        .cornerRadius(8)
                }
            }
            .padding(3)
            .background(palette.cardElevated)
            .cornerRadius(11)
            .overlay(RoundedRectangle(cornerRadius: 11).stroke(palette.cardBorder, lineWidth: 1))
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var tabSwitcherBar: some View {
        HStack(spacing: 4) {
            tabChip(kind: .tacticalMap, title: s.tabCockpit, selected: activeTab == 0) { activeTab = 0 }
            tabChip(kind: .headsetGear, title: s.tabConvoySetup, selected: activeTab == 1) { activeTab = 1 }
        }
        .padding(4)
        .background(palette.cardSurface)
        .cornerRadius(15)
        .overlay(RoundedRectangle(cornerRadius: 15).stroke(palette.cardBorder, lineWidth: 1))
    }

    private func actionNoticeBannerView(_ notice: ActionNoticeBanner) -> some View {
        let pair: (Color, Color) = {
            switch notice.tone {
            case .live: return (palette.tacticalGreenBg, palette.liveTactical)
            case .amber: return (palette.bronzeSoftBg, palette.amberTactical)
            case .danger: return (palette.dangerSoftBg, palette.dangerTactical)
            case .info: return (palette.silverSoftBg, palette.accentSilver)
            }
        }()
        return Button {
            viewModel.dismissActionNotice()
        } label: {
            HStack(spacing: 9) {
                KonvoxVectorIcon(kind: notice.iconKind, tint: pair.1, size: 18)
                VStack(alignment: .leading, spacing: 2) {
                    Text(notice.title)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    if !notice.subtitle.isEmpty {
                        Text(notice.subtitle)
                            .font(.caption2)
                            .foregroundColor(palette.textSecondary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                }
                KonvoxVectorIcon(kind: .closeX, tint: palette.textSecondary, size: 12)
            }
            .padding(.horizontal, 13)
            .padding(.vertical, 10)
            .background(pair.0)
            .cornerRadius(15)
            .overlay(RoundedRectangle(cornerRadius: 15).stroke(pair.1, lineWidth: 1.2))
        }
    }

    private var cockpitIntercomDock: some View {
        HStack(spacing: 12) {
            Button { viewModel.toggleMute() } label: {
                HStack(spacing: 10) {
                    ZStack {
                        Circle()
                            .fill(
                                viewModel.isMicMuted ? palette.dangerTactical.opacity(0.24)
                                    : (viewModel.isTransmittingVoice ? palette.liveTactical.opacity(0.28) : Color.white.opacity(0.14))
                            )
                            .frame(width: 44, height: 44)
                        Image(systemName: viewModel.isMicMuted ? "mic.slash.fill" : "mic.fill")
                            .font(.system(size: 18, weight: .bold))
                            .foregroundColor(
                                viewModel.isMicMuted ? Color(hex: 0xFCA5A5)
                                    : (viewModel.isTransmittingVoice ? Color(hex: 0x6EE7B7) : Color(hex: 0xE5E7EB))
                            )
                    }

                    VStack(alignment: .leading, spacing: 2) {
                        Text(viewModel.isMicMuted ? s.micMutedTitle : (viewModel.isTransmittingVoice ? s.micSpeakingTitle : s.micOpenTitle))
                            .font(.caption.bold())
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(viewModel.isMicMuted ? s.micMutedHint : s.autoNoiseBadge)
                            .font(.caption2)
                            .foregroundColor(Color(hex: 0xD1D5DB))
                            .lineLimit(1)
                    }
                    Spacer(minLength: 0)
                }
            }

            Button { activeTab = 1 } label: {
                Text("\(connectedCount + 1) Rider")
                    .font(.caption2.bold())
                    .foregroundColor(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(Color.white.opacity(0.14))
                    .cornerRadius(10)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
        .background(viewModel.isMicMuted ? palette.mutedMicGradient : palette.activeMicGradient)
        .cornerRadius(18)
        .overlay(
            RoundedRectangle(cornerRadius: 18)
                .stroke(viewModel.isMicMuted ? palette.dangerTactical : (viewModel.isTransmittingVoice ? palette.liveTactical : palette.cardBorder), lineWidth: 1.4)
        )
    }

    private func tabChip(kind: KonvoxIconKind, title: String, selected: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                KonvoxVectorIcon(kind: kind, tint: selected ? palette.heroOnAccent : palette.textSecondary, size: 15)
                Text(title)
                    .font(.caption.bold())
                    .foregroundColor(selected ? palette.heroOnAccent : palette.textSecondary)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 10)
            .background(selected ? palette.accentPrimary : Color.clear)
            .cornerRadius(11)
        }
    }

    private var quickMuteCompactBar: some View {
        Button { viewModel.toggleMute() } label: {
            HStack(spacing: 8) {
                Image(systemName: viewModel.isMicMuted ? "mic.slash.fill" : "mic.fill")
                    .foregroundColor(viewModel.isMicMuted ? palette.dangerTactical : palette.liveTactical)
                Text(viewModel.isMicMuted ? s.micMutedTitle : (viewModel.isTransmittingVoice ? s.micSpeakingTitle : s.micOpenTitle))
                    .font(.caption.bold())
                    .foregroundColor(palette.textPrimary)
                Spacer()
                Text(viewModel.isMicMuted ? "UNMUTE" : "MUTE")
                    .font(.caption2.bold())
                    .foregroundColor(viewModel.isMicMuted ? palette.dangerTactical : palette.liveTactical)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(viewModel.isMicMuted ? palette.dangerSoftBg : palette.tacticalGreenBg)
            .cornerRadius(15)
            .overlay(RoundedRectangle(cornerRadius: 15).stroke(viewModel.isMicMuted ? palette.dangerTactical : palette.liveTactical, lineWidth: 1.2))
        }
    }

    private func sosBannerView(_ sos: SosAlertEvent) -> some View {
        let distStr: String = {
            guard let fix = viewModel.localGpsFix else { return "-" }
            return GeoMath.formatDistance(GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: sos.latitude, lon2: sos.longitude))
        }()
        let medSuffix = sos.medicalTag.isEmpty ? "" : " • \(sos.medicalTag)"
        return VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                KonvoxVectorIcon(kind: .sosShield, tint: palette.dangerTactical, size: 22)
                Text(s.sosActiveBannerTitle(sos.senderName))
                    .font(.caption.bold())
                    .foregroundColor(palette.dangerTactical)
            }
            Text(s.sosActiveBannerSub(distStr, sos.preImpactSpeedKmh, medSuffix))
                .font(.subheadline.bold())
                .foregroundColor(palette.textPrimary)
            HStack(spacing: 8) {
                Button { activeTab = 0 } label: {
                    Text(s.tabMapRadar)
                        .font(.caption.bold())
                        .foregroundColor(.white)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background(palette.dangerTactical)
                        .cornerRadius(10)
                }
                Button { viewModel.dismissSosBanner() } label: {
                    Text(s.sosDismissBtn)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.dangerTactical, lineWidth: 1))
                }
            }
        }
        .padding(14)
        .background(palette.dangerSoftBg)
        .cornerRadius(18)
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.dangerTactical, lineWidth: 2))
    }

    private var openMicCockpitCard: some View {
        Button {
            viewModel.toggleMute()
        } label: {
            VStack(spacing: 12) {
                ZStack {
                    Circle()
                        .fill(
                            viewModel.isMicMuted
                                ? palette.dangerTactical.opacity(0.22)
                                : (viewModel.isTransmittingVoice ? palette.liveTactical.opacity(0.25) : Color.white.opacity(0.08))
                        )
                        .frame(width: 88, height: 88)
                    Circle()
                        .fill(Color.white.opacity(0.14))
                        .frame(width: 68, height: 68)
                    Image(systemName: viewModel.isMicMuted ? "mic.slash.fill" : "mic.fill")
                        .font(.system(size: 30, weight: .bold))
                        .foregroundColor(
                            viewModel.isMicMuted
                                ? Color(hex: 0xFCA5A5)
                                : (viewModel.isTransmittingVoice ? Color(hex: 0x6EE7B7) : Color(hex: 0xE5E7EB))
                        )
                }

                Text(
                    viewModel.isMicMuted ? s.micMutedTitle
                        : (viewModel.isTransmittingVoice ? s.micSpeakingTitle : s.micOpenTitle)
                )
                .font(.headline.bold())
                .foregroundColor(.white)
                .multilineTextAlignment(.center)

                Text(viewModel.isMicMuted ? s.micMutedHint : s.micOpenHint)
                    .font(.caption)
                    .foregroundColor(Color(hex: 0xD1D5DB))
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 22)
            .padding(.horizontal, 16)
            .background(viewModel.isMicMuted ? palette.mutedMicGradient : palette.activeMicGradient)
            .cornerRadius(24)
            .overlay(
                RoundedRectangle(cornerRadius: 24)
                    .stroke(
                        viewModel.isMicMuted ? palette.dangerTactical : (viewModel.isTransmittingVoice ? palette.liveTactical : palette.cardBorder),
                        lineWidth: 1.5
                    )
            )
        }
    }

    private var rosterCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text(s.convoyMembersTitle(connectedCount + 1))
                    .font(.subheadline.bold())
                    .foregroundColor(palette.textPrimary)
                Spacer()
                if waitingCount > 0 {
                    Text(s.laggingCountBadge(waitingCount))
                        .font(.caption2.bold())
                        .foregroundColor(palette.amberTactical)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(palette.bronzeSoftBg)
                        .cornerRadius(8)
                }
            }

            HStack(spacing: 12) {
                Text(String(viewModel.riderName.prefix(1)).uppercased())
                    .font(.subheadline.bold())
                    .foregroundColor(.white)
                    .frame(width: 38, height: 38)
                    .background(LinearGradient(colors: RiderPalette.avatarGradients[0], startPoint: .topLeading, endPoint: .bottomTrailing))
                    .clipShape(Circle())

                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        let label = viewModel.bikeLabel.isEmpty ? viewModel.riderName : "\(viewModel.riderName) (\(viewModel.bikeLabel))"
                        Text("\(label) • \(s.youSuffix)")
                            .font(.subheadline.bold())
                            .foregroundColor(palette.textPrimary)
                        if viewModel.activeConvoy?.isCreator == true {
                            Text(s.roadCaptainBadge)
                                .font(.system(size: 9.5, weight: .heavy))
                                .foregroundColor(palette.amberTactical)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(palette.bronzeSoftBg)
                                .cornerRadius(6)
                                .overlay(RoundedRectangle(cornerRadius: 6).stroke(palette.amberTactical.opacity(0.6), lineWidth: 1))
                        }
                    }
                    let spd = viewModel.localGpsFix.map { " • \(Int($0.speedKmh.rounded())) km/h" } ?? ""
                    Text(viewModel.isMicMuted ? s.micMutedTitle : "\(viewModel.audioGear.shortBadge)\(spd)")
                        .font(.caption2.bold())
                        .foregroundColor(viewModel.isMicMuted ? palette.dangerTactical : palette.liveTactical)
                }
                Spacer()
            }
            .padding(12)
            .background(palette.cardElevated)
            .cornerRadius(14)

            if viewModel.peers.isEmpty {
                Text(s.waitingFriendsEmpty(viewModel.activeConvoy?.convoyName ?? "KONVOX"))
                    .font(.caption)
                    .foregroundColor(palette.textSecondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(16)
                    .background(palette.cardElevated)
                    .cornerRadius(14)
            } else {
                ForEach(viewModel.peers) { peer in
                    peerRow(peer)
                }
            }
        }
        .padding(15)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private func peerRow(_ peer: RiderPeer) -> some View {
        let isWaiting = peer.connectionState == .outOfRangeWaiting
        let isRelay = peer.connectionState == .relayedMultiHop
        let isInternetOnly = peer.connectionState == .internetRelayOnly
        let gradIdx = (abs(peer.nodeId.hashValue) % (RiderPalette.avatarGradients.count - 1)) + 1

        let distTag: String = {
            guard let fix = viewModel.localGpsFix, let lat = peer.latitude, let lon = peer.longitude else { return "" }
            return " • \(GeoMath.formatDistance(GeoMath.haversineMeters(lat1: fix.latitude, lon1: fix.longitude, lat2: lat, lon2: lon)))"
        }()

        return HStack(spacing: 12) {
            Text(String(peer.displayName.prefix(1)).uppercased())
                .font(.subheadline.bold())
                .foregroundColor(.white)
                .frame(width: 38, height: 38)
                .background(
                    LinearGradient(
                        colors: RiderPalette.avatarGradients[gradIdx],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .clipShape(Circle())

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    let nameTitle = peer.bikeLabel.isEmpty ? peer.displayName : "\(peer.displayName) • \(peer.bikeLabel)"
                    Text("\(nameTitle)\(distTag)")
                        .font(.subheadline.bold())
                        .foregroundColor(palette.textPrimary)
                    if peer.isRoadCaptain {
                        Text(s.roadCaptainBadge)
                            .font(.system(size: 9.5, weight: .heavy))
                            .foregroundColor(palette.amberTactical)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(palette.bronzeSoftBg)
                            .cornerRadius(6)
                            .overlay(RoundedRectangle(cornerRadius: 6).stroke(palette.amberTactical.opacity(0.6), lineWidth: 1))
                    }
                }
                let rttTag = (peer.rttMs > 0 && !isWaiting && !isInternetOnly) ? " • \(peer.rttMs)ms" : ""
                let desc: String = {
                    switch peer.connectionState {
                    case .direct1Hop: return s.direct1Hop(rttTag, peer.audioGear)
                    case .relayedMultiHop:
                        let via = peer.viaPeerName.map { " via \($0)" } ?? ""
                        return s.relayMultiHop(peer.hopCount, via, rttTag)
                    case .internetRelayOnly:
                        return "\(s.internetRelayOnly) • \(Int(peer.speedKmh.rounded())) km/h"
                    case .outOfRangeWaiting:
                        return peer.isLastSeenPinFrozen ? "\(s.outOfRangeWaiting) (\(s.lastSeenPinFrozen))" : s.outOfRangeWaiting
                    }
                }()
                Text(desc)
                    .font(.caption2.bold())
                    .foregroundColor(isWaiting ? palette.amberTactical : ((isRelay || isInternetOnly) ? palette.accentSilver : palette.liveTactical))
                    .lineLimit(1)
            }
            Spacer()
            if !isWaiting {
                Text("\(peer.batteryPercent)%")
                    .font(.caption2)
                    .foregroundColor(peer.batteryPercent <= 20 ? palette.dangerTactical : palette.textSecondary)
            }
        }
        .padding(12)
        .background(isWaiting ? palette.bronzeSoftBg : palette.cardElevated)
        .cornerRadius(14)
        .overlay(
            RoundedRectangle(cornerRadius: 14)
                .stroke(peer.isSpeaking ? palette.liveTactical : (isWaiting ? palette.amberTactical.opacity(0.5) : Color.clear), lineWidth: 1.5)
        )
    }

    private var quickAlertsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(s.quickSignalsTitle)
                .font(.caption.bold())
                .foregroundColor(palette.textSecondary)
            HStack(spacing: 10) {
                alertButton(.waitForMe, accent: palette.amberTactical)
                alertButton(.hazardAhead, accent: palette.dangerTactical)
            }
            HStack(spacing: 10) {
                alertButton(.needFuel, accent: palette.textPrimary)
                alertButton(.pullOver, accent: palette.textPrimary)
            }
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private func alertButton(_ type: QuickAlertType, accent: Color) -> some View {
        Button {
            viewModel.sendQuickAlert(type)
        } label: {
            HStack(spacing: 7) {
                KonvoxVectorIcon(kind: type.iconKind, tint: accent, size: 16)
                Text(type.buttonLabel(s))
                    .font(.caption.bold())
                    .foregroundColor(accent)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .frame(height: 50)
            .background(palette.cardElevated)
            .cornerRadius(13)
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private var optionsCard: some View {
        VStack(spacing: 0) {
            Button {
                withAnimation { showOptions.toggle() }
            } label: {
                HStack {
                    Image(systemName: "slider.horizontal.3").foregroundColor(palette.accentSilver)
                    Text(s.rideOptionsTitle).font(.subheadline.bold()).foregroundColor(palette.textPrimary)
                    Spacer()
                    Image(systemName: showOptions ? "chevron.up" : "chevron.down").foregroundColor(palette.textSecondary)
                }
            }
            if showOptions {
                VStack(spacing: 12) {
                    Toggle(isOn: Binding(get: { viewModel.voiceAlertsEnabled }, set: { viewModel.toggleVoiceAlerts($0) })) {
                        VStack(alignment: .leading) {
                            Text(s.voiceAlertsToggleTitle).font(.caption.bold()).foregroundColor(palette.textPrimary)
                            Text(s.voiceAlertsToggleSub).font(.caption2).foregroundColor(palette.textSecondary)
                        }
                    }
                    Toggle(isOn: Binding(get: { viewModel.twsButtonMuteEnabled }, set: { viewModel.toggleTwsButtonMute($0) })) {
                        VStack(alignment: .leading) {
                            Text(s.twsButtonToggleTitle).font(.caption.bold()).foregroundColor(palette.textPrimary)
                            Text(s.twsButtonToggleSub).font(.caption2).foregroundColor(palette.textSecondary)
                        }
                    }
                    Toggle(isOn: Binding(get: { viewModel.crashDetectionEnabled }, set: { viewModel.toggleCrashDetection($0) })) {
                        VStack(alignment: .leading) {
                            Text(s.crashDetectionToggleTitle).font(.caption.bold()).foregroundColor(palette.textPrimary)
                            Text(s.crashDetectionToggleSub).font(.caption2).foregroundColor(palette.textSecondary)
                        }
                    }
                    if viewModel.hybridRelayEnabled {
                        Toggle(isOn: Binding(get: { viewModel.forceVoiceRelay4g }, set: { viewModel.setForceVoiceRelay4g($0) })) {
                            VStack(alignment: .leading) {
                                Text(s.voiceRelayToggleTitle).font(.caption.bold()).foregroundColor(palette.textPrimary)
                                Text(s.voiceRelayToggleSub).font(.caption2).foregroundColor(palette.textSecondary)
                            }
                        }
                    }
                }
                .padding(.top, 12)
            }
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var qrInviteSheet: some View {
        NavigationView {
            VStack(spacing: 16) {
                Text(s.inviteQrDesc(viewModel.activeConvoy?.convoyName ?? "KONVOX"))
                    .font(.subheadline)
                    .foregroundColor(palette.textSecondary)
                    .multilineTextAlignment(.center)
                Text(viewModel.activeConvoy?.convoyId ?? "-")
                    .font(.system(size: 36, weight: .heavy))
                    .foregroundColor(palette.textPrimary)
                if let convoy = viewModel.activeConvoy, let qr = generateQrImage(convoy.toQrPayload()) {
                    Image(uiImage: qr)
                        .interpolation(.none)
                        .resizable()
                        .frame(width: 200, height: 200)
                        .cornerRadius(14)
                }
                Spacer()
            }
            .padding(24)
            .navigationTitle(s.inviteQrTitle)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button(s.closeBtn) { showQrSheet = false } }
            }
        }
    }

    private func generateQrImage(_ string: String) -> UIImage? {
        let context = CIContext()
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        guard let outputImage = filter.outputImage else { return nil }
        let scaled = outputImage.transformed(by: CGAffineTransform(scaleX: 8, y: 8))
        guard let cgimg = context.createCGImage(scaled, from: scaled.extent) else { return nil }
        return UIImage(cgImage: cgimg)
    }

    private func parseActivityLogEntry(_ raw: String) -> (tagLabel: String, message: String, iconKind: KonvoxIconKind, level: String) {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        var tag = "INFO"
        var body = trimmed
        if trimmed.hasPrefix("["), let closeIdx = trimmed.firstIndex(of: "]"), closeIdx > trimmed.index(after: trimmed.startIndex) {
            tag = String(trimmed[trimmed.index(after: trimmed.startIndex)..<closeIdx]).uppercased()
            let after = trimmed.index(after: closeIdx)
            if after < trimmed.endIndex {
                body = String(trimmed[after...]).trimmingCharacters(in: .whitespaces)
            }
        }
        switch tag {
        case "LIVE": return ("LIVE", body, .meshNodes, "LIVE")
        case "JOIN", "SYNC": return ("MESH", body, .meshNodes, "LIVE")
        case "ALERT", "WARN": return ("SINYAL", body, .hazardTriangle, "AMBER")
        case "SOS": return ("SOS", body, .sosShield, "DANGER")
        case "STATUS": return ("STATUS", body, .trafficSignal, "INFO")
        case "PIN", "GPS": return ("LOKASI", body, .tacticalMap, "INFO")
        case "WAIT": return ("JARAK", body, .waitClock, "AMBER")
        default: return (tag, body, .meshNodes, "INFO")
        }
    }
}
