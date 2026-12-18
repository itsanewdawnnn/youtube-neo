# Catatan Implementasi YouTube Neo (Tahap Implementasi Pertama)

Tanggal: 17 Desember 2026
Dasar: [AUDIT_TAHAP_2.md](AUDIT_TAHAP_2.md), [ISSUE_REGISTER.md](ISSUE_REGISTER.md),
[UI_UX_DESIGN.md](UI_UX_DESIGN.md), [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).
Lingkungan: JDK 17 (`C:\tools\jdk17`), Android SDK 34, AVD `Small_Phone` (API 28, x86),
APK debug `YouTubeNeo-v0.1.0-alpha.1+st32.97-x86.apk`, emulator dengan
`-dns-server 8.8.8.8,1.1.1.1`.

Dokumen ini mencatat perubahan source code, keputusan teknis, error yang ditemukan, hasil build
dan uji, serta status fitur aktual. Rencana lengkap tetap di
[IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).

---

## 1. Ringkasan per Tahapan yang Diminta

| Tahap | Status | Keterangan |
|---|---|---|
| 1. Fondasi UI/UX + navigasi bawah | **Selesai (inti)** | Token warna `yn_*`, aksen merah `#FF0000`, style chip/bottom nav, ikon baru, top app bar, bottom nav 5 item, Create sheet, tab host. |
| 2. Halaman Utama (Home, Shorts, Subscriptions, You) | **Selesai sebagian** | Home/Shorts/Subscriptions memakai `BrowsePresenter` + `MobileBrowseFragment`; You tab baru (`YouTabFragment`). Tab Shorts kini langsung membuka pemutar Shorts layar penuh (batch pemutar). |
| 3. Halaman Konten (Search, Channel, Video Detail, Player) | **Selesai sebagian** | Halaman lama tetap dipakai. Batch pemutar: bottom nav di dalam pemutar diselaraskan dengan shell, mini-player di atas bottom nav. Refactor `MobilePlaybackFragment` (Fase 4 rencana) belum dilakukan. |
| 4. Fitur Interaksi (Comments, Playlist, History, Downloads) | **Selesai sebagian** | Comments/Playlist lama dipertahankan; History, Playlists, Downloads dibuka dari tab You melalui section/aktivitas yang ada. |
| 5. Halaman Pendukung (Notifications, Profile, Settings) | **Selesai sebagian** | Notifications sebagai subhalaman; Profile = header You + dialog Accounts yang ada; Settings/About lama dipertahankan dan terbuka dari You. |
| 6. Integrasi dengan engine/API/playback | **Selesai (jalur inti)** | Semua tab memakai presenter/engine yang sama; tidak ada perubahan `common/`, `MediaServiceCore/`, `src/main`. |
| 7. Preservasi fitur | **Terjaga** | Presenter, ExoPlayer, section lama, SponsorBlock/DeArrow/Return YouTube Dislike (entri di Settings) tidak dihapus. |
| 8. Penyempurnaan | **Sebagian** | Light/Dark berfungsi; sebagian izin dihapus; optimasi ukuran APK, tablet/landscape, terjemahan, dan aksesibilitas belum dikerjakan. |

---

## 2. Perubahan Source Code

Semua perubahan berada di `smarttubetv/src/stmobile/` (tidak ada perubahan pada modul inti).

### 2.1 Baru

| File | Isi |
|---|---|
| `java/.../mobile/ui/you/YouTabFragment.java` | Tab You: header akun (avatar/nama/email), sign in / Accounts, pintasan History, Playlists, Your videos, Downloads, menu Notifications/Subscriptions/Settings/Manage accounts/About, dan baris Explore (Music, Gaming, News, Sports, Live, Trending, Kids, Movies). |
| `res/layout/mobile_you_row.xml` | Layout tab You (meski namanya `row`, isinya seluruh layar ScrollView). |
| `res/values/yn_styles.xml` | Style komponen: `YnSheetRow`, `YnShortcut`, `YnMenuRow`, `YnDivider`. |
| `res/drawable/ic_yn_*.xml` | Ikon nav/top bar/aksi: `create`, `shorts`, `back`, `bell`, `chevron`, `history`, `download`, `video`. |
| `res/drawable/bg_yn_chip.xml`, `bg_yn_chip_selected.xml` | Latar chip kategori (tidak terpilih / terpilih). |

### 2.2 Diubah

| File | Perubahan |
|---|---|
| `res/layout/mobile_browse_activity.xml` | Root baru: `FrameLayout` → top app bar + container fragmen + bottom nav 5 item + overlay Create sheet. Overlay dibuat sejajar (bukan di dalam LinearLayout vertikal) agar tidak menggeser bottom nav. |
| `res/layout/mobile_browse_fragment.xml` | Drawer dan toolbar lama dihapus. `section_list` menjadi baris chip kategori horizontal; `content_list`, `swipe_refresh`, `progress_bar`, `empty_container` dipertahankan. |
| `res/layout/mobile_section_item.xml` | Menjadi chip 36dp (ikon disembunyikan di adapter; chip teks saja seperti YouTube). |
| `res/layout/mobile_video_card.xml` | Judul kartu 15sp bold, metadata 12sp. |
| `res/layout/lb_playback_transport_controls_row.xml` | Teks hardcoded `Hello World!` diganti `@string/yn_hello_world` (E-26). |
| `res/values/colors.xml`, `values-night/colors.xml`, `values-round-night/colors.xml` | Aksen `brand_accent` `#FFB300` → `#FF0000`; `brand_accent_on` putih; token `yn_*` (`yn_accent`, `yn_background`, `yn_surface`, `yn_text_primary/secondary`, `yn_chip_selected`, `yn_nav_selected/unselected`); `mobile_surface` light `#F9F9F9`; alias `mobile_*` dipertahankan. |
| `res/values/strings.xml` | String baru `yn_*` untuk tab, Create sheet, You, Explore, subhalaman; branding About diubah ke YouTube Neo (E-10 sebagian). |
| `java/.../ui/browse/MobileBrowseActivity.java` | Shell baru: top app bar (logo/judul, Back, Search, Notifications, avatar akun), bottom nav (Home, Shorts, Create, Subscriptions, You), host fragmen Browse/You, Create sheet, subhalaman section, penanganan Back, simpan/pulihkan state tab, avatar Glide. |
| `java/.../ui/browse/MobileBrowseFragment.java` | Drawer, toolbar, swipe-to-open-drawer dihapus; chip kategori horizontal; `setChipsVisible()`, `showSection(int)`, `applyPendingSection()`, guard `mSelectedSectionId` agar tidak memuat section dua kali; `updateBadge()` meneruskan refresh avatar ke activity. |
| `java/.../ui/browse/SectionAdapter.java` | Dukungan `indexOfId`; tampilan chip (background terpilih, warna teks, ikon disembunyikan); pemotongan tinggi baris dihapus. |
| `AndroidManifest.xml` (stmobile) | `tools:node="remove"` untuk `RECORD_AUDIO`, `CHANGE_WIFI_MULTICAST_STATE`, dan `${applicationId}.ACCESS_VIDEO_DATA` (E-17 sebagian). |

