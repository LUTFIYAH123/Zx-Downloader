package com.zx.downloader.converter

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** Pembaca ringan untuk DOCX, XLSX, dan PPTX (format Office Open XML = zip berisi XML). */
object OfficeReader {

    private fun parser(input: InputStream): XmlPullParser = Xml.newPullParser().apply {
        setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        setInput(input, "UTF-8")
    }

    private fun openZip(file: File): ZipFile = try {
        ZipFile(file)
    } catch (e: Exception) {
        throw ConvertException("File rusak atau terkunci kata sandi, tidak bisa dibaca.")
    }

    private fun XmlPullParser.attr(name: String): String? = getAttributeValue(null, name)

    private fun isOn(p: XmlPullParser): Boolean {
        val v = p.attr("w:val") ?: return true
        return v != "0" && v != "false" && v != "none"
    }

    // ---------------------------------------------------------------- DOCX

    fun readDocx(file: File): List<Block> = openZip(file).use { zip ->
        val entry = zip.getEntry("word/document.xml") ?: throw ConvertException("Isi dokumen Word tidak ditemukan.")
        val p = zip.getInputStream(entry).use { stream -> parseDocx(parser(stream)) }
        p
    }

    private fun styleOf(v: String): PStyle {
        val s = v.lowercase()
        val digit = s.lastOrNull { it.isDigit() }
        return when {
            s.contains("title") -> PStyle.TITLE
            (s.contains("heading") || s.contains("judul")) && digit == '1' -> PStyle.H1
            (s.contains("heading") || s.contains("judul")) && digit == '2' -> PStyle.H2
            s.contains("heading") || s.contains("judul") -> PStyle.H3
            s.contains("list") -> PStyle.LIST
            else -> PStyle.NORMAL
        }
    }

