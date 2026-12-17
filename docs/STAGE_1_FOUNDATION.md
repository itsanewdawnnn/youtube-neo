# Tahap 1 — Fondasi Repository YouTube Neo

Tanggal: 17 Desember 2026
Status: **Selesai** — seluruh kriteria Tahap 1 terpenuhi.

Dokumen terkait: [Indeks Dokumentasi](README.md) · [Registri Error](ISSUE_REGISTER.md) · [Audit Tahap 2](AUDIT_TAHAP_2.md) · [Desain UI/UX](UI_UX_DESIGN.md) · [Rencana Implementasi](IMPLEMENTATION_PLAN.md)

## 1. Repository Sumber dan Fork

| Item | Nilai |
|---|---|
| Sumber (upstream) | https://github.com/CodeSculptor/SmarterTube |
| Fork (origin) | https://github.com/itsanewdawnnn/youtube-neo |
| Repo lokal | `D:\OneDrive\web\other\microg\youtube-neo` |
| Lisensi sumber | MIT (`LICENSE`, Copyright (c) 2020-present yuliskov) |
| Sumber dari sumber | SmarterTube adalah fork dari https://github.com/yuliskov/SmartTube (MIT) |
| Branch utama | `master` |
| Commit dasar | `c12e5e1ce94c5077553af0f253b396350ea9620c` |
| Tag/versi dasar | `v1.0.1+st32.97` (versionCode 23761), 16 Desember 2026 |

Catatan lisensi: MIT mengizinkan fork, modifikasi, dan distribusi ulang dengan syarat
mempertahankan file `LICENSE` dan atribusi. File `LICENSE` tidak diubah. SmarterTube dan
SmartTube tidak berafiliasi dengan Google/YouTube. Nama "YouTube" adalah merek Google;
penggunaan nama "YouTube Neo" untuk build pribadi/tidak dipublikasikan ke Play Store perlu
ditinjau ulang sebelum distribusi publik (lihat Keputusan Teknis).

## 2. Fork dan Konfigurasi Git

- Fork dibuat melalui GitHub API ke akun `itsanewdawnnn`, lalu di-rename dari
  `SmarterTube` menjadi `youtube-neo` agar sesuai identitas proyek.
- Fork diverifikasi: `"fork": true`, parent `CodeSculptor/SmarterTube`, default branch `master`.
- Remote lokal:

| Remote | URL | Keterangan |
|---|---|---|
| `origin` | `https://github.com/itsanewdawnnn/youtube-neo.git` | Fork, untuk push |
| `upstream` | `https://github.com/CodeSculptor/SmarterTube.git` | Sumber, fetch saja (push URL `DISABLED_NO_PUSH`) |

- `origin/master`, `upstream/master`, dan `HEAD` berada di commit dasar yang sama.
- Sinkronisasi aman dari upstream: `git fetch upstream` lalu merge/rebase dari `upstream/master`
  pada branch kerja baru; jangan push ke `upstream`.
- Tag upstream ikut ter-fetch (`git fetch upstream --tags` bila perlu).
- Submodule (diinisialisasi dengan `--depth 1`):
  - `SharedModules` @ `3ba376dd50714984705314680d9a28a24c06a96d` (yuliskov/SharedModules)
  - `MediaServiceCore` @ `44fc95e354979102032e987ae24f37d944475d79` (CodeSculptor/MediaServiceCore)

## 3. Identitas Aplikasi

| Item | Nilai |
|---|---|
| Nama aplikasi (label launcher) | **YouTube Neo** |
| Application ID | **`com.youtubeneo.app`** |
| Version name | `v0.1.0-alpha.1+st32.97` |
| Version code | `1` (urutan baru, terpisah dari SmarterTube) |
| Nama file APK | `YouTubeNeo-<versi>-<abi>.apk` |
| Package/namespace kode sumber | `com.liskovsoft.smartyoutubetv2.tv` (tidak diubah) |
| Launcher activity | `com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity` |
| Notification channel media | `com.youtubeneo.app_media` |

Perubahan identitas yang diterapkan (hanya konfigurasi, tanpa perubahan UI/fitur/perilaku):

1. `smarttubetv/build.gradle` (flavor `stmobile`): `applicationId`, `versionCode`,
   `versionName`, dan pola nama APK.
