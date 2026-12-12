package com.zx.downloader.converter

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import com.zx.downloader.data.HistoryItem
import com.zx.downloader.data.HistoryStore
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.download.DownloadService
import com.zx.downloader.engine.Engine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class CStatus { QUEUED, CONVERTING, SAVING, DONE, FAILED, CANCELED }

data class SavedOutput(val uri: String, val mime: String, val name: String)

data class ConvertTask(
    val id: String,
    val inputs: List<PickedFile>,
    val target: Target,
    val kind: Kind,
    val status: CStatus = CStatus.QUEUED,
    /** 0..1, atau negatif bila progres tidak diketahui. */
    val progress: Float = -1f,
    val error: String? = null,
    val outputs: List<SavedOutput> = emptyList(),
) {
    val title get() = if (inputs.size == 1) inputs[0].name else "${inputs.size} file"
    val isActive get() = status == CStatus.QUEUED || status == CStatus.CONVERTING || status == CStatus.SAVING
}

/** Antrean konversi, diproses satu per satu di latar belakang. */
object ConvertManager {

    private val _tasks = MutableStateFlow<List<ConvertTask>>(emptyList())
    val tasks: StateFlow<List<ConvertTask>> = _tasks.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<String>(Channel.UNLIMITED)
    @Volatile private var workerStarted = false
    @Volatile private var currentJob: Job? = null
    @Volatile private var currentId: String? = null

    const val SUBFOLDER = "Konversi"

