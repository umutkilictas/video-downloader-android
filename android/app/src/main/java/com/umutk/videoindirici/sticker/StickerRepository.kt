package com.umutk.videoindirici.sticker

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.umutk.videoindirici.util.MediaStoreSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Üretilen sesli sticker MP4 kliplerini ve sessiz hareketli WebP WhatsApp paketini kalıcı olarak yönetir.
 */
object StickerRepository {

    const val PACK_ID = "videoindirici_animated_pack"
    const val PACK_NAME = "Video İndirici Stickerlarım"
    const val PACK_PUBLISHER = "Video İndirici"
    const val TRAY_ICON_FILE = "tray.png"
    const val MIN_WHATSAPP_PACK_SIZE = 3
    const val MAX_WHATSAPP_PACK_SIZE = 30

    private const val PREFS_NAME = "video_indirici_stickers"
    private const val KEY_SOUND_CLIPS = "sound_clips_json"
    private const val KEY_WEBP_PACK = "webp_pack_json"
    private const val KEY_PACK_VERSION = "webp_pack_version"
    private const val MAX_SOUND_CLIPS = 40

    private val lock = Any()

    private val _soundClips = MutableStateFlow<List<StickerClipRecord>>(emptyList())
    val soundClips: StateFlow<List<StickerClipRecord>> = _soundClips.asStateFlow()

    private val _webpPack = MutableStateFlow<List<AnimatedWebpSticker>>(emptyList())
    val webpPack: StateFlow<List<AnimatedWebpSticker>> = _webpPack.asStateFlow()

    @Volatile
    private var loaded = false

