package com.zx.downloader.converter

import android.content.Context
import java.io.File

/** Konversi video & audio memakai FFmpeg. */
object MediaConverter {

    private fun require(encoder: String, name: String) {
        if (FFmpegRunner.encoders.value != null && !FFmpegRunner.has(encoder)) {
            throw ConvertException("Encoder $name tidak tersedia di perangkat ini.")
        }
    }

    private fun videoCodec(crf: Int): List<String> =
        if (FFmpegRunner.encoders.value == null || FFmpegRunner.has("libx264")) {
            listOf("-c:v", "libx264", "-preset", "veryfast", "-crf", crf.toString(), "-pix_fmt", "yuv420p")
        } else {
            listOf("-c:v", "mpeg4", "-q:v", if (crf >= 28) "7" else "4")
        }

    suspend fun convert(
        ctx: Context,
        id: String,
        input: File,
        target: Target,
        out: File,
        onProgress: (Float) -> Unit,
    ) {
        val inp = input.absolutePath
        val dst = out.absolutePath
        var limit: Double? = null
        val args: List<String> = when (target.id) {
            "mp4" -> listOf("-i", inp, "-map", "0:v:0", "-map", "0:a:0?") + videoCodec(23) +
                listOf("-c:a", "aac", "-b:a", "160k", "-movflags", "+faststart", dst)
            "mp4_720", "mp4_480" -> {
                val h = if (target.id == "mp4_720") 720 else 480
                listOf("-i", inp, "-map", "0:v:0", "-map", "0:a:0?", "-vf", "scale=-2:'min($h,ih)'") +
                    videoCodec(28) + listOf("-c:a", "aac", "-b:a", "128k", "-movflags", "+faststart", dst)
            }
            "cmp_vid_small" -> listOf("-i", inp, "-map", "0:v:0", "-map", "0:a:0?") + videoCodec(32) +
                listOf("-c:a", "aac", "-b:a", "96k", "-movflags", "+faststart", dst)
            "cmp_vid_360" -> listOf("-i", inp, "-map", "0:v:0", "-map", "0:a:0?", "-vf", "scale=-2:'min(360,ih)'") +
                videoCodec(32) + listOf("-c:a", "aac", "-b:a", "64k", "-movflags", "+faststart", dst)
            "cmp_aud_96" -> listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "aac", "-b:a", "96k", dst)
            "cmp_aud_64" -> listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "aac", "-b:a", "64k", "-ac", "1", dst)
            "mkv_copy" -> listOf("-i", inp, "-map", "0", "-c", "copy", dst)
            "webm" -> {
                val v = if (FFmpegRunner.encoders.value == null || FFmpegRunner.has("libvpx-vp9")) {
                    listOf("-c:v", "libvpx-vp9", "-deadline", "realtime", "-cpu-used", "8", "-row-mt", "1", "-b:v", "0", "-crf", "34")
                } else {
                    require("libvpx", "VP8")
                    listOf("-c:v", "libvpx", "-deadline", "realtime", "-cpu-used", "8", "-b:v", "1M")
                }
                val a = if (FFmpegRunner.encoders.value == null || FFmpegRunner.has("libopus")) {
                    listOf("-c:a", "libopus", "-b:a", "128k")
                } else {
                    listOf("-c:a", "libvorbis", "-q:a", "5")
                }
                listOf("-i", inp, "-map", "0:v:0", "-map", "0:a:0?") + v + a + listOf(dst)
            }
            "gif" -> {
                limit = 15.0
                listOf(
                    "-t", "15", "-i", inp,
                    "-filter_complex", "fps=12,scale=480:-1:flags=lanczos,split[a][b];[a]palettegen[p];[b][p]paletteuse",
                    "-loop", "0", dst,
                )
            }
            "mp3_320", "mp3_192", "mp3_128" -> {
                require("libmp3lame", "MP3")
                val br = target.id.substringAfter("mp3_")
                listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "libmp3lame", "-b:a", "${br}k", dst)
            }
            "m4a" -> listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "aac", "-b:a", "192k", dst)
            "wav" -> listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "pcm_s16le", dst)
            "flac" -> listOf("-i", inp, "-vn", "-map", "0:a:0", "-c:a", "flac", dst)
            "ogg" -> {
                val a = if (FFmpegRunner.encoders.value == null || FFmpegRunner.has("libvorbis")) {
                    listOf("-c:a", "libvorbis", "-q:a", "6")
                } else {
                    listOf("-c:a", "libopus", "-b:a", "160k")
                }
                listOf("-i", inp, "-vn", "-map", "0:a:0") + a + listOf(dst)
            }
            else -> throw ConvertException("Format tujuan tidak dikenal.")
        }
        FFmpegRunner.run(ctx, id, args, limit, onProgress)
        if (!out.exists() || out.length() == 0L) throw ConvertException("File hasil konversi kosong.")
    }
}
