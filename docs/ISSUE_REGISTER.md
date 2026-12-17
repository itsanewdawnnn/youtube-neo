# Registri Error, Kendala, dan Keputusan Teknis — YouTube Neo

Dokumen ini mencatat seluruh error/kendala yang ditemukan sejak Tahap 1 sampai Tahap 3,
penyebabnya, solusi/perbaikan, dan status penyelesaiannya. Dokumen ini adalah rujukan tunggal;
detail teknis ada di [STAGE_1_FOUNDATION.md](STAGE_1_FOUNDATION.md) dan [AUDIT_TAHAP_2.md](AUDIT_TAHAP_2.md).

Status: **Selesai** (sudah diperbaiki/diverifikasi), **Mitigasi** (sudah dikurangi risikonya,
masih ada catatan), **Terbuka** (belum diperbaiki, ada rencana), **Diterima** (keputusan sadar,
tidak diperbaiki sekarang).

## 1. Kendala Lingkungan dan Build

| ID | Masalah | Penyebab | Solusi yang diterapkan | Status |
|---|---|---|---|---|
| E-01 | Home hanya menampilkan loading spinner, konten YouTube tidak termuat (emulator) | DNS emulator gagal: server DNS `10.0.2.3` tidak terjangkau; koneksi via IP berhasil, via nama host timeout. Bukan bug kode aplikasi | Jalankan emulator dengan `-dns-server 8.8.8.8,1.1.1.1`. Tidak ada perubahan kode. Diverifikasi: Home memuat konten, playback `STATE_READY` | **Selesai** |
| E-02 | Build gagal / tidak kompatibel dengan JDK default | `JAVA_HOME` sistem memakai Temurin 25, Gradle 7.5 + AGP 7.4.2 hanya mendukung sampai JDK 17/18 | Unduh Temurin 17.0.21.1 ke `C:\tools\jdk17`; set `JAVA_HOME` per perintah build (tidak mengubah sistem/repo) | **Selesai** |
| E-03 | SDK tidak punya `platforms/android-34` | SDK hanya berisi platform 32, 36, 36.1, 37; proyek memakai `compileSdkVersion = 34` | Pasang `platforms;android-34` (revisi 3, `platform-34-ext7_r03.zip` resmi) ke SDK | **Selesai** |
| E-04 | Build gagal karena modul `SharedModules`/`MediaServiceCore` kosong | Submodule Git belum diinisialisasi setelah clone | `git submodule update --init --recursive --depth 1` | **Selesai** |
| E-05 | Tidak bisa membuat fork lewat CLI | `gh` CLI tidak terpasang | Fork, rename repo, verifikasi via GitHub API memakai kredensial Git tersimpan (`credential.helper=manager`) | **Selesai** |
| E-06 | Perintah build terhenti di tengah jalan | Batas waktu tool terminal (5 menit) saat build pertama | Jalankan build di latar belakang dengan log file; build selesai `BUILD SUCCESSFUL` | **Selesai** |
| E-07 | Repo proyek berada di dalam repo Git induk (`itsanewdawnnn/web`) | Direktori proyek berada di dalam folder OneDrive yang juga repo Git | `youtube-neo` punya `.git` sendiri dan remote sendiri; jangan commit `youtube-neo` ke repo induk | **Mitigasi** (catatan tetap berlaku) |
| E-08 | Workflow validasi CI fork akan gagal | `.github/workflows/stmobile-validate.yml` masih mencari `applicationId "com.codesculptor.smartertube"` padahal sudah `com.youtubeneo.app` | Grep dan komentar diubah ke `com.youtubeneo.app` | **Selesai** |

## 2. Masalah Repository, Rilis, dan Identitas

