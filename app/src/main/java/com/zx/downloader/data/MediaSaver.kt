package com.zx.downloader.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

/** Menyalin hasil unduhan ke folder publik: Download/Zx Downloader. */
object MediaSaver {

    const val FOLDER = "Zx Downloader"

    fun mimeOf(file: File): String = when (file.extension.lowercase()) {
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        "mkv" -> "video/x-matroska"
        "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "wav" -> "audio/wav"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "application/octet-stream"
    }

    fun save(context: Context, src: File, mime: String, subFolder: String? = null): Uri {
        val folder = if (subFolder.isNullOrBlank()) FOLDER else "$FOLDER/$subFolder"
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, src.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("Gagal membuat file di folder Download")
            try {
                resolver.openOutputStream(uri)?.use { out ->
                    src.inputStream().use { it.copyTo(out, 256 * 1024) }
                } ?: throw IOException("Gagal menulis file")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
            uri
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), folder)
            if (!dir.exists() && !dir.mkdirs()) throw IOException("Tidak bisa membuat folder Download/$folder")
            var dest = File(dir, src.name)
            var n = 1
            while (dest.exists()) {
                dest = File(dir, "${src.nameWithoutExtension} ($n).${src.extension}")
                n++
            }
            src.copyTo(dest)
            MediaScannerConnection.scanFile(context, arrayOf(dest.absolutePath), arrayOf(mime), null)
            FileProvider.getUriForFile(context, context.packageName + ".files", dest)
        }
    }

    fun delete(context: Context, uri: Uri): Boolean = try {
        if (uri.authority == context.packageName + ".files") {
            // Android 9 ke bawah: hapus lewat path asli.
            val name = uri.path?.removePrefix("/external/") ?: return false
            @Suppress("DEPRECATION")
            File(Environment.getExternalStorageDirectory(), name).delete()
        } else {
            context.contentResolver.delete(uri, null, null) > 0
        }
    } catch (_: Exception) {
        false
    }
}
