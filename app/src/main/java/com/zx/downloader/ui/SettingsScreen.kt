package com.zx.downloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.Engine

@Composable
fun SettingsScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val version by Engine.version.collectAsState()
    val engine by Engine.state.collectAsState()
    val appVersion = remember(ctx) {
        try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
        } catch (_: Exception) {
            "-"
        }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Pengaturan", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        SettingCard("Mesin unduh (yt-dlp)") {
            Text(
                "Versi: " + (version ?: if (engine is Engine.State.Loading) "menyiapkan…" else "-"),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "YouTube, TikTok, dan lainnya sering berubah. Kalau link tiba-tiba gagal, perbarui mesin ini. " +
                    "Pembaruan otomatis juga dicek sekali sehari.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = { vm.updateEngine() },
                enabled = !vm.updating && engine is Engine.State.Ready,
            ) {
                if (vm.updating) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                }
                Spacer(Modifier.width(8.dp))
                Text(if (vm.updating) "Memperbarui…" else "Perbarui yt-dlp")
            }
            vm.updateMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        SettingCard("Lokasi penyimpanan") {
            Text("Internal › Download › ${MediaSaver.FOLDER}", style = MaterialTheme.typography.bodyMedium)
            Text(
                "Video dan musik juga muncul di Galeri dan pemutar musik.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SettingCard("Catatan") {
            Text("• Konten privat atau yang wajib login (sering di Instagram/Facebook) tidak bisa diunduh.", style = MaterialTheme.typography.bodySmall)
            Text("• Video 1080p ke atas di YouTube digabung dengan FFmpeg, jadi ada jeda \"Memproses\" setelah 100%.", style = MaterialTheme.typography.bodySmall)
            Text("• Unduh hanya konten milik sendiri atau yang diizinkan pemiliknya.", style = MaterialTheme.typography.bodySmall)
            Text("• Konversi dokumen (Word, PowerPoint, PDF) membawa teks dan tabel, tanpa gambar dan tata letak asli. File .doc/.xls/.ppt lama perlu disimpan ulang sebagai .docx/.xlsx/.pptx.", style = MaterialTheme.typography.bodySmall)
            Text("• Hasil konversi tersimpan di Download/${MediaSaver.FOLDER}/Konversi.", style = MaterialTheme.typography.bodySmall)
        }

        Text(
            "Zx Downloader v$appVersion · yt-dlp + FFmpeg",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SettingCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}
