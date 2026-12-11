import Foundation

enum AppLanguage: String, CaseIterable {
    case indonesian = "id"
    case english = "en"

    var shortLabel: String {
        switch self {
        case .indonesian: return "ID"
        case .english: return "EN"
        }
    }

    static func defaultFromDevice() -> AppLanguage {
        let preferred = Locale.preferredLanguages.first?.lowercased() ?? "en"
        return preferred.hasPrefix("id") || preferred.hasPrefix("in") ? .indonesian : .english
    }
}

enum AppThemeMode: String, CaseIterable {
    case system
    case light
    case dark

    func next() -> AppThemeMode {
        switch self {
        case .system: return .light
        case .light: return .dark
        case .dark: return .system
        }
    }
}

struct AppStrings {
    let appTagline: String
    let guideBtn: String
    let themeSystem: String
    let themeLight: String
    let themeDark: String
    let readyBannerTitle: String
    let readyBannerSubtitle: String
    let setupCardTitle: String
    let setupMicTitle: String
    let setupMicSub: String
    let setupAllowBtn: String
    let setupSettingsBtn: String
    let identityLabel: String
    let editBtn: String
    let btConnectedHint: String
    let btDisconnectedTitle: String
    let btDisconnectedHint: String
    let autoNoiseBadge: String
    let testMicStart: String
    let testMicStop: String
    let testMicDetected: String
    let testMicFiltering: String
    let createConvoyTitle: String
    let createConvoySubtitle: String
    let chipBikes: String
    let chipFullDuplex: String
    let chipOffline: String
    let rejoinLastLabel: String
    let joinBtn: String
    let nearbyConvoysTitle: String
    let nearbyConvoysSub: String
    let enterCodeBtn: String
    let scanningNearby: String
    let riderPrefix: String
    let codePrefix: String
    let editProfileDialogTitle: String
    let nicknameFieldLabel: String
    let bikeFieldLabel: String
    let saveBtn: String
    let cancelBtn: String
    let createDialogTitle: String
    let createDialogDesc: String
    let convoyNameLabel: String
    let defaultConvoyName: String
    let pinOptionalLabel: String
    let startMeshNowBtn: String
    let enterPinTitlePrefix: String
    let pin4DigitsLabel: String
    let wrongPinError: String
    let manualJoinTitle: String
    let manualJoinDesc: String
    let convoyCodeFieldLabel: String
    let joinMeshBtn: String
    // Active Ride
    let noPinBadge: String
    let pinPrefix: String
    let closeBtn: String
    let micMutedTitle: String
    let micSpeakingTitle: String
    let micOpenTitle: String
    let micMutedHint: String
    let micOpenHint: String
    let convoyMembersTitle: (Int) -> String
    let laggingCountBadge: (Int) -> String
    let youSuffix: String
    let waitingFriendsEmpty: (String) -> String
    let direct1Hop: (String, String) -> String
    let relayMultiHop: (Int, String, String) -> String
    let outOfRangeWaiting: String
    let quickSignalsTitle: String
    let alertWaitBtn: String
    let alertWaitSpoken: String
    let alertHazardBtn: String
    let alertHazardSpoken: String
    let alertFuelBtn: String
    let alertFuelSpoken: String
    let alertPullOverBtn: String
    let alertPullOverSpoken: String
    let rideOptionsTitle: String
    let voiceAlertsToggleTitle: String
    let voiceAlertsToggleSub: String
    let twsButtonToggleTitle: String
    let twsButtonToggleSub: String
    let meshActivityLogTitle: String
    let endTouringBtn: String
    let inviteQrTitle: String
    let inviteQrDesc: (String) -> String
    let endConfirmTitle: String
    let endConfirmDesc: String
    let endConfirmYes: String
    let endConfirmKeepRiding: String
    // Guide
    let guideTitle: String
    let guideSubtitle: String
    let guideStep1Title: String
    let guideStep1Body: String
    let guideStep2Title: String
    let guideStep2Body: String
    let guideStep3Title: String
    let guideStep3Body: String
    let guideStep4Title: String
    let guideStep4Body: String
    let guideGotItBtn: String
    // Voice Cues
    let ttsJoined: (String) -> String
    let ttsOutOfRange: (String) -> String
    let ttsRejoined: (String) -> String
    let ttsQuickAlertFrom: (String, String) -> String

