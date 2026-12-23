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
    let refreshBtn: String
    let scanQrBtn: String
    let scanQrTitle: String
    let scanQrHint: String
    let scanQrPermHint: String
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
    let internetRelayOnly: String
    let outOfRangeWaiting: String
    let lastSeenPinFrozen: String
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
    let crashDetectionToggleTitle: String
    let crashDetectionToggleSub: String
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
    let ttsOutgoingConfirm: (String) -> String
    let ttsPinDropped: (String) -> String
    let noticeSentTitle: (String) -> String
    let noticePinAddedTitle: (String) -> String
    let noticePinReceivedTitle: (String, String) -> String
    let noticeGpsPendingSub: String
    // v2.0 Auth & Cloud Registration
    let authHeadline: String
    let authSubheadline: String
    let authGoogleSsoBtn: String
    let authGoogleDisabledNote: String
    let authOrEmailDivider: String
    let authSignInTab: String
    let authSignUpTab: String
    let authEmailLabel: String
    let authPasswordLabel: String
    let authSignInBtn: String
    let authSignUpBtn: String
    let authOtpTitle: String
    let authOtpDesc: String
    let authOtpCodeLabel: String
    let authOtpVerifyBtn: String
    let authOtpAlreadyConfirmedBtn: String
    let authOtpResendBtn: String
    let authEmailResentNote: String
    let authGuestModeBtn: String
    let authGuestModeHint: String
    let authInvalidCredentials: String
    let regTitle: String
    let regSubtitle: String
    let regEmailLabel: String
    let regNameLabel: String
    let regBikeLabel: String
    let regBloodTypeLabel: String
    let regEmergencyContactLabel: String
    let regSaveAndEnterBtn: String
    let regCloudSyncedBadge: String
    let regGuestLocalBadge: String
    let editRegistrationBtn: String
    let signOutBtn: String
    // v2.0 Hybrid Map, Cockpit, Hazards, Status & SOS
    let tabIntercom: String
    let tabMapRadar: String
    let tabCockpit: String
    let tabConvoySetup: String
    let transportHybridLive: String
    let transportMeshOnly: String
    let mapHeadingUpBtn: String
    let mapNorthUpBtn: String
    let mapExpandBtn: String
    let mapCompactBtn: String
    let focusSelfChip: String
    let roadCaptainBadge: String
    let mapFollowBtn: String
    let mapFitAllBtn: String
    let mapCacheAreaBtn: String
    let mapCachingProgress: (Int, Int) -> String
    let mapWaitingGpsFix: String
    let mapNoSignalGridHint: String
    let hazardDropTitle: String
    let hazardPotholeLabel: String
    let hazardGravelLabel: String
    let hazardClosedLabel: String
    let regroupPointLabel: String
    let setRegroupHereBtn: String
    let riderStatusSectionTitle: String
    let statusFuelBtn: String
    let statusFuelSpoken: String
    let statusTrafficBtn: String
    let statusTrafficSpoken: String
    let statusCheckBtn: String
    let statusCheckSpoken: String
    let statusRegroupBtn: String
    let statusRegroupSpoken: String
    let manualSosBtn: String
    let sosCountdownTitle: String
    let sosCountdownDesc: (Int) -> String
    let sosCancelSafeBtn: String
    let sosSendNowBtn: String
    let sosActiveBannerTitle: (String) -> String
    let sosActiveBannerSub: (String, Int, String) -> String
    let sosDismissBtn: String
    let ttsHazardNearby: (String, String, Int) -> String
    let ttsCrashIncoming: (String) -> String
    let ttsStatusUpdate: (String, String) -> String
    let ttsPinFrom: (String, String) -> String
    // Google Maps Route Navigation
    let routeBtn: String
    let routeDialogTitle: String
    let routeDialogHint: String
    let routePasteBtn: String
    let routeStartBtn: String
    let routeClearBtn: String
    let routeResolving: String
    let routeParseError: String
    let routeOfflineFallbackTag: String
    let routeRemainingLabel: (String, String) -> String
    let routeArrivedText: String
    let routeByCaptainBadge: String
    let routeCaptainOnlyHint: String
    let ttsCaptainRouteSet: (String, String) -> String
    let ttsCaptainRouteCleared: (String) -> String
    // Place Search & Hybrid/Offline Mode
    let routeTabSearch: String
    let routeTabLink: String
    let routeSearchPlaceholder: String
    let routeSearching: String
    let routeSearchEmpty: String
    let modeSelectorTitle: String
    let modeOfflineBtn: String
    let modeHybridBtn: String
    let modeOfflineDesc: String
    let modeHybridDesc: String
    let voiceRelayToggleTitle: String
    let voiceRelayToggleSub: String
    let relayStbLabel: String
    let relayMqttLabel: String
    let relayOffLabel: String

    static let indonesian = AppStrings(
        appTagline: "Interkom Touring Hybrid • Suara 100% Offline Mesh",
        guideBtn: "Panduan",
        themeSystem: "Sistem",
        themeLight: "Terang",
        themeDark: "Gelap",
        readyBannerTitle: "iPhone Siap Touring!",
        readyBannerSubtitle: "Wi-Fi Mesh, Jembatan Android, GPS & Peredam Angin Aktif",
        setupCardTitle: "Persiapan Sebelum Jalan",
        setupMicTitle: "Izin Mikrofon",
        setupMicSub: "Wajib untuk ngobrol 2-arah & tes suara",
        setupAllowBtn: "Izinkan",
        setupSettingsBtn: "Buka Pengaturan",
        identityLabel: "Profil Rider Terdaftar",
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
        createConvoySubtitle: "Buka Interkom Offline, Peta Live Konvoi, Pin Bahaya & Crash SOS",
        chipBikes: "Mesh Multi-Rider",
        chipFullDuplex: "Open Mic 2-Arah",
        chipOffline: "Kebal Blankspot",
        rejoinLastLabel: "Lanjut Rombongan Terakhir",
        joinBtn: "GABUNG",
        nearbyConvoysTitle: "Rombongan Aktif di Sekitar",
        nearbyConvoysSub: "Otomatis mendeteksi rombongan iPhone & Android",
        enterCodeBtn: "Kode",
        refreshBtn: "Segarkan",
        scanQrBtn: "QR",
        scanQrTitle: "Scan QR Rombongan",
        scanQrHint: "Arahkan kamera ke QR KONVOX di HP teman untuk langsung bergabung.",
        scanQrPermHint: "Izinkan akses kamera untuk memindai QR rombongan teman.",
        scanningNearby: "Memindai sinyal rombongan teman di sekitar...",
        riderPrefix: "Rider",
        codePrefix: "Kode",
        editProfileDialogTitle: "Nama Panggilan & Motor",
        nicknameFieldLabel: "Nama Panggilan",
        bikeFieldLabel: "Motor (opsional)",
        saveBtn: "Simpan",
        cancelBtn: "Batal",
        createDialogTitle: "Buat Rombongan Baru",
        createDialogDesc: "Teman di sekitar otomatis melihat rombongan ini sekaligus mengaktifkan relay GPS terenkripsi jarak jauh.",
        convoyNameLabel: "Nama Rombongan",
        defaultConvoyName: "Touring Bareng",
        pinOptionalLabel: "PIN 4 Angka (Opsional)",
        startMeshNowBtn: "Mulai KONVOX Sekarang",
        enterPinTitlePrefix: "Masukkan PIN",
        pin4DigitsLabel: "PIN 4 Angka",
        wrongPinError: "PIN tidak cocok dengan rombongan tersebut.",
        manualJoinTitle: "Gabung Pakai Kode",
        manualJoinDesc: "Masukkan Kode 4 Karakter yang tampil di layar HP teman.",
        convoyCodeFieldLabel: "Kode Rombongan (mis. K8P2)",
        joinMeshBtn: "Gabung Rombongan",
        noPinBadge: "Bebas PIN",
        pinPrefix: "PIN",
        closeBtn: "Tutup",
        micMutedTitle: "MIC DI-MUTE SEMENTARA",
        micSpeakingTitle: "SEDANG BICARA KE ROMBONGAN",
        micOpenTitle: "OPEN MIC 2-ARAH AKTIF",
        micMutedHint: "Ketuk area ini atau tombol AirPods/TWS untuk bicara lagi",
        micOpenHint: "Peredam angin otomatis aktif • Ketuk untuk Mute sementara",
        convoyMembersTitle: { n in "Rombongan Aktif (\(n) Rider)" },
        laggingCountBadge: { n in "\(n) terputus" },
        youSuffix: "Kamu",
        waitingFriendsEmpty: { name in "Menunggu teman bergabung ke '\(name)'...\nBuka KONVOX di HP teman lalu ketuk Gabung." },
        direct1Hop: { rtt, gear in "Mesh Langsung (1 Hop\(rtt)) • \(gear)" },
        relayMultiHop: { hops, via, rtt in "Estafet Mesh (\(hops) Hop\(via)\(rtt))" },
        internetRelayOnly: "Relay 4G Terenkripsi • Suara Tunggu Merapat",
        outOfRangeWaiting: "Di Luar Jangkauan • Menunggu Merapat",
        lastSeenPinFrozen: "Pin Terakhir Dikunci",
        quickSignalsTitle: "Sinyal Suara Cepat ke Semua Helm (1 Sentuh)",
        alertWaitBtn: "Tungguin!",
        alertWaitSpoken: "minta ditungguin sebentar",
        alertHazardBtn: "Awas Bahaya!",
        alertHazardSpoken: "memberi peringatan bahaya di depan",
        alertFuelBtn: "Cari SPBU",
        alertFuelSpoken: "mengajak mampir SPBU terdekat",
        alertPullOverBtn: "Menepi Dulu",
        alertPullOverSpoken: "mengajak rombongan menepi sebentar",
        rideOptionsTitle: "Opsi Suara, Headset & Deteksi Jatuh",
        voiceAlertsToggleTitle: "Pengumuman Suara Status & Bahaya",
        voiceAlertsToggleSub: "Beri notif suara di helm saat teman terpisah atau dekat pin bahaya",
        twsButtonToggleTitle: "Tombol Play/Pause TWS untuk Mute",
        twsButtonToggleSub: "Tekan tombol headset saat ingin mute cepat",
        crashDetectionToggleTitle: "Auto Crash & Fall SOS Detector",
        crashDetectionToggleSub: "Pantau benturan keras saat melaju > 22 km/j dan kirim SOS otomatis",
        meshActivityLogTitle: "Log Aktivitas KONVOX",
        endTouringBtn: "AKHIRI SESI TOURING",
        inviteQrTitle: "Undang Teman ke Rombongan",
        inviteQrDesc: { name in "Teman cukup buka KONVOX dan klik '\(name)' di layar utama, atau masukkan kode:" },
        endConfirmTitle: "Akhiri Sesi Touring?",
        endConfirmDesc: "Koneksi offline mesh & radar pelacakan akan diputus.",
        endConfirmYes: "Ya, Selesai",
        endConfirmKeepRiding: "Lanjut Riding",
        guideTitle: "Panduan Cepat KONVOX",
        guideSubtitle: "Suara 100% Offline Mesh • Peta & SOS Hybrid Lintas OS",
        guideStep1Title: "Sambung AirPods / TWS ke iPhone Sendiri",
        guideStep1Body: "Bebas campur alat! Pengguna AirPods, TWS, headset kabel, atau interkom BT cukup koneksi ke HP masing-masing.",
        guideStep2Title: "Wi-Fi AWDL + BLE & Opsional Wi-Fi 5GHz",
        guideStep2Body: "Sesama iPhone memakai AWDL Network.framework 5 GHz (0 Bluetooth). iPhone ↔ Android terhubung lewat BLE 5.0 L2CAP atau scan QR Wi-Fi 5GHz Android dari kamera iPhone.",
        guideStep3Title: "Scan QR, Segarkan Radar & Tukar Posisi",
        guideStep3Body: "Urutan barisan bebas bertukar; gabung cepat lewat tombol QR, Segarkan daftar sekitar, atau Kode Room. Menekan Awas Bahaya memperingatkan motor di belakang.",
        guideStep4Title: "Saran Posisi HP & Rute Google Maps",
        guideStep4Body: "Taruh iPhone di holder stang atau saku jaket depan untuk sinyal terbaik. Ketuk tombol Rute Maps lalu tempel link Google Maps untuk navigasi belokan langsung di KONVOX.",
        guideGotItBtn: "Siap, Mengerti!",
        ttsJoined: { name in "\(name) baru saja bergabung ke rombongan" },
        ttsOutOfRange: { name in "Sinyal \(name) di luar jangkauan" },
        ttsRejoined: { name in "\(name) kembali tersambung" },
        ttsQuickAlertFrom: { sender, msg in "Perhatian dari \(sender), \(msg)" },
        ttsOutgoingConfirm: { msg in "Siap, mengirim info \(msg)" },
        ttsPinDropped: { cat in "Pin \(cat) ditandai di peta" },
        noticeSentTitle: { title in "Terkirim ke Rombongan: \(title)" },
        noticePinAddedTitle: { cat in "Pin Ditambahkan: \(cat)" },
        noticePinReceivedTitle: { sender, cat in "Pin dari \(sender): \(cat)" },
        noticeGpsPendingSub: "Menunggu kunci GPS — pastikan di luar ruangan / lokasi aktif.",
        authHeadline: "Masuk & Registrasi Rider",
        authSubheadline: "Simpan profil motor & kontak darurat SOS sekali saja. Tetap aktif di blankspot tanpa internet.",
        authGoogleSsoBtn: "Lanjutkan dengan Google",
        authGoogleDisabledNote: "Login Google 1-klik (OAuth) belum diaktifkan pada server autentikasi. Silakan daftar / masuk langsung pakai Gmail & sandi di bawah.",
        authOrEmailDivider: "ATAU PAKAI EMAIL GMAIL",
        authSignInTab: "Masuk",
        authSignUpTab: "Daftar Baru",
        authEmailLabel: "Alamat Email Gmail",
        authPasswordLabel: "Kata Sandi (min. 6 karakter)",
        authSignInBtn: "Masuk Akun",
        authSignUpBtn: "Daftar Akun",
        authOtpTitle: "Verifikasi Akun Email",
        authOtpDesc: "Cek inbox/spam Gmail Anda — masukkan kode OTP 6 digit atau klik tautan konfirmasi yang dikirim, lalu ketuk tombol di bawah.",
        authOtpCodeLabel: "Kode OTP 6 Digit",
        authOtpVerifyBtn: "Verifikasi OTP",
        authOtpAlreadyConfirmedBtn: "Sudah Klik Verifikasi? Masuk Sekarang",
        authOtpResendBtn: "Kirim Ulang Email Verifikasi",
        authEmailResentNote: "Email verifikasi baru sudah dikirim ke Gmail Anda.",
        authGuestModeBtn: "Masuk Cepat Offline (Tanpa Sinyal)",
        authGuestModeHint: "Khusus area blankspot. Data hanya disimpan di iPhone.",
        authInvalidCredentials: "Email atau kata sandi belum cocok.",
        regTitle: "Lengkapi Data Rider",
        regSubtitle: "Data tersinkron aman ke akun Gmail (otomatis pulih saat refresh 7-harian atau install ulang).",
        regEmailLabel: "Email Terverifikasi",
        regNameLabel: "Nama Panggilan Rider",
        regBikeLabel: "Jenis / Tipe Motor",
        regBloodTypeLabel: "Golongan Darah (opsional SOS)",
        regEmergencyContactLabel: "No. Kontak Darurat Keluarga (opsional)",
        regSaveAndEnterBtn: "Simpan & Masuk Lobi KONVOX",
        regCloudSyncedBadge: "Tersinkron Cloud",
        regGuestLocalBadge: "Lokal Tanpa Login",
        editRegistrationBtn: "Data Registrasi & SOS",
        signOutBtn: "Keluar Akun",
        tabIntercom: "INTERKOM",
        tabMapRadar: "PETA KONVOI",
        tabCockpit: "KOKPIT & PETA",
        tabConvoySetup: "TIM & OPSI",
        transportHybridLive: "MESH + RELAY 4G",
        transportMeshOnly: "100% OFFLINE MESH",
        mapHeadingUpBtn: "Arah Motor",
        mapNorthUpBtn: "Utara",
        mapExpandBtn: "Perluas",
        mapCompactBtn: "Ringkas",
        focusSelfChip: "Saya",
        roadCaptainBadge: "Road Captain",
        mapFollowBtn: "Ikuti",
        mapFitAllBtn: "Semua",
        mapCacheAreaBtn: "Cache Area",
        mapCachingProgress: { done, total in "Simpan Peta \(done)/\(total)" },
        mapWaitingGpsFix: "Mencari kunci satelit GPS...",
        mapNoSignalGridHint: "Grid Taktis aktif di blankspot tanpa cache peta",
        hazardDropTitle: "Pin Bahaya & Titik Kumpul (GPS)",
        hazardPotholeLabel: "Lubang / Jalan Rusak",
        hazardGravelLabel: "Pasir / Oli / Licin",
        hazardClosedLabel: "Jalan Tertutup",
        regroupPointLabel: "Titik Kumpul Rombongan",
        setRegroupHereBtn: "Set Titik Kumpul",
        riderStatusSectionTitle: "Status Cepat Rider",
        statusFuelBtn: "Isi Bensin",
        statusFuelSpoken: "mampir isi bensin dulu",
        statusTrafficBtn: "Tertahan Macet",
        statusTrafficSpoken: "tertahan lampu merah atau macet",
        statusCheckBtn: "Cek Motor/Ban",
        statusCheckSpoken: "berhenti sebentar cek ban atau motor",
        statusRegroupBtn: "Ke Titik Kumpul",
        statusRegroupSpoken: "lanjut menuju titik kumpul",
        manualSosBtn: "SOS DARURAT",
        sosCountdownTitle: "TERDETEKSI BENTURAN KERAS!",
        sosCountdownDesc: { sec in "Mengirim sinyal SOS & koordinat ke semua teman dalam \(sec) detik..." },
        sosCancelSafeBtn: "SAYA AMAN — BATALKAN SOS",
        sosSendNowBtn: "Kirim SOS Sekarang",
        sosActiveBannerTitle: { sender in "DARURAT SOS DARI \(sender.uppercased())" },
        sosActiveBannerSub: { dist, speed, med in "\(dist) • Kec. awal \(speed) km/j\(med)" },
        sosDismissBtn: "Tandai Ditangani",
        ttsHazardNearby: { sender, cat, meters in "Hati-hati, ada info \(cat) dari \(sender), sekitar \(meters) meter di depan" },
        ttsCrashIncoming: { sender in "Darurat! Sinyal S O S dari \(sender). Segera periksa peta konvoi" },
        ttsStatusUpdate: { sender, status in "Info dari \(sender), \(status)" },
        ttsPinFrom: { sender, label in "\(sender) menandai \(label) di peta" },
        routeBtn: "Rute Maps",
        routeDialogTitle: "Atur Tujuan Konvoi",
        routeDialogHint: "Cari tempat langsung di peta atau tempel link Bagikan Rute dari Google Maps untuk navigasi di KONVOX.",
        routePasteBtn: "Tempel Clipboard",
        routeStartBtn: "Mulai Navigasi",
        routeClearBtn: "Hapus Rute",
        routeResolving: "Mengambil jalur rute...",
        routeParseError: "Link/lokasi tidak terbaca. Pastikan berisi URL Google Maps atau koordinat valid.",
        routeOfflineFallbackTag: "GARIS OFFLINE",
        routeRemainingLabel: { dist, eta in "Sisa \(dist) • ETA \(eta)" },
        routeArrivedText: "Tiba di tujuan!",
        routeByCaptainBadge: "Rute Road Captain",
        routeCaptainOnlyHint: "Hanya Road Captain yang dapat mengatur rute rombongan",
        ttsCaptainRouteSet: { captain, dest in "\(captain) menentukan rute konvoi menuju \(dest)" },
        ttsCaptainRouteCleared: { captain in "\(captain) menghapus rute konvoi" },
        routeTabSearch: "Cari Tempat",
        routeTabLink: "Link Maps",
        routeSearchPlaceholder: "Cari cafe, SPBU, kota, wisata...",
        routeSearching: "Mencari lokasi...",
        routeSearchEmpty: "Tidak ada hasil ditemukan. Coba kata kunci lain.",
        modeSelectorTitle: "Mode Koneksi",
        modeOfflineBtn: "Full Offline",
        modeHybridBtn: "Hybrid Data",
        modeOfflineDesc: "100% Mesh lokal (Wi-Fi / BLE) • 0 kuota internet",
        modeHybridDesc: "Mesh lokal utama + Relay E2E STB / cadangan MQTT via paket data",
        voiceRelayToggleTitle: "Suara via 4G (Uji Coba)",
        voiceRelayToggleSub: "Kirim suara bundel lewat relay data meski teman masih dekat",
        relayStbLabel: "RLY:STB",
        relayMqttLabel: "RLY:MQTT",
        relayOffLabel: "RLY:OFF"
    )

    static let english = AppStrings(
        appTagline: "Hybrid Touring Intercom • 100% Offline Voice Mesh",
        guideBtn: "Guide",
        themeSystem: "System",
        themeLight: "Light",
        themeDark: "Dark",
        readyBannerTitle: "iPhone Ready to Ride!",
        readyBannerSubtitle: "Wi-Fi Mesh, Android BLE Bridge, GPS Radar & Wind Filter Ready",
        setupCardTitle: "Quick Pre-Ride Check",
        setupMicTitle: "Microphone Permission",
        setupMicSub: "Required for 2-way voice intercom & mic testing",
        setupAllowBtn: "Allow",
        setupSettingsBtn: "Open Settings",
        identityLabel: "Registered Rider Profile",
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
        createConvoySubtitle: "Launch Voice Mesh, Live GPS Map & Radar, Hazard Pins & Crash SOS",
        chipBikes: "Multi-Rider Mesh",
        chipFullDuplex: "2-Way Open Mic",
        chipOffline: "Dead-Zone Proof",
        rejoinLastLabel: "Rejoin Last Convoy",
        joinBtn: "JOIN",
        nearbyConvoysTitle: "Nearby Active Convoys",
        nearbyConvoysSub: "Auto-discovers nearby iPhone & Android convoys",
        enterCodeBtn: "Code",
        refreshBtn: "Refresh",
        scanQrBtn: "QR",
        scanQrTitle: "Scan Convoy QR",
        scanQrHint: "Point your camera at your friend's KONVOX QR to join immediately.",
        scanQrPermHint: "Allow camera access to scan your friend's convoy QR code.",
        scanningNearby: "Scanning for nearby rider convoys...",
        riderPrefix: "Rider",
        codePrefix: "Code",
        editProfileDialogTitle: "Rider Name & Bike",
        nicknameFieldLabel: "Nickname",
        bikeFieldLabel: "Bike (optional)",
        saveBtn: "Save",
        cancelBtn: "Cancel",
        createDialogTitle: "Start New Convoy",
        createDialogDesc: "Nearby riders see this convoy automatically while long-range GPS & SOS sync via encrypted relay.",
        convoyNameLabel: "Convoy Name",
        defaultConvoyName: "Sunday Ride",
        pinOptionalLabel: "4-Digit PIN (Optional)",
        startMeshNowBtn: "Launch KONVOX Now",
        enterPinTitlePrefix: "Enter PIN",
        pin4DigitsLabel: "4-Digit PIN",
        wrongPinError: "Incorrect PIN for this convoy.",
        manualJoinTitle: "Join by Convoy Code",
        manualJoinDesc: "Enter the 4-character code shown on your friend's screen.",
        convoyCodeFieldLabel: "Convoy Code (e.g. K8P2)",
        joinMeshBtn: "Join Convoy",
        noPinBadge: "Open",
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
        waitingFriendsEmpty: { name in "Waiting for riders to join '\(name)'...\nOpen KONVOX on friends' phones and tap Join." },
        direct1Hop: { rtt, gear in "Direct Mesh (1 Hop\(rtt)) • \(gear)" },
        relayMultiHop: { hops, via, rtt in "Mesh Relay (\(hops) Hops\(via)\(rtt))" },
        internetRelayOnly: "Encrypted 4G Relay • Audio on Standby",
        outOfRangeWaiting: "Out of Range • Waiting to Auto-Rejoin",
        lastSeenPinFrozen: "Last-Seen Pin Locked",
        quickSignalsTitle: "1-Tap Voice Alerts to All Helmets",
        alertWaitBtn: "Wait Up!",
        alertWaitSpoken: "asks the convoy to wait up",
        alertHazardBtn: "Hazard Ahead!",
        alertHazardSpoken: "warns of a road hazard ahead",
        alertFuelBtn: "Fuel Stop",
        alertFuelSpoken: "needs a gas station stop soon",
        alertPullOverBtn: "Pull Over",
        alertPullOverSpoken: "asks the group to pull over safely",
        rideOptionsTitle: "Voice, Headset & Crash SOS Controls",
        voiceAlertsToggleTitle: "Voice Alerts on Status & Hazards",
        voiceAlertsToggleSub: "Announce in helmet for disconnect/rejoin or 85m road hazard pins",
        twsButtonToggleTitle: "Headset Play/Pause Mute Toggle",
        twsButtonToggleSub: "Single-press your headset button to quickly mute/unmute",
        crashDetectionToggleTitle: "Auto Crash & Fall SOS Detector",
        crashDetectionToggleSub: "Monitor severe impacts above 22 km/h for 15s SOS countdown",
        meshActivityLogTitle: "KONVOX Activity Log",
        endTouringBtn: "END TOURING SESSION",
        inviteQrTitle: "Invite Riders to Convoy",
        inviteQrDesc: { name in "Friends can tap '\(name)' on their KONVOX home screen, or enter code:" },
        endConfirmTitle: "End Touring Session?",
        endConfirmDesc: "Offline mesh audio and live radar tracking will stop.",
        endConfirmYes: "End Session",
        endConfirmKeepRiding: "Keep Riding",
        guideTitle: "KONVOX Quick Guide",
        guideSubtitle: "100% Offline Voice Mesh • Hybrid Map & Crash SOS",
        guideStep1Title: "Pair Any Headset to Your Own iPhone",
        guideStep1Body: "Mix gear freely! AirPods, TWS earbuds, wired headsets, or Bluetooth helmet intercoms pair only to each rider's own phone.",
        guideStep2Title: "5 GHz AWDL + BLE & Optional Wi-Fi Bridge",
        guideStep2Body: "iPhone ↔ iPhone uses low-latency AWDL Network.framework UDP. iPhone ↔ Android bridges via BLE 5.0 L2CAP or by scanning the Road Captain's 5 GHz Wi-Fi QR from Camera.",
        guideStep3Title: "QR Join, Radar Refresh & Pack Overtaking",
        guideStep3Body: "Swap positions anytime; join via QR Scan, Refresh radar, or Room Code. Hazard Ahead pins GPS coordinates and alerts trailing riders within 85m.",
        guideStep4Title: "Phone Placement & Google Maps Route",
        guideStep4Body: "Mount your iPhone on the handlebar or front jacket pocket for maximum range. Tap Route in the map card to paste any Google Maps link for turn-by-turn navigation inside KONVOX.",
        guideGotItBtn: "Got It, Let's Ride!",
        ttsJoined: { name in "\(name) just joined the convoy" },
        ttsOutOfRange: { name in "\(name) moved out of range" },
        ttsRejoined: { name in "\(name) is back online" },
        ttsQuickAlertFrom: { sender, msg in "Heads up from \(sender), \(msg)" },
        ttsOutgoingConfirm: { msg in "Got it, sending \(msg)" },
        ttsPinDropped: { cat in "Pinned \(cat) on the map" },
        noticeSentTitle: { title in "Broadcast to Convoy: \(title)" },
        noticePinAddedTitle: { cat in "Pin Dropped: \(cat)" },
        noticePinReceivedTitle: { sender, cat in "Pin from \(sender): \(cat)" },
        noticeGpsPendingSub: "Waiting for GPS lock — keep Location ON outdoors.",
        authHeadline: "Rider Sign In & Registration",
        authSubheadline: "Save your bike profile & SOS contact once. Stays active offline in zero-signal blankspots.",
        authGoogleSsoBtn: "Continue with Google",
        authGoogleDisabledNote: "1-tap Google OAuth Sign-In is not enabled on the auth server yet. Please sign up / sign in below.",
        authOrEmailDivider: "OR USE GMAIL ACCOUNT",
        authSignInTab: "Sign In",
        authSignUpTab: "Create Account",
        authEmailLabel: "Gmail / Email Address",
        authPasswordLabel: "Password (min. 6 chars)",
        authSignInBtn: "Sign In",
        authSignUpBtn: "Register Account",
        authOtpTitle: "Verify Your Email",
        authOtpDesc: "Check your Gmail inbox or spam — enter the 6-digit code or open the verification link, then confirm below.",
        authOtpCodeLabel: "6-Digit OTP Code",
        authOtpVerifyBtn: "Verify OTP",
        authOtpAlreadyConfirmedBtn: "Already Verified? Sign In Now",
        authOtpResendBtn: "Resend Verification Email",
        authEmailResentNote: "A fresh verification email was sent to your inbox.",
        authGuestModeBtn: "Quick Offline Guest Mode (No Signal)",
        authGuestModeHint: "Emergency bypass for blankspot meetups. Stored on device.",
        authInvalidCredentials: "Invalid email or password.",
        regTitle: "Rider Registration Form",
        regSubtitle: "Synced to your Gmail account so 7-day refreshes or reinstalls restore your profile automatically.",
        regEmailLabel: "Verified Email",
        regNameLabel: "Rider Nickname",
        regBikeLabel: "Motorcycle / Bike Model",
        regBloodTypeLabel: "Blood Type (optional for SOS)",
        regEmergencyContactLabel: "Emergency Family Contact (optional)",
        regSaveAndEnterBtn: "Save & Enter KONVOX Lobby",
        regCloudSyncedBadge: "Cloud Synced",
        regGuestLocalBadge: "Offline Guest",
        editRegistrationBtn: "Registration & SOS Info",
        signOutBtn: "Sign Out",
        tabIntercom: "INTERCOM",
        tabMapRadar: "CONVOY MAP",
        tabCockpit: "COCKPIT & MAP",
        tabConvoySetup: "CONVOY & SETUP",
        transportHybridLive: "MESH + 4G RELAY",
        transportMeshOnly: "100% OFFLINE MESH",
        mapHeadingUpBtn: "Heading",
        mapNorthUpBtn: "North",
        mapExpandBtn: "Expand",
        mapCompactBtn: "Compact",
        focusSelfChip: "Me",
        roadCaptainBadge: "Road Captain",
        mapFollowBtn: "Follow",
        mapFitAllBtn: "Fit All",
        mapCacheAreaBtn: "Cache Area",
        mapCachingProgress: { done, total in "Caching \(done)/\(total)" },
        mapWaitingGpsFix: "Acquiring satellite GPS fix...",
        mapNoSignalGridHint: "Tactical Radar Grid active offline without cached tiles",
        hazardDropTitle: "GPS Road Hazard & Regroup Pins",
        hazardPotholeLabel: "Pothole / Rough Road",
        hazardGravelLabel: "Sand / Oil / Slippery",
        hazardClosedLabel: "Road Closed",
        regroupPointLabel: "Convoy Regroup Point",
        setRegroupHereBtn: "Set Regroup Pin",
        riderStatusSectionTitle: "1-Tap Rider Status",
        statusFuelBtn: "Fuel Stop",
        statusFuelSpoken: "stopping for fuel",
        statusTrafficBtn: "Traffic Hold",
        statusTrafficSpoken: "stuck in traffic or red light",
        statusCheckBtn: "Bike Check",
        statusCheckSpoken: "pulling over for a quick bike check",
        statusRegroupBtn: "Heading to Pin",
        statusRegroupSpoken: "riding ahead to the regroup point",
        manualSosBtn: "MANUAL SOS",
        sosCountdownTitle: "SEVERE IMPACT DETECTED!",
        sosCountdownDesc: { sec in "Broadcasting emergency SOS & GPS coordinates to all riders in \(sec)s..." },
        sosCancelSafeBtn: "I AM SAFE — CANCEL SOS",
        sosSendNowBtn: "Send SOS Now",
        sosActiveBannerTitle: { sender in "EMERGENCY SOS FROM \(sender.uppercased())" },
        sosActiveBannerSub: { dist, speed, med in "\(dist) • Pre-impact \(speed) km/h\(med)" },
        sosDismissBtn: "Acknowledge",
        ttsHazardNearby: { sender, cat, meters in "Heads up, \(cat) spotted by \(sender), about \(meters) meters ahead" },
        ttsCrashIncoming: { sender in "Emergency S O S alert from \(sender)! Check your convoy map right away" },
        ttsStatusUpdate: { sender, status in "Update from \(sender), \(status)" },
        ttsPinFrom: { sender, label in "\(sender) pinned \(label) on the map" },
        routeBtn: "Route",
        routeDialogTitle: "Set Convoy Destination",
        routeDialogHint: "Search a place directly or paste a Google Maps Share Route link to navigate inside KONVOX.",
        routePasteBtn: "Paste Clipboard",
        routeStartBtn: "Start Navigation",
        routeClearBtn: "Clear Route",
        routeResolving: "Resolving road route...",
        routeParseError: "Could not parse link/location. Paste a Google Maps URL or coordinates.",
        routeOfflineFallbackTag: "OFFLINE LINE",
        routeRemainingLabel: { dist, eta in "\(dist) left • ETA \(eta)" },
        routeArrivedText: "Arrived at destination!",
        routeByCaptainBadge: "Road Captain Route",
        routeCaptainOnlyHint: "Only the Road Captain can set the convoy route",
        ttsCaptainRouteSet: { captain, dest in "\(captain) set the convoy route to \(dest)" },
        ttsCaptainRouteCleared: { captain in "\(captain) cleared the convoy route" },
        routeTabSearch: "Search Place",
        routeTabLink: "Maps Link",
        routeSearchPlaceholder: "Search cafe, gas station, city...",
        routeSearching: "Searching places...",
        routeSearchEmpty: "No matching places found. Try another query.",
        modeSelectorTitle: "Connection Mode",
        modeOfflineBtn: "Full Offline",
        modeHybridBtn: "Hybrid Data",
        modeOfflineDesc: "100% local Mesh (Wi-Fi / BLE) • Zero mobile data",
        modeHybridDesc: "Local Mesh primary + E2E STB Relay / MQTT fallback over data",
        voiceRelayToggleTitle: "Voice via 4G (Test)",
        voiceRelayToggleSub: "Stream bundled voice over data relay even when peers are nearby",
        relayStbLabel: "RLY:STB",
        relayMqttLabel: "RLY:MQTT",
        relayOffLabel: "RLY:OFF"
    )

    static func forLanguage(_ language: AppLanguage) -> AppStrings {
        language == .indonesian ? indonesian : english
    }
}
