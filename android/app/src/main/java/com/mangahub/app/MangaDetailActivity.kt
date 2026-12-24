package com.mangahub.app

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class MangaDetailActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val prefs by lazy { getSharedPreferences("mangahub_v3_prefs", MODE_PRIVATE) }

    private lateinit var sourceId: String
    private lateinit var mangaId: String
    private var currentManga: MangaItem? = null
    private var chapters: List<MangaChapter> = emptyList()

    private lateinit var detailCover: ImageView
    private lateinit var detailTitle: TextView
    private lateinit var detailMeta: TextView
    private lateinit var detailTags: TextView
    private lateinit var detailDesc: TextView
    private lateinit var detailProgress: ProgressBar
    private lateinit var chaptersHeader: TextView
    private lateinit var bookmarkBtn: Button
    private lateinit var chapterAdapter: ChapterAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_manga_detail)

        sourceId = intent.getStringExtra("source_id") ?: "mangadex"
        mangaId = intent.getStringExtra("manga_id") ?: ""
        val initialTitle = intent.getStringExtra("title") ?: "Loading..."
        val initialCover = intent.getStringExtra("cover_url") ?: ""

        detailCover = findViewById(R.id.detailCover)
        detailTitle = findViewById(R.id.detailTitle)
        detailMeta = findViewById(R.id.detailMeta)
        detailTags = findViewById(R.id.detailTags)
        detailDesc = findViewById(R.id.detailDesc)
        detailProgress = findViewById(R.id.detailProgress)
        chaptersHeader = findViewById(R.id.chaptersHeader)
        bookmarkBtn = findViewById(R.id.detailBookmarkBtn)

        detailTitle.text = initialTitle
        if (initialCover.isNotBlank()) detailCover.load(initialCover)

        findViewById<Button>(R.id.detailBackBtn).setOnClickListener { finish() }

        chapterAdapter = ChapterAdapter { position -> openReader(position) }
        findViewById<RecyclerView>(R.id.chaptersRecyclerView).apply {
            layoutManager = LinearLayoutManager(this@MangaDetailActivity)
            adapter = chapterAdapter
        }

        bookmarkBtn.setOnClickListener { toggleBookmark() }
        updateBookmarkButton()
        loadDetails()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun loadDetails() {
        detailProgress.visibility = View.VISIBLE
        val pluginsJson = prefs.getString("plugins_json", "[]") ?: "[]"
        val localDir = File(filesDir, "local_manga").absolutePath

        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                RustBridge.getMangaDetails(sourceId, mangaId, pluginsJson, localDir)
            }
            detailProgress.visibility = View.GONE
            val obj = JSONObject(raw)
            if (!obj.optBoolean("ok", false)) {
                Toast.makeText(
                    this@MangaDetailActivity,
                    obj.optString("error", "Failed to load details"),
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }
            val data = obj.getJSONObject("data")
            val m = data.getJSONObject("manga")
            val manga = MangaItem(
                id = m.optString("id"),
                sourceId = m.optString("source_id"),
                title = m.optString("title"),
                coverUrl = m.optString("cover_url"),
                status = m.optString("status"),
                rating = m.optString("rating"),
                description = m.optString("description")
            )
            currentManga = manga
            detailTitle.text = manga.title
            detailMeta.text = "${manga.status.replaceFirstChar { it.uppercase() }} • ${manga.rating}"
            detailDesc.text = manga.description.ifBlank { "No description available." }
            if (manga.coverUrl.isNotBlank()) detailCover.load(manga.coverUrl)

            val tagsArr = data.optJSONArray("tags") ?: JSONArray()
            val tags = (0 until tagsArr.length()).map { tagsArr.optString(it) }
            detailTags.text = tags.take(6).joinToString(" • ")

            val chArr = data.optJSONArray("chapters") ?: JSONArray()
            val list = mutableListOf<MangaChapter>()
            for (i in 0 until chArr.length()) {
                val c = chArr.getJSONObject(i)
                list.add(
                    MangaChapter(
                        id = c.optString("id"),
                        title = c.optString("title"),
                        chapterNum = c.optString("chapter_num"),
                        volume = c.optString("volume"),
                        scanlator = c.optString("scanlator"),
                        date = c.optString("date")
                    )
                )
            }
            chapters = list
            chaptersHeader.text = "CHAPTERS (${list.size})"
            chapterAdapter.submit(list)
            updateBookmarkButton()
        }
    }

    private fun openReader(index: Int) {
        val chapterIds = ArrayList(chapters.map { it.id })
        val chapterTitles = ArrayList(chapters.map { it.title })
        val intent = Intent(this, ReaderActivity::class.java).apply {
            putExtra("source_id", sourceId)
            putStringArrayListExtra("chapter_ids", chapterIds)
            putStringArrayListExtra("chapter_titles", chapterTitles)
            putExtra("chapter_index", index)
        }
        startActivity(intent)
    }

    private fun isBookmarked(): Boolean {
        val arr = JSONArray(prefs.getString("library_json", "[]") ?: "[]")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("id") == mangaId && o.optString("source_id") == sourceId) return true
        }
        return false
    }

    private fun updateBookmarkButton() {
        bookmarkBtn.text = if (isBookmarked()) "★ Saved" else "☆ Bookmark"
    }

    private fun toggleBookmark() {
        val manga = currentManga ?: return
        val arr = JSONArray(prefs.getString("library_json", "[]") ?: "[]")
        val next = JSONArray()
        var removed = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("id") == manga.id && o.optString("source_id") == manga.sourceId) {
                removed = true
            } else {
                next.put(o)
            }
        }
        if (!removed) {
            next.put(JSONObject().apply {
                put("id", manga.id)
                put("source_id", manga.sourceId)
                put("title", manga.title)
                put("cover_url", manga.coverUrl)
                put("status", manga.status)
                put("rating", manga.rating)
                put("description", manga.description)
            })
        }
        prefs.edit().putString("library_json", next.toString()).apply()
        updateBookmarkButton()
        Toast.makeText(this, if (removed) "Removed from Library" else "Added to Library", Toast.LENGTH_SHORT).show()
    }
}
