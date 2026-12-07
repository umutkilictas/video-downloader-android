package com.umutk.videoindirici.engine

import android.content.Context
import com.umutk.videoindirici.model.DownloadRecord
import com.umutk.videoindirici.model.DownloadState
import com.umutk.videoindirici.util.MediaStoreSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

object DownloadRepository {

    private const val PREFS_NAME = "video_indirici_history"
    private const val KEY_RECORDS = "records_json"
    private const val MAX_RECORDS = 30

    private val _state = MutableStateFlow<DownloadState>(DownloadState.Idle)
    val state: StateFlow<DownloadState> = _state.asStateFlow()

    private val _history = MutableStateFlow<List<DownloadRecord>>(emptyList())
    val history: StateFlow<List<DownloadRecord>> = _history.asStateFlow()

    @Volatile
    private var historyLoaded = false

    fun loadHistoryIfNeeded(context: Context) {
        if (historyLoaded) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_RECORDS, null)
        if (!raw.isNullOrBlank()) {
            val parsed = parseRecords(raw)
            _history.value = parsed
        }
        historyLoaded = true
    }

    fun updateState(newState: DownloadState) {
        _state.value = newState
    }

    fun resetToIdle() {
        _state.value = DownloadState.Idle
    }

    fun addRecord(context: Context, record: DownloadRecord) {
        loadHistoryIfNeeded(context)
        val updated = (listOf(record) + _history.value).take(MAX_RECORDS)
        _history.value = updated
        saveRecords(context, updated)
    }

    fun removeRecord(context: Context, id: String) {
        loadHistoryIfNeeded(context)
        val updated = _history.value.filterNot { it.id == id }
        _history.value = updated
        saveRecords(context, updated)
    }

    suspend fun pruneMissingRecords(context: Context): Int = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        loadHistoryIfNeeded(appCtx)
        val current = _history.value
        if (current.isEmpty()) return@withContext 0

        val existing = current.filter { MediaStoreSaver.mediaUriExists(appCtx, it.mediaUri) }
        val removed = current.size - existing.size
        if (removed > 0) {
            _history.value = existing
            saveRecords(appCtx, existing)
        }
        removed
    }

    private fun saveRecords(context: Context, records: List<DownloadRecord>) {
        val array = JSONArray()
        for (rec in records) {
            val obj = JSONObject().apply {
                put("id", rec.id)
                put("title", rec.title)
                put("platformName", rec.platformName)
                put("formatTitle", rec.formatTitle)
                put("isAudio", rec.isAudio)
                put("mediaUri", rec.mediaUri)
                put("mimeType", rec.mimeType)
                put("displayPath", rec.displayPath)
                put("fileSizeBytes", rec.fileSizeBytes)
                put("completedAtMillis", rec.completedAtMillis)
            }
            array.put(obj)
        }
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECORDS, array.toString())
            .apply()
    }

    private fun parseRecords(raw: String): List<DownloadRecord> {
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<DownloadRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    DownloadRecord(
                        id = obj.optString("id"),
                        title = obj.optString("title"),
                        platformName = obj.optString("platformName"),
                        formatTitle = obj.optString("formatTitle"),
                        isAudio = obj.optBoolean("isAudio"),
                        mediaUri = obj.optString("mediaUri"),
                        mimeType = obj.optString("mimeType"),
                        displayPath = obj.optString("displayPath"),
                        fileSizeBytes = obj.optLong("fileSizeBytes"),
                        completedAtMillis = obj.optLong("completedAtMillis")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }
}
