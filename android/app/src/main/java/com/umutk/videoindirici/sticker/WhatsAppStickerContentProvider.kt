package com.umutk.videoindirici.sticker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/**
 * WhatsApp'ın resmi 3. parti sticker paketi protokolü (ContentProvider).
 * Hareketli WebP sticker paketini WhatsApp'ın doğrudan okuyup eklemesini sağlar.
 */
class WhatsAppStickerContentProvider : ContentProvider() {

    private lateinit var uriMatcher: UriMatcher

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        val authority = "${ctx.packageName}.stickercontentprovider"
        uriMatcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(authority, METADATA, CODE_METADATA)
            addURI(authority, "$METADATA/*", CODE_METADATA_SINGLE)
            addURI(authority, "$STICKERS/*", CODE_STICKERS)
            addURI(authority, "$STICKERS_ASSET/*/*", CODE_STICKERS_ASSET)
        }
        StickerRepository.loadIfNeeded(ctx)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        StickerRepository.loadIfNeeded(ctx)

        return when (uriMatcher.match(uri)) {
            CODE_METADATA -> buildPackCursor(ctx)
            CODE_METADATA_SINGLE -> {
                val id = uri.lastPathSegment
                if (id == StickerRepository.PACK_ID) buildPackCursor(ctx) else MatrixCursor(PACK_COLUMNS)
            }
            CODE_STICKERS -> {
                val id = uri.lastPathSegment
                if (id == StickerRepository.PACK_ID) buildStickersCursor() else MatrixCursor(STICKER_COLUMNS)
            }
            else -> throw IllegalArgumentException("Bilinmeyen URI: $uri")
        }
    }

    override fun getType(uri: Uri): String {
        val ctx = context ?: throw IllegalStateException("Context yok")
        return when (uriMatcher.match(uri)) {
            CODE_METADATA -> "vnd.android.cursor.dir/vnd.${ctx.packageName}.stickercontentprovider.$METADATA"
            CODE_METADATA_SINGLE -> "vnd.android.cursor.item/vnd.${ctx.packageName}.stickercontentprovider.$METADATA"
            CODE_STICKERS -> "vnd.android.cursor.dir/vnd.${ctx.packageName}.stickercontentprovider.$STICKERS"
            CODE_STICKERS_ASSET -> {
                val fileName = uri.lastPathSegment.orEmpty()
                if (fileName == StickerRepository.TRAY_ICON_FILE) "image/png" else "image/webp"
            }
            else -> throw IllegalArgumentException("Bilinmeyen URI: $uri")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val ctx = context ?: return null
        if (uriMatcher.match(uri) != CODE_STICKERS_ASSET) {
            throw FileNotFoundException("Desteklenmeyen asset URI: $uri")
        }

        val segments = uri.pathSegments
        if (segments.size < 3) {
            throw FileNotFoundException("Geçersiz sticker yolu: $uri")
        }
        val packId = segments[segments.size - 2]
        val fileName = segments[segments.size - 1]
        if (packId != StickerRepository.PACK_ID) {
            throw FileNotFoundException("Bilinmeyen paket: $packId")
        }
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw FileNotFoundException("Geçersiz dosya adı: $fileName")
        }

        StickerRepository.loadIfNeeded(ctx)
        if (fileName == StickerRepository.TRAY_ICON_FILE) {
            StickerRepository.ensureTrayIcon(ctx)
        }

        val file = StickerRepository.getStickerFile(ctx, fileName)
        if (!file.exists()) {
            throw FileNotFoundException("Sticker dosyası bulunamadı: $fileName")
        }
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    private fun buildPackCursor(ctx: android.content.Context): MatrixCursor {
        val cursor = MatrixCursor(PACK_COLUMNS)
        cursor.addRow(
            arrayOf<Any>(
                StickerRepository.PACK_ID,
                StickerRepository.PACK_NAME,
                StickerRepository.PACK_PUBLISHER,
                StickerRepository.TRAY_ICON_FILE,
                "",
                "",
                "",
                "",
                "",
                "",
                StickerRepository.getPackVersion(ctx),
                1,
                1
            )
        )
        return cursor
    }

    private fun buildStickersCursor(): MatrixCursor {
        val cursor = MatrixCursor(STICKER_COLUMNS)
        val stickers = StickerRepository.webpPack.value
        for (item in stickers) {
            cursor.addRow(
                arrayOf<Any>(
                    item.fileName,
                    "🎬",
                    "Hareketli video sticker"
                )
            )
        }
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Salt okunur sağlayıcı")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("Salt okunur sağlayıcı")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("Salt okunur sağlayıcı")

    companion object {
        private const val METADATA = "metadata"
        private const val STICKERS = "stickers"
        private const val STICKERS_ASSET = "stickers_asset"

        private const val CODE_METADATA = 1
        private const val CODE_METADATA_SINGLE = 2
        private const val CODE_STICKERS = 3
        private const val CODE_STICKERS_ASSET = 4

        // WhatsApp resmi sütun adları — değiştirilmemelidir
        private val PACK_COLUMNS = arrayOf(
            "sticker_pack_identifier",
            "sticker_pack_name",
            "sticker_pack_publisher",
            "sticker_pack_icon",
            "android_play_store_link",
            "ios_app_store_link",
            "sticker_pack_publisher_email",
            "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website",
            "image_data_version",
            "whatsapp_will_not_cache_stickers",
            "animated_sticker_pack"
        )

        private val STICKER_COLUMNS = arrayOf(
            "sticker_file_name",
            "sticker_emoji",
            "sticker_accessibility_text"
        )
    }
}
