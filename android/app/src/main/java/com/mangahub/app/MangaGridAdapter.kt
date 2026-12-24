package com.mangahub.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

class MangaGridAdapter(
    private val onClick: (MangaItem) -> Unit
) : RecyclerView.Adapter<MangaGridAdapter.Holder>() {

    private var items: List<MangaItem> = emptyList()

    fun submit(newItems: List<MangaItem>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_manga_card, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.badge.text = item.status.replaceFirstChar { it.uppercase() }
        if (item.coverUrl.isNotBlank()) {
            holder.cover.load(item.coverUrl) {
                crossfade(true)
            }
        } else {
            holder.cover.setImageDrawable(null)
        }
        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.cardCover)
        val badge: TextView = view.findViewById(R.id.cardBadge)
        val title: TextView = view.findViewById(R.id.cardTitle)
    }
}
