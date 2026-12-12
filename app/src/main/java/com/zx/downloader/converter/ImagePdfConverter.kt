package com.zx.downloader.converter

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/** Konversi gambar dan PDF memakai API bawaan Android (+ PDFBox untuk ambil teks PDF). */
object ImagePdfConverter {

    // ---------------------------------------------------------------- Gambar

    /** Decode gambar dengan batas ukuran dan rotasi EXIF yang benar. */
    fun decode(file: File, maxSide: Int): Bitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw ConvertException("Gambar tidak bisa dibaca: ${file.name}")
        var sample = 1
        while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        var bmp = BitmapFactory.decodeFile(file.absolutePath, opts)
            ?: throw ConvertException("Gambar tidak bisa dibaca: ${file.name}")

        val scale = maxSide.toFloat() / maxOf(bmp.width, bmp.height)
        val rotation = try {
            when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }
        if (scale < 1f || rotation != 0f) {
            val m = Matrix()
            if (scale < 1f) m.postScale(scale, scale)
            if (rotation != 0f) m.postRotate(rotation)
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (out !== bmp) bmp.recycle()
            bmp = out
        }
        return bmp
    }

    fun convertImage(input: File, target: Target, out: File) {
        val bmp = decode(input, 6000)
        try {
            val (format, quality) = when (target.id) {
                "png" -> Bitmap.CompressFormat.PNG to 100
                "webp" -> (if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
                else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP) to 85
                else -> Bitmap.CompressFormat.JPEG to 92
            }
            val toWrite = if (format == Bitmap.CompressFormat.JPEG && bmp.hasAlpha()) {
                // JPG tidak punya transparansi: beri latar putih
                Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also {
                    val c = Canvas(it)
                    c.drawColor(Color.WHITE)
                    c.drawBitmap(bmp, 0f, 0f, null)
                }
            } else bmp
            out.outputStream().use { toWrite.compress(format, quality, it) }
            if (toWrite !== bmp) toWrite.recycle()
        } finally {
            bmp.recycle()
        }
    }

    /** Satu atau beberapa gambar menjadi satu PDF A4 (satu gambar per halaman). */
    suspend fun imagesToPdf(inputs: List<File>, out: File, onProgress: (Float) -> Unit) {
        val doc = PdfDocument()
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        try {
            inputs.forEachIndexed { i, f ->
                currentCoroutineContext().ensureActive()
                val bmp = decode(f, 2200)
                val landscape = bmp.width > bmp.height
                val w = if (landscape) 842 else 595
                val h = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, i + 1).create())
                val m = 24f
                val s = minOf((w - 2 * m) / bmp.width, (h - 2 * m) / bmp.height)
                val dw = bmp.width * s
                val dh = bmp.height * s
                val left = (w - dw) / 2
                val top = (h - dh) / 2
                page.canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), paint)
                doc.finishPage(page)
                bmp.recycle()
                onProgress((i + 1f) / inputs.size)
            }
            out.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- PDF

    /** Setiap halaman PDF menjadi gambar. Mengembalikan daftar file. */
    suspend fun pdfToImages(input: File, png: Boolean, outDir: File, baseName: String, onProgress: (Float) -> Unit): List<File> {
        val pfd = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(pfd)
        } catch (e: SecurityException) {
            pfd.close()
            throw ConvertException("PDF ini dikunci kata sandi, tidak bisa dibuka.")
        } catch (e: Exception) {
            pfd.close()
            throw ConvertException("PDF rusak atau tidak bisa dibaca.")
        }
        val results = mutableListOf<File>()
        try {
            val count = renderer.pageCount
            val digits = count.toString().length.coerceAtLeast(2)
            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()
                renderer.openPage(i).use { page ->
                    // ±150 dpi, maksimal 2480 px di sisi terpanjang
                    var scale = 150f / 72f
                    val longest = maxOf(page.width, page.height) * scale
                    if (longest > 2480f) scale *= 2480f / longest
                    val bw = (page.width * scale).toInt().coerceAtLeast(1)
                    val bh = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val f = File(outDir, "${baseName}_hal-${(i + 1).toString().padStart(digits, '0')}.${if (png) "png" else "jpg"}")
                    f.outputStream().use {
                        bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
                    }
                    bmp.recycle()
                    results += f
                }
                onProgress((i + 1f) / count)
            }
        } finally {
            renderer.close()
            pfd.close()
        }
        return results
    }

    /** Ambil teks PDF per halaman. */
    suspend fun pdfText(input: File, onProgress: (Float) -> Unit): List<String> {
        val doc = try {
            PDDocument.load(input)
        } catch (e: InvalidPasswordException) {
            throw ConvertException("PDF ini dikunci kata sandi, tidak bisa dibuka.")
        } catch (e: Exception) {
            throw ConvertException("PDF rusak atau tidak bisa dibaca.")
        }
        try {
            val stripper = PDFTextStripper()
            val count = doc.numberOfPages
            val pages = (1..count).map { n ->
                currentCoroutineContext().ensureActive()
                stripper.startPage = n
                stripper.endPage = n
                val t = stripper.getText(doc)
                onProgress(n.toFloat() / count)
                t
            }
            if (pages.all { it.isBlank() }) {
                throw ConvertException("PDF ini berupa hasil scan/gambar, jadi teksnya tidak bisa diambil. Coba konversi ke JPG.")
            }
            return pages
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------- Kompresi

    fun compressImage(input: File, id: String, out: File) {
        val (maxSide, q) = if (id == "cmp_img_small") 1280 to 60 else 1920 to 78
        val bmp = decode(input, maxSide)
        try {
            val flat = if (bmp.hasAlpha()) {
                Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also {
                    val c = Canvas(it); c.drawColor(Color.WHITE); c.drawBitmap(bmp, 0f, 0f, null)
                }
            } else bmp
            out.outputStream().use { flat.compress(Bitmap.CompressFormat.JPEG, q, it) }
            if (flat !== bmp) flat.recycle()
        } finally {
            bmp.recycle()
        }
    }

    /** Kecilkan PDF dengan merender ulang tiap halaman jadi JPEG. Teks tidak bisa diseleksi lagi. */
    suspend fun compressPdf(input: File, out: File, onProgress: (Float) -> Unit) {
        val pfd = ParcelFileDescriptor.open(input, ParcelFileDescriptor.MODE_READ_ONLY)
        val renderer = try {
            PdfRenderer(pfd)
        } catch (e: SecurityException) {
            pfd.close(); throw ConvertException("PDF ini dikunci kata sandi, tidak bisa dibuka.")
        } catch (e: Exception) {
            pfd.close(); throw ConvertException("PDF rusak atau tidak bisa dibaca.")
        }
        val doc = com.tom_roush.pdfbox.pdmodel.PDDocument()
        try {
            val count = renderer.pageCount
            for (i in 0 until count) {
                currentCoroutineContext().ensureActive()
                renderer.openPage(i).use { page ->
                    val w = page.width.toFloat()
                    val h = page.height.toFloat()
                    var scale = 110f / 72f
                    val longest = maxOf(w, h) * scale
                    if (longest > 1700f) scale *= 1700f / longest
                    val bmp = Bitmap.createBitmap((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val pdPage = com.tom_roush.pdfbox.pdmodel.PDPage(com.tom_roush.pdfbox.pdmodel.common.PDRectangle(w, h))
                    doc.addPage(pdPage)
                    val img = com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromImage(doc, bmp, 0.6f)
                    com.tom_roush.pdfbox.pdmodel.PDPageContentStream(doc, pdPage).use { it.drawImage(img, 0f, 0f, w, h) }
                    bmp.recycle()
                }
                onProgress((i + 1f) / count)
            }
            doc.save(out)
        } finally {
            doc.close(); renderer.close(); pfd.close()
        }
        if (out.length() >= input.length() * 0.95) {
            throw ConvertException("PDF ini sudah kecil (kebanyakan teks), hasil kompres tidak lebih kecil.")
        }
    }
}