### 2.3 Tidak Diubah

`common/`, `MediaServiceCore/`, `smarttubetv/src/main/` (TV), `SharedModules/`, `smarttubetv/build.gradle`,
`common/build.gradle`, integration point di `MainApplication`. Presenter, ExoPlayer, UI pemutar,
komentar, pencarian, channel, pengaturan, dan penyimpanan offline memakai kode yang sudah ada.

### 2.4 Batch Pemutar dan Halaman Konten (Tahap 3)

Semua perubahan tetap di `smarttubetv/src/stmobile/`.

| File | Perubahan |
|---|---|
| `res/layout/fragment_playback.xml` | `mobile_shorts_nav_bar` diganti menjadi 5 item yang sama dengan shell: Home, Shorts, Create, Subscriptions, You; ikon `ic_shorts_nav_home`, `ic_yn_shorts`, `ic_yn_create`, `ic_shorts_nav_subs`, `ic_shorts_nav_you`; label `yn_tab_*`; ID ikon/label ditambah untuk pewarnaan item aktif. Item Playlists lama diganti Create. |
| `java/.../ui/playback/MobilePlaybackFragment.java` | Listener nav pemutar: Home/Shorts/Create/Subscriptions memanggil `MobileBrowseActivity.requestTab()/requestCreateSheet()/requestSubpage()` lalu menutup atau meminimalkan pemutar; You membuka profile sheet. Shorts aktif tidak memuat ulang; menutup sheet yang terbuka. `updateShortsNavSelection()` mewarnai Shorts saat mode Shorts (Create selalu putih). Sheet History/Playlists meminta subhalaman You di shell. |
| `java/.../ui/browse/MobileBrowseFragment.java` | `openShortsFeed()` memuat `TYPE_SHORTS` dan membuka Short pertama lewat jalur klik kartu yang sama; `cancelShortsFeed()` membatalkan permintaan; guard `alreadySelected` kini mempertahankan adapter yang sudah ada (tidak mengosongkannya). |
| `java/.../ui/browse/MobileBrowseActivity.java` | Permintaan satu-kali dari pemutar (`requestTab`, `requestCreateSheet`, `requestSubpage`) diproses di `onResume`; tab Shorts memanggil `openShortsFeed()`; `miniPlayerHost()` mengembalikan host mini-player. |
| `java/.../ui/browse/VideoCardAdapter.java` | Tambah `getFirst()` untuk mengambil Short pertama. |
| `java/.../ui/miniplayer/MiniPlayerBar.java` | Tambah `attach(activity, host)`; bila host diberikan, bar dipasang di host itu (di atas bottom nav). Mode lama tetap dipakai layar lain. |
| `java/.../ui/base/MobileActivity.java` | Tambah hook `miniPlayerHost()` (default null) dan memakai overload `MiniPlayerBar.attach(this, miniPlayerHost())`. |
| `res/layout/mobile_browse_activity.xml` | Tambah `yn_mini_player_host` antara konten tab dan garis/bottom nav. |

---

## 3. Keputusan Teknis

1. **Satu host Browse, banyak section.** Home, Shorts, dan Subscriptions tidak membuat
   presenter baru. Bottom nav memanggil `showSection(MediaGroup.TYPE_*)`; bila section belum ada
   di daftar aktif, `BrowsePresenter.selectSection()` mengaktifkannya sementara lalu
   `MobileBrowseFragment` memilihnya.
2. **You sebagai fragmen terpisah.** `MobileBrowseFragment` dan `YouTabFragment` ada bersamaan di
   container yang sama dan ditampilkan/disembunyikan dengan `show()/hide()`. Presenter tetap
   memegang tampilan Browse; posisi scroll dan state tidak hilang saat pindah ke You.
3. **Subhalaman tanpa activity baru.** History, Playlists, Notifications, Music, Gaming, News,
   Sports, Live, Trending, Kids, Movies dibuka di fragmen Browse dengan judul + tombol Back di top
   bar. Bottom nav tetap terlihat.
4. **Satu panggilan muat per section.** `selectSection()` melewati `onSectionFocused()` bila id
   section sama dengan yang terakhir dipilih. Ini mencegah dua request beruntun (yang pertama
   diinterupsi) saat shell memulihkan tab.
5. **Fallback guest mengikuti presenter.** Saat pengguna belum login dan riwayat lokal kosong,
   tab Home menampilkan section Music (bukan Home kosong dengan pesan sign-in), sama seperti
   logika boot `BrowsePresenter`.
6. **Create sheet jujur.** Engine tidak punya API upload/live/post. Empat baris Create menampilkan
   toast "belum tersedia" dan menutup sheet; tidak ada tombol dekoratif tanpa aksi.
