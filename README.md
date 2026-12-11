# RiderMesh — Offline Cross-Platform Touring Mesh Intercom (Android + iOS)

Aplikasi interkom touring **100% Fully Offline Mesh** untuk rombongan motor agar seluruh rider dapat mengobrol **Open-Mic 2-Arah (Full-Duplex)** melewati *blankspot* tanpa internet/kuota, bebas menggabungkan **Android & iPhone** dalam satu grup, serta bebas memakai **TWS, AirPods, headset kabel, maupun interkom Bluetooth** yang terhubung ke HP masing-masing.

---

## Arsitektur Lintas-OS: Dual Wi-Fi Mesh + Smart BLE L2CAP Bridge

```text
  [KUBU ANDROID: Wi-Fi P2P_CLUSTER]          [KUBU IPHONE: Apple Multipeer / AWDL]
   Android-1  ◄══════►  Android-2              iPhone-1  ◄══════►  iPhone-2
                            ▲                      ▲
                            ╚══[Jembatan Otomatis]═╝
                               BLE 5.0 L2CAP CoC
                     (Maks. 2 jembatan RSSI terdekat)
```

1. **Sesama Android (`Android ↔ Android`):** Menggunakan Google Nearby `P2P_CLUSTER` (Wi-Fi Direct / 5 GHz) dengan jangkauan jauh & bebas interferensi TWS.
2. **Sesama iPhone (`iPhone ↔ iPhone`):** Menggunakan Apple `MultipeerConnectivity` (AWDL 5 GHz) — tanpa hotspot, tetap jalan di *background* layar terkunci, dan kompatibel penuh dengan akun Apple ID gratis.
3. **Jembatan Lintas-OS (`Android ↔ iPhone`):** Menggunakan **BLE 5.0 L2CAP Connection-Oriented Channel** (`L2capFrameCodec` + `MeshPacket` biner 14-byte) yang dibatasi maksimal 2 jembatan terdekat per HP agar radio Bluetooth untuk AirPods/TWS tetap jernih.
4. **Masterless Multi-Hop & Auto-Rejoin:** Urutan motor bebas bertukar posisi (belakang menyalip ke depan atau terbelah truk menjadi 2 sub-grup lalu menyatu kembali) dengan *deduplication* anti-loop dan nol popup konfirmasi di layar.
5. **Audio Engine & UI:**
   - **Auto Wind & Noise Reduction:** Filter Butterworth High-Pass `295 Hz` + Low-Pass `3.55 kHz` + *Adaptive VAD/DTX* (`60ms` Pre-Roll) + kompresi **Opus `20ms`** kompatibel lintas-OS (`Concentus` di Android & `libopus` di iOS).
   - **Bilingual & Multi-Theme:** Mendukung **Bahasa Indonesia & English** instan serta tema **Ikut Sistem / Terang / Gelap** dengan palet kokpit kontras tinggi.

---

## Build Lokal (Android APK)

```powershell
.\gradlew.bat testDebugUnitTest assembleRelease
```

APK Release hasil kompilasi lokal tersimpan di `app/build/outputs/apk/release/app-release.apk`.

---

## Cara Mendapatkan & Instal Aplikasi iPhone (`.ipa`) Gratis Tanpa MacBook

Workflow GitHub Actions (`.github/workflows/build-all.yml`) otomatis mem-build dan mengunggah **`RiderMesh-iOS-Unsigned-IPA`** setiap kali ada *push* ke branch `main`.

1. Buka tab **Actions** di repository GitHub ini → pilih run terbaru yang hijau → download artifact **`RiderMesh-iOS-Unsigned-IPA`** (berisi `RiderMesh-iOS-Unsigned.ipa`).
2. Di komputer Windows/Mac, pasang **Sideloadly** (gratis) dan pastikan iTunes + iCloud versi web Apple terinstal.
3. Hubungkan iPhone teman via kabel USB, seret `RiderMesh-iOS-Unsigned.ipa` ke Sideloadly, masukkan Apple ID teman untuk *signing* lokal, lalu klik **Start** *(berlaku 7 hari per refresh dengan Apple ID gratis, atau 90 hari via TestFlight jika memakai akun Apple Developer)*.
