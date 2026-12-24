package com.mangahub.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val prefs by lazy { getSharedPreferences("mangahub_v3_prefs", MODE_PRIVATE) }

    private lateinit var browseTab: View
    private lateinit var libraryTab: View
    private lateinit var pluginsTab: View
    private lateinit var bottomNav: BottomNavigationView

    private lateinit var browseStatusText: TextView
    private lateinit var sourceChipGroup: ChipGroup
    private lateinit var browseSearchInput: EditText
    private lateinit var browseProgress: ProgressBar
    private lateinit var libraryEmptyText: TextView
    private lateinit var pluginsListView: ListView

    private lateinit var browseAdapter: MangaGridAdapter
    private lateinit var libraryAdapter: MangaGridAdapter

    private var sources: List<SourceInfo> = emptyList()
    private var activeSourceId: String = "mangadex"
    private var currentPage: Int = 0
    private val loadedManga = mutableListOf<MangaItem>()

    private val pickCbzLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) importCbzFile(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        browseTab = findViewById(R.id.browseTab)
        libraryTab = findViewById(R.id.libraryTab)
        pluginsTab = findViewById(R.id.pluginsTab)
        bottomNav = findViewById(R.id.bottomNav)

        browseStatusText = findViewById(R.id.browseStatusText)
        sourceChipGroup = findViewById(R.id.sourceChipGroup)
        browseSearchInput = findViewById(R.id.browseSearchInput)
        browseProgress = findViewById(R.id.browseProgress)
        libraryEmptyText = findViewById(R.id.libraryEmptyText)
        pluginsListView = findViewById(R.id.pluginsListView)

        browseAdapter = MangaGridAdapter { openDetail(it) }
        libraryAdapter = MangaGridAdapter { openDetail(it) }

        findViewById<RecyclerView>(R.id.mangaGridRecyclerView).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 3)
            adapter = browseAdapter
        }
        findViewById<RecyclerView>(R.id.libraryGridRecyclerView).apply {
            layoutManager = GridLayoutManager(this@MainActivity, 3)
            adapter = libraryAdapter
        }

        setupControls()
        setupBottomNav()
        reloadSourcesAndFetch()
    }

    override fun onResume() {
        super.onResume()
        refreshLibrary()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun localMangaDir(): File {
        val d = File(filesDir, "local_manga")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            browseTab.visibility = if (item.itemId == R.id.nav_browse) View.VISIBLE else View.GONE
            libraryTab.visibility = if (item.itemId == R.id.nav_library) View.VISIBLE else View.GONE
            pluginsTab.visibility = if (item.itemId == R.id.nav_plugins) View.VISIBLE else View.GONE
            if (item.itemId == R.id.nav_library) refreshLibrary()
            if (item.itemId == R.id.nav_plugins) refreshPluginsList()
            true
        }
    }

    private fun setupControls() {
        findViewById<Button>(R.id.browseSearchButton).setOnClickListener {
            currentPage = 0
            loadedManga.clear()
            fetchMangaList(reset = true)
        }
        browseSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                currentPage = 0
                loadedManga.clear()
                fetchMangaList(reset = true)
                true
            } else {
                false
            }
        }
        findViewById<Button>(R.id.btnLoadMore).setOnClickListener {
            currentPage += 1
            fetchMangaList(reset = false)
        }

        findViewById<Button>(R.id.btnImportCbz).setOnClickListener {
            pickCbzLauncher.launch(arrayOf("application/zip", "application/x-cbz", "application/octet-stream", "*/*"))
        }
        findViewById<Button>(R.id.btnAddPlugin).setOnClickListener { showAddPluginDialog() }
        findViewById<Button>(R.id.btnCopyTemplate).setOnClickListener {
            val tpl = RustBridge.samplePluginJson()
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Plugin Template", tpl))
            Toast.makeText(this, "Copied JSON plugin template!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun reloadSourcesAndFetch() {
        val pluginsJson = prefs.getString("plugins_json", "[]") ?: "[]"
        val raw = RustBridge.listSources(pluginsJson, localMangaDir().absolutePath)
        val obj = JSONObject(raw)
        val arr = obj.optJSONArray("data") ?: JSONArray()

        val list = mutableListOf<SourceInfo>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            list.add(
                SourceInfo(
                    id = s.optString("id"),
                    name = s.optString("name"),
                    kind = s.optString("kind"),
                    baseUrl = s.optString("base_url"),
                    description = s.optString("description")
                )
            )
        }
        sources = list
        if (sources.none { it.id == activeSourceId }) {
            activeSourceId = sources.firstOrNull()?.id ?: "mangadex"
        }

        sourceChipGroup.removeAllViews()
        for (src in sources) {
            val chip = Chip(this).apply {
                text = src.name
                isCheckable = true
                isChecked = (src.id == activeSourceId)
                setOnClickListener {
                    activeSourceId = src.id
                    currentPage = 0
                    loadedManga.clear()
                    fetchMangaList(reset = true)
                }
            }
            sourceChipGroup.addView(chip)
        }

        currentPage = 0
        loadedManga.clear()
        fetchMangaList(reset = true)
    }

    private fun fetchMangaList(reset: Boolean) {
        val query = browseSearchInput.text.toString()
        val pluginsJson = prefs.getString("plugins_json", "[]") ?: "[]"
        val localDir = localMangaDir().absolutePath

        browseProgress.visibility = View.VISIBLE
        browseStatusText.text = "Loading from $activeSourceId (Rust)..."

        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                RustBridge.getMangaList(activeSourceId, currentPage, query, pluginsJson, localDir)
            }
            browseProgress.visibility = View.GONE
            val obj = JSONObject(raw)
            if (!obj.optBoolean("ok", false)) {
                val err = obj.optString("error", "Failed to load manga")
                browseStatusText.text = "Error: $err"
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
                return@launch
            }
            val arr = obj.optJSONArray("data") ?: JSONArray()
            if (reset) loadedManga.clear()
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                loadedManga.add(
                    MangaItem(
                        id = m.optString("id"),
                        sourceId = m.optString("source_id"),
                        title = m.optString("title"),
                        coverUrl = m.optString("cover_url"),
                        status = m.optString("status"),
                        rating = m.optString("rating"),
                        description = m.optString("description")
                    )
                )
            }
            browseAdapter.submit(loadedManga.toList())
            browseStatusText.text = "${loadedManga.size} titles • $activeSourceId"
        }
    }

    private fun openDetail(item: MangaItem) {
        val intent = Intent(this, MangaDetailActivity::class.java).apply {
            putExtra("source_id", item.sourceId)
            putExtra("manga_id", item.id)
            putExtra("title", item.title)
            putExtra("cover_url", item.coverUrl)
        }
        startActivity(intent)
    }

    private fun refreshLibrary() {
        val arr = JSONArray(prefs.getString("library_json", "[]") ?: "[]")
        val list = mutableListOf<MangaItem>()
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            list.add(
                MangaItem(
                    id = m.optString("id"),
                    sourceId = m.optString("source_id"),
                    title = m.optString("title"),
                    coverUrl = m.optString("cover_url"),
                    status = m.optString("status"),
                    rating = m.optString("rating"),
                    description = m.optString("description")
                )
            )
        }
        libraryEmptyText.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        libraryAdapter.submit(list)
    }

    private fun importCbzFile(uri: Uri) {
        var displayName = "imported_${System.currentTimeMillis()}.cbz"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                displayName = cursor.getString(idx) ?: displayName
            }
        }
        if (!displayName.lowercase().endsWith(".cbz") && !displayName.lowercase().endsWith(".zip")) {
            displayName += ".cbz"
        }
        val dest = File(localMangaDir(), displayName)
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            }
            Toast.makeText(this, "Imported $displayName!", Toast.LENGTH_SHORT).show()
            activeSourceId = "local_cbz"
            reloadSourcesAndFetch()
        } catch (e: Exception) {
            Toast.makeText(this, "Import failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun showAddPluginDialog() {
        val input = EditText(this).apply {
            hint = "Paste JSON plugin config here"
            minLines = 8
            setText(RustBridge.samplePluginJson())
        }
        AlertDialog.Builder(this)
            .setTitle("Install JSON Site Plugin")
            .setView(input)
            .setPositiveButton("Install") { _, _ ->
                val raw = input.text.toString().trim()
                val check = JSONObject(RustBridge.validatePluginJson(raw))
                if (!check.optBoolean("ok", false)) {
                    Toast.makeText(this, check.optString("error", "Invalid JSON"), Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val validCfg = check.getJSONObject("data")
                val arr = JSONArray(prefs.getString("plugins_json", "[]") ?: "[]")
                val next = JSONArray()
                for (i in 0 until arr.length()) {
                    val existing = arr.getJSONObject(i)
                    if (existing.optString("id") != validCfg.optString("id")) {
                        next.put(existing)
                    }
                }
                next.put(validCfg)
                prefs.edit().putString("plugins_json", next.toString()).apply()
                refreshPluginsList()
                reloadSourcesAndFetch()
                Toast.makeText(this, "Installed plugin: ${validCfg.optString("name")}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun refreshPluginsList() {
        val arr = JSONArray(prefs.getString("plugins_json", "[]") ?: "[]")
        val labels = mutableListOf<String>()
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            labels.add("${o.optString("name")} (${o.optString("id")})\n${o.optString("base_url")}")
            ids.add(o.optString("id"))
        }
        pluginsListView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        pluginsListView.setOnItemClickListener { _, _, pos, _ ->
            val targetId = ids[pos]
            AlertDialog.Builder(this)
                .setTitle("Remove Plugin?")
                .setMessage("Remove plugin '$targetId'?")
                .setPositiveButton("Remove") { _, _ ->
                    val next = JSONArray()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        if (o.optString("id") != targetId) next.put(o)
                    }
                    prefs.edit().putString("plugins_json", next.toString()).apply()
                    refreshPluginsList()
                    reloadSourcesAndFetch()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }
}
