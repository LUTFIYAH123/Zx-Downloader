package com.zx.downloader.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.zx.downloader.MainActivity
import com.zx.downloader.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Menjaga unduhan tetap berjalan saat aplikasi ditutup, dengan notifikasi progres. */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null
    private val notified = mutableSetOf<String>()
    @Volatile private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
        // Tugas yang sudah selesai sebelum service ini dibuat tidak perlu dinotifikasi ulang.
        DownloadManager.tasks.value.filter { !it.isActive }.forEach { notified += it.id }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val active = DownloadManager.tasks.value.filter { it.isActive }
        ServiceCompat.startForeground(
            this,
            ONGOING_ID,
            buildProgress(active),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (collector == null) {
            collector = scope.launch {
                DownloadManager.tasks.collect { list ->
                    list.filter { !it.isActive && it.id !in notified }.forEach { t ->
                        notified += t.id
                        if (t.status == Status.DONE || t.status == Status.FAILED) postResult(t)
                    }
                    val running = list.filter { it.isActive }
                    if (running.isEmpty()) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelfResult(lastStartId)
                    } else {
                        notify(ONGOING_ID, buildProgress(running))
                    }
                    delay(800)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildProgress(active: List<DownloadTask>) =
        NotificationCompat.Builder(this, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .apply {
                val current = active.firstOrNull { it.status != Status.QUEUED } ?: active.firstOrNull()
                if (current == null) {
                    setContentTitle("Menyiapkan unduhan…")
                    setProgress(0, 0, true)
                } else {
                    val waiting = active.size - 1
                    setContentTitle(current.title)
                    val stateText = when (current.status) {
                        Status.PROCESSING -> "Memproses (menggabungkan/konversi)…"
                        Status.SAVING -> "Menyimpan ke folder Download…"
                        Status.QUEUED -> "Dalam antrean"
                        else -> "${(current.progress * 100).toInt()}% · ${current.quality.label}"
                    }
                    setContentText(if (waiting > 0) "$stateText · $waiting antre" else stateText)
                    val indeterminate = current.status != Status.DOWNLOADING || current.progress <= 0f
                    setProgress(100, (current.progress * 100).toInt(), indeterminate)
                }
            }
            .build()

    private fun postResult(t: DownloadTask) {
        val builder = NotificationCompat.Builder(this, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setAutoCancel(true)
        if (t.status == Status.DONE && t.resultUri != null) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(t.resultUri), t.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(
                this, t.id.hashCode(), view,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setContentTitle("Selesai diunduh")
                .setContentText(t.title)
                .setContentIntent(pi)
        } else {
            builder.setContentTitle("Gagal mengunduh")
                .setContentText(t.error ?: t.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText("${t.title}\n${t.error ?: ""}"))
                .setContentIntent(openAppIntent())
        }
        notify(t.id.hashCode(), builder.build())
    }

    private fun notify(id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(this).notify(id, n)
        } catch (_: SecurityException) {
            // Izin notifikasi ditolak: unduhan tetap berjalan.
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Progres unduhan", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, "Unduhan selesai", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        private const val CH_PROGRESS = "progress"
        private const val CH_RESULT = "result"
        private const val ONGOING_ID = 1001
    }
}
