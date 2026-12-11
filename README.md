<p align="center">
  <img src="docs/konvox-logo.png" width="360" alt="konVOx Touring Mesh Logo" />
</p>

# KONVOX — Hybrid Touring Voice Mesh, Live Convoy Radar & Crash SOS (Android + iOS)

**KONVOX** (ditulis **`konVOx` / `konVOy`** dengan logo ambigram **`y/x`**) adalah aplikasi pendamping touring lintas **Android & iPhone** dengan arsitektur **Hybrid Zero-Hosting (`Rp 0`)**:

1. **Komunikasi Suara Open-Mic 2-Arah (`100% Offline Mesh`):** Bebas campur **TWS, AirPods, headset kabel, maupun interkom Bluetooth** yang tersambung ke HP masing-masing. Tetap aktif menembus *blankspot* tanpa kuota internet melalui Google Nearby `P2P_CLUSTER` (Android), Apple `MultipeerConnectivity` (AWDL), dan jembatan lintas-OS **BLE 5.0 L2CAP Connection-Oriented Channel** (maks. 2 jembatan RSSI terdekat), dilengkapi 1 mode terpadu **Auto Wind & Engine Noise Reduction** (`295 Hz` HPF + `3.55 kHz` LPF + *Adaptive VAD/DTX* + **Opus 20ms**).
2. **Dual-Path Pelacakan Konvoi & Keselamatan Tanpa Batas Jarak:** Selain lewat Mesh lokal, posisi GPS (`0x07`), pin bahaya jalan & titik kumpul (`0x08`), status cepat rider (`0x0C`), dan sinyal **Auto Crash / Fall SOS (`0x09`)** dipancarkan paralel lewat **Encrypted Public MQTT over TLS (Port 8883)** menggunakan enkripsi *end-to-end* **AES-256-GCM** (kunci diturunkan dari kode rombongan + PIN). Teman yang tertinggal puluhan kilometer tetap terlacak *real-time* di peta selama ada sinyal seluler tanpa perlu menyewa VPS/hosting sendiri.
3. **Peta Taktis Silverstone + Auto-Cache Offline + Radar Kompas 360°:** Peta jalan bergaya *Silverstone Grey & Matte Black Macho* dengan *auto-cache* lokal serta tombol *1-Tap Cache Area* untuk area *blankspot*, *Automatic Last-Seen Drop Pin*, peringatan suara helm otomatis untuk pin bahaya dalam radius `85m` searah, serta *Zero-Emoji Custom Vector Iconography*.
4. **Akun & Form Registrasi Cloud Gratis (Supabase Auth + Postgres RLS):** Mendukung **Login Gmail / Google OAuth PKCE** + **OTP Email** serta sinkronisasi tabel `public.rider_profiles` (Nama, Motor, Golongan Darah & Kontak Darurat SOS) agar data otomatis pulih saat ganti HP atau *refresh* 7-harian `.ipa` di iPhone, lengkap dengan *Offline-First Session* & tombol darurat *Guest Mode* di *blankspot*.

---

## Arsitektur Lintas-OS & Jalur Hybrid

```text
  [SUARA OPEN-MIC 0x01 OPUS — 100% OFFLINE MESH]
   Android (Wi-Fi P2P_CLUSTER) ◄── BLE 5.0 L2CAP Bridge ──► iPhone (Multipeer AWDL)

  [DATA NON-SUARA 0x07..0x0C — DUAL PATH TANPA HOSTING]
   MeshRouter ──┬──► Jalur Dekat / Blankspot  : Offline Mesh Lokal
                └──► Jalur Jauh (> 500 m, 4G) : AES-256-GCM via Public TLS MQTT Brokers
```

---

## Build Lokal (Android APK)

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease --no-daemon
```

APK Release hasil kompilasi lokal tersimpan di `app/build/outputs/apk/release/app-release.apk`.

---

## Cara Mendapatkan & Instal Aplikasi iPhone (`.ipa`) Gratis Tanpa MacBook

Workflow GitHub Actions (`.github/workflows/build-all.yml`) otomatis mem-build dan mengunggah **`KONVOX-iOS-Unsigned-IPA`** setiap kali ada *push* ke branch `main`.

1. Buka tab **Actions** di repository GitHub ini → pilih run terbaru yang hijau → download artifact **`KONVOX-iOS-Unsigned-IPA`** (berisi `KONVOX-iOS-Unsigned.ipa`).
2. Di komputer Windows/Mac, pasang **Sideloadly** (gratis) dan pastikan iTunes + iCloud versi web Apple terinstal.
3. Hubungkan iPhone teman via kabel USB, seret `KONVOX-iOS-Unsigned.ipa` ke Sideloadly, masukkan Apple ID teman untuk *signing* lokal, lalu klik **Start** *(berlaku 7 hari per refresh dengan Apple ID gratis; setelah re-install data registrasi otomatis kembali saat login ke akun KONVOX)*.
