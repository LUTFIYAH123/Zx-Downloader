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
import com.zx.downloader.converter.CStatus
import com.zx.downloader.converter.ConvertManager
import com.zx.downloader.converter.ConvertTask
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Ringkasan satu pekerjaan (unduhan atau konversi) untuk notifikasi. */
private data class JobView(
    val id: String,
    val title: String,
    val active: Boolean,
    val queued: Boolean,
    val line: String,
    val progress: Float, // negatif = tidak diketahui
    val done: Boolean,
    val failed: Boolean,
    val error: String?,
    val uri: String?,
    val mime: String?,
    val isConvert: Boolean,
)

private fun DownloadTask.view() = JobView(
    id = id, title = title, active = isActive, queued = status == Status.QUEUED,
    line = when (status) {
        Status.PROCESSING -> "Memproses (menggabungkan/konversi)…"
        Status.SAVING -> "Menyimpan ke folder Download…"
        Status.QUEUED -> "Dalam antrean"
        else -> "${(progress * 100).toInt()}% · ${quality.label}"
    },
    progress = if (status == Status.DOWNLOADING && progress > 0f) progress else -1f,
    done = status == Status.DONE, failed = status == Status.FAILED, error = error,
    uri = resultUri, mime = mime, isConvert = false,
)

private fun ConvertTask.view() = JobView(
    id = id, title = title, active = isActive, queued = status == CStatus.QUEUED,
    line = when (status) {
        CStatus.QUEUED -> "Dalam antrean"
        CStatus.SAVING -> "Menyimpan ke folder Download…"
        else -> "Konversi ke ${target.label}" + if (progress >= 0f) " · ${(progress * 100).toInt()}%" else "…"
    },
    progress = if (status == CStatus.CONVERTING) progress else -1f,
    done = status == CStatus.DONE, failed = status == CStatus.FAILED, error = error,
    uri = outputs.firstOrNull()?.uri, mime = outputs.firstOrNull()?.mime, isConvert = true,
)

/** Menjaga unduhan & konversi tetap berjalan saat aplikasi ditutup, dengan notifikasi progres. */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null
    private val notified = mutableSetOf<String>()
    @Volatile private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    private fun currentViews(): List<JobView> =
        DownloadManager.tasks.value.map { it.view() } + ConvertManager.tasks.value.map { it.view() }

    override fun onCreate() {
        super.onCreate()
        createChannels()
        // Pekerjaan yang sudah selesai sebelum service dibuat tidak dinotifikasi ulang.
        currentViews().filter { !it.active }.forEach { notified += it.id }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        ServiceCompat.startForeground(
            this,
            ONGOING_ID,
            buildProgress(currentViews().filter { it.active }),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (collector == null) {
            collector = scope.launch {
                combine(DownloadManager.tasks, ConvertManager.tasks) { d, c ->
                    d.map { it.view() } + c.map { it.view() }
                }.collect { list ->
                    list.filter { !it.active && it.id !in notified }.forEach { v ->
                        notified += v.id
                        if (v.done || v.failed) postResult(v)
                    }
                    val running = list.filter { it.active }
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

    private fun buildProgress(active: List<JobView>) =
        NotificationCompat.Builder(this, CH_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .apply {
                val current = active.firstOrNull { !it.queued } ?: active.firstOrNull()
                if (current == null) {
                    setContentTitle("Menyiapkan…")
                    setProgress(0, 0, true)
                } else {
                    val waiting = active.size - 1
                    setContentTitle(current.title)
                    setContentText(if (waiting > 0) "${current.line} · $waiting antre" else current.line)
                    val p = current.progress
                    setProgress(100, if (p > 0f) (p * 100).toInt() else 0, p <= 0f)
                }
            }
            .build()

    private fun postResult(v: JobView) {
        val builder = NotificationCompat.Builder(this, CH_RESULT)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setAutoCancel(true)
        if (v.done && v.uri != null) {
            val view = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(v.uri), v.mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            val pi = PendingIntent.getActivity(
                this, v.id.hashCode(), view,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.setContentTitle(if (v.isConvert) "Konversi selesai" else "Selesai diunduh")
                .setContentText(v.title)
                .setContentIntent(pi)
        } else {
            builder.setContentTitle(if (v.isConvert) "Konversi gagal" else "Gagal mengunduh")
                .setContentText(v.error ?: v.title)
                .setStyle(NotificationCompat.BigTextStyle().bigText("${v.title}\n${v.error ?: ""}"))
                .setContentIntent(openAppIntent())
        }
        notify(v.id.hashCode(), builder.build())
    }

    private fun notify(id: Int, n: android.app.Notification) {
        try {
            NotificationManagerCompat.from(this).notify(id, n)
        } catch (_: SecurityException) {
            // Izin notifikasi ditolak: pekerjaan tetap berjalan.
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_PROGRESS, "Progres unduhan & konversi", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_RESULT, "Selesai", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        private const val CH_PROGRESS = "progress"
        private const val CH_RESULT = "result"
        private const val ONGOING_ID = 1001
    }
}
