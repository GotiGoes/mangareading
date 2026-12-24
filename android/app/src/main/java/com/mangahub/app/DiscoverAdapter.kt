package com.mangahub.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load

data class DiscoverManga(
    val malId: Long,
    val title: String,
    val imageUrl: String,
    val score: String,
    val chapters: String,
    val status: String,
    val synopsis: String,
    val url: String
)

class DiscoverAdapter(
    private val onSelect: (DiscoverManga) -> Unit
) : RecyclerView.Adapter<DiscoverAdapter.Holder>() {

    private var items: List<DiscoverManga> = emptyList()

    fun submit(newItems: List<DiscoverManga>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_discover, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.score.text = item.score
        holder.chapters.text = item.chapters
        holder.synopsis.text = item.synopsis
        if (item.imageUrl.isNotBlank()) {
            holder.cover.load(item.imageUrl) {
                crossfade(true)
            }
        }
        holder.itemView.setOnClickListener { onSelect(item) }
    }

    override fun getItemCount(): Int = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val cover: ImageView = view.findViewById(R.id.mangaCover)
        val title: TextView = view.findViewById(R.id.mangaTitle)
        val score: TextView = view.findViewById(R.id.mangaScore)
        val chapters: TextView = view.findViewById(R.id.mangaChapters)
        val synopsis: TextView = view.findViewById(R.id.mangaSynopsis)
    }
}
