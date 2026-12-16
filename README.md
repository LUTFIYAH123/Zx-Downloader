# Zx Downloader

Aplikasi Android native (Kotlin + Jetpack Compose) untuk mengunduh video dan musik dari link **YouTube, TikTok, Instagram, Facebook, dan Pinterest**, dengan pilihan kualitas. Semua proses berjalan di HP memakai **yt-dlp + FFmpeg** yang dibawa di dalam aplikasi, tanpa server.

## Fitur
- Mendukung ribuan situs lewat yt-dlp (termasuk pembaca umum untuk situs yang punya video tertanam); video berbayar/DRM tidak bisa
- Tempel link atau **Bagikan → Zx Downloader** langsung dari aplikasi YouTube/TikTok/IG/FB/Pinterest
- Pilihan kualitas video (360p sampai 4K/8K sesuai yang tersedia) dalam MP4
- Mode musik: MP3 320/192/128 kbps atau M4A kualitas asli
- Antrean unduhan yang tetap berjalan di latar belakang, dengan notifikasi progres
- File tersimpan di **Download/Zx Downloader** (muncul di Galeri dan pemutar musik)
- Riwayat: buka, bagikan, hapus
- Perbarui yt-dlp dari dalam aplikasi (otomatis dicek sekali sehari)

## Konversi file (offline)
| Dari | Ke |
|---|---|
| Video | MP4, kompres 720p/480p, MKV, WEBM, GIF, MP3, M4A, WAV |
| Musik | MP3, M4A, WAV, FLAC, OGG |
| Gambar | JPG, PNG, WEBP, PDF (gabung banyak gambar) |
| PDF | Word, TXT, JPG/PNG per halaman |
| Word (.docx) | PDF, TXT |
| Excel (.xlsx) | PDF, CSV |
| PowerPoint (.pptx) | PDF, TXT |
| CSV | Excel, PDF |
| TXT | PDF, Word |

**Kompres:** video (kecil/360p), musik (M4A 96/64 kbps), gambar (JPG sedang/kecil), PDF, Word/Excel/PowerPoint (gambar di dalamnya diperkecil), dan **ZIP untuk semua jenis file**.

Konversi dokumen membawa teks, judul, huruf tebal/miring, dan tabel; gambar di dalam dokumen dan tata letak rumit tidak ikut.

## Build
APK di-build otomatis oleh GitHub Actions setiap push ke `main`, lalu diunggah ke tab **Releases**.

Agar APK baru bisa dipasang menimpa versi lama, tambahkan secrets repo: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Tanpa secrets, APK ditandatangani kunci debug sementara.

## Catatan
Gunakan untuk konten milik sendiri atau yang diizinkan pemiliknya.