    static let indonesian = AppStrings(
        appTagline: "Interkom Touring Mesh • 100% Offline",
        guideBtn: "Panduan",
        themeSystem: "Sistem",
        themeLight: "Terang",
        themeDark: "Gelap",
        readyBannerTitle: "iPhone Siap Touring!",
        readyBannerSubtitle: "Wi-Fi Mesh, Jembatan Android & Peredam Angin Aktif",
        setupCardTitle: "Persiapan Sebelum Jalan",
        setupMicTitle: "Izin Mikrofon",
        setupMicSub: "Wajib untuk ngobrol 2-arah & tes suara",
        setupAllowBtn: "Izinkan",
        setupSettingsBtn: "Buka Pengaturan",
        identityLabel: "Profil Rider di Rombongan",
        editBtn: "Ubah",
        btConnectedHint: "Siap ngobrol 2-arah (AirPods / TWS / Interkom)",
        btDisconnectedTitle: "Speaker & Mic iPhone",
        btDisconnectedHint: "Sambungkan AirPods / TWS / Interkom via Bluetooth",
        autoNoiseBadge: "Peredam Angin & Bising Otomatis Aktif",
        testMicStart: "Tes Mic & Peredam Bising",
        testMicStop: "Hentikan Tes Mic",
        testMicDetected: "Suara vokal jernih terdeteksi — siap bicara!",
        testMicFiltering: "Hening — deru angin & bising disaring otomatis",
        createConvoyTitle: "BUAT ROMBONGAN TOURING",
        createConvoySubtitle: "Mulai ruang obrolan offline lintas Android & iPhone",
        chipBikes: "Multi-Rider Mesh",
        chipFullDuplex: "Open Mic 2-Arah",
        chipOffline: "Bebas Blankspot",
        rejoinLastLabel: "Lanjut Rombongan Terakhir",
        joinBtn: "GABUNG",
        nearbyConvoysTitle: "Rombongan Aktif di Sekitar",
        nearbyConvoysSub: "Otomatis mendeteksi rombongan iPhone & Android",
        enterCodeBtn: "Kode",
        scanningNearby: "Memindai sinyal rombongan teman di sekitar...",
        riderPrefix: "Rider",
        codePrefix: "Kode",
        editProfileDialogTitle: "Nama Panggilan & Motor",
        nicknameFieldLabel: "Nama Panggilan",
        bikeFieldLabel: "Motor (opsional)",
        saveBtn: "Simpan",
        cancelBtn: "Batal",
        createDialogTitle: "Buat Rombongan Baru",
        createDialogDesc: "Teman di sekitar (Android & iPhone) otomatis melihat rombongan ini tanpa perlu ketik kode.",
        convoyNameLabel: "Nama Rombongan",
        defaultConvoyName: "Touring Bareng",
        pinOptionalLabel: "PIN 4 Angka (Opsional)",
        startMeshNowBtn: "Mulai Mesh Sekarang",
        enterPinTitlePrefix: "Masukkan PIN",
        pin4DigitsLabel: "PIN 4 Angka",
        wrongPinError: "PIN tidak cocok dengan rombongan tersebut.",
        manualJoinTitle: "Gabung Pakai Kode",
        manualJoinDesc: "Masukkan Kode 4 Karakter yang tampil di layar HP teman.",
        convoyCodeFieldLabel: "Kode Rombongan (mis. K8P2)",
        joinMeshBtn: "Gabung Mesh",
        noPinBadge: "Tanpa PIN",
        pinPrefix: "PIN",
        closeBtn: "Tutup",
        micMutedTitle: "MIC DI-MUTE SEMENTARA",
        micSpeakingTitle: "SEDANG BICARA KE ROMBONGAN",
        micOpenTitle: "OPEN MIC 2-ARAH AKTIF",
        micMutedHint: "Ketuk area ini atau tombol AirPods/TWS untuk bicara lagi",
        micOpenHint: "Peredam angin otomatis aktif • Ketuk untuk Mute sementara",
        convoyMembersTitle: { n in "Rombongan Aktif (\(n) Motor)" },
        laggingCountBadge: { n in "\(n) tertinggal" },
        youSuffix: "Kamu",
        waitingFriendsEmpty: { name in "Menunggu teman bergabung ke '\(name)'...\nBuka RiderMesh di HP teman lalu ketuk Gabung." },
        direct1Hop: { rtt, gear in "Langsung (1 Hop\(rtt)) • \(gear)" },
        relayMultiHop: { hops, via, rtt in "Estafet Mesh (\(hops) Hop\(via)\(rtt))" },
        outOfRangeWaiting: "Di Luar Jangkauan • Menunggu Merapat Otomatis",
        quickSignalsTitle: "Sinyal Suara Cepat ke Semua Helm (1 Sentuh)",
        alertWaitBtn: "Tungguin!",
        alertWaitSpoken: "minta ditungguin sebentar",
        alertHazardBtn: "Awas Bahaya!",
        alertHazardSpoken: "memberi peringatan bahaya di depan",
        alertFuelBtn: "Cari SPBU",
        alertFuelSpoken: "mengajak mampir SPBU terdekat",
        alertPullOverBtn: "Menepi Dulu",
        alertPullOverSpoken: "mengajak rombongan menepi sebentar",
        rideOptionsTitle: "Opsi Suara & Kontrol Headset",
        voiceAlertsToggleTitle: "Pengumuman Suara Putus / Nyambung",
        voiceAlertsToggleSub: "Beri notif suara di helm saat ada teman tertinggal jauh",
        twsButtonToggleTitle: "Tombol Play/Pause TWS untuk Mute",
        twsButtonToggleSub: "Tekan tombol headset saat ingin mute cepat",
        meshActivityLogTitle: "Aktivitas Jaringan Mesh",
        endTouringBtn: "AKHIRI SESI TOURING",
        inviteQrTitle: "Undang Teman ke Rombongan",
        inviteQrDesc: { name in "Teman cukup buka RiderMesh dan klik '\(name)' di layar utama, atau masukkan kode:" },
        endConfirmTitle: "Akhiri Sesi Touring?",
        endConfirmDesc: "Koneksi offline mesh akan diputus. (Jika hanya ingin mengunci layar iPhone, tekan tombol Power—interkom tetap aktif di latar belakang).",
        endConfirmYes: "Ya, Selesai",
        endConfirmKeepRiding: "Lanjut Riding",
        guideTitle: "Panduan Cepat RiderMesh",
        guideSubtitle: "100% Offline Mesh • Lintas iPhone & Android",
        guideStep1Title: "Sambung AirPods / TWS ke iPhone Sendiri",
        guideStep1Body: "Bebas campur alat! Pengguna AirPods, TWS, headset kabel, atau interkom BT cukup koneksi ke HP masing-masing.",
        guideStep2Title: "Otomatis Terhubung iPhone & Android",
        guideStep2Body: "Sesama iPhone terhubung via Apple Wi-Fi Mesh berkecepatan tinggi, dan otomatis menjembatani suara dengan teman Android lewat Bluetooth LE L2CAP tanpa internet.",
        guideStep3Title: "Bebas Tukar Posisi & Auto-Rejoin",
        guideStep3Body: "Urutan barisan bebas berubah-ubah saat menyalip. Jika ada yang tertinggal di belakang, otomatis tersambung kembali saat merapat tanpa pencet layar.",
        guideStep4Title: "Saran Posisi HP Saat Riding",
        guideStep4Body: "Taruh iPhone di holder stang atau saku jaket depan agar sinyal Wi-Fi & Bluetooth antar-motor menjangkau lebih jauh.",
        guideGotItBtn: "Siap, Mengerti!",
        ttsJoined: { name in "\(name) bergabung" },
        ttsOutOfRange: { name in "\(name) di luar jangkauan" },
        ttsRejoined: { name in "\(name) tersambung kembali" },
        ttsQuickAlertFrom: { sender, msg in "Pesan dari \(sender), \(msg)" }
    )

