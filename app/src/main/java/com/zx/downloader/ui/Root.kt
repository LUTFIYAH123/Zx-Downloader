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

    // Link yang dibagikan dari aplikasi lain langsung membuka tab Unduh.
    LaunchedEffect(vm.fetch) {
        if (vm.fetch is FetchState.Loading) tab = 0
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
                    icon = { Icon(ZxIcons.History, null) }, label = { Text("Riwayat") },
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Default.Settings, null) }, label = { Text("Pengaturan") },
                )
            }
        },
    ) { padding ->
        val mod = Modifier.padding(padding)
        when (tab) {
            0 -> DownloadScreen(vm, mod)
            1 -> HistoryScreen(mod)
            else -> SettingsScreen(vm, mod)
        }
    }
}
