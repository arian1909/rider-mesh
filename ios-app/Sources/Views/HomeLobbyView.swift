import SwiftUI

struct HomeLobbyView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette
    let onOpenGuide: () -> Void

    @State private var showEditProfile = false
    @State private var showCreateConvoy = false
    @State private var showManualJoin = false
    @State private var pinTarget: DiscoveredConvoy?

    @State private var nameInput = ""
    @State private var bikeInput = ""
    @State private var convoyNameInput = ""
    @State private var convoyPinInput = ""
    @State private var manualCodeInput = ""
    @State private var manualPinInput = ""
    @State private var promptPinInput = ""
    @State private var promptPinError = false

    private var s: AppStrings { viewModel.strings }

    var body: some View {
        ZStack {
            LinearGradient(
                colors: [palette.bgTopGlow, palette.bgCanvas, palette.bgCanvas],
                startPoint: .top,
                endPoint: .bottom
            )
            .ignoresSafeArea()

            ScrollView {
                VStack(spacing: 16) {
                    // 1. Header Bar
                    HStack(spacing: 12) {
                        ZStack {
                            RoundedRectangle(cornerRadius: 14)
                                .fill(palette.heroCtaGradient)
                                .frame(width: 44, height: 44)
                            Image(systemName: "point.3.connected.trianglepath.dotted")
                                .font(.title3.bold())
                                .foregroundColor(.white)
                        }

                        VStack(alignment: .leading, spacing: 2) {
                            Text("RiderMesh")
                                .font(.title2.bold())
                                .foregroundColor(palette.textPrimary)
                                .lineLimit(1)
                            Text(s.appTagline)
                                .font(.caption)
                                .foregroundColor(palette.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer()

                        Button(action: onOpenGuide) {
                            HStack(spacing: 5) {
                                Image(systemName: "questionmark.circle")
                                Text(s.guideBtn)
                            }
                            .font(.caption.bold())
                            .foregroundColor(palette.vividViolet)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.violetSoftBg)
                            .cornerRadius(13)
                            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.vividViolet.opacity(0.4), lineWidth: 1))
                        }
                        .fixedSize()
                    }

                    // 2. Language (ID/EN) & Theme (System/Light/Dark) Switcher
                    languageAndThemeStrip

                    // 3. Mic Permission / Ready Banner
                    readinessBanner

                    // 4. Hero Start Convoy CTA
                    heroCreateConvoyCard

                    // 5. Quick Rejoin Last Convoy
                    if let last = viewModel.lastConvoy {
                        Button {
                            viewModel.startConvoy(last)
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.title3)
                                    .foregroundColor(palette.electricBlue)
                                    .frame(width: 42, height: 42)
                                    .background(palette.blueSoftBg)
                                    .cornerRadius(12)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(s.rejoinLastLabel)
                                        .font(.caption2.bold())
                                        .foregroundColor(palette.electricCyan)
                                    Text("\(last.convoyName) • \(last.convoyId)")
                                        .font(.subheadline.bold())
                                        .foregroundColor(palette.textPrimary)
                                        .lineLimit(1)
                                }
                                Spacer()
                                Text(s.joinBtn)
                                    .font(.caption.bold())
                                    .foregroundColor(.white)
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 8)
                                    .background(palette.radarAccentGradient)
                                    .cornerRadius(11)
                                    .fixedSize()
                            }
                            .padding(14)
                            .background(palette.cardSurface)
                            .cornerRadius(20)
                            .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.electricCyan.opacity(0.5), lineWidth: 1.5))
                        }
                    }

                    // 6. Nearby Active Convoys Radar Card
                    nearbyConvoysCard

                    // 7. Rider Profile + AirPods/TWS Status + Auto Noise Reduction Mic Tester
                    riderAndAudioStudioCard
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 14)
            }
        }
        .sheet(isPresented: $showEditProfile) { editProfileSheet }
        .sheet(isPresented: $showCreateConvoy) { createConvoySheet }
        .sheet(isPresented: $showManualJoin) { manualJoinSheet }
        .sheet(item: $pinTarget) { target in pinPromptSheet(for: target) }
    }

    private var languageAndThemeStrip: some View {
        HStack(spacing: 10) {
            HStack(spacing: 2) {
                ForEach(AppLanguage.allCases, id: \.self) { lang in
                    let selected = lang == viewModel.language
                    Button {
                        viewModel.setLanguage(lang)
                    } label: {
                        Text(lang.shortLabel)
                            .font(.caption.bold())
                            .foregroundColor(selected ? .white : palette.textSecondary)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 7)
                            .background(
                                Group {
                                    if selected { palette.radarAccentGradient }
                                    else { Color.clear }
                                }
                            )
                            .cornerRadius(10)
                    }
                }
            }
            .padding(3)
            .background(palette.cardSurface)
            .cornerRadius(13)
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.cardBorder, lineWidth: 1))

            HStack(spacing: 2) {
                themeButton(.system, icon: "circle.lefthalf.filled", label: s.themeSystem)
                themeButton(.light, icon: "sun.max.fill", label: s.themeLight)
                themeButton(.dark, icon: "moon.fill", label: s.themeDark)
            }
            .padding(3)
            .background(palette.cardSurface)
            .cornerRadius(13)
            .overlay(RoundedRectangle(cornerRadius: 13).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private func themeButton(_ mode: AppThemeMode, icon: String, label: String) -> some View {
        let selected = viewModel.themeMode == mode
        return Button {
            viewModel.setThemeMode(mode)
        } label: {
            HStack(spacing: 4) {
                Image(systemName: icon).font(.caption2)
                Text(label).font(.caption2.bold()).lineLimit(1)
            }
            .foregroundColor(selected ? .white : palette.textSecondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 7)
            .background(
                Group {
                    if selected {
                        LinearGradient(colors: [palette.brandOrange, palette.brandCrimson], startPoint: .leading, endPoint: .trailing)
                    } else {
                        Color.clear
                    }
                }
            )
            .cornerRadius(10)
        }
    }

    private var readinessBanner: some View {
        Group {
            if viewModel.isMicPermissionGranted {
                HStack(spacing: 12) {
                    Image(systemName: "checkmark.seal.fill")
                        .font(.title3)
                        .foregroundColor(palette.liveEmerald)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.readyBannerTitle)
                            .font(.subheadline.bold())
                            .foregroundColor(palette.textPrimary)
                        Text(s.readyBannerSubtitle)
                            .font(.caption2)
                            .foregroundColor(palette.textSecondary)
                    }
                    Spacer()
                }
                .padding(14)
                .background(palette.readyBannerGradient)
                .cornerRadius(18)
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.liveEmerald.opacity(0.45), lineWidth: 1))
            } else {
                HStack(spacing: 12) {
                    Image(systemName: "mic.badge.plus")
                        .font(.title3)
                        .foregroundColor(palette.brandOrange)
                        .frame(width: 38, height: 38)
                        .background(palette.orangeSoftBg)
                        .cornerRadius(11)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.setupMicTitle)
                            .font(.subheadline.bold())
                            .foregroundColor(palette.textPrimary)
                        Text(s.setupMicSub)
                            .font(.caption2)
                            .foregroundColor(palette.textSecondary)
                    }
                    Spacer()
                    Button {
                        viewModel.requestMicrophonePermission()
                    } label: {
                        Text(s.setupAllowBtn)
                            .font(.caption.bold())
                            .foregroundColor(.white)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.brandOrange)
                            .cornerRadius(10)
                    }
                    .fixedSize()
                }
                .padding(14)
                .background(palette.cardSurface)
                .cornerRadius(18)
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.brandOrange.opacity(0.5), lineWidth: 1.5))
            }
        }
    }

    private var heroCreateConvoyCard: some View {
        Button {
            if !viewModel.isMicPermissionGranted {
                viewModel.requestMicrophonePermission()
            } else {
                convoyNameInput = s.defaultConvoyName
                convoyPinInput = ""
                showCreateConvoy = true
            }
        } label: {
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 14) {
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .font(.title2.bold())
                        .foregroundColor(.white)
                        .frame(width: 48, height: 48)
                        .background(Color.white.opacity(0.22))
                        .cornerRadius(14)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(s.createConvoyTitle)
                            .font(.headline.bold())
                            .foregroundColor(.white)
                            .lineLimit(1)
                        Text(s.createConvoySubtitle)
                            .font(.caption)
                            .foregroundColor(.white.opacity(0.9))
                            .multilineTextAlignment(.leading)
                    }
                    Spacer()
                    Image(systemName: "arrow.right")
                        .font(.body.bold())
                        .foregroundColor(.white)
                        .padding(10)
                        .background(Color.white.opacity(0.22))
                        .clipShape(Circle())
                }

                HStack(spacing: 8) {
                    ForEach([s.chipBikes, s.chipFullDuplex, s.chipOffline], id: \.self) { tag in
                        Text(tag)
                            .font(.caption2.bold())
                            .foregroundColor(.white)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Color.black.opacity(0.22))
                            .cornerRadius(9)
                            .lineLimit(1)
                    }
                }
            }
            .padding(18)
            .background(palette.heroCtaGradient)
            .cornerRadius(24)
        }
    }

    private var nearbyConvoysCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Image(systemName: "dot.radiowaves.left.and.right")
                    .font(.title3)
                    .foregroundColor(palette.electricCyan)
                    .frame(width: 38, height: 38)
                    .background(palette.blueSoftBg)
                    .cornerRadius(12)

                VStack(alignment: .leading, spacing: 2) {
                    Text(s.nearbyConvoysTitle)
                        .font(.subheadline.bold())
                        .foregroundColor(palette.textPrimary)
                    Text(s.nearbyConvoysSub)
                        .font(.caption2)
                        .foregroundColor(palette.textSecondary)
                }
                Spacer()
                Button {
                    manualCodeInput = ""
                    manualPinInput = ""
                    showManualJoin = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "key.fill").font(.caption2)
                        Text(s.enterCodeBtn).font(.caption.bold())
                    }
                    .foregroundColor(palette.electricBlue)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(palette.blueSoftBg)
                    .cornerRadius(11)
                }
                .fixedSize()
            }

            if viewModel.discoveredConvoys.isEmpty {
                HStack(spacing: 10) {
                    Circle()
                        .fill(palette.electricCyan)
                        .frame(width: 9, height: 9)
                    Text(s.scanningNearby)
                        .font(.caption)
                        .foregroundColor(palette.textSecondary)
                    Spacer()
                }
                .padding(16)
                .background(palette.cardElevated)
                .cornerRadius(15)
            } else {
                ForEach(viewModel.discoveredConvoys) { convoy in
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 6) {
                                Image(systemName: convoy.requiresPin ? "lock.fill" : "lock.open.fill")
                                    .font(.caption)
                                    .foregroundColor(convoy.requiresPin ? palette.amberAlert : palette.liveEmerald)
                                Text(convoy.convoyName)
                                    .font(.subheadline.bold())
                                    .foregroundColor(palette.textPrimary)
                            }
                            Text("\(s.riderPrefix): \(convoy.sampleRiderName) • \(s.codePrefix) \(convoy.convoyId)")
                                .font(.caption2)
                                .foregroundColor(palette.textSecondary)
                        }
                        Spacer()
                        Button {
                            if convoy.requiresPin {
                                promptPinInput = ""
                                promptPinError = false
                                pinTarget = convoy
                            } else {
                                viewModel.startConvoy(
                                    ConvoyConfig(convoyId: convoy.convoyId, convoyName: convoy.convoyName, pinCode: "")
                                )
                            }
                        } label: {
                            Text(s.joinBtn)
                                .font(.caption.bold())
                                .foregroundColor(.white)
                                .padding(.horizontal, 15)
                                .padding(.vertical, 9)
                                .background(palette.radarAccentGradient)
                                .cornerRadius(11)
                        }
                        .fixedSize()
                    }
                    .padding(13)
                    .background(palette.cardElevated)
                    .cornerRadius(16)
                    .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.electricCyan.opacity(0.45), lineWidth: 1.5))
                }
            }
        }
        .padding(16)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var riderAndAudioStudioCard: some View {
        VStack(spacing: 12) {
            Button {
                nameInput = viewModel.riderName
                bikeInput = viewModel.bikeLabel
                showEditProfile = true
            } label: {
                HStack(spacing: 12) {
                    Text(String(viewModel.riderName.prefix(1)).uppercased())
                        .font(.headline.bold())
                        .foregroundColor(.white)
                        .frame(width: 42, height: 42)
                        .background(LinearGradient(colors: RiderPalette.avatarGradients[0], startPoint: .topLeading, endPoint: .bottomTrailing))
                        .clipShape(Circle())

                    VStack(alignment: .leading, spacing: 2) {
                        Text(s.identityLabel)
                            .font(.caption2)
                            .foregroundColor(palette.textSecondary)
                        Text(viewModel.bikeLabel.isEmpty ? viewModel.riderName : "\(viewModel.riderName) • \(viewModel.bikeLabel)")
                            .font(.subheadline.bold())
                            .foregroundColor(palette.textPrimary)
                            .lineLimit(1)
                    }
                    Spacer()
                    HStack(spacing: 4) {
                        Image(systemName: "pencil").font(.caption2)
                        Text(s.editBtn).font(.caption.bold())
                    }
                    .foregroundColor(palette.brandOrange)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.orangeSoftBg)
                    .cornerRadius(10)
                }
                .padding(12)
                .background(palette.cardElevated)
                .cornerRadius(16)
            }

            // Headset status
            HStack(spacing: 10) {
                Image(systemName: "headphones")
                    .font(.title3)
                    .foregroundColor(viewModel.audioGear.isHeadsetConnected ? palette.liveEmerald : palette.amberAlert)
                    .frame(width: 38, height: 38)
                    .background(viewModel.audioGear.isHeadsetConnected ? palette.emeraldSoftBg : palette.orangeSoftBg)
                    .clipShape(Circle())

                VStack(alignment: .leading, spacing: 2) {
                    let gearTitle = viewModel.audioGear.isHeadsetConnected ? viewModel.audioGear.deviceName : s.btDisconnectedTitle
                    Text(gearTitle)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .lineLimit(1)
                    Text(viewModel.audioGear.isHeadsetConnected ? s.btConnectedHint : s.btDisconnectedHint)
                        .font(.caption2)
                        .foregroundColor(viewModel.audioGear.isHeadsetConnected ? palette.liveEmerald : palette.amberAlert)
                }
                Spacer()
            }
            .padding(12)
            .background(viewModel.audioGear.isHeadsetConnected ? palette.emeraldSoftBg : palette.orangeSoftBg)
            .cornerRadius(16)

            // Built-in Auto Noise Reduction Badge
            HStack(spacing: 8) {
                Image(systemName: "sparkles")
                    .foregroundColor(palette.vividViolet)
                    .font(.caption.bold())
                Text(s.autoNoiseBadge)
                    .font(.caption.bold())
                    .foregroundColor(palette.vividViolet)
                Spacer()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .background(palette.violetSoftBg)
            .cornerRadius(13)

            // Mic Test Button
            Button {
                viewModel.toggleLobbyMicTest()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: viewModel.isMicTesting ? "stop.fill" : "mic.fill")
                        .foregroundColor(viewModel.isMicTesting ? palette.brandCrimson : palette.electricCyan)
                    Text(viewModel.isMicTesting ? s.testMicStop : s.testMicStart)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(palette.cardElevated)
                .cornerRadius(14)
                .overlay(RoundedRectangle(cornerRadius: 14).stroke(viewModel.isMicTesting ? palette.electricCyan : palette.cardBorder, lineWidth: 1))
            }

            if viewModel.isMicTesting {
                SpectrumBarsView(level: viewModel.localMicLevel, active: viewModel.isTransmittingVoice, palette: palette)
                Text(viewModel.isTransmittingVoice ? "🟢 \(s.testMicDetected)" : "🔇 \(s.testMicFiltering)")
                    .font(.caption2.bold())
                    .foregroundColor(viewModel.isTransmittingVoice ? palette.liveEmerald : palette.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(16)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var editProfileSheet: some View {
        NavigationView {
            Form {
                TextField(s.nicknameFieldLabel, text: $nameInput)
                TextField(s.bikeFieldLabel, text: $bikeInput)
            }
            .navigationTitle(s.editProfileDialogTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(s.cancelBtn) { showEditProfile = false }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(s.saveBtn) {
                        viewModel.updateProfile(name: nameInput, bike: bikeInput)
                        showEditProfile = false
                    }
                }
            }
        }
    }

    private var createConvoySheet: some View {
        NavigationView {
            Form {
                Section(footer: Text(s.createDialogDesc)) {
                    TextField(s.convoyNameLabel, text: $convoyNameInput)
                    TextField(s.pinOptionalLabel, text: $convoyPinInput)
                        .keyboardType(.numberPad)
                }
                Section {
                    Button(s.startMeshNowBtn) {
                        showCreateConvoy = false
                        viewModel.createAndStartConvoy(name: convoyNameInput, pin: convoyPinInput)
                    }
                    .font(.headline.bold())
                }
            }
            .navigationTitle(s.createDialogTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(s.cancelBtn) { showCreateConvoy = false }
                }
            }
        }
    }

    private var manualJoinSheet: some View {
        NavigationView {
            Form {
                Section(footer: Text(s.manualJoinDesc)) {
                    TextField(s.convoyCodeFieldLabel, text: $manualCodeInput)
                        .textInputAutocapitalization(.characters)
                    TextField(s.pinOptionalLabel, text: $manualPinInput)
                        .keyboardType(.numberPad)
                }
                Section {
                    Button(s.joinMeshBtn) {
                        let code = manualCodeInput.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
                        guard code.count >= 3 else { return }
                        showManualJoin = false
                        viewModel.startConvoy(ConvoyConfig(convoyId: code, convoyName: "\(s.codePrefix) \(code)", pinCode: manualPinInput))
                    }
                    .disabled(manualCodeInput.trimmingCharacters(in: .whitespaces).count < 3)
                }
            }
            .navigationTitle(s.manualJoinTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(s.cancelBtn) { showManualJoin = false }
                }
            }
        }
    }

    private func pinPromptSheet(for target: DiscoveredConvoy) -> some View {
        NavigationView {
            Form {
                Section {
                    TextField(s.pin4DigitsLabel, text: $promptPinInput)
                        .keyboardType(.numberPad)
                    if promptPinError {
                        Text(s.wrongPinError).foregroundColor(.red).font(.caption)
                    }
                }
                Section {
                    Button(s.joinBtn) {
                        let ver = ConvoyConfig.computePinVerifier(convoyId: target.convoyId, pinCode: promptPinInput)
                        if ver == target.pinVerifier {
                            pinTarget = nil
                            viewModel.startConvoy(ConvoyConfig(convoyId: target.convoyId, convoyName: target.convoyName, pinCode: promptPinInput))
                        } else {
                            promptPinError = true
                        }
                    }
                }
            }
            .navigationTitle("\(s.enterPinTitlePrefix) '\(target.convoyName)'")
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(s.cancelBtn) { pinTarget = nil }
                }
            }
        }
    }
}

struct SpectrumBarsView: View {
    let level: Float
    let active: Bool
    let palette: RiderPalette
    private let count = 16

    var body: some View {
        let colors = [palette.liveEmerald, palette.electricCyan, palette.electricBlue, palette.vividViolet, palette.brandCrimson]
        HStack(spacing: 4) {
            ForEach(0..<count, id: \.self) { i in
                let wave = Float(0.45 + 0.55 * sin(Double.pi * Double(i + 1) / Double(count + 1)))
                let frac = active ? min(1.0, max(0.18, level * wave * 1.4)) : min(0.28, max(0.12, level * wave * 0.6))
                let colorIdx = min(colors.count - 1, Int((Float(i) / Float(count)) * Float(colors.count)))
                RoundedRectangle(cornerRadius: 4)
                    .fill(active ? colors[colorIdx] : palette.textSecondary.opacity(0.35))
                    .frame(maxWidth: .infinity)
                    .frame(height: CGFloat(20 * frac))
            }
        }
        .frame(height: 28)
        .padding(.horizontal, 10)
        .background(palette.cardElevated)
        .cornerRadius(10)
    }
}
