# Zx Downloader

Aplikasi Android native (Kotlin + Jetpack Compose) untuk mengunduh video dan musik dari link **YouTube, TikTok, Instagram, dan Facebook**, dengan pilihan kualitas. Semua proses berjalan di HP memakai **yt-dlp + FFmpeg** yang dibawa di dalam aplikasi, tanpa server.

## Fitur
- Tempel link atau **Bagikan → Zx Downloader** langsung dari aplikasi YouTube/TikTok/IG/FB
- Pilihan kualitas video (360p sampai 4K/8K sesuai yang tersedia) dalam MP4
- Mode musik: MP3 320/192/128 kbps atau M4A kualitas asli
- Antrean unduhan yang tetap berjalan di latar belakang, dengan notifikasi progres
- File tersimpan di **Download/Zx Downloader** (muncul di Galeri dan pemutar musik)
- Riwayat: buka, bagikan, hapus
- Perbarui yt-dlp dari dalam aplikasi (otomatis dicek sekali sehari)

## Build
APK di-build otomatis oleh GitHub Actions setiap push ke `main`, lalu diunggah ke tab **Releases**.

Agar APK baru bisa dipasang menimpa versi lama, tambahkan secrets repo: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Tanpa secrets, APK ditandatangani kunci debug sementara.

## Catatan
Gunakan untuk konten milik sendiri atau yang diizinkan pemiliknya.
