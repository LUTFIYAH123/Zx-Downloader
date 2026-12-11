package com.zx.downloader.converter

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Membaca/menulis CSV dan menulis DOCX/XLSX minimal yang bisa dibuka Word, Excel, WPS, dan Google. */
object OfficeWriter {

    // ---------------------------------------------------------------- CSV

    fun readText(file: File): String {
        val bytes = file.readBytes()
        var text = String(bytes, Charsets.UTF_8)
        if (text.startsWith("﻿")) text = text.substring(1)
        // Bila banyak karakter tidak valid, kemungkinan file berformat Windows-1252/Latin-1
        if (text.count { it == '�' } > 5) text = String(bytes, Charsets.ISO_8859_1)
        return text
    }

    fun readCsv(file: File): List<List<String>> {
        val text = readText(file)
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val delim = when {
            file.extension.equals("tsv", true) -> '\t'
            firstLine.count { it == ';' } > firstLine.count { it == ',' } -> ';'
            firstLine.count { it == '\t' } > firstLine.count { it == ',' } -> '\t'
            else -> ','
        }
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        cell.append('"'); i++
                    } else quoted = false
                } else cell.append(c)
            } else when (c) {
                '"' -> quoted = true
                delim -> { row.add(cell.toString()); cell.setLength(0) }
                '\r' -> Unit
                '\n' -> {
                    row.add(cell.toString()); cell.setLength(0)
                    rows.add(row); row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) {
            row.add(cell.toString()); rows.add(row)
        }
        return rows
    }

    fun writeCsv(rows: List<List<String>>, out: File) {
        out.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("﻿") // agar Excel membaca UTF-8 dengan benar
            for (r in rows) {
                w.write(r.joinToString(",") { v ->
                    if (v.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\""
                    else v
                })
                w.write("\r\n")
            }
        }
    }

    private fun ZipOutputStream.put(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    // ---------------------------------------------------------------- DOCX

    fun writeDocx(blocks: List<Block>, out: File) {
        val body = StringBuilder()
        fun runXml(r: Run, size: Int?): String {
            val props = buildString {
                if (r.bold) append("<w:b/>")
                if (r.italic) append("<w:i/>")
                if (r.underline) append("<w:u w:val=\"single\"/>")
                if (size != null) append("<w:sz w:val=\"$size\"/>")
            }
            val parts = r.text.split('\n')
            return parts.mapIndexed { i, part ->
                val t = xmlEscape(part).split('\t').joinToString("</w:t><w:tab/><w:t xml:space=\"preserve\">")
                (if (i > 0) "<w:br/>" else "") + "<w:t xml:space=\"preserve\">$t</w:t>"
            }.joinToString("", prefix = "<w:r>" + (if (props.isNotEmpty()) "<w:rPr>$props</w:rPr>" else ""), postfix = "</w:r>")
        }
        for (b in blocks) {
            when (b) {
                is Block.Para -> {
                    val size = when (b.style) {
                        PStyle.TITLE -> 40; PStyle.H1 -> 32; PStyle.H2 -> 28; PStyle.H3 -> 24; else -> null
                    }
                    val heading = size != null
                    val runs = b.runs.map { if (heading) it.copy(bold = true) else it }
                    val prefix = if (b.style == PStyle.LIST) listOf(Run("•\t")) else emptyList()
                    body.append("<w:p>")
                    if (heading) body.append("<w:pPr><w:spacing w:before=\"240\" w:after=\"120\"/></w:pPr>")
                    (prefix + runs).forEach { body.append(runXml(it, size)) }
                    body.append("</w:p>")
                }
                is Block.Table -> {
                    b.title?.let { body.append("<w:p>").append(runXml(Run(it, bold = true), 28)).append("</w:p>") }
                    body.append("<w:tbl><w:tblPr><w:tblStyle w:val=\"TableGrid\"/><w:tblW w:w=\"0\" w:type=\"auto\"/>")
                    body.append("<w:tblBorders>")
                    listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach {
                        body.append("<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"999999\"/>")
                    }
                    body.append("</w:tblBorders></w:tblPr>")
                    val cols = b.rows.maxOfOrNull { it.size } ?: 0
                    for (r in b.rows) {
                        body.append("<w:tr>")
                        for (c in 0 until cols) {
                            body.append("<w:tc><w:p>").append(runXml(Run(r.getOrNull(c) ?: ""), null)).append("</w:p></w:tc>")
                        }
                        body.append("</w:tr>")
                    }
                    body.append("</w:tbl><w:p/>")
                }
                Block.PageBreak -> body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
        }
        val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>"""

        ZipOutputStream(out.outputStream().buffered()).use { z ->
            z.put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""",
            )
            z.put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""",
            )
            z.put("word/document.xml", document)
        }
    }

    // ---------------------------------------------------------------- XLSX

    private fun colName(i: Int): String {
        var n = i + 1
        val sb = StringBuilder()
        while (n > 0) {
            val r = (n - 1) % 26
            sb.insert(0, ('A' + r))
            n = (n - 1) / 26
        }
        return sb.toString()
    }

    private val numberRegex = Regex("""-?(0|[1-9]\d{0,14})(\.\d+)?""")

    fun writeXlsx(rows: List<List<String>>, out: File, sheetName: String = "Sheet1") {
        val sheet = StringBuilder()
        sheet.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        rows.forEachIndexed { ri, r ->
            sheet.append("<row r=\"${ri + 1}\">")
            r.forEachIndexed { ci, v ->
                if (v.isEmpty()) return@forEachIndexed
                val ref = colName(ci) + (ri + 1)
                // Angka disimpan sebagai angka; nomor HP/kode yang diawali 0 tetap teks
                if (numberRegex.matches(v.trim())) {
                    sheet.append("<c r=\"$ref\"><v>${v.trim()}</v></c>")
                } else {
                    sheet.append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(v)}</t></is></c>")
                }
            }
            sheet.append("</row>")
        }
        sheet.append("</sheetData></worksheet>")
        val safeName = xmlEscape(sheetName.take(31).replace(Regex("""[\\/?*\[\]:]"""), "_"))

        ZipOutputStream(out.outputStream().buffered()).use { z ->
            z.put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""",
            )
            z.put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            )
            z.put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="$safeName" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            )
            z.put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""",
            )
            z.put(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="1"><font><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/></cellXfs></styleSheet>""",
            )
            z.put("xl/worksheets/sheet1.xml", sheet.toString())
        }
    }
}