2. `smarttubetv/src/stmobile/res/values/strings.xml`: `app_name` menjadi "YouTube Neo";
   tautan About (issues/fork/releases) dan endpoint cek update diarahkan ke
   `itsanewdawnnn/youtube-neo`; `mobile_stats_endpoint` dikosongkan sehingga fitur statistik
   otomatis nonaktif (tidak mengirim data ke server SmarterTube).
3. `MediaNotificationService.java`: `CHANNEL_ID` memakai prefix package baru.
4. `InstallSourceTest.java`: konstanta package uji disamakan dengan ID baru.

Yang sengaja **belum** diubah pada Tahap 1:

- Package Java/Kotlin sumber tetap `com.liskovsoft.smartyoutubetv2.*` (mengubahnya adalah
  refactoring besar, bukan konfigurasi).
- Teks UI lain yang menyebut "SmarterTube" (About, share, notifikasi, dsb.), README, dan
  PRIVACY.md masih milik sumber. Penggantian branding teks/ikon dilakukan pada tahap UI/branding.
- Ikon launcher masih ikon SmarterTube (placeholder); diganti pada tahap desain/branding.
- Endpoint Telegram/Discord di About masih menunjuk komunitas SmarterTube (atribusi sumber).

## 4. Lingkungan Build

| Komponen | Versi / Lokasi |
|---|---|
| OS | Windows (Git Bash) |
| JDK sistem (default) | Temurin 25.0.3 (`JAVA_HOME`), tidak kompatibel dengan Gradle 7.5 |
| JDK untuk build | Temurin **17.0.21.1** di `C:\tools\jdk17` (diunduh dari Adoptium) |
| Android SDK | `C:\Users\Administrator\AppData\Local\Android\Sdk` |
| Platform terpasang | `android-32`, `android-34` (baru dipasang), `android-36`, `android-36-ext19`, `android-36.1`, `android-37.0` |
| Build Tools | `30.0.3` (dipakai proyek), `35.0.0`, `36.0.0`, `36.1.0`, `37.0.0` |
| Platform Tools | adb 1.0.41 (37.0.1) |
| Gradle | Wrapper **7.5** (`gradle/wrapper/gradle-wrapper.properties`) |
| Android Gradle Plugin | **7.4.2** |
| Kotlin | 1.8.10 |
| compileSdk / targetSdk / minSdk | 34 / 34 (flavor `stmobile`) / 17 |
| NDK | `21.0.6113669` dideklarasikan, tidak dibutuhkan untuk build ini |

Langkah persiapan lingkungan:

1. `git submodule update --init --recursive --depth 1` — mengisi `SharedModules` dan
   `MediaServiceCore` (keduanya kosong setelah clone).
2. Memasang `platforms;android-34` (revisi 3, arsip resmi `platform-34-ext7_r03.zip`) ke
   SDK karena direktori `platforms/android-34` belum ada.
3. Mengunduh JDK 17 ke `C:\tools\jdk17` (di luar repo). Build memakai `JAVA_HOME` sementara,
   bukan mengubah `JAVA_HOME` sistem dan bukan mengubah `gradle.properties` repo.
4. Membuat `local.properties` berisi `sdk.dir=...` (di-ignore Git).

Catatan: `settings.gradle` memakai submodule lokal `./SharedModules` dan `./MediaServiceCore`
(jika folder `../SharedModules` tidak ada), jadi submodule wajib terinisialisasi.

## 5. Konfigurasi Signing

- **Debug**: otomatis memakai Android debug keystore (`~/.android/debug.keystore`).
  `apksigner verify` pada APK debug berhasil.
- **Release**: `smarttubetv/build.gradle` membaca `keystore.properties` di root repo
  (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). Jika file tidak ada, release
  tidak ditandatangani dan debug memakai debug key.
- `smartertube-release.jks` dan `keystore.properties` tidak ada di repo dan sudah di-ignore.
- Untuk YouTube Neo release nanti: buat keystore baru khusus YouTube Neo (jangan pakai
  keystore SmarterTube), simpan di luar repo atau di root repo yang di-ignore, dan simpan
  cadangan password/keystore secara aman. Jangan pernah commit keystore/password/token.

## 6. Audit `.gitignore`

