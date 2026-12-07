package com.umutk.videoindirici.model

data class DownloadRecord(
    val id: String,
    val title: String,
    val platformName: String,
    val formatTitle: String,
    val isAudio: Boolean,
    val mediaUri: String,
    val mimeType: String,
    val displayPath: String,
    val fileSizeBytes: Long,
    val completedAtMillis: Long
)

sealed class DownloadState {
    data object Idle : DownloadState()

    data class Running(
        val processId: String,
        val title: String,
        val formatTitle: String,
        val progressPercent: Int,
        val etaSeconds: Long,
        val statusLine: String
    ) : DownloadState()

    data class Completed(
        val record: DownloadRecord
    ) : DownloadState()

    data class Failed(
        val title: String,
        val errorMessage: String
    ) : DownloadState()
}
