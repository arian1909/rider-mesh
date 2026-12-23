package id.touring.ridermesh.ui.i18n

import java.util.Locale

enum class AppLanguage(val code: String, val shortLabel: String, val fullName: String) {
    INDONESIAN("id", "ID", "Bahasa Indonesia"),
    ENGLISH("en", "EN", "English");

    companion object {
        fun defaultFromDevice(): AppLanguage {
            val lang = Locale.getDefault().language.lowercase(Locale.US)
            return if (lang == "id" || lang == "in") INDONESIAN else ENGLISH
        }

        fun fromCode(code: String?): AppLanguage {
            if (code == null) return defaultFromDevice()
            return entries.find { it.code.equals(code, ignoreCase = true) } ?: defaultFromDevice()
        }
    }
}

enum class AppThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun next(): AppThemeMode = when (this) {
        SYSTEM -> LIGHT
        LIGHT -> DARK
        DARK -> SYSTEM
    }

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.find { it.storageKey == key } ?: SYSTEM
    }
}

interface AppStrings {
    val appTagline: String
    val guideBtn: String
    val themeSystem: String
    val themeLight: String
    val themeDark: String
    val readyBannerTitle: String
    val readyBannerSubtitle: String
    val setupCardTitle: String
    val setupPermTitle: String
    val setupPermSub: String
    val setupPermBtn: String
    val setupWifiTitle: String
    val setupWifiSub: String
    val setupWifiBtn: String
    val setupBtTitle: String
    val setupBtSub: String
    val setupBtBtn: String
    val setupLocTitle: String
    val setupLocSub: String
    val setupLocBtn: String
    val setupBatTitle: String
    val setupBatSub: String
    val setupBatBtn: String
    val openSettingsBtn: String
    val doneConfiguredBtn: String
    val identityLabel: String
    val editBtn: String
    val btConnectedHint: String
    val btDisconnectedTitle: String
    val btDisconnectedHint: String
    val pairBtBtn: String
    val autoNoiseBadge: String
    val testMicStart: String
    val testMicStop: String
    val testMicDetected: String
    val testMicFiltering: String
    val createConvoyTitle: String
    val createConvoySubtitle: String
    val chipBikes: String
    val chipFullDuplex: String
    val chipOffline: String
    val rejoinLastLabel: String
    val joinBtn: String
    val nearbyConvoysTitle: String
    val nearbyConvoysSub: String
    val enterCodeBtn: String
    val refreshBtn: String
    val scanQrBtn: String
    val scanQrTitle: String
    val scanQrHint: String
    val scanQrPermHint: String
    val scanQrGrantBtn: String
    val scanningNearby: String
    val enablePermissionsToScan: String
    val riderPrefix: String
    val codePrefix: String
    val editProfileDialogTitle: String
    val nicknameFieldLabel: String
    val bikeFieldLabel: String
    val saveBtn: String
    val cancelBtn: String
    val createDialogTitle: String
    val createDialogDesc: String
    val convoyNameLabel: String
    val defaultConvoyName: String
    val pinOptionalLabel: String
    val startMeshNowBtn: String
    val enterPinDialogTitle: (String) -> String
    val pin4DigitsLabel: String
    val wrongPinError: String
    val manualJoinTitle: String
    val manualJoinDesc: String
    val convoyCodeFieldLabel: String
    val joinMeshBtn: String
    // Active Ride Screen
    val noPinBadge: String
    val pinBadge: (String) -> String
    val signalFromPrefix: (String) -> String
    val closeBtn: String
    val micMutedTitle: String
    val micSpeakingTitle: String
    val micOpenTitle: String
    val micMutedHint: String
    val micOpenHint: String
    val convoyMembersTitle: (Int) -> String
    val laggingCountBadge: (Int) -> String
    val youSuffix: String
    val gearActiveSuffix: (String) -> String
    val waitingFriendsEmpty: (String) -> String
    val direct1Hop: (String, String) -> String
    val relayMultiHop: (Int, String, String) -> String
    val internetRelayOnly: String
    val outOfRangeWaiting: String
    val lastSeenPinFrozen: String
    val quickSignalsTitle: String
    val alertWaitBtn: String
    val alertWaitSpoken: String
    val alertHazardBtn: String
    val alertHazardSpoken: String
    val alertFuelBtn: String
    val alertFuelSpoken: String
    val alertPullOverBtn: String
    val alertPullOverSpoken: String
    val rideOptionsTitle: String
    val voiceAlertsToggleTitle: String
    val voiceAlertsToggleSub: String
    val twsButtonToggleTitle: String
    val twsButtonToggleSub: String
    val crashDetectionToggleTitle: String
    val crashDetectionToggleSub: String
    val meshActivityLogTitle: String
    val endTouringBtn: String
    val inviteQrTitle: String
    val inviteQrDesc: (String) -> String
    val qrModeRoomBtn: String
    val qrModeWifiBridgeBtn: String
    val qrWifiBridgeHint: String
    val backPressExitHint: String
    val endConfirmTitle: String
    val endConfirmDesc: String
    val endConfirmYes: String
    val endConfirmKeepRiding: String
    // Guide Dialog
    val guideTitle: String
    val guideSubtitle: String
    val guideStep1Title: String
    val guideStep1Body: String
    val guideStep2Title: String
    val guideStep2Body: String
    val guideStep3Title: String
    val guideStep3Body: String
    val guideStep4Title: String
    val guideStep4Body: String
    val guideBatteryBtn: String
    val guideGotItBtn: String
    // Service & Audio Notifications
    val notifMicMuted: String
    val notifMicActive: String
    val notifSearchingPeers: String
    val notifPeersConnected: (Int) -> String
    val notifMuteAction: String
    val notifUnmuteAction: String
    val notifStopAction: String
    val ttsJoined: (String) -> String
    val ttsOutOfRange: (String) -> String
    val ttsRejoined: (String) -> String
    val ttsQuickAlertFrom: (String, String) -> String
    val ttsOutgoingConfirm: (String) -> String
    val ttsPinDropped: (String) -> String
    val noticeSentTitle: (String) -> String
    val noticePinAddedTitle: (String) -> String
    val noticePinReceivedTitle: (String, String) -> String
    val noticeGpsPendingSub: String
    // v2.0 Auth & Cloud Registration
    val authHeadline: String
    val authSubheadline: String
    val authGoogleSsoBtn: String
    val authPickGmailDeviceBtn: String
    val authPickedGmailInfo: (String) -> String
    val authNoGmailOnDevice: String
    val authGoogleDisabledNote: String
    val authOrEmailDivider: String
    val authSignInTab: String
    val authSignUpTab: String
    val authEmailLabel: String
    val authPasswordLabel: String
    val authSignInBtn: String
    val authSignUpBtn: String
    val authOtpTitle: String
    val authOtpDesc: String
    val authOtpCodeLabel: String
    val authOtpVerifyBtn: String
    val authOtpAlreadyConfirmedBtn: String
    val authOtpResendBtn: String
    val authEmailResentNote: String
    val authGuestModeBtn: String
    val authGuestModeHint: String
    val authInvalidCredentials: String
    val authAccountSignedOutBadge: String
    val regTitle: String
    val regSubtitle: String
    val regEmailLabel: String
    val regNameLabel: String
    val regBikeLabel: String
    val regBloodTypeLabel: String
    val regEmergencyContactLabel: String
    val regSaveAndEnterBtn: String
    val regCloudSyncedBadge: String
    val regGuestLocalBadge: String
    val editRegistrationBtn: String
    val signOutBtn: String
    // v2.0 Hybrid Map, Cockpit, Hazards, Status & SOS
    val tabIntercom: String
    val tabMapRadar: String
    val tabCockpit: String
    val tabConvoySetup: String
    val transportHybridLive: String
    val transportMeshOnly: String
    val mapHeadingUpBtn: String
    val mapNorthUpBtn: String
    val mapExpandBtn: String
    val mapCompactBtn: String
    val focusSelfChip: String
    val roadCaptainBadge: String
    val mapFollowBtn: String
    val mapFitAllBtn: String
    val mapCacheAreaBtn: String
    val mapCachingProgress: (Int, Int) -> String
    val mapWaitingGpsFix: String
    val mapNoSignalGridHint: String
    val hazardDropTitle: String
    val hazardPotholeLabel: String
    val hazardGravelLabel: String
    val hazardClosedLabel: String
    val regroupPointLabel: String
    val setRegroupHereBtn: String
    val riderStatusSectionTitle: String
    val statusFuelBtn: String
    val statusFuelSpoken: String
    val statusTrafficBtn: String
    val statusTrafficSpoken: String
    val statusCheckBtn: String
    val statusCheckSpoken: String
    val statusRegroupBtn: String
    val statusRegroupSpoken: String
    val manualSosBtn: String
    val sosCountdownTitle: String
    val sosCountdownDesc: (Int) -> String
    val sosCancelSafeBtn: String
    val sosSendNowBtn: String
    val sosActiveBannerTitle: (String) -> String
    val sosActiveBannerSub: (String, Int, String) -> String
    val sosDismissBtn: String
    val ttsHazardNearby: (String, String, Int) -> String
    val ttsCrashIncoming: (String) -> String
    val ttsStatusUpdate: (String, String) -> String
    val ttsPinFrom: (String, String) -> String
    // Google Maps Route Navigation
    val routeBtn: String
    val routeDialogTitle: String
    val routeDialogHint: String
    val routePasteBtn: String
    val routeStartBtn: String
    val routeClearBtn: String
    val routeResolving: String
    val routeParseError: String
    val routeOfflineFallbackTag: String
    val routeRemainingLabel: (String, String) -> String
    val routeArrivedText: String
    val routeByCaptainBadge: String
    val routeCaptainOnlyHint: String
    val ttsCaptainRouteSet: (String, String) -> String
    val ttsCaptainRouteCleared: (String) -> String
    // Place Search & Hybrid/Offline Mode
    val routeTabSearch: String
    val routeTabLink: String
    val routeSearchPlaceholder: String
    val routeSearching: String
    val routeSearchEmpty: String
    val modeSelectorTitle: String
    val modeOfflineBtn: String
    val modeHybridBtn: String
    val modeOfflineDesc: String
    val modeHybridDesc: String
    val voiceRelayToggleTitle: String
    val voiceRelayToggleSub: String
    val relayStbLabel: String
    val relayMqttLabel: String
    val relayOffLabel: String
}

