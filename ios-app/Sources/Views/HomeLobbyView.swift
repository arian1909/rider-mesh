import SwiftUI

struct HomeLobbyView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette
    let onOpenGuide: () -> Void

    @State private var showEditProfile = false
    @State private var showCreateConvoy = false
    @State private var showManualJoin = false
    @State private var showQrScanner = false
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
                VStack(spacing: 14) {
                    // 1. Stealth Metallic Top Bar (Custom KONVOX X/Y Ambigram)
                    HStack(spacing: 12) {
                        KonvoxBrandMark(size: 44, palette: palette)

                        VStack(alignment: .leading, spacing: 4) {
                            KonvoxWordmark(fontSize: 21, color: palette.textPrimary, spurColor: palette.accentSilver)
                            Text(s.appTagline)
                                .font(.caption2)
                                .foregroundColor(palette.textSecondary)
                                .lineLimit(2)
                        }
                        Spacer()

                        Button(action: onOpenGuide) {
                            HStack(spacing: 5) {
                                Image(systemName: "questionmark.circle")
                                Text(s.guideBtn)
                            }
                            .font(.caption.bold())
                            .foregroundColor(palette.textPrimary)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 8)
                            .background(palette.cardSurface)
                            .cornerRadius(12)
                            .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
                        }
                        .fixedSize()
                    }

                    // 2. Language (ID/EN) & Theme (System/Light/Dark) Switcher
                    languageAndThemeStrip

                    // 3. Mic Permission / Ready Banner
                    readinessBanner

                    // 3b. Connection Mode Switcher: Full Offline vs Hybrid Data
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(s.modeSelectorTitle)
                                .font(.caption2.bold())
                                .foregroundColor(palette.textSecondary)
                            Spacer()
                            Text(viewModel.hybridRelayEnabled ? s.modeHybridBtn : s.modeOfflineBtn)
                                .font(.system(size: 10.5, weight: .heavy))
                                .foregroundColor(viewModel.hybridRelayEnabled ? palette.liveTactical : palette.accentSilver)
                        }
                        HStack(spacing: 3) {
                            Button {
                                viewModel.setHybridRelayEnabled(false)
                            } label: {
                                Text(s.modeOfflineBtn)
                                    .font(.caption.bold())
                                    .foregroundColor(!viewModel.hybridRelayEnabled ? palette.heroOnAccent : palette.textSecondary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(!viewModel.hybridRelayEnabled ? palette.accentPrimary : Color.clear)
                                    .cornerRadius(9)
                            }
                            Button {
                                viewModel.setHybridRelayEnabled(true)
                            } label: {
                                Text(s.modeHybridBtn)
                                    .font(.caption.bold())
                                    .foregroundColor(viewModel.hybridRelayEnabled ? palette.heroOnAccent : palette.textSecondary)
                                    .frame(maxWidth: .infinity)
                                    .padding(.vertical, 8)
                                    .background(viewModel.hybridRelayEnabled ? palette.accentPrimary : Color.clear)
                                    .cornerRadius(9)
                            }
                        }
                        .padding(3)
                        .background(palette.cardElevated)
                        .cornerRadius(12)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
                        Text(viewModel.hybridRelayEnabled ? s.modeHybridDesc : s.modeOfflineDesc)
                            .font(.system(size: 10.5))
                            .foregroundColor(palette.textSecondary)
                    }
                    .padding(12)
                    .background(palette.cardSurface)
                    .cornerRadius(18)
                    .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.cardBorder, lineWidth: 1))

                    // 4. Macho Silverstone Hero CTA
                    heroCreateConvoyCard

                    // 5. Quick Rejoin Last Convoy
                    if let last = viewModel.lastConvoy {
                        Button {
                            viewModel.startConvoy(last)
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.title3)
                                    .foregroundColor(palette.accentSilver)
                                    .frame(width: 40, height: 40)
                                    .background(palette.silverSoftBg)
                                    .cornerRadius(12)

                                VStack(alignment: .leading, spacing: 2) {
                                    Text(s.rejoinLastLabel)
                                        .font(.caption2.bold())
                                        .foregroundColor(palette.textSecondary)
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
                                    .background(palette.silverPillGradient)
                                    .cornerRadius(10)
                                    .fixedSize()
                            }
                            .padding(14)
                            .background(palette.cardSurface)
                            .cornerRadius(18)
                            .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.cardBorder, lineWidth: 1))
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
        .sheet(isPresented: $showQrScanner) {
            QrScannerSheet(
                strings: s,
                palette: palette,
                onScannedConvoy: { cfg in
                    showQrScanner = false
                    viewModel.startConvoy(cfg)
                },
                onDismiss: { showQrScanner = false }
            )
        }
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
                            .foregroundColor(selected ? palette.heroOnAccent : palette.textSecondary)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 7)
                            .background(selected ? palette.accentPrimary : Color.clear)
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
            .foregroundColor(selected ? palette.heroOnAccent : palette.textSecondary)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 7)
            .background(selected ? palette.accentPrimary : Color.clear)
            .cornerRadius(10)
        }
    }

    private var readinessBanner: some View {
        Group {
            if viewModel.isMicPermissionGranted {
                HStack(spacing: 12) {
                    Image(systemName: "checkmark.seal.fill")
                        .font(.title3)
                        .foregroundColor(palette.liveTactical)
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
                .cornerRadius(16)
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.liveTactical.opacity(0.45), lineWidth: 1))
            } else {
                HStack(spacing: 12) {
                    Image(systemName: "mic.badge.plus")
                        .font(.title3)
                        .foregroundColor(palette.amberTactical)
                        .frame(width: 36, height: 36)
                        .background(palette.bronzeSoftBg)
                        .cornerRadius(10)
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
                            .foregroundColor(palette.heroOnAccent)
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                            .background(palette.accentPrimary)
                            .cornerRadius(10)
                    }
                    .fixedSize()
                }
                .padding(14)
                .background(palette.cardSurface)
                .cornerRadius(18)
                .overlay(RoundedRectangle(cornerRadius: 18).stroke(palette.amberTactical.opacity(0.6), lineWidth: 1))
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
                HStack(spacing: 12) {
                    Image(systemName: "antenna.radiowaves.left.and.right")
                        .font(.title3.bold())
                        .foregroundColor(palette.heroOnAccent)
                        .frame(width: 46, height: 46)
                        .background(palette.heroOnAccent.opacity(0.12))
                        .cornerRadius(14)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(s.createConvoyTitle)
                            .font(.subheadline.bold())
                            .foregroundColor(palette.heroOnAccent)
                            .lineLimit(2)
                        Text(s.createConvoySubtitle)
                            .font(.caption)
                            .foregroundColor(palette.heroOnAccent.opacity(0.8))
                            .multilineTextAlignment(.leading)
                            .lineLimit(2)
                    }
                    Spacer()
                    Image(systemName: "arrow.right")
                        .font(.body.bold())
                        .foregroundColor(palette.heroOnAccent)
                        .padding(9)
                        .background(palette.heroOnAccent.opacity(0.14))
                        .clipShape(Circle())
                }

                HStack(spacing: 6) {
                    ForEach([s.chipFullDuplex, s.tabMapRadar, "Crash SOS"], id: \.self) { tag in
                        Text(tag)
                            .font(.system(size: 10.5, weight: .bold))
                            .foregroundColor(palette.heroOnAccent)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .background(palette.heroOnAccent.opacity(0.12))
                            .cornerRadius(8)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
                    }
                }
            }
            .padding(18)
            .background(palette.heroCtaGradient)
            .cornerRadius(22)
            .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private var nearbyConvoysCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Image(systemName: "dot.radiowaves.left.and.right")
                    .font(.title3)
                    .foregroundColor(palette.accentSilver)
                    .frame(width: 38, height: 38)
                    .background(palette.silverSoftBg)
                    .cornerRadius(11)

                VStack(alignment: .leading, spacing: 2) {
                    Text(s.nearbyConvoysTitle)
                        .font(.subheadline.bold())
                        .foregroundColor(palette.textPrimary)
                        .lineLimit(2)
                    Text(s.nearbyConvoysSub)
                        .font(.caption2)
                        .foregroundColor(palette.textSecondary)
                        .lineLimit(2)
                }
                Spacer()
                HStack(spacing: 6) {
                    Button {
                        viewModel.refreshPassiveLobbyDiscovery()
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .font(.caption.bold())
                            .foregroundColor(palette.accentSilver)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 7)
                            .background(palette.cardElevated)
                            .cornerRadius(10)
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }
                    .accessibilityLabel(s.refreshBtn)

                    Button {
                        showQrScanner = true
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "qrcode.viewfinder").font(.caption2)
                            Text(s.scanQrBtn).font(.caption.bold())
                        }
                        .foregroundColor(palette.textPrimary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 7)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }
                    .fixedSize()

                    Button {
                        manualCodeInput = ""
                        manualPinInput = ""
                        showManualJoin = true
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "key.fill").font(.caption2)
                            Text(s.enterCodeBtn).font(.caption.bold())
                        }
                        .foregroundColor(palette.textPrimary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 7)
                        .background(palette.cardElevated)
                        .cornerRadius(10)
                        .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                    }
                    .fixedSize()
                }
            }

            if viewModel.discoveredConvoys.isEmpty {
                HStack(spacing: 10) {
                    Circle()
                        .fill(palette.liveTactical)
                        .frame(width: 9, height: 9)
                    Text(s.scanningNearby)
                        .font(.caption)
                        .foregroundColor(palette.textSecondary)
                    Spacer()
                }
                .padding(16)
                .background(palette.cardElevated)
                .cornerRadius(14)
            } else {
                ForEach(viewModel.discoveredConvoys) { convoy in
                    HStack {
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(spacing: 6) {
                                Image(systemName: convoy.requiresPin ? "lock.fill" : "lock.open.fill")
                                    .font(.caption)
                                    .foregroundColor(convoy.requiresPin ? palette.amberTactical : palette.liveTactical)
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
                                .background(palette.silverPillGradient)
                                .cornerRadius(10)
                        }
                        .fixedSize()
                    }
                    .padding(13)
                    .background(palette.cardElevated)
                    .cornerRadius(15)
                    .overlay(RoundedRectangle(cornerRadius: 15).stroke(palette.accentSlate.opacity(0.6), lineWidth: 1))
                }
            }
        }
        .padding(15)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var riderAndAudioStudioCard: some View {
        VStack(spacing: 11) {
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
                        if viewModel.isSignedIn && !viewModel.verifiedEmail.isEmpty {
                            Text("\(s.regCloudSyncedBadge) • \(viewModel.verifiedEmail)")
                                .font(.caption2)
                                .foregroundColor(palette.liveTactical)
                                .lineLimit(1)
                        } else {
                            Text(s.regGuestLocalBadge)
                                .font(.caption2)
                                .foregroundColor(palette.amberTactical)
                                .lineLimit(1)
                        }
                    }
                    Spacer()
                    HStack(spacing: 4) {
                        Image(systemName: "pencil").font(.caption2)
                        Text(s.editBtn).font(.caption.bold())
                    }
                    .foregroundColor(palette.textPrimary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(palette.silverSoftBg)
                    .cornerRadius(9)
                    .overlay(RoundedRectangle(cornerRadius: 9).stroke(palette.cardBorder, lineWidth: 1))
                }
                .padding(12)
                .background(palette.cardElevated)
                .cornerRadius(15)
            }

            HStack(spacing: 8) {
                Button { viewModel.openEditRegistration() } label: {
                    HStack(spacing: 6) {
                        KonvoxVectorIcon(kind: viewModel.isSignedIn ? .cloudSync : .shieldCheck, tint: palette.accentSilver, size: 14)
                        Text(s.editRegistrationBtn).font(.caption2.bold()).foregroundColor(palette.textPrimary).lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background(palette.cardElevated)
                    .cornerRadius(11)
                    .overlay(RoundedRectangle(cornerRadius: 11).stroke(palette.cardBorder, lineWidth: 1))
                }
                Button { viewModel.signOutAccount() } label: {
                    Text(s.signOutBtn)
                        .font(.caption2.bold())
                        .foregroundColor(palette.dangerTactical)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 8)
                        .background(palette.cardElevated)
                        .cornerRadius(11)
                        .overlay(RoundedRectangle(cornerRadius: 11).stroke(palette.cardBorder, lineWidth: 1))
                }
            }

            HStack(spacing: 10) {
                Image(systemName: "headphones")
                    .font(.title3)
                    .foregroundColor(viewModel.audioGear.isHeadsetConnected ? palette.liveTactical : palette.amberTactical)
                    .frame(width: 38, height: 38)
                    .background(viewModel.audioGear.isHeadsetConnected ? palette.tacticalGreenBg : palette.bronzeSoftBg)
                    .clipShape(Circle())

                VStack(alignment: .leading, spacing: 2) {
                    let gearTitle = viewModel.audioGear.isHeadsetConnected ? viewModel.audioGear.deviceName : s.btDisconnectedTitle
                    Text(gearTitle)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .lineLimit(2)
                    Text(viewModel.audioGear.isHeadsetConnected ? s.btConnectedHint : s.btDisconnectedHint)
                        .font(.caption2)
                        .foregroundColor(viewModel.audioGear.isHeadsetConnected ? palette.liveTactical : palette.textSecondary)
                }
                Spacer()
            }
            .padding(12)
            .background(viewModel.audioGear.isHeadsetConnected ? palette.tacticalGreenBg : palette.cardElevated)
            .cornerRadius(15)
            .overlay(
                RoundedRectangle(cornerRadius: 15)
                    .stroke(viewModel.audioGear.isHeadsetConnected ? palette.liveTactical.opacity(0.5) : palette.cardBorder, lineWidth: 1)
            )

            HStack(spacing: 8) {
                Image(systemName: "sparkles")
                    .foregroundColor(palette.accentSilver)
                    .font(.caption.bold())
                Text(s.autoNoiseBadge)
                    .font(.caption.bold())
                    .foregroundColor(palette.textSecondary)
                Spacer()
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .background(palette.slateSoftBg)
            .cornerRadius(12)

            Button {
                viewModel.toggleLobbyMicTest()
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: viewModel.isMicTesting ? "stop.fill" : "mic.fill")
                        .foregroundColor(viewModel.isMicTesting ? palette.dangerTactical : palette.accentSilver)
                    Text(viewModel.isMicTesting ? s.testMicStop : s.testMicStart)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(palette.cardElevated)
                .cornerRadius(13)
                .overlay(RoundedRectangle(cornerRadius: 13).stroke(viewModel.isMicTesting ? palette.accentSilver : palette.cardBorder, lineWidth: 1))
            }

            if viewModel.isMicTesting {
                SpectrumBarsView(level: viewModel.localMicLevel, active: viewModel.isTransmittingVoice, palette: palette)
                Text(viewModel.isTransmittingVoice ? "● \(s.testMicDetected)" : "○ \(s.testMicFiltering)")
                    .font(.caption2.bold())
                    .foregroundColor(viewModel.isTransmittingVoice ? palette.liveTactical : palette.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(15)
        .background(palette.cardSurface)
        .cornerRadius(20)
        .overlay(RoundedRectangle(cornerRadius: 20).stroke(palette.cardBorder, lineWidth: 1))
    }

    private var editProfileSheet: some View {
        NavigationView {
            Form {
                TextField(s.nicknameFieldLabel, text: $nameInput)
                TextField(s.bikeFieldLabel, text: $bikeInput)
            }
            .navigationTitle(s.editProfileDialogTitle)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(s.cancelBtn) { showEditProfile = false } }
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
                    TextField(s.pinOptionalLabel, text: $convoyPinInput).keyboardType(.numberPad)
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
                ToolbarItem(placement: .cancellationAction) { Button(s.cancelBtn) { showCreateConvoy = false } }
            }
        }
    }

    private var manualJoinSheet: some View {
        NavigationView {
            Form {
                Section(footer: Text(s.manualJoinDesc)) {
                    TextField(s.convoyCodeFieldLabel, text: $manualCodeInput).textInputAutocapitalization(.characters)
                    TextField(s.pinOptionalLabel, text: $manualPinInput).keyboardType(.numberPad)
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
                ToolbarItem(placement: .cancellationAction) { Button(s.cancelBtn) { showManualJoin = false } }
            }
        }
    }

    private func pinPromptSheet(for target: DiscoveredConvoy) -> some View {
        NavigationView {
            Form {
                Section {
                    TextField(s.pin4DigitsLabel, text: $promptPinInput).keyboardType(.numberPad)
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
                ToolbarItem(placement: .cancellationAction) { Button(s.cancelBtn) { pinTarget = nil } }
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
        HStack(spacing: 4) {
            ForEach(0..<count, id: \.self) { i in
                let wave = Float(0.45 + 0.55 * sin(Double.pi * Double(i + 1) / Double(count + 1)))
                let frac = active ? min(1.0, max(0.18, level * wave * 1.4)) : min(0.28, max(0.12, level * wave * 0.6))
                RoundedRectangle(cornerRadius: 4)
                    .fill(active ? palette.accentSilver : palette.textSecondary.opacity(0.35))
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
