# KRL Sim 3D — Lin Bogor (Android Native)

Simulator KRL Jabodetabek 3D **Android Native** yang dibangun dari nol (*clean-room*) menggunakan **Kotlin**, **OpenGL ES 3.0**, **Jetpack Compose**, dan mesin audio prosedural **`AudioTrack`**.

## Fitur Utama

- **Rute Lengkap Lin Bogor (54,82 km · 24 Stasiun):** `B01 Jakarta Kota` hingga `B24 Bogor` (beserta landmark stasiun layang non-stop `Gambir` dan siluet Monas), mendukung dua arah perjalanan (`Jakarta Kota → Bogor` dan `Bogor → Jakarta Kota`) serta pemilihan stasiun awal/tujuan bebas.
- **Engine 3D OpenGL ES 3.0 Native (Grafis v2):**
  - **Real-Time Directional Sun Shadow Mapping (PCF 3×3 Soft Shadows)** hingga resolusi 2048×2048 (`Ultra`) + **MSAA 4× Anti-Aliasing** (dengan fallback otomatis) + **ACES Filmic Tone Mapping**.
  - **Material Prosedural PBR-lite:** kilau & refleksi Fresnel pada rel baja dan bodi stainless steel bergelombang KRL, kaca jendela reflektif, kerikil balas vulkanik, ubin peron stasiun, serta grid jendela gedung Jakarta yang otomatis menyala di malam hari.
  - Jalur layang beton bertiang (*viaduct*) segmen Jakarta Kota–Manggarai & jalur darat balas segmen Tebet–Bogor, kubah lengkung ikonik (*overkapping*) Stasiun Jakarta Kota, jembatan penyeberangan kaca, siluet Monas, pohon palem tropis, rumah genteng limasan, serta siluet **Gunung Salak & Pangrango** menuju Bogor.
  - Atmosfer Rayleigh/Mie dinamis sesuai jam simulasi (pagi, siang, sore 16:53 *golden hour*, senja, malam berbintang dengan sorot lampu utama), plus cuaca `Cerah`, `Kabut`, dan `Hujan` (partikel hujan 3D + wiper animasi).
  - Kabin Masinis 3D interaktif berundak dengan jarum speedometer & duplex brake gauge (MR/BC), 12 lampu indikator aktif (`PINTU`–`EG`), radio lokomotif, plat nomor seri kereta, tuas krom bergerak, dan papan jadwal gantung.
  - Rangkaian KRL 8 gerbong terartikulasi dengan atap melengkung, bogie roda silinder, dan pantograf artikulasi menyentuh kabel LAA (`JR 205`, `Tokyo Metro 6000`, `CLI-125`) + KRL NPC berlawanan arah & palang pintu PJL otomatis.
- **Fisika & Keselamatan Operasional KRL:**
  - Master controller `P1–P5`, `N`, `B1–B7`, `EB (B8)`, reverser `F/R`, lag tekanan rem elektro-pneumatik, adhesi rel (`Kering`/`Basah`/`Licin`) dengan simulasi *wheel slip*, sinyal blok 3 aspek + proteksi SPAD/ATS, serta sistem *Vigilance*.
  - Deteksi berhenti presisi di marka kuning **`S`** (±8 meter), pembukaan pintu otomatis, *dwell countdown*, tombol `Lewati tunggu`, penilaian akurasi berhenti & ketepatan jadwal, serta simpan/muat perjalanan.
- **Audio Prosedural Native (`AudioTrack`):** Sintesis real-time dengung motor traksi VVVF/Chopper, ketukan sambungan rel per 25 meter, desis rem angin, klakson dua nada KRL, chime pintu, bel berangkat, dan derau hujan tanpa file audio eksternal.

## Cara Build & Instal

```bash
# Jalankan unit test
./gradlew testDebugUnitTest

# Build Debug APK
./gradlew assembleDebug

# Instal ke perangkat Android via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Kontrol Keyboard Eksternal / Emulator

| Tombol | Fungsi |
|---|---|
| `W` / `X` | Tambah daya / Kurangi daya & tambah rem |
| `S` | Netral (atau Lepas Rem Darurat saat 0 km/h) |
| `F` / `R` | Maju / Mundur (saat berhenti) |
| `Q` | Rem Darurat (`EB`) |
| `H` (tahan) | Klakson KRL |
| `Space` | Konfirmasi Vigilance |
| `T` | Lewati waktu tunggu di stasiun |
| `1` / `2` / `3` | Kamera Kabin / Luar / Freecam |
| `M` / `V` / `Esc` | Peta Jalur / Sembunyikan HUD / Pause |
