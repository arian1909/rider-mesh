import SwiftUI

@main
struct RiderMeshApp: App {
    @StateObject private var viewModel = RiderMeshViewModel()
    @Environment(\.colorScheme) private var systemColorScheme
    @Environment(\.scenePhase) private var scenePhase
    @State private var showGuideSheet = false

    private var activePalette: RiderPalette {
        switch viewModel.themeMode {
        case .system:
            return systemColorScheme == .dark ? .dark : .light
        case .light:
            return .light
        case .dark:
            return .dark
        }
    }

    private var preferredScheme: ColorScheme? {
        switch viewModel.themeMode {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    var body: some Scene {
        WindowGroup {
            Group {
                if viewModel.isRideActive {
                    ActiveRideView(viewModel: viewModel, palette: activePalette)
                } else if !viewModel.isGuestMode && (!viewModel.isSignedIn || !viewModel.hasCompletedRegistration) {
                    AuthAndRegistrationView(viewModel: viewModel, palette: activePalette)
                } else {
                    HomeLobbyView(
                        viewModel: viewModel,
                        palette: activePalette,
                        onOpenGuide: { showGuideSheet = true }
                    )
                }
            }
            .preferredColorScheme(preferredScheme)
            .onOpenURL { url in
                viewModel.handleAuthCallbackURL(url)
            }
            .sheet(isPresented: $showGuideSheet) {
                TouringGuideSheet(
                    strings: viewModel.strings,
                    palette: activePalette,
                    onDismiss: { showGuideSheet = false }
                )
            }
            .onChange(of: scenePhase) { newPhase in
                if newPhase == .active {
                    viewModel.refreshPermissionsAndScan()
                } else if newPhase == .background && !viewModel.isRideActive {
                    viewModel.stopLobbyMicTest()
                }
            }
        }
    }
}
