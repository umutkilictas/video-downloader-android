package com.umutk.videoindirici.sticker

import android.content.Context
import android.content.Intent

object WhatsAppHelper {

    private const val ACTION_ENABLE_STICKER_PACK = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    private const val EXTRA_STICKER_PACK_ID = "sticker_pack_id"
    private const val EXTRA_STICKER_PACK_AUTHORITY = "sticker_pack_authority"
    private const val EXTRA_STICKER_PACK_NAME = "sticker_pack_name"

    fun openWhatsApp(context: Context): Boolean {
        val pm = context.packageManager
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching {
                    context.startActivity(launchIntent)
                    return true
                }
            }
        }
        return false
    }

    fun createAddPackIntent(context: Context): Intent {
        return Intent(ACTION_ENABLE_STICKER_PACK).apply {
            putExtra(EXTRA_STICKER_PACK_ID, StickerRepository.PACK_ID)
            putExtra(EXTRA_STICKER_PACK_AUTHORITY, "${context.packageName}.stickercontentprovider")
            putExtra(EXTRA_STICKER_PACK_NAME, StickerRepository.PACK_NAME)
        }
    }
}
