package com.zx.downloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zx.downloader.data.MediaSaver
import com.zx.downloader.engine.Engine

@Composable
fun SettingsScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val g = LocalGlass.current
    val version by Engine.version.collectAsState()
    val engine by Engine.state.collectAsState()
    val appVersion = remember(ctx) {
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "-" }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = NavClearance),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ScreenHeader("Pengaturan", "Mesin unduh, penyimpanan, dan info")

        GlassCard {
            Text("Mesin unduh (yt-dlp)", color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text("Versi: " + (version ?: if (engine is Engine.State.Loading) "menyiapkan…" else "-"), color = g.text)
            Spacer(Modifier.height(4.dp))
            Text(
                "YouTube, TikTok, dan lainnya sering berubah. Kalau link tiba-tiba gagal, perbarui mesin ini. Pembaruan otomatis dicek sekali sehari.",
                color = g.subtext, fontSize = 13.sp,
            )
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                if (vm.updating) "Memperbarui…" else "Perbarui yt-dlp",
                onClick = { vm.updateEngine() },
                icon = Icons.Default.Refresh,
                enabled = !vm.updating && engine is Engine.State.Ready,
            )
            vm.updateMessage?.let { Spacer(Modifier.height(8.dp)); Text(it, color = g.subtext, fontSize = 13.sp) }
        }

        GlassCard {
            Text("Lokasi penyimpanan", color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            Text("Download › ${MediaSaver.FOLDER}", color = g.text)
            Text("Hasil konversi: Download › ${MediaSaver.FOLDER} › Konversi", color = g.text)
            Spacer(Modifier.height(4.dp))
            Text("Video dan musik juga muncul di Galeri dan pemutar musik.", color = g.subtext, fontSize = 13.sp)
        }

        GlassCard {
            Text("Catatan", color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
            Spacer(Modifier.height(6.dp))
            listOf(
                "Konten privat atau wajib login (sering di Instagram/Facebook) tidak bisa diunduh.",
                "Video 1080p ke atas di YouTube digabung dengan FFmpeg, jadi ada jeda \"Memproses\" setelah 100%.",
                "Konversi dokumen membawa teks dan tabel, tanpa gambar dan tata letak asli. File .doc/.xls/.ppt lama perlu disimpan ulang sebagai .docx/.xlsx/.pptx.",
                "Unduh hanya konten milik sendiri atau yang diizinkan pemiliknya.",
            ).forEach { Text("•  $it", color = g.subtext, fontSize = 13.sp, modifier = Modifier.padding(vertical = 2.dp)) }
        }

        Text(
            "Zx Downloader v$appVersion · yt-dlp + FFmpeg",
            color = g.subtext, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(),
        )
    }
}
