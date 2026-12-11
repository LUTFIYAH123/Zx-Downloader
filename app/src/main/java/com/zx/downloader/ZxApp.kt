package com.zx.downloader

import android.app.Application
import com.zx.downloader.data.HistoryStore
import com.zx.downloader.engine.Engine

class ZxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        HistoryStore.init(this)
        Engine.init(this)
    }
}
