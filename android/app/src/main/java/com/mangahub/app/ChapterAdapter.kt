package com.mangahub.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

class ChapterAdapter(
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<ChapterAdapter.Holder>() {

    private var items: List<MangaChapter> = emptyList()

    fun submit(newItems: List<MangaChapter>) {
        items = newItems
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_chapter, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val ch = items[position]
        holder.title.text = ch.title
        val parts = listOfNotNull(
            ch.scanlator.takeIf { it.isNotBlank() },
            ch.date.takeIf { it.isNotBlank() }
        )
        holder.sub.text = parts.joinToString(" • ")
        holder.itemView.setOnClickListener { onClick(position) }
    }

    override fun getItemCount(): Int = items.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val title: TextView = view.findViewById(R.id.chapterTitle)
        val sub: TextView = view.findViewById(R.id.chapterSub)
    }
}
