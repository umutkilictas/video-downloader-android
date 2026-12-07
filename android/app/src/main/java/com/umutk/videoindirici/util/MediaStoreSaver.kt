package com.umutk.videoindirici.util

import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.net.URI

data class SavedMediaResult(
    val uri: Uri,
    val mimeType: String,
    val displayPath: String,
    val sizeBytes: Long
)

enum class MediaDeleteOutcome {
    DELETED,
    NOT_FOUND,
    REQUIRES_SYSTEM_CONFIRMATION,
    FAILED
}

data class MediaDeleteResult(
    val outcome: MediaDeleteOutcome,
    val intentSender: IntentSender? = null
)

/**
 * İndirilen video ve ses dosyalarını Android MediaStore üzerinden doğrudan
 * Galeri (DCIM/VideoIndirici) veya Müzik (Music/VideoIndirici) klasörüne kaydeder.
 */
object MediaStoreSaver {

    private const val FOLDER_NAME = "VideoIndirici"

    suspend fun saveToGallery(
        context: Context,
        sourceFile: File,
        isAudio: Boolean,
        preferredTitle: String?,
        folderName: String = FOLDER_NAME,
        deleteSourceAfterSave: Boolean = true
    ): SavedMediaResult = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            throw IOException("Kaydedilecek dosya boş veya bulunamadı.")
        }

        val appCtx = context.applicationContext
        val ext = sourceFile.extension.lowercase().ifBlank { if (isAudio) "mp3" else "mp4" }
        val mimeType = when (ext) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "webm" -> "video/webm"
            else -> "video/mp4"
        }

        val baseTitle = sanitizeFileName(preferredTitle?.takeIf { it.isNotBlank() } ?: sourceFile.nameWithoutExtension)
        val fileName = "${baseTitle}_${System.currentTimeMillis() % 10000}.$ext"
        val sizeBytes = sourceFile.length()

        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveViaMediaStoreApi29(appCtx, sourceFile, isAudio, fileName, mimeType, sizeBytes, folderName)
        } else {
            saveViaLegacyPublicStorage(appCtx, sourceFile, isAudio, fileName, mimeType, sizeBytes, folderName)
        }

        if (deleteSourceAfterSave) {
            // Geçici dosyayı ve üst geçici klasörü temizle
            runCatching {
                val parent = sourceFile.parentFile
                sourceFile.delete()
                if (parent != null && parent.name.startsWith("dl_")) {
                    parent.deleteRecursively()
                }
            }
        }

        result
    }

    private fun saveViaMediaStoreApi29(
        context: Context,
        sourceFile: File,
        isAudio: Boolean,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        folderName: String
    ): SavedMediaResult {
        val resolver = context.contentResolver
        val relativePath = if (isAudio) {
            "${Environment.DIRECTORY_MUSIC}/$folderName"
        } else {
            "${Environment.DIRECTORY_DCIM}/$folderName"
        }
        val collectionUri = if (isAudio) {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collectionUri, values)
            ?: throw IOException("Galeri kaydı oluşturulamadı.")

        try {
            resolver.openOutputStream(itemUri)?.use { output ->
                sourceFile.inputStream().use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } ?: throw IOException("Hedef akış açılamadı.")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)

            return SavedMediaResult(
                uri = itemUri,
                mimeType = mimeType,
                displayPath = "$relativePath/$fileName",
                sizeBytes = sizeBytes
            )
        } catch (e: Exception) {
            runCatching { resolver.delete(itemUri, null, null) }
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private fun saveViaLegacyPublicStorage(
        context: Context,
        sourceFile: File,
        isAudio: Boolean,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        folderName: String
    ): SavedMediaResult {
        val rootDir = Environment.getExternalStoragePublicDirectory(
            if (isAudio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DCIM
        )
        val targetDir = File(rootDir, folderName)
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Hedef klasör oluşturulamadı: ${targetDir.absolutePath}")
        }
        val destFile = File(targetDir, fileName)
        sourceFile.inputStream().use { input ->
            destFile.outputStream().use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }

        MediaScannerConnection.scanFile(
            context,
            arrayOf(destFile.absolutePath),
            arrayOf(mimeType),
            null
        )

        return SavedMediaResult(
            uri = Uri.fromFile(destFile),
            mimeType = mimeType,
            displayPath = "${if (isAudio) "Music" else "DCIM"}/$folderName/$fileName",
            sizeBytes = sizeBytes
        )
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("""[\\/:*?"<>|\r\n]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
        return cleaned.ifBlank { "Video" }
    }

    internal fun isFileUriExisting(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return runCatching {
            val path = URI(uriString).path ?: return@runCatching false
            val file = File(path)
            file.exists() && file.isFile && file.length() > 0L
        }.getOrDefault(false)
    }

    fun mediaUriExists(context: Context, uriString: String): Boolean {
        if (uriString.isBlank()) return false
        if (uriString.startsWith("file://", ignoreCase = true)) {
            return isFileUriExisting(uriString)
        }
        return runCatching {
            val resolver = context.applicationContext.contentResolver
            val uri = Uri.parse(uriString)
            val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.IS_TRASHED)
            } else {
                arrayOf(MediaStore.MediaColumns._ID)
            }
            val existsInStore = resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val trashedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                    if (trashedIdx >= 0 && cursor.getInt(trashedIdx) == 1) {
                        return@use false
                    }
                }
                true
            } ?: false

            if (!existsInStore) return@runCatching false

            try {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    afd.length != 0L
                } ?: false
            } catch (_: FileNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun deleteFromGallery(context: Context, uriString: String): MediaDeleteResult =
        withContext(Dispatchers.IO) {
            if (uriString.isBlank()) {
                return@withContext MediaDeleteResult(MediaDeleteOutcome.NOT_FOUND)
            }
            val appCtx = context.applicationContext
            if (!mediaUriExists(appCtx, uriString)) {
                return@withContext MediaDeleteResult(MediaDeleteOutcome.NOT_FOUND)
            }

            if (uriString.startsWith("file://", ignoreCase = true)) {
                val deleted = runCatching {
                    val path = URI(uriString).path ?: return@runCatching false
                    File(path).delete()
                }.getOrDefault(false)
                return@withContext MediaDeleteResult(
                    if (deleted) MediaDeleteOutcome.DELETED else MediaDeleteOutcome.FAILED
                )
            }

            val resolver = appCtx.contentResolver
            val uri = Uri.parse(uriString)
            return@withContext try {
                val rows = resolver.delete(uri, null, null)
                if (rows > 0) {
                    MediaDeleteResult(MediaDeleteOutcome.DELETED)
                } else {
                    MediaDeleteResult(MediaDeleteOutcome.NOT_FOUND)
                }
            } catch (sec: SecurityException) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                        val pi = MediaStore.createDeleteRequest(resolver, listOf(uri))
                        MediaDeleteResult(MediaDeleteOutcome.REQUIRES_SYSTEM_CONFIRMATION, pi.intentSender)
                    }
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && sec is RecoverableSecurityException -> {
                        MediaDeleteResult(
                            MediaDeleteOutcome.REQUIRES_SYSTEM_CONFIRMATION,
                            sec.userAction.actionIntent.intentSender
                        )
                    }
                    else -> MediaDeleteResult(MediaDeleteOutcome.FAILED)
                }
            } catch (_: Exception) {
                MediaDeleteResult(MediaDeleteOutcome.FAILED)
            }
        }
}
