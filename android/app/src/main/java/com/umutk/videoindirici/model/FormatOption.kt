package com.umutk.videoindirici.model

import java.io.Serializable

enum class FormatPreset(
    val id: String,
    val title: String,
    val badge: String,
    val isAudio: Boolean,
    val targetRes: Int?,
    val audioExt: String?
) {
    BEST_MP4(
        id = "best",
        title = "En Yüksek Kalite (MP4)",
        badge = "Önerilen • Galeri Uyumlu",
        isAudio = false,
        targetRes = null,
        audioExt = null
    ),
    MP4_1080P(
        id = "1080p",
        title = "1080p Full HD (MP4)",
        badge = "Full HD • H.264",
        isAudio = false,
        targetRes = 1080,
        audioExt = null
    ),
    MP4_720P(
        id = "720p",
        title = "720p HD (MP4)",
        badge = "HD • Dengeli Boyut",
        isAudio = false,
        targetRes = 720,
        audioExt = null
    ),
    MP4_480P(
        id = "480p",
        title = "480p SD (MP4)",
        badge = "Orta Kalite",
        isAudio = false,
        targetRes = 480,
        audioExt = null
    ),
    MP4_360P(
        id = "360p",
        title = "360p Düşük Veri (MP4)",
        badge = "Hızlı & Küçük Dosya",
        isAudio = false,
        targetRes = 360,
        audioExt = null
    ),
    AUDIO_MP3(
        id = "mp3",
        title = "Sadece Ses (MP3)",
        badge = "Yüksek Kalite Ses",
        isAudio = true,
        targetRes = null,
        audioExt = "mp3"
    ),
    AUDIO_M4A(
        id = "m4a",
        title = "Sadece Ses (M4A)",
        badge = "Orijinal AAC Ses",
        isAudio = true,
        targetRes = null,
        audioExt = "m4a"
    );

    companion object {
        fun fromId(id: String?): FormatPreset {
            return entries.firstOrNull { it.id == id } ?: BEST_MP4
        }
    }
}

data class FormatOption(
    val preset: FormatPreset,
    val subtitle: String,
    val estimatedSizeBytes: Long?
) : Serializable {
    val id: String get() = preset.id
    val title: String get() = preset.title
    val isAudio: Boolean get() = preset.isAudio
    val targetRes: Int? get() = preset.targetRes
    val audioExt: String? get() = preset.audioExt
}