| ID | Masalah | Penyebab | Solusi / Rencana | Status |
|---|---|---|---|---|
| E-09 | Workflow & metadata F-Droid akan gagal atau salah publikasi | `fdroid-publish.yml`, `fdroid/config.yml`, `fdroid/metadata/com.codesculptor.smartertube.yml`, `docs/index.html` masih milik SmarterTube (package lama, URL Pages lama, secret/keystore tidak ada di fork) | Nonaktifkan dulu workflow `fdroid-publish.yml` sebelum rilis; siapkan repo F-Droid khusus YouTube Neo bila diperlukan | **Terbuka** (P0 sebelum rilis) |
| E-10 | Branding lama tersisa | ±20 string UI di `stmobile/res/values/strings.xml` masih "SmarterTube" (About, update, notifikasi, share); ikon launcher, README, PRIVACY.md, fastlane, `release.ps1`, nama kelas `SmarterTubeVersion`, tema `Theme.SmarterTube.*` | Ganti string/ikon/teks branding pada tahap implementasi UI/UX (Fase 0 & Fase 5 rencana implementasi) | **Terbuka** (tahap UI/branding) |
| E-11 | Nama "YouTube Neo" memakai merek Google | Nama aplikasi memuat "YouTube" | Tinjau ulang sebelum distribusi publik; untuk pengembangan internal tidak menjadi blocker teknis | **Terbuka** (keputusan pemilik proyek) |
| E-12 | Cek update menampilkan "up to date" tanpa release | Endpoint update sudah diarahkan ke `itsanewdawnnn/youtube-neo`, tetapi fork belum punya release | Terima sampai release pertama dibuat; parser versi sudah mendukung format `v0.1.0-alpha.1+st32.97` | **Diterima** |
| E-13 | Statistik anonim tidak berfungsi | Endpoint `mobile_stats_endpoint` sengaja dikosongkan agar tidak mengirim data ke server SmarterTube | Biarkan nonaktif; aktifkan hanya dengan server sendiri + pembaruan PRIVACY.md | **Diterima** (keputusan) |
| E-14 | Signing rilis belum siap | Belum ada keystore khusus YouTube Neo; `keystore.properties` dan `*.jks` di-ignore; release build saat ini tanpa minify | Buat keystore baru khusus YouTube Neo di luar repo saat mulai rilis; aktifkan minify di tahap finalisasi | **Terbuka** (tahap rilis) |
| E-15 | Workflow `upstream-sync.yml` / `CI.yml` milik sumber | Mengandalkan secret (`SYNC_PAT`, `SIGNING_KEY`) dan branch protection repo SmarterTube; auto-merge tidak diandalkan di fork | Sinkronisasi upstream dilakukan manual lewat branch `upstream-sync/st<versi>`; workflow hanya referensi | **Diterima** (strategi manual) |
| E-16 | `MediaServiceCore` di-pin ke branch fork SmarterTube | 3 commit khusus (protobuf filter pencarian, retry token sign-in, retry daftar akun) belum ada di upstream | Pertahankan pin `.gitmodules`; merge upstream ke branch fork bila perlu; jangan lepas pin sebelum upstream punya ketiga commit | **Mitigasi** |

## 3. Masalah Keamanan dan Privasi

