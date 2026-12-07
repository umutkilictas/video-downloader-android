package com.umutk.videoindirici.util

import java.net.URI

/**
 * Paylaşım metinlerinden ve panodan gelen ham içeriklerden ilk geçerli video bağlantısını ayıklar
 * ve alan adına göre platform adı üretir.
 */
object UrlExtractor {

    private val urlRegex = Regex("""https?://[^\s<>"'\[\]{}|\\^`]+""", RegexOption.IGNORE_CASE)
    private val trailingPunctuation = setOf('.', ',', ';', ':', '!', '?', ')', ']', '}')

    fun extractFirstUrl(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null
        val match = urlRegex.find(rawText.trim()) ?: return null
        var candidate = match.value
        while (candidate.isNotEmpty() && candidate.last() in trailingPunctuation) {
            // URL içindeki dengeli parantezleri koru (örn. Wikipedia vb. bağlantılar)
            if (candidate.last() == ')' && candidate.count { it == '(' } >= candidate.count { it == ')' }) {
                break
            }
            candidate = candidate.dropLast(1)
        }
        return candidate.takeIf { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
    }

    fun detectPlatformName(url: String): String {
        val host = runCatching { URI(url).host?.lowercase().orEmpty() }.getOrDefault("")
        return when {
            host.contains("instagram.com") || host.contains("instagr.am") -> "Instagram"
            host.contains("tiktok.com") -> "TikTok"
            host.contains("youtube.com") || host.contains("youtu.be") -> "YouTube"
            host.contains("twitter.com") || host == "x.com" || host.endsWith(".x.com") -> "X (Twitter)"
            host.contains("reddit.com") || host.contains("redd.it") -> "Reddit"
            host.contains("facebook.com") || host.contains("fb.watch") || host.contains("fb.com") -> "Facebook"
            host.contains("vimeo.com") -> "Vimeo"
            host.contains("twitch.tv") -> "Twitch"
            else -> "Web Video"
        }
    }
}
