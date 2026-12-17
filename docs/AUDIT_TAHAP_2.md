# Tahap 2 — Audit Menyeluruh Source Code (SmarterTube Fork → YouTube Neo)

Tanggal: 17 Desember 2026
Status: **Selesai** — temuan terdokumentasi, masalah penghambat teratasi, APK terbangun dan terverifikasi.

Dasar audit: `master` YouTube Neo pada commit `75a865146` (SmarterTube `v1.0.1+st32.97`, commit `c12e5e1ce`).

Dokumen terkait: [Indeks Dokumentasi](README.md) · [Registri Error](ISSUE_REGISTER.md) · [Desain UI/UX](UI_UX_DESIGN.md) · [Rencana Implementasi](IMPLEMENTATION_PLAN.md)

---

## 1. Ringkasan Eksekutif

- Aplikasi adalah **UI Android native untuk ponsel/tablet** di atas mesin klien YouTube milik SmartTube.
  Layar ponsel ada di source set khusus `smarttubetv/src/stmobile/` (268 file, ±21.500 baris Java).
  Mesin YouTube (`MediaServiceCore`), presenter (`common`), dan pemutar (ExoPlayer fork) dipakai ulang
  dari upstream tanpa ditulis ulang.
- **Penyebab masalah "loading spinner terus" bukan bug kode aplikasi.** Emulator `Small_Phone`
  gagal melakukan resolusi DNS (server DNS `10.0.2.3` tidak merespons; koneksi TCP langsung ke IP
  berhasil). Setelah emulator dijalankan dengan `-dns-server 8.8.8.8,1.1.1.1`, Home memuat konten
  YouTube dan playback berjalan normal (`STATE_READY`, video tampil).
- Unit test `stmobile`: **182 test, 0 gagal, 0 error** (21 kelas).
- Satu masalah konfigurasi repository ditemukan dan diperbaiki: workflow validasi (`stmobile-validate.yml`)
  masih memeriksa `applicationId` lama `com.codesculptor.smartertube`, sehingga validasi akan gagal
  di fork ini. Sudah diubah ke `com.youtubeneo.app`.
- Tidak ada perubahan UI, fitur, atau perilaku aplikasi pada tahap ini.

---

## 2. Metodologi dan Cakupan

1. Membaca struktur modul, `settings.gradle`, `build.gradle`, `constants.gradle`, manifest, dan seluruh
   dokumen di `docs/` milik SmarterTube (FEATURE_MATRIX, KNOWN_ISSUES, RELEASE_PROCESS, VERSIONING,
   UPDATER_COMPATIBILITY, upstream-merge).
2. Memetakan seluruh source `stmobile` (Activity, Fragment, adapter, dialog, service, worker, helper),
   `smarttubetv/src/main` (TV), `common`, dan submodule `MediaServiceCore` / `SharedModules`.
3. Pemeriksaan statis: manifest hasil merge (`aapt dump xmltree`), izin aplikasi (`aapt dump permissions`),
   pencarian pola keamanan (WebView, cleartext, backup, token), ukuran/kompleksitas kelas, workflow CI.
4. Menjalankan build debug dan unit test `stmobile`.
5. Reproduksi dan verifikasi di emulator: instal, buka Home, memutar video, ambil logcat + screenshot.
6. Perbandingan Git dengan `yuliskov/SmartTube` dan `CodeSculptor/SmarterTube` (merge-base, jumlah commit,
   file yang berubah, integration point).

Keterbatasan audit: emulator hanya Android 9 (API 28, x86) tanpa akun Google. Fitur yang memerlukan
login, perangkat fisik, atau UI interaktif (Shorts, komentar, playlist, offline, cast, notifikasi)
dinilai dari kode + dokumen sumber, **belum diverifikasi ulang di perangkat** pada audit ini.

---

## 3. Arsitektur Aplikasi

### 3.1 Modul Gradle

| Modul | Isi | Peran |
|---|---|---|
| `:smarttubetv` | `src/main` (186 file Java, UI TV/Leanback), `src/stmobile` (268 file, UI ponsel), `src/testStmobile` (21 kelas uji) | Aplikasi utama. Flavor `stmobile` = produk ponsel; flavor TV (`stbeta`, `ststable`, `stfdroid`) hanya untuk sinkronisasi upstream |
| `:common` | ±216 file Java/Kotlin: presenter, model data, controller pemutar, prefs, util, view manager | Lapisan logika presentasi yang dipakai bersama TV dan ponsel |
| `:MediaServiceCore` (submodule) | `:youtubeapi`, `:mediaserviceinterfaces` | Mesin klien YouTube: InnerTube API, auth OAuth, PoToken, parser format, model media |
| `:SharedModules` (submodule) | `:sharedutils`, `:appupdatechecker2`, `:j2v8`, dll. | Utilitas bersama, konstanta versi dependensi (`constants.gradle`) |
| `:exoplayer-amzn-2.10.6` | ExoPlayer fork (termasuk SABR) | Pemutaran video/audio |
| `:leanback-1.0.0`, `:fragment-1.1.0`, `:filepicker-lib`, `:doubletapplayerview`, `:slidableactivity`, `:chatkit`, `:leanbackassistant` | Library UI/komponen | Dipakai UI TV dan sebagian dipakai ulang ponsel |

### 3.2 Lapisan dan Alur Data

```
Activity/Fragment (stmobile UI)  ──►  Presenter (common)  ──►  MediaService (MediaServiceCore)
        │                                  │                          │
        └── ViewManager routing ◄──────────┘                  YouTube InnerTube / OAuth
                                                               ExoPlayer (playback)
```

