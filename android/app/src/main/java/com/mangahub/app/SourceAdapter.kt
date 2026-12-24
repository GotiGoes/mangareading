package com.mangahub.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

data class MangaSource(
    val name: String,
    val url: String,
    val category: String,
    val description: String
)

class SourceAdapter(
    private val onOpen: (MangaSource) -> Unit,
    private val onLongPress: (MangaSource) -> Unit,
    private val onToggleFavorite: (MangaSource) -> Unit
) : RecyclerView.Adapter<SourceAdapter.Holder>() {

    private var items: List<MangaSource> = emptyList()
    private var favorites: Set<String> = emptySet()
    private var resumeMap: Map<String, String> = emptyMap()

    fun submit(
        newItems: List<MangaSource>,
        favUrls: Set<String>,
        lastVisitedByRoot: Map<String, String>
    ) {
        items = newItems
        favorites = favUrls
        resumeMap = lastVisitedByRoot
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_source, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        val initial = item.name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "M"
        holder.avatar.text = initial
        holder.name.text = item.name
        holder.desc.text = item.description.ifBlank { item.url }
        holder.category.text = item.category
        holder.bookmarkBtn.text = if (favorites.contains(item.url)) "★" else "☆"
        val hasResume = resumeMap.containsKey(item.url) && resumeMap[item.url] != item.url
        holder.resumeBadge.visibility = if (hasResume) View.VISIBLE else View.GONE

        holder.itemView.setOnClickListener { onOpen(item) }
        holder.itemView.setOnLongClickListener {
            onLongPress(item)
            true
        }
        holder.bookmarkBtn.setOnClickListener { onToggleFavorite(item) }
    }

    override fun getItemCount(): Int = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val avatar: TextView = view.findViewById(R.id.sourceAvatar)
        val name: TextView = view.findViewById(R.id.sourceName)
        val desc: TextView = view.findViewById(R.id.sourceDesc)
        val category: TextView = view.findViewById(R.id.sourceCategory)
        val resumeBadge: TextView = view.findViewById(R.id.sourceResumeBadge)
        val bookmarkBtn: Button = view.findViewById(R.id.bookmarkBtn)
    }
}