    fun loadIfNeeded(context: Context) {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val appCtx = context.applicationContext
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

            val clipsRaw = prefs.getString(KEY_SOUND_CLIPS, null)
            if (!clipsRaw.isNullOrBlank()) {
                _soundClips.value = parseSoundClips(clipsRaw)
            }

            val packDir = getPackDir(appCtx)
            val webpRaw = prefs.getString(KEY_WEBP_PACK, null)
            if (!webpRaw.isNullOrBlank()) {
                val valid = parseWebpStickers(webpRaw).filter { File(packDir, it.fileName).exists() }
                _webpPack.value = valid
            }

            ensureTrayIcon(appCtx)
            loaded = true
        }
    }

    fun getPackDir(context: Context): File {
        val dir = File(context.applicationContext.filesDir, "wa_sticker_pack/$PACK_ID")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun getStickerFile(context: Context, fileName: String): File {
        return File(getPackDir(context), fileName)
    }

    fun getPackVersion(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_PACK_VERSION, 1).toString()
    }

    fun ensureTrayIcon(context: Context): File {
        val trayFile = File(getPackDir(context), TRAY_ICON_FILE)
        if (trayFile.exists() && trayFile.length() > 0L) {
            return trayFile
        }

        val size = 96
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111318")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(4f, 4f, size - 4f, size - 4f), 24f, 24f, bgPaint)

        val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#22C55E")
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(24f, 70f, 72f, 77f), 3.5f, 3.5f, accentPaint)

        val playPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        val triangle = Path().apply {
            moveTo(37f, 24f)
            lineTo(68f, 44f)
            lineTo(37f, 64f)
            close()
        }
        canvas.drawPath(triangle, playPaint)

        trayFile.outputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
        return trayFile
    }

    fun addSoundClip(context: Context, record: StickerClipRecord) {
        loadIfNeeded(context)
        synchronized(lock) {
            val updated = (listOf(record) + _soundClips.value).take(MAX_SOUND_CLIPS)
            _soundClips.value = updated
            saveSoundClips(context.applicationContext, updated)
        }
    }

    fun removeSoundClip(context: Context, id: String) {
        loadIfNeeded(context)
        synchronized(lock) {
            val updated = _soundClips.value.filterNot { it.id == id }
            _soundClips.value = updated
            saveSoundClips(context.applicationContext, updated)
        }
    }

    suspend fun pruneMissingSoundClips(context: Context): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        loadIfNeeded(appCtx)
        val snapshot = synchronized(lock) { _soundClips.value }
        if (snapshot.isEmpty()) return@withContext 0

        val missingIds = snapshot
            .filterNot { MediaStoreSaver.mediaUriExists(appCtx, it.mediaUri) }
            .mapTo(HashSet()) { it.id }

        if (missingIds.isEmpty()) return@withContext 0

        synchronized(lock) {
            val updated = _soundClips.value.filterNot { it.id in missingIds }
            val removed = _soundClips.value.size - updated.size
            if (removed > 0) {
                _soundClips.value = updated
                saveSoundClips(appCtx, updated)
            }
            removed
        }
    }

    fun addWebpSticker(
        context: Context,
        tempWebpFile: File,
        title: String,
        durationMs: Long
    ): AnimatedWebpSticker {
        loadIfNeeded(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val current = _webpPack.value
            if (current.size >= MAX_WHATSAPP_PACK_SIZE) {
                throw IllegalStateException("WhatsApp bir pakette en fazla $MAX_WHATSAPP_PACK_SIZE stickera izin verir. Önce birini silin.")
            }
            ensureTrayIcon(appCtx)

            val id = UUID.randomUUID().toString().take(8)
            val fileName = "stk_$id.webp"
            val destFile = File(getPackDir(appCtx), fileName)
            tempWebpFile.inputStream().use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }

            val entry = AnimatedWebpSticker(
                id = id,
                fileName = fileName,
                title = title,
                durationMs = durationMs,
                fileSizeBytes = destFile.length(),
                createdAtMillis = System.currentTimeMillis()
            )
            val updated = listOf(entry) + current
            _webpPack.value = updated
            saveWebpPackAndBumpVersion(appCtx, updated)
            return entry
        }
    }

    fun removeWebpSticker(context: Context, id: String) {
        loadIfNeeded(context)
        val appCtx = context.applicationContext
        synchronized(lock) {
            val target = _webpPack.value.firstOrNull { it.id == id }
            if (target != null) {
                runCatching { File(getPackDir(appCtx), target.fileName).delete() }
            }
            val updated = _webpPack.value.filterNot { it.id == id }
            _webpPack.value = updated
            saveWebpPackAndBumpVersion(appCtx, updated)
        }
    }

    private fun saveSoundClips(context: Context, list: List<StickerClipRecord>) {
        val array = JSONArray()
        for (item in list) {
            array.put(JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("mediaUri", item.mediaUri)
                put("mimeType", item.mimeType)
                put("displayPath", item.displayPath)
                put("durationMs", item.durationMs)
                put("fileSizeBytes", item.fileSizeBytes)
                put("hasAudio", item.hasAudio)
                put("createdAtMillis", item.createdAtMillis)
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SOUND_CLIPS, array.toString())
            .apply()
    }

    private fun saveWebpPackAndBumpVersion(context: Context, list: List<AnimatedWebpSticker>) {
        val array = JSONArray()
        for (item in list) {
            array.put(JSONObject().apply {
                put("id", item.id)
                put("fileName", item.fileName)
                put("title", item.title)
                put("durationMs", item.durationMs)
                put("fileSizeBytes", item.fileSizeBytes)
                put("createdAtMillis", item.createdAtMillis)
            })
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val nextVersion = prefs.getInt(KEY_PACK_VERSION, 1) + 1
        prefs.edit()
            .putString(KEY_WEBP_PACK, array.toString())
            .putInt(KEY_PACK_VERSION, nextVersion)
            .apply()
    }

    private fun parseSoundClips(raw: String): List<StickerClipRecord> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        StickerClipRecord(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            mediaUri = obj.optString("mediaUri"),
                            mimeType = obj.optString("mimeType"),
                            displayPath = obj.optString("displayPath"),
                            durationMs = obj.optLong("durationMs"),
                            fileSizeBytes = obj.optLong("fileSizeBytes"),
                            hasAudio = obj.optBoolean("hasAudio", true),
                            createdAtMillis = obj.optLong("createdAtMillis")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseWebpStickers(raw: String): List<AnimatedWebpSticker> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        AnimatedWebpSticker(
                            id = obj.optString("id"),
                            fileName = obj.optString("fileName"),
                            title = obj.optString("title"),
                            durationMs = obj.optLong("durationMs"),
                            fileSizeBytes = obj.optLong("fileSizeBytes"),
                            createdAtMillis = obj.optLong("createdAtMillis")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
