# KONVOX v2.0 — Plan Document & Roadmap Pengembangan (Hybrid Zero-Hosting)

Dokumen ini merangkum arsitektur **Hybrid Zero-Hosting**, rebrand produk ke **KONVOX** (dengan logo ambigram **`X/Y`** terbaca **KONVOX / KONVOY** serta ikon vektor kustom tanpa emoji), integrasi **Supabase Auth + Form Registrasi Rider** (`Rp 0`), ekstensi protokol biner lintas-OS (`Android ↔ iPhone`), dan roadmap bertahap v2.0.

---

## 1. Identitas Brand & Prinsip Arsitektur KONVOX v2.0

1. **Brand & Visual Macho (`KONVOX`):**
   - Nama produk resmi: **KONVOX**, memakai logo perisai heksagonal kustom dengan ambigram **`X/Y`** (*Silverstone Titanium `Y` fork* + *Gunmetal Steel `X` spur*) agar terbaca sebagai **KONVOX** sekaligus **KONVOY**.
   - **Zero-Emoji Custom Vector UI:** Seluruh tombol aksi, indikator peta, bahaya jalan, status rider, dan ikon aplikasi dibangun menggunakan vektor geometris kustom (`KonvoxIcons`) — bebas emoticon/emoji standar OS.
   - **Tema Silverstone Grey & Matte Black Macho:** Tersedia mode **Sistem / Terang / Gelap**, bilingual **Bahasa Indonesia (`ID`) & English (`EN`)**, audio tunggal **Open-Mic 2-Arah + Auto Noise Reduction**, serta tanpa mencantumkan angka batas jumlah motor di UI.
2. **Jalur Suara = 100% Offline Mesh Murni:**
   - Suara Open-Mic (`0x01` Opus) tidak pernah lewat internet agar **100% kebal *blankspot*** melalui Android `P2P_CLUSTER`, iOS `MultipeerConnectivity` (AWDL), dan jembatan **BLE 5.0 L2CAP CoC**.
3. **Jalur Data Non-Suara = Hybrid Zero-Hosting (`Rp 0 / \$0`):**
   - **Supabase Free Tier (`public.rider_profiles` + RLS):** Menyimpan profil registrasi & data SOS darurat user via **Google OAuth PKCE** atau **Email/OTP** dengan sesi *offline-first* (tidak pernah *logout* di *blankspot*).
   - **Dual-Path Tracking (Mesh + AES-256-GCM Public TLS MQTT Port 8883):** Peta konvoi, pin bahaya jalan, status 1-ketuk, dan Crash SOS menembus batas jarak puluhan km ketika 4G tersedia dan otomatis menyatu/relay ke anggota konvoi yang sedang berada di *blankspot*.
   - **Client-Side Free Maps & API:** Tile peta taktis (*Carto Dark Matter / Positron + OSM fallback*) dengan disk *auto-cache* & tombol *1-Tap Cache Area*, didukung **Photon / OSRM / Overpass / RainViewer / Open-Meteo** di fase lanjutan tanpa perlu menyewa VPS.

---

## 2. Roadmap Implementasi

### Fase 1 *(Selesai di `v2.0.0`)* — Rebrand KONVOX, Supabase Auth & Registrasi, Dual-Path Tracking, Live Map & Crash SOS
- Rebrand penuh **KONVOX** (`X/Y` ambigram launcher & header mark, ikon vektor kustom *Zero-Emoji* di Android & iOS).
- Supabase `public.rider_profiles` (RLS aktif) + layar Login/Daftar (**Google SSO PKCE** / Email OTP / Guest Offline) + Form Registrasi (Nama, Motor, Golongan Darah, Kontak Darurat SOS).
- Protokol `MeshPacket` `0x07` (*GPS*), `0x08` (*Hazard & Regroup Pin*), `0x09` (*SOS Crash + Medical Tag*), `0x0C` (*Quick Rider Status*) + Relay **AES-256-GCM over TLS MQTT (`8883`)**.
- Peta Taktis *Slippy Tile* dengan disk cache & mode **Radar Kompas 360°**, *Last-Seen Pin*, alert bahaya `<= 85m` searah, serta **Auto Crash & Fall SOS Detector** (`15s` hitung mundur pembatalan).

### Fase 2 — Live Route Intelligence, Rain Radar Overlay & Handlebar Cockpit HUD
- *Live Search & Routing* (**Photon + OSRM/BRouter**) + share rute `.gpx` lewat mesh/relay (`0x0B`).
- *Live 1-Tap POI Finder* (**Overpass API**: SPBU, Bengkel/Tambal Ban, Masjid, Rest Area).
- *Live Rain Radar Cloud Overlay* (**RainViewer**) + *Ahead-of-Route Weather Hint* (**Open-Meteo**).
- *Handlebar Cockpit HUD Mode* (Speedometer GPS raksasa, *Lean Angle*, status pembicara, hemat OLED `30 FPS`).

### Fase 3 — Hybrid Music Sharing, 60s Voice Highlight & Post-Ride Story
- *1-Tap Spotify Jam / YT Music Broadcast + Co-Existence* & *Synced Internet Radio / Local MP3 DJ* (`0x0A`) dengan *Auto-Ducking 20%*.
- *Rolling 60-Second Voice Highlight Clip* (RAM circular buffer, ekspor 1-tap ke `.m4a`/`.wav`).
- *On-Device Ride Recorder & Shareable Touring Story Card* (PNG tema Silverstone + ekspor `.gpx`).
