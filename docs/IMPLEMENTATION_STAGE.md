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
