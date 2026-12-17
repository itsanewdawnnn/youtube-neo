# Strategi Teknis dan Urutan Implementasi UI/UX YouTube Neo

Dokumen ini menerjemahkan [UI_UX_DESIGN.md](UI_UX_DESIGN.md) dan temuan
[AUDIT_TAHAP_2.md](AUDIT_TAHAP_2.md) menjadi rencana kerja bertahap. Item masalah mengacu pada
[ISSUE_REGISTER.md](ISSUE_REGISTER.md).

Prinsip: **tidak ada perubahan besar sekaligus**; setiap fase harus bisa dibangun, diuji, dan
dikembalikan (fallback) tanpa merusak engine, playback, atau sinkronisasi upstream.

---

## 1. Batasan dan Aturan Tetap

1. Semua kode UI baru di `smarttubetv/src/stmobile/`; tes di `smarttubetv/src/testStmobile/`.
2. Tidak mengubah `smarttubetv/src/main/` (TV), `common/`, `MediaServiceCore/`, `SharedModules/`.
   Integration point yang sudah ada dipertahankan:
   - blok flavor `stmobile` di `smarttubetv/build.gradle` (applicationId `com.youtubeneo.app`,
     versionCode/versionName, `matchingFallbacks`, `targetSdkVersion 34`, pola nama APK);
   - blok flavor `stmobile` di `common/build.gradle`;
   - `MainApplication.setupViewManager()` tetap `protected`;
   - pin `MediaServiceCore` ke branch fork `search-filter-encoder`.
3. Presenter dan mesin dipakai apa adanya: `BrowsePresenter`, `PlaybackPresenter`, `SearchPresenter`,
   `ChannelPresenter`, `SignInPresenter`, `PlaylistPresenter`, `MediaService`, ExoPlayer.
4. Tidak menghapus fitur: section lama (Music, Gaming, News, Sports, LIVE, Kids, Channels, History,
   Playlists, Notifications, Saved videos, Blocked channels, Playback queue, Play on TV, live chat,
   offline, pengaturan upstream, remote control) tetap dapat diakses sampai penggantinya terbukti.
5. Setiap fase: build debug lulus, unit test `stmobile` lulus, smoke test emulator tercatat.
6. Build memakai JDK 17 (`C:\tools\jdk17`), `ANDROID_HOME` SDK, dan emulator dengan
   `-dns-server 8.8.8.8,1.1.1.1` (lihat ISSUE_REGISTER E-01).

---

## 2. Fase dan Urutan Pengerjaan

### Fase 0 — Fondasi Desain dan Kebersihan (Tahap 4: Persiapan Fondasi Implementasi)

**Tujuan:** menyiapkan token, komponen dasar, dan perbaikan P0 tanpa mengubah navigasi.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Tambah token warna `yn_*` dan alias `mobile_*` (aksen merah) untuk Light/Dark/Pure black | `res/values/colors.xml`, `values-night/colors.xml`, `values-round-night/colors.xml` | UI_UX_DESIGN §2.1 |
| Tambah dimensi & style teks (`dimens.xml`, style `TextAppearance.Yn.*`) | `res/values/dimens.xml`, `res/values/styles.xml` (baru) | §2.2–2.3 |
| Buat ikon vektor baru (nav, top bar, aksi) | `res/drawable/ic_nav_*.xml`, `ic_topbar_*.xml`, `ic_action_*.xml` | §2.4 |
| Buat komponen dasar: `YnEmptyState`, `YnSkeleton`, `YnChip`, `YnActionPill`, `YnSheet` | layout + view helper di `mobile/ui/base/` atau `mobile/ui/components/` (baru) | §2.5 |
| Hapus izin TV berlebih dan komponen exported yang tidak dipakai di ponsel | `src/stmobile/AndroidManifest.xml` (`tools:node="remove"`), verifikasi manifest merge | E-17, E-18, E-20 |
| Nonaktifkan workflow F-Droid fork | `.github/workflows/fdroid-publish.yml` (hapus trigger / rename), perbarui `fdroid/README.md` | E-09 |
| Perbaiki teks hardcoded `Hello World!` | `res/layout/lb_playback_transport_controls_row.xml` → pakai string resource | E-26 |
| Siapkan feature flag internal | konstanta di `mobile/ui/base/MobileFeatureFlags.java` (baru) | §8 UI_UX_DESIGN |