- `MobileApplication` (extends `MainApplication`) mengganti routing `ViewManager` agar memakai
  Activity ponsel, memasang default khusus ponsel (tema, background audio, player style Modern,
  sembunyikan tombol screen dimming), serta mendaftarkan crash handler, update installer,
  WorkManager notifikasi, dan foreground-activity provider untuk mini-player.
- `MainApplication.setupViewManager()` di `src/main` diubah dari `private` menjadi `protected` agar
  bisa di-override. Ini salah satu dari 3 integration point dengan upstream.
- `common/build.gradle` menambah flavor `stmobile` dengan `matchingFallbacks = ['ststable']`.

### 3.3 Activity, Fragment, dan Navigasi (ponsel)

| Layar | Kelas | Keterangan |
|---|---|---|
| Splash/launcher | `SplashActivity` (TV, dipakai ulang) | Menangani deep link YouTube (`youtube.com`, `youtu.be`, `youtube://`) |
| Home | `MobileBrowseActivity` + `MobileBrowseFragment` | Root task (`singleTask`), drawer kiri berisi section (Home, Music, Gaming, News, Sports, LIVE, Kids, Channels, Subscriptions, History, Playlists, Notifications, Saved videos, Settings, About), toolbar dengan menu, search, avatar akun; berisi shelf horizontal + grid |
| View all | `MobileRowActivity` | Satu baris Home ditampilkan sebagai daftar vertikal |
| Search | `MobileSearchActivity` + `MobileSearchFragment` | Input, saran, riwayat, voice search (RecognizerIntent), filter pencarian |
| Channel | `MobileChannelActivity` + `MobileChannelFragment` | Header channel, tab Videos/Shorts/Live/Playlists, sort chip, pencarian dalam channel, subscribe + bell |
| Channel uploads | `MobileChannelUploadsActivity` + `MobileChannelUploadsFragment` | Daftar upload channel |
| Playback | `MobilePlaybackActivity` + `MobilePlaybackFragment` | Extends `PlaybackActivity`/`PlaybackFragment` TV; task terpisah (`taskAffinity`), orientasi dinamis (Shorts portrait, video biasa bebas), dukungan PiP, mini-player, kontrol Modern/Tap-to-pause/Classic |
| Settings | `MobileSettingsActivity` + `MobileSettingsRows`, `SettingsSearchIndex` | Pengaturan dengan picker bottom-sheet, slider, section collapsible, pencarian setting |
| About | `MobileAboutActivity` | Versi, tautan, cek update |
| Sign-in | `MobileSignInActivity` + `MobileSignInFragment` | OAuth device-code melalui Chrome Custom Tabs |
| Dialog aplikasi | `MobileAppDialogActivity` + `MobileAppDialogFragment`/`Adapter` | Menu konteks, kualitas, subtitle, kecepatan, playlist, komentar, live chat, dsb. |
| Offline | `MobileOfflineActivity`, `MobileOfflinePlayerActivity` + paket `offline` | Daftar video tersimpan dan pemutar lokal |
| Play on TV | `CastRemoteActivity` + paket `cast` | Penemuan DIAL/SSDP, protokol Lounge, kontrol TV |
| Mini-player | `MiniPlayerBar`, `MiniPlayerPolicy`, `MiniPlayerTasks` | Bar pemutar kecil di bawah Home/Search/Channel |
| TV yang masih dipakai ulang | `AddDeviceActivity`, `WebBrowserActivity` (WebView), `PlaybackActivity`, `SplashActivity` | Masih terdaftar di `MobileApplication.setupViewManager()` |

### 3.4 Komponen Pemutar

- `MobilePlaybackFragment` (2.821 baris) menangani: layout portrait strip + panel, mode landscape,
  fullscreen vertikal, Shorts (pager, swipe, rail aksi, seek bar), `ModernPlayerChrome`,
  `ModernSeekBar`, `HoldSpeed` (2x saat ditahan), `PinchZoom`, `SwipeGestures` (volume/kecerahan),
  `LiveChat` (read-only), `NetworkResumeHelper` (pulih setelah jaringan putus), `ShortsHistory`,
  `VerticalFullscreenPolicy`, deskripsi dengan tautan, kartu link, komentar (read-only),
  playlist bottom sheet, dan pemilihan audio track.
- Engine: `PlaybackPresenter` (common) → `MediaService` → ExoPlayer dengan stream SABR. Log verifikasi
  menunjukkan `ExoPlayerController: onPlayerStateChanged: STATE_READY`, codec video `avc1.4D401F`
  720p dan audio `mp4a.40.2` aktif.
- Notifikasi media/background audio: `MediaNotificationService` (foreground service `mediaPlayback`),
  media session, kontrol lock screen. `BackgroundPlaybackService` (common) diberi tipe foreground.

### 3.5 Layanan Latar, Data, dan Preferensi

