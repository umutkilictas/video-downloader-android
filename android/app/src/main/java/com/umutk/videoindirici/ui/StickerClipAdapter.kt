package com.umutk.videoindirici.ui

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.umutk.videoindirici.databinding.ItemStickerClipBinding
import com.umutk.videoindirici.model.VideoMetadataParser
import com.umutk.videoindirici.sticker.StickerClipRecord
import java.util.Locale

class StickerClipAdapter(
    private val onWhatsAppClick: (StickerClipRecord) -> Unit,
    private val onPlayClick: (StickerClipRecord) -> Unit,
    private val onShareClick: (StickerClipRecord) -> Unit,
    private val onDeleteClick: (StickerClipRecord) -> Unit
) : RecyclerView.Adapter<StickerClipAdapter.ClipViewHolder>() {

    private val items = mutableListOf<StickerClipRecord>()

    fun submitList(newItems: List<StickerClipRecord>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ClipViewHolder {
        val binding = ItemStickerClipBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return ClipViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ClipViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class ClipViewHolder(
        private val binding: ItemStickerClipBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(record: StickerClipRecord) {
            binding.tvClipTitle.text = record.title
            val secText = String.format(Locale.US, "%.1f sn", record.durationMs / 1000.0)
            val sizeText = VideoMetadataParser.formatBytes(record.fileSizeBytes)
            val audioBadge = if (record.hasAudio) "Sesli 512×512" else "Sessiz 512×512"
            val relativeTime = DateUtils.getRelativeTimeSpanString(
                record.createdAtMillis,
                System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS
            )
            binding.tvClipDetails.text = "$audioBadge • $secText • $sizeText • $relativeTime"
            binding.tvClipPath.text = record.displayPath

            binding.btnClipWhatsApp.setOnClickListener { onWhatsAppClick(record) }
            binding.btnClipPlay.setOnClickListener { onPlayClick(record) }
            binding.btnClipShare.setOnClickListener { onShareClick(record) }
            binding.btnClipDelete.setOnClickListener { onDeleteClick(record) }
        }
    }
}
