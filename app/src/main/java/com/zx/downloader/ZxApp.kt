package com.zx.downloader

import android.app.Application
import com.zx.downloader.data.HistoryStore
import com.zx.downloader.engine.Engine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class ZxApp : Application() {
    override fun onCreate() {
        super.onCreate()
        HistoryStore.init(this)
        PDFBoxResourceLoader.init(applicationContext)
        Engine.init(this)
    }
}
