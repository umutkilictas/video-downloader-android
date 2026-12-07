package com.umutk.videoindirici

import com.umutk.videoindirici.model.VideoMetadataParser
import com.umutk.videoindirici.util.MediaStoreSaver
import com.umutk.videoindirici.util.UrlExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlExtractorAndFormatTest {

    @Test
    fun extractsUrlFromInstagramShareText() {
        val raw = "Bu harika videoya göz at! https://www.instagram.com/reel/C8xYz123/?igsh=abc."
        val url = UrlExtractor.extractFirstUrl(raw)
        assertEquals("https://www.instagram.com/reel/C8xYz123/?igsh=abc", url)
        assertEquals("Instagram", UrlExtractor.detectPlatformName(url!!))
    }

    @Test
    fun extractsUrlFromTikTokAndXShareText() {
        val tiktok = UrlExtractor.extractFirstUrl("TikTok videosu: https://vm.tiktok.com/ZSY12345/!")
        assertEquals("https://vm.tiktok.com/ZSY12345/", tiktok)
        assertEquals("TikTok", UrlExtractor.detectPlatformName(tiktok!!))

        val xPost = UrlExtractor.extractFirstUrl("https://x.com/user/status/1234567890")
        assertEquals("X (Twitter)", UrlExtractor.detectPlatformName(xPost!!))

        val yt = UrlExtractor.extractFirstUrl("https://youtube.com/shorts/EXAMPLE12345?feature=share")
        assertEquals("YouTube", UrlExtractor.detectPlatformName(yt!!))
    }

    @Test
    fun returnsNullWhenNoUrlPresent() {
        assertNull(UrlExtractor.extractFirstUrl("Sadece düz metin, link yok"))
        assertNull(UrlExtractor.extractFirstUrl(""))
        assertNull(UrlExtractor.extractFirstUrl(null))
    }

    @Test
    fun parsesVertical1080pReelsMetadataWithoutDowngradingTo540p() {
        val sampleJson = """
            WARNING: non-json noise line
            {"id":"abc","title":"Dikey Reels Test","uploader":"Test Hesap","duration":32.4,"webpage_url":"https://www.instagram.com/reel/abc/","formats":[{"format_id":"140","vcodec":"none","acodec":"mp4a.40.2","filesize":500000},{"format_id":"360v","vcodec":"avc1","acodec":"none","width":360,"height":640,"filesize":1200000},{"format_id":"720v","vcodec":"avc1","acodec":"none","width":720,"height":1280,"filesize":3500000},{"format_id":"1080v","vcodec":"avc1","acodec":"none","width":1080,"height":1920,"filesize":7500000}]}
        """.trimIndent()

        val meta = VideoMetadataParser.parse(sampleJson, "https://www.instagram.com/reel/abc/")
        assertEquals("Dikey Reels Test", meta.title)
        assertEquals("Instagram", meta.platformName)
        assertEquals(1080, meta.maxResolution)

        val ids = meta.formatOptions.map { it.id }
        assertTrue(ids.contains("best"))
        assertTrue(ids.contains("1080p"))
        assertTrue(ids.contains("720p"))
        assertTrue(ids.contains("mp3"))
        assertTrue(ids.contains("m4a"))

        val opt1080 = meta.formatOptions.first { it.id == "1080p" }
        assertEquals(8_000_000L, opt1080.estimatedSizeBytes)
    }

    @Test
    fun hidesResolutionsHigherThanSourceWhenKnown() {
        val sampleJson = """
            {"title":"720p Video","formats":[{"vcodec":"avc1","acodec":"mp4a.40.2","width":1280,"height":720,"filesize":4000000}]}
        """.trimIndent()

        val meta = VideoMetadataParser.parse(sampleJson, "https://example.com/v.mp4")
        val ids = meta.formatOptions.map { it.id }
        assertEquals(720, meta.maxResolution)
        assertFalse(ids.contains("1080p"))
        assertTrue(ids.contains("720p"))
        assertTrue(ids.contains("480p"))
        assertNotNull(meta.formatOptions.firstOrNull { it.id == "mp3" })
    }

    @Test
    fun sanitizesDangerousFileNames() {
        val cleaned = MediaStoreSaver.sanitizeFileName("Video:/\\*?\"<>|Test   123")
        assertEquals("Video Test 123", cleaned)
    }
}
