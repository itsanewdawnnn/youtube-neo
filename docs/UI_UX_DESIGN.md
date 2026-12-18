# Tahap 3 — Rancangan UI/UX YouTube Neo

Tanggal: 17 Desember 2026
Acuan pengalaman pengguna: **YouTube Android untuk smartphone** (bukan Android TV/SmartTube).
Dasar: [AUDIT_TAHAP_2.md](AUDIT_TAHAP_2.md), struktur kode aktual `smarttubetv/src/stmobile`,
`common`, `MediaServiceCore`.
Status: rancangan selesai. Implementasi awal (Fase 0–3 sebagian) sudah berjalan; lihat
[IMPLEMENTATION_STAGE.md](IMPLEMENTATION_STAGE.md) untuk status aktual dan keterbatasan.

---

## 1. Prinsip Desain

1. **Pola ponsel YouTube:** navigasi bawah 4 item (Home, Shorts, Subscriptions, You); tombol Create dihapus atas instruksi pemilik (18 Desember 2026),
   top app bar ringkas, kartu video dengan thumbnail 16:9, avatar channel, judul 2 baris.
2. **Hitam/putih sebagai kanvas:** latar gelap `#0F0F0F` (pure black `#000000` opsional), latar terang
   `#FFFFFF`; aksen merek merah `#FF0000` untuk elemen aktif/progress; biru `#3EA6FF`/`#065FD4` untuk link.
3. **Konten dulu:** chrome seminimal mungkin; tombol aksi memakai pill/chip; ikon garis 24dp.
4. **Sentuh dulu:** target sentuh minimal 48dp, jarak antar-target ≥8dp, tidak ada fokus D-pad.
5. **Tidak menghilangkan fitur:** semua section lama (Music, Gaming, News, Sports, LIVE, Kids,
   Channels, History, Playlists, Notifications, Saved, Blocked channels) tetap dapat diakses
   melalui tab terkait atau menu di dalam You/Settings.
6. **Aman untuk upstream:** seluruh layar baru di `smarttubetv/src/stmobile/`; presenter, engine,
   ExoPlayer, dan `src/main` TV tidak dirombak.

---

## 2. Sistem Desain

### 2.1 Palet Warna (token)

Token lama `mobile_*` dipertahankan sebagai alias agar layout yang ada ikut berubah tanpa penulisan ulang
besar. Token baru ditambahkan di `values/colors.xml`, `values-night/colors.xml`, `values-round-night/colors.xml`.

| Token | Light | Dark | Pure black | Pemakaian |
|---|---|---|---|---|
| `yn_bg` (`mobile_background`) | `#FFFFFF` | `#0F0F0F` | `#000000` | Latar layar, player background |
| `yn_surface` (`mobile_surface`) | `#F2F2F2` | `#212121` | `#141414` | Bottom sheet, kartu dialog, menu |
| `yn_surface_variant` (`mobile_chip_background`) | `#EDEDED` | `#272727` | `#1C1C1C` | Chip, tombol pill, search field |
| `yn_text_primary` (`mobile_text_primary`) | `#0F0F0F` | `#FFFFFF` | `#FFFFFF` | Judul, teks utama |
| `yn_text_secondary` (`mobile_text_secondary`) | `#606060` | `#AAAAAA` | `#AAAAAA` | Metadata, subjudul |
| `yn_divider` (`mobile_divider`) | `#1F000000` | `#33FFFFFF` | `#3DFFFFFF` | Garis pemisah |
| `yn_accent` (`brand_accent`) | `#FF0000` | `#FF0000` | `#FF0000` | Tab aktif, progress tontonan, tombol utama, seek bar aktif |
| `yn_on_accent` | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` | Teks/ikon di atas merah |
| `yn_link` | `#065FD4` | `#3EA6FF` | `#3EA6FF` | Link di deskripsi/komentar |
| `yn_scrim` (`mobile_scrim`) | `#99000000` | `#99000000` | `#99000000` | Latar belakang sheet/dialog |
| `yn_badge` | `#CC000000` | `#CC000000` | `#CC000000` | Latar durasi di thumbnail |
| `yn_skeleton` (`mobile_thumbnail_placeholder`) | `#E0E0E0` | `#000000` | `#000000` | Placeholder thumbnail |
| `yn_like` | `#0F0F0F` | `#FFFFFF` | `#FFFFFF` | Ikon like aktif (YouTube memakai warna teks, bukan merah) |

Catatan: aksen lama `#FFB300` (amber kekuningan) diganti merah `#FF0000` melalui token `brand_accent`.
Semua teks harus memenuhi kontras minimal WCAG AA (4.5:1 untuk teks normal).

### 2.2 Tipografi

Font sistem **Roboto** (bawaan Android). Skala:

| Gaya | Ukuran / berat | Pemakaian |
|---|---|---|
| Display | 28sp bold | Splash/brand (jarang) |
| Headline | 22sp medium | Judul halaman (Search, Settings, Channel title) |
| Title L | 20sp bold | Judul video di halaman video, nama aplikasi |
| Title M | 16sp medium | Judul kartu video, judul section, nama channel |
| Body L | 16sp regular | Isi komentar, deskripsi |
| Body M | 14sp regular | Metadata utama (views, waktu, subscriber) |
| Meta | 12sp regular | Metadata sekunder, durasi, label kecil |
| Label | 14sp medium | Chip, tombol, tab, option |
| Bottom nav | 10–11sp medium | Label bawah ikon navigasi |

Aturan: judul video maksimal 2 baris (`ellipsize=end`), metadata 1 baris; line-height 1.3–1.4;
jangan memakai teks lebih kecil dari 11sp; teks ikut skala ukuran font sistem.

### 2.3 Spacing dan Bentuk

- Grid dasar 4dp: 4, 8, 12, 16, 20, 24, 32.
- Padding horizontal layar: **16dp** (list/grid), 12dp antar-kartu.
- Kartu video: thumbnail radius **12dp**, badge durasi radius 4dp, avatar channel bulat 36dp (list) / 40dp (grid).
- Bottom navigation: tinggi **56dp** + inset navigation bar; 5 item sama lebar; ikon 24dp + label 11sp.
- Top app bar: tinggi **56dp** (di bawah status bar/inset), ikon 48dp target sentuh.
- List row: minimal 56dp; item pengaturan 56–64dp; tombol pill tinggi 36dp, radius penuh.
- Bottom sheet: radius atas 16dp, handle 32×4dp, padding 16dp.
- Divider 1dp; elevation minimal (YouTube memakai pemisah warna, bukan bayangan tebal).

