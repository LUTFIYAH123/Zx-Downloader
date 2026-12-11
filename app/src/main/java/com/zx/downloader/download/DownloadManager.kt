package com.zx.downloader.download

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.zx.downloader.data.HistoryItem
import com.zx.downloader.data.HistoryStore
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.Engine
import com.zx.downloader.engine.MediaInfo
import com.zx.downloader.engine.Quality
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class Status { QUEUED, DOWNLOADING, PROCESSING, SAVING, DONE, FAILED, CANCELED }

data class DownloadTask(
    val id: String,
    val url: String,
    val title: String,
    val thumbnail: String?,
    val platform: String,
    val quality: Quality,
    val playlistItem: Boolean,
    val status: Status = Status.QUEUED,
    val progress: Float = 0f,
    val etaSec: Long = -1,
    val error: String? = null,
    val resultUri: String? = null,
    val mime: String? = null,
) {
    val isActive get() = status == Status.QUEUED || status == Status.DOWNLOADING ||
        status == Status.PROCESSING || status == Status.SAVING
}

/**
 * Antrean unduhan. Diproses satu per satu agar ringan untuk HP RAM kecil.
 * Tetap berjalan di latar belakang lewat [DownloadService].
 */
object DownloadManager {

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<String>(Channel.UNLIMITED)
    @Volatile private var workerStarted = false

    fun enqueue(context: Context, info: MediaInfo, quality: Quality) {
        val app = context.applicationContext
        val task = DownloadTask(
            id = UUID.randomUUID().toString().take(12),
            url = info.url,
            title = info.title,
            thumbnail = info.thumbnail,
            platform = info.platform,
            quality = quality,
            playlistItem = info.itemCount > 1,
        )
        _tasks.update { it + task }
        startWorker(app)
        queue.trySend(task.id)
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
    }

    fun retry(context: Context, id: String) {
        val app = context.applicationContext
        val old = _tasks.value.firstOrNull { it.id == id } ?: return
        setTask(id) { old.copy(status = Status.QUEUED, progress = 0f, etaSec = -1, error = null) }
        startWorker(app)
        queue.trySend(id)
        ContextCompat.startForegroundService(app, Intent(app, DownloadService::class.java))
    }

    fun cancel(id: String) {
        val t = _tasks.value.firstOrNull { it.id == id } ?: return
        when (t.status) {
            Status.QUEUED -> setTask(id) { it.copy(status = Status.CANCELED) }
            Status.DOWNLOADING, Status.PROCESSING -> {
                setTask(id) { it.copy(status = Status.CANCELED) }
                try {
                    YoutubeDL.getInstance().destroyProcessById(id)
                } catch (_: Throwable) {
                }
            }
            else -> Unit
        }
    }

    fun dismiss(id: String) {
        _tasks.update { list -> list.filterNot { it.id == id && !it.isActive } }
    }

    fun clearFinished() {
        _tasks.update { list -> list.filter { it.isActive } }
    }

    private fun setTask(id: String, block: (DownloadTask) -> DownloadTask) {
        _tasks.update { list -> list.map { if (it.id == id) block(it) else it } }
    }

    @Synchronized
    private fun startWorker(context: Context) {
        if (workerStarted) return
        workerStarted = true
        scope.launch {
            for (id in queue) {
                val task = _tasks.value.firstOrNull { it.id == id } ?: continue
                if (task.status != Status.QUEUED) continue
                run(context, task)
            }
        }
    }

    private fun run(context: Context, task: DownloadTask) {
        val dir = File(context.cacheDir, "dl/${task.id}")
        dir.deleteRecursively()
        dir.mkdirs()
        setTask(task.id) { it.copy(status = Status.DOWNLOADING, progress = 0f) }
        try {
            if (Engine.state.value !is Engine.State.Ready) {
                throw IllegalStateException("Mesin unduh belum siap, tunggu sebentar lalu coba lagi.")
            }
            val request = YoutubeDLRequest(task.url)
            if (task.playlistItem) request.addOption("--playlist-items", "1") else request.addOption("--no-playlist")
            request.addOption("--no-mtime")
            request.addOption("--no-warnings")
            request.addOption("--concurrent-fragments", "4")
            request.addOption("-o", dir.absolutePath + "/%(title).80B.%(ext)s")
            task.quality.args.forEach { (key, value) ->
                if (value == null) request.addOption(key) else request.addOption(key, value)
            }

            YoutubeDL.getInstance().execute(request, task.id) { progress, eta, line ->
                val post = line.contains("[Merger]") || line.contains("[ExtractAudio]") ||
                    line.contains("[VideoConvertor]") || line.contains("[FixupM")
                setTask(task.id) {
                    if (it.status == Status.CANCELED) it
                    else it.copy(
                        status = if (post) Status.PROCESSING else Status.DOWNLOADING,
                        progress = if (progress >= 0) (progress / 100f).coerceIn(0f, 1f) else it.progress,
                        etaSec = eta,
                    )
                }
            }

            if (_tasks.value.firstOrNull { it.id == task.id }?.status == Status.CANCELED) return

            val output = dir.walkTopDown()
                .filter { it.isFile && it.extension !in setOf("part", "ytdl", "temp", "json") && !it.name.endsWith(".part") }
                .maxByOrNull { it.length() }
                ?: throw IllegalStateException("File hasil unduhan tidak ditemukan.")

            setTask(task.id) { it.copy(status = Status.SAVING, progress = 1f) }
            val mime = MediaSaver.mimeOf(output)
            val uri = MediaSaver.save(context, output, mime)

            HistoryStore.add(
                HistoryItem(
                    id = task.id,
                    title = task.title,
                    uri = uri.toString(),
                    mime = mime,
                    size = output.length(),
                    time = System.currentTimeMillis(),
                    isAudio = task.quality.isAudio || mime.startsWith("audio"),
                    platform = task.platform,
                    quality = task.quality.label,
                    fileName = output.name,
                )
            )
            setTask(task.id) { it.copy(status = Status.DONE, resultUri = uri.toString(), mime = mime) }
        } catch (e: Throwable) {
            val canceled = _tasks.value.firstOrNull { it.id == task.id }?.status == Status.CANCELED
            if (!canceled) {
                setTask(task.id) { it.copy(status = Status.FAILED, error = Engine.friendlyError(e)) }
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
