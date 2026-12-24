package com.mangahub.app

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.RecyclerView
import coil.load

class ReaderPageAdapter(
    private val onTapPage: () -> Unit
) : RecyclerView.Adapter<ReaderPageAdapter.Holder>() {

    private var pages: List<MangaPage> = emptyList()
    private var pagedMode: Boolean = false

    fun submit(newPages: List<MangaPage>, isPaged: Boolean) {
        pages = newPages
        pagedMode = isPaged
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_reader_page, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val page = pages[position]
        val lp = holder.itemView.layoutParams
        lp.height = if (pagedMode) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        holder.itemView.layoutParams = lp

        val imgLp = holder.image.layoutParams
        imgLp.height = if (pagedMode) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
        holder.image.layoutParams = imgLp

        holder.image.load(page.imageUrl) {
            if (!page.referer.isNullOrBlank()) {
                addHeader("Referer", page.referer)
            }
            addHeader("User-Agent", "MangaHub-Rust-Android/3.0")
        }
        holder.itemView.setOnClickListener { onTapPage() }
    }

    override fun getItemCount(): Int = pages.size

    class Holder(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.pageImage)
    }
}
