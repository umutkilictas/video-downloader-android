package com.umutk.videoindirici.sticker

import java.util.Locale

enum class StickerCropMode {
    CROP,
    FIT
}

enum class StickerOutputMode {
    SOUND_CLIP_MP4,
    ANIMATED_WEBP_PACK
}

data class VideoProbeInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val displayName: String
)

data class StickerClipRecord(
    val id: String,
    val title: String,
    val mediaUri: String,
    val mimeType: String,
    val displayPath: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val hasAudio: Boolean,
    val createdAtMillis: Long
)

data class AnimatedWebpSticker(
    val id: String,
    val fileName: String,
    val title: String,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val createdAtMillis: Long
)

/**
 * WhatsApp sticker klipleri (sesli MP4 veya sessiz hareketli WebP) için
 * zaman kırpma ve FFmpeg komut parametrelerini üretir.
 */
object StickerCommandBuilder {

    const val MIN_CLIP_MS = 500L
    const val MAX_CLIP_MS = 10_000L
    const val DEFAULT_CLIP_MS = 6_000L
    const val MAX_WEBP_BYTES = 490L * 1024L

    val WEBP_QUALITY_STEPS: List<Pair<Int, Int>> = listOf(
        15 to 72,
        12 to 55,
        10 to 40,
        8 to 28,
        6 to 18
    )

    fun clampRangeMs(startMs: Long, endMs: Long, totalDurationMs: Long): Pair<Long, Long> {
        if (totalDurationMs <= 0L) return 0L to 0L
        if (totalDurationMs < MIN_CLIP_MS) {
            return 0L to totalDurationMs
        }

        val rawStart = startMs.coerceIn(0L, totalDurationMs)
        val rawEnd = endMs.coerceIn(0L, totalDurationMs)
        var s = minOf(rawStart, rawEnd)
        var e = maxOf(rawStart, rawEnd)

        if (e - s > MAX_CLIP_MS) {
            e = (s + MAX_CLIP_MS).coerceAtMost(totalDurationMs)
        }
        if (e - s < MIN_CLIP_MS) {
            if (s + MIN_CLIP_MS <= totalDurationMs) {
                e = s + MIN_CLIP_MS
            } else {
                e = totalDurationMs
                s = (e - MIN_CLIP_MS).coerceAtLeast(0L)
            }
        }
        return s to e
    }

    fun formatTimestampMs(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val tenths = (safeMs % 1000L) / 100L
        return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, tenths)
    }

    fun formatSecondsArg(ms: Long): String {
        val safeMs = ms.coerceAtLeast(0L)
        return String.format(Locale.US, "%.3f", safeMs / 1000.0)
    }

    fun buildSoundClipMp4Args(
        inputPath: String,
        outputPath: String,
        startMs: Long,
        durationMs: Long,
        cropMode: StickerCropMode
    ): List<String> {
        val vf = when (cropMode) {
            StickerCropMode.CROP ->
                "scale=512:512:force_original_aspect_ratio=increase,crop=512:512,fps=30"
            StickerCropMode.FIT ->
                "scale=512:512:force_original_aspect_ratio=decrease,pad=512:512:(ow-iw)/2:(oh-ih)/2:color=black,fps=30"
        }

        return listOf(
            "-y",
            "-ss", formatSecondsArg(startMs),
            "-i", inputPath,
            "-t", formatSecondsArg(durationMs),
            "-map", "0:v:0",
            "-map", "0:a:0?",
            "-vf", vf,
            "-c:v", "libx264",
            "-preset", "veryfast",
            "-crf", "23",
            "-pix_fmt", "yuv420p",
            "-c:a", "aac",
            "-b:a", "128k",
            "-ar", "48000",
            "-ac", "2",
            "-movflags", "+faststart",
            outputPath
        )
    }

    fun buildAnimatedWebpArgs(
        inputPath: String,
        outputPath: String,
        startMs: Long,
        durationMs: Long,
        cropMode: StickerCropMode,
        fps: Int,
        quality: Int
    ): List<String> {
        val vf = when (cropMode) {
            StickerCropMode.CROP ->
                "scale=512:512:force_original_aspect_ratio=increase,crop=512:512,fps=$fps"
            StickerCropMode.FIT ->
                "format=rgba,scale=512:512:force_original_aspect_ratio=decrease,pad=512:512:(ow-iw)/2:(oh-ih)/2:color=0x00000000,fps=$fps"
        }

        return listOf(
            "-y",
            "-ss", formatSecondsArg(startMs),
            "-i", inputPath,
            "-t", formatSecondsArg(durationMs),
            "-an",
            "-vf", vf,
            "-c:v", "libwebp_anim",
            "-lossless", "0",
            "-q:v", quality.toString(),
            "-compression_level", "4",
            "-preset", "default",
            "-loop", "0",
            "-vsync", "0",
            outputPath
        )
    }
}