private object IndonesianStrings : AppStrings {
    override val appTagline: String = "Interkom Touring Hybrid • Suara 100% Offline Mesh"
    override val guideBtn: String = "Panduan"
    override val themeSystem: String = "Ikut Sistem"
    override val themeLight: String = "Terang"
    override val themeDark: String = "Gelap"
    override val readyBannerTitle: String = "HP Siap Touring!"
    override val readyBannerSubtitle: String = "Radio Mesh, Peredam Angin, GPS & Kunci Anti-Mati Aktif"
    override val setupCardTitle: String = "Persiapan Otomatis Sebelum Jalan"
    override val setupPermTitle: String = "Izin Mic, Lokasi & Jaringan Terdekat"
    override val setupPermSub: String = "Wajib untuk ngobrol offline, peta konvoi & cari teman sekitar"
    override val setupPermBtn: String = "Izinkan"
    override val setupWifiTitle: String = "Wi-Fi Belum Menyala"
    override val setupWifiSub: String = "Nyalakan Wi-Fi (tanpa perlu konek router/internet)"
    override val setupWifiBtn: String = "Nyalakan"
    override val setupBtTitle: String = "Bluetooth Belum Menyala"
    override val setupBtSub: String = "Untuk TWS/Interkom & deteksi teman sekitar"
    override val setupBtBtn: String = "Nyalakan"
    override val setupLocTitle: String = "Layanan Lokasi Mati"
    override val setupLocSub: String = "Syarat Android untuk Wi-Fi Mesh & GPS Peta Konvoi"
    override val setupLocBtn: String = "Aktifkan"
    override val setupBatTitle: String = "Kunci Baterai Anti-Mati"
    override val setupBatSub: String = "1 klik agar interkom & SOS tetap jalan saat layar mati"
    override val setupBatBtn: String = "1-Klik Kunci"
    override val openSettingsBtn: String = "Buka Pengaturan"
    override val doneConfiguredBtn: String = "Sudah Diatur"
    override val identityLabel: String = "Profil Rider Terdaftar"
    override val editBtn: String = "Ubah"
    override val btConnectedHint: String = "Siap ngobrol 2-arah (TWS / Headset / Interkom)"
    override val btDisconnectedTitle: String = "Speaker & Mic HP"
    override val btDisconnectedHint: String = "Sambungkan TWS / Interkom ke HP agar jernih di helm"
    override val pairBtBtn: String = "Sambung BT"
    override val autoNoiseBadge: String = "Peredam Angin & Bising Otomatis Aktif"
    override val testMicStart: String = "Tes Mic & Peredam Bising"
    override val testMicStop: String = "Hentikan Tes Mic"
    override val testMicDetected: String = "Suara vokal jernih terdeteksi — siap bicara!"
    override val testMicFiltering: String = "Hening — deru angin & bising disaring otomatis"
    override val createConvoyTitle: String = "BUAT ROMBONGAN TOURING"
    override val createConvoySubtitle: String = "Buka Interkom Offline, Peta Live Konvoi, Pin Bahaya 85m & Crash SOS"
    override val chipBikes: String = "Mesh Multi-Rider"
    override val chipFullDuplex: String = "Open Mic 2-Arah"
    override val chipOffline: String = "Kebal Blankspot"
    override val rejoinLastLabel: String = "Lanjut Rombongan Terakhir"
    override val joinBtn: String = "GABUNG"
    override val nearbyConvoysTitle: String = "Rombongan Aktif di Sekitar"
    override val nearbyConvoysSub: String = "Otomatis muncul saat teman membuat rombongan"
    override val enterCodeBtn: String = "Kode"
    override val refreshBtn: String = "Segarkan"
    override val scanQrBtn: String = "Scan QR"
    override val scanQrTitle: String = "Scan QR Rombongan"
    override val scanQrHint: String = "Arahkan kamera ke QR KONVOX di HP teman untuk langsung bergabung."
    override val scanQrPermHint: String = "Izinkan akses kamera untuk memindai QR rombongan teman."
    override val scanQrGrantBtn: String = "Izinkan Kamera"
    override val scanningNearby: String = "Memindai sinyal rombongan teman di sekitar..."
    override val enablePermissionsToScan: String = "Selesaikan persiapan otomatis di atas untuk memindai teman"
    override val riderPrefix: String = "Rider"
    override val codePrefix: String = "Kode"
    override val editProfileDialogTitle: String = "Profil & Data Darurat Rider"
    override val nicknameFieldLabel: String = "Nama Panggilan (contoh: Budi)"
    override val bikeFieldLabel: String = "Motor (opsional, contoh: ADV 160)"
    override val saveBtn: String = "Simpan"
    override val cancelBtn: String = "Batal"
    override val createDialogTitle: String = "Buat Rombongan Baru"
    override val createDialogDesc: String = "Teman di sekitar otomatis melihat rombongan ini tanpa ketik kode, sekaligus membuka relay terenkripsi jarak jauh."
    override val convoyNameLabel: String = "Nama Rombongan"
    override val defaultConvoyName: String = "Touring Bareng"
    override val pinOptionalLabel: String = "PIN 4 Angka (Kosongkan agar langsung 1-klik masuk)"
    override val startMeshNowBtn: String = "Mulai KONVOX Sekarang"
    override val enterPinDialogTitle: (String) -> String = { name -> "Masukkan PIN '$name'" }
    override val pin4DigitsLabel: String = "PIN 4 Angka"
    override val wrongPinError: String = "PIN tidak sesuai dengan rombongan tersebut."
    override val manualJoinTitle: String = "Gabung Pakai Kode"
    override val manualJoinDesc: String = "Masukkan Kode 4 Karakter yang tampil di layar HP teman (berfungsi via Mesh maupun jarak jauh)."
    override val convoyCodeFieldLabel: String = "Kode Rombongan (contoh: K8P2)"
    override val joinMeshBtn: String = "Gabung Rombongan"
    override val noPinBadge: String = "Bebas PIN"
    override val pinBadge: (String) -> String = { pin -> "PIN $pin" }
    override val signalFromPrefix: (String) -> String = { sender -> "SINYAL DARI ${sender.uppercase()}" }
    override val closeBtn: String = "Tutup"
    override val micMutedTitle: String = "MIC DI-MUTE SEMENTARA"
    override val micSpeakingTitle: String = "SEDANG BICARA KE ROMBONGAN"
    override val micOpenTitle: String = "OPEN MIC 2-ARAH AKTIF"
    override val micMutedHint: String = "Ketuk area ini atau tombol TWS untuk kembali bicara"
    override val micOpenHint: String = "Peredam angin otomatis aktif • Ketuk untuk Mute sementara"
    override val convoyMembersTitle: (Int) -> String = { count -> "Rombongan Aktif ($count Rider)" }
    override val laggingCountBadge: (Int) -> String = { count -> "$count terputus" }
    override val youSuffix: String = "Kamu"
    override val gearActiveSuffix: (String) -> String = { gear -> "$gear Aktif" }
    override val waitingFriendsEmpty: (String) -> String = { name -> "Menunggu teman bergabung ke '$name'...\nBuka KONVOX di HP teman lalu ketuk Gabung." }
    override val direct1Hop: (String, String) -> String = { rtt, gear -> "Mesh Langsung (1 Hop$rtt) • $gear" }
    override val relayMultiHop: (Int, String, String) -> String = { hops, via, rtt -> "Estafet Mesh ($hops Hop$via$rtt)" }
    override val internetRelayOnly: String = "Relay 4G Terenkripsi • Suara Tunggu Merapat"
    override val outOfRangeWaiting: String = "Di Luar Jangkauan • Menunggu Merapat"
    override val lastSeenPinFrozen: String = "Pin Terakhir Dikunci"
    override val quickSignalsTitle: String = "Sinyal Suara Cepat ke Semua Helm (1 Sentuh)"
    override val alertWaitBtn: String = "Tungguin!"
    override val alertWaitSpoken: String = "minta ditungguin sebentar"
    override val alertHazardBtn: String = "Awas Bahaya!"
    override val alertHazardSpoken: String = "memberi peringatan bahaya di depan"
    override val alertFuelBtn: String = "Cari SPBU"
    override val alertFuelSpoken: String = "mengajak mampir SPBU terdekat"
    override val alertPullOverBtn: String = "Menepi Dulu"
    override val alertPullOverSpoken: String = "mengajak rombongan menepi sebentar"
    override val rideOptionsTitle: String = "Opsi Suara, TWS & Deteksi Jatuh"
    override val voiceAlertsToggleTitle: String = "Pengumuman Suara Status & Bahaya"
    override val voiceAlertsToggleSub: String = "Notif suara helm saat rider terpisah, merapat, atau dekat pin bahaya"
    override val twsButtonToggleTitle: String = "Tombol Play/Pause TWS untuk Mute"
    override val twsButtonToggleSub: String = "Tekan sekali tombol TWS/Interkom saat mau batuk atau bayar tol"
    override val crashDetectionToggleTitle: String = "Auto Crash & Fall SOS Detector"
    override val crashDetectionToggleSub: String = "Pantau benturan keras saat melaju > 22 km/j dan kirim SOS otomatis"
    override val meshActivityLogTitle: String = "Log Aktivitas KONVOX"
    override val endTouringBtn: String = "AKHIRI SESI TOURING"
    override val inviteQrTitle: String = "Undang Teman ke Rombongan"
    override val inviteQrDesc: (String) -> String = { name -> "Teman cukup buka KONVOX lalu Scan QR ini, klik '$name', atau masukkan kode:" }
    override val qrModeRoomBtn: String = "QR Rombongan"
    override val qrModeWifiBridgeBtn: String = "Wi-Fi 5GHz iPhone"
    override val qrWifiBridgeHint: String = "Opsional: Scan pakai kamera iPhone agar suara iPhone ↔ Android langsung lewat Wi-Fi 5 GHz tanpa Bluetooth."
    override val backPressExitHint: String = "Tekan kembali sekali lagi untuk keluar aplikasi"
    override val endConfirmTitle: String = "Akhiri Sesi Touring?"
    override val endConfirmDesc: String = "Koneksi offline mesh & radar pelacakan akan diputus. (Jika hanya ingin mematikan layar, cukup tekan tombol Power)."
    override val endConfirmYes: String = "Ya, Selesai"
    override val endConfirmKeepRiding: String = "Lanjut Riding"
    override val guideTitle: String = "Panduan Cepat KONVOX"
    override val guideSubtitle: String = "Suara 100% Offline Mesh • Peta & SOS Hybrid Lintas OS"
    override val guideStep1Title: String = "Sambung Headset ke HP Masing-Masing"
    override val guideStep1Body: String = "Bebas campur perangkat! TWS, AirPods, headset kabel, atau interkom Bluetooth cukup konek ke HP pemiliknya sendiri."
    override val guideStep2Title: String = "Smart Wi-Fi 5 GHz ↔ 2.4 GHz + BLE Bridge"
    override val guideStep2Body: String = "Android ↔ Android prioritas Wi-Fi Direct 5 GHz (jernih tanpa tabrakan Bluetooth) dengan Smart Auto-Failover ke 2.4 GHz saat rombongan terpisah lebih jauh. iPhone ↔ Android lewat BLE 5.0 L2CAP atau QR Wi-Fi iPhone."
    override val guideStep3Title: String = "Gabung Cepat & Auto-Recovery Road Captain"
    override val guideStep3Body: String = "Urutan barisan bebas bertukar; gabung via Scan QR, Segarkan daftar sekitar, atau Kode Room. Jika Road Captain terputus, anggota lain tetap terhubung dan otomatis menyatu kembali saat Road Captain bergabung lagi."
    override val guideStep4Title: String = "Posisi HP, Rute Maps & Navigasi"
    override val guideStep4Body: String = "Pasang HP di stang atau saku jaket depan untuk sinyal optimal. Salin/Bagikan link Google Maps ke tombol Rute Maps untuk navigasi belokan langsung di KONVOX. Tekan back untuk mundur menu tanpa keluar aplikasi."
    override val guideBatteryBtn: String = "Buka Pengaturan Baterai Aplikasi Ini"
    override val guideGotItBtn: String = "Siap, Mengerti!"
    override val notifMicMuted: String = "Mic Di-Mute"
    override val notifMicActive: String = "Open Mic 2-Arah Aktif"
    override val notifSearchingPeers: String = "Mencari teman di sekitar..."
    override val notifPeersConnected: (Int) -> String = { n -> "$n teman tersambung" }
    override val notifMuteAction: String = "Mute Mic"
    override val notifUnmuteAction: String = "Nyalakan Mic"
    override val notifStopAction: String = "Selesai"
    override val ttsJoined: (String) -> String = { name -> "$name baru saja bergabung ke rombongan" }
    override val ttsOutOfRange: (String) -> String = { name -> "Sinyal $name di luar jangkauan" }
    override val ttsRejoined: (String) -> String = { name -> "$name kembali tersambung" }
    override val ttsQuickAlertFrom: (String, String) -> String = { sender, msg -> "Perhatian dari $sender, $msg" }
    override val ttsOutgoingConfirm: (String) -> String = { msg -> "Siap, mengirim info $msg" }
    override val ttsPinDropped: (String) -> String = { cat -> "Pin $cat ditandai di peta" }
    override val noticeSentTitle: (String) -> String = { title -> "Terkirim ke Rombongan: $title" }
    override val noticePinAddedTitle: (String) -> String = { cat -> "Pin Ditambahkan: $cat" }
    override val noticePinReceivedTitle: (String, String) -> String = { sender, cat -> "Pin dari $sender: $cat" }
    override val noticeGpsPendingSub: String = "Menunggu kunci GPS — pastikan di luar ruangan / lokasi aktif."
    override val authHeadline: String = "Masuk & Registrasi Rider"
    override val authSubheadline: String = "Simpan profil motor & kontak darurat SOS sekali saja. Tetap aktif di area blankspot tanpa internet."
    override val authGoogleSsoBtn: String = "Lanjutkan dengan Google"
    override val authPickGmailDeviceBtn: String = "Pilih Akun Gmail di HP"
    override val authPickedGmailInfo: (String) -> String = { email -> "Gmail dipilih: $email — masukkan kata sandi untuk Masuk / Daftar." }
    override val authNoGmailOnDevice: String = "Tidak ada akun Gmail tersambung di HP ini. Ketik email Anda secara manual."
    override val authGoogleDisabledNote: String = "Login Google 1-klik (OAuth) belum diaktifkan pada server autentikasi. Silakan daftar / masuk langsung pakai Gmail & sandi di bawah (langsung aktif)."
    override val authOrEmailDivider: String = "ATAU PAKAI EMAIL GMAIL"
    override val authSignInTab: String = "Masuk"
    override val authSignUpTab: String = "Daftar Baru"
    override val authEmailLabel: String = "Alamat Email Gmail"
    override val authPasswordLabel: String = "Kata Sandi (min. 6 karakter)"
    override val authSignInBtn: String = "Masuk Akun"
    override val authSignUpBtn: String = "Daftar Akun"
    override val authOtpTitle: String = "Verifikasi Akun Email"
    override val authOtpDesc: String = "Cek inbox/spam Gmail Anda — masukkan kode OTP 6 digit atau klik tautan konfirmasi yang dikirim, lalu ketuk tombol di bawah."
    override val authOtpCodeLabel: String = "Kode OTP 6 Digit"
    override val authOtpVerifyBtn: String = "Verifikasi OTP"
    override val authOtpAlreadyConfirmedBtn: String = "Sudah Klik Verifikasi? Masuk Sekarang"
    override val authOtpResendBtn: String = "Kirim Ulang Email Verifikasi"
    override val authEmailResentNote: String = "Email verifikasi baru sudah dikirim ke Gmail Anda."
    override val authGuestModeBtn: String = "Masuk Cepat Offline (Tanpa Sinyal)"
    override val authGuestModeHint: String = "Khusus saat sudah di lokasi blankspot. Data hanya disimpan di HP."
    override val authInvalidCredentials: String = "Email atau kata sandi belum cocok."
    override val authAccountSignedOutBadge: String = "Mode Lokal"
    override val regTitle: String = "Lengkapi Data Rider"
    override val regSubtitle: String = "Data tersinkron aman ke akun Gmail kamu (otomatis pulih saat ganti HP atau install ulang)."
    override val regEmailLabel: String = "Email Terverifikasi"
    override val regNameLabel: String = "Nama Panggilan Rider"
    override val regBikeLabel: String = "Jenis / Tipe Motor"
    override val regBloodTypeLabel: String = "Golongan Darah (opsional untuk SOS)"
    override val regEmergencyContactLabel: String = "No. Kontak Darurat Keluarga (opsional)"
    override val regSaveAndEnterBtn: String = "Simpan & Masuk Lobi KONVOX"
    override val regCloudSyncedBadge: String = "Tersinkron Cloud"
    override val regGuestLocalBadge: String = "Lokal Tanpa Login"
    override val editRegistrationBtn: String = "Data Registrasi & SOS"
    override val signOutBtn: String = "Keluar Akun"
    override val tabIntercom: String = "INTERKOM"
    override val tabMapRadar: String = "PETA KONVOI"
    override val tabCockpit: String = "KOKPIT & PETA"
    override val tabConvoySetup: String = "TIM & OPSI"
    override val transportHybridLive: String = "MESH + RELAY 4G"
    override val transportMeshOnly: String = "100% OFFLINE MESH"
    override val mapHeadingUpBtn: String = "Arah Motor"
    override val mapNorthUpBtn: String = "Utara"
    override val mapExpandBtn: String = "Perluas"
    override val mapCompactBtn: String = "Ringkas"
    override val focusSelfChip: String = "Saya"
    override val roadCaptainBadge: String = "Road Captain"
    override val mapFollowBtn: String = "Ikuti"
    override val mapFitAllBtn: String = "Semua"
    override val mapCacheAreaBtn: String = "Cache Area"
    override val mapCachingProgress: (Int, Int) -> String = { done, total -> "Simpan Peta $done/$total" }
    override val mapWaitingGpsFix: String = "Mencari kunci satelit GPS HP..."
    override val mapNoSignalGridHint: String = "Mode Grid Taktis aktif di blankspot tanpa cache peta"
    override val hazardDropTitle: String = "Pin Bahaya & Titik Kumpul (GPS)"
    override val hazardPotholeLabel: String = "Lubang / Jalan Rusak"
    override val hazardGravelLabel: String = "Pasir / Oli / Licin"
    override val hazardClosedLabel: String = "Jalan Tertutup"
    override val regroupPointLabel: String = "Titik Kumpul Rombongan"
    override val setRegroupHereBtn: String = "Set Titik Kumpul"
    override val riderStatusSectionTitle: String = "Status Cepat Rider"
    override val statusFuelBtn: String = "Isi Bensin"
    override val statusFuelSpoken: String = "mampir isi bensin dulu"
    override val statusTrafficBtn: String = "Tertahan Macet"
    override val statusTrafficSpoken: String = "tertahan lampu merah atau macet"
    override val statusCheckBtn: String = "Cek Motor/Ban"
    override val statusCheckSpoken: String = "berhenti sebentar cek ban atau motor"
    override val statusRegroupBtn: String = "Ke Titik Kumpul"
    override val statusRegroupSpoken: String = "lanjut menuju titik kumpul"
    override val manualSosBtn: String = "SOS DARURAT"
    override val sosCountdownTitle: String = "TERDETEKSI BENTURAN KERAS!"
    override val sosCountdownDesc: (Int) -> String = { sec -> "Mengirim sinyal SOS darurat & koordinat ke semua teman dalam $sec detik..." }
    override val sosCancelSafeBtn: String = "SAYA AMAN — BATALKAN SOS"
    override val sosSendNowBtn: String = "Kirim SOS Sekarang"
    override val sosActiveBannerTitle: (String) -> String = { sender -> "DARURAT SOS DARI ${sender.uppercase()}" }
    override val sosActiveBannerSub: (String, Int, String) -> String = { dist, speed, med -> "$dist • Kec. awal $speed km/j$med" }
    override val sosDismissBtn: String = "Tandai Ditangani"
    override val ttsHazardNearby: (String, String, Int) -> String = { sender, cat, meters -> "Hati-hati, ada info $cat dari $sender, sekitar $meters meter di depan" }
    override val ttsCrashIncoming: (String) -> String = { sender -> "Darurat! Sinyal S O S dari $sender. Segera periksa peta konvoi" }
    override val ttsStatusUpdate: (String, String) -> String = { sender, status -> "Info dari $sender, $status" }
    override val ttsPinFrom: (String, String) -> String = { sender, label -> "$sender menandai $label di peta" }
    override val routeBtn: String = "Rute Maps"
    override val routeDialogTitle: String = "Atur Tujuan Konvoi"
    override val routeDialogHint: String = "Cari tempat langsung di peta atau tempel link Bagikan Rute dari Google Maps untuk navigasi di KONVOX."
    override val routePasteBtn: String = "Tempel Clipboard"
    override val routeStartBtn: String = "Mulai Navigasi"
    override val routeClearBtn: String = "Hapus Rute"
    override val routeResolving: String = "Mengambil jalur rute..."
    override val routeParseError: String = "Link/lokasi tidak terbaca. Pastikan berisi URL Google Maps atau koordinat valid."
    override val routeOfflineFallbackTag: String = "GARIS OFFLINE"
    override val routeRemainingLabel: (String, String) -> String = { dist, eta -> "Sisa $dist • ETA $eta" }
    override val routeArrivedText: String = "Tiba di tujuan!"
    override val routeByCaptainBadge: String = "Rute Road Captain"
    override val routeCaptainOnlyHint: String = "Hanya Road Captain yang dapat mengatur rute rombongan"
    override val ttsCaptainRouteSet: (String, String) -> String = { captain, dest -> "$captain menentukan rute konvoi menuju $dest" }
    override val ttsCaptainRouteCleared: (String) -> String = { captain -> "$captain menghapus rute konvoi" }
    override val routeTabSearch: String = "Cari Tempat"
    override val routeTabLink: String = "Link Maps"
    override val routeSearchPlaceholder: String = "Cari cafe, SPBU, kota, wisata..."
    override val routeSearching: String = "Mencari lokasi..."
    override val routeSearchEmpty: String = "Tidak ada hasil ditemukan. Coba kata kunci lain."
    override val modeSelectorTitle: String = "Mode Koneksi"
    override val modeOfflineBtn: String = "Full Offline"
    override val modeHybridBtn: String = "Hybrid Data"
    override val modeOfflineDesc: String = "100% Mesh lokal (Wi-Fi Direct / BLE) • 0 kuota internet"
    override val modeHybridDesc: String = "Mesh lokal utama + Relay E2E STB / cadangan MQTT via paket data"
    override val voiceRelayToggleTitle: String = "Suara via 4G (Uji Coba)"
    override val voiceRelayToggleSub: String = "Kirim suara bundel lewat relay data meski teman masih dekat"
    override val relayStbLabel: String = "RLY:STB"
    override val relayMqttLabel: String = "RLY:MQTT"
    override val relayOffLabel: String = "RLY:OFF"
}