### 2.4 Ikonografi

- Gaya: Material-style outline, 24dp, tint `yn_text_primary`; item aktif bottom nav memakai bentuk filled/berat.
- Aset yang **sudah ada** dan dapat dipakai ulang: `ic_shorts_nav_home(_outline)`, `ic_shorts_nav_shorts`,
  `ic_shorts_nav_subs(_outline)`, `ic_shorts_nav_you(_outline)`, `ic_shorts_nav_playlists`,
  `ic_modern_cc`, `ic_modern_settings`, `ic_modern_more`, `ic_modern_share`, `ic_modern_save`,
  `ic_modern_fullscreen(_exit)`, `ic_modern_collapse`, `ic_player_skip_previous/next`,
  `ic_shorts_like/dislike/comments/channel/heart/pause/play/back`, `ic_cast`, `ic_mini_*`,
  `ic_drawer_about`, `ic_yn_settings_outline`.
- Ikon **baru yang perlu dibuat** (vector drawable XML):
  - `ic_nav_home`, `ic_nav_shorts`, `ic_nav_create` (plus dalam pill), `ic_nav_subs`, `ic_nav_you`
    (versi state aktif/nonaktif; dapat diturunkan dari `ic_shorts_nav_*`).
  - `ic_topbar_cast`, `ic_topbar_notifications`, `ic_topbar_search`, `ic_topbar_back`,
    `ic_topbar_more`, `ic_topbar_close`.
  - `ic_action_like`, `ic_action_dislike`, `ic_action_share`, `ic_action_save`, `ic_action_download`,
    `ic_action_queue`, `ic_action_report`.
  - `ic_tab_videos`, `ic_tab_shorts`, `ic_tab_live`, `ic_tab_playlists` (opsional untuk tab channel).
  - Ikon launcher YouTube Neo memakai ikon play resmi YouTube (latar putih, bentuk play merah `#FF0033`, segitiga putih) untuk adaptive foreground dan seluruh mipmap legacy/round.
  - Logo header Home memakai ikon play resmi YouTube (rasio 28,57:20) di kiri teks "YouTube Neo".

### 2.5 Komponen UI Utama

| Komponen | Deskripsi | Perilaku |
|---|---|---|
| `YnBottomNav` | 4 item: Home, Shorts, Subscriptions, You (avatar), sama lebar. | Tap item → pindah tab, reselect → scroll ke atas/muat ulang terlihat; state aktif diberi warna teks penuh + ikon filled |
| `YnTopAppBar` | Kiri: ikon play resmi YouTube + teks "YouTube Neo" (Home) atau back arrow; kanan: cast, notifikasi (badge), search; avatar di You. | Tap logo → Home; search → layar Search; bell → Notifications; ikon minimal 48dp |
| `YnVideoCard` | Thumbnail 16:9 radius 12dp, badge durasi, progress bar merah, avatar channel 36dp, judul 16sp (2 baris), channel + metadata 12–14sp, menu 3 titik. | Tap → player; tap avatar/nama channel → Channel; long-press → menu konteks (simpan, antre, playlist, dll.); menu → opsi video |
| `YnShortsCard` | Kartu vertikal 9:16 dengan judul/views. | Tap → Shorts player pada item itu |
| `YnShelf` | Header judul 16sp + "View all", daftar horizontal kartu 66% lebar. | Scroll horizontal; "View all" → daftar vertikal |
| `YnChip` | Pill kecil (filter/sort/tag). | Terpilih: latar teks primer, teks latar; tidak terpilih: latar `surface_variant` |
| `YnTabBar` | Tab teks dengan indikator garis bawah 2dp merah. | Swipe antar-tab (ViewPager2) atau tap |
| `YnActionPill` | Pill ikon+teks (Like/Dislike/Share/Save/More) atau bundel with counter. | Tap toggle; long-press / tap memilih tombol reaksi |
| `YnChannelRow` | Avatar 40dp + nama channel + subscriber + tombol Subscribe/Bell. | Tap avatar/nama → Channel |
| `YnSheet` | Bottom sheet radius 16dp, handle, daftar opsi/baris, slider, checkbox. | Tap luar/Back menutup; drag ke bawah menutup |
| `YnMiniPlayer` | Bar di atas bottom nav: poster 56×32, judul, channel, progress, play/pause, close. | Tap → buka player; close → hentikan |
| `YnEmptyState` | Ikon garis, pesan, tombol aksi. | Dipakai untuk offline, error jaringan, daftar kosong |
| `YnSkeleton` | Placeholder shimmer untuk kartu saat memuat. | Diganti konten saat data datang |

### 2.6 Gerak dan Interaksi

- Transisi tab: fade/geser 150–200ms; buka player: slide-up 220ms (sudah ada di mini-player).
- Bottom sheet: slide-up 200ms + scrim fade.
- Ripple standar Android pada semua target sentuh.
- Auto-hide kontrol player: 3 detik saat video berjalan; tetap tampil saat dijeda.
- Load lebih dari 400ms menampilkan skeleton; error jaringan menampilkan `YnEmptyState` + "Coba lagi",
  bukan spinner tanpa akhir (menyelesaikan E-23).

---

## 3. Hierarki Navigasi

```text
Root: MobileBrowseActivity (singleTask)
│
├── Bottom navigation (YnBottomNav)
│   ├── Home ──────────────► Tab Home (feed: chips kategori, Shorts shelf, kartu video)
│   ├── Shorts ────────────► Tab Shorts (player vertikal penuh, pager)
│   ├── Subscriptions ─────► Tab Subscriptions (feed channel + daftar Channels)
│   └── You ───────────────► Tab You (profil, menu akun/konten, Settings, About)
│
├── Search (MobileSearchActivity) ──► Hasil (chip filter + sort)
├── Channel (MobileChannelActivity) ──► tab Videos/Shorts/Live/Playlists, search in-channel
├── Playback/Video Detail (MobilePlaybackActivity)
│   ├── Comments (sheet/panel)
│   ├── Description (expand)
│   ├── Queue / Up next
│   ├── Playlists sheet (simpan ke playlist)
│   ├── Player settings sheet (Quality, Playback speed, Captions, Sleep timer, More)
│   │   └── More: Playback settings, Audio track, Save offline, Play on TV, App settings
│   └── Picture-in-Picture / Mini-player / background audio
├── Playlist detail (MobilePlaylistActivity) ──► daftar video + Putar semua / Acak
├── History (MobileHistoryActivity atau daftar di You)
├── Downloads (MobileOfflineActivity)
├── Notifications (MobileNotificationsActivity / section TYPE_NOTIFICATIONS)
├── Profile / Akun (MobileAccountActivity / bagian You)
├── Settings (MobileSettingsActivity) ──► grup Playback (Player style, Playback settings, Captions,
│   Swipe gestures, Hold for 2x speed, Mini-player, SponsorBlock, DeArrow) + grup lain
├── About (MobileAboutActivity)
├── Sign-in (MobileSignInActivity)
└── Secondary (tetap ada, tidak dihapus): Music, Gaming, News, Sports, LIVE, Kids,
    Channels, Playlists, Saved videos, Blocked channels, Playback queue, Cast remote.
```