**Dependensi:** tidak ada.
**Kriteria selesai:** build + 182+ unit test lulus; aplikasi tampil sama (kecuali aksen warna);
manifest terverifikasi tanpa izin/komponen yang dihapus; tidak ada crash Home/playback.

### Fase 1 — Shell Navigasi Utama

**Tujuan:** memasang bottom nav 5 item, top app bar, tab host, dan Create sheet; drawer tetap
tersedia sebagai jalur cadangan.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Layout & controller bottom nav (Home, Shorts, Create, Subscriptions, You) | `res/layout/mobile_bottom_nav.xml`, `mobile/ui/nav/MobileBottomNav.java` (baru), drawable state aktif | UI_UX_DESIGN §4.1–4.5 |
| Tab host di root (hide/show fragment atau ViewPager2) + back stack | `MobileBrowseActivity.java`, `mobile_browse_activity.xml` | §3 |
| Top app bar bersama (logo/back, cast, notifications, search, avatar) | `res/layout/mobile_top_app_bar.xml`, `mobile/ui/base/MobileTopAppBar.java` (baru) | §4.1 |
| Tab sementara: Home memakai `MobileBrowseFragment` yang ada; tab lain placeholder + navigasi ke section/aktivitas lama | `mobile/ui/tabs/` (baru) | §7 |
| Create bottom sheet (4 opsi belum tersedia + info) | `res/layout/sheet_create.xml`, `mobile/ui/create/CreateSheet.java` (baru) | §4.3 |
| Buka akses sekunder (Music, Gaming, News, Sports, LIVE, Kids, Channels, History, Playlists, Notifications, Saved, Blocked) dari You/Settings/drawer cadangan | `MobileBrowseFragment.java`, `MobileSettingsRows.java` | §3 |
| Test logika tab/back stack | `src/testStmobile/.../MobileNavPolicyTest.java` (baru) | E-27 |

**Dependensi:** Fase 0 (token + ikon + komponen dasar).
**Kriteria selesai:** bottom nav berfungsi untuk pindah 5 item; Create membuka sheet; Home tetap
memuat konten dan playback tetap jalan; Back dari tab kembali ke Home; semua section lama masih
bisa dibuka; build + test lulus.

### Fase 2 — Tab Home, Shorts, Subscriptions

**Tujuan:** mengisi tiga tab utama dengan pengalaman YouTube.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Home: top app bar, chips kategori (Music/Gaming/News/Sports/LIVE dari section yang ada), kartu video baru (`YnVideoCard`), shelf Shorts, View all, pull-to-refresh, skeleton/empty/error | `MobileBrowseFragment.java`, `VideoCardAdapter.java`, `ShelfAdapter.java`, `mobile_video_card.xml`, `mobile_shelf.xml`, `mobile_browse_fragment.xml` | UI_UX_DESIGN §4.1, E-23 |
| Shorts tab: pindahkan jalur Shorts (`TYPE_SHORTS`) ke tab, pager vertikal, rail aksi, bottom nav global; lepas ketergantungan `mobile_shorts_nav_bar` internal | `MobilePlaybackFragment.java` (mode Shorts), `fragment_playback.xml` | §4.2 |
| Subscriptions tab: feed `TYPE_SUBSCRIPTIONS`, baris avatar channel (`TYPE_CHANNELS`), empty state belum login | `mobile/ui/tabs/SubscriptionsTabFragment.java` (baru), `MobileBrowseFragment.java` | §4.4 |
| Perbaikan state jaringan: `YnEmptyState` + tombol Coba lagi saat offline/DNS gagal | `MobileBrowseFragment.java` / tab baru | E-23 |

**Dependensi:** Fase 1 (shell + bottom nav).
**Kriteria selesai:** Home menampilkan kartu YouTube + chips + Shorts shelf; tab Shorts memutar dan
swipe antar-Short; Subscriptions memuat feed/langganan atau state sign-in; error jaringan menampilkan
pesan + retry; playback normal dan mini-player/PiP tidak berubah; build + test lulus.

### Fase 3 — Tab You, Profile, History, Playlists, Downloads, Notifications, Settings

