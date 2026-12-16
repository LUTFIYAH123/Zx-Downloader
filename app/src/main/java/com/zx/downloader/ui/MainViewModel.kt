package com.zx.downloader.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.zx.downloader.converter.ConvertManager
import com.zx.downloader.converter.FFmpegRunner
import com.zx.downloader.converter.Formats
import com.zx.downloader.converter.Kind
import com.zx.downloader.converter.PickedFile
import com.zx.downloader.converter.Target
import com.zx.downloader.download.DownloadManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.zx.downloader.engine.Engine
import com.zx.downloader.engine.MediaInfo
import com.zx.downloader.engine.Quality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface FetchState {
    data object Idle : FetchState
    data object Loading : FetchState
    data class Loaded(val info: MediaInfo) : FetchState
    data class Error(val message: String) : FetchState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    var url by mutableStateOf("")
    var fetch by mutableStateOf<FetchState>(FetchState.Idle)
        private set
    var audioMode by mutableStateOf(false)
    var selected by mutableStateOf<Quality?>(null)
    var updateMessage by mutableStateOf<String?>(null)
        private set
    var updating by mutableStateOf(false)
        private set

    private var fetchJob: Job? = null

    // ------------------------------------------------------------ Navigasi
    /** Tab yang diminta dari luar (mis. file dibagikan ke aplikasi). Dinaikkan setiap permintaan. */
    var requestedTab by mutableStateOf(-1 to 0)
        private set

    private fun goTo(tab: Int) {
        requestedTab = tab to (requestedTab.second + 1)
    }

    // ------------------------------------------------------------ Konversi
    var picked by mutableStateOf<List<PickedFile>>(emptyList())
        private set
    var pickError by mutableStateOf<String?>(null)
        private set
    var convertKind by mutableStateOf(Kind.UNSUPPORTED)
        private set
    var convertTarget by mutableStateOf<Target?>(null)

    fun targetsFor(encoders: Set<String>?): List<Target> =
        if (picked.isEmpty() || pickError != null) emptyList()
        else Formats.targets(convertKind, picked.size, encoders)

    fun onFilesPicked(uris: List<Uri>, fromShare: Boolean = false) {
        if (uris.isEmpty()) return
        if (fromShare) goTo(1)
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { uris.map { ConvertManager.describe(getApplication(), it) } }
            picked = files
            val kinds = files.map { it.kind }.distinct()
            pickError = null
            // Jenis campuran atau tidak dikenal: hanya bisa dikompres ke ZIP.
            convertKind = if (kinds.size > 1) Kind.UNSUPPORTED else kinds.first()
            convertTarget = if (pickError == null) {
                Formats.targets(convertKind, files.size, FFmpegRunner.encoders.value).firstOrNull()
            } else null
        }
    }

    fun clearPicked() {
        picked = emptyList()
        pickError = null
        convertTarget = null
    }

    fun startConvert() {
        val t = convertTarget ?: return
        if (picked.isEmpty() || pickError != null) return
        ConvertManager.enqueue(getApplication(), picked, convertKind, t)
        clearPicked()
    }

    /** Ambil link pertama dari teks (mis. teks bagikan "Tonton ini https://…"). */
    fun extractUrl(text: String): String? =
        (Regex("""https?://\S+""").find(text)?.value
            ?: Regex("""(?:www\.)?[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,}/\S+""", RegexOption.IGNORE_CASE).find(text)?.value?.let { "https://$it" })
            ?.trimEnd('.', ',', ')', ']', '"', '\'')

    fun setSharedText(text: String) {
        val link = extractUrl(text) ?: return
        goTo(0)
        url = link
        fetchInfo()
    }

    fun fetchInfo() {
        val link = extractUrl(url.trim()) ?: run {
            fetch = FetchState.Error("Tempel link yang valid (diawali https://).")
            return
        }
        url = link
        fetchJob?.cancel()
        fetch = FetchState.Loading
        fetchJob = viewModelScope.launch {
            try {
                // Tunggu mesin siap (hanya lama saat aplikasi pertama kali dibuka).
                val st = Engine.state.first { it !is Engine.State.Loading }
                if (st is Engine.State.Error) throw IllegalStateException(st.message)
                val info = Engine.fetchInfo(link)
                audioMode = false
                selected = info.videoQualities.firstOrNull { q ->
                    q.id.removePrefix("v").toIntOrNull()?.let { it <= 1080 } ?: true
                } ?: info.videoQualities.firstOrNull()
                fetch = FetchState.Loaded(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                fetch = FetchState.Error(Engine.friendlyError(e))
            }
        }
    }

    fun switchMode(audio: Boolean) {
        val info = (fetch as? FetchState.Loaded)?.info ?: return
        audioMode = audio
        selected = if (audio) info.audioQualities.firstOrNull()
        else info.videoQualities.firstOrNull { q ->
            q.id.removePrefix("v").toIntOrNull()?.let { it <= 1080 } ?: true
        } ?: info.videoQualities.firstOrNull()
    }

    fun clear() {
        fetchJob?.cancel()
        Engine.cancelFetch()
        url = ""
        fetch = FetchState.Idle
        selected = null
    }

    fun startDownload() {
        val info = (fetch as? FetchState.Loaded)?.info ?: return
        val q = selected ?: return
        DownloadManager.enqueue(getApplication(), info, q)
    }

    fun updateEngine() {
        if (updating) return
        updating = true
        updateMessage = null
        viewModelScope.launch {
            updateMessage = try {
                Engine.update(getApplication())
            } catch (e: Throwable) {
                "Gagal memperbarui: " + Engine.friendlyError(e)
            }
            updating = false
        }
    }
}