7. **Mini-player di atas bottom nav.** `MiniPlayerBar` tetap membungkus konten aktivitas untuk layar lain; shell Browse memberikan host (`yn_mini_player_host`) di antara konten dan bottom nav sehingga bar mengambil ruang di atas navigasi (E-34).
8. **Navigasi pemutar lewat permintaan satu-kali.** Pemutar tidak membuat ulang shell. Ia menyimpan permintaan tab/sheet/subhalaman di field statis `MobileBrowseActivity`, lalu menutup (Shorts) atau meminimalkan (video reguler) pemutar. Saat shell `onResume`, permintaan diterapkan sekali. You di pemutar tetap membuka profile sheet.
9. **Tab Shorts = pemutar layar penuh.** Ask `openShortsFeed()` memakai section `TYPE_SHORTS` yang sudah ada dan membuka video pertama lewat `onVideoItemSelected/onVideoItemClicked`; pembukaan ditunda sampai data tiba, lalu dibatalkan bila pengguna memilih tab/aksi lain. Grid Shorts tetap menjadi fallback saat pemutar ditutup.
10. **Tidak ada perubahan komentar/channel/engine.** Batch ini hanya menyentuh pemutar portable (layout nav, listener, posisi mini-player) dan alur tab Shorts.

---

## 4. Error yang Ditemukan dan Diperbaiki Selama Implementasi

| ID | Masalah | Penyebab | Solusi | Status |
|---|---|---|---|---|
| E-30 | Tab Home menampilkan pesan "Watch videos you liked..." + SIGN IN setelah aplikasi dimulai ulang | Shell memanggil `showSection(Home)` saat fragmen sudah memuat Home hasil restore → dua request `getHome` beruntun; request pertama diinterupsi, hasil akhirnya error saat tampilan kosong dan pengguna belum login | Guard `mSelectedSectionId` di `MobileBrowseFragment`; fallback Home → Music untuk guest tanpa riwayat di `MobileBrowseActivity.homeSectionId()` | **Selesai** (diuji restart + verifikasi log satu request) |
| E-31 | Create sheet menggeser bottom nav ke atas dan bagian bawah sheet terpotong | Overlay sheet diletakkan sebagai anak terakhir `LinearLayout` vertikal root | Root diubah menjadi `FrameLayout`; LinearLayout konten dan overlay sheet menjadi saudara sejajar | **Selesai** (diuji visual) |
| E-38 | Pemutar Shorts terbuka otomatis saat pengguna sudah membuka Create/tab lain ketika Shorts masih dimuat | Flag `mOpenShortsOnLoad` tetap aktif | `cancelShortsFeed()` dipanggil saat Create/subhalaman/tab non-Shorts dipilih; auto-open hanya jalan bila fragmen terlihat | **Selesai** (diuji emulator) |
| E-39 | Menekan tab Shorts lagi saat sudah di tab Shorts mengosongkan grid tanpa memuat ulang | `setupContentForType()` selalu mengganti adapter sebelum cek `alreadySelected` | Adapter dipertahankan untuk section yang sama; scroll ke atas; tidak ada muat ulang (guard E-30 tetap) | **Selesai** (diuji emulator) |

---

## 5. Hasil Build dan Pengujian

### 5.1 Build dan Unit Test

- `./gradlew :smarttubetv:assembleStmobileDebug` → **BUILD SUCCESSFUL**.
- `./gradlew :smarttubetv:testStmobileDebugUnitTest` → **182 test, 0 gagal, 0 error** (21 kelas).
- APK terpasang dengan `adb install -r` (pembaruan di atas build sebelumnya berhasil).

### 5.2 Pengujian Batch Pemutar di Emulator (AVD `Small_Phone`, API 28, x86)

Build ulang setelah perbaikan E-38/E-39: `assembleStmobileDebug` **BUILD SUCCESSFUL**,
`testStmobileDebugUnitTest` lulus (182 test, 0 gagal). APK dipasang dengan `adb install -r`.

| Pengujian | Hasil | Bukti yang diamati |
|---|---|---|
| Tab Shorts dari shell | Berfungsi | Tab Shorts memuat `TYPE_SHORTS` lalu otomatis membuka `MobilePlaybackActivity` mode Shorts layar penuh; video Short terputar; action rail + info bar + back tampil. |
| Bottom nav di pemutar Shorts | Berfungsi | Urutan Home, Shorts, Create, Subscriptions, You sama dengan shell; ikon dan label sama; Create di tengah; tidak ada item Playlists lama. |
| Nav pemutar → Home | Berfungsi | Menutup pemutar Shorts dan kembali ke shell dengan tab Home aktif dan feed tampil. |
| Nav pemutar → Subscriptions | Berfungsi | Menutup pemutar Shorts; shell menampilkan judul "Subscriptions" dan empty state sign-in; tab Subscriptions aktif. |
| Nav pemutar → Create | Berfungsi | Menutup pemutar, kembali ke Home, dan membuka Create sheet di shell; bottom nav tidak bergeser. |
| Nav pemutar → You | Berfungsi | Profile sheet tampil di atas nav pemutar; menekan Shorts (tab aktif) menutup sheet tanpa keluar pemutar. |
| Create saat Shorts masih dimuat | Berfungsi (setelah perbaikan E-38) | Create sheet tetap di shell; pemutar Shorts tidak terbuka di belakang sheet. |
| Mini-player (video reguler, Back) | Berfungsi | Video diputar dari kartu Home, Back meminimalkan (`MiniPlayer: ... -> minimise`), shell Home kembali, bar mini-player tampil di antara konten dan bottom nav (di atas nav). |
| Logcat selama pengujian | Bersih dari crash | `AndroidRuntime:E` kosong; tidak ada ANR. |

### 5.3 Pengujian di Emulator untuk Shell dan Tab (batch pertama, AVD `Small_Phone`, API 28, x86)

