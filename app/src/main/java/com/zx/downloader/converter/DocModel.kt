package com.zx.downloader.converter

/** Model dokumen sederhana yang dipakai bersama oleh pembaca DOCX/PPTX/PDF dan penulis PDF/DOCX. */
data class Run(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
)

enum class PStyle { TITLE, H1, H2, H3, NORMAL, LIST }

sealed class Block {
    data class Para(val runs: List<Run>, val style: PStyle = PStyle.NORMAL) : Block() {
        val text get() = runs.joinToString("") { it.text }
    }
    data class Table(val rows: List<List<String>>, val title: String? = null) : Block()
    data object PageBreak : Block()
}

fun List<Block>.toPlainText(): String = buildString {
    for (b in this@toPlainText) {
        when (b) {
            is Block.Para -> appendLine((if (b.style == PStyle.LIST) "• " else "") + b.text)
            is Block.Table -> {
                b.title?.let { appendLine(it) }
                b.rows.forEach { appendLine(it.joinToString("\t")) }
                appendLine()
            }
            Block.PageBreak -> appendLine()
        }
    }
}

/** Ubah teks biasa jadi paragraf (satu baris = satu paragraf). */
fun textToBlocks(text: String): List<Block> =
    text.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { line ->
        if (line == "\u000C") Block.PageBreak else Block.Para(listOf(Run(line)))
    }

fun xmlEscape(s: String): String = buildString(s.length) {
    for (c in s) {
        when {
            c == '&' -> append("&amp;")
            c == '<' -> append("&lt;")
            c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            c == '\t' || c == '\n' || c == '\r' -> append(c)
            c.code < 0x20 -> Unit // karakter kontrol tidak valid di XML
            else -> append(c)
        }
    }
}
