import SwiftUI

struct AuthAndRegistrationView: View {
    @ObservedObject var viewModel: RiderMeshViewModel
    let palette: RiderPalette

    @State private var isSignUpMode = false
    @State private var emailInput = ""
    @State private var passwordInput = ""
    @State private var otpInput = ""

    @State private var regName = ""
    @State private var regBike = ""
    @State private var regBlood = "-"
    @State private var regEmergency = ""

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
                    // Custom KONVOX Brand Header
                    HStack(spacing: 12) {
                        KonvoxBrandMark(size: 46, palette: palette)
                        VStack(alignment: .leading, spacing: 4) {
                            KonvoxWordmark(fontSize: 22, color: palette.textPrimary, spurColor: palette.accentSilver)
                            Text(s.appTagline)
                                .font(.caption2)
                                .foregroundColor(palette.textSecondary)
                                .lineLimit(2)
                        }
                        Spacer()

                        Button { viewModel.toggleLanguage() } label: {
                            Text(viewModel.language.shortLabel)
                                .font(.caption.bold())
                                .foregroundColor(palette.textPrimary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 8)
                                .background(palette.cardSurface)
                                .cornerRadius(10)
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                        }
                        Button { viewModel.cycleThemeMode() } label: {
                            let icon = viewModel.themeMode == .system ? "circle.lefthalf.filled" : (viewModel.themeMode == .light ? "sun.max.fill" : "moon.fill")
                            Image(systemName: icon)
                                .foregroundColor(palette.accentSilver)
                                .frame(width: 36, height: 36)
                                .background(palette.cardSurface)
                                .cornerRadius(10)
                                .overlay(RoundedRectangle(cornerRadius: 10).stroke(palette.cardBorder, lineWidth: 1))
                        }
                    }

