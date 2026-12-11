package com.zx.downloader.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

@Composable
fun ZxRoot(vm: MainViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    // Link/file yang dibagikan dari aplikasi lain membuka tab yang sesuai.
    LaunchedEffect(vm.requestedTab) {
        if (vm.requestedTab.first >= 0) tab = vm.requestedTab.first
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(ZxIcons.Download, null) }, label = { Text("Unduh") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(ZxIcons.Convert, null) }, label = { Text("Konversi") },
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(ZxIcons.History, null) }, label = { Text("Riwayat") },
                )
                NavigationBarItem(
                    selected = tab == 3, onClick = { tab = 3 },
                    icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Pengaturan") },
                )
            }
        },
    ) { padding ->
        val mod = Modifier.padding(padding)
        when (tab) {
            0 -> DownloadScreen(vm, mod)
            1 -> ConvertScreen(vm, mod)
            2 -> HistoryScreen(mod)
            else -> SettingsScreen(vm, mod)
        }
    }
}