| Komponen | Fungsi |
|---|---|
| `NotificationPollWorker` + `UploadNotifier` + `MobileNotificationPrefs` | Poll periodik feed subscription via WorkManager (opt-in), notifikasi upload baru |
| `OfflineDownloadWorker` + `OfflineStore`, `OfflineDownloadPlan`, `OfflineResolver` | Unduh video ke penyimpanan privat aplikasi (WorkManager, foreground `dataSync`) |
| `StatsReporter`, `Heartbeat`, `CrashReport`, `StatsPrefs`, `StatsDialogs` | Statistik anonim opt-in + crash report. **Nonaktif** karena `mobile_stats_endpoint` dikosongkan di Tahap 1 |
| `MobileUpdateChecker`, `ApkAssetSelector`, `SmarterTubeVersion`, `ApkDownloader`, `ApkInstaller`, `LaunchUpdateNotices`, `ReleaseNotes` | Cek update dari GitHub Releases fork, pilih APK sesuai ABI, unduh & pasang |
| `CastController`, `DialDiscovery`, `LoungeClient`, `CastPlayback` | Kirim video ke SmartTube TV via DIAL/Lounge |
| Preferensi | `SharedPreferences` per fitur (`mobile_player_prefs`, `mobile_theme_prefs`, `mobile_update_notice_prefs`, dll.) + `global_prefs` milik engine (token OAuth disimpan di sini) |
| Backup | `allowBackup=true`; `backup_rules.xml` dan `data_extraction_rules.xml` mengecualikan `global_prefs` (token tidak ikut backup cloud/transfer) |

### 3.6 Keamanan yang Sudah Baik

- Sign-in memakai OAuth **device-code + Chrome Custom Tabs**, bukan WebView tertanam (Google memblokir
  OAuth di WebView).
- Token OAuth disimpan di penyimpanan lokal aplikasi dan dikecualikan dari backup.
- Keystore, password, token, dan konfigurasi F-Droid lokal tidak ada di repository dan di-ignore.
- Endpoint statistik pihak ketiga dinonaktifkan di build YouTube Neo.

---

## 4. Inventarisasi Fitur dan Status

Status gabungan dari dokumen sumber (`docs/FEATURE_MATRIX.md`) dan pemeriksaan audit ini.
Hanya **Home + playback** yang diverifikasi langsung di emulator pada audit ini; baris lain
diberi tanda "(dok)" = berdasarkan dokumentasi/kode sumber, belum diverifikasi ulang.

### 4.1 Browsing dan Navigasi

| Fitur | Status | Catatan |
|---|---|---|
| Home portrait (shelf + grid, drawer) | **Berfungsi normal** (diverifikasi emulator) | Memuat Music, Top 20, dsb. |
| View all pada baris Home | Berfungsi normal (dok) | `MobileRowActivity` |
| Thumbnail: durasi & progress bar tontonan | Berfungsi normal (dok) | |
| Search: input, saran, riwayat, voice, filter | Berfungsi normal (dok) | Butuh izin mikrofon untuk voice |
| Channel page + tab Videos/Shorts/Live/Playlists, sort, search in-channel | Berfungsi normal (dok) | |
| Channel uploads | Berfungsi normal (dok) | |
| Subscriptions feed | Berfungsi normal (dok) | |
| History | Berfungsi normal (dok) | |
| Playlists (lihat & simpan) | Berfungsi normal (dok) | |
| Notifications | Keterbatasan | Inbox YouTube asli sudah mati; diganti daftar upload baru dari subscription poll |
| Settings + pencarian setting | Berfungsi normal (dok) | |
| Tema (system/light/dark, pure black) | Berfungsi normal (dok) | |
| About | Berfungsi normal (dok) | Masih ada teks/tautan "SmarterTube" (branding) |
| Terjemahan UI ponsel | Belum tersedia | Hanya `values` (Inggris); 217 string di `stmobile` |

### 4.2 Akun

| Fitur | Status | Catatan |
|---|---|---|
| Sign in (OAuth device-code) | Berfungsi normal (dok) | Perlu dites di perangkat/login nyata |
| Sign out, account switcher | Berfungsi normal (dok) | |
| Subscribe/unsubscribe, bell notifikasi | Berfungsi normal (dok) | |
| Upload notifications (background) | Berfungsi dengan keterbatasan (dok) | Opt-in, butuh izin POST_NOTIFICATIONS (Android 13+) dan login |

### 4.3 Pemutar dan Shorts

| Fitur | Status | Catatan |
|---|---|---|
| Video playback (portrait/landscape) | **Berfungsi normal** (diverifikasi emulator) | `STATE_READY`, video+audio terdekode |
| Play/pause/seek, kontrol Modern/Tap-to-pause/Classic | Berfungsi normal (dok) | |
| Mini-player, PiP, background audio + notifikasi media | Berfungsi normal (dok) | |
| Shorts (pager vertikal, tap pause, rail aksi, swipe) | Berfungsi normal (dok) | Belum diverifikasi ulang |
| Hold 2x speed, swipe volume/brightness, pinch zoom | Berfungsi normal (dok) | |
| Seek preview, SponsorBlock, chapter | Berfungsi normal (dok) | |
| Quality, captions, audio track, playback speed | Berfungsi normal (dok) | |
| Return YouTube Dislike, DeArrow | Berfungsi normal (dok) | Fitur engine upstream |
| Live chat (read-only) | Berfungsi dengan keterbatasan (dok) | Tidak bisa kirim; replay tidak didukung |
| Komentar | Berfungsi dengan keterbatasan (dok) | Hanya baca; posting belum diimplementasi (butuh auth/PoToken) |
| Offline saving + pemutar offline | Berfungsi dengan keterbatasan (dok) | Live stream/beberapa video tidak bisa; pemutar offline terpisah tanpa mini-player/background audio |
| Resume setelah jaringan putus | Berfungsi normal (dok) | |
| Play on TV (SmartTube TV) | Berfungsi normal (dok) | |
| Cast ke Chromecast | Tidak tersedia | Sengaja tidak dipakai (butuh Google Play Services) |