| Pengujian | Hasil | Bukti yang diamati |
|---|---|---|
| Cold start / splash → shell | Berfungsi | `MobileBrowseActivity` menjadi activity aktif; tidak ada `FATAL EXCEPTION`. |
| Bottom nav Home / Shorts / Subscriptions / You | Berfungsi | Perpindahan tab menampilkan konten/layar yang benar; warna item aktif berubah. |
| Home (guest, riwayat kosong) | Berfungsi | Section Music dimuat (shelves "Top 20 music videos in your region", "New releases"), chip Music/Channels/Subscriptions/History tampil; "View all" ada; pull-to-refresh tersedia. |
| Home kembali dari tab lain / restart | Berfungsi (setelah perbaikan E-30) | Konten Music tampil lagi; satu request `getHome` di log; tidak ada SignInError palsu. |
| Tab Shorts | Berfungsi terbatas | Grid Shorts termuat setelah beberapa detik (spinner saat memuat). Belum otomatis membuka pemutar Shorts layar penuh. |
| Tab Subscriptions (belum login) | Berfungsi terbatas | Empty state "See the latest..." + tombol SIGN IN dari presenter. |
| Tombol Create | Berfungsi sebagai informasi | Sheet penuh tampil (judul, 4 opsi, catatan); opsi menampilkan toast belum tersedia; scrim/Back menutup. |
| Tab You | Berfungsi | Header "Not signed in / Sign in to YouTube", 4 pintasan, menu, daftar Explore. |
| You → History | Berfungsi | Subhalaman History dengan tombol Back memuat daftar video yang pernah ditonton. |
| You → Playlists | Berfungsi (sesuai status login) | Menampilkan permintaan sign-in karena belum login. |
| You → Downloads | Berfungsi | Layar "Saved videos" lama terbuka (pemakaian ruang, opsi Wi-Fi, empty state). |
| You → Notifications / ikon lonceng | Berfungsi | Subhalaman Notifications kosong (belum login) dengan Back. |
| You → Manage accounts | Berfungsi | Dialog/layar Accounts lama terbuka (Sign in, opsi akun). |
| You → Settings | Berfungsi | Layar Settings lama terbuka; pencarian dan grup PLAYBACK terlihat (Player style, Player, Subtitles, Swipe gestures, Hold for 2x speed, Mini-player, SponsorBlock, DeArrow). |
| Video playback (dari kartu Home) | Berfungsi | `MobilePlaybackActivity` terbuka, video diputar, panel detail portrait tampil; tidak ada crash. |
| Light Mode / Dark Mode (system night no/yes) | Berfungsi | Tema terang dan gelap mengikuti perubahan; top bar, chip, kartu, bottom nav terbaca. |
| Create sheet + rotasi/bottom nav | Berfungsi (portrait) | Bottom nav tidak bergeser saat sheet terbuka. |
| Logcat selama pengujian | Bersih dari crash | `AndroidRuntime:E` kosong; tidak ada ANR. |

### 5.4 Belum Diverifikasi pada Tahap Ini

- Perangkat fisik (tidak tersedia).
- Login akun dan alur sign-in lengkap; sinkronisasi akun setelah login.
- Rotasi landscape dan tablet (hanya portrait ponsel yang diuji).
- Komentar dibuka dari pemutar, kontrol pemutar landscape, PiP, Shorts swipe layar penuh, sheet History/Playlists dari pemutar (kode diarahkan ke subhalaman shell, belum diuji visual).
- Pencarian, Channel, Playlist detail, dan About secara visual setelah perubahan string/token (kode tidak diubah selain string/tema).
- Aktivasi runtime SponsorBlock, DeArrow, Return YouTube Dislike (entri Settings terlihat; engine tidak diubah).
- Build release, signing, minify, update APK dari rilis.

### 5.5 Pengujian fitur yang sebelumnya belum diverifikasi (18 Desember 2026)

Build dan unit test lulus (`assembleStmobileDebug`, `testStmobileDebugUnitTest` 182 tes, 0 gagal). APK x86 dipasang di AVD `Small_Phone` (API 28).

| Pengujian | Hasil | Bukti yang diamati |
|---|---|---|
| Login / sign-in | Alur berjalan | Kode `VYR BQS VSVW` ditampilkan; tombol CONTINUE IN BROWSER membuka WebView Google; tidak ada `FATAL EXCEPTION`. Login tidak diselesaikan karena tidak ada akun Google. |
| Modern chrome (player style Modern) | Berfungsi | `modernChrome=true` pada pemutar reguler; tap video menampilkan overlay modern; tombol more membuka sheet aksi. |
| Pengunduhan offline sampai selesai | Belum selesai | Entry point `OfflineDownloads.saveWithNotice` tersedia di modern chrome; pemicu UI dan verifikasi download selesai belum diuji karena keterbatasan interaksi emulator. |
| Cast | Belum diuji | Tombol cast teridentifikasi di top bar (`yn_btn_cast`); tidak ada perangkat cast. |
| Notifikasi latar | Belum diuji | Tidak ada notifikasi yang muncul selama pengujian. |

---

## 6. Status Fitur Aktual

