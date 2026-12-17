# Indeks Dokumentasi Proyek YouTube Neo

Dokumen ini adalah pintu masuk dokumentasi proyek. Semua dokumen lain di folder ini adalah
referensi resmi; hindari menduplikasi isi, tautkan saja.

## Dokumen Proyek (milik fork YouTube Neo)

| Dokumen | Isi |
|---|---|
| [STAGE_1_FOUNDATION.md](STAGE_1_FOUNDATION.md) | Tahap 1: fork, remote Git, identitas aplikasi, lingkungan build, signing, `.gitignore`, build & instalasi APK dasar |
| [AUDIT_TAHAP_2.md](AUDIT_TAHAP_2.md) | Tahap 2: audit arsitektur, inventarisasi fitur, temuan teknis, evaluasi struktur kode, sinkronisasi upstream, verifikasi Home + playback |
| [ISSUE_REGISTER.md](ISSUE_REGISTER.md) | Registri seluruh error/kendala (E-01 s.d. E-29): penyebab, solusi, status penyelesaian |
| [UI_UX_DESIGN.md](UI_UX_DESIGN.md) | Tahap 3: rancangan UI/UX ala YouTube Android (navigasi bawah, halaman, wireframe, sistem desain, responsivitas, pemetaan ke source code) |
| [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) | Strategi teknis dan urutan implementasi Fase 0–6 beserta dependensi, kriteria selesai, dan peta masalah → fase |
| [IMPLEMENTATION_STAGE.md](IMPLEMENTATION_STAGE.md) | Catatan implementasi pertama: perubahan source code, keputusan teknis, error E-30/E-31, hasil build/uji emulator, status fitur aktual, dan keterbatasan |

## Dokumen Sumber (warisan SmarterTube/SmartTube)

Dokumen ini berasal dari repository sumber dan masih menjadi acuan teknis untuk aturan upstream,
rilis, dan fitur. Sebagian masih menyebut "SmarterTube" (lihat E-10).

| Dokumen | Isi |
|---|---|
| [FEATURE_MATRIX.md](FEATURE_MATRIX.md) | Status fitur menurut sumber (diperbarui ulang di AUDIT_TAHAP_2 §4) |
| [KNOWN_ISSUES.md](KNOWN_ISSUES.md) | Masalah yang diketahui di sumber |
| [VERSIONING.md](VERSIONING.md) | Skema versi `v<produk>+st<upstream>` |
| [RELEASE_PROCESS.md](RELEASE_PROCESS.md), [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md) | Proses dan checklist rilis |
| [UPDATER_COMPATIBILITY.md](UPDATER_COMPATIBILITY.md) | Aturan pemilih update & aset APK |
| [upstream-merge.md](upstream-merge.md) | Integration point dan cara sinkronisasi upstream |
| [design/](design/) | Dokumen desain fitur sumber (mini-player, offline, cast, network resume, dll.) |
| `../README.md`, `../PRIVACY.md` | README dan kebijakan privasi sumber (perlu pembaruan branding) |

## Aturan Pembaruan Dokumentasi

1. Setiap error/kendala baru dicatat di [ISSUE_REGISTER.md](ISSUE_REGISTER.md) dengan ID berikutnya
   dan status yang jelas.
2. Perubahan desain dicatat di [UI_UX_DESIGN.md](UI_UX_DESIGN.md); perubahan urutan kerja di
   [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md).
3. Fakta baru dari pengujian (build, perangkat, hasil uji) dicatat di dokumen tahap terkait; jangan
   menyalin isi yang sama ke beberapa dokumen.
4. Dokumen sumber SmarterTube tidak diubah kecuali diperlukan; perbedaan fork dicatat di dokumen
   proyek ini.