                    if !viewModel.isSignedIn {
                        authLoginCard
                        guestBypassCard
                    } else {
                        registrationFormCard
                    }
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 16)
            }
        }
        .onAppear {
            regName = viewModel.riderName
            regBike = viewModel.bikeLabel
            regBlood = viewModel.bloodType
            regEmergency = viewModel.emergencyContact
            emailInput = viewModel.verifiedEmail
        }
        .onChange(of: viewModel.isSignedIn) { _ in
            regName = viewModel.riderName
            regBike = viewModel.bikeLabel
            regBlood = viewModel.bloodType
            regEmergency = viewModel.emergencyContact
        }
    }

    private var authLoginCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(s.authHeadline)
                .font(.title3.bold())
                .foregroundColor(palette.textPrimary)
            Text(s.authSubheadline)
                .font(.caption)
                .foregroundColor(palette.textSecondary)

            if let otpEmail = viewModel.awaitingOtpEmail {
                Text(s.authOtpTitle)
                    .font(.subheadline.bold())
                    .foregroundColor(palette.amberTactical)
                Text("\(s.authOtpDesc)\n(\(otpEmail))")
                    .font(.caption)
                    .foregroundColor(palette.textSecondary)
                TextField(s.authOtpCodeLabel, text: $otpInput)
                    .keyboardType(.numberPad)
                    .padding(12)
                    .background(palette.cardElevated)
                    .cornerRadius(10)

                if let info = viewModel.authInfoMessage, !info.isEmpty {
                    Text(info)
                        .font(.caption)
                        .foregroundColor(palette.liveTactical)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.tacticalGreenBg)
                        .cornerRadius(10)
                }

                if let err = viewModel.authErrorMessage, !err.isEmpty {
                    Text(err)
                        .font(.caption)
                        .foregroundColor(palette.dangerTactical)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.dangerSoftBg)
                        .cornerRadius(10)
                }

                Button {
                    viewModel.verifyOtp(email: otpEmail, code: otpInput)
                } label: {
                    Text(s.authOtpVerifyBtn)
                        .font(.subheadline.bold())
                        .foregroundColor(palette.heroOnAccent)
                        .frame(maxWidth: .infinity)
                        .frame(height: 48)
                        .background(palette.accentPrimary)
                        .cornerRadius(14)
                }
                .disabled(viewModel.isAuthBusy || otpInput.trimmingCharacters(in: .whitespaces).count < 6)

                Button {
                    viewModel.retrySignInAfterOtp(email: otpEmail)
                } label: {
                    Text(s.authOtpAlreadyConfirmedBtn)
                        .font(.caption.bold())
                        .foregroundColor(palette.textPrimary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(palette.cardElevated)
                        .cornerRadius(12)
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(palette.cardBorder, lineWidth: 1))
                }
                .disabled(viewModel.isAuthBusy)

                HStack {
                    Button(s.authOtpResendBtn) {
                        viewModel.resendSignupEmail(email: otpEmail)
                    }
                    .font(.caption.bold())
                    .foregroundColor(palette.accentSilver)
                    .disabled(viewModel.isAuthBusy)

                    Spacer()

                    Button(s.cancelBtn) {
                        viewModel.cancelOtpFlow()
                    }
                    .font(.caption.bold())
                    .foregroundColor(palette.textSecondary)
                }
            } else {
                if viewModel.googleProviderEnabled == true {
                    Button {
                        viewModel.startGoogleSsoSignIn()
                    } label: {
                        HStack(spacing: 10) {
                            KonvoxVectorIcon(kind: .googleG, tint: palette.textPrimary, size: 18)
                            Text(s.authGoogleSsoBtn)
                                .font(.subheadline.bold())
                                .foregroundColor(palette.textPrimary)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(palette.cardElevated)
                        .cornerRadius(14)
                        .overlay(RoundedRectangle(cornerRadius: 14).stroke(palette.accentSilver, lineWidth: 1.2))
                    }
                    .disabled(viewModel.isAuthBusy)

                    HStack {
                        Rectangle().fill(palette.cardBorder).frame(height: 1)
                        Text(s.authOrEmailDivider)
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(palette.textSecondary)
                        Rectangle().fill(palette.cardBorder).frame(height: 1)
                    }
                }

                HStack(spacing: 4) {
                    modeChip(title: s.authSignInTab, active: !isSignUpMode) {
                        isSignUpMode = false
                        viewModel.clearAuthFeedback()
                    }
                    modeChip(title: s.authSignUpTab, active: isSignUpMode) {
                        isSignUpMode = true
                        viewModel.clearAuthFeedback()
                    }
                }
                .padding(4)
                .background(palette.cardElevated)
                .cornerRadius(12)

                TextField(s.authEmailLabel, text: $emailInput)
                    .keyboardType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .padding(12)
                    .background(palette.cardElevated)
                    .cornerRadius(10)

                SecureField(s.authPasswordLabel, text: $passwordInput)
                    .padding(12)
                    .background(palette.cardElevated)
                    .cornerRadius(10)

                if let err = viewModel.authErrorMessage, !err.isEmpty {
                    Text(err)
                        .font(.caption)
                        .foregroundColor(palette.dangerTactical)
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(palette.dangerSoftBg)
                        .cornerRadius(10)
                }

                Button {
                    if isSignUpMode {
                        viewModel.signUpWithEmail(email: emailInput, password: passwordInput)
                    } else {
                        viewModel.signInWithEmail(email: emailInput, password: passwordInput)
                    }
                } label: {
                    if viewModel.isAuthBusy {
                        ProgressView().tint(palette.heroOnAccent)
                            .frame(maxWidth: .infinity).frame(height: 50)
                    } else {
                        Text(isSignUpMode ? s.authSignUpBtn : s.authSignInBtn)
                            .font(.subheadline.bold())
                            .foregroundColor(palette.heroOnAccent)
                            .frame(maxWidth: .infinity)
                            .frame(height: 50)
                    }
                }
                .background(palette.accentPrimary)
                .cornerRadius(14)
                .disabled(viewModel.isAuthBusy || !emailInput.contains("@") || passwordInput.count < 6)
            }
        }
        .padding(18)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }

    private func modeChip(title: String, active: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.caption.bold())
                .foregroundColor(active ? palette.heroOnAccent : palette.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 8)
                .background(active ? palette.accentPrimary : Color.clear)
                .cornerRadius(9)
        }
    }

    private var guestBypassCard: some View {
        Button {
            viewModel.continueAsOfflineGuest()
        } label: {
            VStack(spacing: 3) {
                Text(s.authGuestModeBtn)
                    .font(.subheadline.bold())
                    .foregroundColor(palette.accentSilver)
                Text(s.authGuestModeHint)
                    .font(.caption2)
                    .foregroundColor(palette.textSecondary)
            }
            .frame(maxWidth: .infinity)
            .padding(14)
            .background(palette.cardSurface)
            .cornerRadius(16)
            .overlay(RoundedRectangle(cornerRadius: 16).stroke(palette.cardBorder, lineWidth: 1))
        }
    }

    private var registrationFormCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                KonvoxVectorIcon(kind: .cloudSync, tint: palette.liveTactical, size: 20)
                Text(s.regTitle)
                    .font(.headline.bold())
                    .foregroundColor(palette.textPrimary)
            }
            Text(s.regSubtitle)
                .font(.caption)
                .foregroundColor(palette.textSecondary)

            if !viewModel.verifiedEmail.isEmpty {
                HStack(spacing: 8) {
                    KonvoxVectorIcon(kind: .shieldCheck, tint: palette.liveTactical, size: 16)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(s.regEmailLabel).font(.caption2.bold()).foregroundColor(palette.liveTactical)
                        Text(viewModel.verifiedEmail).font(.caption.bold()).foregroundColor(palette.textPrimary)
                    }
                    Spacer()
                }
                .padding(10)
                .background(palette.tacticalGreenBg)
                .cornerRadius(12)
            }

            TextField(s.regNameLabel, text: $regName)
                .padding(12)
                .background(palette.cardElevated)
                .cornerRadius(10)

            TextField(s.regBikeLabel, text: $regBike)
                .padding(12)
                .background(palette.cardElevated)
                .cornerRadius(10)

            Text(s.regBloodTypeLabel)
                .font(.caption.bold())
                .foregroundColor(palette.textSecondary)

            HStack(spacing: 8) {
                ForEach(["-", "O", "A", "B", "AB"], id: \.self) { b in
                    let sel = regBlood == b
                    Button { regBlood = b } label: {
                        Text(b)
                            .font(.caption.bold())
                            .foregroundColor(sel ? palette.heroOnAccent : palette.textPrimary)
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 10)
                            .background(sel ? palette.accentPrimary : palette.cardElevated)
                            .cornerRadius(10)
                            .overlay(RoundedRectangle(cornerRadius: 10).stroke(sel ? palette.accentPrimary : palette.cardBorder, lineWidth: 1))
                    }
                }
            }

            TextField(s.regEmergencyContactLabel, text: $regEmergency)
                .keyboardType(.phonePad)
                .padding(12)
                .background(palette.cardElevated)
                .cornerRadius(10)

            Button {
                viewModel.saveRegistrationForm(
                    name: regName,
                    bike: regBike,
                    bloodType: regBlood,
                    emergencyContact: regEmergency
                )
            } label: {
                Text(s.regSaveAndEnterBtn)
                    .font(.subheadline.bold())
                    .foregroundColor(palette.heroOnAccent)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                    .background(palette.accentPrimary)
                    .cornerRadius(14)
            }
            .disabled(viewModel.isAuthBusy || regName.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        .padding(18)
        .background(palette.cardSurface)
        .cornerRadius(22)
        .overlay(RoundedRectangle(cornerRadius: 22).stroke(palette.cardBorder, lineWidth: 1))
    }
}
