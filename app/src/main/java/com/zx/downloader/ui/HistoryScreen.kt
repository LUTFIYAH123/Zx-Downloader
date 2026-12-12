package com.zx.downloader.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zx.downloader.data.HistoryItem
import com.zx.downloader.data.HistoryStore
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.formatSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun openFile(ctx: Context, uri: String, mime: String) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(Uri.parse(uri), mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        ctx.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(ctx, "Tidak ada aplikasi untuk membuka file ini", Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(ctx, "File tidak bisa dibuka (mungkin sudah dipindah/dihapus)", Toast.LENGTH_SHORT).show()
    }
}

fun shareFile(ctx: Context, uri: String, mime: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, Uri.parse(uri))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, "Bagikan").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun HistoryScreen(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val items by HistoryStore.items.collectAsState()
    var toDelete by remember { mutableStateOf<HistoryItem?>(null) }
    val dateFmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale("id", "ID")) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 8.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { ScreenHeader("Riwayat", "Download/${MediaSaver.FOLDER}") }
        if (items.isEmpty()) {
            item {
                GlassCard {
                    Text(
                        "Belum ada file.\nUnduhan dan hasil konversi yang selesai akan muncul di sini.",
                        color = g.subtext, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    )
                }
            }
        }
        items(items, key = { it.id }) { h ->
            GlassCard(onClick = { openFile(ctx, h.uri, h.mime) }, padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBubble(if (h.isAudio) ZxIcons.Music else ZxIcons.forMime(h.mime))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(h.title, color = g.text, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text("${h.platform} · ${h.quality} · ${formatSize(h.size)}", color = g.subtext, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(dateFmt.format(Date(h.time)), color = g.subtext, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassIconButton(Icons.Default.Share, "Bagikan", { shareFile(ctx, h.uri, h.mime) })
                    Spacer(Modifier.width(6.dp))
                    GlassIconButton(Icons.Default.Delete, "Hapus", { toDelete = h }, tint = g.danger)
                }
            }
        }
    }

    toDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Hapus file?") },
            text = { Text("\"${h.title}\" akan dihapus dari perangkat dan dari riwayat.") },
            confirmButton = {
                TextButton(onClick = {
                    MediaSaver.delete(ctx, Uri.parse(h.uri))
                    HistoryStore.remove(h.id)
                    toDelete = null
                }) { Text("Hapus file") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { HistoryStore.remove(h.id); toDelete = null }) { Text("Hanya riwayat") }
                    TextButton(onClick = { toDelete = null }) { Text("Batal") }
                }
            },
        )
    }
}