Perbedaan dengan kondisi sekarang (hasil audit):

- Sekarang: Home memakai **DrawerLayout** (`mobile_browse_fragment.xml`) + toolbar 56dp;
  bottom nav sudah menjadi navigasi utama di **root** (`MobileBrowseActivity`) dengan 4 item
  (Home, Shorts, Subscriptions, You); tombol Create dihapus 18 Desember 2026. Drawer lama
  dipertahankan sebagai menu sekunder di dalam You/Settings.

---

## 4. Wireframe per Halaman (Portrait Ponsel)

Notasi: `[ikon]` = ikon 24dp, `[Avatar]` = bulat, `▼` = dapat di-scroll.

### 4.1 Home

```text
┌──────────────────────────────────────┐
│ [Logo YouTube Neo]      [cast][bell][search] │  TopAppBar 56dp
├──────────────────────────────────────┤
│ [All][Music][Gaming][News][Sports][LIVE]  ▼  │  Chips kategori (scroll)
├──────────────────────────────────────┤
│ ┌──────────────────────────────────┐ │
│ │        THUMBNAIL 16:9            │ │  radius 12dp
│ │                         [12:34]  │ │  badge durasi
│ │ ▬▬▬▬▬▬▬▬▬▬▬░░░░░░░░░░░░░░░░░░░░ │ │  progress merah
│ └──────────────────────────────────┘ │
│ [A] Judul video dua baris ...    [⋮] │
│     Channel · 120K views · 2 days ago│
│                                      │
│ ┌──────────────────────────────────┐ │
│ │        THUMBNAIL 16:9            │ │
│ └──────────────────────────────────┘ │
│ [A] Judul video ...              [⋮] │
│     Channel · 45K views · 5 days ago │
│                                      │
│ Shorts                               │
│ ┌────────┐ ┌────────┐ ┌────────┐    │  kartu vertikal 9:16
│ │ 9:16   │ │ 9:16   │ │ 9:16   │    │
│ └────────┘ └────────┘ └────────┘    │
│                                      │
│ Music                         View all│
│ ┌───────────────┐ ┌────────────┐     │  shelf 66% lebar
│ │ 16:9 thumb    │ │ 16:9 thumb │     │
│ └───────────────┘ └────────────┘     │
│ [A] Judul ...                        │
├──────────────────────────────────────┤
│ [Home]   [Shorts]   [Subs]   [You]   │  BottomNav 56dp (4 item)
└──────────────────────────────────────┘
```

- Tarik-ke-bawah untuk refresh (SwipeRefreshLayout sudah ada).
- State: memuat → skeleton; kosong → `YnEmptyState`; offline → pesan + "Coba lagi".
- Kartu dapat diganti tampilan grid 1 kolom penuh di ponsel (desain YouTube) dan 2 kolom di landscape.
- **Celah yang diketahui:** Home saat ini masih dirender sebagai shelf horizontal dari `BrowsePresenter`; feed vertikal penuh ala YouTube adalah target berikutnya.

### 4.2 Shorts

```text
┌──────────────────────────────────────┐
│ [🔍] [📷]                 (overlay)   │
│                                      │
│                                      │
│         VIDEO SHORTS 9:16            │
│         (full-bleed)                 │
│                                      │
│                         [Avatar]     │  rail kanan:
│                         [♡ 12K]      │  like, dislike,
│                         [💬 345]     │  comments, share,
│                         [↗ Share]    │  remix/audio,
│                         [⋮ More]     │  menu
│ [Avatar] @channel                [Sub]│
│ Judul Shorts satu baris ...          │
│ ♪ Suara asli - channel               │
│ ━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━ │  seek bar tipis
├──────────────────────────────────────┤
│ [Home]   [Shorts]   [Subs]   [You]   │  BottomNav (latar & divider sama dengan shell)
└──────────────────────────────────────┘
```

- Swipe atas/bawah pindah Short; tap video = pause/play; double-tap = like; drag seek bar.
- Shorts tab memakai `TYPE_SHORTS` dan `MobilePlaybackFragment` mode Shorts yang sudah ada.
- Bottom nav di dalam Shorts memakai ikon/label/avatar yang sama dengan shell; tap You membuka tab You di shell (bukan sheet profil terpisah).
- Player video biasa di portrait tidak menampilkan bottom nav, sama seperti YouTube; Back kembali ke layar sebelumnya.
- Player Shorts portrait; di tablet/landscape video difit dengan side bar.

### 4.3 Create (dihapus 18 Desember 2026)

Tombol Create dan bottom sheet Create sudah dihapus dari bottom nav shell maupun pemutar.
Engine SmarterTube hanya membaca konten (tidak ada API upload/Go live/post), sehingga entri
informasional tidak lagi ditampilkan. Navigasi bawah kini 4 item seimbang: Home, Shorts,
Subscriptions, You.

### 4.4 Subscriptions

```text
┌──────────────────────────────────────┐
│ Subscriptions        [cast][bell][search] │
├──────────────────────────────────────┤
│ [Avatar][Avatar][Avatar][Avatar]  ▼  │  baris channel (lingkaran) → filter
├──────────────────────────────────────┤
│  Latest                              │
│ ┌──────────────────────────────────┐ │
│ │         THUMBNAIL 16:9           │ │
│ └──────────────────────────────────┘ │
│ [A] Judul video ...              [⋮] │
│     Channel · 12K views · 1 hour ago │
│  ...                                 │
├──────────────────────────────────────┤
│  [Home]  [Shorts]  [Subs]  [You] │
└──────────────────────────────────────┘
```

- Menggunakan `BrowsePresenter` section `MediaGroup.TYPE_SUBSCRIPTIONS`; daftar channel
  memakai section `TYPE_CHANNELS` (yang saat ini ada di drawer).
- Bila belum login: `YnEmptyState` "Sign in to see updates from your channels" + tombol Sign in.

### 4.5 You