| ID | Masalah | Penyebab | Solusi / Rencana | Status |
|---|---|---|---|---|
| E-17 | Izin aplikasi berlebih | Manifest TV/leanback terbawa: `READ/WRITE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `RECEIVE_BOOT_COMPLETED`, `QUICKBOOT_POWERON`, izin EPG TV, `REQUEST_DELETE_PACKAGES` | Hapus izin yang tidak dipakai lewat `tools:node="remove"` di manifest `stmobile` setelah verifikasi fitur (rencana Fase 0/1 implementasi) | **Terbuka** |
| E-18 | Banyak komponen `exported="true"` warisan TV | Launcher TV, `RemoteControlReceiver`, `BackupReceiverActivity`, `VideoContentProvider`, `SearchableActivity`, `UpdateChannelsReceiver`, service WorkManager | Tinjau dan batasi komponen yang tidak diperlukan di ponsel | **Terbuka** |
| E-19 | `usesCleartextTraffic="true"` global | Konfigurasi manifest TV mengizinkan semua HTTP | Evaluasi `networkSecurityConfig` yang hanya mengizinkan cleartext untuk host lokal/proxy saat dibutuhkan | **Terbuka** |
| E-20 | WebView TV dengan JavaScript aktif masih terdaftar di ponsel | `MobileApplication.setupViewManager()` masih mendaftarkan `WebBrowserView` → `WebBrowserActivity` TV | Lepas pendaftaran komponen TV yang tidak dipakai (`WebBrowserView`, `AddDeviceActivity`) setelah dipastikan tidak ada fitur ponsel yang memakainya | **Terbuka** |
| E-21 | Token OAuth berisiko ikut backup | — | Sudah aman: `backup_rules.xml` dan `data_extraction_rules.xml` mengecualikan `global_prefs` (tempat token); login via Custom Tabs, bukan WebView | **Selesai** (terverifikasi) |
| E-22 | Keystore/password/credential di repo | — | `.gitignore` sudah melindungi `*.keystore`, `*.jks`, `.env*`, `keystore.properties`, `fdroid/keystore.p12`, `local.properties`; tidak ada rahasia di commit | **Selesai** (terverifikasi) |

## 4. Masalah UX, Kode, dan Kualitas

| ID | Masalah | Penyebab | Solusi / Rencana | Status |
|---|---|---|---|---|
| E-23 | Home tidak memberi pesan jelas saat jaringan/DNS gagal | Saat request menggantung, `MobileBrowseFragment` hanya menampilkan spinner; tidak ada timeout/error state khusus di UI | Rancang state "Tidak ada koneksi" + tombol Coba lagi pada tahap UI (lihat UI_UX_DESIGN §5.1) | **Terbuka** |
| E-24 | `MobilePlaybackFragment` sangat besar (2.821 baris) | Layout, gesture, Shorts, kontrol, live chat, komentar, panel digabung dalam satu kelas | Pecah menjadi controller/komponen terpisah sebelum mengubah pemutar (Fase 4 implementasi) | **Terbuka** |
| E-25 | UI hanya berbahasa Inggris | Hanya ada `values/`; belum ada `values-xx` untuk string ponsel | Tambahkan dukungan terjemahan setelah UI stabil | **Terbuka** |
| E-26 | Teks hardcoded `Hello World!` di layout TV yang dipakai ulang | `lb_playback_transport_controls_row.xml` (layout kontrol TV) | Ganti dengan resource string/placeholder saat merapikan kontrol pemutar | **Terbuka** (minor) |
| E-27 | Tidak ada instrumentation/UI test | Repo hanya punya 21 kelas unit test `stmobile` (182 test logika murni) | Tambahkan uji regresi untuk navigasi bawah, tab, dan pemutar per fase implementasi | **Terbuka** |
| E-28 | APK besar (31–44 MB) | `minifyEnabled`/`shrinkResources` mati; 4 ABI split | Optimasi ukuran pada tahap finalisasi rilis | **Terbuka** |
| E-29 | Toolchain/dependensi lama | Gradle 7.5, AGP 7.4.2, Kotlin 1.8.10, OkHttp 3.12.13, Gson 2.8.2, Glide 4.11.0, Conscrypt 2.5.3; dipertahankan untuk Android 4+ dan kompatibilitas upstream | Jadwalkan upgrade sebagai pekerjaan terpisah setelah UI/UX stabil | **Diterima** (sementara) |

## 5. Ringkasan Status

- **Selesai:** E-01, E-02, E-03, E-04, E-05, E-06, E-08, E-21, E-22.
- **Mitigasi:** E-07, E-16.
- **Diterima (keputusan sadar):** E-12, E-13, E-15, E-29.
- **Terbuka (rencana jelas):** E-09, E-10, E-11, E-14, E-17, E-18, E-19, E-20, E-23, E-24, E-25, E-26, E-27, E-28.

Tidak ada error kode aplikasi yang menghambat Home dan playback pada verifikasi Tahap 2.
Seluruh item **Terbuka** sudah dipetakan ke fase pada [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).
