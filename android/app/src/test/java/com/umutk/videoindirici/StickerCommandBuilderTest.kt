package com.umutk.videoindirici

import com.umutk.videoindirici.sticker.StickerCommandBuilder
import com.umutk.videoindirici.sticker.StickerCropMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StickerCommandBuilderTest {

    @Test
    fun clampsRangeWithinMax10SecondsAndMinHalfSecond() {
        assertEquals(0L to 6_000L, StickerCommandBuilder.clampRangeMs(0L, 6_000L, 30_000L))
        assertEquals(5_000L to 15_000L, StickerCommandBuilder.clampRangeMs(5_000L, 22_000L, 30_000L))
        assertEquals(0L to 2_200L, StickerCommandBuilder.clampRangeMs(0L, 10_000L, 2_200L))
        assertEquals(2_000L to 5_000L, StickerCommandBuilder.clampRangeMs(5_000L, 2_000L, 10_000L))
        assertEquals(1_000L to 1_500L, StickerCommandBuilder.clampRangeMs(1_000L, 1_100L, 10_000L))
        assertEquals(0L to 300L, StickerCommandBuilder.clampRangeMs(0L, 300L, 300L))
    }

    @Test
    fun formatsTimestampsAndSecondsArgsWithDotDecimal() {
        assertEquals("0:02.5", StickerCommandBuilder.formatTimestampMs(2_500L))
        assertEquals("1:05.0", StickerCommandBuilder.formatTimestampMs(65_000L))
        assertEquals("2.500", StickerCommandBuilder.formatSecondsArg(2_500L))
    }

    @Test
    fun soundClipMp4ArgsPreserveAudioAndScaleTo512Square() {
        val cropArgs = StickerCommandBuilder.buildSoundClipMp4Args(
            inputPath = "/tmp/in.mp4",
            outputPath = "/tmp/out.mp4",
            startMs = 1_500L,
            durationMs = 4_000L,
            cropMode = StickerCropMode.CROP
        )
        assertFalse(cropArgs.contains("-an"))
        assertTrue(cropArgs.contains("0:a:0?"))
        assertTrue(cropArgs.contains("aac"))
        assertTrue(cropArgs.contains("libx264"))
        assertTrue(cropArgs.contains("1.500"))
        assertTrue(cropArgs.contains("4.000"))
        val vfCrop = cropArgs[cropArgs.indexOf("-vf") + 1]
        assertTrue(vfCrop.contains("scale=512:512:force_original_aspect_ratio=increase,crop=512:512"))

        val fitArgs = StickerCommandBuilder.buildSoundClipMp4Args(
            inputPath = "/tmp/in.mp4",
            outputPath = "/tmp/out.mp4",
            startMs = 0L,
            durationMs = 3_000L,
            cropMode = StickerCropMode.FIT
        )
        val vfFit = fitArgs[fitArgs.indexOf("-vf") + 1]
        assertTrue(vfFit.contains("scale=512:512:force_original_aspect_ratio=decrease,pad=512:512"))
    }

    @Test
    fun animatedWebpArgsStripAudioAndUseLibwebpAnim() {
        val cropArgs = StickerCommandBuilder.buildAnimatedWebpArgs(
            inputPath = "/tmp/in.mp4",
            outputPath = "/tmp/out.webp",
            startMs = 0L,
            durationMs = 5_000L,
            cropMode = StickerCropMode.CROP,
            fps = 12,
            quality = 55
        )
        assertTrue(cropArgs.contains("-an"))
        assertTrue(cropArgs.contains("libwebp_anim"))
        assertTrue(cropArgs.contains("-loop"))
        assertTrue(cropArgs.contains("55"))

        val fitArgs = StickerCommandBuilder.buildAnimatedWebpArgs(
            inputPath = "/tmp/in.mp4",
            outputPath = "/tmp/out.webp",
            startMs = 0L,
            durationMs = 5_000L,
            cropMode = StickerCropMode.FIT,
            fps = 10,
            quality = 40
        )
        val vfFit = fitArgs[fitArgs.indexOf("-vf") + 1]
        assertTrue(vfFit.contains("format=rgba"))
        assertTrue(vfFit.contains("color=0x00000000"))
    }
}