Sudah dilindungi oleh `.gitignore` sumber:

- Output build: `build/`, `.gradle/`, `*.apk`, `*.ap_`, `*.dex`, `*.class`.
- Konfigurasi lokal/IDE: `local.properties`, `.idea`, `*.iml`, `.externalNativeBuild`.
- Signing/rahasia: `keystore.properties`, `smartertube-release.jks`, `android.keystore`,
  `android-upd2.keystore`, `fdroid/keystore.p12`, `fdroid/config.local.yml`, `fabric.properties`.
- Log/catatan lokal: `*.log` tertentu, `logcat.txt`, `notes.txt`, `out*.txt`, `tmp/`, `*_bak*`, `*.tmp`, `*.bak*`.
- FDroid output (APK/index) di-ignore; metadata & config.yml tetap di-commit.

Tambahan YouTube Neo:

```
# YouTube Neo local-only secrets (never commit signing keys or credentials)
*.keystore
*.jks
.env
.env.*
```

Verifikasi: `git status --ignored` menunjukkan `local.properties`, `build/`, `.gradle/`,
dan file APK berada di status ignored. File yang di-commit hanya perubahan sumber, `.gitignore`,
dan `docs/STAGE_1_FOUNDATION.md`.

## 7. Build APK Dasar

Perintah (Git Bash, dari root repo):

```bash
export JAVA_HOME='C:\tools\jdk17'
export ANDROID_HOME='C:\Users\Administrator\AppData\Local\Android\Sdk'
export ANDROID_SDK_ROOT='C:\Users\Administrator\AppData\Local\Android\Sdk'
./gradlew :smarttubetv:assembleStmobileDebug --console=plain
```

Hasil: **BUILD SUCCESSFUL** (`GRADLE_EXIT=0`), 477 task, Gradle 7.5, AGP 7.4.2.

Output di `smarttubetv/build/outputs/apk/stmobile/debug/`:

| APK | Ukuran | SHA-256 |
|---|---|---|
| `YouTubeNeo-v0.1.0-alpha.1-st32.97-universal.apk` | 44 MB | `16664be691a72fee043244709883691f7e69a52384796d28feec5c79b83bb6c4` |
| `YouTubeNeo-v0.1.0-alpha.1-st32.97-arm64-v8a.apk` | 33 MB | `1ffeeedac04acf9832c43e8d701c20b41b13af228a5f18650b5819501e41a216` |
| `YouTubeNeo-v0.1.0-alpha.1-st32.97-armeabi-v7a.apk` | 31 MB | `d410672c238c1594d0729c542700e055a1e8e6fada6910a5f643f301db0bc486` |
| `YouTubeNeo-v0.1.0-alpha.1-st32.97-x86.apk` | 34 MB | `00591e50db1a4534e81f5f0d460e54cd9db1acbd3a6ba1a9c7519d0926fc3503` |

Verifikasi `aapt dump badging` (APK x86):

```
package: name='com.youtubeneo.app' versionCode='1' versionName='v0.1.0-alpha.1+st32.97' compileSdkVersion='34' compileSdkVersionCodename='14'
sdkVersion:'17'
targetSdkVersion:'34'
application-label:'YouTube Neo'
launchable-activity: name='com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity'
native-code: 'x86'
```

## 8. Instalasi dan Verifikasi di Emulator

| Item | Nilai |
|---|---|
| Perangkat | AVD `Small_Phone` (emulator Android 9 / API 28, ABI x86, 720x1280) |
| Perintah instal | `adb install -r YouTubeNeo-v0.1.0-alpha.1-st32.97-x86.apk` |
| Hasil instal | `Success` |
| Package terdaftar | `package:com.youtubeneo.app` (tidak ada SmarterTube/SmartTube terpasang) |
| Perintah jalankan | `adb shell am start -W -n com.youtubeneo.app/com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity` |
| Hasil | `Status: ok`, total time ~5,2 detik, berakhir di `MobileBrowseActivity` |
| Proses | `pidof com.youtubeneo.app` = 3730, tetap hidup setelah 20+ detik |
| Crash | Buffer crash kosong; tidak ada `FATAL EXCEPTION` di logcat |
| Tampilan | Layar utama (toolbar + bottom/top bar) tampil; konten masih spinner pemuatan di emulator |

