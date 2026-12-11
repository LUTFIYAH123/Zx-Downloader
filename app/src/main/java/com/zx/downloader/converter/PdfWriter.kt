package com.zx.downloader.converter

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

/**
 * Menulis dokumen (paragraf + tabel) ke PDF A4 memakai PdfDocument bawaan Android.
 * Teks dibungkus otomatis dan dipecah ke halaman berikutnya bila penuh.
 */
class PdfWriter(private val landscape: Boolean = false) {

    private val pageW = if (landscape) 842 else 595
    private val pageH = if (landscape) 595 else 842
    private val margin = 40f
    private val contentW = pageW - 2 * margin
    private val bottom = pageH - margin - 14f // sisakan ruang nomor halaman

    private val doc = PdfDocument()
    private var page: PdfDocument.Page? = null
    private var canvas: Canvas? = null
    private var y = margin
    private var pageNo = 0

    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.GRAY
        textSize = 8f
        textAlign = Paint.Align.CENTER
    }
    private val linePaint = Paint().apply {
        color = Color.rgb(170, 170, 170)
        strokeWidth = 0.6f
        style = Paint.Style.STROKE
    }
    private val headerFill = Paint().apply { color = Color.rgb(236, 236, 244) }

    private fun ensurePage() {
        if (page == null) {
            pageNo++
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNo).create()
            page = doc.startPage(info)
            canvas = page!!.canvas
            y = margin
        }
    }

    private fun finishPage() {
        val p = page ?: return
        canvas?.drawText(pageNo.toString(), pageW / 2f, pageH - margin / 2f, numberPaint)
        doc.finishPage(p)
        page = null
        canvas = null
    }

    fun pageBreak() {
        if (page != null && y > margin) finishPage()
    }

    private fun paintFor(style: PStyle) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = when (style) {
            PStyle.TITLE -> 20f
            PStyle.H1 -> 16f
            PStyle.H2 -> 13.5f
            PStyle.H3 -> 12f
            else -> 10.5f
        }
        if (style != PStyle.NORMAL && style != PStyle.LIST) typeface = Typeface.DEFAULT_BOLD
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Int, maxLines: Int = Int.MAX_VALUE): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(10))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.15f)
            .setIncludePad(false)
            .setMaxLines(maxLines)
            .setEllipsize(if (maxLines != Int.MAX_VALUE) TextUtils.TruncateAt.END else null)
            .build()

    /** Gambar layout panjang, dipecah per baris ke beberapa halaman bila perlu. */
    private fun drawFlowing(l: StaticLayout, indent: Float, spaceAfter: Float) {
        var line = 0
        while (line < l.lineCount) {
            ensurePage()
            val avail = bottom - y
            var end = line
            while (end < l.lineCount && l.getLineBottom(end) - l.getLineTop(line) <= avail) end++
            if (end == line) {
                if (y > margin) {
                    finishPage(); continue
                }
                end = line + 1
            }
            val c = canvas!!
            val top = l.getLineTop(line).toFloat()
            val bot = l.getLineBottom(end - 1).toFloat()
            c.save()
            c.translate(margin + indent, y - top)
            c.clipRect(0f, top, contentW, bot)
            l.draw(c)
            c.restore()
            y += bot - top
            line = end
            if (line < l.lineCount) finishPage()
        }
        y += spaceAfter
    }

    fun paragraph(p: Block.Para) {
        val style = p.style
        val sb = SpannableStringBuilder()
        if (style == PStyle.LIST) sb.append("•  ")
        for (r in p.runs) {
            val start = sb.length
            sb.append(r.text)
            val end = sb.length
            if (end > start) {
                if (r.bold && r.italic) sb.setSpan(StyleSpan(Typeface.BOLD_ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                else if (r.bold) sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                else if (r.italic) sb.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (r.underline) sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        val paint = paintFor(style)
        if (sb.isEmpty()) {
            ensurePage()
            y += paint.textSize * 0.9f
            if (y > bottom) finishPage()
            return
        }
        val indent = if (style == PStyle.LIST) 12f else 0f
        val spaceBefore = when (style) {
            PStyle.TITLE, PStyle.H1 -> 8f
            PStyle.H2, PStyle.H3 -> 5f
            else -> 0f
        }
        ensurePage()
        if (y > margin) y += spaceBefore
        drawFlowing(layout(sb, paint, (contentW - indent).toInt()), indent, if (style == PStyle.LIST) 2f else 5f)
    }

    /**
     * Gambar tabel berbingkai. Lebar kolom sebanding isinya, ukuran huruf diperkecil bila kolom banyak.
     * Baris pertama dianggap judul kolom dan diulang di setiap halaman baru.
     */
    suspend fun table(t: Block.Table, headerRow: Boolean = true) {
        val rows = t.rows.filter { r -> r.any { it.isNotBlank() } }
        t.title?.let { paragraph(Block.Para(listOf(Run(it)), PStyle.H2)) }
        if (rows.isEmpty()) {
            paragraph(Block.Para(listOf(Run("(kosong)", italic = true))))
            return
        }
        val cols = rows.maxOf { it.size }.coerceAtLeast(1)
        val weights = FloatArray(cols) { c ->
            rows.take(300).maxOf { r -> (r.getOrNull(c)?.length ?: 0).coerceIn(3, 40) }.toFloat()
        }
        val natural = weights.sum() * 5.2f // perkiraan lebar pada huruf 9pt
        val fontSize = if (natural > contentW) (9f * contentW / natural).coerceIn(5f, 9f) else 9f
        val totalW = weights.sum()
        val colW = FloatArray(cols) { weights[it] / totalW * contentW }
        val pad = 3f
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = fontSize }
        val boldPaint = TextPaint(paint).apply { typeface = Typeface.DEFAULT_BOLD }

        fun rowLayouts(r: List<String>, header: Boolean) = List(cols) { c ->
            layout((r.getOrNull(c) ?: "").take(500), if (header) boldPaint else paint, (colW[c] - 2 * pad).toInt(), 6)
        }

        fun drawRow(ls: List<StaticLayout>, header: Boolean) {
            val h = ls.maxOf { it.height } + 2 * pad
            if (y + h > bottom && y > margin) finishPage()
            ensurePage()
            val c = canvas!!
            var x = margin
            if (header) c.drawRect(margin, y, margin + contentW, y + h, headerFill)
            for (i in 0 until cols) {
                c.save()
                c.translate(x + pad, y + pad)
                ls[i].draw(c)
                c.restore()
                c.drawRect(x, y, x + colW[i], y + h, linePaint)
                x += colW[i]
            }
            y += h
        }

        val header = if (headerRow) rowLayouts(rows.first(), true) else null
        rows.forEachIndexed { i, r ->
            if (i % 50 == 0) currentCoroutineContext().ensureActive()
            val isHeader = headerRow && i == 0
            val ls = if (isHeader) header!! else rowLayouts(r, false)
            val h = ls.maxOf { it.height } + 2 * pad
            if (!isHeader && y + h > bottom && y > margin) {
                finishPage()
                if (header != null) drawRow(header, true)
            }
            drawRow(ls, isHeader)
        }
        y += 10f
    }

    suspend fun writeAll(blocks: List<Block>) {
        blocks.forEachIndexed { i, b ->
            if (i % 100 == 0) currentCoroutineContext().ensureActive()
            when (b) {
                is Block.Para -> paragraph(b)
                is Block.Table -> table(b)
                Block.PageBreak -> pageBreak()
            }
        }
    }

    fun save(out: File) {
        if (pageNo == 0) {
            ensurePage()
        }
        finishPage()
        out.outputStream().use { doc.writeTo(it) }
        doc.close()
    }
}