**Tujuan:** memindahkan isi drawer lama ke tab You dan melengkapi halaman turunan.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Tab You: header profil, pintasan (History, Playlists, Your videos, Downloads), daftar menu (View channel, Notifications, Settings, Help & About, Sign out) | `mobile/ui/tabs/YouTabFragment.java`, `mobile_you_fragment.xml` (baru) | UI_UX_DESIGN §4.5 |
| Profile/Akun: avatar, nama, ganti/kelola akun, sign in/out | `mobile/ui/account/MobileProfileActivity.java` (baru), reuse `AccountSelectionPresenter`, `AccountSettingsPresenter`, `MobileSignInActivity` | §4.15 |
| History: layar daftar riwayat + hapus | `mobile/ui/history/MobileHistoryActivity.java` (baru), reuse adapter | §4.12 |
| Playlist detail: header + daftar + Putar semua/Acak + menu item | `mobile/ui/playlist/MobilePlaylistActivity.java`, `MobilePlaylistAdapter.java` (baru), reuse `UpNextRowAdapter`/`mobile_up_next_row.xml` | §4.11 |
| Downloads: perbarui header, pemakaian ruang, status worker, empty state | `MobileOfflineActivity.java`, `mobile_offline_activity.xml`, `mobile_offline_row.xml` | §4.13 |
| Notifications: layar/section bergaya YouTube dari `MobileNotificationPrefs.getHistory()` | `mobile/ui/notifications/MobileNotificationsActivity.java` (baru) atau section `TYPE_NOTIFICATIONS` | §4.14 |
| Settings: top bar baru, grup yang ada dipertahankan, pencarian, picker/sheet konsisten | `MobileSettingsActivity.java`, `MobileSettingsRows.java`, `mobile_settings_activity.xml`, layout item | §4.16 |
| About: judul/teks/tautan YouTube Neo | `MobileAboutActivity.java`, `strings.xml` | E-10 |

**Dependensi:** Fase 1 (tab You), Fase 0 (komponen visual).
**Kriteria selesai:** semua section lama dapat diakses dari You/layar turunan; History/Playlist/
Downloads/Notifications terbuka dan menampilkan data; Settings tetap berfungsi (tema, player style,
notifikasi, search setting); build + test lulus.

### Fase 4 — Video Detail/Player, Comments, Channel

**Tujuan:** menyempurnakan pengalaman menonton ala YouTube tanpa mengganti engine.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Pecah `MobilePlaybackFragment` menjadi controller: panel detail, Shorts, chrome/kontrol, sheets (pemindahan method, bukan tulis ulang) | `mobile/ui/playback/PlayerDetailController.java`, `PlayerShortsController.java`, `PlayerChromeController.java`, `PlayerSheets.java` (baru) + `MobilePlaybackFragment.java` | E-24, UI_UX_DESIGN §7 |
| Video detail portrait: judul, info, action pills (like/dislike/share/save/queue/more), baris channel + Subscribe/Bell, preview comments, chapters, up-next, deskripsi expand | `fragment_playback.xml`, `mobile_video_title_row` dsb., `ModernPlayerChrome.java`, `ModernSeekBar.java` | §4.7 |
| Player landscape: overlay kontrol, auto-hide, gesture, kualitas/subtitle/audio/kecepatan/offline/Play on TV | `ModernPlayerChrome.java`, `MobilePlaybackActivity.java`, `MobileAppDialogFragment` | §4.8 |
| Comments: sheet YouTube-style (header jumlah, sort, item, indent balasan, banner read-only) | `MobileCommentsAdapter.java`, `mobile_comment_item.xml`, `MobileAppDialogFragment.java` | §4.9 |
| Channel: header/banner, tab Home + Videos/Shorts/Live/Playlists, indikator tab, sort chips, search in-channel, grid responsif | `MobileChannelFragment.java`, `mobile_channel_fragment.xml`, `ChannelTabsAdapter.java`, `mobile_channel_tab_page.xml` | §4.10 |
| Mini-player menyesuaikan posisi di atas bottom nav | `MiniPlayerBar.java`, `mobile_mini_player.xml` | §7 |

