package com.zx.downloader.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.zx.downloader.download.DownloadManager
import com.zx.downloader.download.DownloadTask
import com.zx.downloader.download.Status
import com.zx.downloader.engine.Engine
import com.zx.downloader.engine.MediaInfo
import com.zx.downloader.engine.Quality
import com.zx.downloader.engine.formatDuration

internal fun neededPermissions(ctx: Context): Array<String> {
    val list = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) list += Manifest.permission.POST_NOTIFICATIONS
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) list += Manifest.permission.WRITE_EXTERNAL_STORAGE
    return list.filter {
        ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
    }.toTypedArray()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focus = LocalFocusManager.current
    val engine by Engine.state.collectAsState()
    val tasks by DownloadManager.tasks.collectAsState()

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val storageDenied = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            result[Manifest.permission.WRITE_EXTERNAL_STORAGE] == false
        if (storageDenied) {
            Toast.makeText(ctx, "Izin penyimpanan dibutuhkan untuk menyimpan file.", Toast.LENGTH_LONG).show()
        } else {
            vm.startDownload()
            Toast.makeText(ctx, "Ditambahkan ke antrean unduhan", Toast.LENGTH_SHORT).show()
        }
    }

    fun download() {
        val perms = neededPermissions(ctx)
        if (perms.isNotEmpty()) permLauncher.launch(perms) else {
            vm.startDownload()
            Toast.makeText(ctx, "Ditambahkan ke antrean unduhan", Toast.LENGTH_SHORT).show()
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Column {
                Text("Zx Downloader", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    "YouTube · TikTok · Instagram · Facebook",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        when (val e = engine) {
            is Engine.State.Loading -> item {
                InfoBanner("Menyiapkan mesin unduh… Proses ini hanya lama saat aplikasi pertama kali dibuka.", loading = true)
            }
            is Engine.State.Error -> item { InfoBanner("Mesin unduh gagal disiapkan: ${e.message}", error = true) }
            else -> Unit
        }

        item {
            OutlinedTextField(
                value = vm.url,
                onValueChange = { vm.url = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Tempel link video") },
                placeholder = { Text("https://…") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.fetchInfo() }),
                trailingIcon = {
                    if (vm.url.isEmpty()) {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.let { vm.url = it.trim() }
                        }) { Icon(ZxIcons.Paste, "Tempel") }
                    } else {
                        IconButton(onClick = { vm.clear() }) { Icon(Icons.Default.Close, "Hapus") }
                    }
                },
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.url.isEmpty()) {
                    FilledTonalButton(
                        onClick = {
                            val t = clipboard.getText()?.text?.trim().orEmpty()
                            if (t.isEmpty()) Toast.makeText(ctx, "Papan klip kosong", Toast.LENGTH_SHORT).show()
                            else { vm.url = t; vm.fetchInfo() }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(ZxIcons.Paste, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Tempel & cari")
                    }
                } else {
                    Button(
                        onClick = { focus.clearFocus(); vm.fetchInfo() },
                        enabled = vm.fetch !is FetchState.Loading,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Cari video")
                    }
                }
            }
        }

        when (val f = vm.fetch) {
            FetchState.Idle -> item { HowTo() }
            FetchState.Loading -> item {
                Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("Mengambil info video…", style = MaterialTheme.typography.bodyMedium)
                }
            }
            is FetchState.Error -> item { InfoBanner(f.message, error = true) }
            is FetchState.Loaded -> {
                item { MediaCard(f.info) }
                item {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = !vm.audioMode,
                            onClick = { vm.switchMode(false) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(ZxIcons.Movie, null, Modifier.size(18.dp)) },
                        ) { Text("Video") }
                        SegmentedButton(
                            selected = vm.audioMode,
                            onClick = { vm.switchMode(true) },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(ZxIcons.Music, null, Modifier.size(18.dp)) },
                        ) { Text("Musik / Audio") }
                    }
                }
                val list = if (vm.audioMode) f.info.audioQualities else f.info.videoQualities
                items(list, key = { it.id }) { q ->
                    QualityRow(q, selected = vm.selected?.id == q.id) { vm.selected = q }
                }
                item {
                    Button(
                        onClick = { download() },
                        enabled = vm.selected != null && engine is Engine.State.Ready,
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(ZxIcons.Download, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Unduh " + (vm.selected?.label ?: ""))
                    }
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Antrean unduhan",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (tasks.any { !it.isActive }) {
                        TextButton(onClick = { DownloadManager.clearFinished() }) { Text("Bersihkan") }
                    }
                }
            }
            items(tasks.reversed(), key = { it.id }) { t -> TaskCard(t) }
        }
    }
}