Catatan: konten Home belum selesai dimuat di emulator saat verifikasi (indikator loading
berputar). Ini bukan crash dan bukan blocker Tahap 1; pemuatan konten/playback akan diuji
pada tahap pengujian fitur/player.

## 9. Kendala dan Solusi

| Kendala | Solusi |
|---|---|
| JDK default 25 tidak didukung Gradle 7.5 / AGP 7.4.2 | unduh Temurin 17.0.21.1 ke `C:\tools\jdk17`, set `JAVA_HOME` per perintah build |
| `platforms/android-34` tidak ada di SDK | unduh `platform-34-ext7_r03.zip` resmi Google, ekstrak ke `Sdk/platforms/android-34` |
| Submodule `SharedModules` dan `MediaServiceCore` kosong | `git submodule update --init --recursive --depth 1` |
| `gh` CLI tidak tersedia | fork, rename, dan pengecekan repo via GitHub API memakai kredensial Git tersimpan |
| Perintah build pertama terhenti karena batas waktu tool (hampir selesai) | jalankan ulang di latar belakang dengan output ke log; build selesai `BUILD SUCCESSFUL` |
| Repository proyek berada di dalam repo induk (`itsanewdawnnn/web`) | `youtube-neo` adalah repo Git terpisah (punya `.git` sendiri); jangan commit `youtube-neo` ke repo induk |

## 10. Keputusan Teknis untuk Tahap Berikutnya

1. **Fondasi versi**: SmarterTube `master` @ `c12e5e1ce` (`v1.0.1+st32.97`) dipakai sebagai dasar.
   Sinkronisasi upstream dilakukan di branch terpisah (`upstream-sync/st<versi>`) dengan
   `git fetch upstream`, tanpa push ke upstream.
2. **Package sumber dipertahankan** (`com.liskovsoft.smartyoutubetv2.*`) agar diff dengan upstream
   tetap kecil; hanya `applicationId` yang menjadi identitas publik `com.youtubeneo.app`.
3. **Versioning**: YouTube Neo memakai versionName sendiri (`v0.1.0-alpha.1+st32.97`) dan
   versionCode mulai dari 1. Naikkan versionCode secara monoton untuk setiap rilis.
4. **Updater**: endpoint cek update mengarah ke `itsanewdawnnn/youtube-neo`. Selama fork belum
   punya release, updater tidak menawarkan update. Jangan arahkan lagi ke release SmarterTube
   (APK ditandatangani kunci berbeda dan akan gagal upgrade).
5. **Privasi**: statistik anonim dinonaktifkan (endpoint kosong). Jangan aktifkan kembali tanpa
   server sendiri dan pembaruan PRIVACY.md.
6. **Branding lanjutan**: teks UI "SmarterTube", ikon launcher, README, dan PRIVACY.md perlu
   diganti pada tahap desain/UI. Pertahankan atribusi MIT ke SmartTube/SmarterTube.
7. **Signing rilis**: siapkan keystore khusus YouTube Neo saat mulai membuat release; simpan
   rahasia di luar Git.
8. **Emulator**: AVD `Small_Phone` (API 28, x86) dipakai untuk verifikasi dasar; pengujian
   tampilan modern Android dan perangkat fisik dilakukan pada tahap pengujian.

## 11. Checklist Kriteria Penyelesaian

- [x] Repository fork dibuat dan dapat diakses (`itsanewdawnnn/youtube-neo`).
- [x] Repository lokal tersedia di `D:\OneDrive\web\other\microg\youtube-neo`.
- [x] Remote `origin` (fork) dan `upstream` (sumber) benar; push upstream dinonaktifkan.
- [x] Identitas YouTube Neo ditetapkan (`com.youtubeneo.app`, label "YouTube Neo").
- [x] Lingkungan dan konfigurasi build terverifikasi (JDK 17, SDK 34, Gradle 7.5).
- [x] Debug APK berhasil dibangun (4 APK, `BUILD SUCCESSFUL`).
- [x] APK berhasil diinstal dan dijalankan di emulator (`Success`, `Status: ok`).
- [x] Tidak ada crash kritis saat instalasi/startup (crash buffer kosong).
- [x] Dokumentasi tersedia (`docs/STAGE_1_FOUNDATION.md`).