**Dependensi:** Fase 0–2 (komponen visual, tab Shorts).
**Kriteria selesai:** checklist pemutar lulus di emulator/perangkat: putar, pause, seek, rotasi,
fullscreen, PiP, mini-player, background audio, Shorts swipe, kualitas, subtitle, kecepatan,
komentar, playlist; Channel semua tab/chips/search berfungsi; build + test lulus.

### Fase 5 — Responsivitas, Aksesibilitas, Branding, Lokalisasi

**Tujuan:** menyelesaikan landscape ponsel, tablet, state, aksesibilitas, dan identitas.

| Pekerjaan | File utama | Terkait |
|---|---|---|
| Landscape ponsel untuk layar konten (hapus kunci portrait bertahap, kolom grid landscape) | `src/stmobile/AndroidManifest.xml`, `MobileActivity.java`, `values-land/*`, adapter | UI_UX_DESIGN §6.2 |
| Tablet: lebar konten maksimal, 3–4 kolom, bottom nav/panel player | `values-sw600dp/*`, `values-sw600dp-land/*`, layout | §6.3 |
| Skeleton, empty, error, retry di semua layar; aksesibilitas `contentDescription`, target 48dp, TalkBack | layout + activity/fragment | §5 |
| Branding: string "SmarterTube" → "YouTube Neo", ikon launcher, About, PRIVACY/README sinkron dengan implementasi | `strings.xml`, `mipmap-*`, `drawable/ic_launcher_*`, `docs/` | E-10, E-11 |
| Terjemahan string ponsel (bila disepakati) | `values-xx/strings.xml` | E-25 |
| Evaluasi cleartext/WebView TV (E-19/E-20) dan dokumentasikan keputusan | manifest, `MobileApplication.java` | E-19, E-20 |

**Dependensi:** Fase 2–4.
**Kriteria selesai:** rotasi portrait/landscape berjalan di ponsel & tablet; Light/Dark/Pure black
konsisten; tidak ada teks/ikon SmarterTube di UI ponsel; aksesibilitas dasar lulus; build + test lulus.

### Fase 6 — Verifikasi, Regresi, Optimasi, Finalisasi

**Tujuan:** memastikan seluruh perubahan stabil sebelum rilis.

| Pekerjaan | Terkait |
|---|---|
| Hapus feature flag dan jalur drawer lama yang sudah tergantikan | UI_UX_DESIGN §8 |
| Tambah/rafini unit test & uji regresi alur utama | E-27 |
| Uji perangkat/emulator: API 28, API 34+, tablet, offline, login | Audit §8 |
| Optimasi ukuran APK (minify/shrink) dan performa scroll/start | E-28 |
| Keystore rilis khusus YouTube Neo (di luar repo) + dokumentasi rilis | E-14 |
| Perbarui seluruh dokumen (STATUS, ISSUE_REGISTER, UI_UX_DESIGN, README/PRIVACY) | — |

**Kriteria selesai:** seluruh kriteria Tahap 5 terpenuhi, APK debug & rilis terbangun, tidak ada
regresi kritis, dokumentasi konsisten.

---

## 3. Matriks Ketergantungan

```text
Fase 0 (token, ikon, komponen, P0)
   └─► Fase 1 (bottom nav, top bar, tab host, Create sheet)
          ├─► Fase 2 (Home, Shorts, Subscriptions)
          │      └─► Fase 4 (Player, Comments, Channel)
          └─► Fase 3 (You, Profile, History, Playlist, Downloads, Notifications, Settings)
                 └─► Fase 4
                        └─► Fase 5 (responsif, aksesibilitas, branding, lokalisasi)
                               └─► Fase 6 (regresi, optimasi, rilis)
```

Fase 2 dan Fase 3 dapat dikerjakan paralel setelah Fase 1 selesai, asalkan tidak mengubah file yang
sama pada saat bersamaan (`MobileBrowseFragment` dipakai keduanya). Fase 4 menunggu shell tab dan
komponen visual stabil.

---

## 4. Peta Masalah → Fase