private object EnglishStrings : AppStrings {
    override val appTagline: String = "Hybrid Touring Intercom • 100% Offline Voice Mesh"
    override val guideBtn: String = "Guide"
    override val themeSystem: String = "System"
    override val themeLight: String = "Light"
    override val themeDark: String = "Dark"
    override val readyBannerTitle: String = "Phone Ready to Ride!"
    override val readyBannerSubtitle: String = "Mesh Radio, Wind Filter, GPS Radar & Anti-Kill Lock Active"
    override val setupCardTitle: String = "Quick Auto-Setup Before Riding"
    override val setupPermTitle: String = "Mic, GPS & Nearby Mesh Permissions"
    override val setupPermSub: String = "Required for offline voice, convoy map & nearby rider link"
    override val setupPermBtn: String = "Allow"
    override val setupWifiTitle: String = "Wi-Fi is Turned Off"
    override val setupWifiSub: String = "Turn on Wi-Fi (no router or internet needed)"
    override val setupWifiBtn: String = "Turn On"
    override val setupBtTitle: String = "Bluetooth is Turned Off"
    override val setupBtSub: String = "Needed for TWS/Headset & nearby rider discovery"
    override val setupBtBtn: String = "Turn On"
    override val setupLocTitle: String = "Location Service is Off"
    override val setupLocSub: String = "Required by Android for Wi-Fi Mesh & Convoy GPS Radar"
    override val setupLocBtn: String = "Enable"
    override val setupBatTitle: String = "Background Anti-Kill Lock"
    override val setupBatSub: String = "1 tap to keep intercom & crash SOS active while locked"
    override val setupBatBtn: String = "1-Tap Lock"
    override val openSettingsBtn: String = "Open Settings"
    override val doneConfiguredBtn: String = "Ready"
    override val identityLabel: String = "Registered Rider Profile"
    override val editBtn: String = "Edit"
    override val btConnectedHint: String = "Ready for 2-way voice (TWS / Headset / Intercom)"
    override val btDisconnectedTitle: String = "Phone Speaker & Mic"
    override val btDisconnectedHint: String = "Connect your TWS or Helmet Headset via Bluetooth"
    override val pairBtBtn: String = "Pair BT"
    override val autoNoiseBadge: String = "Auto Wind & Engine Noise Reduction Active"
    override val testMicStart: String = "Test Mic & Noise Reduction"
    override val testMicStop: String = "Stop Mic Test"
    override val testMicDetected: String = "Clear voice detected — ready to talk!"
    override val testMicFiltering: String = "Silent — wind & background rumble filtered out"
    override val createConvoyTitle: String = "START TOURING CONVOY"
    override val createConvoySubtitle: String = "Launch Voice Mesh, Live GPS Map & Radar, 85m Hazard Pins & Crash SOS"
    override val chipBikes: String = "Multi-Rider Mesh"
    override val chipFullDuplex: String = "2-Way Open Mic"
    override val chipOffline: String = "Dead-Zone Proof"
    override val rejoinLastLabel: String = "Rejoin Last Convoy"
    override val joinBtn: String = "JOIN"
    override val nearbyConvoysTitle: String = "Nearby Active Convoys"
    override val nearbyConvoysSub: String = "Appears automatically when a friend starts a convoy"
    override val enterCodeBtn: String = "Code"
    override val refreshBtn: String = "Refresh"
    override val scanQrBtn: String = "Scan QR"
    override val scanQrTitle: String = "Scan Convoy QR"
    override val scanQrHint: String = "Point your camera at your friend's KONVOX QR to join immediately."
    override val scanQrPermHint: String = "Allow camera permission to scan your friend's convoy QR code."
    override val scanQrGrantBtn: String = "Allow Camera"
    override val scanningNearby: String = "Scanning for nearby rider convoys..."
    override val enablePermissionsToScan: String = "Complete the quick setup above to auto-discover friends"
    override val riderPrefix: String = "Rider"
    override val codePrefix: String = "Code"
    override val editProfileDialogTitle: String = "Rider Name & Bike"
    override val nicknameFieldLabel: String = "Nickname (e.g. Alex)"
    override val bikeFieldLabel: String = "Bike (optional, e.g. CB500X)"
    override val saveBtn: String = "Save"
    override val cancelBtn: String = "Cancel"
    override val createDialogTitle: String = "Start New Convoy"
    override val createDialogDesc: String = "Nearby friends see this convoy automatically, while long-range GPS & SOS bridge over encrypted relay."
    override val convoyNameLabel: String = "Convoy Name"
    override val defaultConvoyName: String = "Sunday Ride"
    override val pinOptionalLabel: String = "4-Digit PIN (Leave empty for instant 1-tap join)"
    override val startMeshNowBtn: String = "Launch KONVOX Now"
    override val enterPinDialogTitle: (String) -> String = { name -> "Enter PIN for '$name'" }
    override val pin4DigitsLabel: String = "4-Digit PIN"
    override val wrongPinError: String = "Incorrect PIN for this convoy."
    override val manualJoinTitle: String = "Join by Convoy Code"
    override val manualJoinDesc: String = "Enter the 4-character Convoy Code (links via local Mesh or encrypted relay)."
    override val convoyCodeFieldLabel: String = "Convoy Code (e.g. K8P2)"
    override val joinMeshBtn: String = "Join Convoy"
    override val noPinBadge: String = "Open"
    override val pinBadge: (String) -> String = { pin -> "PIN $pin" }
    override val signalFromPrefix: (String) -> String = { sender -> "ALERT FROM ${sender.uppercase()}" }
    override val closeBtn: String = "Dismiss"
    override val micMutedTitle: String = "MIC TEMPORARILY MUTED"
    override val micSpeakingTitle: String = "TRANSMITTING TO CONVOY"
    override val micOpenTitle: String = "2-WAY OPEN MIC LIVE"
    override val micMutedHint: String = "Tap here or press your TWS button to unmute"
    override val micOpenHint: String = "Auto wind noise cancellation on • Tap to temporarily Mute"
    override val convoyMembersTitle: (Int) -> String = { count -> "Active Convoy ($count Riders)" }
    override val laggingCountBadge: (Int) -> String = { count -> "$count out of range" }
    override val youSuffix: String = "You"
    override val gearActiveSuffix: (String) -> String = { gear -> "$gear Active" }
    override val waitingFriendsEmpty: (String) -> String = { name -> "Waiting for riders to join '$name'...\nOpen KONVOX on friends' phones and tap Join." }
    override val direct1Hop: (String, String) -> String = { rtt, gear -> "Direct Mesh (1 Hop$rtt) • $gear" }
    override val relayMultiHop: (Int, String, String) -> String = { hops, via, rtt -> "Mesh Relay ($hops Hops$via$rtt)" }
    override val internetRelayOnly: String = "Encrypted 4G Relay • Audio on Standby"
    override val outOfRangeWaiting: String = "Out of Range • Waiting to Auto-Rejoin"
    override val lastSeenPinFrozen: String = "Last-Seen Pin Locked"
    override val quickSignalsTitle: String = "1-Tap Voice Alerts to All Helmets"
    override val alertWaitBtn: String = "Wait Up!"
    override val alertWaitSpoken: String = "asks the convoy to wait up"
    override val alertHazardBtn: String = "Hazard Ahead!"
    override val alertHazardSpoken: String = "warns of a road hazard ahead"
    override val alertFuelBtn: String = "Fuel Stop"
    override val alertFuelSpoken: String = "needs a gas station stop soon"
    override val alertPullOverBtn: String = "Pull Over"
    override val alertPullOverSpoken: String = "asks the group to pull over safely"
    override val rideOptionsTitle: String = "Voice, Headset & Crash SOS Controls"
    override val voiceAlertsToggleTitle: String = "Voice Alerts on Status & Hazards"
    override val voiceAlertsToggleSub: String = "Announce in helmet for disconnect/rejoin or 85m road hazard pins"
    override val twsButtonToggleTitle: String = "TWS Play/Pause Button Mute Toggle"
    override val twsButtonToggleSub: String = "Single-press your headset button to quickly mute/unmute"
    override val crashDetectionToggleTitle: String = "Auto Crash & Fall SOS Detector"
    override val crashDetectionToggleSub: String = "Monitor severe motorcycle impacts above 22 km/h for 15s SOS alert"
    override val meshActivityLogTitle: String = "KONVOX Activity Log"
    override val endTouringBtn: String = "END TOURING SESSION"
    override val inviteQrTitle: String = "Invite Riders to Convoy"
    override val inviteQrDesc: (String) -> String = { name -> "Friends can scan this QR inside KONVOX, tap '$name' at Home, or enter code:" }
    override val qrModeRoomBtn: String = "Convoy QR"
    override val qrModeWifiBridgeBtn: String = "iPhone 5GHz Wi-Fi"
    override val qrWifiBridgeHint: String = "Optional: Scan with iPhone Camera to link iPhone ↔ Android directly over 5 GHz Wi-Fi without Bluetooth."
    override val backPressExitHint: String = "Press back once more to exit KONVOX"
    override val endConfirmTitle: String = "End Touring Session?"
    override val endConfirmDesc: String = "Offline mesh voice and live radar tracking will stop. (To turn off screen while riding, press Power—intercom stays live)."
    override val endConfirmYes: String = "End Session"
    override val endConfirmKeepRiding: String = "Keep Riding"
    override val guideTitle: String = "KONVOX Quick Guide"
    override val guideSubtitle: String = "100% Offline Voice Mesh • Hybrid Map & Crash SOS"
    override val guideStep1Title: String = "Connect Any Headset to Your Own Phone"
    override val guideStep1Body: String = "Mix gear freely! TWS earbuds, wired headsets, or Bluetooth helmet intercoms just pair to each rider's own phone."
    override val guideStep2Title: String = "Smart 5 GHz ↔ 2.4 GHz Mesh + BLE Bridge"
    override val guideStep2Body: String = "Android ↔ Android prioritizes 5 GHz Wi-Fi Direct UDP (zero TWS clash) with Smart Anti-Ping-Pong Auto-Failover to 2.4 GHz for longer distance when needed. iPhone ↔ Android links via BLE 5.0 L2CAP or the iPhone Wi-Fi QR."
    override val guideStep3Title: String = "Instant QR Join & Auto Road Captain Failover"
    override val guideStep3Body: String = "Overtake freely anytime; join via QR Scan, Refresh radar, or Room Code. If the Road Captain drops, teammates stay connected and auto-merge when the Road Captain rejoins."
    override val guideStep4Title: String = "Phone Placement & Google Maps Route"
    override val guideStep4Body: String = "Mount your phone on the handlebar or front jacket pocket for top range and GPS lock. Paste or Share any Google Maps route link into KONVOX Route for turn-by-turn navigation alongside your convoy radar."
    override val guideBatteryBtn: String = "Open App Battery Settings"
    override val guideGotItBtn: String = "Got It, Let's Ride!"
    override val notifMicMuted: String = "Mic Muted"
    override val notifMicActive: String = "2-Way Open Mic Live"
    override val notifSearchingPeers: String = "Scanning for nearby riders..."
    override val notifPeersConnected: (Int) -> String = { n -> "$n riders connected" }
    override val notifMuteAction: String = "Mute Mic"
    override val notifUnmuteAction: String = "Unmute Mic"
    override val notifStopAction: String = "End Ride"
    override val ttsJoined: (String) -> String = { name -> "$name just joined the convoy" }
    override val ttsOutOfRange: (String) -> String = { name -> "$name moved out of range" }
    override val ttsRejoined: (String) -> String = { name -> "$name is back online" }
    override val ttsQuickAlertFrom: (String, String) -> String = { sender, msg -> "Heads up from $sender, $msg" }
    override val ttsOutgoingConfirm: (String) -> String = { msg -> "Got it, sending $msg" }
    override val ttsPinDropped: (String) -> String = { cat -> "Pinned $cat on the map" }
    override val noticeSentTitle: (String) -> String = { title -> "Broadcast to Convoy: $title" }
    override val noticePinAddedTitle: (String) -> String = { cat -> "Pin Dropped: $cat" }
    override val noticePinReceivedTitle: (String, String) -> String = { sender, cat -> "Pin from $sender: $cat" }
    override val noticeGpsPendingSub: String = "Acquiring GPS lock — keep Location ON outdoors."
    override val authHeadline: String = "Rider Sign In & Registration"
    override val authSubheadline: String = "Save your bike profile & SOS emergency contact once. Works seamlessly in zero-signal blankspots."
    override val authGoogleSsoBtn: String = "Continue with Google"
    override val authPickGmailDeviceBtn: String = "Choose Phone Gmail Account"
    override val authPickedGmailInfo: (String) -> String = { email -> "Gmail selected: $email — enter password to Sign In or Register." }
    override val authNoGmailOnDevice: String = "No Gmail account found on this device. Please type your email manually."
    override val authGoogleDisabledNote: String = "1-tap Google OAuth Sign-In is not enabled on the auth server yet. Please sign up / sign in below (activates immediately)."
    override val authOrEmailDivider: String = "OR USE GMAIL ACCOUNT"
    override val authSignInTab: String = "Sign In"
    override val authSignUpTab: String = "Create Account"
    override val authEmailLabel: String = "Gmail / Email Address"
    override val authPasswordLabel: String = "Password (min. 6 characters)"
    override val authSignInBtn: String = "Sign In"
    override val authSignUpBtn: String = "Register Account"
    override val authOtpTitle: String = "Verify Your Email"
    override val authOtpDesc: String = "Check your Gmail inbox or spam — enter the 6-digit code or open the verification link, then confirm below."
    override val authOtpCodeLabel: String = "6-Digit OTP Code"
    override val authOtpVerifyBtn: String = "Verify OTP"
    override val authOtpAlreadyConfirmedBtn: String = "Already Verified? Sign In Now"
    override val authOtpResendBtn: String = "Resend Verification Email"
    override val authEmailResentNote: String = "A fresh verification email was sent to your inbox."
    override val authGuestModeBtn: String = "Quick Offline Guest Mode (No Signal)"
    override val authGuestModeHint: String = "Emergency bypass for blankspot meetups. Profile stays on device."
    override val authInvalidCredentials: String = "Invalid email or password."
    override val authAccountSignedOutBadge: String = "Local Only"
    override val regTitle: String = "Rider Registration Form"
    override val regSubtitle: String = "Synced to your Gmail account so reinstalling or switching phones restores your setup automatically."
    override val regEmailLabel: String = "Verified Email"
    override val regNameLabel: String = "Rider Nickname"
    override val regBikeLabel: String = "Motorcycle / Bike Model"
    override val regBloodTypeLabel: String = "Blood Type (optional for Crash SOS)"
    override val regEmergencyContactLabel: String = "Emergency Family Contact Phone (optional)"
    override val regSaveAndEnterBtn: String = "Save & Enter KONVOX Lobby"
    override val regCloudSyncedBadge: String = "Cloud Synced"
    override val regGuestLocalBadge: String = "Offline Guest"
    override val editRegistrationBtn: String = "Registration & SOS Info"
    override val signOutBtn: String = "Sign Out"
    override val tabIntercom: String = "INTERCOM"
    override val tabMapRadar: String = "CONVOY MAP"
    override val tabCockpit: String = "COCKPIT & MAP"
    override val tabConvoySetup: String = "CONVOY & SETUP"
    override val transportHybridLive: String = "MESH + 4G RELAY"
    override val transportMeshOnly: String = "100% OFFLINE MESH"
    override val mapHeadingUpBtn: String = "Heading"
    override val mapNorthUpBtn: String = "North"
    override val mapExpandBtn: String = "Expand"
    override val mapCompactBtn: String = "Compact"
    override val focusSelfChip: String = "Me"
    override val roadCaptainBadge: String = "Road Captain"
    override val mapFollowBtn: String = "Follow"
    override val mapFitAllBtn: String = "Fit All"
    override val mapCacheAreaBtn: String = "Cache Area"
    override val mapCachingProgress: (Int, Int) -> String = { done, total -> "Caching $done/$total" }
    override val mapWaitingGpsFix: String = "Acquiring satellite GPS fix..."
    override val mapNoSignalGridHint: String = "Tactical Radar Grid active offline without cached tiles"
    override val hazardDropTitle: String = "GPS Road Hazard & Regroup Pins"
    override val hazardPotholeLabel: String = "Pothole / Rough Road"
    override val hazardGravelLabel: String = "Sand / Oil / Slippery"
    override val hazardClosedLabel: String = "Road Closed"
    override val regroupPointLabel: String = "Convoy Regroup Point"
    override val setRegroupHereBtn: String = "Set Regroup Pin"
    override val riderStatusSectionTitle: String = "1-Tap Rider Status"
    override val statusFuelBtn: String = "Fuel Stop"
    override val statusFuelSpoken: String = "stopping for fuel"
    override val statusTrafficBtn: String = "Traffic Hold"
    override val statusTrafficSpoken: String = "stuck in traffic or red light"
    override val statusCheckBtn: String = "Bike Check"
    override val statusCheckSpoken: String = "pulling over for a quick bike check"
    override val statusRegroupBtn: String = "Heading to Pin"
    override val statusRegroupSpoken: String = "riding ahead to the regroup point"
    override val manualSosBtn: String = "MANUAL SOS"
    override val sosCountdownTitle: String = "SEVERE IMPACT DETECTED!"
    override val sosCountdownDesc: (Int) -> String = { sec -> "Broadcasting emergency SOS & GPS coordinates to all riders in $sec seconds..." }
    override val sosCancelSafeBtn: String = "I AM SAFE — CANCEL SOS"
    override val sosSendNowBtn: String = "Send SOS Now"
    override val sosActiveBannerTitle: (String) -> String = { sender -> "EMERGENCY SOS FROM ${sender.uppercase()}" }
    override val sosActiveBannerSub: (String, Int, String) -> String = { dist, speed, med -> "$dist • Pre-impact $speed km/h$med" }
    override val sosDismissBtn: String = "Acknowledge"
    override val ttsHazardNearby: (String, String, Int) -> String = { sender, cat, meters -> "Heads up, $cat spotted by $sender, about $meters meters ahead" }
    override val ttsCrashIncoming: (String) -> String = { sender -> "Emergency S O S alert from $sender! Check your convoy map right away" }
    override val ttsStatusUpdate: (String, String) -> String = { sender, status -> "Update from $sender, $status" }
    override val ttsPinFrom: (String, String) -> String = { sender, label -> "$sender pinned $label on the map" }
    override val routeBtn: String = "Route"
    override val routeDialogTitle: String = "Set Convoy Destination"
    override val routeDialogHint: String = "Search a place directly or paste a Google Maps Share Route link to navigate inside KONVOX."
    override val routePasteBtn: String = "Paste Clipboard"
    override val routeStartBtn: String = "Start Navigation"
    override val routeClearBtn: String = "Clear Route"
    override val routeResolving: String = "Resolving road route..."
    override val routeParseError: String = "Could not parse link/location. Paste a Google Maps URL or coordinates."
    override val routeOfflineFallbackTag: String = "OFFLINE LINE"
    override val routeRemainingLabel: (String, String) -> String = { dist, eta -> "$dist left • ETA $eta" }
    override val routeArrivedText: String = "Arrived at destination!"
    override val routeByCaptainBadge: String = "Road Captain Route"
    override val routeCaptainOnlyHint: String = "Only the Road Captain can set the convoy route"
    override val ttsCaptainRouteSet: (String, String) -> String = { captain, dest -> "$captain set the convoy route to $dest" }
    override val ttsCaptainRouteCleared: (String) -> String = { captain -> "$captain cleared the convoy route" }
    override val routeTabSearch: String = "Search Place"
    override val routeTabLink: String = "Maps Link"
    override val routeSearchPlaceholder: String = "Search cafe, gas station, city..."
    override val routeSearching: String = "Searching places..."
    override val routeSearchEmpty: String = "No matching places found. Try another query."
    override val modeSelectorTitle: String = "Connection Mode"
    override val modeOfflineBtn: String = "Full Offline"
    override val modeHybridBtn: String = "Hybrid Data"
    override val modeOfflineDesc: String = "100% local Mesh (Wi-Fi Direct / BLE) • Zero mobile data"
    override val modeHybridDesc: String = "Local Mesh primary + E2E STB Relay / MQTT fallback over data"
    override val voiceRelayToggleTitle: String = "Voice via 4G (Test)"
    override val voiceRelayToggleSub: String = "Stream bundled voice over data relay even when peers are nearby"
    override val relayStbLabel: String = "RLY:STB"
    override val relayMqttLabel: String = "RLY:MQTT"
    override val relayOffLabel: String = "RLY:OFF"
}

object StringsCatalog {
    val indonesian: AppStrings = IndonesianStrings
    val english: AppStrings = EnglishStrings

    fun forLanguage(language: AppLanguage): AppStrings = when (language) {
        AppLanguage.INDONESIAN -> indonesian
        AppLanguage.ENGLISH -> english
    }
}