```text
┌──────────────────────────────────────┐
│ You                    [cast][bell][search] │
├──────────────────────────────────────┤
│ [Avatar 64dp]  Nama Akun          [>] │  header profil → Profile/Account
│                @handle / email        │
│ ┌──────────────┐ ┌──────────────┐    │
│ │ History      │ │ Playlists    │    │  kartu pintasan 2 kolom
│ └──────────────┘ └──────────────┘    │
│ ┌──────────────┐ ┌──────────────┐    │
│ │ Your videos  │ │ Downloads    │    │
│ └──────────────┘ └──────────────┘    │
│ ──────────────────────────────────── │
│  View channel                      [>] │
│  Watch later / Liked videos         [>] │  (bila tersedia di engine)
│  Notifications                      [>] │
│  Settings                           [>] │  → MobileSettingsActivity
│  Help & About                       [>] │  → MobileAboutActivity
│  Sign out / Switch account             │
├──────────────────────────────────────┤
│  [Home]  [Shorts]  [Subs]  [You] │
└──────────────────────────────────────┘
```

- Bila belum login: avatar placeholder + "Sign in" (tombol) di header, pintasan tetap ada
  (History/Downloads/Playlists lokal).
- Footer drawer lama (Settings, Saved videos, About) dipindahkan ke sini; drawer tidak lagi menjadi
  navigasi utama.

### 4.6 Search

```text
┌──────────────────────────────────────┐
│ [←] [Search YouTube............] [🎤]│  TopAppBar + input + voice
├──────────────────────────────────────┤
│ Recent searches (saat input kosong)  │
│  🕐 youtube neo                  [×] │
│  🕐 lagu indonesia               [×] │
├──────────────────────────────────────┤
│ Filter chips: [All][Videos][Shorts]  │
│               [Playlists][Channels]  │  scroll horizontal
│ [Filter] [Sort]                      │  buka sheet filter (upstream)
├──────────────────────────────────────┤
│  Hasil: daftar kartu video           │
│  ┌──────────────────────────────────┐│
│  │ thumbnail 16:9                   ││
│  └──────────────────────────────────┘│
│  [A] Judul ...                   [⋮] │
│  ...                                 │
└──────────────────────────────────────┘
```

- Saat mengetik: daftar saran (`suggestions_list` sudah ada).
- Filter & sort memakai `MobileAppDialogFragment` (filter upstream yang sudah diperbaiki di SmarterTube).
- Channel muncul sebagai kartu channel (avatar, nama, subscriber, Subscribe).

### 4.7 Video Detail / Player (portrait)

```text
┌──────────────────────────────────────┐
│ ▣  VIDEO 16:9 (tap untuk kontrol)    │  player di atas
│ ▣  [◀◀]  [ ▶ ]  [▶▶]  CC  ⚙  ⛶     │  kontrol Modern
│ ▣  ────────●────────────  01:23/04:56│  seek bar + chapter
├──────────────────────────────────────┤
│ Judul video dua baris ...         [▼]│  expand deskripsi
│ 894K views · 2 days ago  #tag        │
│ ┌──────┐ ┌──────┐ ┌──────┐ ┌──────┐ │  action pills (scroll)
│ │ 👍3.2K│ │👎 97 │ │↗ Share│ │⤓ Save│ │  + [⋮] More
│ └──────┘ └──────┘ └──────┘ └──────┘ │
│ [Avatar] Channel Name            [Sub]│  baris channel + bell
│          296K subscribers             │
│ ┌──────────────────────────────────┐ │
│ │ Comments 1.2K                  [>] │ │  kartu preview komentar
│ └──────────────────────────────────┘ │
│ Chapters (strip, bila ada)            │
│ [thumb] Bab 1  02:10                  │
│ ──────────────────────────────────── │
│ Up next                               │
│ [thumb] Judul video ...      [5:46]  │
│ [thumb] Judul video ...      [6:29]  │
├──────────────────────────────────────┤
│  [Home]  [Shorts]  [Subs]  [You] │
└──────────────────────────────────────┘
```

- Tap video: tampilkan/sembunyikan kontrol; double-tap kiri/kanan: seek sesuai Playback settings
  (default 10 detik); swipe vertikal (kiri = kecerahan, kanan = volume) di landscape; pinch zoom;
  tahan 2x kecepatan.
- Rotasi ke landscape: player penuh, kontrol overlay (lihat 4.8). Tombol fullscreen tersedia.
- Deskripsi expand: views, tanggal, hashtag, link yang bisa diketuk, kartu link video, transkrip (bila ada).
- Tombol Share: sheet dengan copy link, share, "share at current time" (sudah ada `MobileShareDialog`).
- Save: bottom sheet playlist (sudah ada di `MobilePlaybackFragment`).
- Tombol gerigi membuka **Player settings** (bottom sheet): Quality, Playback speed, Captions,
  Sleep timer, More. Tiap baris menampilkan nilai saat ini. More berisi Playback settings,
  Audio track (hanya bila video punya beberapa bahasa), Save offline, Play on TV, App settings.
- Quality: Auto (recommended), Higher picture quality, Data saver, Advanced (daftar resolusi
  144p–2160p yang tersedia). Playback speed: slider Normal / 0.25x–2x. Captions: daftar bahasa
  plus Off. Sleep timer: Off, 10/15/20/30/45 menit, 1 hour, End of video; hitungan dimulai saat
  dipilih, bukan di-reset oleh tombol.
- Playback settings (dari More atau Settings): Autoplay next video, Zoom to fill screen,
  Double-tap to seek (5/10/15/20/30/60 detik). Tidak ada codec, preset, buffer, atau opsi TV.
- Back: screenshot/posisi disimpan; mini-player muncul bila diaktifkan.

### 4.8 Player Landscape

```text
┌──────────────────────────────────────────────────────────┐
│ [←] Judul video                 [cast][CC][⚙][⋮]         │  overlay atas
│                                                          │
│                                                          │
│                    VIDEO 16:9 FULLSCREEN                 │
│                                                          │
│              [◀◀]   [ ▶/❚❚ ]   [▶▶]                      │  overlay tengah
│                                                          │
│ 01:23 ━━━━━━●━━━━━━━━━━━━━━━━━━━━ 04:56  [⛶]            │  seek + fullscreen
│ [👍 3.2K] [👎] [💬] [⤓ Save] [↗ Share] [⋮]  More videos  │  aksi bawah
└──────────────────────────────────────────────────────────┘
```

- Kontrol auto-hide 3 detik; tap video menampilkan kontrol; tap area kosong menyembunyikan.
- Live chat (stream live): panel samping kanan 280dp transparan, toggle tombol chat.
- Mode Classic/Tap-to-pause/Modern tetap tersedia di Settings; default Modern.

