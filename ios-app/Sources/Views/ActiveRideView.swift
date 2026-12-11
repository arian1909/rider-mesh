import CoreImage.CIFilterBuiltins
import SwiftUI

struct ActiveRideView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette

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
                VStack(spacing: 14) {
                    headerCard

                    if let alert = viewModel.latestQuickAlert {
                        Button {
                            viewModel.dismissAlertBanner()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text("\(alert.alertType.emoji) \(alert.senderName.uppercased())")
                                        .font(.caption.bold())
                                        .foregroundColor(palette.amberTactical)
                                    Text("\(alert.senderName) \(alert.alertType.spokenAnnouncement(s))!")
                                        .font(.subheadline.bold())
                                        .foregroundColor(palette.textPrimary)
                                }
                                Spacer()
                                Text("\(s.closeBtn) ✕")
                                    .font(.caption.bold())
                                    .foregroundColor(palette.textPrimary)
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

                    openMicCockpitCard
                    rosterCard
                    quickAlertsCard
                    optionsCard

                    if !viewModel.recentEvents.isEmpty {
                        VStack(alignment: .leading, spacing: 4) {
                            Text(s.meshActivityLogTitle)
                                .font(.caption2.bold())
                                .foregroundColor(palette.textSecondary)
                            ForEach(viewModel.recentEvents.prefix(3), id: \.self) { ev in
                                Text(ev)
                                    .font(.caption)
                                    .foregroundColor(palette.textPrimary)
                            }
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(13)
                        .background(palette.cardSurface)
                        .cornerRadius(16)
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.cardBorder, lineWidth: 1))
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
                Image(systemName: "point.3.connected.trianglepath.dotted")
                    .font(.title3.bold())
                    .foregroundColor(.white)
                    .frame(width: 42, height: 42)
                    .background(palette.silverPillGradient)
                    .cornerRadius(12)

                VStack(alignment: .leading, spacing: 2) {
                    Text(viewModel.activeConvoy?.convoyName ?? "RiderMesh")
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

                Button { viewModel.toggleLanguage() } label: {
                    Text(viewModel.language.shortLabel)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                }

                Button { viewModel.cycleThemeMode() } label: {
                    let icon = viewModel.themeMode == .system ? "circle.lefthalf.filled" : (viewModel.themeMode == .light ? "sun.max.fill" : "moon.fill")
                    Image(systemName: icon)
                        .foregroundColor(palette.accentSilver)
                        .frame(width: 36, height: 36)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                }

                Button { showQrSheet = true } label: {
                    Image(systemName: "qrcode")
                        .foregroundColor(palette.textPrimary)
                        .frame(width: 36, height: 36)
                        .background(palette.silverSoftBg)
                        .cornerRadius(10)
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

                HStack(spacing: 4) {
                    Image(systemName: "sparkles").font(.caption2)
                    Text(s.autoNoiseBadge).font(.caption2.bold()).lineLimit(1)
                }
                .foregroundColor(palette.textSecondary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(palette.slateSoftBg)
                .cornerRadius(9)
            }
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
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
                    let label = viewModel.bikeLabel.isEmpty ? viewModel.riderName : "\(viewModel.riderName) (\(viewModel.bikeLabel))"
                    Text("\(label) • \(s.youSuffix)")
                        .font(.subheadline.bold())
                        .foregroundColor(palette.textPrimary)
                    Text(viewModel.isMicMuted ? s.micMutedTitle : "🎧 \(viewModel.audioGear.shortBadge)")
                        .font(.caption2.bold())
                        .foregroundColor(viewModel.isMicMuted ? palette.dangerTactical : palette.liveTactical)
                }
                Spacer()
            }
            .padding(12)
            .background(palette.cardElevated)
            .cornerRadius(14)

            if viewModel.peers.isEmpty {
                Text(s.waitingFriendsEmpty(viewModel.activeConvoy?.convoyName ?? "RiderMesh"))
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
        let gradIdx = (abs(peer.nodeId.hashValue) % (RiderPalette.avatarGradients.count - 1)) + 1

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
                Text(peer.bikeLabel.isEmpty ? peer.displayName : "\(peer.displayName) • \(peer.bikeLabel)")
                    .font(.subheadline.bold())
                    .foregroundColor(palette.textPrimary)
                let rttTag = (peer.rttMs > 0 && !isWaiting) ? " • \(peer.rttMs)ms" : ""
                let desc: String = {
                    switch peer.connectionState {
                    case .direct1Hop: return "● \(s.direct1Hop(rttTag, peer.audioGear))"
                    case .relayedMultiHop:
                        let via = peer.viaPeerName.map { " via \($0)" } ?? ""
                        return "◆ \(s.relayMultiHop(peer.hopCount, via, rttTag))"
                    case .outOfRangeWaiting: return "⏳ \(s.outOfRangeWaiting)"
                    }
                }()
                Text(desc)
                    .font(.caption2.bold())
                    .foregroundColor(isWaiting ? palette.amberTactical : (isRelay ? palette.accentSilver : palette.liveTactical))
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
            HStack(spacing: 6) {
                Text(type.emoji)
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
                Text(s.inviteQrDesc(viewModel.activeConvoy?.convoyName ?? "RiderMesh"))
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
}