| Fitur | Status | Keterangan |
|---|---|---|
| Bottom navigation 5 item | **Berfungsi** | Home, Shorts, Create, Subscriptions, You; Back dari tab lain kembali ke Home. |
| Top app bar (Search, Notifications, Account) | **Berfungsi** | Search memakai `SearchPresenter.startSearch`; bell membuka subhalaman Notifications; avatar membuka pemilih akun, tekan lama membuka Accounts. |
| Home feed + chip kategori | **Berfungsi** | Untuk guest tanpa riwayat menampilkan Music sebagai fallback presenter. |
| Shorts | **Berfungsi (terbatas)** | Tab Shorts langsung membuka pemutar Shorts layar penuh pada Short pertama; swipe/tombol next sudah ada di pemutar (belum diuji ulang); bila pemutar ditutup, grid Shorts tetap tampil sebagai fallback. |
| Subscriptions | **Terbatas** | Feed butuh login; saat belum login tampil ajakan SIGN IN. |
| Create | **Terbatas** | Sheet informasional; unggah/live/post/Short belum didukung engine. |
| You / Profile | **Berfungsi sebagian** | Header akun + dialog Accounts; belum ada layar Profile khusus. |
| History | **Berfungsi sebagian** | Subhalaman section; untuk guest hanya riwayat lokal. |
| Playlists / Your videos | **Terbatas** | Membuka section yang ada; butuh login untuk data akun. |
| Downloads (Saved videos) | **Berfungsi** | Memakai layar offline yang ada; penyimpanan video belum diuji ulang. |
| Notifications | **Berfungsi sebagian** | Subhalaman section; kosong saat belum login. |
| Settings / About | **Berfungsi** | Layar lama dipertahankan; teks About sudah YouTube Neo. |
| Search / Channel / Comments | **Berfungsi (kode lama, tidak diubah)** | Belum diuji ulang visual pada tahap ini. |
| Video playback portrait | **Berfungsi** | Diuji dari Home; engine dan pemutar tidak diubah. |
| Bottom nav pemutar + Shorts tab | **Berfungsi** | Nav pemutar selaras dengan shell; Home/Shorts/Create/Subscriptions/You berfungsi; You membuka profile sheet. |
| Mini-player | **Berfungsi** | Tampil di atas bottom nav setelah Back pada video reguler; tombol buka/tutup/play tetap dari kode lama. |
| Player landscape, PiP, Shorts swipe | **Belum diuji ulang** | Kode tidak diubah; perlu verifikasi lanjutan. |
| SponsorBlock, DeArrow, Return YouTube Dislike | **Dipertahankan** | Tidak ada perubahan engine; entri Settings terlihat. Perlu uji fungsi di pemutar. |
| Light/Dark/Pure black | **Berfungsi (Light/Dark diuji)** | Pure black memakai resource `values-round-night` (aksen ikut merah); belum diuji visual. |
| Izin aplikasi | **Mitigasi** | 3 izin dihapus; `READ/WRITE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `RECEIVE_BOOT_COMPLETED`, `QUICKBOOT_POWERON`, `ACTION_MANAGE_OVERLAY_PERMISSION` dari library masih ada (E-17). |
| Branding | **Sebagian** | Nama app, About, string `yn_*` sudah YouTube Neo; 9 string `SmarterTube`, ikon launcher, tema `Theme.SmarterTube.*`, README/PRIVACY belum diubah (E-10/E-35). |
| Optimasi APK/performa | **Belum** | Minify/shrink belum diaktifkan; belum ada pengukuran performa formal. |

---

## 7. Keterbatasan dan Pekerjaan Berikutnya

1. **Shorts tab:** setelah pemutar Shorts ditutup dengan Back, shell menampilkan grid Shorts (fallback), bukan Home. Menekan tab Shorts lagi membuka pemutar Shorts kembali.
2. **Nav pemutar di video reguler:** nav hanya tampil di strip portrait; item Shorts memindahkan ke tab Shorts shell lalu membuka pemutar Shorts. You di pemutar membuka profile sheet, bukan tab You penuh.
3. **Layar khusus (E-37):** Profile, Playlist detail, History dengan header/hapus, dan Notifications bergaya YouTube belum dibuat sebagai activity/komponen baru; saat ini memakai section atau dialog lama.
4. **Pemutar (E-24, Fase 4):** pemecahan `MobilePlaybackFragment` dan penyempurnaan UI komentar/channel belum dikerjakan.
5. **Responsif & tablet:** landscape ponsel masih dikunci portrait untuk layar konten; layout tablet belum diuji.
6. **Branding & rilis (E-09, E-10, E-11, E-14, E-28):** workflow F-Droid, ikon, dokumen, keystore, dan optimasi APK.
7. **Pengujian (E-27):** belum ada instrumentation/UI test untuk navigasi baru; 182 unit test lama tetap lulus.

---

## 8. Batch 18 Desember 2026 — Background Audio-Only, Pengaturan Sederhana, UI Pemutar

### 8.1 Background audio-only (tanpa PiP, tanpa Service/player baru)

- **Engine:** `ExoPlayerController` menyimpan `DefaultTrackSelector` dan flag `mVideoTrackEnabled`.
  `setVideoTrackEnabled(false)` memanggil `setParameters(buildUponParameters().setRendererDisabled(TrackSelectorManager.RENDERER_INDEX_VIDEO, true))`
  sehingga renderer video dinonaktifkan pada player yang sama; parameter dan override track lain tetap
  dipertahankan. `true` mengaktifkan kembali renderer video. Method idempotent (tidak memanggil
  `setParameters` bila nilai sama) dan dipanggil ulang di `setTrackSelector`.
- **Lifecycle:** `MobilePlaybackFragment.onStop()` memanggil `setVideoTrackEnabled(false)` dan
  `onStart()` memanggil `setVideoTrackEnabled(true)`; keduanya dilewati saat PiP.
  `PlaybackFragment.setVideoTrackEnabled` meneruskan ke controller. Tidak ada PiP, Service,
  MediaSession, atau instance player baru.
- **Bukti emulator (Small_Phone, API 28, x86; logcat):**
  - Home ditekan saat video berjalan: `ExoPlayerController: Video track disabled (audio only)`
    diikuti `onTracksChanged`; log `DefaultSabrChunkSource: Load media chunk: track=1` hanya untuk
    audio (itag 140, `audio_fmt`), tidak ada permintaan track video setelah transisi.
  - MediaSession tetap `state=3` (PLAYING) dan notifikasi media menampilkan judul serta kontrol
    prev/pause/next.
  - Kembali lewat notifikasi: `Video track enabled` → `onTracksChanged` → buffering singkat →
    STATE_READY; posisi berlanjut (bukan restart), video tampil kembali.
  - Kondisi pause: state tetap `state=2` saat Home dan setelah kembali (tidak auto-play).
  - Rotasi saat pemutar terbuka: tidak ada crash/restart, posisi dan state PLAYING berlanjut.
  - Toggle berulang hanya menghasilkan satu log enabled/disabled per transisi (idempotent).

### 8.2 Pengaturan pemutar untuk pengguna awam

- `HQDialogController.sSimplified` (statis, di-set `true` di `MobileApplication.onCreate`):
  di ponsel, aksi Playback settings kini membuka dialog sederhana
  `SimplePlaybackSettings.showPlaybackSettingsDialog` (lihat 8.6); kategori teknis lama (Video
  formats, Audio formats, Audio language, Video presets, buffer, zoom, network engine, audio
  delay, pitch) tidak lagi ditampilkan di ponsel. Kategori Auto Frame Rate tidak ditambahkan
  saat mode sederhana (`AutoFrameRateController.addUiOptions`).
- Sheet gerigi (`ModernPlayerChrome.openActionsSheet`) disusun ulang menjadi Quality, Playback
  speed, Captions, Sleep timer, More (lihat 8.6).
- Label `playback_settings` di-override menjadi "Playback settings".

### 8.3 Tombol, ikon, navigasi, splash

- Tombol Like/Dislike portrait memakai ikon + jumlah (bukan emoji teks), tint mengikuti state.
- Tombol Create dihapus dari bottom nav shell dan pemutar; tersisa 4 item sama lebar
  (Home, Shorts, Subscriptions, You). Ikon/string Create yang tidak terpakai dihapus.
- Splash logo diubah dari kotak amber menjadi logo tabung merah dengan segitiga putih, sesuai
  ikon launcher foreground.
- Diuji visual: screenshot Home, pemutar portrait, kontrol pemutar, sheet gerigi, Playback
  Settings, notifikasi media, splash cold start, dan rotasi.

### 8.4 File yang disentuh batch ini

- `common/.../exoplayer/controller/ExoPlayerController.java` — toggle renderer video.
- `common/.../playback/controllers/HQDialogController.java` — flag `sSimplified`.
- `common/.../playback/controllers/AutoFrameRateController.java` — lewati kategori AFR di mode sederhana.
- `smarttubetv/src/main/.../ui/playback/PlaybackFragment.java` — delegasi `setVideoTrackEnabled`.
- `smarttubetv/src/stmobile/.../ui/playback/MobilePlaybackFragment.java` — lifecycle audio-only,
  hapus Create, tombol like/dislike.
- `smarttubetv/src/stmobile/.../ui/browse/MobileBrowseActivity.java`, layout `mobile_browse_activity.xml`,
  `fragment_playback.xml` — hapus Create, 4 item nav.
- `smarttubetv/src/stmobile/.../ui/playback/ModernPlayerChrome.java` — sheet gerigi sederhana.
- `smarttubetv/src/stmobile/.../ui/main/MobileApplication.java` — aktifkan mode sederhana.
- `smarttubetv/src/stmobile/res/values/strings.xml`, `yn_styles.xml`, `drawable/splash_logo.xml`,
  serta penghapusan ikon Create/Post/Live yang tidak terpakai.
- `docs/UI_UX_DESIGN.md`, `docs/IMPLEMENTATION_STAGE.md`.

### 8.5 Keterbatasan batch ini

- Verifikasi audio aktual tidak bisa didengar di emulator headless (`-no-audio`); kesinambungan
  audio diverifikasi dari log chunk audio, state MediaSession, dan posisi playback.
- Kontrol lock screen dan perangkat fisik belum diuji terpisah pada batch ini.
- Tombol Like/Dislike pada akun belum login memunculkan toast/permintaan sign-in; perubahan state
  like terverifikasi dari sisi UI/kode, bukan pada akun yang login.

### 8.6 Penyempurnaan menu pemutar ala YouTube (18 Desember 2026, lanjutan)

- **Player settings (gerigi):** baris Quality, Playback speed, Captions, Sleep timer, More; tiap
  baris menampilkan nilai saat ini (Auto/480p, Normal/1.25x, Off/English, Off/30 min/End of video).
  More berisi Playback settings, Audio track (hanya bila ada >1 bahasa), Save offline, Play on TV,
  App settings. Ikon dan layout baris sheet ditambah kolom nilai.
- **Quality:** dialog `Quality` berisi Auto (recommended), Higher picture quality, Data saver, dan
  Advanced. Pemilihan format dilakukan otomatis: Auto memakai format default perangkat; Higher
  memilih resolusi tertinggi yang didukung; Data saver membatasi ke <=480p dengan codec yang
  didukung perangkat; Advanced menampilkan daftar resolusi yang tersedia (tanpa label codec).
  Pilihan disimpan di `PlayerData.mVideoQualityMode` dan format video, lalu diterapkan ke player.
- **Playback settings:** dialog sederhana berisi Autoplay next video (memetakan
  `PLAYBACK_MODE_ALL`/`PLAYBACK_MODE_PAUSE`), Zoom to fill screen (`RESIZE_MODE_FIT_BOTH` aktif,
  `RESIZE_MODE_DEFAULT` nonaktif, langsung diterapkan ke player), dan Double-tap to seek
  (5/10/15/20/30/60 detik ke `PlayerData.seekIncrementMs`). Dipakai dari More dan menggantikan
  entri upstream "Player" di Settings.
- **Sleep timer:** pilihan Off, 10/15/20/30/45 menit, 1 hour, End of video. Nilai dikodekan di
  `PlayerData.sleepTimerHours` (positif = jam, -1 = akhir video) dengan timestamp perubahan;
  hitungan dimulai saat dipilih dan tidak di-reset oleh tombol/engine init pada mode ponsel.
  Saat habis, playback dijeda dan timer kembali Off. End of video menghentikan video di akhir
  tanpa autoplay lanjut. Mengubah pilihan yang sama memulai ulang hitungan.
- **Captions:** pada mode ponsel dialog lama (dua folder + style/size/position) diganti satu daftar
  bahasa plus Off, dengan penanda auto-generated; memilih track langsung menutup dialog. Judul
  memakai "Captions".
- **Playback speed:** daftar sederhana 0.25x-2x dengan label Normal/Nx; slider sheet menampilkan
  judul "Playback speed" satu kali di atas slider.
- **Bottom sheet:** `MobileAppDialogFragment` kini memakai `MaxHeightRecyclerView` (batas 65%
  tinggi layar) dan `SHEET_MAX_ROWS=10`, sehingga daftar Sleep timer (8 baris) dan Advanced
  (6+ baris) tetap berupa bottom sheet dan bisa di-scroll, bukan layar penuh.
- **Settings:** grup Playback kini berisi Player style, Playback settings, Captions, Swipe
  gestures, Hold for 2x speed, Mini-player, SponsorBlock, DeArrow. Pencarian Settings mengenali
  opsi di Playback settings (diuji: "autoplay" menemukan "Autoplay next video / Playback settings").
- **Bukti emulator (Small_Phone, API 28, x86):** sheet gerigi dan nilainya tampil; Quality ->
  Advanced menampilkan daftar resolusi bottom sheet; memilih 480p menutup dialog dan nilai Quality
  menjadi 480p; Sleep timer bisa di-scroll sampai End of video dan nilai gerigi menjadi End of
  video; Playback speed tampil tanpa judul ganda; Captions menampilkan Off (video uji tanpa track);
  Playback settings dari More dan dari Settings tampil sama; Double-tap to seek diubah ke 15
  seconds dan nilai tersimpan; slot Zoom to fill screen dapat diubah; pencarian Settings
  menemukan Autoplay next video; Back dari Playback settings kembali ke pemutar.
- **File disentuh:** `common/.../utils/SimplePlaybackSettings.java` (baru),
  `common/.../prefs/PlayerData.java`, `common/.../exoplayer/selector/ExoFormatItem.java`,
  `common/.../utils/AppDialogUtil.java`, `common/.../playback/controllers/HQDialogController.java`,
  `VideoStateController.java`, `VideoLoaderController.java`, `PlayerUIController.java`,
  `common/src/main/res/values/strings.xml`, `smarttubetv/src/stmobile/.../playback/ModernPlayerChrome.java`,
  `.../browse/MobileSettingsRows.java`, `MobileSettingsActivity.java`,
  `.../dialogs/MobileAppDialogAdapter.java`, `MobileAppDialogFragment.java`,
  `MaxHeightRecyclerView.java` (baru), layout `mobile_modern_sheet_row.xml`,
  `mobile_app_dialog_fragment.xml`, `res/values/ids.xml`, `strings.xml`,
  `res/drawable/ic_yn_timer.xml` (baru), `docs/UI_UX_DESIGN.md`, `docs/IMPLEMENTATION_STAGE.md`.
- **Keterbatasan yang belum diverifikasi runtime:** timer 10-60 menit tidak ditunggu habis;
  End of video tidak diuji pada video yang benar-benar tamat; Captions dengan track bahasa
  tersedia tidak diuji pada video uji; perilaku Zoom to fill screen di landscape dan pemilihan
  Higher picture quality/Data saver tidak diverifikasi frame-by-frame (hanya UI, format yang
  dipilih, dan nilai tersimpan).

### 8.7 Audit penyelarasan UI dengan YouTube Android (18 Desember 2026)

- **Ikon launcher:** `ic_launcher_foreground.xml` memakai geometri ikon play resmi YouTube
  (viewBox 28,57 x 20, merah `#FF0033`, segitiga putih) yang diskalakan ke kanvas adaptive 108dp;
  seluruh `mipmap-*/ic_launcher.png` dan `ic_launcher_round.png` (mdpi-xxxhdpi) dibuat ulang dari
  ikon Google Play resmi, termasuk versi bulat bermasker lingkaran.
