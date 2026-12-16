package com.zx.downloader.engine

import org.json.JSONObject
import java.util.Locale

/** Satu pilihan kualitas yang bisa dipilih pengguna. */
data class Quality(
    val id: String,
    val label: String,
    val detail: String,
    val isAudio: Boolean,
    /** Opsi yt-dlp: pasangan (opsi, nilai) — nilai null berarti opsi tanpa argumen. */
    val args: List<Pair<String, String?>>,
)

data class MediaInfo(
    val url: String,
    val title: String,
    val thumbnail: String?,
    val uploader: String?,
    val durationSec: Long,
    val platform: String,
    val videoQualities: List<Quality>,
    val audioQualities: List<Quality>,
    val itemCount: Int,
    val generic: Boolean = false,
) {
    /** Tandai info ini dibaca lewat pembaca umum, sehingga unduhan memakai pembaca yang sama. */
    fun withGeneric(): MediaInfo {
        fun Quality.g() = copy(args = args + ("--use-extractors" to "generic"))
        return copy(generic = true, videoQualities = videoQualities.map { it.g() }, audioQualities = audioQualities.map { it.g() })
    }

    companion object {

        private data class Fmt(
            val height: Int,
            val hasVideo: Boolean,
            val hasAudio: Boolean,
            val size: Long,
        )

        fun parse(url: String, rootJson: JSONObject): MediaInfo {
            // Postingan berisi banyak item (mis. carousel Instagram) dikembalikan sebagai playlist.
            val entries = rootJson.optJSONArray("entries")
            val isPlaylist = rootJson.optString("_type") == "playlist" && entries != null && entries.length() > 0
            val json = if (isPlaylist) entries!!.getJSONObject(0) else rootJson
            val itemCount = if (isPlaylist) entries!!.length() else 1

            val duration = json.optDouble("duration", 0.0).let { if (it.isNaN()) 0L else it.toLong() }
            val formats = mutableListOf<Fmt>()
            json.optJSONArray("formats")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val vcodec = f.optString("vcodec", "")
                    val acodec = f.optString("acodec", "")
                    val height = if (f.isNull("height")) 0 else f.optInt("height", 0)
                    val hasVideo = vcodec != "none" && (height > 0 || vcodec.isNotEmpty())
                    val hasAudio = acodec != "none" && acodec.isNotEmpty()
                    var size = f.optLong("filesize", 0L)
                    if (size <= 0) size = f.optLong("filesize_approx", 0L)
                    if (size <= 0 && duration > 0) {
                        val tbr = f.optDouble("tbr", 0.0)
                        if (!tbr.isNaN() && tbr > 0) size = (tbr * 1000 / 8 * duration).toLong()
                    }
                    formats += Fmt(height, hasVideo && height > 0, hasAudio, size)
                }
            }

            val bestAudioSize = formats.filter { !it.hasVideo && it.hasAudio }.maxOfOrNull { it.size } ?: 0L
            val heights = formats.filter { it.hasVideo }.map { it.height }.distinct().sortedDescending()

            val video = mutableListOf<Quality>()
            for (h in heights) {
                val atH = formats.filter { it.hasVideo && it.height == h }
                val best = atH.maxByOrNull { it.size } ?: continue
                val size = best.size + if (best.hasAudio) 0 else bestAudioSize
                video += Quality(
                    id = "v$h",
                    label = heightLabel(h),
                    detail = "MP4" + sizeText(size),
                    isAudio = false,
                    args = listOf(
                        "-f" to "bv*[height<=$h]+ba/b[height<=$h]/bv*+ba/b",
                        "-S" to "res:$h,vcodec:h264,acodec:aac",
                        "--merge-output-format" to "mp4",
                    ),
                )
            }
            if (video.isEmpty()) {
                video += Quality(
                    id = "vbest",
                    label = "Kualitas terbaik",
                    detail = "Otomatis",
                    isAudio = false,
                    args = listOf(
                        "-f" to "bv*+ba/b",
                        "-S" to "vcodec:h264,acodec:aac",
                        "--merge-output-format" to "mp4",
                    ),
                )
            }

            fun mp3(kbps: Int) = Quality(
                id = "mp3_$kbps",
                label = "MP3 $kbps kbps",
                detail = sizeText(if (duration > 0) kbps * 1000L / 8 * duration else 0L).removePrefix(" · ")
                    .ifEmpty { "Audio" },
                isAudio = true,
                args = listOf(
                    "-f" to "ba/b",
                    "-x" to null,
                    "--audio-format" to "mp3",
                    "--audio-quality" to "${kbps}K",
                ),
            )
            val audio = listOf(
                mp3(320),
                mp3(192),
                mp3(128),
                Quality(
                    id = "m4a",
                    label = "M4A (kualitas asli)",
                    detail = sizeText(bestAudioSize).removePrefix(" · ").ifEmpty { "Tanpa konversi ulang" },
                    isAudio = true,
                    args = listOf(
                        "-f" to "ba[ext=m4a]/ba/b",
                        "-x" to null,
                        "--audio-format" to "m4a",
                    ),
                ),
            )

            val thumb = json.optString("thumbnail").ifBlank { null }
                ?: json.optJSONArray("thumbnails")?.let { t ->
                    if (t.length() > 0) t.optJSONObject(t.length() - 1)?.optString("url") else null
                }

            return MediaInfo(
                url = url,
                title = json.optString("title").ifBlank { json.optString("description").take(80) }
                    .ifBlank { "Tanpa judul" },
                thumbnail = thumb,
                uploader = json.optString("uploader").ifBlank { json.optString("channel") }.ifBlank { null },
                durationSec = duration,
                platform = detectPlatform(url, json.optString("extractor_key")),
                videoQualities = video,
                audioQualities = audio,
                itemCount = itemCount,
            )
        }

        fun detectPlatform(url: String, extractor: String = ""): String {
            val s = (url + " " + extractor).lowercase()
            return when {
                "youtu" in s -> "YouTube"
                "tiktok" in s -> "TikTok"
                "instagram" in s -> "Instagram"
                "pinterest" in s || "pin.it" in s -> "Pinterest"
                "facebook" in s || "fb.watch" in s || "fb.com" in s -> "Facebook"
                else -> hostOf(url) ?: extractor.ifBlank { "Web" }
            }
        }

        private fun hostOf(url: String): String? = try {
            java.net.URI(url).host?.removePrefix("www.")?.removePrefix("m.")?.ifBlank { null }
        } catch (_: Exception) {
            null
        }

        private fun heightLabel(h: Int) = when {
            h >= 4320 -> "${h}p (8K)"
            h >= 2160 -> "${h}p (4K)"
            h >= 1440 -> "${h}p (2K)"
            h >= 1080 -> "${h}p (Full HD)"
            h >= 720 -> "${h}p (HD)"
            else -> "${h}p"
        }

        private fun sizeText(bytes: Long): String =
            if (bytes <= 0) "" else " · ± " + formatSize(bytes)
    }
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "-"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1024) String.format(Locale.US, "%.2f GB", mb / 1024)
    else if (mb >= 1) String.format(Locale.US, "%.1f MB", mb)
    else String.format(Locale.US, "%.0f KB", bytes / 1024.0)
}

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.US, "%d:%02d", m, s)
}