    static let english = AppStrings(
        appTagline: "Offline Mesh Touring Intercom • Zero Data",
        guideBtn: "Guide",
        themeSystem: "System",
        themeLight: "Light",
        themeDark: "Dark",
        readyBannerTitle: "iPhone Ready to Ride!",
        readyBannerSubtitle: "Wi-Fi Mesh, Android BLE Bridge & Auto Noise Reduction Ready",
        setupCardTitle: "Quick Pre-Ride Check",
        setupMicTitle: "Microphone Permission",
        setupMicSub: "Required for 2-way voice intercom & mic testing",
        setupAllowBtn: "Allow",
        setupSettingsBtn: "Open Settings",
        identityLabel: "Your Rider Profile",
        editBtn: "Edit",
        btConnectedHint: "Ready for 2-way voice (AirPods / TWS / Intercom)",
        btDisconnectedTitle: "iPhone Speaker & Mic",
        btDisconnectedHint: "Connect AirPods, TWS or Helmet Headset in Bluetooth",
        autoNoiseBadge: "Auto Wind & Engine Noise Reduction Active",
        testMicStart: "Test Mic & Noise Reduction",
        testMicStop: "Stop Mic Test",
        testMicDetected: "Clear voice detected — ready to talk!",
        testMicFiltering: "Silent — wind & road rumble filtered out",
        createConvoyTitle: "START TOURING CONVOY",
        createConvoySubtitle: "Launch instant offline mesh across iPhone & Android",
        chipBikes: "Multi-Rider Mesh",
        chipFullDuplex: "2-Way Open Mic",
        chipOffline: "Dead-Zone Proof",
        rejoinLastLabel: "Rejoin Last Convoy",
        joinBtn: "JOIN",
        nearbyConvoysTitle: "Nearby Active Convoys",
        nearbyConvoysSub: "Auto-discovers nearby iPhone & Android convoys",
        enterCodeBtn: "Code",
        scanningNearby: "Scanning for nearby rider convoys...",
        riderPrefix: "Rider",
        codePrefix: "Code",
        editProfileDialogTitle: "Rider Name & Bike",
        nicknameFieldLabel: "Nickname",
        bikeFieldLabel: "Bike (optional)",
        saveBtn: "Save",
        cancelBtn: "Cancel",
        createDialogTitle: "Start New Convoy",
        createDialogDesc: "Nearby riders (iPhone & Android) will automatically see this convoy on their home screen.",
        convoyNameLabel: "Convoy Name",
        defaultConvoyName: "Sunday Ride",
        pinOptionalLabel: "4-Digit PIN (Optional)",
        startMeshNowBtn: "Launch Offline Mesh",
        enterPinTitlePrefix: "Enter PIN",
        pin4DigitsLabel: "4-Digit PIN",
        wrongPinError: "Incorrect PIN for this convoy.",
        manualJoinTitle: "Join by Convoy Code",
        manualJoinDesc: "Enter the 4-character code shown on your friend's screen.",
        convoyCodeFieldLabel: "Convoy Code (e.g. K8P2)",
        joinMeshBtn: "Join Mesh",
        noPinBadge: "Open Room",
        pinPrefix: "PIN",
        closeBtn: "Dismiss",
        micMutedTitle: "MIC TEMPORARILY MUTED",
        micSpeakingTitle: "TRANSMITTING TO CONVOY",
        micOpenTitle: "2-WAY OPEN MIC LIVE",
        micMutedHint: "Tap here or press your AirPods/TWS stem to unmute",
        micOpenHint: "Auto wind noise reduction on • Tap to temporarily Mute",
        convoyMembersTitle: { n in "Active Convoy (\(n) Riders)" },
        laggingCountBadge: { n in "\(n) out of range" },
        youSuffix: "You",
        waitingFriendsEmpty: { name in "Waiting for riders to join '\(name)'...\nOpen RiderMesh on friends' phones and tap Join." },
        direct1Hop: { rtt, gear in "Direct (1 Hop\(rtt)) • \(gear)" },
        relayMultiHop: { hops, via, rtt in "Mesh Relay (\(hops) Hops\(via)\(rtt))" },
        outOfRangeWaiting: "Out of Range • Waiting to Auto-Rejoin",
        quickSignalsTitle: "1-Tap Voice Alerts to All Helmets",
        alertWaitBtn: "Wait Up!",
        alertWaitSpoken: "asks the convoy to wait up",
        alertHazardBtn: "Hazard Ahead!",
        alertHazardSpoken: "warns of a road hazard ahead",
        alertFuelBtn: "Fuel Stop",
        alertFuelSpoken: "needs a gas station stop soon",
        alertPullOverBtn: "Pull Over",
        alertPullOverSpoken: "asks the group to pull over safely",
        rideOptionsTitle: "Voice Alerts & Headset Controls",
        voiceAlertsToggleTitle: "Voice Alerts on Disconnect / Rejoin",
        voiceAlertsToggleSub: "Announce in helmet when a rider falls behind or catches up",
        twsButtonToggleTitle: "Headset Play/Pause Mute Toggle",
        twsButtonToggleSub: "Single-press your headset button to quickly mute/unmute",
        meshActivityLogTitle: "Mesh Network Activity",
        endTouringBtn: "END TOURING SESSION",
        inviteQrTitle: "Invite Riders to Convoy",
        inviteQrDesc: { name in "Friends can simply tap '\(name)' on their RiderMesh home screen, or enter code:" },
        endConfirmTitle: "End Touring Session?",
        endConfirmDesc: "Offline mesh audio will disconnect. (To turn off your screen while riding, press the Power button—intercom stays live in the background).",
        endConfirmYes: "End Session",
        endConfirmKeepRiding: "Keep Riding",
        guideTitle: "RiderMesh Quick Guide",
        guideSubtitle: "100% Offline Mesh • Cross-Platform iPhone & Android",
        guideStep1Title: "Pair Any Headset to Your Own iPhone",
        guideStep1Body: "Mix gear freely! AirPods, TWS earbuds, wired headsets, or Bluetooth helmet intercoms connect only to each rider's own phone.",
        guideStep2Title: "Seamless iPhone + Android Mesh",
        guideStep2Body: "iPhones link via fast Apple Wi-Fi Mesh and automatically bridge audio with Android riders over BLE L2CAP with zero internet.",
        guideStep3Title: "Overtake Freely & Auto-Rejoin",
        guideStep3Body: "Swap positions in the pack anytime. Riders who drop behind automatically reconnect when back in range with zero screen taps.",
        guideStep4Title: "Best Phone Placement for Range",
        guideStep4Body: "Mount your iPhone on the handlebar or front jacket pocket for maximum wireless range.",
        guideGotItBtn: "Got It, Let's Ride!",
        ttsJoined: { name in "\(name) joined" },
        ttsOutOfRange: { name in "\(name) is out of range" },
        ttsRejoined: { name in "\(name) reconnected" },
        ttsQuickAlertFrom: { sender, msg in "Alert from \(sender), \(msg)" }
    )

    static func forLanguage(_ language: AppLanguage) -> AppStrings {
        language == .indonesian ? indonesian : english
    }
}