### 4.9 Comments

```text
┌──────────────────────────────────────┐
│              ▁▁▁▁                    │  bottom sheet 80% tinggi
│  Comments 1.2K             [⇅ Sort]  │
├──────────────────────────────────────┤
│ [A] @user · 2 hours ago              │
│     Isi komentar dengan link dan     │
│     timestamp 01:23 yang bisa diketuk│
│     👍 12  👎   Reply 3              │
│        └ [A] @balasan · 1 hour ago   │  balasan indent 32dp
│           Isi balasan ...            │
│  ...                                 │
├──────────────────────────────────────┤
│ Komentar hanya bisa dibaca. Posting  │  banner read-only (E-J: fitur belum ada)
│ komentar belum tersedia.             │
└──────────────────────────────────────┘
```

- Portrait: sheet/panel muncul di bawah video (portrait player), video tetap terlihat di atas.
- Landscape: panel samping kanan 360dp di atas video (bisa ditutup).
- Fitur: like komentar (bila engine mendukung), buka balasan inline, link/timestamp dapat diketuk
  (sudah ada di `MobileCommentsAdapter` + `TextLinks`), sort (bila API tersedia).
- Posting komentar: **tidak tersedia** (batas engine/auth; lihat ISSUE_REGISTER dan AUDIT_TAHAP_2 §4.3); tampilkan banner jelas.

### 4.10 Channel

```text
┌──────────────────────────────────────┐
│ [←] Nama Channel     [🔍] [⋮]        │  TopAppBar
├──────────────────────────────────────┤
│ [Banner opsional / area kosong]      │
│ [Avatar 64dp] Nama Channel           │
│               @handle · 296K subs    │
│ Deskripsi singkat ...                │
│ [ Subscribe ] [ 🔔 ]                 │
├──────────────────────────────────────┤
│ [Home][Videos][Shorts][Live][Playlists]│ Tab bar + indikator
├──────────────────────────────────────┤
│ [Latest ▼] [Popular] [Oldest]        │  sort chips (tab Videos)
├──────────────────────────────────────┤
│ ┌───────────┐ ┌───────────┐          │  grid 2 kolom (ponsel)
│ │ thumbnail │ │ thumbnail │          │
│ └───────────┘ └───────────┘          │
│ Judul ...      Judul ...             │
├──────────────────────────────────────┤
│  [Home]  [Shorts]  [Subs]  [You] │
└──────────────────────────────────────┘
```

- Search in-channel: ketuk 🔍 di top bar → field pencarian; hasil menjadi tab "Search: …".
- Tabs pada channel bersifat lokal (bukan bottom nav global): Home/Featured, Videos, Shorts, Live,
  Playlists; swiping antar-tab.
- Shorts tab memakai kartu vertikal 3 kolom; Playlists memakai kartu tumpuk dengan jumlah video.

### 4.11 Playlist

```text
┌──────────────────────────────────────┐
│ [←] Playlist                          │
├──────────────────────────────────────┤
│ ┌──────────┐  Nama Playlist           │
│ │ thumbnail│  Channel · 25 videos     │
│ │  tumpuk  │  [ ▶ Putar semua ] [🔀 ] │
│ └──────────┘                          │
├──────────────────────────────────────┤
│ 1  [thumb] Judul video ...      [3:21]│  drag handle untuk urut ulang (bila didukung)
│ 2  [thumb] Judul video ...      [5:46]│
│ 3  [thumb] Judul video ...      [6:29]│
└──────────────────────────────────────┘
```

- Putar semua → antre playlist ke `PlaybackPresenter` (queue sudah ada: `TYPE_PLAYBACK_QUEUE`).
- Menu per item: play, remove from playlist, share, save offline.
- Simpan/hapus video dari playlist melalui bottom sheet "Save to playlist" yang sudah ada.

### 4.12 History

```text
┌──────────────────────────────────────┐
│ [←] History           [🔍] [⋮ Clear] │
├──────────────────────────────────────┤
│ [Chip: Search watch history...]      │  filter lokal/tombol cari
├──────────────────────────────────────┤
│ [thumb] Judul video ...     [12:03]  │  daftar/kartu dengan progress tontonan
│         Channel · Watched 1 day ago  │
│ [thumb] ...                          │
└──────────────────────────────────────┘
```

- Sumber: section `MediaGroup.TYPE_HISTORY`; hapus item/clear memakai aksi presenter yang ada.
- Tidak ada bottom nav di layar detail; back kembali ke You.

### 4.13 Downloads (Saved videos)

```text
┌──────────────────────────────────────┐
│ [←] Downloads                         │
├──────────────────────────────────────┤
│ 1.2 GB terpakai · [Hapus semua]      │
│ [○ Wi-Fi only]                       │
├──────────────────────────────────────┤
│ [thumb] Judul video ...      720p    │
│ ▬▬▬▬▬░░░ 45% · Menyimpan…            │  progress/status
│         [⏸] [🗑]                     │
│ [thumb] Judul video ...      Selesai │
│         [▶] [🗑]                     │
└──────────────────────────────────────┘
```

- Memakai `MobileOfflineActivity` yang ada; tambah empty state "Video yang disimpan akan muncul di sini".
- Status: menunggu, menyimpan, dijeda, gagal, selesai (`MobileOffline*` sudah menangani).
- Tap item selesai → pemutar offline (`MobileOfflinePlayerActivity`).

### 4.14 Notifications

```text
┌──────────────────────────────────────┐
│ [←] Notifications                    │
├──────────────────────────────────────┤
│ [A] Channel A · 2 hours ago          │
│     [thumb] Judul upload baru ...    │
│ [A] Channel B · Yesterday            │
│     [thumb] Judul upload baru ...    │
└──────────────────────────────────────┘
```

- Sumber: upload baru dari `MobileNotificationPrefs.getHistory()` (inbox YouTube asli tidak tersedia).
- Tap item → buka video. Kosong → "Belum ada notifikasi upload".
- Pengaturan notifikasi upload ada di Settings (opt-in + izin POST_NOTIFICATIONS).

### 4.15 Profile / Akun

```text
┌──────────────────────────────────────┐
│ [←] Profile                           │
├──────────────────────────────────────┤
│        [Avatar 96dp]                 │
│        Nama Akun                     │
│        @handle / email               │
│ [ Kelola akun ] [ Ganti akun ]       │
├──────────────────────────────────────┤
│  View channel                      [>] │
│  Sign out                             │
│  (atau: Sign in — bila belum login)   │
└──────────────────────────────────────┘
```