### 4.4 Update, Distribusi, dan Lain-lain

| Fitur | Status | Catatan |
|---|---|---|
| Cek update dari GitHub Releases | Berfungsi dengan keterbatasan | Sudah diarahkan ke fork `itsanewdawnnn/youtube-neo`; belum ada release → "up to date". Teks masih "SmarterTube" |
| Install APK update in-app | Berfungsi dengan keterbatasan (dok) | Mengunduh via DownloadManager lalu membuka installer; butuh izin pemasangan sumber tak dikenal |
| Statistik anonim & crash report | Tidak tersedia (dinonaktifkan) | Endpoint dikosongkan di Tahap 1; kode masih ada (dormant) |
| F-Droid self-hosted repo | Tidak tersedia untuk fork ini | Metadata, config, workflow dan cek package masih milik SmarterTube |
| TV/Leanback UI | Tidak tersedia di produk ponsel | Kode TV ada di `src/main` hanya untuk kompatibilitas upstream |
| Dukungan Android 4.2+ (minSdk 17) | Berfungsi dengan keterbatasan (dok) | Klaim sumber; tidak diuji di perangkat lama pada audit ini |

---

## 5. Temuan Masalah Teknis

### 5.1 Penghambat: Home hanya menampilkan loading spinner

**Gejala:** setelah instal dan buka aplikasi, `MobileBrowseActivity` tampil dengan spinner tanpa konten.
Logcat (`/c/tools/logcat-run1.txt`) menunjukkan `OkHttp --> GET https://www.youtube.com/tv` dimulai,
namun tidak pernah ada respons; aplikasi tidak crash.

**Diagnosis:**
- Di emulator, koneksi TCP langsung ke IP publik berhasil (`toybox nc 142.250.4.100 443` → exit 0).
- Koneksi berbasis nama host gagal/timeout (`toybox nc www.youtube.com 443` → timeout), termasuk
  `api.github.com`. Server DNS emulator `10.0.2.3` tidak terjangkau (`nc 10.0.2.3 53` gagal).
- Jadi kegagalan ada di **DNS emulator**, bukan di kode aplikasi atau server YouTube.

**Perbaikan:** jalankan emulator dengan DNS eksplisit:

```bash
emulator -avd Small_Phone -dns-server 8.8.8.8,1.1.1.1
```

Setelah itu `www.youtube.com` dan `api.github.com` dapat dijangkau dari emulator; Home memuat konten
dan playback berhasil (lihat bagian 8). **Tidak ada perubahan kode aplikasi untuk masalah ini.**

**Catatan perbaikan UX (rekomendasi, belum diubah):** bila jaringan/DNS gagal total, Home menampilkan
spinner cukup lama sebelum error; tidak ada pesan "tidak ada koneksi" + tombol coba lagi yang langsung
terlihat. Perlu ditambahkan pada tahap UI/UX.

### 5.2 Konfigurasi CI tidak cocok dengan identitas baru (sudah diperbaiki)

`.github/workflows/stmobile-validate.yml` mencari `applicationId "com.codesculptor.smartertube"`.
Di fork ini nilainya `com.youtubeneo.app`, jadi job validasi (termasuk auto-merge upstream) akan gagal.
**Diperbaiki:** grep dan komentar diubah ke `com.youtubeneo.app`.

### 5.3 Workflow dan metadata F-Droid masih milik SmarterTube (belum diperbaiki, risiko tinggi saat rilis)

- `.github/workflows/fdroid-publish.yml` menolak index jika package bukan `com.codesculptor.smartertube`,
  dan men-deploy ke GitHub Pages memakai secret/keystore SmarterTube.
- `fdroid/config.yml`, `fdroid/metadata/com.codesculptor.smartertube.yml`, `docs/index.html`,
  `fdroid/README.md` mengarah ke `codesculptor.github.io/SmarterTube`.
- **Dampak:** workflow ini akan gagal (atau salah publikasi) pada release fork.
  **Rekomendasi:** nonaktifkan dulu (hapus trigger `push`/`release` atau ganti nama file) sampai
  repo F-Droid dan Pages khusus YouTube Neo disiapkan.

### 5.4 Branding lama masih banyak tersisa (bukan blocker fungsi)

- ±20 string UI di `smarttubetv/src/stmobile/res/values/strings.xml` masih "SmarterTube"
  (About, dialog update, prompt notifikasi, prompt statistik, share).
- Nama kelas/konstanta internal: `SmarterTubeVersion`, `Theme.SmarterTube.*`,
  `mobile_about_url_upstream`, nama file prefs `mobile_update_notice_prefs` (tidak masalah).
- Ikon launcher, README, PRIVACY.md, fastlane metadata, `release.ps1` masih milik sumber.
- Nama "YouTube" adalah merek Google. Sebelum distribusi publik, pertimbangkan ulang nama aplikasi
  atau pastikan tidak menyesatkan. Untuk pengembangan internal ini bukan blocker teknis.

### 5.5 Izin aplikasi berlebih (warisan TV)

