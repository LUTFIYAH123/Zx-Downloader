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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.zx.downloader.download.DownloadManager
import com.zx.downloader.download.DownloadTask
import com.zx.downloader.download.Status
import com.zx.downloader.engine.Engine
import com.zx.downloader.engine.MediaInfo
import com.zx.downloader.engine.formatDuration

internal fun neededPermissions(ctx: Context): Array<String> {
    val list = mutableListOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) list += Manifest.permission.POST_NOTIFICATIONS
    if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) list += Manifest.permission.WRITE_EXTERNAL_STORAGE
    return list.filter {
        ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED
    }.toTypedArray()
}

@Composable
fun DownloadScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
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
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { ScreenHeader("Zx Downloader", "Video dari YouTube, TikTok, Instagram, dan ribuan situs lain") }

        when (val e = engine) {
            is Engine.State.Loading -> item {
                GlassBanner("Menyiapkan mesin unduh… hanya lama saat pertama kali dibuka.", loading = true)
            }
            is Engine.State.Error -> item { GlassBanner("Mesin unduh gagal disiapkan: ${e.message}", error = true) }
            else -> Unit
        }

        item {
            Row(
                Modifier.fillMaxWidth().height(58.dp).glass(RoundedCornerShape(20.dp)).padding(start = 16.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (vm.url.isEmpty()) Text("Tempel link video di sini", color = g.subtext, fontSize = 16.sp)
                    BasicTextField(
                        value = vm.url,
                        onValueChange = { vm.url = it },
                        singleLine = true,
                        textStyle = TextStyle(color = g.text, fontSize = 16.sp),
                        cursorBrush = SolidColor(g.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.fetchInfo() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (vm.url.isEmpty()) {
                    GlassIconButton(ZxIcons.Paste, "Tempel", {
                        clipboard.getText()?.text?.let { vm.url = it.trim() }
                    })
                } else {
                    GlassIconButton(Icons.Default.Close, "Hapus", { vm.clear() })
                }
            }
        }

        item {
            if (vm.url.isEmpty()) {
                GlassButton(
                    "Tempel & cari", modifier = Modifier.fillMaxWidth(), icon = ZxIcons.Paste,
                    onClick = {
                        val t = clipboard.getText()?.text?.trim().orEmpty()
                        if (t.isEmpty()) Toast.makeText(ctx, "Papan klip kosong", Toast.LENGTH_SHORT).show()
                        else { vm.url = t; vm.fetchInfo() }
                    },
                )
            } else {
                PrimaryButton(
                    "Cari video",
                    onClick = { focus.clearFocus(); vm.fetchInfo() },
                    icon = Icons.Default.Search,
                    enabled = vm.fetch !is FetchState.Loading,
                )
            }
        }

        when (val f = vm.fetch) {
            FetchState.Idle -> item { HowTo() }
            FetchState.Loading -> item {
                GlassCard {
                    GlassProgress(null)
                    Spacer(Modifier.height(10.dp))
                    Text("Mengambil info video…", color = g.subtext)
                }
            }
            is FetchState.Error -> item { GlassBanner(f.message, error = true) }
            is FetchState.Loaded -> {
                item { MediaCard(f.info) }
                item {
                    GlassSegmented(
                        listOf("Video" to ZxIcons.Movie, "Musik" to ZxIcons.Music),
                        selected = if (vm.audioMode) 1 else 0,
                        onSelect = { vm.switchMode(it == 1) },
                    )
                }
                val list = if (vm.audioMode) f.info.audioQualities else f.info.videoQualities
                items(list, key = { it.id }) { q ->
                    SelectRow(q.label, q.detail, vm.selected?.id == q.id) { vm.selected = q }
                }
                item {
                    PrimaryButton(
                        "Unduh " + (vm.selected?.label ?: ""),
                        onClick = { download() },
                        icon = ZxIcons.Download,
                        enabled = vm.selected != null && engine is Engine.State.Ready,
                    )
                }
            }
        }

        if (tasks.isNotEmpty()) {
            item {
                SectionTitle("Antrean unduhan") {
                    if (tasks.any { !it.isActive }) {
                        Text(
                            "Bersihkan", color = g.accent, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(CircleShape)
                                .clickable { DownloadManager.clearFinished() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            items(tasks.reversed(), key = { it.id }) { t -> TaskCard(t) }
        }
    }
}

@Composable
private fun HowTo() {
    val g = LocalGlass.current
    GlassCard {
        Text("Cara pakai", color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
        Spacer(Modifier.height(8.dp))
        listOf(
            "Salin link video dari situs mana pun (YouTube, TikTok, IG, FB, Pinterest, Twitter/X, Vimeo, dll.).",
            "Tempel di sini, atau tekan Bagikan → Zx Downloader dari aplikasinya.",
            "Pilih Video atau Musik, pilih kualitas, lalu tekan Unduh.",
        ).forEachIndexed { i, s ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(g.accentBrush),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(10.dp))
                Text(s, color = g.text, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(6.dp))
        Text("File tersimpan di folder Download/Zx Downloader.", color = g.subtext, fontSize = 12.sp)
    }
}

@Composable
private fun MediaCard(info: MediaInfo) {
    val g = LocalGlass.current
    Column(Modifier.fillMaxWidth().glass()) {
        Box {
            AsyncImage(
                model = info.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(190.dp).background(g.fillBottom),
            )
            val dur = formatDuration(info.durationSec)
            if (dur.isNotEmpty()) {
                Text(
                    dur, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                        .clip(CircleShape).background(Color(0x99000000))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Pill(info.platform, Modifier.align(Alignment.TopStart).padding(10.dp))
        }
        Column(Modifier.padding(16.dp)) {
            Text(info.title, color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            info.uploader?.let { Text(it, color = g.subtext, fontSize = 13.sp) }
            if (info.itemCount > 1) {
                Text("Postingan berisi ${info.itemCount} item; yang diunduh item pertama.", color = g.accent, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun TaskCard(t: DownloadTask) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    GlassCard(padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = t.thumbnail, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(g.fillBottom),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, color = g.text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                val status = when (t.status) {
                    Status.QUEUED -> "Menunggu antrean"
                    Status.DOWNLOADING -> "${(t.progress * 100).toInt()}%" +
                        (if (t.etaSec > 0) " · sisa ${formatDuration(t.etaSec)}" else "")
                    Status.PROCESSING -> "Memproses (gabung/konversi)…"
                    Status.SAVING -> "Menyimpan ke Download…"
                    Status.DONE -> "Selesai · Download/Zx Downloader"
                    Status.FAILED -> t.error ?: "Gagal"
                    Status.CANCELED -> "Dibatalkan"
                }
                Text(
                    "${t.quality.label} · $status", fontSize = 12.sp, maxLines = 3,
                    color = if (t.status == Status.FAILED) g.danger else g.subtext,
                )
                if (t.isActive) {
                    Spacer(Modifier.height(8.dp))
                    GlassProgress(if (t.status == Status.DOWNLOADING && t.progress > 0f) t.progress else null)
                }
            }
            Spacer(Modifier.width(8.dp))
            when {
                t.isActive -> GlassIconButton(Icons.Default.Close, "Batalkan", { DownloadManager.cancel(t.id) })
                t.status == Status.DONE -> GlassIconButton(Icons.Default.PlayArrow, "Buka", {
                    openFile(ctx, t.resultUri ?: return@GlassIconButton, t.mime ?: "*/*")
                })
                else -> GlassIconButton(Icons.Default.Refresh, "Ulangi", { DownloadManager.retry(ctx, t.id) })
            }
        }
    }
}