- **Logo header:** `ic_brand_logo.xml` diganti dari kotak merah buatan tangan menjadi ikon play
  resmi YouTube (rasio 28,57:20); ukuran header 26 x 18,2dp, margin kiri 16dp, jarak ke teks 6dp.
  Teks "YouTube Neo" tetap dipertahankan.
- **Konsistensi You di Shorts:** tap You pada bottom nav Shorts kini memanggil
  `MobileBrowseActivity.requestTab(TAB_YOU)` dan membuka tab You shell, sama seperti Home dan
  Subscriptions. Sheet profil kustom Shorts (`mobile_shorts_profile_sheet`, scrim, baris emoji)
  dihapus.
- **Bottom nav:** ikon Home/Subscriptions/You memakai outline saat tidak aktif dan filled saat
  aktif di shell maupun Shorts; label dan ikon mengikuti token warna tema; avatar akun dimuat juga
  di nav Shorts; latar nav Shorts memakai `bg_shorts_nav` (latar + divider yang sama dengan shell).
- **Player video biasa:** bottom nav dalam pemutar hanya tampil di Shorts; video biasa portrait
  tidak lagi menampilkan bottom nav, sesuai YouTube.
- **Ikon aksi Shorts:** like/dislike/komentar diganti ke gaya outline (dislike dicerminkan dari
  like); ikon channel tetap memakai avatar channel saat metadata tersedia.
