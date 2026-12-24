package com.mangahub.app

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ReaderActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val prefs by lazy { getSharedPreferences("mangahub_v3_prefs", MODE_PRIVATE) }

    private lateinit var sourceId: String
    private var chapterIds: List<String> = emptyList()
    private var chapterTitles: List<String> = emptyList()
    private var currentChapterIndex: Int = 0

    private lateinit var recyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var topHud: View
    private lateinit var bottomHud: View
    private lateinit var dimOverlay: View
    private lateinit var titleText: TextView
    private lateinit var pageCounter: TextView
    private lateinit var modeBtn: Button
    private lateinit var dimBtn: Button

    private lateinit var pageAdapter: ReaderPageAdapter
    private var snapHelper: PagerSnapHelper? = null
    private var pages: List<MangaPage> = emptyList()
    private var hudVisible: Boolean = true
    private var pagedMode: Boolean = false
    private var dimEnabled: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reader)

        sourceId = intent.getStringExtra("source_id") ?: "mangadex"
        chapterIds = intent.getStringArrayListExtra("chapter_ids") ?: emptyList()
        chapterTitles = intent.getStringArrayListExtra("chapter_titles") ?: emptyList()
        currentChapterIndex = intent.getIntExtra("chapter_index", 0)

        recyclerView = findViewById(R.id.readerRecyclerView)
        progressBar = findViewById(R.id.readerProgress)
        topHud = findViewById(R.id.readerTopHud)
        bottomHud = findViewById(R.id.readerBottomHud)
        dimOverlay = findViewById(R.id.readerDimOverlay)
        titleText = findViewById(R.id.readerTitleText)
        pageCounter = findViewById(R.id.readerPageCounter)
        modeBtn = findViewById(R.id.readerModeBtn)
        dimBtn = findViewById(R.id.readerDimBtn)

        pageAdapter = ReaderPageAdapter { toggleHud() }
        recyclerView.adapter = pageAdapter
        applyReaderLayout()

        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as? LinearLayoutManager ?: return
                val pos = lm.findFirstVisibleItemPosition()
                if (pos >= 0 && pages.isNotEmpty()) {
                    pageCounter.text = "Page ${pos + 1} / ${pages.size}"
                }
            }
        })

        findViewById<Button>(R.id.readerBackBtn).setOnClickListener { finish() }

        modeBtn.setOnClickListener {
            pagedMode = !pagedMode
            modeBtn.text = if (pagedMode) "Paged" else "Webtoon"
            applyReaderLayout()
            pageAdapter.submit(pages, pagedMode)
        }

        dimBtn.setOnClickListener {
            dimEnabled = !dimEnabled
            dimOverlay.visibility = if (dimEnabled) View.VISIBLE else View.GONE
            dimBtn.text = if (dimEnabled) "Bright" else "Dim"
        }

        // Chapters are ordered newest-first (index 0 = latest), so Prev Ch = index + 1, Next Ch = index - 1
        findViewById<Button>(R.id.readerPrevChBtn).setOnClickListener {
            if (currentChapterIndex + 1 < chapterIds.size) {
                currentChapterIndex += 1
                loadChapter()
            } else {
                Toast.makeText(this, "First chapter reached", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<Button>(R.id.readerNextChBtn).setOnClickListener {
            if (currentChapterIndex - 1 >= 0) {
                currentChapterIndex -= 1
                loadChapter()
            } else {
                Toast.makeText(this, "Latest chapter reached", Toast.LENGTH_SHORT).show()
            }
        }

        loadChapter()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun applyReaderLayout() {
        snapHelper?.attachToRecyclerView(null)
        snapHelper = null
        if (pagedMode) {
            recyclerView.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
            snapHelper = PagerSnapHelper().also { it.attachToRecyclerView(recyclerView) }
        } else {
            recyclerView.layoutManager =
                LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        }
    }

    private fun toggleHud() {
        hudVisible = !hudVisible
        topHud.visibility = if (hudVisible) View.VISIBLE else View.GONE
        bottomHud.visibility = if (hudVisible) View.VISIBLE else View.GONE
    }

    private fun loadChapter() {
        if (currentChapterIndex !in chapterIds.indices) return
        val chapterId = chapterIds[currentChapterIndex]
        titleText.text = chapterTitles.getOrElse(currentChapterIndex) { "Chapter" }
        pageCounter.text = "Loading pages..."
        progressBar.visibility = View.VISIBLE

        val pluginsJson = prefs.getString("plugins_json", "[]") ?: "[]"
        val localDir = File(filesDir, "local_manga").absolutePath
        val cacheDirPath = cacheDir.absolutePath

        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                RustBridge.getChapterPages(sourceId, chapterId, pluginsJson, localDir, cacheDirPath)
            }
            progressBar.visibility = View.GONE
            val obj = JSONObject(raw)
            if (!obj.optBoolean("ok", false)) {
                val err = obj.optString("error", "Failed to load pages")
                pageCounter.text = "Error"
                Toast.makeText(this@ReaderActivity, err, Toast.LENGTH_LONG).show()
                return@launch
            }
            val arr = obj.optJSONArray("data") ?: JSONArray()
            val list = mutableListOf<MangaPage>()
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                list.add(
                    MangaPage(
                        index = p.optInt("index"),
                        imageUrl = p.optString("image_url"),
                        referer = p.optString("referer").takeIf { it.isNotBlank() && it != "null" }
                    )
                )
            }
            pages = list
            pageAdapter.submit(list, pagedMode)
            recyclerView.scrollToPosition(0)
            pageCounter.text = if (list.isEmpty()) "No pages" else "Page 1 / ${list.size}"
        }
    }
}