- Memakai `AccountSelectionPresenter`, `AccountSettingsPresenter`, `MobileSignInActivity`.
- Bila belum login: tombol besar "Sign in" → `MobileSignInFragment` (OAuth device-code + Custom Tabs).

### 4.16 Settings

```text
┌──────────────────────────────────────┐
│ [←] Settings                          │
├──────────────────────────────────────┤
│ [🔍 Search settings..................]│
├──────────────────────────────────────┤
│ PLAYBACK                              │
│  Player style            Modern    [>]│
│  Playback settings                 [>]│
│  Captions                          [>]│
│  ...                                  │
│ APPEARANCE                            │
│  Theme                   System    [>]│
│  Pure black dark theme   Off       [>]│
│  ...                                  │
│ CONTENT & NOTIFICATIONS               │
│  Upload notifications    On        [>]│
│ ACCOUNT & DATA                        │
│  Accounts                ...       [>]│
│  About YouTube Neo       Version   [>]│
└──────────────────────────────────────┘
```

- Mempertahankan pengelompokan yang ada (`MobileSettingsRows`: Playback, Appearance,
  Content & notifications, Account & data) + pencarian setting (`SettingsSearchIndex`).
- Navigasi sub-pengaturan memakai bottom sheet picker/slider yang ada (`MobileAppDialog*`).
- Tema: System / Light / Dark + Pure black; diterapkan sebelum activity dibuat (`MobileActivity.attachBaseContext`).

---

## 5. Perilaku, State, dan Aksesibilitas

### 5.1 State per layar

| Layar | Memuat | Kosong | Error/Offline | Tidak login |
|---|---|---|---|---|
| Home | Skeleton kartu | "Tidak ada video" + refresh | "Tidak ada koneksi" + Coba lagi | Konten umum tetap tampil |
| Shorts | Placeholder poster | "Tidak ada Shorts" | Pesan + Coba lagi | Tetap tampil |
| Subscriptions | Skeleton | "Belum ada langganan" | Pesan + Coba lagi | "Sign in" + tombol |
| Search | Progress kecil | "Tidak ada hasil" + saran | Pesan + Coba lagi | Tetap bisa cari |
| Channel | Skeleton | "Channel belum upload" | Pesan + Coba lagi | Tetap tampil |
| Player | Spinner/poster | — | "Video tidak dapat diputar" + Coba lagi | Tetap bisa nonton |
| Comments | Spinner | "Belum ada komentar" | Pesan + Coba lagi | Preview tersedia; aksi like minta login |
| History/Playlists | Skeleton | Pesan kosong + aksi | Pesan | Kosong + Sign in |
| Downloads | Status worker | "Belum ada yang disimpan" | Status gagal + ulangi | Tetap jalan |
| Notifications | Skeleton | "Belum ada notifikasi" | Pesan | "Sign in" |

### 5.2 Aksesibilitas

- `contentDescription` untuk semua ikon/tombol (banyak ikon saat ini masih tanpa label; dilengkapi di implementasi).
- Ukuran target sentuh minimal 48×48dp; kontras teks AA; tidak mengandalkan warna saja (state aktif
  memakai ikon filled + label tebal).
- Live region untuk notifikasi snackbar; dukungan TalkBack untuk bottom nav (role tab + selected).
- Dukungan ukuran font sistem (sp) dan tombol back sistem/gesture.

---

## 6. Responsivitas: Light/Dark, Orientasi, Ukuran Layar

### 6.1 Mode Warna

- **Light:** latar `#FFFFFF`, teks `#0F0F0F`, secondary `#606060`, surface `#F2F2F2`, chip `#EDEDED`.
- **Dark:** latar `#0F0F0F`, surface `#212121`, chip `#272727`, teks `#FFFFFF`, secondary `#AAAAAA`.
- **Pure black (AMOLED):** latar `#000000`, surface `#141414`, chip `#1C1C1C`.
- Mekanisme sudah ada: `MobileThemePrefs` + `MobileActivity.attachBaseContext` memilih
  `values`, `values-night`, atau `values-round-night`; tidak perlu mekanisme baru.

### 6.2 Orientasi

| Layar | Portrait | Landscape |
|---|---|---|
| Home/Subs/You/Search/Channel/Settings/List | Layout 1 kolom penuh / sesuai | Feed 2 kolom (ponsel), 3–4 kolom (tablet); bottom nav tetap; teks tidak terpotong |
| Player video | Video 16:9 di atas + panel detail/up-next di bawah (bisa scroll) | Full-screen + kontrol overlay; panel komentar/live chat samping |
| Shorts | Full-screen vertikal | Tetap portrait atau fitted dengan side bar (tidak melebar penuh) |
| Bottom sheet | Dari bawah, tinggi maksimal 90% | Dari bawah, lebar maksimal 640dp di tengah |

Catatan implementasi: saat ini layar konten dijaga portrait di ponsel
(`AndroidManifest` `screenOrientation="portrait"`, `MobileActivity.allowLandscapeOnTablets()` hanya
membuka rotasi untuk tablet ≥600dp). Untuk mencapai tabel di atas, constraint portrait perlu diubah
bertahap dengan resource `layout-land`/span kolom yang sudah ada
(`values-land/integers_shelf.xml`, `values-sw600dp-land/integers_feed`).

### 6.3 Ukuran Layar

| Kategori | Lebar | Home feed | Grid channel/search | Bottom nav | Catatan |
|---|---|---|---|---|---|
| Compact | <360dp | 1 kolom | 2 kolom | 4 item, label 10–11sp | Thumbnail full-width, teks 2 baris |
| Normal | 360–599dp | 1 kolom | 2 kolom | 4 item | Target utama (720×1280 = 360dp) |
| Tablet portrait | ≥600dp | 2 kolom/baris seperti YouTube tablet | 3 kolom (sudah ada `values-sw600dp`) | 4 item + lebar konten maks 840dp | Drawer lama lebar 320dp tidak dipakai |
| Tablet landscape | ≥600dp-land | 3–4 kolom | 4 kolom (`values-sw600dp-land`) | 4 item | Mini-player dan panel pemutar diperlebar |

Nilai integer yang sudah ada: `mobile_feed_span` (2 default; 3 di sw600dp), `mobile_grid_span` (2),
`mobile_shelf_card_percent` (66 default; `values-land` dan `sw600dp` sudah punya override).

---

## 7. Pemetaan Desain ke Source Code Aktual

