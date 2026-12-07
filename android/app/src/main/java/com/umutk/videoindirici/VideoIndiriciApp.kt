package com.umutk.videoindirici

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.umutk.videoindirici.engine.DownloadRepository

class VideoIndiriciApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        DownloadRepository.loadHistoryIfNeeded(this)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return

            val progressChannel = NotificationChannel(
                CHANNEL_DOWNLOAD_PROGRESS,
                "Video İndirme İlerlemesi",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Aktif video ve ses indirme ilerleme bildirimleri"
                setShowBadge(false)
            }

            val completeChannel = NotificationChannel(
                CHANNEL_DOWNLOAD_COMPLETE,
                "Tamamlanan İndirmeler",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Galeriye kaydedilen videolar için bildirimler"
            }

            manager.createNotificationChannel(progressChannel)
            manager.createNotificationChannel(completeChannel)
        }
    }

    companion object {
        const val CHANNEL_DOWNLOAD_PROGRESS = "download_progress_channel"
        const val CHANNEL_DOWNLOAD_COMPLETE = "download_complete_channel"
    }
}
