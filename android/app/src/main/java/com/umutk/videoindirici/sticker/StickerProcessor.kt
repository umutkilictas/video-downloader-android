package com.umutk.videoindirici.sticker

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.umutk.videoindirici.engine.EngineManager
import com.umutk.videoindirici.util.MediaStoreSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID

/**
 * Paketlenmiş FFmpeg (libffmpeg.so) motoru ile seçilen videodan:
 * 1) Orijinal sesi korunmuş 512x512 kare MP4 klibi (WhatsApp yerleşik sesli sticker aracı için)
 * 2) 512x512 <= 500 KB sessiz animasyonlu WebP sticker (doğrudan WhatsApp paketine aktarım için)
 * üretir.
 */
object StickerProcessor {

    private const val GALLERY_STICKER_FOLDER = "WhatsAppStickers"

    suspend fun probeVideo(context: Context, uri: Uri): VideoProbeInfo = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(appCtx, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            val hasAudioRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
            val hasAudio = hasAudioRaw.equals("yes", ignoreCase = true) || hasAudioRaw == "1"
            val displayName = resolveDisplayName(appCtx, uri)
            VideoProbeInfo(
                durationMs = durationMs,
                width = width,
                height = height,
                hasAudio = hasAudio,
                displayName = displayName
            )
        } finally {
            runCatching { retriever.release() }
        }
    }

    suspend fun createSoundStickerClip(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        cropMode: StickerCropMode,
        preferredTitle: String,
        hasAudio: Boolean,
        onStatus: (String) -> Unit
    ): StickerClipRecord = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val workDir = createWorkDir(appCtx)
        try {
            onStatus("Video kopyalanıyor...")
            val inputFile = copyUriToTempFile(appCtx, sourceUri, workDir)
            val outputFile = File(workDir, "sound_sticker.mp4")

            val durationMs = (endMs - startMs).coerceAtLeast(StickerCommandBuilder.MIN_CLIP_MS)
            val args = StickerCommandBuilder.buildSoundClipMp4Args(
                inputPath = inputFile.absolutePath,
                outputPath = outputFile.absolutePath,
                startMs = startMs,
                durationMs = durationMs,
                cropMode = cropMode
            )

            onStatus("512×512 sesli klip hazırlanıyor...")
            try {
                runBundledFfmpeg(appCtx, args)
            } catch (ffmpegErr: Exception) {
                Log.w("StickerProcessor", "Bundled FFmpeg failed, trying native MediaMuxer fallback", ffmpegErr)
                onStatus("Cihaz yerel medya motoruyla kırpılıyor...")
                if (outputFile.exists()) outputFile.delete()
                val muxerOk = runCatching {
                    trimMp4WithMediaMuxer(inputFile, outputFile, startMs, endMs)
                }.isSuccess
                if (!muxerOk || !outputFile.exists() || outputFile.length() == 0L) {
                    throw ffmpegErr
                }
            }

            if (!outputFile.exists() || outputFile.length() == 0L) {
                throw IOException("Sesli sticker klibi oluşturulamadı.")
            }

            onStatus("Galeriye kaydediliyor...")
            val cleanTitle = preferredTitle.ifBlank { "Sticker Klip" }
            val saved = MediaStoreSaver.saveToGallery(
                context = appCtx,
                sourceFile = outputFile,
                isAudio = false,
                preferredTitle = "${cleanTitle}_sticker",
                folderName = GALLERY_STICKER_FOLDER,
                deleteSourceAfterSave = true
            )

            val record = StickerClipRecord(
                id = UUID.randomUUID().toString().take(8),
                title = cleanTitle,
                mediaUri = saved.uri.toString(),
                mimeType = saved.mimeType,
                displayPath = saved.displayPath,
                durationMs = durationMs,
                fileSizeBytes = saved.sizeBytes,
                hasAudio = hasAudio,
                createdAtMillis = System.currentTimeMillis()
            )
            StickerRepository.addSoundClip(appCtx, record)
            record
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    suspend fun createAnimatedWebpSticker(
        context: Context,
        sourceUri: Uri,
        startMs: Long,
        endMs: Long,
        cropMode: StickerCropMode,
        preferredTitle: String,
        onStatus: (String) -> Unit
    ): AnimatedWebpSticker = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val workDir = createWorkDir(appCtx)
        try {
            onStatus("Video hazırlanıyor...")
            val inputFile = copyUriToTempFile(appCtx, sourceUri, workDir)
            val outputFile = File(workDir, "animated_sticker.webp")
            val durationMs = (endMs - startMs).coerceAtLeast(StickerCommandBuilder.MIN_CLIP_MS)

            var succeeded = false
            val steps = StickerCommandBuilder.WEBP_QUALITY_STEPS
            for ((index, pair) in steps.withIndex()) {
                val (fps, quality) = pair
                onStatus("Hareketli WebP kodlanıyor (${fps} FPS, kalite %$quality)...")
                if (outputFile.exists()) outputFile.delete()

                val args = StickerCommandBuilder.buildAnimatedWebpArgs(
                    inputPath = inputFile.absolutePath,
                    outputPath = outputFile.absolutePath,
                    startMs = startMs,
                    durationMs = durationMs,
                    cropMode = cropMode,
                    fps = fps,
                    quality = quality
                )
                runBundledFfmpeg(appCtx, args)

                if (outputFile.exists() && outputFile.length() in 1L..StickerCommandBuilder.MAX_WEBP_BYTES) {
                    succeeded = true
                    break
                }

                if (index < steps.lastIndex && outputFile.exists()) {
                    val kb = outputFile.length() / 1024L
                    onStatus("${kb} KB oldu, 500 KB altına sıkıştırılıyor...")
                }
            }

            if (!succeeded || !outputFile.exists() || outputFile.length() > 500L * 1024L) {
                throw IOException("500 KB WhatsApp sınırı aşıldı. Klibi 3-5 saniyeye kısaltıp tekrar deneyin.")
            }

            onStatus("Sticker paketine ekleniyor...")
            val cleanTitle = preferredTitle.ifBlank { "Video Sticker" }
            StickerRepository.addWebpSticker(appCtx, outputFile, cleanTitle, durationMs)
        } finally {
            runCatching { workDir.deleteRecursively() }
        }
    }

    private fun createWorkDir(context: Context): File {
        val dir = File(context.cacheDir, "sticker_work/job_${UUID.randomUUID().toString().take(8)}")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun copyUriToTempFile(context: Context, uri: Uri, workDir: File): File {
        val target = File(workDir, "input_source.mp4")
        context.contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: throw IOException("Seçilen video dosyası okunamadı.")

        if (target.length() == 0L) {
            throw IOException("Seçilen video dosyası boş görünüyor.")
        }
        return target
    }

    private suspend fun runBundledFfmpeg(context: Context, args: List<String>) {
        EngineManager.ensureInitialized(context)

        val appCtx = context.applicationContext
        val ffmpegBin = File(appCtx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!ffmpegBin.exists()) {
            throw IOException("Cihaz içi FFmpeg motoru bulunamadı.")
        }

        val packagesRoot = File(appCtx.noBackupFilesDir, "youtubedl-android/packages")
        val ffmpegLibDir = File(packagesRoot, "ffmpeg/usr/lib").absolutePath
        val pythonLibDir = File(packagesRoot, "python/usr/lib").absolutePath

        val command = ArrayList<String>(args.size + 1).apply {
            add(ffmpegBin.absolutePath)
            addAll(args)
        }

        val pb = ProcessBuilder(command).apply {
            redirectErrorStream(true)
            val env = environment()
            val existingLd = env["LD_LIBRARY_PATH"]?.takeIf { it.isNotBlank() }
            env["LD_LIBRARY_PATH"] = listOfNotNull(ffmpegLibDir, pythonLibDir, existingLd)
                .joinToString(":")
        }

        val process = pb.start()
        val outputTail = ArrayDeque<String>(25)
        process.inputStream.bufferedReader().useLines { lines ->
            lines.forEach { line ->
                if (outputTail.size >= 25) {
                    outputTail.removeFirst()
                }
                outputTail.addLast(line)
            }
        }
        val exitCode = process.waitFor()
        if (exitCode != 0) {
            val detail = outputTail.lastOrNull { it.isNotBlank() } ?: "FFmpeg çıkış kodu: $exitCode"
            throw IOException("Video işlenemedi: $detail")
        }
    }

    private fun trimMp4WithMediaMuxer(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long
    ) {
        val rotation = runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(inputFile.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrDefault(0)

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            extractor.setDataSource(inputFile.absolutePath)
            val muxerInstance = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = muxerInstance
            if (rotation != 0) {
                muxerInstance.setOrientationHint(rotation)
            }

            val trackIndexMap = HashMap<Int, Int>()
            var maxBufferSize = 1024 * 1024
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(i)
                    val dstIndex = muxerInstance.addTrack(format)
                    trackIndexMap[i] = dstIndex
                    if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        val trackBuf = format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
                        if (trackBuf > maxBufferSize) {
                            maxBufferSize = trackBuf
                        }
                    }
                }
            }

            if (trackIndexMap.isEmpty()) {
                throw IOException("Videoda geçerli medya akışı bulunamadı.")
            }

            muxerInstance.start()
            muxerStarted = true

            val startUs = startMs.coerceAtLeast(0L) * 1000L
            val endUs = endMs.coerceAtLeast(startMs + StickerCommandBuilder.MIN_CLIP_MS) * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            val buffer = ByteBuffer.allocateDirect(maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var basePtsUs = -1L
            var samplesWritten = 0

            while (true) {
                buffer.clear()
                bufferInfo.offset = 0
                bufferInfo.size = extractor.readSampleData(buffer, 0)
                if (bufferInfo.size < 0) {
                    bufferInfo.size = 0
                    break
                }
                val sampleTime = extractor.sampleTime
                if (sampleTime < 0L || sampleTime > endUs + 200_000L) {
                    break
                }
                val srcTrack = extractor.sampleTrackIndex
                val dstTrack = trackIndexMap[srcTrack]
                if (dstTrack != null) {
                    if (basePtsUs < 0L) {
                        basePtsUs = sampleTime
                    }
                    bufferInfo.presentationTimeUs = (sampleTime - basePtsUs).coerceAtLeast(0L)
                    bufferInfo.flags = extractor.sampleFlags
                    muxerInstance.writeSampleData(dstTrack, buffer, bufferInfo)
                    samplesWritten++
                }
                extractor.advance()
            }
            Log.d("StickerProcessor", "MediaMuxer wrote $samplesWritten samples to ${outputFile.name}")
            if (samplesWritten == 0) {
                throw IOException("MediaMuxer hiç örnek yazamadı.")
            }
        } finally {
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        val queried = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()

        val raw = queried ?: uri.lastPathSegment ?: "Video"
        return raw.substringBeforeLast('.').ifBlank { "Video" }
    }
}
