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
| 2. Halaman Utama (Home, Shorts, Subscriptions, You) | **Selesai sebagian** | Home/Shorts/Subscriptions memakai `BrowsePresenter` + `MobileBrowseFragment`; You tab baru (`YouTabFragment`) dengan header akun, pintasan, menu, dan baris Explore. |
| 3. Halaman Konten (Search, Channel, Video Detail, Player) | **Belum diubah** | Halaman lama tetap dipakai dan masih berfungsi; hanya terdampak token warna/ukuran kartu. Refactor pemutar (Fase 4 rencana) belum dilakukan. |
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
7. **Mini-player tidak diubah.** `MiniPlayerBar` tetap membungkus konten aktivitas; posisinya
   berada di bawah bottom nav (lihat E-34).

---

## 4. Error yang Ditemukan dan Diperbaiki Selama Implementasi

| ID | Masalah | Penyebab | Solusi | Status |
|---|---|---|---|---|
| E-30 | Tab Home menampilkan pesan "Watch videos you liked..." + SIGN IN setelah aplikasi dimulai ulang | Shell memanggil `showSection(Home)` saat fragmen sudah memuat Home hasil restore → dua request `getHome` beruntun; request pertama diinterupsi, hasil akhirnya error saat tampilan kosong dan pengguna belum login | Guard `mSelectedSectionId` di `MobileBrowseFragment`; fallback Home → Music untuk guest tanpa riwayat di `MobileBrowseActivity.homeSectionId()` | **Selesai** (diuji restart + verifikasi log satu request) |
| E-31 | Create sheet menggeser bottom nav ke atas dan bagian bawah sheet terpotong | Overlay sheet diletakkan sebagai anak terakhir `LinearLayout` vertikal root | Root diubah menjadi `FrameLayout`; LinearLayout konten dan overlay sheet menjadi saudara sejajar | **Selesai** (diuji visual) |

---

## 5. Hasil Build dan Pengujian

### 5.1 Build dan Unit Test

- `./gradlew :smarttubetv:assembleStmobileDebug` → **BUILD SUCCESSFUL**.
- `./gradlew :smarttubetv:testStmobileDebugUnitTest` → **182 test, 0 gagal, 0 error** (21 kelas).
- APK terpasang dengan `adb install -r` (pembaruan di atas build sebelumnya berhasil).

### 5.2 Pengujian di Emulator (AVD `Small_Phone`, API 28, x86)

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

### 5.3 Belum Diverifikasi pada Tahap Ini

- Perangkat fisik (tidak tersedia).
- Login akun dan alur sign-in lengkap; sinkronisasi akun setelah login.
- Rotasi landscape dan tablet (hanya portrait ponsel yang diuji pada tahap ini).
- Komentar dibuka dari pemutar, kontrol pemutar landscape, mini-player, PiP, Shorts swipe layar penuh.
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
| Shorts | **Terbatas** | Tab menampilkan grid Shorts; pemutar Shorts layar penuh tetap dari kartu (belum auto-open dari tab). |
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
| Player landscape, mini-player, PiP, Shorts swipe | **Belum diuji ulang** | Kode tidak diubah; perlu verifikasi lanjutan. |
| SponsorBlock, DeArrow, Return YouTube Dislike | **Dipertahankan** | Tidak ada perubahan engine; entri Settings terlihat. Perlu uji fungsi di pemutar. |
| Light/Dark/Pure black | **Berfungsi (Light/Dark diuji)** | Pure black memakai resource `values-round-night` (aksen ikut merah); belum diuji visual. |
| Izin aplikasi | **Mitigasi** | 3 izin dihapus; `READ/WRITE_EXTERNAL_STORAGE`, `SYSTEM_ALERT_WINDOW`, `RECEIVE_BOOT_COMPLETED`, `QUICKBOOT_POWERON`, `ACTION_MANAGE_OVERLAY_PERMISSION` dari library masih ada (E-17). |
| Branding | **Sebagian** | Nama app, About, string `yn_*` sudah YouTube Neo; 9 string `SmarterTube`, ikon launcher, tema `Theme.SmarterTube.*`, README/PRIVACY belum diubah (E-10/E-35). |
| Optimasi APK/performa | **Belum** | Minify/shrink belum diaktifkan; belum ada pengukuran performa formal. |

---

## 7. Keterbatasan dan Pekerjaan Berikutnya

1. **Navigasi ganda di pemutar (E-32):** pemutar lama masih memiliki bottom nav internal (Home, Shorts, Subscriptions, Playlists, You) dengan ikon/urutan berbeda dari shell baru. Perlu diselaraskan pada tahap pemutar.
2. **Shorts tab (E-33):** otomatis buka Shorts pertama atau pindah ke pemutar Shorts penuh saat tab ditekan.
3. **Mini-player (E-34):** `MiniPlayerBar` muncul di bawah bottom nav; letakkan di atas bottom nav.
4. **Layar khusus (E-37):** Profile, Playlist detail, History dengan header/hapus, dan Notifications bergaya YouTube belum dibuat sebagai activity/komponen baru; saat ini memakai section atau dialog lama.
5. **Pemutar (E-24, Fase 4):** pemecahan `MobilePlaybackFragment` dan penyempurnaan UI komentar/channel belum dikerjakan.
6. **Responsif & tablet:** landscape ponsel masih dikunci portrait untuk layar konten; layout tablet belum diuji.
7. **Branding & rilis (E-09, E-10, E-11, E-14, E-28):** workflow F-Droid, ikon, dokumen, keystore, dan optimasi APK.
8. **Pengujian (E-27):** belum ada instrumentation/UI test untuk navigasi baru; 182 unit test lama tetap lulus.
