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
                    // 1. Cockpit Header
                    headerCard

                    // 2. Quick Alert Banner
                    if let alert = viewModel.latestQuickAlert {
                        Button {
                            viewModel.dismissAlertBanner()
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text("\(alert.alertType.emoji) \(alert.senderName.uppercased())")
                                        .font(.caption.bold())
                                        .foregroundColor(.white.opacity(0.9))
                                    Text("\(alert.senderName) \(alert.alertType.spokenAnnouncement(s))!")
                                        .font(.subheadline.bold())
                                        .foregroundColor(.white)
                                }
                                Spacer()
                                Text("\(s.closeBtn) ✕")
                                    .font(.caption.bold())
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color.black.opacity(0.25))
                                    .cornerRadius(10)
                            }
                            .padding(16)
                            .background(LinearGradient(colors: [palette.brandOrange, palette.brandCrimson], startPoint: .leading, endPoint: .trailing))
                            .cornerRadius(20)
                        }
                    }

                    // 3. Giant Open-Mic / Mute Cockpit Orb
                    openMicCockpitCard

                    // 4. Active Convoy Telemetry Roster
                    rosterCard

                    // 5. Color-Coded 1-Tap Quick Voice Signals
                    quickAlertsCard

                    // 6. Voice & Headset Options
                    optionsCard

                    // 7. Recent Log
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

                    // 8. End Ride Button
                    Button {
                        showStopConfirm = true
                    } label: {
                        HStack {
                            Image(systemName: "phone.down.fill")
                            Text(s.endTouringBtn).font(.subheadline.bold())
                        }
                        .foregroundColor(palette.dangerRed)
                        .frame(maxWidth: .infinity)
                        .frame(height: 52)
                        .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.dangerRed, lineWidth: 1.5))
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
                    .background(palette.radarAccentGradient)
                    .cornerRadius(13)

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
                        .foregroundColor(palette.electricCyan)
                }
                Spacer()

                Button {
                    viewModel.toggleLanguage()
                } label: {
                    Text(viewModel.language.shortLabel)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 8)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                }

                Button {
                    viewModel.cycleThemeMode()
                } label: {
                    let icon = viewModel.themeMode == .system ? "circle.lefthalf.filled" : (viewModel.themeMode == .light ? "sun.max.fill" : "moon.fill")
                    Image(systemName: icon)
                        .foregroundColor(palette.brandOrange)
                        .frame(width: 36, height: 36)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                }

                Button {
                    showQrSheet = true
                } label: {
                    Image(systemName: "qrcode")
                        .foregroundColor(palette.electricBlue)
                        .frame(width: 36, height: 36)
                        .background(palette.blueSoftBg)
                        .cornerRadius(10)
                }
            }

            HStack(spacing: 8) {
                HStack(spacing: 4) {
                    Image(systemName: "headphones").font(.caption2)
                    Text(viewModel.audioGear.shortBadge).font(.caption2.bold())
                }
                .foregroundColor(palette.liveEmerald)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(palette.emeraldSoftBg)
                .cornerRadius(9)

                HStack(spacing: 4) {
                    Image(systemName: "sparkles").font(.caption2)
                    Text(s.autoNoiseBadge).font(.caption2.bold()).lineLimit(1)
                }
                .foregroundColor(palette.vividViolet)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal, 9)
                .padding(.vertical, 5)
                .background(palette.violetSoftBg)
                .cornerRadius(9)
            }
        }
        .padding(14)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var openMicCockpitCard: some View {
        Button {
            viewModel.toggleMute()
        } label: {
            VStack(spacing: 12) {
                ZStack {
                    Circle()
                        .fill(Color.white.opacity(viewModel.isTransmittingVoice ? 0.28 : 0.14))
                        .frame(width: 88, height: 88)
                    Circle()
                        .fill(Color.white.opacity(0.22))
                        .frame(width: 68, height: 68)
                    Image(systemName: viewModel.isMicMuted ? "mic.slash.fill" : "mic.fill")
                        .font(.system(size: 30, weight: .bold))
                        .foregroundColor(.white)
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
                    .foregroundColor(.white.opacity(0.9))
                    .multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 22)
            .padding(.horizontal, 16)
            .background(viewModel.isMicMuted ? palette.mutedMicGradient : palette.activeMicGradient)
            .cornerRadius(26)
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
                        .foregroundColor(palette.amberAlert)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 4)
                        .background(palette.orangeSoftBg)
                        .cornerRadius(8)
                }
            }

            // Self row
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
                        .foregroundColor(viewModel.isMicMuted ? palette.dangerRed : palette.liveEmerald)
                }
                Spacer()
            }
            .padding(12)
            .background(palette.cardElevated)
            .cornerRadius(15)

            if viewModel.peers.isEmpty {
                Text(s.waitingFriendsEmpty(viewModel.activeConvoy?.convoyName ?? "RiderMesh"))
                    .font(.caption)
                    .foregroundColor(palette.textSecondary)
                    .multilineTextAlignment(.center)
                    .frame(maxWidth: .infinity)
                    .padding(16)
                    .background(palette.cardElevated)
                    .cornerRadius(15)
            } else {
                ForEach(viewModel.peers) { peer in
                    peerRow(peer)
                }
            }
        }
        .padding(16)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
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
                        colors: isWaiting ? [palette.amberAlert, palette.brandOrange] : RiderPalette.avatarGradients[gradIdx],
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
                    case .direct1Hop: return "🟢 \(s.direct1Hop(rttTag, peer.audioGear))"
                    case .relayedMultiHop:
                        let via = peer.viaPeerName.map { " via \($0)" } ?? ""
                        return "🔵 \(s.relayMultiHop(peer.hopCount, via, rttTag))"
                    case .outOfRangeWaiting: return "⏳ \(s.outOfRangeWaiting)"
                    }
                }()
                Text(desc)
                    .font(.caption2.bold())
                    .foregroundColor(isWaiting ? palette.amberAlert : (isRelay ? palette.electricCyan : palette.liveEmerald))
                    .lineLimit(1)
            }
            Spacer()
            if !isWaiting {
                Text("\(peer.batteryPercent)%")
                    .font(.caption2)
                    .foregroundColor(peer.batteryPercent <= 20 ? palette.dangerRed : palette.textSecondary)
            }
        }
        .padding(12)
        .background(isWaiting ? palette.orangeSoftBg : palette.cardElevated)
        .cornerRadius(15)
        .overlay(
            RoundedRectangle(cornerRadius: 15)
                .stroke(peer.isSpeaking ? palette.liveEmerald : (isWaiting ? palette.amberAlert.opacity(0.5) : Color.clear), lineWidth: 1.5)
        )
    }

    private var quickAlertsCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(s.quickSignalsTitle)
                .font(.caption.bold())
                .foregroundColor(palette.textSecondary)
            HStack(spacing: 10) {
                alertButton(.waitForMe, accent: palette.amberAlert, softBg: palette.orangeSoftBg)
                alertButton(.hazardAhead, accent: palette.brandCrimson, softBg: palette.dangerSoftBg)
            }
            HStack(spacing: 10) {
                alertButton(.needFuel, accent: palette.electricBlue, softBg: palette.blueSoftBg)
                alertButton(.pullOver, accent: palette.vividViolet, softBg: palette.violetSoftBg)
            }
        }
        .padding(15)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }

    private func alertButton(_ type: QuickAlertType, accent: Color, softBg: Color) -> some View {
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
            .background(softBg)
            .cornerRadius(14)
            .overlay(RoundedRectangle(cornerRadius: 14).stroke(accent.opacity(0.45), lineWidth: 1))
        }
    }

    private var optionsCard: some View {
        VStack(spacing: 0) {
            Button {
                withAnimation { showOptions.toggle() }
            } label: {
                HStack {
                    Image(systemName: "slider.horizontal.3").foregroundColor(palette.vividViolet)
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
        .padding(15)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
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
                    .foregroundColor(palette.electricBlue)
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
                ToolbarItem(placement: .confirmationAction) {
                    Button(s.closeBtn) { showQrSheet = false }
                }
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
