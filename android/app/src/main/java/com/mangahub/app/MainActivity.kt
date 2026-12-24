package com.mangahub.app

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.net.URLEncoder

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs by lazy { getSharedPreferences("mangahub_prefs", MODE_PRIVATE) }

    private lateinit var mainShell: View
    private lateinit var sourcesTab: View
    private lateinit var discoverTab: View
    private lateinit var libraryTab: View
    private lateinit var bottomNav: BottomNavigationView

    private lateinit var webContainer: View
    private lateinit var webTopBar: View
    private lateinit var webBottomBar: View
    private lateinit var dimOverlay: View
    private lateinit var btnExitFullscreen: Button
    private lateinit var addSiteFab: FloatingActionButton

    private lateinit var directoryUrlInput: EditText
    private lateinit var fetchButton: Button
    private lateinit var openUrlDirectButton: Button
    private lateinit var searchInput: EditText
    private lateinit var categoryChipGroup: ChipGroup
    private lateinit var statusText: TextView

    private lateinit var discoverSearchInput: EditText
    private lateinit var discoverStatusText: TextView
    private lateinit var discoverProgress: ProgressBar

    private lateinit var historyListView: ListView
    private lateinit var webTitleText: TextView
    private lateinit var btnShield: Button
    private lateinit var btnDim: Button
    private lateinit var webView: WebView
    private lateinit var scannerWebView: WebView
    private lateinit var webProgress: ProgressBar

    private lateinit var adapter: SourceAdapter
    private lateinit var savedAdapter: SourceAdapter
    private lateinit var discoverAdapter: DiscoverAdapter

    private var allSourcesJson: String = "[]"
    private var selectedCategory: String = "All"
    private var currentSourceRootUrl: String = ""
    private var currentWebUrl: String = ""
    private var adBlockEnabled: Boolean = true
    private var dimEnabled: Boolean = false
    private var fullscreenEnabled: Boolean = false
    private var discoverLoadedOnce: Boolean = false
    private var pendingScanUrl: String? = null
    private var pendingScanRunnable: Runnable? = null

    private val jsCaptureHook = "(function(){" +
        "if(window.__mhHooked)return;window.__mhHooked=true;window.__mhCaptured=[];" +
        "function tryAdd(txt){try{var d=JSON.parse(txt);if(d&&typeof d==='object'){window.__mhCaptured.push(d);}}catch(e){}}" +
        "var origFetch=window.fetch;" +
        "if(origFetch){window.fetch=function(){return origFetch.apply(this,arguments).then(function(r){try{r.clone().text().then(tryAdd);}catch(e){}return r;});};}" +
        "var origOpen=XMLHttpRequest.prototype.open;var origSend=XMLHttpRequest.prototype.send;" +
        "XMLHttpRequest.prototype.open=function(){return origOpen.apply(this,arguments);};" +
        "XMLHttpRequest.prototype.send=function(){this.addEventListener('load',function(){try{if(this.responseText)tryAdd(this.responseText);}catch(e){}});return origSend.apply(this,arguments);};" +
        "})();"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        mainShell = findViewById(R.id.mainShell)
        sourcesTab = findViewById(R.id.sourcesTab)
        discoverTab = findViewById(R.id.discoverTab)
        libraryTab = findViewById(R.id.libraryTab)
        bottomNav = findViewById(R.id.bottomNav)

        webContainer = findViewById(R.id.webContainer)
        webTopBar = findViewById(R.id.webTopBar)
        webBottomBar = findViewById(R.id.webBottomBar)
        dimOverlay = findViewById(R.id.dimOverlay)
        btnExitFullscreen = findViewById(R.id.btnExitFullscreen)
        addSiteFab = findViewById(R.id.addSiteFab)

        directoryUrlInput = findViewById(R.id.directoryUrlInput)
        fetchButton = findViewById(R.id.fetchButton)
        openUrlDirectButton = findViewById(R.id.openUrlDirectButton)
        searchInput = findViewById(R.id.searchInput)
        categoryChipGroup = findViewById(R.id.categoryChipGroup)
        statusText = findViewById(R.id.statusText)

        discoverSearchInput = findViewById(R.id.discoverSearchInput)
        discoverStatusText = findViewById(R.id.discoverStatusText)
        discoverProgress = findViewById(R.id.discoverProgress)
        historyListView = findViewById(R.id.historyListView)

        webTitleText = findViewById(R.id.webTitleText)
        btnShield = findViewById(R.id.btnShield)
        btnDim = findViewById(R.id.btnDim)
        webView = findViewById(R.id.siteWebView)
        scannerWebView = findViewById(R.id.scannerWebView)
        webProgress = findViewById(R.id.webProgress)

        adBlockEnabled = prefs.getBoolean("ad_block_enabled", true)

        adapter = SourceAdapter(
            onOpen = { source -> openSource(source) },
            onLongPress = { source -> showSourceOptionsDialog(source) },
            onToggleFavorite = { source -> toggleFavorite(source.url) }
        )
        savedAdapter = SourceAdapter(
            onOpen = { source -> openSource(source) },
            onLongPress = { source -> showSourceOptionsDialog(source) },
            onToggleFavorite = { source -> toggleFavorite(source.url) }
        )
        discoverAdapter = DiscoverAdapter { manga -> showMangaDetailDialog(manga) }

        findViewById<RecyclerView>(R.id.sourcesRecyclerView).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.adapter
        }
        findViewById<RecyclerView>(R.id.savedSourcesRecyclerView).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.savedAdapter
        }
        findViewById<RecyclerView>(R.id.discoverRecyclerView).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            adapter = this@MainActivity.discoverAdapter
        }

        setupWebView()
        setupScannerWebView()
        setupControls()
        setupBottomNav()

        directoryUrlInput.setText(prefs.getString("last_directory_url", ""))

        val defaults = RustBridge.defaultSources()
        val cached = prefs.getString("cached_sources_json", null)
        allSourcesJson = if (cached.isNullOrBlank()) {
            defaults
        } else {
            val merged = JSONObject(RustBridge.mergeSources(defaults, cached))
            merged.optJSONArray("sources")?.toString() ?: defaults
        }
        prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
        refreshList()
        refreshLibrary()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webContainer.visibility == View.VISIBLE) {
                    if (fullscreenEnabled) {
                        setFullscreen(false)
                    } else if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        closeWebView()
                    }
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onDestroy() {
        pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
        scope.cancel()
        webView.destroy()
        scannerWebView.destroy()
        super.onDestroy()
    }

    private fun setupBottomNav() {
        bottomNav.setOnItemSelectedListener { item ->
            sourcesTab.visibility = if (item.itemId == R.id.nav_sources) View.VISIBLE else View.GONE
            discoverTab.visibility = if (item.itemId == R.id.nav_discover) View.VISIBLE else View.GONE
            libraryTab.visibility = if (item.itemId == R.id.nav_library) View.VISIBLE else View.GONE
            addSiteFab.visibility = if (item.itemId == R.id.nav_sources) View.VISIBLE else View.GONE

            if (item.itemId == R.id.nav_discover && !discoverLoadedOnce) {
                discoverLoadedOnce = true
                loadDiscoverManga("")
            } else if (item.itemId == R.id.nav_library) {
                refreshLibrary()
            }
            true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupScannerWebView() {
        scannerWebView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadsImagesAutomatically = false
            blockNetworkImage = true
        }
        scannerWebView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                view?.evaluateJavascript(jsCaptureHook, null)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(jsCaptureHook, null)
                val target = pendingScanUrl ?: return
                val actualUrl = url ?: target
                pendingScanRunnable?.let { mainHandler.removeCallbacks(it) }
                val r = Runnable {
                    if (pendingScanUrl == null) return@Runnable
                    pendingScanUrl = null
                    extractFromJsWebView(scannerWebView, actualUrl)
                }
                pendingScanRunnable = r
                mainHandler.postDelayed(r, 2600)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportMultipleWindows(false)
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                view?.evaluateJavascript(jsCaptureHook, null)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val reqUrl = request?.url?.toString() ?: return null
                if (adBlockEnabled && RustBridge.isBlockedUrl(reqUrl)) {
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val target = request?.url?.toString() ?: return false
                if (adBlockEnabled && RustBridge.isBlockedUrl(target)) {
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(jsCaptureHook, null)
                if (!url.isNullOrBlank()) {
                    currentWebUrl = url
                    val title = view?.title?.takeIf { it.isNotBlank() } ?: url
                    webTitleText.text = title
                    recordHistory(title, url)
                    if (currentSourceRootUrl.isNotBlank()) {
                        saveResumeUrl(currentSourceRootUrl, url)
                    }
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                webProgress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                webProgress.progress = newProgress
            }
        }

        updateShieldButton()
        btnShield.setOnClickListener {
            adBlockEnabled = !adBlockEnabled
            prefs.edit().putBoolean("ad_block_enabled", adBlockEnabled).apply()
            updateShieldButton()
            Toast.makeText(
                this,
                if (adBlockEnabled) "Ad & popup blocker ON" else "Ad & popup blocker OFF",
                Toast.LENGTH_SHORT
            ).show()
        }

        findViewById<Button>(R.id.btnSaveCurrentSite).setOnClickListener {
            saveCurrentWebViewSite()
        }

        btnDim.setOnClickListener {
            dimEnabled = !dimEnabled
            dimOverlay.visibility = if (dimEnabled) View.VISIBLE else View.GONE
            btnDim.text = if (dimEnabled) "Bright" else "Dim"
        }

        findViewById<Button>(R.id.btnFullscreen).setOnClickListener { setFullscreen(true) }
        btnExitFullscreen.setOnClickListener { setFullscreen(false) }

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack() else closeWebView()
        }
        findViewById<Button>(R.id.btnForward).setOnClickListener {
            if (webView.canGoForward()) webView.goForward()
        }
        findViewById<Button>(R.id.btnReload).setOnClickListener { webView.reload() }
        findViewById<Button>(R.id.btnImportPage).setOnClickListener {
            if (currentWebUrl.isBlank()) {
                Toast.makeText(this, "Wait for page to finish loading", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Scanning captured JSON & DOM...", Toast.LENGTH_SHORT).show()
                extractFromJsWebView(webView, currentWebUrl)
            }
        }
        findViewById<Button>(R.id.btnHome).setOnClickListener { closeWebView() }
        findViewById<Button>(R.id.btnExternal).setOnClickListener {
            if (currentWebUrl.isNotBlank()) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentWebUrl)))
            }
        }
    }

    private fun saveCurrentWebViewSite() {
        val url = currentWebUrl
        if (url.isBlank()) return
        val host = Uri.parse(url).host?.removePrefix("www.") ?: url
        val defaultName = webView.title?.takeIf { it.isNotBlank() && it.length <= 40 } ?: host
        val categories = arrayOf("Manga", "Anime", "Webtoon", "Custom")

        AlertDialog.Builder(this)
            .setTitle("Save \"$defaultName\" as...")
            .setItems(categories) { _, which ->
                val cat = categories[which]
                val incoming = JSONArray().apply {
                    put(JSONObject().apply {
                        put("name", defaultName)
                        put("url", url)
                        put("category", cat)
                        put("description", host)
                    })
                }
                val merged = JSONObject(RustBridge.mergeSources(allSourcesJson, incoming.toString()))
                allSourcesJson = merged.optJSONArray("sources")?.toString() ?: allSourcesJson
                prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                refreshList()
                Toast.makeText(this, "Saved to $cat sources!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateShieldButton() {
        btnShield.text = if (adBlockEnabled) "Shield" else "Shield:OFF"
    }

    private fun setFullscreen(enabled: Boolean) {
        fullscreenEnabled = enabled
        webTopBar.visibility = if (enabled) View.GONE else View.VISIBLE
        webBottomBar.visibility = if (enabled) View.GONE else View.VISIBLE
        btnExitFullscreen.visibility = if (enabled) View.VISIBLE else View.GONE
    }

    private fun setupControls() {
        fetchButton.setOnClickListener {
            val url = directoryUrlInput.text.toString().trim()
            if (url.isBlank()) {
                Toast.makeText(this, "Enter a directory URL first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val normalized = normalizeUrl(url)
            prefs.edit().putString("last_directory_url", normalized).apply()
            saveDirectoryBookmark(normalized)
            startSmartJsScan(normalized)
        }

        openUrlDirectButton.setOnClickListener {
            val raw = directoryUrlInput.text.toString().trim()
            if (raw.isBlank()) {
                Toast.makeText(this, "Enter a URL to open", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val url = normalizeUrl(raw)
            prefs.edit().putString("last_directory_url", url).apply()
            saveDirectoryBookmark(url)
            currentSourceRootUrl = ""
            openUrlInWebView(url)
        }

        findViewById<Button>(R.id.savedDirsButton).setOnClickListener { showSavedDirectoriesDialog() }

        findViewById<Button>(R.id.restoreDefaultsButton).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Sources")
                .setMessage("Restore the original starter sources? (Your bookmarks remain saved.)")
                .setPositiveButton("Reset") { _, _ ->
                    allSourcesJson = RustBridge.defaultSources()
                    prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                    statusText.text = "Restored starter sources"
                    refreshList()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        categoryChipGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val id = checkedIds.firstOrNull() ?: R.id.chipAll
            selectedCategory = when (id) {
                R.id.chipManga -> "Manga"
                R.id.chipAnime -> "Anime"
                R.id.chipOfficial -> "Official"
                R.id.chipWebtoon -> "Webtoon"
                R.id.chipDirectory -> "Directory"
                R.id.chipCustom -> "Custom"
                else -> "All"
            }
            refreshList()
        }

        findViewById<Button>(R.id.discoverSearchButton).setOnClickListener {
            loadDiscoverManga(discoverSearchInput.text.toString())
        }
        discoverSearchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                loadDiscoverManga(discoverSearchInput.text.toString())
                true
            } else {
                false
            }
        }

        findViewById<Button>(R.id.clearHistoryButton).setOnClickListener {
            prefs.edit().remove("reading_history_json").apply()
            refreshLibrary()
            Toast.makeText(this, "History cleared", Toast.LENGTH_SHORT).show()
        }

        addSiteFab.setOnClickListener { showAddOrEditSiteDialog(null) }
    }

    private fun normalizeUrl(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun startSmartJsScan(url: String) {
        statusText.text = "Capturing JSON & JS DOM..."
        fetchButton.isEnabled = false

        if (url.endsWith(".json", ignoreCase = true)) {
            scope.launch {
                val raw = withContext(Dispatchers.IO) { RustBridge.fetchSources(url) }
                fetchButton.isEnabled = true
                val obj = JSONObject(raw)
                if (obj.optBoolean("ok", false)) {
                    val candidates = parseSources((obj.optJSONArray("sources") ?: JSONArray()).toString())
                    statusText.text = "Found ${candidates.size} sites"
                    showSourcePickerDialog(candidates)
                } else {
                    statusText.text = obj.optString("error", "JSON scan failed")
                }
            }
            return
        }

        pendingScanUrl = url
        scannerWebView.loadUrl(url)
    }

    private fun extractFromJsWebView(targetWebView: WebView, pageUrl: String) {
        targetWebView.evaluateJavascript("JSON.stringify(window.__mhCaptured || [])") { capRaw ->
            val capturedJson = try {
                JSONTokener(capRaw).nextValue() as? String ?: "[]"
            } catch (_: Exception) {
                "[]"
            }
            targetWebView.evaluateJavascript("document.documentElement.outerHTML") { htmlRaw ->
                fetchButton.isEnabled = true
                val html = try {
                    JSONTokener(htmlRaw).nextValue() as? String ?: ""
                } catch (_: Exception) {
                    ""
                }
                scope.launch {
                    val extracted = withContext(Dispatchers.IO) {
                        RustBridge.extractFromCapturedAndHtml(capturedJson, html, pageUrl)
                    }
                    val obj = JSONObject(extracted)
                    if (obj.optBoolean("ok", false)) {
                        val arr = obj.optJSONArray("sources") ?: JSONArray()
                        val candidates = parseSources(arr.toString())
                        statusText.text = "Found ${candidates.size} sites — select ones to add"
                        showSourcePickerDialog(candidates)
                    } else {
                        val err = obj.optString("error", "No sites found")
                        statusText.text = "Tap 'Go', open any site, and tap '+ Save'"
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("No Links Extracted Yet")
                            .setMessage("$err\n\nTip: If this directory loads links lazily on click, open it in WebView, expand a row or open any site, and tap '+ Save' in the top bar!")
                            .setPositiveButton("Open in WebView") { _, _ ->
                                currentSourceRootUrl = ""
                                openUrlInWebView(pageUrl)
                            }
                            .setNegativeButton("Close", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun loadDiscoverManga(query: String) {
        discoverProgress.visibility = View.VISIBLE
        discoverStatusText.text = if (query.isBlank()) "Loading trending manga via Rust..." else "Searching \"$query\"..."
        scope.launch {
            val raw = withContext(Dispatchers.IO) { RustBridge.fetchDiscoverManga(query) }
            discoverProgress.visibility = View.GONE
            val obj = JSONObject(raw)
            if (obj.optBoolean("ok", false)) {
                val arr = obj.optJSONArray("items") ?: JSONArray()
                val items = mutableListOf<DiscoverManga>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    items.add(
                        DiscoverManga(
                            malId = o.optLong("mal_id"),
                            title = o.optString("title"),
                            imageUrl = o.optString("image_url"),
                            score = o.optString("score"),
                            chapters = o.optString("chapters"),
                            status = o.optString("status"),
                            synopsis = o.optString("synopsis"),
                            url = o.optString("url")
                        )
                    )
                }
                discoverAdapter.submit(items)
                discoverStatusText.text = "Showing ${items.size} titles (tap any to search on your sources)"
            } else {
                val err = obj.optString("error", "Failed to load")
                discoverStatusText.text = "API error: $err"
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun showMangaDetailDialog(manga: DiscoverManga) {
        AlertDialog.Builder(this)
            .setTitle(manga.title)
            .setMessage("${manga.score}  •  ${manga.chapters}  •  ${manga.status}\n\n${manga.synopsis}")
            .setPositiveButton("Search on a Source") { _, _ ->
                showPickSourceForTitleDialog(manga.title)
            }
            .setNeutralButton("Open MAL Info") { _, _ ->
                if (manga.url.isNotBlank()) {
                    currentSourceRootUrl = ""
                    openUrlInWebView(manga.url)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showPickSourceForTitleDialog(title: String) {
        val sources = parseSources(allSourcesJson)
        if (sources.isEmpty()) {
            Toast.makeText(this, "Add a source first", Toast.LENGTH_SHORT).show()
            return
        }
        val names = sources.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Read \"$title\" on...")
            .setItems(names) { _, which ->
                val src = sources[which]
                val encoded = URLEncoder.encode(title, "UTF-8")
                val host = Uri.parse(src.url).host ?: ""
                val searchUrl = "https://duckduckgo.com/?q=site:$host+$encoded"
                currentSourceRootUrl = src.url
                openUrlInWebView(searchUrl)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showSourcePickerDialog(candidates: List<MangaSource>) {
        if (candidates.isEmpty()) {
            Toast.makeText(this, "No sites found to pick", Toast.LENGTH_SHORT).show()
            return
        }

        val existingUrls = parseSources(allSourcesJson).map { it.url.lowercase() }.toSet()
        val selectedUrls = mutableSetOf<String>()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 20, 36, 8)
        }

        val filterInput = EditText(this).apply {
            hint = "Filter ${candidates.size} detected sites..."
            setSingleLine(true)
        }
        container.addView(filterInput)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val selectAllBtn = Button(this).apply { text = "Select Visible" }
        val clearAllBtn = Button(this).apply { text = "Clear" }
        btnRow.addView(selectAllBtn)
        btnRow.addView(clearAllBtn)
        container.addView(btnRow)

        val listView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
        }
        val listParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            (resources.displayMetrics.heightPixels * 0.48).toInt()
        )
        container.addView(listView, listParams)

        var visibleCandidates: List<MangaSource> = candidates

        fun bindVisible(query: String) {
            val q = query.trim().lowercase()
            visibleCandidates = if (q.isEmpty()) {
                candidates
            } else {
                candidates.filter {
                    it.name.lowercase().contains(q) ||
                        it.url.lowercase().contains(q) ||
                        it.description.lowercase().contains(q)
                }
            }
            val labels = visibleCandidates.map { src ->
                val badge = if (existingUrls.contains(src.url.lowercase())) " [Added]" else ""
                "${src.name}$badge\n${src.description.ifBlank { src.url }}"
            }
            val arrAdapter = ArrayAdapter(
                this,
                android.R.layout.simple_list_item_multiple_choice,
                labels
            )
            listView.adapter = arrAdapter
            visibleCandidates.forEachIndexed { idx, src ->
                listView.setItemChecked(idx, selectedUrls.contains(src.url))
            }
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val src = visibleCandidates[position]
            if (listView.isItemChecked(position)) {
                selectedUrls.add(src.url)
            } else {
                selectedUrls.remove(src.url)
            }
        }

        selectAllBtn.setOnClickListener {
            visibleCandidates.forEachIndexed { idx, src ->
                selectedUrls.add(src.url)
                listView.setItemChecked(idx, true)
            }
        }

        clearAllBtn.setOnClickListener {
            selectedUrls.clear()
            for (i in visibleCandidates.indices) {
                listView.setItemChecked(i, false)
            }
        }

        filterInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                bindVisible(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        bindVisible("")

        AlertDialog.Builder(this)
            .setTitle("Pick Sources (${candidates.size} found)")
            .setView(container)
            .setPositiveButton("Add Selected") { _, _ ->
                val chosen = candidates.filter { selectedUrls.contains(it.url) }
                if (chosen.isEmpty()) {
                    Toast.makeText(this, "No sites selected", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val chosenArr = JSONArray()
                for (c in chosen) {
                    chosenArr.put(JSONObject().apply {
                        put("name", c.name)
                        put("url", c.url)
                        put("category", c.category)
                        put("description", c.description)
                    })
                }
                val merged = JSONObject(
                    RustBridge.mergeSources(allSourcesJson, chosenArr.toString())
                )
                allSourcesJson = merged.optJSONArray("sources")?.toString() ?: allSourcesJson
                prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                val added = merged.optInt("added_count", 0)
                val total = merged.optInt("total_count", 0)
                statusText.text = "Added +$added sources ($total total)"
                refreshList()
                Toast.makeText(this, "Added +$added sources!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun saveDirectoryBookmark(url: String) {
        val arr = JSONArray(prefs.getString("saved_directories_json", "[]") ?: "[]")
        val next = JSONArray()
        next.put(url)
        for (i in 0 until arr.length()) {
            val u = arr.optString(i)
            if (u.isNotBlank() && u != url && next.length() < 15) {
                next.put(u)
            }
        }
        prefs.edit().putString("saved_directories_json", next.toString()).apply()
    }

    private fun showSavedDirectoriesDialog() {
        val arr = JSONArray(prefs.getString("saved_directories_json", "[]") ?: "[]")
        if (arr.length() == 0) {
            Toast.makeText(this, "No saved directories yet.", Toast.LENGTH_SHORT).show()
            return
        }
        val items = Array(arr.length()) { i -> arr.optString(i) }
        AlertDialog.Builder(this)
            .setTitle("Saved Directories")
            .setItems(items) { _, which ->
                val chosenUrl = items[which]
                directoryUrlInput.setText(chosenUrl)
                AlertDialog.Builder(this)
                    .setTitle(chosenUrl)
                    .setItems(arrayOf("Smart Scan & Pick", "Open in WebView")) { _, action ->
                        if (action == 0) {
                            startSmartJsScan(chosenUrl)
                        } else {
                            currentSourceRootUrl = ""
                            openUrlInWebView(chosenUrl)
                        }
                    }
                    .show()
            }
            .setNeutralButton("Clear") { _, _ ->
                prefs.edit().remove("saved_directories_json").apply()
                Toast.makeText(this, "Saved directories cleared", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun openSource(source: MangaSource) {
        currentSourceRootUrl = source.url
        val resumeUrl = getResumeMap()[source.url]
        val target = if (!resumeUrl.isNullOrBlank()) resumeUrl else source.url
        openUrlInWebView(target)
    }

    private fun openUrlInWebView(url: String) {
        currentWebUrl = url
        webTitleText.text = url
        mainShell.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        webView.loadUrl(url)
    }

    private fun closeWebView() {
        setFullscreen(false)
        webContainer.visibility = View.GONE
        mainShell.visibility = View.VISIBLE
        refreshList()
        refreshLibrary()
    }

    private fun showSourceOptionsDialog(source: MangaSource) {
        val resumeUrl = getResumeMap()[source.url]
        val options = mutableListOf("Open Home URL", "Edit Source", "Copy URL", "Delete Source")
        if (!resumeUrl.isNullOrBlank() && resumeUrl != source.url) {
            options.add(0, "Resume Last Page")
        }
        AlertDialog.Builder(this)
            .setTitle(source.name)
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Resume Last Page" -> openSource(source)
                    "Open Home URL" -> {
                        currentSourceRootUrl = source.url
                        openUrlInWebView(source.url)
                    }
                    "Edit Source" -> showAddOrEditSiteDialog(source)
                    "Copy URL" -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("URL", source.url))
                        Toast.makeText(this, "Copied URL", Toast.LENGTH_SHORT).show()
                    }
                    "Delete Source" -> deleteSource(source.url)
                }
            }
            .show()
    }

    private fun deleteSource(targetUrl: String) {
        val arr = JSONArray(allSourcesJson)
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optString("url") != targetUrl) {
                next.put(o)
            }
        }
        allSourcesJson = next.toString()
        prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
        refreshList()
        refreshLibrary()
    }

    private fun showAddOrEditSiteDialog(existing: MangaSource?) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val nameInput = EditText(this).apply {
            hint = "Site name"
            setText(existing?.name ?: "")
        }
        val urlInput = EditText(this).apply {
            hint = "https://example.com"
            setText(existing?.url ?: "")
        }
        layout.addView(nameInput)
        layout.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Add Source" else "Edit Source")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val name = nameInput.text.toString().trim()
                val rawUrl = urlInput.text.toString().trim()
                if (name.isBlank() || rawUrl.isBlank()) return@setPositiveButton
                val url = normalizeUrl(rawUrl)

                val arr = JSONArray(allSourcesJson)
                val next = JSONArray()
                var replaced = false
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (existing != null && o.optString("url") == existing.url) {
                        next.put(JSONObject().apply {
                            put("name", name)
                            put("url", url)
                            put("category", existing.category)
                            put("description", url)
                        })
                        replaced = true
                    } else {
                        next.put(o)
                    }
                }
                if (!replaced) {
                    next.put(JSONObject().apply {
                        put("name", name)
                        put("url", url)
                        put("category", "Custom")
                        put("description", url)
                    })
                }
                allSourcesJson = next.toString()
                prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun recordHistory(title: String, url: String) {
        val arr = JSONArray(prefs.getString("reading_history_json", "[]") ?: "[]")
        val next = JSONArray()
        next.put(JSONObject().apply {
            put("title", title)
            put("url", url)
        })
        for (i in 0 until arr.length()) {
            val item = arr.getJSONObject(i)
            if (item.optString("url") != url && next.length() < 30) {
                next.put(item)
            }
        }
        prefs.edit().putString("reading_history_json", next.toString()).apply()
    }

    private fun refreshLibrary() {
        val favs = getFavorites()
        val resumeMap = getResumeMap()
        val savedList = parseSources(allSourcesJson).filter { favs.contains(it.url) }
        savedAdapter.submit(savedList, favs, resumeMap)

        val arr = JSONArray(prefs.getString("reading_history_json", "[]") ?: "[]")
        val labels = mutableListOf<String>()
        val urls = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            labels.add("${o.optString("title")}\n${o.optString("url")}")
            urls.add(o.optString("url"))
        }
        historyListView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, labels)
        historyListView.setOnItemClickListener { _, _, pos, _ ->
            currentSourceRootUrl = ""
            openUrlInWebView(urls[pos])
        }
    }

    private fun saveResumeUrl(rootUrl: String, lastUrl: String) {
        val obj = JSONObject(prefs.getString("resume_map_json", "{}") ?: "{}")
        obj.put(rootUrl, lastUrl)
        prefs.edit().putString("resume_map_json", obj.toString()).apply()
    }

    private fun getResumeMap(): Map<String, String> {
        val obj = JSONObject(prefs.getString("resume_map_json", "{}") ?: "{}")
        val map = mutableMapOf<String, String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optString(k)
        }
        return map
    }

    private fun getFavorites(): MutableSet<String> {
        return prefs.getStringSet("favorite_urls", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun toggleFavorite(url: String) {
        val favs = getFavorites()
        if (!favs.add(url)) favs.remove(url)
        prefs.edit().putStringSet("favorite_urls", favs).apply()
        refreshList()
        refreshLibrary()
    }

    private fun refreshList() {
        val query = searchInput.text.toString()
        val filteredJson = RustBridge.filterSources(allSourcesJson, query, selectedCategory)
        val favs = getFavorites()
        val resumeMap = getResumeMap()
        val parsed = parseSources(filteredJson)
        adapter.submit(parsed, favs, resumeMap)
        if (statusText.text.startsWith("Rust engine") || statusText.text.startsWith("Showing") || statusText.text.endsWith("sources ready")) {
            statusText.text = "${parsed.size} sources ready"
        }
    }

    private fun parseSources(json: String): List<MangaSource> {
        val out = mutableListOf<MangaSource>()
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(
                MangaSource(
                    name = o.optString("name"),
                    url = o.optString("url"),
                    category = o.optString("category", "Manga"),
                    description = o.optString("description", "")
                )
            )
        }
        return out
    }
}