    fun describe(context: Context, uri: Uri): PickedFile {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        c.getString(0)?.let { name = it }
                        if (!c.isNull(1)) size = c.getLong(1)
                    }
                }
        } catch (_: Exception) {
        }
        val mime = context.contentResolver.getType(uri) ?: ""
        return PickedFile(uri, name, size, mime)
    }

    fun enqueue(context: Context, inputs: List<PickedFile>, kind: Kind, target: Target) {
        val app = context.applicationContext
        val task = ConvertTask(UUID.randomUUID().toString().take(12), inputs, target, kind)
        _tasks.update { it + task }
        startWorker(app)
        queue.trySend(task.id)
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
    }

    fun retry(context: Context, id: String) {
        val app = context.applicationContext
        setTask(id) { it.copy(status = CStatus.QUEUED, progress = -1f, error = null, outputs = emptyList()) }
        startWorker(app)
        queue.trySend(id)
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
    }

    fun cancel(id: String) {
        val t = _tasks.value.firstOrNull { it.id == id } ?: return
        if (!t.isActive) return
        setTask(id) { it.copy(status = CStatus.CANCELED) }
        if (currentId == id) {
            FFmpegRunner.cancel(id)
            currentJob?.cancel()
        }
    }

    fun dismiss(id: String) = _tasks.update { l -> l.filterNot { it.id == id && !it.isActive } }
    fun clearFinished() = _tasks.update { l -> l.filter { it.isActive } }

    private fun setTask(id: String, block: (ConvertTask) -> ConvertTask) =
        _tasks.update { list -> list.map { if (it.id == id) block(it) else it } }

    @Synchronized
    private fun startWorker(context: Context) {
        if (workerStarted) return
        workerStarted = true
        scope.launch {
            for (id in queue) {
                val task = _tasks.value.firstOrNull { it.id == id } ?: continue
                if (task.status != CStatus.QUEUED) continue
                val job = scope.launch { run(context, task) }
                currentId = id
                currentJob = job
                job.join()
                currentJob = null
                currentId = null
            }
        }
    }

    private fun safeBase(name: String): String =
        name.substringBeforeLast('.').replace(Regex("""[\\/:*?"<>|]"""), "_").trim().take(80).ifEmpty { "file" }

    private suspend fun run(context: Context, task: ConvertTask) {
        val work = File(context.cacheDir, "conv/${task.id}")
        val inDir = File(work, "in").apply { mkdirs() }
        val outDir = File(work, "out").apply { mkdirs() }
        setTask(task.id) { it.copy(status = CStatus.CONVERTING, progress = -1f) }
        try {
            // Salin file input ke cache aplikasi
            val inputs = task.inputs.mapIndexed { i, pf ->
                val f = File(inDir, "${i}_" + pf.name.replace(Regex("""[\\/]"""), "_"))
                context.contentResolver.openInputStream(pf.uri)?.use { src ->
                    f.outputStream().use { src.copyTo(it, 256 * 1024) }
                } ?: throw ConvertException("File \"${pf.name}\" tidak bisa dibuka.")
                f
            }

            val total = inputs.size
            val progress: (Int, Float) -> Unit = { idx, p ->
                setTask(task.id) {
                    if (it.status == CStatus.CANCELED) it else it.copy(progress = ((idx + p) / total).coerceIn(0f, 1f))
                }
            }

            val results = mutableListOf<File>()
            if (task.target.id == "zip") {
                val zipName = if (total == 1) safeBase(task.inputs.first().name) + ".zip" else "arsip_${total}_file.zip"
                val out = File(outDir, zipName)
                Compressor.zip(inputs, task.inputs.map { it.name }, out) { p -> progress(0, p) }
                results += out
            } else if (task.target.merge || (task.kind == Kind.IMAGE && task.target.id == "img_pdf" && total > 1)) {
                val out = File(outDir, safeBase(task.inputs.first().name) + "_gabungan.pdf")
                ImagePdfConverter.imagesToPdf(inputs, out) { p -> progress(0, p) }
                results += out
            } else {
                inputs.forEachIndexed { i, f ->
                    results += convertOne(context, task, f, safeBase(task.inputs[i].name), outDir) { p -> progress(i, p) }
                }
            }

            // Simpan ke Download/Zx Downloader/Konversi
            setTask(task.id) { it.copy(status = CStatus.SAVING, progress = -1f) }
            val saved = results.map { f ->
                val mime = Formats.mimeOf(f.extension)
                val uri = MediaSaver.save(context, f, mime, SUBFOLDER)
                SavedOutput(uri.toString(), mime, f.name) to f.length()
            }
            // Riwayat: satu entri per file, kecuali halaman PDF → gambar (satu entri ringkas)
            val pageImages = task.kind == Kind.PDF && (task.target.id == "pdf_jpg" || task.target.id == "pdf_png")
            val forHistory = if (pageImages && saved.size > 1) listOf(saved.first()) else saved
            forHistory.forEachIndexed { i, (out, size) ->
                HistoryStore.add(
                    HistoryItem(
                        id = task.id + "_" + i,
                        title = if (pageImages && saved.size > 1) "${task.title} (${saved.size} halaman)" else out.name,
                        uri = out.uri,
                        mime = out.mime,
                        size = if (pageImages) saved.sumOf { it.second } else size,
                        time = System.currentTimeMillis(),
                        isAudio = out.mime.startsWith("audio"),
                        platform = "Konversi",
                        quality = task.target.label,
                        fileName = out.name,
                    )
                )
            }
            setTask(task.id) { it.copy(status = CStatus.DONE, progress = 1f, outputs = saved.map { it.first }) }
        } catch (e: CancellationException) {
            setTask(task.id) { it.copy(status = CStatus.CANCELED) }
        } catch (e: Throwable) {
            val canceled = _tasks.value.firstOrNull { it.id == task.id }?.status == CStatus.CANCELED
            if (!canceled) {
                val msg = when (e) {
                    is ConvertException -> e.message ?: "Gagal"
                    is OutOfMemoryError -> "Memori HP tidak cukup untuk file sebesar ini."
                    else -> "Gagal: " + (e.message ?: e.javaClass.simpleName).take(200)
                }
                setTask(task.id) { it.copy(status = CStatus.FAILED, error = msg) }
            }
        } finally {
            work.deleteRecursively()
        }
    }

    private suspend fun convertOne(
        context: Context,
        task: ConvertTask,
        input: File,
        base: String,
        outDir: File,
        onProgress: (Float) -> Unit,
    ): List<File> {
        val t = task.target
        val out = File(outDir, (if (t.id.startsWith("cmp_")) "${base}_kompres" else base) + ".${t.ext}")
        if (t.id.startsWith("cmp_")) {
            when (task.kind) {
                Kind.VIDEO, Kind.AUDIO -> {
                    val st = Engine.state.first { it !is Engine.State.Loading }
                    if (st is Engine.State.Error) throw ConvertException("Mesin FFmpeg gagal disiapkan: ${st.message}")
                    FFmpegRunner.probe(context)
                    MediaConverter.convert(context, task.id, input, t, out, onProgress)
                }
                Kind.IMAGE -> ImagePdfConverter.compressImage(input, t.id, out)
                Kind.PDF -> ImagePdfConverter.compressPdf(input, out, onProgress)
                Kind.DOCX, Kind.XLSX, Kind.PPTX -> Compressor.compressOffice(input, out, onProgress)
                else -> throw ConvertException("Jenis file ini hanya bisa dikompres ke ZIP.")
            }
            return listOf(out)
        }
        return when (task.kind) {
            Kind.VIDEO, Kind.AUDIO -> {
                // FFmpeg diekstrak saat mesin unduh disiapkan
                val st = Engine.state.first { it !is Engine.State.Loading }
                if (st is Engine.State.Error) throw ConvertException("Mesin FFmpeg gagal disiapkan: ${st.message}")
                FFmpegRunner.probe(context)
                MediaConverter.convert(context, task.id, input, t, out, onProgress)
                return listOf(out)
            }
            Kind.IMAGE -> {
                if (t.id == "img_pdf") ImagePdfConverter.imagesToPdf(listOf(input), out, onProgress)
                else ImagePdfConverter.convertImage(input, t, out)
                return listOf(out)
            }
            Kind.PDF -> return when (t.id) {
                "pdf_jpg", "pdf_png" -> ImagePdfConverter.pdfToImages(input, t.id == "pdf_png", outDir, base, onProgress)
                "pdf_txt" -> {
                    val pages = ImagePdfConverter.pdfText(input, onProgress)
                    out.writeText(pages.joinToString("\n\n"))
                    listOf(out)
                }
                else -> {
                    val pages = ImagePdfConverter.pdfText(input, onProgress)
                    val blocks = mutableListOf<Block>()
                    pages.forEachIndexed { i, text ->
                        if (i > 0) blocks += Block.PageBreak
                        blocks += textToBlocks(text.trimEnd())
                    }
                    OfficeWriter.writeDocx(blocks, out)
                    listOf(out)
                }
            }
            Kind.DOCX -> {
                val blocks = OfficeReader.readDocx(input)
                if (t.id == "docx_txt") out.writeText(blocks.toPlainText())
                else PdfWriter().apply { writeAll(blocks) }.save(out)
                return listOf(out)
            }
            Kind.PPTX -> {
                val blocks = OfficeReader.readPptx(input)
                if (t.id == "pptx_txt") out.writeText(blocks.toPlainText())
                else PdfWriter(landscape = true).apply { writeAll(blocks) }.save(out)
                return listOf(out)
            }
            Kind.XLSX -> {
                if (t.id == "xlsx_csv") {
                    val sheets = OfficeReader.readXlsx(input)
                    return sheets.map { s ->
                        val name = if (sheets.size == 1) "$base.csv" else "${base}_${safeBase(s.name + ".x")}.csv"
                        File(outDir, name).also { OfficeWriter.writeCsv(s.rows, it) }
                    }
                }
                val sheets = OfficeReader.readXlsx(input, maxRows = 20000)
                val maxCols = sheets.maxOfOrNull { s -> s.rows.maxOfOrNull { it.size } ?: 0 } ?: 0
                val pdf = PdfWriter(landscape = maxCols > 6)
                sheets.forEachIndexed { i, s ->
                    if (i > 0) pdf.pageBreak()
                    pdf.table(Block.Table(s.rows, title = if (sheets.size > 1) s.name else null))
                    onProgress((i + 1f) / sheets.size)
                }
                pdf.save(out)
                return listOf(out)
            }
            Kind.CSV -> {
                val rows = OfficeWriter.readCsv(input)
                if (t.id == "csv_xlsx") OfficeWriter.writeXlsx(rows, out, base)
                else {
                    val cols = rows.maxOfOrNull { it.size } ?: 0
                    PdfWriter(landscape = cols > 6).apply { table(Block.Table(rows)) }.save(out)
                }
                return listOf(out)
            }
            Kind.TEXT -> {
                val blocks = textToBlocks(OfficeWriter.readText(input))
                if (t.id == "txt_docx") OfficeWriter.writeDocx(blocks, out)
                else PdfWriter().apply { writeAll(blocks) }.save(out)
                return listOf(out)
            }
            Kind.UNSUPPORTED -> throw ConvertException(Formats.unsupportedReason(input.name))
        }
    }
}
