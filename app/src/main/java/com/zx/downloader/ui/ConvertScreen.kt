package com.zx.downloader.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zx.downloader.converter.CStatus
import com.zx.downloader.converter.ConvertManager
import com.zx.downloader.converter.ConvertTask
import com.zx.downloader.converter.FFmpegRunner
import com.zx.downloader.converter.Formats
import com.zx.downloader.converter.Kind
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.formatSize

@Composable
fun ConvertScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val encoders by FFmpegRunner.encoders.collectAsState()
    val tasks by ConvertManager.tasks.collectAsState()
    val targets = vm.targetsFor(encoders)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.onFilesPicked(uris)
    }

    fun start() {
        vm.startConvert()
        Toast.makeText(ctx, "Ditambahkan ke antrean konversi", Toast.LENGTH_SHORT).show()
    }

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val storageDenied = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) {
            Toast.makeText(ctx, "Izin penyimpanan dibutuhkan untuk menyimpan file.", Toast.LENGTH_LONG).show()
        } else start()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader("Konversi & Kompres", "Ubah format atau kecilkan ukuran semua file") }

        item {
            if (vm.picked.isEmpty()) {
                PrimaryButton("Pilih file", onClick = { picker.launch(arrayOf("*/*")) }, icon = Icons.Default.Add)
            } else {
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (vm.picked.size == 1) "File dipilih" else "${vm.picked.size} file dipilih",
                            color = g.text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                        )
                        if (vm.pickError == null && vm.convertKind != Kind.UNSUPPORTED) {
                            Pill(vm.convertKind.label)
                            Spacer(Modifier.width(8.dp))
                        }
                        GlassIconButton(Icons.Default.Close, "Batal", { vm.clearPicked() })
                    }
                    vm.picked.take(5).forEach { f ->
                        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconBubble(ZxIcons.forMime(f.mime.ifEmpty { "application/octet-stream" }), 34.dp)
                            Spacer(Modifier.width(10.dp))
                            Text(f.name, color = g.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (f.size > 0) Text(formatSize(f.size), color = g.subtext, fontSize = 12.sp)
                        }
                    }
                    if (vm.picked.size > 5) Text("+${vm.picked.size - 5} file lainnya", color = g.subtext, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    GlassButton("Ganti file", onClick = { picker.launch(arrayOf("*/*")) })
                }
            }
        }

        vm.pickError?.let { err -> item { GlassBanner(err, error = true) } }

        if (vm.picked.isEmpty()) {
            item { SupportedCard() }
        } else if (targets.isNotEmpty()) {
            item { SectionTitle("Ubah ke") }
            items(targets, key = { it.id }) { t ->
                SelectRow(t.label, t.note.ifEmpty { null }, vm.convertTarget?.id == t.id) { vm.convertTarget = t }
            }
            item {
                PrimaryButton(
                    "Konversi ke " + (vm.convertTarget?.label ?: ""),
                    onClick = {
                        val perms = neededPermissions(ctx)
                        if (perms.isNotEmpty()) permLauncher.launch(perms) else start()
                    },
                    icon = ZxIcons.Convert,
                    enabled = vm.convertTarget != null,
                )
            }
            if (vm.convertKind == Kind.DOCX || vm.convertKind == Kind.PPTX || vm.convertKind == Kind.PDF) {
                item {
                    Text(
                        "Konversi dokumen membawa teks, judul, huruf tebal/miring, dan tabel. Gambar di dalam dokumen, font khusus, dan tata letak rumit tidak ikut.",
                        color = g.subtext, fontSize = 12.sp,
                    )
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                SectionTitle("Antrean konversi") {
                    if (tasks.any { !it.isActive }) {
                        Text(
                            "Bersihkan", color = g.accent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape).clickable { ConvertManager.clearFinished() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            items(tasks.reversed(), key = { it.id }) { t -> ConvertTaskCard(t) }
        }
    }
}

@Composable
private fun SupportedCard() {
    val g = LocalGlass.current
    val rows = listOf(
        "Video" to "MP4, kompres, MKV, WEBM, GIF, MP3",
        "Musik" to "MP3, M4A, WAV, FLAC, OGG",
        "Gambar" to "JPG, PNG, WEBP, PDF",
        "PDF" to "Word, TXT, JPG/PNG",
        "Word" to "PDF, TXT",
        "Excel" to "PDF, CSV",
        "PowerPoint" to "PDF, TXT",
        "CSV / TXT" to "Excel, PDF, Word",
        "Kompres" to "video, musik, gambar, PDF, Word/Excel/PPT",
        "Semua file" to "ZIP (campur jenis pun bisa)",
    )
    GlassCard {
        Text("Yang bisa dikonversi", color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Spacer(Modifier.height(8.dp))
        rows.forEach { (from, to) ->
            Row(Modifier.padding(vertical = 3.dp)) {
                Text(from, color = g.text, fontWeight = FontWeight.Medium, fontSize = 13.sp, modifier = Modifier.width(100.dp))
                Text("→ $to", color = g.subtext, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Semua proses di HP, tanpa internet. Hasil di Download/${MediaSaver.FOLDER}/${ConvertManager.SUBFOLDER}. Kamu juga bisa Bagikan file dari Galeri/File Manager ke Zx Downloader.",
            color = g.subtext, fontSize = 12.sp,
        )
    }
}

@Composable
private fun ConvertTaskCard(t: ConvertTask) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    GlassCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBubble(ZxIcons.forMime(Formats.mimeOf(t.target.ext)))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = g.text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                val status = when (t.status) {
                    CStatus.QUEUED -> "Menunggu antrean"
                    CStatus.CONVERTING -> if (t.progress >= 0f) "${(t.progress * 100).toInt()}%" else "Mengonversi…"
                    CStatus.SAVING -> "Menyimpan…"
                    CStatus.DONE -> if (t.outputs.size > 1) "Selesai · ${t.outputs.size} file" else "Selesai"
                    CStatus.FAILED -> t.error ?: "Gagal"
                    CStatus.CANCELED -> "Dibatalkan"
                }
                Text(
                    "→ ${t.target.label} · $status", fontSize = 12.sp, maxLines = 3,
                    color = if (t.status == CStatus.FAILED) g.danger else g.subtext,
                )
                if (t.isActive) {
                    Spacer(Modifier.height(8.dp))
                    GlassProgress(if (t.status == CStatus.CONVERTING && t.progress > 0f) t.progress else null)
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                t.isActive -> GlassIconButton(Icons.Default.Close, "Batalkan", { ConvertManager.cancel(t.id) })
                t.status == CStatus.DONE && t.outputs.isNotEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val o = t.outputs.first()
                    GlassIconButton(Icons.Default.Share, "Bagikan", { shareFile(ctx, o.uri, o.mime) })
                    GlassIconButton(Icons.Default.PlayArrow, "Buka", { openFile(ctx, o.uri, o.mime) })
                }
                else -> GlassIconButton(Icons.Default.Refresh, "Ulangi", { ConvertManager.retry(ctx, t.id) })
            }
        }
    }
}