- **Tombol back/clear:** layar Settings dan Channel memakai ikon panah `ic_yn_back` (bukan teks
  "←"); tombol clear search Settings/Channel memakai `ic_yn_close`; ikon search/bell Channel
  memakai `ic_yn_search`/`ic_yn_bell`; judul toolbar Settings/Channel 20sp.
- **Ikon You:** baris Subscriptions dan Settings memakai ikon outline
  (`ic_shorts_nav_subs_outline`, `ic_yn_settings_outline`).
- **Dead code dihapus:** sheet "Save to playlist" Shorts yang tidak pernah dipanggil
  (`openShortsPlaylistSheet`, `populateShortsPlaylistRows`, `capShortsPlaylistScrollHeight`,
  field/aksi terkait, layout baris playlist Shorts), `requestSubpage` dan field subpage
  pada `PendingNav`, tiga drawable tak terpakai (saved, hamburger, shorts nav), serta string
  tak terpakai `mobile_nav_you`, `mobile_account_default`, `mobile_my_channel`,
  `mobile_no_playlists`.
- **Bukti emulator (Small_Phone, API 28, x86):** ikon launcher tampil di app drawer; header Home
  menampilkan ikon play resmi + "YouTube Neo"; bottom nav Home/You memakai ikon outline/filled;
  Shorts menampilkan action rail outline dan nav dengan latar/divider shell; tap You di Shorts
  membuka halaman You; video biasa portrait tidak menampilkan bottom nav; Settings dan Channel
  menampilkan ikon back panah; tidak ada `FATAL EXCEPTION` di logcat.
