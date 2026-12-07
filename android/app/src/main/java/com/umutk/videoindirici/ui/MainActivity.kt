package com.umutk.videoindirici.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.RangeSlider
import com.umutk.videoindirici.R
import com.umutk.videoindirici.databinding.ActivityMainBinding
import com.umutk.videoindirici.engine.DownloadRepository
import com.umutk.videoindirici.engine.EngineManager
import com.umutk.videoindirici.model.DownloadRecord
import com.umutk.videoindirici.model.DownloadState
import com.umutk.videoindirici.service.DownloadService
import com.umutk.videoindirici.sticker.StickerClipRecord
import com.umutk.videoindirici.sticker.StickerCommandBuilder
import com.umutk.videoindirici.sticker.StickerCropMode
import com.umutk.videoindirici.sticker.StickerOutputMode
import com.umutk.videoindirici.sticker.StickerProcessor
import com.umutk.videoindirici.sticker.StickerRepository
import com.umutk.videoindirici.sticker.VideoProbeInfo
import com.umutk.videoindirici.sticker.WhatsAppHelper
import com.umutk.videoindirici.util.MediaDeleteOutcome
import com.umutk.videoindirici.util.MediaStoreSaver
import com.umutk.videoindirici.util.UrlExtractor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToLong

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var historyAdapter: DownloadHistoryAdapter
    private lateinit var stickerClipAdapter: StickerClipAdapter
    private lateinit var webpPackAdapter: WebpPackAdapter

    private var detectedClipboardUrl: String? = null
    private var lastHandledClipboardUrl: String? = null

    // Sticker Stüdyosu durumu
    private var selectedVideoUri: Uri? = null
    private var selectedVideoTitle: String = "Video"
    private var selectedVideoProbe: VideoProbeInfo? = null
    private var trimStartMs: Long = 0L
    private var trimEndMs: Long = StickerCommandBuilder.DEFAULT_CLIP_MS
    private var updatingSliderProgrammatically = false
    private var isProcessingSticker = false
    private var lastCreatedClip: StickerClipRecord? = null
    private var stickerJob: Job? = null
    private var pendingSystemDeleteCleanup: (() -> Unit)? = null

    private val previewHandler = Handler(Looper.getMainLooper())
    private val previewLoopRunnable = object : Runnable {
        override fun run() {
            if (binding.tabStickerStudio.visibility == View.VISIBLE &&
                binding.cardStickerEditor.visibility == View.VISIBLE &&
                binding.videoPreview.isPlaying
            ) {
                val pos = binding.videoPreview.currentPosition.toLong()
                if (pos >= trimEndMs || pos < trimStartMs - 150L) {
                    binding.videoPreview.seekTo(trimStartMs.toInt())
                }
            }
            previewHandler.postDelayed(this, 120L)
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    private val pickVideoMediaLauncher = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            loadVideoIntoStickerStudio(uri, null)
        }
    }

    private val openVideoDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            loadVideoIntoStickerStudio(uri, null)
        }
    }

    private val addPackToWhatsAppLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val validationError = result.data?.getStringExtra("validation_error")
        if (!validationError.isNullOrBlank()) {
            Toast.makeText(this, "WhatsApp doğrulama hatası: $validationError", Toast.LENGTH_LONG).show()
        } else if (result.resultCode == RESULT_OK) {
            Toast.makeText(this, "Sticker paketi WhatsApp'a eklendi!", Toast.LENGTH_LONG).show()
        }
    }

    private val systemDeleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val cleanup = pendingSystemDeleteCleanup
        pendingSystemDeleteCleanup = null
        if (result.resultCode == RESULT_OK) {
            cleanup?.invoke()
            Toast.makeText(this, "Dosya galeriden silindi.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyMainInsets()
        applyResponsiveMaxWidth()

        DownloadRepository.loadHistoryIfNeeded(this)
        StickerRepository.loadIfNeeded(this)

        setupDownloaderTab()
        setupStickerStudioTab()
        setupTopTabs()

        requestNotificationPermissionIfNeeded()
        observeStreams()
        handleStudioIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStudioIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            DownloadRepository.pruneMissingRecords(applicationContext)
            StickerRepository.pruneMissingSoundClips(applicationContext)
        }
    }

    override fun onPause() {
        super.onPause()
        pausePreviewPlayback()
    }

    override fun onDestroy() {
        previewHandler.removeCallbacks(previewLoopRunnable)
        super.onDestroy()
    }

    private fun setupTopTabs() {
        binding.btnAboutLicenses.setOnClickListener { showAboutAndLicensesDialog() }
        binding.tabBtnDownload.setOnClickListener { selectTab(isSticker = false) }
        binding.tabBtnSticker.setOnClickListener { selectTab(isSticker = true) }
        selectTab(isSticker = false)
    }

    private fun selectTab(isSticker: Boolean) {
        if (isSticker) {
            binding.tabDownloader.visibility = View.GONE
            binding.tabStickerStudio.visibility = View.VISIBLE
            binding.tabBtnSticker.setBackgroundResource(R.drawable.bg_segmented_active)
            binding.tabBtnSticker.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            binding.tabBtnDownload.background = null
            binding.tabBtnDownload.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        } else {
            pausePreviewPlayback()
            binding.tabDownloader.visibility = View.VISIBLE
            binding.tabStickerStudio.visibility = View.GONE
            binding.tabBtnDownload.setBackgroundResource(R.drawable.bg_segmented_active)
            binding.tabBtnDownload.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
            binding.tabBtnSticker.background = null
            binding.tabBtnSticker.setTextColor(ContextCompat.getColor(this, R.color.text_secondary))
        }
    }

    private fun setupDownloaderTab() {
        historyAdapter = DownloadHistoryAdapter(
            onOpenClick = { openMediaUri(it.mediaUri, it.mimeType, it.displayPath) },
            onShareClick = { shareMediaUri(it.mediaUri, it.mimeType, "Medyayı Paylaş") },
            onMakeStickerClick = { record ->
                openStickerStudioWithUri(Uri.parse(record.mediaUri), record.title)
            },
            onDeleteClick = { record -> confirmDeleteDownloadRecord(record) }
        )
        binding.rvHistory.layoutManager = LinearLayoutManager(this)
        binding.rvHistory.adapter = historyAdapter
        binding.rvHistory.isNestedScrollingEnabled = false

        val prefs = getSharedPreferences(PREFS_UI, Context.MODE_PRIVATE)
        binding.switchAutoClipboard.isChecked = prefs.getBoolean(KEY_AUTO_OPEN_CLIPBOARD, false)
        binding.switchAutoClipboard.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_AUTO_OPEN_CLIPBOARD, isChecked).apply()
        }

        binding.btnPaste.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
            val extracted = UrlExtractor.extractFirstUrl(clipText)
            if (extracted != null) {
                binding.etUrlInput.setText(extracted)
            } else {
                Toast.makeText(this, "Panoda geçerli bir bağlantı bulunamadı.", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnAnalyzeAndDownload.setOnClickListener {
            analyzeInputUrl()
        }

        binding.etUrlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                analyzeInputUrl()
                true
            } else {
                false
            }
        }

        binding.btnDownloadClipboard.setOnClickListener {
            detectedClipboardUrl?.let { openSharePicker(it) }
        }

        binding.btnDismissClipboard.setOnClickListener {
            lastHandledClipboardUrl = detectedClipboardUrl
            binding.cardClipboardBanner.visibility = View.GONE
        }

        binding.btnUpdateEngine.setOnClickListener {
            updateEngine()
        }
    }

    private fun setupStickerStudioTab() {
        stickerClipAdapter = StickerClipAdapter(
            onWhatsAppClick = { openWhatsAppOrNotify() },
            onPlayClick = { clip -> openMediaUri(clip.mediaUri, clip.mimeType, clip.displayPath) },
            onShareClick = { clip -> shareMediaUri(clip.mediaUri, clip.mimeType, "Sticker Klibini Paylaş") },
            onDeleteClick = { clip -> confirmDeleteStickerClip(clip) }
        )
        binding.rvStickerClips.layoutManager = LinearLayoutManager(this)
        binding.rvStickerClips.adapter = stickerClipAdapter
        binding.rvStickerClips.isNestedScrollingEnabled = false

        webpPackAdapter = WebpPackAdapter { sticker ->
            StickerRepository.removeWebpSticker(this, sticker.id)
            Toast.makeText(this, "Sticker paketten kaldırıldı.", Toast.LENGTH_SHORT).show()
        }
        binding.rvWebpPack.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.rvWebpPack.adapter = webpPackAdapter

        binding.btnPickGalleryVideo.setOnClickListener {
            launchGalleryVideoPicker()
        }

        binding.btnPickDownloadedVideo.setOnClickListener {
            showDownloadedVideosDialog()
        }

        binding.previewContainer.setOnClickListener {
            if (binding.videoPreview.isPlaying) {
                pausePreviewPlayback()
                binding.tvPreviewHint.text = "Duraklatıldı • Dokun: Oynat"
            } else {
                binding.videoPreview.seekTo(trimStartMs.toInt())
                binding.videoPreview.start()
                startPreviewLoop()
                binding.tvPreviewHint.text = "Dokun: Duraklat / Oynat"
            }
        }

        binding.sliderTrimRange.addOnChangeListener { slider, _, fromUser ->
            if (!fromUser || updatingSliderProgrammatically) return@addOnChangeListener
            val probe = selectedVideoProbe ?: return@addOnChangeListener
            val totalMs = probe.durationMs
            val values = slider.values
            if (values.size < 2) return@addOnChangeListener

            var startMs = values[0].roundToLong()
            var endMs = values[1].roundToLong()
            val span = endMs - startMs

            if (span > StickerCommandBuilder.MAX_CLIP_MS) {
                if (slider.activeThumbIndex == 0) {
                    endMs = (startMs + StickerCommandBuilder.MAX_CLIP_MS).coerceAtMost(totalMs)
                } else {
                    startMs = (endMs - StickerCommandBuilder.MAX_CLIP_MS).coerceAtLeast(0L)
                }
            }

            val clamped = StickerCommandBuilder.clampRangeMs(startMs, endMs, totalMs)
            trimStartMs = clamped.first
            trimEndMs = clamped.second

            if (clamped.first != values[0].roundToLong() || clamped.second != values[1].roundToLong()) {
                applySliderValuesSafely(totalMs, trimStartMs, trimEndMs)
            }
            updateClipSummaryText()
        }

        binding.sliderTrimRange.addOnSliderTouchListener(object : RangeSlider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: RangeSlider) {
                pausePreviewPlayback()
            }

            override fun onStopTrackingTouch(slider: RangeSlider) {
                binding.videoPreview.seekTo(trimStartMs.toInt())
                binding.videoPreview.start()
                startPreviewLoop()
            }
        })

        binding.chipDur3s.setOnClickListener { applyQuickDuration(3_000L) }
        binding.chipDur5s.setOnClickListener { applyQuickDuration(5_000L) }
        binding.chipDur6s.setOnClickListener { applyQuickDuration(6_000L) }
        binding.chipDur10s.setOnClickListener { applyQuickDuration(10_000L) }

        binding.toggleOutputMode.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                updateOutputModeUi(checkedId == R.id.btnModeSoundMp4)
            }
        }
        updateOutputModeUi(true)

        binding.btnCreateSticker.setOnClickListener {
            createStickerFromEditor()
        }

        binding.btnOpenWhatsAppResult.setOnClickListener {
            openWhatsAppOrNotify()
        }

        binding.btnPlayResultClip.setOnClickListener {
            lastCreatedClip?.let { openMediaUri(it.mediaUri, it.mimeType, it.displayPath) }
        }

        binding.btnShareResultClip.setOnClickListener {
            lastCreatedClip?.let { shareMediaUri(it.mediaUri, it.mimeType, "Sticker Klibini Paylaş") }
        }

        binding.btnAddPackToWhatsApp.setOnClickListener {
            addPackToWhatsApp()
        }
    }

    private fun applyMainInsets() {
        val baseDownloadBottom = binding.downloaderContent.paddingBottom
        val baseStickerBottom = binding.stickerContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topBarContainer.setPadding(0, bars.top, 0, 0)
            binding.downloaderContent.setPadding(
                binding.downloaderContent.paddingLeft,
                binding.downloaderContent.paddingTop,
                binding.downloaderContent.paddingRight,
                baseDownloadBottom + bars.bottom
            )
            binding.stickerContent.setPadding(
                binding.stickerContent.paddingLeft,
                binding.stickerContent.paddingTop,
                binding.stickerContent.paddingRight,
                baseStickerBottom + bars.bottom
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun applyResponsiveMaxWidth() {
        val density = resources.displayMetrics.density
        val maxContentWidthPx = (640f * density).toInt()
        val screenWidthPx = resources.displayMetrics.widthPixels
        val targetWidth = if (screenWidthPx > maxContentWidthPx) {
            maxContentWidthPx
        } else {
            ViewGroup.LayoutParams.MATCH_PARENT
        }
        binding.topBarInner.updateLayoutParams { width = targetWidth }
        binding.downloaderContent.updateLayoutParams { width = targetWidth }
        binding.stickerContent.updateLayoutParams { width = targetWidth }
    }

    private fun confirmDeleteDownloadRecord(record: DownloadRecord) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Kaydı Sil")
            .setMessage("\"${record.title}\" dosyası telefon galerisinden de kalıcı olarak silinsin mi?")
            .setPositiveButton("Galeriden de Sil") { _, _ ->
                executeGalleryDeletion(record.mediaUri) {
                    DownloadRepository.removeRecord(applicationContext, record.id)
                }
            }
            .setNeutralButton("Sadece Listeden Kaldır") { _, _ ->
                DownloadRepository.removeRecord(applicationContext, record.id)
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun confirmDeleteStickerClip(clip: StickerClipRecord) {
        MaterialAlertDialogBuilder(this)
            .setTitle("Sticker Klibini Sil")
            .setMessage("\"${clip.title}\" klibi telefon galerisinden de kalıcı olarak silinsin mi?")
            .setPositiveButton("Galeriden de Sil") { _, _ ->
                executeGalleryDeletion(clip.mediaUri) {
                    StickerRepository.removeSoundClip(applicationContext, clip.id)
                    if (lastCreatedClip?.id == clip.id) {
                        lastCreatedClip = null
                        binding.cardStickerResult.visibility = View.GONE
                    }
                }
            }
            .setNeutralButton("Sadece Listeden Kaldır") { _, _ ->
                StickerRepository.removeSoundClip(applicationContext, clip.id)
                if (lastCreatedClip?.id == clip.id) {
                    lastCreatedClip = null
                    binding.cardStickerResult.visibility = View.GONE
                }
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun executeGalleryDeletion(mediaUri: String, onRemovedFromApp: () -> Unit) {
        lifecycleScope.launch {
            val result = MediaStoreSaver.deleteFromGallery(applicationContext, mediaUri)
            when (result.outcome) {
                MediaDeleteOutcome.DELETED -> {
                    onRemovedFromApp()
                    Toast.makeText(this@MainActivity, "Dosya galeriden silindi.", Toast.LENGTH_SHORT).show()
                }
                MediaDeleteOutcome.NOT_FOUND -> {
                    onRemovedFromApp()
                    Toast.makeText(this@MainActivity, "Dosya zaten silinmiş; listeden kaldırıldı.", Toast.LENGTH_SHORT).show()
                }
                MediaDeleteOutcome.REQUIRES_SYSTEM_CONFIRMATION -> {
                    val sender = result.intentSender
                    if (sender != null) {
                        pendingSystemDeleteCleanup = onRemovedFromApp
                        systemDeleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } else {
                        Toast.makeText(this@MainActivity, "Galeri silme onayı açılamadı.", Toast.LENGTH_SHORT).show()
                    }
                }
                MediaDeleteOutcome.FAILED -> {
                    Toast.makeText(
                        this@MainActivity,
                        "Galeri dosyası silinemedi; yalnızca listeden kaldırabilirsiniz.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun analyzeInputUrl() {
        val raw = binding.etUrlInput.text?.toString()
        val url = UrlExtractor.extractFirstUrl(raw)
        if (url == null) {
            Toast.makeText(this, "Lütfen geçerli bir video linki yapıştırın.", Toast.LENGTH_SHORT).show()
            return
        }
        openSharePicker(url)
    }

    private fun handleStudioIntent(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_OPEN_TAB) == "sticker") {
            intent.removeExtra(EXTRA_OPEN_TAB)
            selectTab(isSticker = true)
        }
        val rawUri = intent?.getStringExtra(EXTRA_OPEN_STICKER_URI) ?: return
        val title = intent.getStringExtra(EXTRA_OPEN_STICKER_TITLE)
        intent.removeExtra(EXTRA_OPEN_STICKER_URI)
        intent.removeExtra(EXTRA_OPEN_STICKER_TITLE)
        openStickerStudioWithUri(Uri.parse(rawUri), title)
    }

    private fun openStickerStudioWithUri(uri: Uri, preferredTitle: String?) {
        selectTab(isSticker = true)
        loadVideoIntoStickerStudio(uri, preferredTitle)
    }

    private fun launchGalleryVideoPicker() {
        try {
            pickVideoMediaLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
            )
        } catch (_: Exception) {
            runCatching {
                openVideoDocumentLauncher.launch(arrayOf("video/*"))
            }.onFailure {
                Toast.makeText(this, "Galeri video seçici açılamadı.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showDownloadedVideosDialog() {
        val videos = DownloadRepository.history.value.filter { !it.isAudio }
        if (videos.isEmpty()) {
            Toast.makeText(
                this,
                "İndirilen video yok. 'Galeriden Seç' ile telefonundaki bir videoyu seçebilirsin.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        val labels = videos.map { "${it.title} (${it.platformName})" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("İndirilen Videolardan Seç")
            .setItems(labels) { _, index ->
                val chosen = videos[index]
                loadVideoIntoStickerStudio(Uri.parse(chosen.mediaUri), chosen.title)
            }
            .setNegativeButton("İptal", null)
            .show()
    }

    private fun loadVideoIntoStickerStudio(uri: Uri, overrideTitle: String?) {
        lifecycleScope.launch {
            val probe = runCatching {
                StickerProcessor.probeVideo(applicationContext, uri)
            }.getOrNull()

            if (probe == null || probe.durationMs <= 0L) {
                Toast.makeText(
                    this@MainActivity,
                    "Bu video okunamadı veya süresi geçersiz. Başka bir video deneyin.",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }

            selectedVideoUri = uri
            selectedVideoProbe = probe
            selectedVideoTitle = overrideTitle?.takeIf { it.isNotBlank() } ?: probe.displayName

            binding.cardStickerEditor.visibility = View.VISIBLE
            binding.cardStickerResult.visibility = View.GONE
            binding.tvEditorVideoTitle.text = selectedVideoTitle
            binding.tvEditorAudioBadge.text = if (probe.hasAudio) "Orijinal Sesli" else "Sessiz Video"
            binding.tvEditorAudioBadge.setBackgroundResource(
                if (probe.hasAudio) R.drawable.bg_pill_emerald else R.drawable.bg_pill_subtle
            )
            binding.tvEditorAudioBadge.setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (probe.hasAudio) R.color.whatsapp_green_dark else R.color.text_secondary
                )
            )

            val defaultEnd = minOf(probe.durationMs, StickerCommandBuilder.DEFAULT_CLIP_MS)
            val clamped = StickerCommandBuilder.clampRangeMs(0L, defaultEnd, probe.durationMs)
            trimStartMs = clamped.first
            trimEndMs = clamped.second

            applySliderValuesSafely(probe.durationMs, trimStartMs, trimEndMs)
            updateClipSummaryText()
            startVideoPreview(uri)
        }
    }

    private fun applySliderValuesSafely(totalDurationMs: Long, startMs: Long, endMs: Long) {
        val safeMax = maxOf(1000f, totalDurationMs.toFloat())
        val safeStart = startMs.toFloat().coerceIn(0f, safeMax)
        val safeEnd = endMs.toFloat().coerceIn(safeStart, safeMax)

        updatingSliderProgrammatically = true
        try {
            binding.sliderTrimRange.stepSize = 0f
            binding.sliderTrimRange.valueFrom = 0f
            binding.sliderTrimRange.valueTo = safeMax
            binding.sliderTrimRange.values = listOf(safeStart, safeEnd)
        } finally {
            updatingSliderProgrammatically = false
        }
    }

    private fun applyQuickDuration(targetDurationMs: Long) {
        val probe = selectedVideoProbe ?: return
        val desiredEnd = (trimStartMs + targetDurationMs).coerceAtMost(probe.durationMs)
        val clamped = StickerCommandBuilder.clampRangeMs(trimStartMs, desiredEnd, probe.durationMs)
        trimStartMs = clamped.first
        trimEndMs = clamped.second
        applySliderValuesSafely(probe.durationMs, trimStartMs, trimEndMs)
        updateClipSummaryText()
        binding.videoPreview.seekTo(trimStartMs.toInt())
        if (!binding.videoPreview.isPlaying) {
            binding.videoPreview.start()
            startPreviewLoop()
        }
    }

    private fun updateClipSummaryText() {
        val startText = StickerCommandBuilder.formatTimestampMs(trimStartMs)
        val endText = StickerCommandBuilder.formatTimestampMs(trimEndMs)
        val sec = (trimEndMs - trimStartMs).coerceAtLeast(0L) / 1000.0
        binding.tvClipSummary.text = String.format(Locale.US, "%s → %s (%.1f sn)", startText, endText, sec)
    }

    private fun startVideoPreview(uri: Uri) {
        pausePreviewPlayback()
        binding.tvPreviewHint.text = "Dokun: Duraklat / Oynat"
        binding.videoPreview.setOnErrorListener { _, _, _ ->
            binding.tvPreviewHint.text = "Önizleme oynatılamadı (dönüştürme yine çalışır)"
            true
        }
        binding.videoPreview.setOnPreparedListener { mp ->
            mp.isLooping = false
            binding.videoPreview.seekTo(trimStartMs.toInt())
            binding.videoPreview.start()
            startPreviewLoop()
        }
        binding.videoPreview.setVideoURI(uri)
    }

    private fun startPreviewLoop() {
        previewHandler.removeCallbacks(previewLoopRunnable)
        previewHandler.postDelayed(previewLoopRunnable, 120L)
    }

    private fun pausePreviewPlayback() {
        previewHandler.removeCallbacks(previewLoopRunnable)
        if (binding.videoPreview.isPlaying) {
            runCatching { binding.videoPreview.pause() }
        }
    }

    private fun updateOutputModeUi(isSoundMp4: Boolean) {
        if (isSoundMp4) {
            binding.tvOutputModeDesc.text =
                "Sesli MP4 klibi DCIM/WhatsAppStickers klasörüne kaydedilir; WhatsApp -> Çıkartmalar -> Oluştur (+) menüsünde en başta hazır çıkar."
            binding.btnCreateSticker.text = "Sesli Sticker Klibini Oluştur"
        } else {
            binding.tvOutputModeDesc.text =
                "512×512 (≤500 KB) sessiz animasyonlu WebP üretilip aşağıdaki WhatsApp paketine eklenir (paket en az 3 sticker ister)."
            binding.btnCreateSticker.text = "Hareketli WebP Pakete Ekle"
        }
    }

    private fun createStickerFromEditor() {
        if (isProcessingSticker) return
        val uri = selectedVideoUri ?: return
        val probe = selectedVideoProbe ?: return

        val cropMode = if (binding.chipCropFit.isChecked) StickerCropMode.FIT else StickerCropMode.CROP
        val outputMode = if (binding.toggleOutputMode.checkedButtonId == R.id.btnModeWebpPack) {
            StickerOutputMode.ANIMATED_WEBP_PACK
        } else {
            StickerOutputMode.SOUND_CLIP_MP4
        }

        isProcessingSticker = true
        pausePreviewPlayback()
        binding.btnCreateSticker.isEnabled = false
        binding.btnPickGalleryVideo.isEnabled = false
        binding.btnPickDownloadedVideo.isEnabled = false
        binding.progressSticker.visibility = View.VISIBLE
        binding.tvStickerProgress.visibility = View.VISIBLE
        binding.tvStickerProgress.text = "Hazırlanıyor..."

        stickerJob = lifecycleScope.launch {
            try {
                when (outputMode) {
                    StickerOutputMode.SOUND_CLIP_MP4 -> {
                        val created = StickerProcessor.createSoundStickerClip(
                            context = applicationContext,
                            sourceUri = uri,
                            startMs = trimStartMs,
                            endMs = trimEndMs,
                            cropMode = cropMode,
                            preferredTitle = selectedVideoTitle,
                            hasAudio = probe.hasAudio
                        ) { status ->
                            runOnUiThread {
                                binding.tvStickerProgress.text = status
                            }
                        }
                        lastCreatedClip = created
                        binding.cardStickerResult.visibility = View.VISIBLE
                        binding.tvStickerResultPath.text = "Kaydedildi: ${created.displayPath}"
                        Toast.makeText(
                            this@MainActivity,
                            "Sesli sticker klibi galeriye kaydedildi!",
                            Toast.LENGTH_LONG
                        ).show()
                    }

                    StickerOutputMode.ANIMATED_WEBP_PACK -> {
                        val added = StickerProcessor.createAnimatedWebpSticker(
                            context = applicationContext,
                            sourceUri = uri,
                            startMs = trimStartMs,
                            endMs = trimEndMs,
                            cropMode = cropMode,
                            preferredTitle = selectedVideoTitle
                        ) { status ->
                            runOnUiThread {
                                binding.tvStickerProgress.text = status
                            }
                        }
                        val kb = (added.fileSizeBytes / 1024L).coerceAtLeast(1L)
                        Toast.makeText(
                            this@MainActivity,
                            "Hareketli WebP ($kb KB) pakete eklendi!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    e.message ?: "Sticker oluşturulamadı.",
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                isProcessingSticker = false
                binding.btnCreateSticker.isEnabled = true
                binding.btnPickGalleryVideo.isEnabled = true
                binding.btnPickDownloadedVideo.isEnabled = true
                binding.progressSticker.visibility = View.GONE
                binding.tvStickerProgress.visibility = View.GONE
            }
        }
    }

    private fun openWhatsAppOrNotify() {
        if (!WhatsAppHelper.openWhatsApp(this)) {
            Toast.makeText(this, "Cihazda WhatsApp bulunamadı.", Toast.LENGTH_LONG).show()
        }
    }

    private fun addPackToWhatsApp() {
        val count = StickerRepository.webpPack.value.size
        if (count < StickerRepository.MIN_WHATSAPP_PACK_SIZE) {
            Toast.makeText(
                this,
                "WhatsApp en az ${StickerRepository.MIN_WHATSAPP_PACK_SIZE} sticker gerektirir.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        try {
            addPackToWhatsAppLauncher.launch(WhatsAppHelper.createAddPackIntent(this))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(
                this,
                "WhatsApp yüklü değil veya bu özelliği desteklemiyor.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            inspectClipboard()
        }
    }

    private fun inspectClipboard() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clipText = clipboard.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)
            ?.coerceToText(this)
            ?.toString()
        val url = UrlExtractor.extractFirstUrl(clipText)

        if (url != null && url != lastHandledClipboardUrl) {
            detectedClipboardUrl = url
            val platform = UrlExtractor.detectPlatformName(url)
            binding.tvClipboardPlatform.text = "Panoda $platform bağlantısı bulundu"
            binding.tvClipboardUrl.text = url
            binding.cardClipboardBanner.visibility = View.VISIBLE

            if (binding.switchAutoClipboard.isChecked) {
                lastHandledClipboardUrl = url
                binding.cardClipboardBanner.visibility = View.GONE
                openSharePicker(url)
            }
        }
    }

    private fun openSharePicker(url: String) {
        lastHandledClipboardUrl = url
        binding.cardClipboardBanner.visibility = View.GONE
        val intent = Intent(this, ShareDownloadActivity::class.java).apply {
            putExtra(ShareDownloadActivity.EXTRA_URL, url)
        }
        startActivity(intent)
    }

    private fun updateEngine() {
        binding.btnUpdateEngine.isEnabled = false
        binding.btnUpdateEngine.visibility = View.INVISIBLE
        binding.progressUpdateEngine.visibility = View.VISIBLE
        lifecycleScope.launch {
            val resultText = runCatching {
                EngineManager.updateEngine(applicationContext)
            }.getOrElse { err ->
                "Güncelleme başarısız: ${err.message ?: "İnternet bağlantısını kontrol edin"}"
            }
            binding.progressUpdateEngine.visibility = View.GONE
            binding.btnUpdateEngine.visibility = View.VISIBLE
            binding.btnUpdateEngine.isEnabled = true
            Toast.makeText(this@MainActivity, resultText, Toast.LENGTH_LONG).show()
        }
    }

    private fun observeStreams() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    DownloadRepository.state.collect { state ->
                        when (state) {
                            is DownloadState.Running -> {
                                binding.cardActiveDownload.visibility = View.VISIBLE
                                binding.tvActiveTitle.text = state.title
                                binding.tvActiveStatus.text = "${state.formatTitle} • ${state.statusLine}"
                                binding.progressActive.isIndeterminate = state.progressPercent <= 0
                                binding.progressActive.progress = state.progressPercent
                                binding.btnCancelActive.setOnClickListener {
                                    val cancelIntent = Intent(this@MainActivity, DownloadService::class.java).apply {
                                        action = DownloadService.ACTION_CANCEL_DOWNLOAD
                                        putExtra(DownloadService.EXTRA_PROCESS_ID, state.processId)
                                    }
                                    startService(cancelIntent)
                                }
                            }

                            is DownloadState.Failed -> {
                                binding.cardActiveDownload.visibility = View.GONE
                                Toast.makeText(
                                    this@MainActivity,
                                    "İndirilemedi: ${state.errorMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                                DownloadRepository.resetToIdle()
                            }

                            else -> {
                                binding.cardActiveDownload.visibility = View.GONE
                            }
                        }
                    }
                }

                launch {
                    DownloadRepository.history.collect { list ->
                        historyAdapter.submitList(list)
                        binding.tvEmptyHistory.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    StickerRepository.soundClips.collect { clips ->
                        stickerClipAdapter.submitList(clips)
                        binding.tvEmptyStickerClips.visibility = if (clips.isEmpty()) View.VISIBLE else View.GONE
                    }
                }

                launch {
                    StickerRepository.webpPack.collect { stickers ->
                        webpPackAdapter.submitList(stickers)
                        val count = stickers.size
                        binding.tvWebpPackCount.text = "$count / ${StickerRepository.MAX_WHATSAPP_PACK_SIZE}"
                        binding.rvWebpPack.visibility = if (count > 0) View.VISIBLE else View.GONE
                        val ready = count >= StickerRepository.MIN_WHATSAPP_PACK_SIZE
                        binding.btnAddPackToWhatsApp.isEnabled = ready
                        binding.btnAddPackToWhatsApp.text = if (ready) {
                            "Paketi WhatsApp'a Ekle ($count sticker)"
                        } else {
                            val needed = StickerRepository.MIN_WHATSAPP_PACK_SIZE - count
                            "WhatsApp'a Ekle ($needed daha)"
                        }
                    }
                }
            }
        }
    }

    private fun openMediaUri(mediaUri: String, mimeType: String, displayPath: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(mediaUri), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(intent) }.onFailure {
            Toast.makeText(this, "Dosya konumu: $displayPath", Toast.LENGTH_LONG).show()
        }
    }

    private fun shareMediaUri(mediaUri: String, mimeType: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, Uri.parse(mediaUri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching { startActivity(Intent.createChooser(intent, chooserTitle)) }
    }

    private fun showAboutAndLicensesDialog() {
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "1.0.0"

        val message = buildString {
            appendLine("Video İndirici v$versionName")
            appendLine("Lisans: GNU General Public License v3.0 (GPL-3.0)")
            appendLine("Bu yazılım garanti olmaksızın \"OLDUĞU GİBİ\" sunulur.")
            appendLine()
            appendLine("Gizlilik:")
            appendLine("Sunucusuz, reklamsız, sıfır telemetri/analitik. Tüm medya işleme cihaz içinde yapılır.")
            appendLine()
            appendLine("Yasal Uyarı:")
            appendLine("Yalnızca kişisel kullanım ve izin verilen içerikler içindir. Telif haklarına ve üçüncü parti platform koşullarına uymak tamamen kullanıcının sorumluluğundadır. WhatsApp/Meta veya herhangi bir medya platformuyla resmi bağlantısı yoktur.")
            appendLine()
            appendLine("Açık Kaynak Bileşenler:")
            appendLine("• youtubedl-android (GPL-3.0)")
            appendLine("• yt-dlp (The Unlicense)")
            appendLine("• FFmpeg / x264 (GPL-3.0)")
            appendLine("• libwebp (BSD-3-Clause)")
            append("• AndroidX, Material Components, Kotlinx Coroutines (Apache-2.0)")
        }

        MaterialAlertDialogBuilder(this)
            .setTitle("Hakkında & Açık Kaynak Lisansları")
            .setMessage(message)
            .setPositiveButton("Tamam", null)
            .setNeutralButton("Kaynak Kod") { _, _ ->
                runCatching {
                    val intent = Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/umutkilictas/video-downloader-android")
                    )
                    startActivity(intent)
                }
            }
            .show()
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

    companion object {
        private const val PREFS_UI = "video_indirici_ui"
        private const val KEY_AUTO_OPEN_CLIPBOARD = "auto_open_clipboard"

        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_OPEN_STICKER_URI = "extra_open_sticker_uri"
        const val EXTRA_OPEN_STICKER_TITLE = "extra_open_sticker_title"
    }
}
