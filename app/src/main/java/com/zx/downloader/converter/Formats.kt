package com.zx.downloader.converter

import android.net.Uri

enum class Kind(val label: String) {
    VIDEO("Video"),
    AUDIO("Audio/Musik"),
    IMAGE("Gambar"),
    PDF("PDF"),
    DOCX("Word"),
    XLSX("Excel"),
    PPTX("PowerPoint"),
    CSV("CSV"),
    TEXT("Teks"),
    UNSUPPORTED("Tidak didukung"),
}

/** File yang dipilih pengguna (belum disalin). */
data class PickedFile(val uri: Uri, val name: String, val size: Long, val mime: String) {
    val ext get() = name.substringAfterLast('.', "").lowercase()
    val kind get() = Formats.kindOf(name, mime)
}

/** Format tujuan konversi. */
data class Target(
    val id: String,
    val label: String,
    val ext: String,
    val note: String = "",
    /** true = semua file input digabung jadi satu file output. */
    val merge: Boolean = false,
)

class ConvertException(message: String) : Exception(message)

object Formats {
    private val videoExt = setOf("mp4", "mkv", "webm", "mov", "avi", "3gp", "flv", "ts", "m4v", "wmv", "mpeg", "mpg")
    private val audioExt = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "wma", "amr", "aiff", "mka")
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "bmp", "gif")
    private val textExt = setOf("txt", "md", "log", "json", "xml", "html", "htm", "srt", "vtt")
    private val legacyExt = setOf("doc", "xls", "ppt", "odt", "ods", "odp", "rtf", "pages", "numbers", "key")

    fun kindOf(name: String, mime: String): Kind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext in videoExt -> if (mime.startsWith("audio")) Kind.AUDIO else Kind.VIDEO
            ext in audioExt -> Kind.AUDIO
            ext in imageExt -> Kind.IMAGE
            ext == "pdf" -> Kind.PDF
            ext == "docx" -> Kind.DOCX
            ext == "xlsx" || ext == "xlsm" -> Kind.XLSX
            ext == "pptx" -> Kind.PPTX
            ext == "csv" || ext == "tsv" -> Kind.CSV
            ext in textExt -> Kind.TEXT
            ext in legacyExt -> Kind.UNSUPPORTED
            mime.startsWith("video") -> Kind.VIDEO
            mime.startsWith("audio") -> Kind.AUDIO
            mime.startsWith("image") -> Kind.IMAGE
            mime == "application/pdf" -> Kind.PDF
            mime.startsWith("text/") -> Kind.TEXT
            else -> Kind.UNSUPPORTED
        }
    }

    fun unsupportedReason(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return if (ext in legacyExt) {
            "Format .$ext belum didukung. Buka di Word/Excel/PowerPoint/WPS lalu simpan sebagai .docx, .xlsx, atau .pptx dulu."
        } else {
            "Jenis file ini (.${ext.ifEmpty { "?" }}) belum didukung."
        }
    }

    /**
     * Daftar format tujuan untuk jenis file tertentu.
     * [encoders] = encoder FFmpeg yang tersedia di perangkat (null = belum diketahui).
     */
    fun targets(kind: Kind, count: Int, encoders: Set<String>?): List<Target> {
        fun has(vararg e: String) = encoders == null || e.any { it in encoders }
        val list = when (kind) {
            Kind.VIDEO -> buildList {
                add(Target("mp4", "MP4 (H.264)", "mp4", "Paling cocok untuk semua HP dan WhatsApp"))
                add(Target("mp4_720", "Kompres MP4 720p", "mp4", "Ukuran lebih kecil, kualitas HD"))
                add(Target("mp4_480", "Kompres MP4 480p", "mp4", "Ukuran paling kecil"))
                add(Target("mkv_copy", "MKV (tanpa encode ulang)", "mkv", "Sangat cepat, kualitas sama persis"))
                if (has("libvpx-vp9", "libvpx")) add(Target("webm", "WEBM", "webm", "Format web, proses lebih lama"))
                add(Target("gif", "GIF animasi", "gif", "Diambil 15 detik pertama, lebar 480px"))
                if (has("libmp3lame")) add(Target("mp3_192", "Ambil audio → MP3 192 kbps", "mp3"))
                add(Target("m4a", "Ambil audio → M4A (AAC)", "m4a"))
                add(Target("wav", "Ambil audio → WAV", "wav", "Tanpa kompresi, file besar"))
                add(Target("cmp_vid_small", "Kompres: ukuran kecil (resolusi tetap)", "mp4", "Kualitas turun sedikit, file jauh lebih kecil"))
                add(Target("cmp_vid_360", "Kompres: 360p (paling kecil)", "mp4", "Cocok untuk dikirim lewat chat"))
            }
            Kind.AUDIO -> buildList {
                if (has("libmp3lame")) {
                    add(Target("mp3_320", "MP3 320 kbps", "mp3", "Kualitas tertinggi"))
                    add(Target("mp3_192", "MP3 192 kbps", "mp3"))
                    add(Target("mp3_128", "MP3 128 kbps", "mp3", "Ukuran kecil"))
                }
                add(Target("m4a", "M4A (AAC 192 kbps)", "m4a"))
                add(Target("wav", "WAV", "wav", "Tanpa kompresi, file besar"))
                add(Target("flac", "FLAC", "flac", "Lossless, lebih kecil dari WAV"))
                if (has("libvorbis", "libopus")) add(Target("ogg", "OGG", "ogg"))
                add(Target("cmp_aud_96", "Kompres: M4A 96 kbps", "m4a", "Ukuran kecil, kualitas masih bagus"))
                add(Target("cmp_aud_64", "Kompres: M4A 64 kbps mono", "m4a", "Paling kecil, cocok untuk suara/ceramah"))
            }
            Kind.IMAGE -> buildList {
                if (count > 1) add(Target("img_pdf", "Gabung jadi 1 PDF", "pdf", "Urutan sesuai pilihan", merge = true))
                add(Target("jpg", "JPG", "jpg"))
                add(Target("png", "PNG", "png", "Tanpa kehilangan kualitas"))
                add(Target("webp", "WEBP", "webp", "Ukuran kecil"))
                if (count == 1) add(Target("img_pdf", "PDF", "pdf"))
                add(Target("cmp_img_med", "Kompres: sedang (maks 1920px)", "jpg", "Hasil JPG, kualitas masih tajam"))
                add(Target("cmp_img_small", "Kompres: kecil (maks 1280px)", "jpg", "Hasil JPG, ukuran paling kecil"))
            }
            Kind.PDF -> listOf(
                Target("pdf_docx", "Word (.docx)", "docx", "Teks saja, tanpa gambar/tata letak asli"),
                Target("pdf_txt", "TXT", "txt", "Ambil semua teks"),
                Target("pdf_jpg", "JPG per halaman", "jpg", "Setiap halaman jadi 1 gambar"),
                Target("pdf_png", "PNG per halaman", "png"),
                Target("cmp_pdf", "Kompres ukuran PDF", "pdf", "Tiap halaman jadi gambar; teks tidak bisa diseleksi lagi"),
            )
            Kind.DOCX -> listOf(
                Target("docx_pdf", "PDF", "pdf", "Teks, judul, huruf tebal/miring, dan tabel"),
                Target("docx_txt", "TXT", "txt"),
                Target("cmp_office", "Kompres ukuran file (.docx)", "docx", "Gambar di dalamnya diperkecil, isi tetap sama"),
            )
            Kind.XLSX -> listOf(
                Target("xlsx_pdf", "PDF", "pdf", "Setiap sheet jadi tabel"),
                Target("xlsx_csv", "CSV", "csv", "1 file CSV per sheet"),
                Target("cmp_office", "Kompres ukuran file (.xlsx)", "xlsx", "Isi dan rumus tetap sama"),
            )
            Kind.PPTX -> listOf(
                Target("pptx_pdf", "PDF", "pdf", "Teks per slide, tanpa gambar/desain"),
                Target("pptx_txt", "TXT", "txt"),
                Target("cmp_office", "Kompres ukuran file (.pptx)", "pptx", "Gambar di dalamnya diperkecil, desain tetap sama"),
            )
            Kind.CSV -> listOf(
                Target("csv_xlsx", "Excel (.xlsx)", "xlsx"),
                Target("csv_pdf", "PDF", "pdf", "Ditampilkan sebagai tabel"),
            )
            Kind.TEXT -> listOf(
                Target("txt_pdf", "PDF", "pdf"),
                Target("txt_docx", "Word (.docx)", "docx"),
            )
            Kind.UNSUPPORTED -> emptyList()
        }
        val zip = Target("zip", "ZIP (kompres jadi satu arsip)", "zip", "Bisa untuk semua jenis file", merge = true)
        return list + zip
    }

    fun mimeOf(ext: String): String = when (ext.lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "mov" -> "video/quicktime"
        "gif" -> "image/gif"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "ogg", "opus" -> "audio/ogg"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "zip" -> "application/zip"
        "csv" -> "text/csv"
        "txt" -> "text/plain"
        else -> "application/octet-stream"
    }
}
