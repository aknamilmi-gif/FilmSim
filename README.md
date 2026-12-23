# FilmSim — lightmeter & simulasi film untuk iPhone dan Android

Aplikasi iOS native (SwiftUI + AVFoundation + Core Image + Metal) yang memakai kamera iPhone
sebagai lightmeter dan menampilkan **seperti apa hasil exposure di kamera film kamu**.

Versi **Android** ada di folder `android/` dan punya fitur yang sama: lihat [Android](#android).

Default: **f/9.0 · 1/120 · 31mm**, film **Fujifilm Superia X-TRA 400**.

## Fitur

- **Meter exposure live**: membaca ISO, shutter, aperture, dan exposure offset kamera iPhone tiap frame,
  lalu menghitung EV scene (ISO 100) dan selisih exposure film (+ over / − under) dalam stop.
- **Preview simulasi**: gambar iPhone digeser sesuai error exposure, lalu dirender dengan kurva film
  (toe/shoulder), warna, grain, dan halasi (CineStill). Overexposure negatif tidak langsung putih,
  underexposure jadi gelap dan grain naik, seperti film asli.
- **Field of view 31mm**: zoom diatur supaya frame 2:3 setara lensa 31mm di film 35mm
  (memakai kamera Dual Wide, jadi 24mm pun bisa).
- **Histogram RGB + luminance dinamis**, dengan peringatan clipping highlight (▲) dan shadow (▼).
- **Saran setting**: shutter ideal di aperture sekarang, dan aperture ideal di shutter sekarang.
- **A/B**: tahan tombol untuk melihat gambar asli iPhone.
- **Simpan** frame simulasi ke Foto.
- **Kalibrasi** ±3 EV untuk menyamakan dengan lightmeter asli.

### Film yang tersedia (ISO 200–800)

| Warna | Hitam-putih |
|---|---|
| Fujifilm Superia X-TRA 400 | Kodak Tri-X 400 |
| Fujifilm 200 (C200) | Ilford HP5 Plus 400 |
| Kodak Gold 200 | Kodak T-Max 400 |
| Kodak ColorPlus 200 | Ilford XP2 Super 400 |
| Kodak UltraMax 400 | |
| Kodak Portra 400 / 800 | |
| CineStill 800T | |
| Lomography Color Negative 400 / 800 | |

Parameter tiap film ada di `FilmSim/Models/FilmStock.swift`. Nilainya pendekatan karakter film,
bukan hasil scan profil laboratorium. Silakan ubah sesuai selera.

## Penting: WSL tidak bisa build aplikasi iOS

Aplikasi iOS hanya bisa dikompilasi dengan **Xcode di macOS**. WSL/Windows tidak bisa.
Ada dua jalur:

### Jalur A — tanpa Mac (GitHub Actions + Sideloadly di Windows)

1. Buat repository baru di GitHub (gratis; repo **publik** dapat menit macOS gratis tanpa batas,
   repo privat memakai kuota menit dengan pengali 10× untuk macOS).
2. Upload isi folder ini ke repository, misalnya dari WSL:
   ```bash
   git init && git add . && git commit -m "FilmSim"
   git branch -M main
   git remote add origin https://github.com/<username>/FilmSim.git
   git push -u origin main
   ```
3. Buka tab **Actions** di GitHub → workflow **Build unsigned IPA** jalan otomatis (±5 menit).
   Workflow mencoba beberapa jenis server macOS sekaligus. Setelah selesai, unduh salah satu
   artefak **FilmSim-ipa-…** yang berhasil (zip berisi `FilmSim.ipa`).
4. Di Windows, pasang **iTunes** dan **iCloud** versi dari situs Apple (bukan Microsoft Store),
   lalu pasang **Sideloadly** (sideloadly.io).
5. Colokkan iPhone 15 dengan kabel, pilih *Trust* di iPhone.
6. Buka Sideloadly → seret `FilmSim.ipa` → isi Apple ID → **Start**.
7. Di iPhone:
   - **Settings → Privacy & Security → Developer Mode → ON** (iPhone restart).
   - **Settings → General → VPN & Device Management** → pilih Apple ID kamu → **Trust**.
8. Buka FilmSim, izinkan akses kamera.

Dengan Apple ID gratis, aplikasi berlaku **7 hari**; ulangi langkah 6 untuk memperpanjang.
Dengan Apple Developer Program berbayar, berlaku 1 tahun.

### Jalur B — punya Mac

```bash
brew install xcodegen
xcodegen generate
open FilmSim.xcodeproj
```
Di Xcode: target FilmSim → *Signing & Capabilities* → pilih Team (Apple ID), ganti bundle ID
jika perlu (mis. `com.namakamu.filmsim`), colokkan iPhone, tekan **Run**.

## Android

Butuh **Android 10** atau lebih baru.

1. Buka tab **Actions** di GitHub → workflow **Build Android APK** → run terakhir yang berhasil.
2. Unduh artefak **FilmSim-apk** (harus login GitHub). Isinya zip dengan `FilmSim.apk`.
3. Kirim `FilmSim.apk` ke HP, buka file itu, lalu izinkan *Install unknown apps* saat diminta.
4. Buka FilmSim dan izinkan akses kamera.

Tidak seperti iOS, aplikasi ini tidak kedaluwarsa dan tidak perlu di-refresh. Setiap build memakai kunci
tanda tangan sementara, jadi **hapus versi lama dulu** sebelum memasang versi baru.

Untuk mengembangkan di PC, buka folder `android/` dengan Android Studio. Preset film ada di
`android/app/src/main/java/com/filmsim/app/model/FilmStock.kt` dan nilainya harus sama dengan versi iOS.
Teks aplikasi Android memakai bahasa Inggris, versi iOS bahasa Indonesia.

## Cara kerja singkat

```
EV scene (ISO 100) = log2(N² / t) − log2(ISO / 100) + exposureTargetOffset     ← dari kamera iPhone
EV dibutuhkan      = EV scene + log2(ISO film / 100)
Error exposure     = EV dibutuhkan − log2(f² / shutter)                          ← + over, − under
```
Contoh: f/9 · 1/120 = EV 13.25. Siang cerah (EV ≈ 15) dengan film ISO 400 → +3.75 stop (over,
masih dalam latitude negatif); di dalam ruangan (EV ≈ 7) → −4.25 stop (terlalu gelap).

Gambar iPhone dikalikan `2^error` di ruang linear, lalu dilewatkan kurva karakteristik film
lewat 3D LUT (`FilmLook.swift`), yang dibuat ulang tiap 1/8 stop dan disimpan di cache.

## Keterbatasan

- Meter memakai metadata kamera iPhone; akurasi biasanya ±⅓–½ stop. Pakai **Kalibrasi**
  dengan lightmeter asli kalau ada.
- Simulasi dibuat dari frame yang sudah di-auto-exposure iPhone. Highlight yang sudah putih
  di iPhone tetap tanpa detail walaupun disimulasikan underexposed.
- Foto tersimpan beresolusi preview (±1280×1920), bukan resolusi penuh sensor.
- Hasil di kamera film juga bergantung pada lab/scan; simulasi mengasumsikan cetak dengan
  koreksi tetap supaya perbedaan exposure terlihat.

## Struktur

```
project.yml                      XcodeGen spec (iOS 17+, iPhone, portrait)
.github/workflows/build-ipa.yml  Build .ipa tanpa signing di runner macOS
.github/workflows/build-apk.yml  Build APK dan tes di emulator Android
android/                         Versi Android (Kotlin, Compose, CameraX, OpenGL ES 3)
FilmSim/App                      Entry point & state (AppModel)
FilmSim/Camera                   AVCaptureSession, metering, zoom focal length
FilmSim/Rendering                Core Image pipeline: LUT, grain, halasi, histogram
FilmSim/Models                   Film stock, kurva film, rumus exposure
FilmSim/Views                    UI SwiftUI, preview Metal, histogram, meter
```
