package com.zx.downloader.converter

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Menjalankan FFmpeg yang sudah dibawa oleh youtubedl-android (libffmpeg.so),
 * dengan pustaka pendukung yang diekstrak saat FFmpeg.init().
 */
object FFmpegRunner {

    private val processes = ConcurrentHashMap<String, Process>()
    private val _encoders = MutableStateFlow<Set<String>?>(null)
    val encoders: StateFlow<Set<String>?> = _encoders.asStateFlow()

    private fun binary(ctx: Context) = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")

    private fun builder(ctx: Context, args: List<String>): ProcessBuilder {
        val packages = File(ctx.noBackupFilesDir, "youtubedl-android/packages")
        val libPath = listOf("ffmpeg", "python", "aria2c")
            .joinToString(":") { File(packages, "$it/usr/lib").absolutePath }
        return ProcessBuilder(listOf(binary(ctx).absolutePath) + args).apply {
            environment()["LD_LIBRARY_PATH"] = libPath
            environment()["TMPDIR"] = ctx.cacheDir.absolutePath
            environment()["HOME"] = ctx.filesDir.absolutePath
        }
    }

    /** Baca daftar encoder sekali saja (dipakai untuk menyembunyikan format yang tidak tersedia). */
    fun probe(ctx: Context) {
        if (_encoders.value != null) return
        try {
            val p = builder(ctx, listOf("-hide_banner", "-encoders")).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            val regex = Regex("""^\s*[VAS][.A-Z]{5}\s+(\S+)""")
            _encoders.value = out.lines().mapNotNull { regex.find(it)?.groupValues?.get(1) }.toSet()
        } catch (_: Throwable) {
            // Biarkan null: semua format tetap ditampilkan.
        }
    }

    fun has(encoder: String) = _encoders.value?.contains(encoder) ?: false

    fun cancel(id: String) {
        processes.remove(id)?.destroy()
    }

    /**
     * Jalankan ffmpeg. [limitSec] membatasi perhitungan progres (mis. GIF 15 detik).
     * Melempar [ConvertException] bila gagal.
     */
    suspend fun run(
        ctx: Context,
        id: String,
        args: List<String>,
        limitSec: Double? = null,
        onProgress: (Float) -> Unit,
    ) = withContext(Dispatchers.IO) {
        if (!binary(ctx).exists()) throw ConvertException("FFmpeg tidak ditemukan di aplikasi.")
        val full = listOf("-hide_banner", "-nostdin", "-y", "-progress", "pipe:1", "-nostats") + args
        val process = builder(ctx, full).start()
        processes[id] = process

        val durationMs = AtomicLong(0)
        val errLines = ArrayDeque<String>()
        val durRegex = Regex("""Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)""")
        val errThread = Thread {
            try {
                process.errorStream.bufferedReader().forEachLine { line ->
                    if (durationMs.get() <= 0L) durRegex.find(line)?.let { m ->
                        val (h, mi, s) = m.destructured
                        durationMs.set(((h.toDouble() * 3600 + mi.toDouble() * 60 + s.toDouble()) * 1000).toLong())
                    }
                    synchronized(errLines) {
                        errLines.addLast(line)
                        if (errLines.size > 25) errLines.removeFirst()
                    }
                }
            } catch (_: Exception) {
            }
        }.apply { start() }

        try {
            process.inputStream.bufferedReader().forEachLine { line ->
                if (line.startsWith("out_time_us=") || line.startsWith("out_time_ms=")) {
                    val us = line.substringAfter('=').toLongOrNull() ?: return@forEachLine
                    var total = durationMs.get() / 1000.0
                    if (limitSec != null && (total <= 0 || total > limitSec)) total = limitSec
                    if (total > 0) onProgress((us / 1_000_000.0 / total).toFloat().coerceIn(0f, 1f))
                }
            }
            val code = process.waitFor()
            errThread.join(2000)
            val wasCanceled = processes.remove(id) == null
            if (wasCanceled) throw ConvertException("Dibatalkan")
            if (code != 0) {
                val tail = synchronized(errLines) { errLines.toList() }
                val reason = tail.lastOrNull { it.contains("Error", true) || it.contains("Invalid", true) }
                    ?: tail.lastOrNull { it.isNotBlank() } ?: "kode $code"
                throw ConvertException("FFmpeg gagal: ${reason.trim().take(200)}")
            }
        } finally {
            processes.remove(id)
            process.destroy()
        }
    }
}
