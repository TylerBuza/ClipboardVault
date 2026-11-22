package com.tyler.clipboardvault

import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.tyler.clipboardvault.databinding.ItemClipBinding

class ClipAdapter(
    private val onCopy: (ClipItem) -> Unit,
    private val onEdit: (ClipItem) -> Unit,
    private val onTogglePin: (ClipItem) -> Unit,
    private val onDelete: (ClipItem) -> Unit
) : ListAdapter<ClipItem, ClipAdapter.VH>(DIFF) {

    inner class VH(val b: ItemClipBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemClipBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
        if (item.isImage) {
            holder.b.clipText.visibility = View.GONE
            holder.b.clipImage.visibility = View.VISIBLE
            holder.b.clipImage.setImageBitmap(ImageUtil.decodeSampled(item.imagePath, 1000, 500))
        } else {
            holder.b.clipImage.visibility = View.GONE
            holder.b.clipImage.setImageDrawable(null)
            holder.b.clipText.visibility = View.VISIBLE
            holder.b.clipText.text = item.text
        }
        holder.b.clipTime.text = DateUtils.getRelativeTimeSpanString(
            item.timestamp,
            System.currentTimeMillis(),
            DateUtils.MINUTE_IN_MILLIS
        )
        holder.b.pinButton.setImageResource(
            if (item.pinned) R.drawable.ic_pin_filled else R.drawable.ic_pin
        )
        holder.b.root.setOnClickListener { onCopy(item) }
        holder.b.editButton.visibility = if (item.isImage) View.GONE else View.VISIBLE
        holder.b.editButton.setOnClickListener { onEdit(item) }
        holder.b.pinButton.setOnClickListener { onTogglePin(item) }
        holder.b.deleteButton.setOnClickListener { onDelete(item) }
    }

    companion object {
        private val DIFF = object : DiffUtil.ItemCallback<ClipItem>() {
            override fun areItemsTheSame(a: ClipItem, b: ClipItem) = a.id == b.id
            override fun areContentsTheSame(a: ClipItem, b: ClipItem) = a == b
        }
    }
}