- **Keterbatasan yang belum diverifikasi:** akun login (avatar di nav Shorts) belum diuji karena
  emulator dalam keadaan signed out; tampilan light theme belum diuji ulang; Home masih berupa
  shelf horizontal (belum feed vertikal penuh); Create tetap dihapus atas keputusan pemilik.
- **File disentuh:** `MobileBrowseActivity.java`, `MobilePlaybackFragment.java`,
  `res/layout/mobile_browse_activity.xml`, `fragment_playback.xml`, `mobile_channel_fragment.xml`,
  `mobile_settings_activity.xml`, `mobile_you_row.xml`, `res/drawable/ic_brand_logo.xml`,
  `ic_launcher_foreground.xml`, `ic_shorts_like.xml`, `ic_shorts_dislike.xml`,
  `ic_shorts_comments.xml`, `ic_shorts_nav_home_outline.xml` (baru),
  `ic_shorts_nav_subs_outline.xml` (baru), `ic_shorts_nav_you_outline.xml` (baru),
  `ic_yn_settings_outline.xml` (baru), `bg_shorts_nav.xml` (baru), `mipmap-*/ic_launcher*.png`,
  `res/values/strings.xml`, `docs/UI_UX_DESIGN.md`, `docs/KNOWN_ISSUES.md`,
  `docs/IMPLEMENTATION_STAGE.md`.

## 9. Audit dan Pembersihan Source Code (18 Desember 2026)

Ruang lingkup: `smarttubetv/src/stmobile` dan perubahan `common` milik YouTube Neo. Pembersihan tidak mengubah perilaku aplikasi.

- **Dead code:** menghapus import tak terpakai di `MobileBrowseActivity`, `MobileBrowseFragment`, `MobileChannelFragment`, `MobileApplication`, `MobilePlaybackFragment`; menghapus `MobileBrowseFragment.showEmptyMessage`, `ModernPlayerChrome.isEverydaySetting`, `CastPrefs.screenName`, `CastPrefs.screenId`, `CastPrefs.forgetScreen`, `CastPrefs.saveScreen` beserta pemanggilannya; menghapus `shortsNavIcon` di `MobilePlaybackFragment` dan memakai `MobileBrowseActivity.navIcon` yang sama.
- **Resource tak terpakai:** menghapus token warna `yn_on_accent`, `yn_background`, `yn_surface`, `yn_text_primary`, `yn_text_secondary`, `mobile_primary_dark`, `mobile_drawer_selected`; dimens `mobile_section_row_height`, `mobile_drawer_width` (termasuk override tablet); 21 string drawer/About/Explore/akun yang tidak direferensikan; 10 ID layout yang tidak dipakai; serta empat berkas log crash di root aplikasi.
- **Dipertahankan dengan alasan:** `lb_playback_controls_padding_bottom` dipakai kode Leanback; `yn_hello_world` dipakai layout kontrol yang dioverride; resource `main`/TV dan dependensi Gradle tidak dihapus karena dipakai flavor TV atau sinkronisasi upstream; `SimplePlaybackSettings` dan string `simple_playback_*` dipakai fitur pengaturan pemutar; seluruh layar TV yang masih dirutekan `MobileApplication` dipertahankan.
- **Duplikasi:** hanya `navIcon`/`shortsNavIcon` yang digabung karena identik. Duplikasi kecil lain (`stopSwipeRefresh`, `prefs`, `pendingIntentFlags`, `clear`) sengaja dipertahankan agar tidak menambah abstraksi atau mengubah kelas.
- **Dokumen:** token warna, jumlah item navigasi, daftar ikon, dan status drawer/Explore di `docs/UI_UX_DESIGN.md` diselaraskan dengan kode. Bagian 1-7 di dokumen ini adalah catatan historis; status terbaru ada di bagian 8 dan 9.
- **Validasi:** `:smarttubetv:assembleStmobileDebug` lulus; `:smarttubetv:testStmobileDebugUnitTest` lulus 182 tes (0 gagal, 0 error, 21 kelas); `periksa-dokumen.mjs` 73 temuan (baseline 75). Android Lint menemukan 57 error dan 500 warning, sebagian besar dari manifest/resource TV dan library (`MissingLeanbackLauncher`, `UnusedResources` main); lint tidak dijadikan gerbang karena error manifest androidTest/library merupakan masalah lama di luar perubahan ini.
- **Emulator (Small_Phone, API 28, x86):** build terpasang dan diluncurkan; Home memuat feed; tab You, Settings, Downloads, Notifications, Search, video biasa (status siap), dan Shorts (status siap) terbuka tanpa `FATAL EXCEPTION`. Yang belum diverifikasi ulang: login, pengunduhan offline sampai selesai, notifikasi latar, dan cast.
