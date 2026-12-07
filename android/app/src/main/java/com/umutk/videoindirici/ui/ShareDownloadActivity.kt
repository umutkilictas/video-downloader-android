package com.umutk.videoindirici.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.umutk.videoindirici.databinding.ActivityShareDownloadBinding
import com.umutk.videoindirici.engine.DownloadRepository
import com.umutk.videoindirici.engine.EngineManager
import com.umutk.videoindirici.model.DownloadState
import com.umutk.videoindirici.model.FormatOption
import com.umutk.videoindirici.model.VideoMetadata
import com.umutk.videoindirici.model.VideoMetadataParser
import com.umutk.videoindirici.service.DownloadService
import com.umutk.videoindirici.util.UrlExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/**
 * Paylaş menüsünden ("Video İndir") veya Hızlı Ayarlar karesinden / Panodan açılan
 * yarı saydam alt sayfa (Bottom Sheet) kalite seçici ve indirme ekranı.
 */
class ShareDownloadActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShareDownloadBinding
    private lateinit var formatAdapter: FormatOptionAdapter

    private var currentUrl: String? = null
    private var currentTitle: String = "Video"
    private var currentPlatform: String = "Web Video"
    private var metadataJob: Job? = null
    private var activeInfoProcessId: String? = null
    private var awaitingClipboardFocus = false
    private var downloadStartedFromThisScreen = false
    private var lastSystemInsetTop = 0
    private var lastSystemInsetBottom = 0

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Bildirim izni verilmese de indirme ve galeri kaydı çalışır */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityShareDownloadBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySheetInsets()

        formatAdapter = FormatOptionAdapter { }
        binding.rvFormats.layoutManager = LinearLayoutManager(this)
        binding.rvFormats.adapter = formatAdapter
        val defaults = VideoMetadataParser.defaultFormatOptions()
        formatAdapter.submitList(defaults, "best")
        adjustFormatListHeight(defaults.size)

        binding.scrimBackground.setOnClickListener { finish() }
        binding.btnClose.setOnClickListener { finish() }
        binding.btnContinueBackground.setOnClickListener { finish() }

        binding.btnRetryMeta.setOnClickListener {
            currentUrl?.let { loadMetadata(it) }
        }

        binding.btnDownload.setOnClickListener {
            startSelectedDownload()
        }

        requestNotificationPermissionIfNeeded()
        observeDownloadState()
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Android 10+ pano okuma güvenliği: sadece pencere odak kazandığında okunabilir
        if (hasFocus && awaitingClipboardFocus) {
            awaitingClipboardFocus = false
            readUrlFromClipboard()
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) {
            finish()
            return
        }

        val explicitUrl = intent.getStringExtra(EXTRA_URL)
        val fromClipboard = intent.getBooleanExtra(EXTRA_FROM_CLIPBOARD, false)

        val resolvedUrl = when {
            !explicitUrl.isNullOrBlank() -> UrlExtractor.extractFirstUrl(explicitUrl)
            intent.action == Intent.ACTION_SEND -> {
                val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)
                    ?: intent.getStringExtra(Intent.EXTRA_SUBJECT)
                UrlExtractor.extractFirstUrl(sharedText)
            }
            intent.action == Intent.ACTION_VIEW -> intent.dataString?.let { UrlExtractor.extractFirstUrl(it) }
            else -> null
        }

        if (resolvedUrl != null) {
            awaitingClipboardFocus = false
            applyUrl(resolvedUrl)
        } else if (fromClipboard) {
            awaitingClipboardFocus = true
            binding.tvVideoTitle.text = "Pano kontrol ediliyor..."
            binding.tvPlatformBadge.text = "Pano"
            binding.tvVideoSubtitle.text = "Kopyalanan video bağlantısı okunuyor..."
        } else {
            Toast.makeText(this, "Geçerli bir video bağlantısı bulunamadı.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    private fun readUrlFromClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipText = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()

        val extracted = UrlExtractor.extractFirstUrl(clipText)
        if (extracted != null) {
            applyUrl(extracted)
        } else {
            binding.progressMeta.visibility = View.GONE
            binding.tvPlatformBadge.text = "Pano Boş"
            binding.tvVideoTitle.text = "Panoda video bağlantısı bulunamadı"
            binding.tvVideoSubtitle.text = "Önce bir video bağlantısını kopyalayın veya videodan Paylaş -> Video İndir seçin."
            binding.btnDownload.isEnabled = false
        }
    }

    private fun applyUrl(url: String) {
        currentUrl = url
        currentPlatform = UrlExtractor.detectPlatformName(url)
        currentTitle = "$currentPlatform Videosu"

        binding.tvPlatformBadge.text = currentPlatform
        binding.tvVideoTitle.text = currentTitle
        binding.tvVideoSubtitle.text = url
        binding.btnDownload.isEnabled = true

        loadMetadata(url)
    }

    private fun loadMetadata(url: String) {
        activeInfoProcessId?.let { EngineManager.cancelProcess(it) }
        metadataJob?.cancel()

        val processId = "info_${UUID.randomUUID().toString().take(8)}"
        activeInfoProcessId = processId

        binding.progressMeta.visibility = View.VISIBLE
        binding.tvMetaStatus.visibility = View.VISIBLE
        binding.tvMetaStatus.text = "Video kaliteleri analiz ediliyor... (İstersen doğrudan da indirebilirsin)"
        binding.btnRetryMeta.visibility = View.GONE

        metadataJob = lifecycleScope.launch {
            try {
                val metadata = EngineManager.fetchMetadata(applicationContext, url, processId)
                bindMetadata(metadata)
            } catch (e: Exception) {
                binding.progressMeta.visibility = View.GONE
                binding.tvMetaStatus.visibility = View.VISIBLE
                binding.tvMetaStatus.text = "Kalite önizlemesi alınamadı; yine de seçili formatla indirmeyi deneyebilirsin."
                binding.btnRetryMeta.visibility = View.VISIBLE
            } finally {
                activeInfoProcessId = null
            }
        }
    }

    private fun bindMetadata(meta: VideoMetadata) {
        currentUrl = meta.url
        currentTitle = meta.title
        currentPlatform = meta.platformName

        binding.progressMeta.visibility = View.GONE
        binding.tvMetaStatus.visibility = View.GONE
        binding.btnRetryMeta.visibility = View.GONE

        binding.tvPlatformBadge.text = meta.platformName
        binding.tvVideoTitle.text = meta.title

        val durationText = VideoMetadataParser.formatDuration(meta.durationSeconds)
        val details = listOfNotNull(
            meta.uploader?.takeIf { it.isNotBlank() },
            durationText.takeIf { it.isNotBlank() },
            meta.maxResolution?.let { "Maks. ${it}p" }
        ).joinToString(" • ")
        binding.tvVideoSubtitle.text = details.ifBlank { meta.url }

        val prevSelected = formatAdapter.getSelectedOption()?.id ?: "best"
        val validPreselect = if (meta.formatOptions.any { it.id == prevSelected }) prevSelected else "best"
        formatAdapter.submitList(meta.formatOptions, validPreselect)
        adjustFormatListHeight(meta.formatOptions.size)

        meta.thumbnailUrl?.let { loadThumbnail(it) }
    }

    private fun applySheetInsets() {
        val baseBottom = binding.sheetContainer.paddingBottom
        val density = resources.displayMetrics.density
        val extraTopMargin = (16f * density).toInt()
        val maxSheetWidthPx = (640f * density).toInt()
        val screenWidthPx = resources.displayMetrics.widthPixels

        ViewCompat.setOnApplyWindowInsetsListener(binding.sheetContainer) { view, windowInsets ->
            val insets = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            )
            lastSystemInsetTop = insets.top
            lastSystemInsetBottom = insets.bottom
            view.setPadding(
                view.paddingLeft,
                view.paddingTop,
                view.paddingRight,
                baseBottom + insets.bottom
            )
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = insets.top + extraTopMargin
                width = if (screenWidthPx > maxSheetWidthPx) {
                    maxSheetWidthPx
                } else {
                    ViewGroup.LayoutParams.MATCH_PARENT
                }
            }
            adjustFormatListHeight(formatAdapter.itemCount)
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.sheetContainer)
    }

    private fun adjustFormatListHeight(itemCount: Int) {
        val density = resources.displayMetrics.density
        val estimatedRowPx = (64f * density).toInt()
        val desiredPx = itemCount.coerceAtLeast(1) * estimatedRowPx
        val usableHeight = (resources.displayMetrics.heightPixels - lastSystemInsetTop - lastSystemInsetBottom)
            .coerceAtLeast((240f * density).toInt())
        val isShortLandscape = usableHeight < (440f * density).toInt()
        val maxScreenFraction = (usableHeight * if (isShortLandscape) 0.28f else 0.36f).toInt()
        val minPx = (if (isShortLandscape) 72f else 96f) * density
        val maxPx = (320f * density).toInt()
        val capPx = maxScreenFraction.coerceIn(minPx.toInt(), maxPx)
        val finalHeight = desiredPx.coerceIn(minPx.toInt(), capPx)
        binding.rvFormats.updateLayoutParams {
            height = finalHeight
        }
    }

    private fun loadThumbnail(thumbUrl: String) {
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    val conn = (URL(thumbUrl).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        instanceFollowRedirects = true
                    }
                    conn.inputStream.use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
            if (bitmap != null) {
                binding.ivThumbnail.setImageBitmap(bitmap)
                binding.ivThumbnail.visibility = View.VISIBLE
            }
        }
    }

    private fun startSelectedDownload() {
        val url = currentUrl ?: return
        val selected: FormatOption = formatAdapter.getSelectedOption() ?: return

        activeInfoProcessId?.let { EngineManager.cancelProcess(it) }
        metadataJob?.cancel()
        downloadStartedFromThisScreen = true

        val intent = DownloadService.createStartIntent(
            context = this,
            url = url,
            formatId = selected.id,
            title = currentTitle,
            platformName = currentPlatform
        )
        ContextCompat.startForegroundService(this, intent)
    }

    private fun observeDownloadState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                DownloadRepository.state.collect { state ->
                    if (!downloadStartedFromThisScreen) return@collect
                    when (state) {
                        is DownloadState.Running -> {
                            binding.layoutFormatSelection.visibility = View.GONE
                            binding.layoutProgress.visibility = View.VISIBLE
                            binding.layoutCompleted.visibility = View.GONE

                            binding.progressDownload.isIndeterminate = state.progressPercent <= 0
                            binding.progressDownload.progress = state.progressPercent
                            binding.tvDownloadStatus.text = "${state.formatTitle}\n${state.statusLine}"
                            binding.btnCancelDownload.setOnClickListener {
                                val cancelIntent = Intent(this@ShareDownloadActivity, DownloadService::class.java).apply {
                                    action = DownloadService.ACTION_CANCEL_DOWNLOAD
                                    putExtra(DownloadService.EXTRA_PROCESS_ID, state.processId)
                                }
                                startService(cancelIntent)
                                downloadStartedFromThisScreen = false
                                binding.layoutProgress.visibility = View.GONE
                                binding.layoutFormatSelection.visibility = View.VISIBLE
                            }
                        }

                        is DownloadState.Completed -> {
                            binding.layoutFormatSelection.visibility = View.GONE
                            binding.layoutProgress.visibility = View.GONE
                            binding.layoutCompleted.visibility = View.VISIBLE

                            val rec = state.record
                            binding.tvCompletedInfo.text = if (rec.isAudio) {
                                "Müzik klasörüne kaydedildi:\n${rec.displayPath}"
                            } else {
                                "Galeriye kaydedildi:\n${rec.displayPath}"
                            }
                            binding.btnOpenGallery.text = if (rec.isAudio) "Sesi Aç" else "Galeride Aç"
                            binding.btnOpenGallery.setOnClickListener {
                                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(Uri.parse(rec.mediaUri), rec.mimeType)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                runCatching { startActivity(viewIntent) }
                                    .onFailure {
                                        Toast.makeText(this@ShareDownloadActivity, "Dosya kaydedildi: ${rec.displayPath}", Toast.LENGTH_LONG).show()
                                    }
                            }
                            binding.btnMakeStickerFromCompleted.visibility =
                                if (rec.isAudio) View.GONE else View.VISIBLE
                            binding.btnMakeStickerFromCompleted.setOnClickListener {
                                val studioIntent = Intent(this@ShareDownloadActivity, MainActivity::class.java).apply {
                                    putExtra(MainActivity.EXTRA_OPEN_STICKER_URI, rec.mediaUri)
                                    putExtra(MainActivity.EXTRA_OPEN_STICKER_TITLE, rec.title)
                                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                startActivity(studioIntent)
                                finish()
                            }
                            binding.btnDone.setOnClickListener { finish() }
                        }

                        is DownloadState.Failed -> {
                            downloadStartedFromThisScreen = false
                            binding.layoutProgress.visibility = View.GONE
                            binding.layoutCompleted.visibility = View.GONE
                            binding.layoutFormatSelection.visibility = View.VISIBLE
                            binding.progressMeta.visibility = View.GONE
                            binding.tvMetaStatus.visibility = View.VISIBLE
                            binding.tvMetaStatus.text = "Hata: ${state.errorMessage}"
                        }

                        DownloadState.Idle -> Unit
                    }
                }
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onDestroy() {
        activeInfoProcessId?.let { EngineManager.cancelProcess(it) }
        super.onDestroy()
    }

    companion object {
        const val EXTRA_URL = "extra_url"
        const val EXTRA_FROM_CLIPBOARD = "extra_from_clipboard"
    }
}