| ID | Masalah | Fase |
|---|---|---|
| E-09 | Workflow/metadata F-Droid lama | Fase 0 |
| E-10 | Branding lama (string/ikon/dokumen) | Fase 0 (persiapan) + Fase 5 |
| E-11 | Nama "YouTube" (merek) | Fase 5 (keputusan pemilik) |
| E-14 | Keystore & signing rilis | Fase 6 |
| E-17 | Izin berlebih | Fase 0 |
| E-18 | Komponen exported TV | Fase 0 |
| E-19 | Cleartext global | Fase 5 (evaluasi) |
| E-20 | WebView TV di ponsel | Fase 5 (evaluasi) |
| E-23 | Tidak ada error/retry jaringan | Fase 2 |
| E-24 | `MobilePlaybackFragment` monolitik | Fase 4 |
| E-25 | Belum ada terjemahan | Fase 5 |
| E-26 | Teks `Hello World!` | Fase 0 |
| E-27 | Belum ada UI test/regresi | Fase 1–6 |
| E-28 | Ukuran APK | Fase 6 |

---

## 5. Perintah Verifikasi Standar per Fase

```bash
cd D:/OneDrive/web/other/microg/youtube-neo
export JAVA_HOME='C:\tools\jdk17'
export ANDROID_HOME='C:\Users\Administrator\AppData\Local\Android\Sdk'
export ANDROID_SDK_ROOT='C:\Users\Administrator\AppData\Local\Android\Sdk'

./gradlew :smarttubetv:assembleStmobileDebug --console=plain
./gradlew :smarttubetv:testStmobileDebugUnitTest --console=plain

# Emulator (DNS eksplisit wajib untuk lingkungan ini)
emulator -avd Small_Phone -no-snapshot -no-boot-anim -no-audio \
  -gpu swiftshader_indirect -dns-server 8.8.8.8,1.1.1.1
adb install -r smarttubetv/build/outputs/apk/stmobile/debug/YouTubeNeo-*-x86.apk
adb shell am start -W -n com.youtubeneo.app/com.liskovsoft.smartyoutubetv2.tv.ui.main.SplashActivity
```

Checklist smoke test minimum tiap fase:
1. Home memuat konten (bukan spinner tanpa akhir).
2. Pindah kelima item bottom nav; Create membuka sheet.
3. Putar video; pause/seek; rotasi landscape; kembali (mini-player/Back).
4. Shorts swipe; Subscriptions; You → Settings/Downloads/History/Playlist.
5. Light/Dark/Pure black; tidak ada crash di logcat (`FATAL EXCEPTION` kosong).

---

## 6. Status

Catatan aktual: [IMPLEMENTATION_STAGE.md](IMPLEMENTATION_STAGE.md).

| Fase | Status | Keterangan |
|---|---|---|
| Fase 0 — Fondasi desain & kebersihan | **Selesai sebagian** | Token `yn_*`, aksen merah, ikon baru, style komponen, teks `Hello World!` diperbaiki, 3 izin dihapus. Belum: menghapus workflow F-Droid, string/branding penuh, komponen skeleton/empty bersama. |
| Fase 1 — Shell navigasi utama | **Selesai (inti)** | Bottom nav 5 item, top app bar, tab host, Create sheet, subhalaman section, Back, state restore. |
| Fase 2 — Home, Shorts, Subscriptions | **Selesai sebagian** | Home + chip kategori + kartu gaya YouTube; tab Shorts langsung membuka pemutar Shorts layar penuh (E-33); Subscriptions memakai empty state sign-in. |
| Fase 3 — You, Profile, History, Playlist, Downloads, Notifications, Settings | **Selesai sebagian** | You tab + History/Playlists/Notifications via section; Downloads/Settings/Accounts/About via layar lama. Layar khusus belum dibuat. |
| Fase 4 — Video Detail/Player, Comments, Channel | **Selesai sebagian (mulai)** | Bottom nav pemutar sudah selaras dengan shell (E-32), mini-player pindah di atas bottom nav (E-34); pemecahan `MobilePlaybackFragment`, komentar, dan channel belum diubah. |
| Fase 5 — Responsif, aksesibilitas, branding, lokalisasi | **Belum selesai** | Light/Dark sudah diuji; landscape ponsel/tablet, aksesibilitas, ikon, dokumen, terjemahan belum. |
| Fase 6 — Verifikasi, regresi, optimasi, rilis | **Belum dimulai** | Perlu instrumentation/UI test, uji perangkat, minify, keystore rilis. |

Rancangan, pemetaan kode, strategi, dan urutan tetap di
[UI_UX_DESIGN.md](UI_UX_DESIGN.md) dan dokumen ini.