APK hasil merge meminta izin berikut (dari `aapt dump permissions`):
`INTERNET`, `ACCESS_NETWORK_STATE`, `RECORD_AUDIO`, `CHANGE_WIFI_MULTICAST_STATE`,
`POST_NOTIFICATIONS`, `FOREGROUND_SERVICE(_DATA_SYNC/_MEDIA_PLAYBACK)`, `RECEIVE_BOOT_COMPLETED`,
`QUICKBOOT_POWERON`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`,
`ACTION_MANAGE_OVERLAY_PERMISSION`, `REQUEST_DELETE_PACKAGES`, `ACCESS_VIDEO_DATA` (custom signature),
`com.android.providers.tv.permission.READ_EPG_DATA/WRITE_EPG_DATA`.

Yang wajar untuk ponsel: INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, FOREGROUND_SERVICE*,
CHANGE_WIFI_MULTICAST_STATE (Play on TV), RECORD_AUDIO (voice search).
Yang berasal dari kode TV / leanback dan perlu ditinjau: READ/WRITE_EXTERNAL_STORAGE,
SYSTEM_ALERT_WINDOW, QUICKBOOT_POWERON, izin EPG TV, REQUEST_DELETE_PACKAGES.
**Rekomendasi:** hapus izin yang tidak perlu di manifest `stmobile` dengan `tools:node="remove"`
setelah verifikasi fitur (offline memakai penyimpanan privat sehingga tidak butuh izin eksternal).

### 5.6 Komponen exported dan konfigurasi keamanan manifest

Komponen `exported="true"` yang terbawa dari manifest TV antara lain: `SplashActivity`
(launcher + deep link), `SplashActivityAlt` alias, banyak `*LauncherActivity`,
`RemoteControlReceiver`, `BackupReceiverActivity`, `VideoContentProvider`,
`SearchableActivity`/UpdateChannelsReceiver (leanbackassistant), `SystemJobService`,
`DiagnosticsReceiver` (WorkManager).

- `android:usesCleartextTraffic="true"` di manifest utama → semua koneksi HTTP diizinkan.
  YouTube memakai HTTPS, tetapi fitur seperti proxy lokal/remote control bisa memerlukannya.
  **Rekomendasi:** evaluasi `networkSecurityConfig` yang mengizinkan cleartext hanya untuk host lokal.
- `WebBrowserFragment` (TV) mengaktifkan JavaScript pada WebView dan masih terdaftar sebagai
  `WebBrowserView` di routing ponsel. Sign-in ponsel tidak memakainya (Custom Tabs).
  **Rekomendasi:** lepas pendaftaran `WebBrowserView`/`AddDeviceActivity` TV dari build ponsel
  bila tidak diperlukan.
- Backup sudah aman: `global_prefs` dikecualikan dari cloud backup dan device transfer.

### 5.7 Kompleksitas kode dan risiko regresi

Kelas terbesar di `stmobile`:

| File | Baris |
|---|---|
| `MobilePlaybackFragment.java` | 2.821 |
| `ModernPlayerChrome.java` | 832 |
| `MobileChannelFragment.java` | 749 |
| `MobileAppDialogAdapter.java` | 725 |
| `MobileBrowseFragment.java` | 652 |
| `MobileAppDialogFragment.java` | 620 |
| `MobilePlaybackActivity.java` | 562 |

`MobilePlaybackFragment` mencampur layout, gesture, Shorts, kontrol, live chat, komentar, dan panel
dalam satu kelas. Ini menjadi sumber utama risiko regresi saat UI/UX diubah. Kode menggunakan
`findViewById`, callback manual, dan flag boolean banyak; arsitektur MVP sederhana (View interface +
Presenter) dipakai konsisten di Home/Search/Channel/Playback.

### 5.8 Dependensi dan toolchain (di bawah standar 2026)

| Komponen | Versi sekarang | Catatan |
|---|---|---|
| Gradle | 7.5 | Rilis 2022; wrapper masih versi ini |
| Android Gradle Plugin | 7.4.2 | Perlu flag `android.suppressUnsupportedCompileSdk=34`; belum mendukung compileSdk 35/36 |
| Kotlin | 1.8.10 | |
| compileSdk / targetSdk / minSdk | 34 / 34 / 17 | minSdk 17 dipertahankan untuk kompatibilitas SmartTube TV |
| JDK build | 17 | JDK 25 default mesin tidak kompatibel dengan Gradle 7.5 |
| OkHttp | 3.12.13 | Versi lama, dipilih untuk dukungan Android 4+ |
| Gson | 2.8.2 | Lama |
| Glide | 4.11.0 | |
| Conscrypt | 2.5.3 | |
| WorkManager | 2.9.1 | |
| ExoPlayer | Fork Amazon 2.10.6 + patch SABR | Dari upstream SmartTube |
| Robolectric / JUnit | 4.6.1 / 4.12 | Hanya untuk unit test |

**Risiko:** upgrade Gradle/AGP/Kotlin adalah pekerjaan terpisah yang besar dan akan menimbulkan konflik
dengan upstream. Untuk Tahap 3–5 disarankan tetap di toolchain sekarang; rencanakan upgrade terpisah
setelah UI/UX stabil.

### 5.9 Build, ukuran, dan signing

- Build debug menghasilkan 4 APK: universal 44 MB, x86 34 MB, arm64-v8a 33 MB, armeabi-v7a 31 MB.
  `minifyEnabled`/`shrinkResources` dimatikan di build release juga; APK berpotensi diperkecil di tahap finalisasi.
- Signing release membaca `keystore.properties` di root (tidak ada, di-ignore). Belum ada keystore
  khusus YouTube Neo. Debug memakai debug keystore.
- Build pertama butuh submodule (`git submodule update --init --recursive`), JDK 17, dan
  `platforms;android-34` di SDK.

### 5.10 Lain-lain

- `SmarterTubeVersion.parse("v0.1.0-alpha.1+st32.97")` valid (channel ALPHA, upstream base 32.97).
  Dengan belum adanya release di fork, update checker mengembalikan `UP_TO_DATE`.
- Hanya 1 teks hardcoded di layout `stmobile` (`Hello World!` pada layout kontrol TV yang dipakai ulang);
  string ponsel lain berada di `strings.xml`. Tidak ada `TODO/FIXME/HACK` di source `stmobile`.
- Unit test `stmobile` mencakup logika murni (versi/updater, cast, offline, live chat, mini-player,
  swipe, stats, settings search). Tidak ada instrumentation/UI test di repository.
- Lisensi MIT dipertahankan; atribusi ke SmartTube/yuliskov dan SmarterTube tetap perlu.

---

## 6. Evaluasi Struktur Kode untuk Pengembangan UI/UX Berikutnya

### 6.1 Dipertahankan

- **Mesin YouTube `MediaServiceCore`/`youtubeapi`** dan **ExoPlayer fork**: jangan disentuh kecuali
  sinkronisasi upstream atau bug playback.
- **Presenter `common`** (`BrowsePresenter`, `PlaybackPresenter`, `SearchPresenter`, `ChannelPresenter`,
  `SignInPresenter`, dll.): memisahkan logika dari view; UI baru cukup mengimplementasikan interface
  `BrowseView`, `PlaybackView`, dll.
- **ViewManager** dan `MobileApplication` sebagai titik routing dan default khusus ponsel.
- **Struktur source set `src/stmobile`** (terpisah dari `src/main`) — kunci agar perubahan UI besar
  tidak berbenturan dengan upstream TV.
- **Modul fitur mandiri**: `update/`, `notifications/`, `offline/`, `cast/`, `stats/` (dormant),
  `prefs/`, `base/` (`ImmersiveBars`, `SystemBarInsets`, `CutoutGuard`, `TextLinks`).
- **Kelompok pure logic yang sudah teruji** (`SmarterTubeVersion`, `ApkAssetSelector`,
  `MiniPlayerPolicy`, `NetworkResumePolicy`, `VerticalFullscreenPolicy`, `LiveChat*`, dll.).

### 6.2 Digunakan ulang

- `PlaybackActivity`/`PlaybackFragment` TV sebagai basis engine + kontrol; `MobilePlaybackFragment`
  menambah perilaku ponsel. Untuk desain pemutar ala YouTube, kontrol dan layout ponsel perlu
  dipisah lebih jelas dari lapisan TV (lihat 6.4).
- Dialog/setting engine (`AppDialogPresenter`, `PlaybackPresenter` action) untuk memilih kualitas,
  subtitle, kecepatan, playlist, komentar — tampilan bottom sheet ponsel sudah ada di
  `MobileAppDialogFragment`.
- `BrowsePresenter` untuk memuat seluruh section (Home, Shorts, Subscriptions, History, Playlist,
  Notifications) — bagian bawah (bottom navigation) YouTube dapat memetakan section/ feed yang sudah ada
  tanpa menulis ulang pengambilan data.
- `MobileChannelFragment` untuk tab channel; `MobileSearchFragment` untuk pencarian.

### 6.3 Diperbaiki sebelum/selama desain ulang

1. Nonaktifkan/sesuaikan workflow F-Droid dan metadata publikasi fork.
2. Bersihkan izin dan komponen exported yang tidak dipakai di ponsel.
3. Tambahkan state error/offline + retry yang jelas di Home/Search/Channel saat jaringan gagal.
4. Pecah `MobilePlaybackFragment` menjadi komponen terkontrol (mis. controller untuk
   gesture/shorts/chrome/panel) sebelum mengubah pemutar.
5. Jadikan branding (nama, teks, ikon, tema warna) sebagai resource terpusat
   (`strings.xml`, tema) agar penggantian ke YouTube Neo tidak tersebar di kode.
6. Tambahkan dukungan terjemahan (`values-xx`) bila diperlukan.

### 6.4 Perlu dirancang ulang untuk YouTube Android (Tahap 3–5)

- Navigasi utama: ganti drawer + toolbar saat ini dengan **bottom navigation Home / Shorts /
  Subscriptions / You** ala YouTube; siapkan wadah tab (ViewPager2/fragment) di level root.
- Home: top bar YouTube (logo, search, akun), filter chip, kartu video, Shorts shelf, susunan baris.
- Shorts: jadikan section/tab khusus, bukan hanya grid/section, dengan pemutar vertikal penuh.
- Subscriptions: feed channel/langganan, kelola channel.
- You: halaman akun (riwayat, playlist, video saya, video tersimpan, pengaturan).
- Player: kontrol, gesture, panel deskripsi/komentar, mini-player yang menyerupai YouTube.
- Channel & Search: penyesuaian tata letak header/tab/chip.

---

## 7. Evaluasi Sinkronisasi Upstream

### 7.1 Peta repository

| Repository | Peran | Status |
|---|---|---|
| `yuliskov/SmartTube` | Sumber utama (Android TV), basis engine | `master` terbaru `13de83189` ("bump 32.98", 16 Des 2026) |
| `CodeSculptor/SmarterTube` | Fork ponsel/tablet dari SmartTube (sumber langsung YouTube Neo) | `master` `c12e5e1ce` (`v1.0.1+st32.97`, 16 Des 2026) |
| `itsanewdawnnn/youtube-neo` | Fork YouTube Neo (origin) | `master` = SmarterTube + commit identitas Tahap 1 + perbaikan workflow Tahap 2 |
| `yuliskov/SharedModules`, `CodeSculptor/MediaServiceCore` | Submodule | `SharedModules` @`3ba376dd`; `MediaServiceCore` @`44fc95e3` (pin ke branch fork `search-filter-encoder`) |

### 7.2 Analisis perbedaan

- **Merge-base SmarterTube ↔ SmartTube:** `eba7645dd` (15 Des 2026, "chore: update MediaServiceCore").
- **SmartTube di depan merge-base:** 2 commit (`572a7d3d3` perbaikan `SplashPresenter` + update
  MediaServiceCore, `13de83189` bump 32.98). Jadi upstream TV hanya sedikit di depan.
- **SmarterTube di depan merge-base:** 475 commit di `master` (berisi commit fork, merge PR, dan merge
  upstream sebelumnya). Perubahan terhadap merge-base: 370 file, terdiri dari 268 file
  `stmobile`, 21 test `stmobile`, 19 file `common/src/main`, 7 file `smarttubetv/src/main`,
  `smarttubetv/build.gradle`, `common/build.gradle`, submodule `MediaServiceCore`, `README/PRIVACY`,
  `docs/.github/fdroid/fastlane/images`.
- **Perubahan `common/src/main`:** 19 file, +359/−27 baris — kait kecil untuk kebutuhan ponsel
  (perilaku dialog, error fixer, suggestions, sign-in retry, view manager, `Utils.isOffline`, dll.).
- **Integration point dengan upstream** (dari `docs/upstream-merge.md` dan diverifikasi):
  1. Blok flavor `stmobile` di `smarttubetv/build.gradle` (applicationId, versionCode/versionName,
     `matchingFallbacks`, targetSdk 34, pola nama APK).
  2. Blok flavor `stmobile` di `common/build.gradle`.
  3. `MainApplication.setupViewManager()` harus `protected`.
- **Perbedaan YouTube Neo terhadap SmarterTube:** 5 file identitas Tahap 1 (`smarttubetv/build.gradle`,
  `strings.xml` stmobile, `MediaNotificationService.java`, `InstallSourceTest.java`, `.gitignore`),
  dokumen `docs/STAGE_1_FOUNDATION.md`, `docs/AUDIT_TAHAP_2.md`, dan `.github/workflows/stmobile-validate.yml`.

### 7.3 Kemudahan dan risiko sinkronisasi

**Mudah:** perubahan upstream di `MediaServiceCore`, `common`, atau UI TV (`src/main`) umumnya tidak
menyentuh `src/stmobile`. Bot `upstream-sync.yml` di SmarterTube sudah mendeteksi commit
`yuliskov/SmartTube`, mencoba merge di branch `upstream-sync/<tanggal>`, membuka PR/issue, lalu
auto-merge jika `stmobile-validate` hijau.

**Risiko konflik:**
- Upstream mengubah interface view (`BrowseView`, `PlaybackView`, `SignInView`, `AppDialogView`) →
  semua `Mobile*` yang mengimplementasikannya harus diperbarui.
- Upstream mengubah signature di `common` yang dipakai kelas ponsel (mis. `MotherActivity`,
  `ViewManager`, `AppDialogPresenter`, `PlaybackPresenter`).
- Upstream mengubah `productFlavors`/`build.gradle` utama atau menghapus/mengganti nama Activity TV
  yang dirujuk manifest `stmobile` (`SplashActivity`, `PlaybackActivity`, `AddDeviceActivity`,
  `WebBrowserActivity`).
- `MediaServiceCore` di-pin ke fork SmarterTube (`search-filter-encoder`) dengan 3 commit khusus
  (encoder filter pencarian, retry token sign-in, retry daftar akun). Setiap upstream memperbarui
  submodule ini, pin harus di-merge manual.
- Bot auto-merge SmarterTube saat ini memakai `upstream-sync.yml` yang mengasumsikan repo
  CodeSculptor (secret `SYNC_PAT`, label, branch protection). Di fork YouTube Neo, workflow ini ada
  tetapi belum dikonfigurasi; auto-merge sebaiknya tidak diandalkan tanpa review.

### 7.4 Strategi pemeliharaan fork yang disarankan

1. Pertahankan `upstream` = `CodeSculptor/SmarterTube` (fetch-only, push sudah dinonaktifkan) sebagai
   sumber langsung; tambahkan remote fetch-only `smarttube` = `yuliskov/SmartTube` untuk melihat
   commit TV terbaru.
2. Jangan pernah mengedit `SharedModules`; untuk `MediaServiceCore`, hanya pertahankan pin fork yang
   sudah ada (atau bawa patch-nya ke upstream agar pin bisa dilepas).
3. Isolasi semua kode UI/UX baru di `smarttubetv/src/stmobile/` (dan `src/testStmobile/`). Hindari
   menambah perubahan di `common/` kecuali terpaksa; bila perlu, buat perubahan sekecil mungkin dan
   catat di daftar integration point.
4. Sinkronisasi berkala lewat branch khusus: `git fetch upstream && git checkout -b upstream-sync/st<versi> master && git merge upstream/master`,
   selesaikan konflik, build + uji, baru merge ke `master`. Jangan merge langsung ke `master`.
5. Jaga daftar integration point tetap 3 (+ patch `MediaServiceCore`). Perbarui workflow validasi
   setiap kali identitas aplikasi berubah (seperti perbaikan Tahap 2).
6. Nonaktifkan workflow khusus repo sumber (`fdroid-publish.yml`, `upstream-sync.yml`,
   `virustotal_scan.yml`, `stale.yml` bila perlu) atau sesuaikan sebelum dipakai di fork.
7. Untuk pekerjaan UI/UX besar (mis. bottom navigation), tambahkan layar baru di `stmobile` di atas
   presenter yang ada, bukan mengubah `src/main`; dengan begitu upstream sync tetap bersih.
8. Catat versi dasar upstream di setiap rilis YouTube Neo dengan format
   `v<versi-youtube-neo>[-channel]+st<versi-smarttube>` (parser `SmarterTubeVersion` sudah mendukung).

---

## 8. Verifikasi Build, Instal, Konten, dan Playback

### 8.1 Build dan unit test

```bash
export JAVA_HOME='C:\tools\jdk17'
export ANDROID_HOME='C:\Users\Administrator\AppData\Local\Android\Sdk'
export ANDROID_SDK_ROOT='C:\Users\Administrator\AppData\Local\Android\Sdk'
./gradlew :smarttubetv:assembleStmobileDebug --console=plain
./gradlew :smarttubetv:testStmobileDebugUnitTest --console=plain
```

- `assembleStmobileDebug`: **BUILD SUCCESSFUL** (exit 0). Output:
  `YouTubeNeo-v0.1.0-alpha.1-st32.97-{universal,arm64-v8a,armeabi-v7a,x86}.apk`.
- `testStmobileDebugUnitTest`: **BUILD SUCCESSFUL** (exit 0), **182 test lulus**, 0 gagal, 0 error,
  0 dilewati (21 file hasil test).

### 8.2 Emulator dan instalasi

- AVD `Small_Phone`: Android 9 (API 28), x86, 720×1280.
- Perintah: `emulator -avd Small_Phone -no-snapshot -no-boot-anim -no-audio -gpu swiftshader_indirect -dns-server 8.8.8.8,1.1.1.1`
- Instal: `adb install -r YouTubeNeo-v0.1.0-alpha.1-st32.97-x86.apk` → **Success**.
- Launch: `am start -W -n com.youtubeneo.app/com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity`
  → `Status: ok`, masuk `MobileBrowseActivity`, tidak ada crash.

### 8.3 Pemuatan konten YouTube

- Home menampilkan section **Music** ("Putih Manjadi Hitam", "Terbelah Jadi Dua"), **Top 20 music
  videos in your region**, **Rain + Feels**, lengkap dengan thumbnail, durasi, nama channel,
  jumlah penonton, dan avatar channel (screenshot `/c/tools/ytneo-home1.png`).
- Log menunjukkan respons HTTP 200 dari endpoint YouTube dan BotGuard/PoToken berjalan.

### 8.4 Playback

- Mengetuk kartu pertama membuka `MobilePlaybackActivity` dengan judul
  "Rayola Feat David Iztambul - Putih Manjadi Hitam (Official Music Video)", jumlah tayangan
  (894K views), channel "Rayola Official" (296K subscribers), tombol Subscribe/Share/Save/Queue,
  kartu Comments, daftar up-next, toolbar bottom (Home, Shorts, Subscriptions, Playlists, You).
- Frame video tampil di layar (screenshot `/c/tools/ytneo-play1.png`).
- Logcat: `ExoPlayerController: onPlayerStateChanged: STATE_READY`; decoder video
  `OMX.google.h264.decoder` format `1280x720 avc1.4D401F`, decoder audio `OMX.google.aac.decoder`;
  stream SABR terus menerima data, tanpa `FATAL EXCEPTION` / error playback.

---

## 9. Rekomendasi untuk Tahap Berikutnya

**P0 — sebelum publikasi/rilis apa pun**
1. Nonaktifkan atau sesuaikan workflow dan metadata F-Droid untuk fork.
2. Siapkan keystore rilis khusus YouTube Neo (di luar repo) dan dokumentasikan.
3. Tinjau nama/merek "YouTube Neo" untuk distribusi publik.
4. Bersihkan izin dan komponen exported yang tidak dipakai di ponsel.

**P1 — kebersihan kode dan stabilitas**
5. Tambahkan error state + retry pada Home/Search/Channel saat jaringan gagal.
6. Pecah `MobilePlaybackFragment` menjadi controller terpisah sebelum mengubah pemutar.
7. Pusatkan branding (string, tema, ikon) dalam resource.
8. Tambahkan uji regresi untuk alur yang akan diubah (navigasi bawah, Home, Shorts, Player).
9. Pertimbangkan upgrade toolchain (Gradle/AGP/Kotlin) sebagai pekerjaan terpisah.

**P2 — Tahap 3 (desain UI/UX YouTube Android)**
10. Rancang bottom navigation Home/Shorts/Subscriptions/You dan peta layar di atas presenter yang ada.
11. Tetapkan spesifikasi komponen, warna, tipografi, ikon, dan perilaku tiap layar sebelum implementasi.

---

## 10. Perubahan Selama Audit

| File | Perubahan | Alasan |
|---|---|---|
| `.github/workflows/stmobile-validate.yml` | Ganti pengecekan `applicationId` lama → `com.youtubeneo.app` | Validasi fork harus memeriksa identitas YouTube Neo |
| `docs/AUDIT_TAHAP_2.md` | Dokumen audit ini | Deliverable Tahap 2 |

Tidak ada perubahan pada kode aplikasi, UI, fitur, atau perilaku.
