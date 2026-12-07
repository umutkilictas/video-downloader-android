package com.umutk.videoindirici.ui

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.umutk.videoindirici.R
import com.umutk.videoindirici.databinding.ItemDownloadHistoryBinding
import com.umutk.videoindirici.model.DownloadRecord
import com.umutk.videoindirici.model.VideoMetadataParser

class DownloadHistoryAdapter(
    private val onOpenClick: (DownloadRecord) -> Unit,
    private val onShareClick: (DownloadRecord) -> Unit,
    private val onMakeStickerClick: (DownloadRecord) -> Unit,
    private val onDeleteClick: (DownloadRecord) -> Unit
) : RecyclerView.Adapter<DownloadHistoryAdapter.HistoryViewHolder>() {

    private val items = mutableListOf<DownloadRecord>()

    fun submitList(newItems: List<DownloadRecord>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): HistoryViewHolder {
        val binding = ItemDownloadHistoryBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return HistoryViewHolder(binding)
    }

    override fun onBindViewHolder(holder: HistoryViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class HistoryViewHolder(
        private val binding: ItemDownloadHistoryBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(record: DownloadRecord) {
            binding.tvTitle.text = record.title
            val sizeText = VideoMetadataParser.formatBytes(record.fileSizeBytes)
            val relativeTime = DateUtils.getRelativeTimeSpanString(
                record.completedAtMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            binding.tvDetails.text = "${record.platformName} • ${record.formatTitle} • $sizeText • $relativeTime"
            binding.tvPath.text = record.displayPath
            binding.ivTypeIcon.setImageResource(
                if (record.isAudio) R.drawable.ic_audio_24 else R.drawable.ic_video_24
            )
            binding.btnOpen.text = if (record.isAudio) "Dinle" else "Galeride Aç"
            binding.btnMakeSticker.visibility = if (record.isAudio) View.GONE else View.VISIBLE
            binding.btnMakeSticker.setOnClickListener { onMakeStickerClick(record) }
            binding.btnOpen.setOnClickListener { onOpenClick(record) }
            binding.btnShare.setOnClickListener { onShareClick(record) }
            binding.btnDelete.setOnClickListener { onDeleteClick(record) }
        }
    }
}
