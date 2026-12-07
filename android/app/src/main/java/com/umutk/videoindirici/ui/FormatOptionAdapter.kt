package com.umutk.videoindirici.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.umutk.videoindirici.R
import com.umutk.videoindirici.databinding.ItemFormatOptionBinding
import com.umutk.videoindirici.model.FormatOption

class FormatOptionAdapter(
    private val onSelect: (FormatOption) -> Unit
) : RecyclerView.Adapter<FormatOptionAdapter.FormatViewHolder>() {

    private val items = mutableListOf<FormatOption>()
    private var selectedId: String? = null

    fun submitList(newItems: List<FormatOption>, preselectedId: String? = null) {
        items.clear()
        items.addAll(newItems)
        selectedId = preselectedId ?: newItems.firstOrNull()?.id
        notifyDataSetChanged()
    }

    fun getSelectedOption(): FormatOption? {
        return items.firstOrNull { it.id == selectedId } ?: items.firstOrNull()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FormatViewHolder {
        val binding = ItemFormatOptionBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return FormatViewHolder(binding)
    }

    override fun onBindViewHolder(holder: FormatViewHolder, position: Int) {
        val item = items[position]
        holder.bind(item, item.id == selectedId)
    }

    override fun getItemCount(): Int = items.size

    inner class FormatViewHolder(
        private val binding: ItemFormatOptionBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(option: FormatOption, isSelected: Boolean) {
            val ctx = binding.root.context
            binding.tvFormatTitle.text = option.title
            binding.tvFormatSubtitle.text = option.subtitle

            binding.ivFormatIcon.setImageResource(
                if (option.isAudio) R.drawable.ic_audio_24 else R.drawable.ic_video_24
            )
            binding.ivCheckBadge.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE

            val strokeColor = if (isSelected) {
                ContextCompat.getColor(ctx, R.color.text_primary)
            } else {
                ContextCompat.getColor(ctx, R.color.card_stroke)
            }
            val bgColor = if (isSelected) {
                ContextCompat.getColor(ctx, R.color.surface_subtle)
            } else {
                ContextCompat.getColor(ctx, R.color.surface_card)
            }
            val strokePx = if (isSelected) {
                (1.5f * ctx.resources.displayMetrics.density).toInt()
            } else {
                (1f * ctx.resources.displayMetrics.density).toInt()
            }
            binding.cardFormat.strokeColor = strokeColor
            binding.cardFormat.strokeWidth = strokePx
            binding.cardFormat.setCardBackgroundColor(bgColor)

            binding.root.setOnClickListener {
                val previous = selectedId
                selectedId = option.id
                if (previous != option.id) {
                    notifyDataSetChanged()
                }
                onSelect(option)
            }
        }
    }
}
