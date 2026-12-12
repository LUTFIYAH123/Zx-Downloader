package com.zx.downloader.converter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Kompresi file: arsip ZIP untuk semua jenis file, dan pengecilan isi dokumen Office. */
object Compressor {

    /** Gabungkan file apa pun menjadi satu ZIP. [names] = nama asli tiap file. */
    suspend fun zip(inputs: List<File>, names: List<String>, out: File, onProgress: (Float) -> Unit) {
        val total = inputs.sumOf { it.length() }.coerceAtLeast(1L)
        var done = 0L
        val used = mutableSetOf<String>()
        ZipOutputStream(out.outputStream().buffered(256 * 1024)).use { z ->
            z.setLevel(Deflater.BEST_COMPRESSION)
            inputs.forEachIndexed { i, f ->
                var name = names[i].replace(Regex("""[\\/]"""), "_")
                var n = 1
                while (!used.add(name.lowercase())) {
                    name = name.substringBeforeLast('.', name) + " ($n)" +
                        (if (names[i].contains('.')) "." + names[i].substringAfterLast('.') else "")
                    n++
                }
                z.putNextEntry(ZipEntry(name))
                f.inputStream().buffered().use { src ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val r = src.read(buf)
                        if (r < 0) break
                        z.write(buf, 0, r)
                        done += r
                        currentCoroutineContext().ensureActive()
                        onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
                z.closeEntry()
            }
        }
    }

    /**
     * Kecilkan .docx/.xlsx/.pptx: gambar di dalamnya diperkecil dan arsip dikompres maksimal.
     * Tulisan dan tata letak tidak berubah.
     */
    suspend fun compressOffice(input: File, out: File, onProgress: (Float) -> Unit) {
        val zip = try { ZipFile(input) } catch (e: Exception) {
            throw ConvertException("File rusak atau terkunci kata sandi.")
        }
        zip.use { zf ->
            val entries = zf.entries().toList().filter { !it.isDirectory }
            ZipOutputStream(out.outputStream().buffered(256 * 1024)).use { z ->
                z.setLevel(Deflater.BEST_COMPRESSION)
                entries.forEachIndexed { i, e ->
                    currentCoroutineContext().ensureActive()
                    val bytes = zf.getInputStream(e).use { it.readBytes() }
                    val lower = e.name.lowercase()
                    val isJpg = lower.endsWith(".jpg") || lower.endsWith(".jpeg")
                    val isPng = lower.endsWith(".png")
                    val data = if ((isJpg || isPng) && bytes.size > 40 * 1024) shrinkImage(bytes, isPng) ?: bytes else bytes
                    z.putNextEntry(ZipEntry(e.name))
                    z.write(data)
                    z.closeEntry()
                    onProgress((i + 1f) / entries.size)
                }
            }
        }
        if (out.length() >= input.length() * 0.98) {
            throw ConvertException("File ini sudah cukup kecil, tidak banyak yang bisa dikompres.")
        }
    }

    private fun shrinkImage(bytes: ByteArray, png: Boolean): ByteArray? = try {
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, b)
        var sample = 1
        while (b.outWidth / sample > 3200 || b.outHeight / sample > 3200) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        if (bmp == null) null else {
            val longest = maxOf(bmp.width, bmp.height)
            if (longest > 1600) {
                val s = 1600f / longest
                val scaled = Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
                if (scaled !== bmp) bmp.recycle()
                bmp = scaled
            }
            val bos = java.io.ByteArrayOutputStream()
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, if (png) 100 else 70, bos)
            bmp.recycle()
            val r = bos.toByteArray()
            if (r.size < bytes.size) r else null
        }
    } catch (_: Throwable) {
        null
    }
}
