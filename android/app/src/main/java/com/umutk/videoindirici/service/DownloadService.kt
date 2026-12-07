package com.umutk.videoindirici.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.umutk.videoindirici.R
import com.umutk.videoindirici.VideoIndiriciApp
import com.umutk.videoindirici.engine.DownloadRepository
import com.umutk.videoindirici.engine.EngineManager
import com.umutk.videoindirici.model.DownloadRecord
import com.umutk.videoindirici.model.DownloadState
import com.umutk.videoindirici.model.FormatOption
import com.umutk.videoindirici.model.FormatPreset
import com.umutk.videoindirici.ui.MainActivity
import com.umutk.videoindirici.util.MediaStoreSaver
import com.umutk.videoindirici.util.UrlExtractor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Arka planda ve ön plan servisi olarak videoyu indirir, progress bildirimini günceller
 * ve tamamlandığında MediaStoreSaver aracılığıyla doğrudan Galeriye kaydeder.
 */
class DownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var currentJob: Job? = null
    private var activeProcessId: String? = null
    private lateinit var notificationManager: NotificationManager

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_DOWNLOAD -> {
                val targetId = intent.getStringExtra(EXTRA_PROCESS_ID) ?: activeProcessId
                if (targetId != null) {
                    EngineManager.cancelProcess(targetId)
                }
                currentJob?.cancel()
                DownloadRepository.resetToIdle()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_DOWNLOAD -> {
                val url = intent.getStringExtra(EXTRA_URL)
                val presetId = intent.getStringExtra(EXTRA_FORMAT_ID)
                val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                    ?: "Video"
                val platformName = intent.getStringExtra(EXTRA_PLATFORM_NAME)
                    ?: url?.let { UrlExtractor.detectPlatformName(it) }
                    ?: "Web Video"

                if (url.isNullOrBlank()) {
                    stopSelf()
                    return START_NOT_STICKY
                }

                val preset = FormatPreset.fromId(presetId)
                val option = FormatOption(
                    preset = preset,
                    subtitle = preset.badge,
                    estimatedSizeBytes = null
                )
                startDownloadJob(url, title, platformName, option)
            }
        }
        return START_NOT_STICKY
    }

    private fun startDownloadJob(
        url: String,
        title: String,
        platformName: String,
        option: FormatOption
    ) {
        activeProcessId?.let { EngineManager.cancelProcess(it) }
        currentJob?.cancel()

        val processId = "dl_${UUID.randomUUID().toString().take(8)}"
        activeProcessId = processId

        startForegroundCompat(buildProgressNotification(title, option.title, 0, -1L, processId, "Hazırlanıyor..."))

        DownloadRepository.updateState(
            DownloadState.Running(
                processId = processId,
                title = title,
                formatTitle = option.title,
                progressPercent = 0,
                etaSeconds = -1L,
                statusLine = "İndirme motoru başlatılıyor..."
            )
        )

        currentJob = serviceScope.launch {
            val workDir = File(cacheDir, "dl_$processId")
            var lastNotifyTime = 0L
            try {
                val downloadedFile = EngineManager.downloadMedia(
                    context = applicationContext,
                    url = url,
                    formatOption = option,
                    outputDir = workDir,
                    processId = processId
                ) { progress, etaSeconds, line ->
                    val pct = progress.coerceIn(0f, 100f).toInt()
                    val statusText = when {
                        line.contains("[Merger]", ignoreCase = true) ||
                            line.contains("[ffmpeg]", ignoreCase = true) ||
                            line.contains("[ExtractAudio]", ignoreCase = true) ->
                            "Video ve ses birleştiriliyor..."
                        pct > 0 -> "%$pct indirildi" + if (etaSeconds > 0) " • ~${etaSeconds}sn" else ""
                        else -> "İndiriliyor..."
                    }

                    DownloadRepository.updateState(
                        DownloadState.Running(
                            processId = processId,
                            title = title,
                            formatTitle = option.title,
                            progressPercent = pct,
                            etaSeconds = etaSeconds,
                            statusLine = statusText
                        )
                    )

                    val now = System.currentTimeMillis()
                    if (now - lastNotifyTime >= 450L || pct == 100) {
                        lastNotifyTime = now
                        notificationManager.notify(
                            NOTIFY_PROGRESS_ID,
                            buildProgressNotification(title, option.title, pct, etaSeconds, processId, statusText)
                        )
                    }
                }

                DownloadRepository.updateState(
                    DownloadState.Running(
                        processId = processId,
                        title = title,
                        formatTitle = option.title,
                        progressPercent = 99,
                        etaSeconds = 0L,
                        statusLine = if (option.isAudio) "Müzik klasörüne kaydediliyor..." else "Galeriye kaydediliyor..."
                    )
                )

                val saved = MediaStoreSaver.saveToGallery(
                    context = applicationContext,
                    sourceFile = downloadedFile,
                    isAudio = option.isAudio,
                    preferredTitle = title
                )

                val record = DownloadRecord(
                    id = processId,
                    title = title,
                    platformName = platformName,
                    formatTitle = option.title,
                    isAudio = option.isAudio,
                    mediaUri = saved.uri.toString(),
                    mimeType = saved.mimeType,
                    displayPath = saved.displayPath,
                    fileSizeBytes = saved.sizeBytes,
                    completedAtMillis = System.currentTimeMillis()
                )

                DownloadRepository.addRecord(applicationContext, record)
                DownloadRepository.updateState(DownloadState.Completed(record))
                showCompletedNotification(record)
            } catch (_: CancellationException) {
                runCatching { workDir.deleteRecursively() }
                DownloadRepository.resetToIdle()
            } catch (e: Exception) {
                Log.e(TAG, "Download failed", e)
                runCatching { workDir.deleteRecursively() }
                val friendlyError = buildFriendlyError(e.message)
                DownloadRepository.updateState(DownloadState.Failed(title, friendlyError))
                showErrorNotification(title, friendlyError)
            } finally {
                activeProcessId = null
                stopForegroundCompat()
                stopSelf()
            }
        }
    }

    private fun buildFriendlyError(raw: String?): String {
        if (raw.isNullOrBlank()) return "İndirme sırasında beklenmeyen bir hata oluştu."
        return when {
            raw.contains("Private video", ignoreCase = true) ||
                raw.contains("login", ignoreCase = true) ||
                raw.contains("cookies", ignoreCase = true) ->
                "Bu içerik gizli veya giriş gerektiriyor olabilir."
            raw.contains("HTTP Error 403", ignoreCase = true) ||
                raw.contains("HTTP Error 429", ignoreCase = true) ->
                "Platform geçici olarak erişimi sınırladı. Ana ekrandan 'Motoru Güncelle' deneyin."
            raw.contains("Unsupported URL", ignoreCase = true) ->
                "Bu bağlantı desteklenen bir video sayfası değil."
            else -> raw.lineSequence().lastOrNull { it.isNotBlank() }?.take(180)
                ?: "İndirme tamamlanamadı."
        }
    }

    private fun startForegroundCompat(notification: android.app.Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFY_PROGRESS_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFY_PROGRESS_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun buildProgressNotification(
        title: String,
        formatTitle: String,
        progress: Int,
        etaSeconds: Long,
        processId: String,
        statusText: String
    ): android.app.Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cancelIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
                putExtra(EXTRA_PROCESS_ID, processId)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, VideoIndiriciApp.CHANNEL_DOWNLOAD_PROGRESS)
            .setSmallIcon(R.drawable.ic_download_24)
            .setContentTitle(title)
            .setContentText("$formatTitle • $statusText")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, progress <= 0)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_close_24, "İptal", cancelIntent)
            .build()
    }

    private fun showCompletedNotification(record: DownloadRecord) {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(record.mediaUri), record.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pendingView = PendingIntent.getActivity(
            this,
            record.id.hashCode(),
            viewIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentDesc = if (record.isAudio) {
            "Müzik klasörüne kaydedildi (${record.formatTitle})"
        } else {
            "Galeriye kaydedildi (${record.formatTitle})"
        }

        val notification = NotificationCompat.Builder(this, VideoIndiriciApp.CHANNEL_DOWNLOAD_COMPLETE)
            .setSmallIcon(R.drawable.ic_check_circle_24)
            .setContentTitle(record.title)
            .setContentText(contentDesc)
            .setAutoCancel(true)
            .setContentIntent(pendingView)
            .build()

        notificationManager.notify(record.id.hashCode(), notification)
    }

    private fun showErrorNotification(title: String, message: String) {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, VideoIndiriciApp.CHANNEL_DOWNLOAD_COMPLETE)
            .setSmallIcon(R.drawable.ic_close_24)
            .setContentTitle("İndirilemedi: $title")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        notificationManager.notify(NOTIFY_ERROR_ID, notification)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "DownloadService"
        private const val NOTIFY_PROGRESS_ID = 1001
        private const val NOTIFY_ERROR_ID = 1002

        const val ACTION_START_DOWNLOAD = "com.umutk.videoindirici.action.START_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.umutk.videoindirici.action.CANCEL_DOWNLOAD"

        const val EXTRA_URL = "extra_url"
        const val EXTRA_FORMAT_ID = "extra_format_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_PLATFORM_NAME = "extra_platform_name"
        const val EXTRA_PROCESS_ID = "extra_process_id"

        fun createStartIntent(
            context: Context,
            url: String,
            formatId: String,
            title: String,
            platformName: String
        ): Intent {
            return Intent(context, DownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_FORMAT_ID, formatId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_PLATFORM_NAME, platformName)
            }
        }
    }
}
