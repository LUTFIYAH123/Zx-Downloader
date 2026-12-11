package com.zx.downloader.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HistoryItem(
    val id: String,
    val title: String,
    val uri: String,
    val mime: String,
    val size: Long,
    val time: Long,
    val isAudio: Boolean,
    val platform: String,
    val quality: String,
    val fileName: String,
)

/** Riwayat unduhan disimpan sebagai JSON kecil di memori internal aplikasi. */
object HistoryStore {
    private lateinit var file: File
    private val _items = MutableStateFlow<List<HistoryItem>>(emptyList())
    val items: StateFlow<List<HistoryItem>> = _items.asStateFlow()

    fun init(context: Context) {
        file = File(context.filesDir, "history.json")
        _items.value = load()
    }

    @Synchronized
    fun add(item: HistoryItem) {
        _items.value = listOf(item) + _items.value.filterNot { it.id == item.id }
        save()
    }

    @Synchronized
    fun remove(id: String) {
        _items.value = _items.value.filterNot { it.id == id }
        save()
    }

    private fun load(): List<HistoryItem> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                HistoryItem(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    uri = o.optString("uri"),
                    mime = o.optString("mime"),
                    size = o.optLong("size"),
                    time = o.optLong("time"),
                    isAudio = o.optBoolean("isAudio"),
                    platform = o.optString("platform"),
                    quality = o.optString("quality"),
                    fileName = o.optString("fileName"),
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun save() {
        val arr = JSONArray()
        _items.value.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("title", it.title).put("uri", it.uri)
                    .put("mime", it.mime).put("size", it.size).put("time", it.time)
                    .put("isAudio", it.isAudio).put("platform", it.platform)
                    .put("quality", it.quality).put("fileName", it.fileName)
            )
        }
        try {
            val tmp = File(file.parentFile, "history.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file)
        } catch (_: Exception) {
        }
    }
}