    private fun parseDocx(p: XmlPullParser): List<Block> {
        val blocks = mutableListOf<Block>()
        var runs = mutableListOf<Run>()
        var style = PStyle.NORMAL
        var inRun = false
        var inRunProps = false
        var bold = false
        var italic = false
        var underline = false
        var tableDepth = 0
        var rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()

        fun addText(t: String) {
            if (t.isEmpty()) return
            runs.add(Run(t, bold, italic, underline))
        }

        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            when (ev) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "w:p" -> {
                        runs = mutableListOf(); style = PStyle.NORMAL
                    }
                    "w:pStyle" -> style = styleOf(p.attr("w:val") ?: "")
                    "w:numPr" -> if (style == PStyle.NORMAL) style = PStyle.LIST
                    "w:r" -> {
                        inRun = true; bold = false; italic = false; underline = false
                    }
                    "w:rPr" -> if (inRun) inRunProps = true
                    "w:b" -> if (inRunProps) bold = isOn(p)
                    "w:i" -> if (inRunProps) italic = isOn(p)
                    "w:u" -> if (inRunProps) underline = isOn(p)
                    "w:t" -> if (inRun) addText(p.nextText())
                    "w:tab" -> if (inRun) addText("\t")
                    "w:br" -> if (inRun) {
                        if (p.attr("w:type") == "page" && tableDepth == 0) {
                            if (runs.isNotEmpty()) blocks.add(Block.Para(runs, style))
                            runs = mutableListOf()
                            blocks.add(Block.PageBreak)
                        } else addText("\n")
                    }
                    "w:tbl" -> {
                        tableDepth++
                        if (tableDepth == 1) rows = mutableListOf()
                    }
                    "w:tr" -> if (tableDepth == 1) row = mutableListOf()
                    "w:tc" -> if (tableDepth == 1) cell.setLength(0)
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "w:rPr" -> inRunProps = false
                    "w:r" -> inRun = false
                    "w:p" -> {
                        if (tableDepth > 0) {
                            val t = runs.joinToString("") { it.text }
                            if (cell.isNotEmpty() && t.isNotEmpty()) cell.append('\n')
                            cell.append(t)
                        } else {
                            blocks.add(Block.Para(runs, style))
                        }
                        runs = mutableListOf()
                    }
                    "w:tc" -> if (tableDepth == 1) row.add(cell.toString())
                    "w:tr" -> if (tableDepth == 1) rows.add(row)
                    "w:tbl" -> {
                        if (tableDepth == 1) blocks.add(Block.Table(rows))
                        tableDepth--
                    }
                }
            }
            ev = p.next()
        }
        // Buang paragraf kosong berlebih di akhir
        while (blocks.lastOrNull().let { it is Block.Para && it.text.isBlank() }) blocks.removeAt(blocks.size - 1)
        return blocks
    }

    // ---------------------------------------------------------------- PPTX

    fun readPptx(file: File): List<Block> = openZip(file).use { zip ->
        val slides = zip.entries().toList()
            .map { it.name }
            .filter { Regex("""ppt/slides/slide\d+\.xml""").matches(it) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        if (slides.isEmpty()) throw ConvertException("Slide tidak ditemukan di file PowerPoint.")
        val blocks = mutableListOf<Block>()
        slides.forEachIndexed { i, name ->
            if (i > 0) blocks.add(Block.PageBreak)
            blocks.add(Block.Para(listOf(Run("Slide ${i + 1}")), PStyle.H1))
            zip.getInputStream(zip.getEntry(name)).use { s ->
                val p = parser(s)
                val sb = StringBuilder()
                var bold = false
                var ev = p.eventType
                var first = true
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) when (p.name) {
                        "a:p" -> { sb.setLength(0); bold = false }
                        "a:rPr" -> if (p.attr("b") == "1") bold = true
                        "a:t" -> sb.append(p.nextText())
                        "a:br" -> sb.append('\n')
                    } else if (ev == XmlPullParser.END_TAG && p.name == "a:p") {
                        val t = sb.toString().trim()
                        if (t.isNotEmpty()) {
                            // Baris pertama slide biasanya judul
                            blocks.add(Block.Para(listOf(Run(t, bold = bold || first)), if (first) PStyle.H2 else PStyle.LIST))
                            first = false
                        }
                    }
                    ev = p.next()
                }
            }
        }
        blocks
    }

    // ---------------------------------------------------------------- XLSX

    data class Sheet(val name: String, val rows: List<List<String>>)

    private fun colIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (!ch.isLetter()) break
            n = n * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (n - 1).coerceAtLeast(0)
    }

    private fun cleanNumber(v: String): String {
        // 12.0 -> 12, dan hilangkan kesalahan pembulatan floating point yang panjang
        val d = v.toDoubleOrNull() ?: return v
        if (d == Math.floor(d) && !d.isInfinite() && kotlin.math.abs(d) < 1e15) return d.toLong().toString()
        return if (v.length > 15) "%.10f".format(java.util.Locale.US, d).trimEnd('0').trimEnd('.') else v
    }

    fun readXlsx(file: File, maxRows: Int = Int.MAX_VALUE): List<Sheet> = openZip(file).use { zip ->
        // String bersama
        val shared = mutableListOf<String>()
        zip.getEntry("xl/sharedStrings.xml")?.let { e ->
            zip.getInputStream(e).use { s ->
                val p = parser(s)
                val sb = StringBuilder()
                var inPhonetic = false
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) when (p.name) {
                        "si" -> sb.setLength(0)
                        "rPh" -> inPhonetic = true
                        "t" -> if (!inPhonetic) sb.append(p.nextText())
                    } else if (ev == XmlPullParser.END_TAG) when (p.name) {
                        "si" -> shared.add(sb.toString())
                        "rPh" -> inPhonetic = false
                    }
                    ev = p.next()
                }
            }
        }

        // Relasi id -> path sheet
        val rels = mutableMapOf<String, String>()
        zip.getEntry("xl/_rels/workbook.xml.rels")?.let { e ->
            zip.getInputStream(e).use { s ->
                val p = parser(s)
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                        val id = p.attr("Id") ?: ""
                        val target = p.attr("Target") ?: ""
                        rels[id] = if (target.startsWith("/")) target.removePrefix("/") else "xl/" + target
                    }
                    ev = p.next()
                }
            }
        }

        val sheetRefs = mutableListOf<Pair<String, String>>()
        zip.getEntry("xl/workbook.xml")?.let { e ->
            zip.getInputStream(e).use { s ->
                val p = parser(s)
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && p.name == "sheet") {
                        val name = p.attr("name") ?: "Sheet"
                        val rid = p.attr("r:id") ?: ""
                        rels[rid]?.let { sheetRefs.add(name to it) }
                    }
                    ev = p.next()
                }
            }
        }
        if (sheetRefs.isEmpty()) {
            zip.entries().toList().map { it.name }
                .filter { Regex("""xl/worksheets/sheet\d+\.xml""").matches(it) }
                .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
                .forEachIndexed { i, n -> sheetRefs.add("Sheet${i + 1}" to n) }
        }
        if (sheetRefs.isEmpty()) throw ConvertException("Sheet tidak ditemukan di file Excel.")

        sheetRefs.mapNotNull { (name, path) ->
            val entry = zip.getEntry(path) ?: return@mapNotNull null
            val grid = sortedMapOf<Int, MutableMap<Int, String>>()
            zip.getInputStream(entry).use { s ->
                val p = parser(s)
                var ev = p.eventType
                var rowIdx = -1
                var col = 0
                var type = ""
                val value = StringBuilder()
                var inCell = false
                var nextCol = 0
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG) when (p.name) {
                        "row" -> {
                            rowIdx = (p.attr("r")?.toIntOrNull()?.minus(1)) ?: (rowIdx + 1)
                            nextCol = 0
                            if (grid.size >= maxRows) break
                        }
                        "c" -> {
                            inCell = true
                            col = p.attr("r")?.let { colIndex(it) } ?: nextCol
                            type = p.attr("t") ?: ""
                            value.setLength(0)
                        }
                        "v" -> if (inCell) value.append(p.nextText())
                        "t" -> if (inCell) value.append(p.nextText())
                    } else if (ev == XmlPullParser.END_TAG && p.name == "c") {
                        inCell = false
                        nextCol = col + 1
                        val raw = value.toString()
                        val text = when (type) {
                            "s" -> raw.toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
                            "b" -> if (raw == "1") "TRUE" else "FALSE"
                            "inlineStr", "str", "e" -> raw
                            else -> cleanNumber(raw)
                        }
                        if (text.isNotEmpty() && rowIdx >= 0 && col < 500) {
                            grid.getOrPut(rowIdx) { mutableMapOf() }[col] = text
                        }
                    }
                    ev = p.next()
                }
            }
            if (grid.isEmpty()) return@mapNotNull Sheet(name, emptyList())
            val maxCol = grid.values.maxOf { it.keys.maxOrNull() ?: 0 }
            val lastRow = grid.lastKey()
            val rows = (0..lastRow).map { r ->
                val m = grid[r]
                List(maxCol + 1) { c -> m?.get(c) ?: "" }
            }
            // buang baris kosong di awal
            Sheet(name, rows.dropWhile { r -> r.all { it.isEmpty() } })
        }
    }
}