| Halaman/komponen | Kode yang ada sekarang | Status | Keterangan |
|---|---|---|---|
| Root + bottom nav | `MobileBrowseActivity` (`mobile_browse_activity.xml`, hanya FrameLayout), `MobileBrowseFragment` (DrawerLayout + toolbar), `fragment_playback.xml` (`mobile_shorts_nav_bar`) | **Modifikasi + baru** | Buat layout `mobile_bottom_nav.xml` + `MobileBottomNav` (view/controller); jadikan root tab host di `MobileBrowseActivity` (ViewPager2/FragmentContainerView atau hide/show fragment) |
| Top app bar | Toolbar 56dp di `mobile_browse_fragment.xml` (`btn_menu`, `toolbar_title`, `btn_search`, `btn_account`) | **Modifikasi** | Ganti dengan `mobile_top_app_bar.xml` (logo, cast, notifications, search, avatar) |
| Home | `MobileBrowseFragment`, `ShelfAdapter` (`mobile_shelf.xml`), `VideoCardAdapter` (`mobile_video_card.xml`), `BrowsePresenter` | **Modifikasi** | Konten dari presenter yang sama (`TYPE_HOME`, `TYPE_MUSIC`, dst.); ganti tampilan kartu, tambah chips, skeleton/empty state |
| Shorts tab | `MediaGroup.TYPE_SHORTS`, `MobilePlaybackFragment` mode Shorts, `mobile_shorts_action_rail.xml`, `fragment_playback.xml` | **Pertahankan + modifikasi** | Pemutar Shorts di tab Shorts; `mobile_shorts_nav_bar` hanya tampil di Shorts dan memakai ikon/avatar yang sama dengan shell; You membuka tab You shell |
| Create sheet | dihapus 18 Desember 2026 | **Dihapus** | Tombol Create, sheet, ikon, dan string terkait dihapus dari shell dan pemutar |
| Subscriptions | `BrowsePresenter` section `TYPE_SUBSCRIPTIONS`, section `TYPE_CHANNELS` di drawer, `MobileBrowseFragment` mode grid | **Modifikasi** | Tab baru memanggil section yang sama; tambah baris avatar channel & empty state login |
| You | `YouTabFragment` (`mobile_you_row.xml`), `AccountSelectionPresenter`, `MobileSettingsActivity`, `MobileOfflineActivity`, `MobileAboutActivity` | **Modifikasi + baru** | Sheet profil Shorts lama sudah dihapus; tab You shell menjadi satu-satunya tujuan menu You |
| Profile/akun | `MobileSignInFragment`, `AccountSelectionPresenter`, `AccountSettingsPresenter` | **Modifikasi + baru** | Buat `MobileProfileActivity` (atau panel di You) |
| Search | `MobileSearchActivity`, `MobileSearchFragment`, `mobile_search_fragment.xml`, `MobileSearchActivity` | **Modifikasi** | Tambah chip filter, kartu channel, empty/error state; reuse `MobileAppDialogFragment` untuk filter |
| Channel | `MobileChannelActivity`, `MobileChannelFragment` (`mobile_channel_fragment.xml`), `ChannelTabsAdapter`, `mobile_channel_tab_page.xml`, `VideoCardAdapter` | **Modifikasi** | Tambah header/banner, tab Home, indikator tab merah, grid responsif |
| Video Detail/Player | `MobilePlaybackActivity`, `MobilePlaybackFragment` (2.821 baris), `PlaybackActivity` TV, `ModernPlayerChrome` (`mobile_modern_chrome.xml`), `ModernSeekBar`, `UpNextRowAdapter`, `NetworkResumeHelper`, `HoldSpeed`, `PinchZoom`, `SwipeGestures`, `MiniPlayerBar` | **Pertahankan engine, modifikasi UI, pecah kelas** | Pisahkan controller: `PlayerDetailPanel`, `PlayerShortsController`, `PlayerChromeController`, `PlayerSheets`; jangan ubah `PlaybackActivity` TV/ExoPlayer |
| Comments | `MobileAppDialogFragment` + `MobileCommentsAdapter` (`mobile_comment_item.xml`), `MobileAppDialogActivity` (translucent panel), `TextLinks` | **Pertahankan + modifikasi** | Gaya sheet YouTube, header jumlah + sort, banner read-only; posting tetap tidak tersedia |
| Playlist | `MobileRowActivity`, `mobile_up_next_row.xml`, `mobile_playlist_card.xml`, `PlaybackPresenter` queue, bottom sheet playlist di `MobilePlaybackFragment` | **Modifikasi + baru** | Buat `MobilePlaylistActivity` + adapter; reuse row dan aksi simpan yang ada |
| History | section `TYPE_HISTORY` di Browse | **Baru (wrapper)** | `MobileHistoryActivity` reuse `VideoCardAdapter`/`UpNextRowAdapter` |
| Downloads | `MobileOfflineActivity`, `MobileOfflinePlayerActivity`, `mobile_offline_activity.xml`, `mobile_offline_row.xml`, paket `mobile/offline/` | **Modifikasi** | Perbarui header, empty state, status worker |
| Notifications | section `TYPE_NOTIFICATIONS`, `MobileNotificationPrefs`, `NotificationPollWorker`, `UploadNotifier` | **Modifikasi + baru** | `MobileNotificationsActivity` atau section yang diperbarui gayanya |
| Settings | `MobileSettingsActivity`, `MobileSettingsRows`, `SettingsSearchAdapter`, `SettingsSearchIndex`, `MobileAppDialog*`, `MobileThemePrefs`, `MobilePlayerStylePrefs` | **Pertahankan + modifikasi** | Pertahankan pengelompokan & pencarian; sesuaikan gaya visual/top bar |
| About | `MobileAboutActivity`, `mobile_about_activity.xml` | **Modifikasi** | Perbarui branding/teks YouTube Neo (E-10) |
| Mini-player | `MiniPlayerBar`, `MiniPlayerPolicy`, `MiniPlayerTasks`, `mobile_mini_player.xml` | **Pertahankan + modifikasi** | Sesuaikan posisi di atas bottom nav dan gaya YouTube |
| Tema/warna | `values/colors.xml`, `values-night/colors.xml`, `values-round-night/colors.xml`, `themes.xml`, `MobileThemePrefs`, `MobileActivity` | **Modifikasi** | Tambah token `yn_*`, alias `mobile_*`; pertahankan mekanisme |
| Sheet/dialog | `MobileAppDialogActivity`, `MobileAppDialogFragment`, `MobileAppDialogAdapter`, layout `mobile_app_dialog_*`, `MobileAppDialogActivity` translucent | **Pertahankan + modifikasi** | Gaya bottom sheet radius 16dp; tetap dipakai player/settings |
| Ikon/drawable | `res/drawable/ic_shorts_nav_*`, `ic_modern_*`, `ic_drawer_*`, dll. | **Modifikasi + baru** | Tambah ikon bottom nav/top bar/aksi (daftar §2.4) |
| Presenter/engine | `BrowsePresenter`, `PlaybackPresenter`, `SearchPresenter`, `ChannelPresenter`, `MediaServiceCore`, ExoPlayer | **Pertahankan** | Tidak diubah; UI baru memakai API yang sudah ada |
| Update/notif/offline/cast/stats | `mobile/update/`, `mobile/notifications/`, `mobile/offline/`, `mobile/cast/`, `mobile/stats/` | **Pertahankan** | Logika tidak disentuh; hanya tampilan masukannya |