@Composable
private fun HowTo() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Cara pakai", fontWeight = FontWeight.SemiBold)
            Text("1. Salin link video dari YouTube, TikTok, Instagram, atau Facebook.")
            Text("2. Tempel di sini, atau tekan Bagikan → Zx Downloader dari aplikasinya.")
            Text("3. Pilih Video atau Musik, pilih kualitas, lalu tekan Unduh.")
            Text(
                "File tersimpan di folder Download/Zx Downloader.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun InfoBanner(text: String, loading: Boolean = false, error: Boolean = false) {
    val bg = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (error) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = fg)
        else if (error) Icon(Icons.Default.Warning, null, tint = fg)
        Spacer(Modifier.width(12.dp))
        Text(text, color = fg, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MediaCard(info: MediaInfo) {
    Card {
        Column {
            Box {
                AsyncImage(
                    model = info.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(190.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
                val dur = formatDuration(info.durationSec)
                if (dur.isNotEmpty()) {
                    Text(
                        dur,
                        color = androidx.compose.ui.graphics.Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(androidx.compose.ui.graphics.Color(0xAA000000))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Column(Modifier.padding(12.dp)) {
                Text(info.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(info.platform, info.uploader).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (info.itemCount > 1) {
                    Text(
                        "Postingan ini berisi ${info.itemCount} item; yang diunduh item pertama.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun QualityRow(q: Quality, selected: Boolean, onClick: () -> Unit) {
    val border = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(border)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column(Modifier.weight(1f)) {
            Text(q.label, fontWeight = FontWeight.Medium)
            Text(q.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TaskCard(t: DownloadTask) {
    val ctx = LocalContext.current
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = t.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                val status = when (t.status) {
                    Status.QUEUED -> "Menunggu antrean"
                    Status.DOWNLOADING -> "${(t.progress * 100).toInt()}%" +
                        (if (t.etaSec > 0) " · sisa ${formatDuration(t.etaSec)}" else "")
                    Status.PROCESSING -> "Memproses (gabung/konversi)…"
                    Status.SAVING -> "Menyimpan ke Download…"
                    Status.DONE -> "Selesai · tersimpan di Download/Zx Downloader"
                    Status.FAILED -> t.error ?: "Gagal"
                    Status.CANCELED -> "Dibatalkan"
                }
                Text(
                    "${t.quality.label} · $status",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (t.status == Status.FAILED) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
                if (t.isActive) {
                    Spacer(Modifier.height(6.dp))
                    if (t.status == Status.DOWNLOADING && t.progress > 0f) {
                        LinearProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
            when {
                t.isActive -> IconButton(onClick = { DownloadManager.cancel(t.id) }) {
                    Icon(Icons.Default.Close, "Batalkan")
                }
                t.status == Status.DONE -> IconButton(onClick = {
                    openFile(ctx, t.resultUri ?: return@IconButton, t.mime ?: "*/*")
                }) { Icon(Icons.Default.PlayArrow, "Buka") }
                t.status == Status.FAILED || t.status == Status.CANCELED ->
                    IconButton(onClick = { DownloadManager.retry(ctx, t.id) }) {
                        Icon(Icons.Default.Refresh, "Ulangi")
                    }
            }
        }
    }
}
