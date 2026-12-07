package com.umutk.videoindirici.ui

import android.graphics.BitmapFactory
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.umutk.videoindirici.databinding.ItemWebpStickerBinding
import com.umutk.videoindirici.sticker.AnimatedWebpSticker
import com.umutk.videoindirici.sticker.StickerRepository

class WebpPackAdapter(
    private val onDeleteClick: (AnimatedWebpSticker) -> Unit
) : RecyclerView.Adapter<WebpPackAdapter.WebpViewHolder>() {

    private val items = mutableListOf<AnimatedWebpSticker>()

    fun submitList(newItems: List<AnimatedWebpSticker>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): WebpViewHolder {
        val binding = ItemWebpStickerBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return WebpViewHolder(binding)
    }

    override fun onBindViewHolder(holder: WebpViewHolder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    inner class WebpViewHolder(
        private val binding: ItemWebpStickerBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: AnimatedWebpSticker) {
            val file = StickerRepository.getStickerFile(binding.root.context, item.fileName)
            val bitmap = if (file.exists()) {
                runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
            } else {
                null
            }
            binding.ivWebpThumb.setImageBitmap(bitmap)
            val kb = (item.fileSizeBytes / 1024L).coerceAtLeast(1L)
            binding.tvWebpSize.text = "${kb} KB"
            binding.btnDeleteWebp.setOnClickListener { onDeleteClick(item) }
        }
    }
}
