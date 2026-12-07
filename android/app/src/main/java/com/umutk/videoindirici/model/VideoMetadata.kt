package com.umutk.videoindirici.model

import com.umutk.videoindirici.util.UrlExtractor
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class VideoMetadata(
    val url: String,
    val title: String,
    val uploader: String?,
    val durationSeconds: Long?,
    val thumbnailUrl: String?,
    val platformName: String,
    val maxResolution: Int?,
    val formatOptions: List<FormatOption>
)

object VideoMetadataParser {

    fun defaultFormatOptions(): List<FormatOption> {
        return FormatPreset.entries.map { preset ->
            FormatOption(
                preset = preset,
                subtitle = preset.badge,
                estimatedSizeBytes = null
            )
        }
    }

    fun parse(rawOutput: String, fallbackUrl: String): VideoMetadata {
        val jsonLine = rawOutput
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { it.startsWith("{") && it.endsWith("}") }
            ?: throw IllegalArgumentException("Video meta verisi ayrıştırılamadı.")

        val root = JSONObject(jsonLine)
        val title = root.optString("title").takeIf { it.isNotBlank() } ?: "İndirilen Video"
        val uploader = root.optString("uploader").takeIf { it.isNotBlank() }
            ?: root.optString("channel").takeIf { it.isNotBlank() }
        val duration = root.optDouble("duration", -1.0).let { if (it > 0) it.toLong() else null }
        val thumbnailUrl = root.optString("thumbnail").takeIf { it.isNotBlank() }
        val webUrl = root.optString("webpage_url").takeIf { it.isNotBlank() } ?: fallbackUrl
        val platformName = UrlExtractor.detectPlatformName(webUrl)

        val formatsArray = root.optJSONArray("formats") ?: JSONArray()
        val parsedOptions = buildFormatOptions(formatsArray)
        val maxRes = parsedOptions.maxResolution

        return VideoMetadata(
            url = webUrl,
            title = title,
            uploader = uploader,
            durationSeconds = duration,
            thumbnailUrl = thumbnailUrl,
            platformName = platformName,
            maxResolution = maxRes,
            formatOptions = parsedOptions.options
        )
    }

    private data class ParsedFormatResult(
        val maxResolution: Int?,
        val options: List<FormatOption>
    )

    private fun buildFormatOptions(formats: JSONArray): ParsedFormatResult {
        var maxShortSide = 0
        val resSizeMap = mutableMapOf<Int, Long>()
        var bestAudioSize = 0L
        var bestCombinedOrVideoSize = 0L

        for (i in 0 until formats.length()) {
            val item = formats.optJSONObject(i) ?: continue
            val vcodec = item.optString("vcodec", "none")
            val acodec = item.optString("acodec", "none")
            val width = item.optInt("width", 0)
            val height = item.optInt("height", 0)
            val size = item.optLong("filesize", 0L).takeIf { it > 0 }
                ?: item.optLong("filesize_approx", 0L).takeIf { it > 0 }
                ?: 0L

            val hasVideo = vcodec != "none" && (width > 0 || height > 0)
            val hasAudio = acodec != "none"

            if (hasVideo) {
                // Dikey videolarda (örn. 1080x1920 Reels/Shorts) kısa kenar kalite sınıfını belirler
                val shortSide = if (width > 0 && height > 0) minOf(width, height) else maxOf(width, height)
                if (shortSide > maxShortSide) {
                    maxShortSide = shortSide
                }
                if (size > 0) {
                    if (size > bestCombinedOrVideoSize) {
                        bestCombinedOrVideoSize = size
                    }
                    val bucket = normalizeResolutionBucket(shortSide)
                    if (bucket != null) {
                        val existing = resSizeMap[bucket] ?: 0L
                        if (size > existing) {
                            resSizeMap[bucket] = size
                        }
                    }
                }
            } else if (hasAudio && size > bestAudioSize) {
                bestAudioSize = size
            }
        }

        val options = mutableListOf<FormatOption>()
        for (preset in FormatPreset.entries) {
            if (preset.isAudio) {
                val est = bestAudioSize.takeIf { it > 0 }
                options.add(
                    FormatOption(
                        preset = preset,
                        subtitle = formatSubtitle(preset.badge, est),
                        estimatedSizeBytes = est
                    )
                )
                continue
            }

            val targetRes = preset.targetRes
            if (targetRes == null) {
                val totalEst = estimateMergedSize(bestCombinedOrVideoSize, bestAudioSize)
                val maxLabel = if (maxShortSide > 0) "${maxShortSide}p • ${preset.badge}" else preset.badge
                options.add(
                    FormatOption(
                        preset = preset,
                        subtitle = formatSubtitle(maxLabel, totalEst),
                        estimatedSizeBytes = totalEst
                    )
                )
            } else {
                // Mevcut maksimum çözünürlük biliniyorsa daha yüksek presetleri gizle
                if (maxShortSide > 0 && targetRes > maxShortSide + 40) {
                    continue
                }
                val videoEst = resSizeMap[targetRes] ?: 0L
                val totalEst = estimateMergedSize(videoEst, bestAudioSize)
                options.add(
                    FormatOption(
                        preset = preset,
                        subtitle = formatSubtitle(preset.badge, totalEst),
                        estimatedSizeBytes = totalEst
                    )
                )
            }
        }

        return ParsedFormatResult(
            maxResolution = maxShortSide.takeIf { it > 0 },
            options = options
        )
    }

    private fun estimateMergedSize(videoSize: Long, audioSize: Long): Long? {
        if (videoSize <= 0) return null
        return videoSize + audioSize
    }

    private fun normalizeResolutionBucket(shortSide: Int): Int? {
        return when {
            shortSide >= 1000 -> 1080
            shortSide >= 680 -> 720
            shortSide >= 440 -> 480
            shortSide >= 320 -> 360
            else -> null
        }
    }

    private fun formatSubtitle(base: String, bytes: Long?): String {
        if (bytes == null || bytes <= 0) return base
        return "$base • ~${formatBytes(bytes)}"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale("tr", "TR"), "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale("tr", "TR"), "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale("tr", "TR"), "%.2f GB", gb)
    }

    fun formatDuration(seconds: Long?): String {
        if (seconds == null || seconds <= 0) return ""
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
