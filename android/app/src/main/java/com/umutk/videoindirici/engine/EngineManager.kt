package com.umutk.videoindirici.engine

import android.content.Context
import android.util.Log
import com.umutk.videoindirici.model.FormatOption
import com.umutk.videoindirici.model.VideoMetadata
import com.umutk.videoindirici.model.VideoMetadataParser
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cihaz içi yt-dlp + FFmpeg motorunu başlatır, günceller, video bilgisi çeker ve indirir.
 */
object EngineManager {

    private const val TAG = "EngineManager"
    private const val PREFS_NAME = "video_indirici_engine"
    private const val KEY_LAST_UPDATE_MS = "last_ytdlp_update_ms"

    private val initMutex = Mutex()
    @Volatile
    private var initialized = false

    suspend fun ensureInitialized(context: Context) {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return@withLock
            withContext(Dispatchers.IO) {
                val appCtx = context.applicationContext
                YoutubeDL.getInstance().init(appCtx)
                FFmpeg.getInstance().init(appCtx)
                initialized = true
            }
        }
    }

    suspend fun updateEngine(context: Context): String = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val appCtx = context.applicationContext
        val status = YoutubeDL.getInstance().updateYoutubeDL(appCtx, YoutubeDL.UpdateChannel.STABLE)
        appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_UPDATE_MS, System.currentTimeMillis())
            .apply()
        when (status) {
            YoutubeDL.UpdateStatus.DONE -> "İndirme motoru en güncel sürüme yükseltildi."
            YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "İndirme motoru zaten güncel."
            else -> "Güncelleme tamamlandı."
        }
    }

    fun getLastUpdateMillis(context: Context): Long {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_LAST_UPDATE_MS, 0L)
    }

    suspend fun fetchMetadata(
        context: Context,
        url: String,
        processId: String
    ): VideoMetadata = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        try {
            executeMetadataRequest(url, processId)
        } catch (firstError: YoutubeDLException) {
            val lastUpdated = getLastUpdateMillis(context)
            // İlk hatada motor daha önce güncellenmediyse otomatik güncelleyip bir kez daha dene
            if (lastUpdated == 0L) {
                Log.w(TAG, "Metadata failed, attempting auto yt-dlp update before retry", firstError)
                runCatching { updateEngine(context) }
                executeMetadataRequest(url, "${processId}_retry")
            } else {
                throw firstError
            }
        }
    }

    private fun executeMetadataRequest(url: String, processId: String): VideoMetadata {
        val request = YoutubeDLRequest(url).apply {
            addOption("--dump-single-json")
            addOption("--no-playlist")
            addOption("--no-warnings")
            addOption("--socket-timeout", "20")
        }
        val response = YoutubeDL.getInstance().execute(request, processId, null)
        return VideoMetadataParser.parse(response.out, url)
    }

    suspend fun downloadMedia(
        context: Context,
        url: String,
        formatOption: FormatOption,
        outputDir: File,
        processId: String,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit
    ): File = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        if (!outputDir.exists()) {
            outputDir.mkdirs()
        }

        val request = YoutubeDLRequest(url).apply {
            addOption("--no-playlist")
            addOption("--no-mtime")
            addOption("--socket-timeout", "25")
            addOption("--retries", "3")
            addOption("-o", "${outputDir.absolutePath}/%(title).100B.%(ext)s")

            if (formatOption.isAudio) {
                val audioExt = formatOption.audioExt ?: "mp3"
                addOption("-x")
                addOption("--audio-format", audioExt)
                addOption("--audio-quality", "0")
            } else {
                val targetRes = formatOption.targetRes
                val sortSpec = if (targetRes != null) {
                    "res:$targetRes,vcodec:h264,acodec:m4a,ext:mp4:m4a"
                } else {
                    "vcodec:h264,res,acodec:m4a,ext:mp4:m4a"
                }
                addOption("-S", sortSpec)
                addOption("--merge-output-format", "mp4")
                addOption("--remux-video", "mp4")
            }
        }

        YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
            onProgress(progress, etaInSeconds, line)
        }

        val candidates = outputDir.listFiles()
            ?.filter { file ->
                file.isFile &&
                    !file.name.endsWith(".part") &&
                    !file.name.endsWith(".ytdl") &&
                    !file.name.endsWith(".temp")
            }
            .orEmpty()

        candidates.maxByOrNull { it.length() }
            ?: throw IllegalStateException("İndirilen medya dosyası bulunamadı.")
    }

    fun cancelProcess(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }
}
