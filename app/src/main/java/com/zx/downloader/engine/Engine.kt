package com.zx.downloader.engine

import android.content.Context
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Membungkus yt-dlp + FFmpeg yang dibawa di dalam APK (youtubedl-android).
 * Semua proses berjalan di perangkat, tanpa server.
 */
object Engine {

    sealed interface State {
        data object Loading : State
        data object Ready : State
        data class Error(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _version = MutableStateFlow<String?>(null)
    val version: StateFlow<String?> = _version.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val PREFS = "engine"
    private const val KEY_LAST_UPDATE = "last_update"
    private const val INFO_PROCESS = "zx-info"

    fun init(context: Context) {
        val app = context.applicationContext
        scope.launch {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                _version.value = YoutubeDL.getInstance().version(app)
                _state.value = State.Ready
                com.zx.downloader.converter.FFmpegRunner.probe(app)
                autoUpdate(app)
            } catch (e: Throwable) {
                _state.value = State.Error(e.message ?: "Mesin unduh gagal disiapkan")
            }
        }
    }

    /** Perbarui yt-dlp otomatis maksimal sekali sehari agar link tetap bisa dibaca. */
    private fun autoUpdate(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_UPDATE, 0L)
        if (System.currentTimeMillis() - last < 24L * 60 * 60 * 1000) return
        try {
            YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
            _version.value = YoutubeDL.getInstance().version(context)
        } catch (_: Throwable) {
            // Tidak fatal: versi bawaan tetap bisa dipakai.
        }
    }

    suspend fun update(context: Context): String = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val status = YoutubeDL.getInstance().updateYoutubeDL(app, YoutubeDL.UpdateChannel.STABLE)
        app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(KEY_LAST_UPDATE, System.currentTimeMillis()).apply()
        val v = YoutubeDL.getInstance().version(app)
        _version.value = v
        when (status) {
            YoutubeDL.UpdateStatus.DONE -> "Berhasil diperbarui ke versi $v"
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "Sudah versi terbaru ($v)"
            else -> "Selesai ($v)"
        }
    }

    /** Ambil info video (judul, thumbnail, daftar format) dari sebuah link. */
    suspend fun fetchInfo(url: String): MediaInfo = withContext(Dispatchers.IO) {
        cancelFetch()
        try {
            runInfo(url, generic = false)
        } catch (e: Throwable) {
            // Situs yang tidak dikenal: coba baca halamannya dan cari video yang tertanam.
            if (e is kotlinx.coroutines.CancellationException || !e.toString().lowercase().contains("unsupported url")) throw e
            try { runInfo(url, generic = true) } catch (_: Throwable) { throw e }
        }
    }

    private fun runInfo(url: String, generic: Boolean): MediaInfo {
        val request = YoutubeDLRequest(url)
        if (generic) request.addOption("--use-extractors", "generic")
        request.addOption("--dump-single-json")
        request.addOption("--no-playlist")
        request.addOption("--no-warnings")
        request.addOption("--playlist-items", "1")
        val response = YoutubeDL.getInstance().execute(request, INFO_PROCESS, null)
        val text = response.out.trim()
        val start = text.indexOf('{')
        if (start < 0) throw IllegalStateException("Info video tidak ditemukan")
        val info = MediaInfo.parse(url, JSONObject(text.substring(start)))
        return if (generic) info.withGeneric() else info
    }

    fun cancelFetch() {
        try {
            YoutubeDL.getInstance().destroyProcessById(INFO_PROCESS)
        } catch (_: Throwable) {
        }
    }

    /** Ubah pesan galat yt-dlp jadi kalimat yang mudah dipahami. */
    fun friendlyError(e: Throwable): String {
        val raw = (e.message ?: e.toString())
        val msg = raw.lowercase()
        return when {
            "unsupported url" in msg ->
                "Tidak ditemukan video di halaman ini. Coba buka video-nya sampai terputar lalu salin link halamannya, atau perbarui yt-dlp di Pengaturan. Video berbayar/DRM (Netflix dll.) tidak bisa diunduh."
            "sign in to confirm" in msg || "not a bot" in msg ->
                "YouTube meminta verifikasi. Coba perbarui yt-dlp di menu Pengaturan, lalu ulangi."
            "private" in msg || "login" in msg || "cookies" in msg || "log in" in msg ->
                "Konten ini privat atau harus login dulu, jadi tidak bisa diunduh."
            "requested format is not available" in msg ->
                "Kualitas ini tidak tersedia. Pilih kualitas lain."
            "unable to resolve host" in msg || "network is unreachable" in msg ||
                "timed out" in msg || "connection" in msg ->
                "Koneksi internet bermasalah. Periksa jaringan lalu coba lagi."
            "429" in msg -> "Terlalu banyak permintaan. Tunggu beberapa menit lalu coba lagi."
            "video unavailable" in msg || "not available" in msg ->
                "Video tidak tersedia (mungkin dihapus atau dibatasi wilayah)."
            else -> raw.lines().lastOrNull { it.contains("ERROR", true) }
                ?.substringAfter("ERROR:")?.trim()?.take(220)
                ?: raw.lines().lastOrNull { it.isNotBlank() }?.take(220)
                ?: "Terjadi kesalahan."
        }
    }
}
