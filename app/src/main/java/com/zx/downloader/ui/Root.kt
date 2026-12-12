package com.zx.downloader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private val navItems = listOf(
    NavItem("Unduh", ZxIcons.Download),
    NavItem("Konversi", ZxIcons.Convert),
    NavItem("Riwayat", ZxIcons.History),
    NavItem("Pengaturan", Icons.Default.Settings),
)

@Composable
fun ZxRoot(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Link/file yang dibagikan dari aplikasi lain membuka tab yang sesuai.
    LaunchedEffect(vm.requestedTab) {
        if (vm.requestedTab.first >= 0) tab = vm.requestedTab.first
    }

    LiquidBackground {
        // Isi layar; ruang bawah disisakan untuk menu melayang.
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = 0.dp)) {
            when (tab) {
                0 -> DownloadScreen(vm)
                1 -> ConvertScreen(vm)
                2 -> HistoryScreen()
                else -> SettingsScreen(vm)
            }
        }
        GlassNavBar(
            items = navItems,
            selected = tab,
            onSelect = { tab = it },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
        )
    }
}

/** Ruang kosong di bawah daftar agar tidak tertutup menu melayang. */
val NavClearance = 110.dp
