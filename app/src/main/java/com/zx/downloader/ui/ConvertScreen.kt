package com.zx.downloader.ui

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.zx.downloader.converter.CStatus
import com.zx.downloader.converter.ConvertManager
import com.zx.downloader.converter.ConvertTask
import com.zx.downloader.converter.FFmpegRunner
import com.zx.downloader.converter.Kind
import com.zx.downloader.converter.Target
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.formatSize

@Composable
fun ConvertScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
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
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Konversi File", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "Video · Musik · Gambar · PDF · Word · Excel · PowerPoint · CSV · TXT",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            if (vm.picked.isEmpty()) {
                Button(
                    onClick = { picker.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Default.Add, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Pilih file")
                }
            } else {
                PickedCard(vm, onChange = { picker.launch(arrayOf("*/*")) })
            }
        }

        vm.pickError?.let { err -> item { ErrorBanner(err) } }

        if (vm.picked.isEmpty()) {
            item { SupportedCard() }
        } else if (targets.isNotEmpty()) {
            item {
                Text("Ubah ke", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            items(targets, key = { it.id }) { t ->
                TargetRow(t, selected = vm.convertTarget?.id == t.id) { vm.convertTarget = t }
            }
            item {
                Button(
                    onClick = {
                        val perms = neededPermissions(ctx)
                        if (perms.isNotEmpty()) permLauncher.launch(perms) else start()
                    },
                    enabled = vm.convertTarget != null,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(ZxIcons.Convert, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Konversi ke " + (vm.convertTarget?.label ?: ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (vm.convertKind == Kind.DOCX || vm.convertKind == Kind.PPTX || vm.convertKind == Kind.PDF) {
                item {
                    Text(
                        "Catatan: konversi dokumen di HP membawa teks, judul, huruf tebal/miring, dan tabel. " +
                            "Gambar di dalam dokumen, font khusus, dan tata letak rumit tidak ikut.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Antrean konversi",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (tasks.any { !it.isActive }) {
                        TextButton(onClick = { ConvertManager.clearFinished() }) { Text("Bersihkan") }
                    }
                }
            }
            items(tasks.reversed(), key = { it.id }) { t -> ConvertTaskCard(t) }
        }
    }
}

@Composable
private fun PickedCard(vm: MainViewModel, onChange: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (vm.picked.size == 1) "File dipilih" else "${vm.picked.size} file dipilih",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (vm.pickError == null && vm.convertKind != Kind.UNSUPPORTED) {
                    Text(
                        vm.convertKind.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                IconButton(onClick = { vm.clearPicked() }) { Icon(Icons.Default.Close, "Batal") }
            }
            vm.picked.take(5).forEach { f ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(ZxIcons.forMime(f.mime.ifEmpty { "application/octet-stream" }), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (f.size > 0) {
                        Text(
                            formatSize(f.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (vm.picked.size > 5) {
                Text("+${vm.picked.size - 5} file lainnya", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(4.dp))
            OutlinedButton(onClick = onChange) { Text("Ganti file") }
        }
    }
}

@Composable
private fun ErrorBanner(text: String) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.errorContainer).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer)
        Spacer(Modifier.width(12.dp))
        Text(text, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SupportedCard() {
    val rows = listOf(
        "Video" to "MP4, kompres 720p/480p, MKV, WEBM, GIF, MP3, M4A, WAV",
        "Musik" to "MP3, M4A, WAV, FLAC, OGG",
        "Gambar" to "JPG, PNG, WEBP, PDF (bisa gabung banyak gambar)",
        "PDF" to "Word, TXT, JPG/PNG per halaman",
        "Word (.docx)" to "PDF, TXT",
        "Excel (.xlsx)" to "PDF, CSV",
        "PowerPoint (.pptx)" to "PDF, TXT",
        "CSV" to "Excel, PDF",
        "TXT" to "PDF, Word",
    )
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Yang bisa dikonversi", fontWeight = FontWeight.SemiBold)
            rows.forEach { (from, to) ->
                Row {
                    Text(from, fontWeight = FontWeight.Medium, modifier = Modifier.width(120.dp),
                        style = MaterialTheme.typography.bodySmall)
                    Text("→ $to", style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                "Semua proses berjalan di HP tanpa internet. Hasil tersimpan di Download/${MediaSaver.FOLDER}/${ConvertManager.SUBFOLDER}. " +
                    "Kamu juga bisa membagikan file dari Galeri atau File Manager ke Zx Downloader.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TargetRow(t: Target, selected: Boolean, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(t.label, fontWeight = FontWeight.Medium)
            if (t.note.isNotEmpty()) {
                Text(t.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ConvertTaskCard(t: ConvertTask) {
    val ctx = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ZxIcons.forMime(com.zx.downloader.converter.Formats.mimeOf(t.target.ext)), null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                val status = when (t.status) {
                    CStatus.QUEUED -> "Menunggu antrean"
                    CStatus.CONVERTING -> if (t.progress >= 0f) "${(t.progress * 100).toInt()}%" else "Mengonversi…"
                    CStatus.SAVING -> "Menyimpan…"
                    CStatus.DONE -> if (t.outputs.size > 1) "Selesai · ${t.outputs.size} file" else "Selesai"
                    CStatus.FAILED -> t.error ?: "Gagal"
                    CStatus.CANCELED -> "Dibatalkan"
                }
                Text(
                    "→ ${t.target.label} · $status",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (t.status == CStatus.FAILED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
                if (t.isActive) {
                    Spacer(Modifier.height(6.dp))
                    if (t.status == CStatus.CONVERTING && t.progress > 0f) {
                        LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
            when {
                t.isActive -> IconButton(onClick = { ConvertManager.cancel(t.id) }) {
                    Icon(Icons.Default.Close, "Batalkan")
                }
                t.status == CStatus.DONE && t.outputs.isNotEmpty() -> Row {
                    val o = t.outputs.first()
                    IconButton(onClick = { shareFile(ctx, o.uri, o.mime) }) { Icon(Icons.Default.Share, "Bagikan") }
                    IconButton(onClick = { openFile(ctx, o.uri, o.mime) }) { Icon(Icons.Default.PlayArrow, "Buka") }
                }
                t.status == CStatus.FAILED || t.status == CStatus.CANCELED ->
                    IconButton(onClick = { ConvertManager.retry(ctx, t.id) }) { Icon(Icons.Default.Refresh, "Ulangi") }
            }
        }
    }
}