### 7.1 Evaluasi Komponen: Pertahankan / Modifikasi / Baru

**Dipertahankan tanpa perubahan logika:** `MediaServiceCore`, ExoPlayer, `common` presenter dan
controller playback, `SettingsSearchIndex`, `MobileUpdateChecker`, `ApkAssetSelector`,
`SmarterTubeVersion`, `NotificationPollWorker`, `OfflineDownloadWorker`, `CastController`,
`MiniPlayerPolicy`, `NetworkResumePolicy`, `VerticalFullscreenPolicy`, `HoldSpeedPolicy`,
`MobileActivity` (dasar tema/inset), `ImmersiveBars`, `SystemBarInsets`, `CutoutGuard`,
`TextLinks`.

**Dimodifikasi:** `MobileBrowseActivity/Fragment`, `MobileSearchFragment`, `MobileChannelFragment`,
`MobileSettingsActivity/Rows`, `MobileAboutActivity`, `MobileOfflineActivity`,
`MobilePlaybackFragment` (dipecah, perilaku tetap), `ModernPlayerChrome`, `ModernSeekBar`,
`VideoCardAdapter`, `ShelfAdapter`, `UpNextRowAdapter`, `MobileCommentsAdapter`,
`MiniPlayerBar`, layout terkait, token warna/string/ikon.

**Baru:** bottom nav + tab host, top app bar, tab Home/Shorts/Subscriptions/You,
Profile, Playlist detail, History, Notifications, ikon baru, komponen `YnEmptyState`/`YnSkeleton`,
tes unit untuk pemetaan tab/back stack. Create sheet dihapus 18 Desember 2026.

**Tidak dihapus:** seluruh fitur yang ada (Music, Gaming, News, Sports, LIVE, Kids, Channels,
History, Playlists, Notifications, Saved videos, Blocked channels, Playback queue, Play on TV,
live chat, offline saving, pengaturan upstream, cast remote, add device/TV) tetap dapat diakses.

---

## 8. Strategi Teknis Implementasi

1. **Isolasi fork:** semua perubahan UI di `smarttubetv/src/stmobile/` (dan tes di `src/testStmobile/`).
   Jangan mengubah `src/main`, `common`, `MediaServiceCore`, `SharedModules`. Bila terpaksa menyentuh
   `common`, catat sebagai integration point baru di [upstream-merge.md](upstream-merge.md).
2. **Presenter sebagai sumber data:** tab Home/Shorts/Subscriptions/You memanggil
   `BrowsePresenter.instance(ctx).selectSection(MediaGroup.TYPE_*)` / `startSection(...)` yang sudah
   ada. Jangan menduplikasi logika pengambilan data.
3. **Migrasi bertahap (strangler pattern):** bottom nav dan tab baru dibangun berdampingan dengan
   drawer lama. Drawer tetap dapat dibuka (mis. dari You/Settings) sampai semua section punya rumah.
   Setelah tiap fase lolos verifikasi, bagian lama dilepas satu per satu.
4. **Token dulu:** tambahkan token `yn_*` dan alias `mobile_*` sebelum mengubah layout agar Light/Dark/
   Pure black konsisten dan tidak ada warna hardcoded baru.
5. **Pemutar aman:** jangan mengubah `PlaybackActivity`, `PlaybackFragment` TV, dan ID view yang
   dirujuk `MobilePlaybackActivity`/`ModernPlayerChrome` tanpa memetakan ulang. Pecah
   `MobilePlaybackFragment` dengan memindahkan method ke controller, bukan menulis ulang dari nol.
   Setiap perubahan pemutar diuji dengan checklist: putar, pause, seek, rotasi, fullscreen, PiP,
   mini-player, background audio, Shorts swipe, kualitas, subtitle, kecepatan, komentar.
6. **Feature flag internal** (konstanta di `stmobile`, mis. `MobileFeatureFlags.BOTTOM_NAV`): memungkinkan
   fallback ke drawer lama bila ada regresi; dihapus setelah stabil.
7. **Uji per fase:** `./gradlew :smarttubetv:assembleStmobileDebug` dan
   `:smarttubetv:testStmobileDebugUnitTest` wajib lulus; tambah unit test untuk logika baru
   (pemetaan tab, back stack, state) dan smoke test emulator (Home, Shorts, Subscribe, You, Player,
   Comments, Settings, rotasi, light/dark).
8. **Kinerja:** hindari membuat ulang fragment saat pindah tab (hide/show atau ViewPager2
   offscreenPageLimit 3), pakai Glide yang sudah ada untuk gambar, jaga ukuran layout datar.
9. **Branding:** ganti string "SmarterTube" dan ikon launcher pada fase branding setelah struktur
   navigasi stabil; pertahankan atribusi MIT di About/README/PRIVACY.
10. **Git:** satu branch per fase (`feature/phase-1-shell`, dst.), commit kecil, tidak mencampur
    sinkronisasi upstream; sebelum merge, `git fetch upstream` dan pastikan tidak ada konflik
    integration point.

---

## 9. Ringkasan Keputusan Desain

- Bottom navigation 4 item: **Home, Shorts, Subscriptions, You**; tombol Create dihapus (18 Desember 2026).
- Home memakai top app bar + chips + kartu video ala YouTube; drawer tidak lagi menjadi navigasi utama.
- Semua section lama dipertahankan dan dipetakan ke tab/menu baru.
- Tema Light/Dark/Pure black memakai mekanisme yang sudah ada; token warna diperbarui ke palet YouTube
  (aksen merah).
- Player tetap memakai engine dan layar yang ada; yang berubah adalah tampilan, sheet, dan pemecahan
  kelas besar.
- Komentar tetap read-only; tombol Create/upload dihapus karena belum didukung engine.
- Implementasi dilakukan bertahap sesuai [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).
