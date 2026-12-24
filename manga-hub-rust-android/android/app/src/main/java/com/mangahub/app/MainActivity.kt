package com.mangahub.app

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val prefs by lazy { getSharedPreferences("mangahub_prefs", MODE_PRIVATE) }

    private lateinit var directoryContainer: View
    private lateinit var webContainer: View
    private lateinit var addSiteFab: FloatingActionButton
    private lateinit var directoryUrlInput: EditText
    private lateinit var fetchButton: Button
    private lateinit var searchInput: EditText
    private lateinit var favFilterButton: Button
    private lateinit var statusText: TextView
    private lateinit var webView: WebView
    private lateinit var webProgress: ProgressBar
    private lateinit var adapter: SourceAdapter

    private var allSourcesJson: String = "[]"
    private var showFavoritesOnly: Boolean = false
    private var currentWebUrl: String = ""

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        directoryContainer = findViewById(R.id.directoryContainer)
        webContainer = findViewById(R.id.webContainer)
        addSiteFab = findViewById(R.id.addSiteFab)
        directoryUrlInput = findViewById(R.id.directoryUrlInput)
        fetchButton = findViewById(R.id.fetchButton)
        searchInput = findViewById(R.id.searchInput)
        favFilterButton = findViewById(R.id.favFilterButton)
        statusText = findViewById(R.id.statusText)
        webView = findViewById(R.id.siteWebView)
        webProgress = findViewById(R.id.webProgress)

        adapter = SourceAdapter(
            onOpen = { source -> openSite(source.url) },
            onToggleFavorite = { source -> toggleFavorite(source.url) }
        )

        val recyclerView = findViewById<RecyclerView>(R.id.sourcesRecyclerView)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        setupWebView()
        setupControls()

        // Restore last directory URL if saved
        directoryUrlInput.setText(prefs.getString("last_directory_url", ""))

        // Load starter + custom sources from Rust core
        allSourcesJson = prefs.getString("cached_sources_json", null) ?: RustBridge.defaultSources()
        refreshList()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webContainer.visibility == View.VISIBLE) {
                    if (webView.canGoBack()) {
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

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                if (!url.isNullOrBlank()) currentWebUrl = url
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                webProgress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
                webProgress.progress = newProgress
            }
        }

        findViewById<Button>(R.id.btnBack).setOnClickListener {
            if (webView.canGoBack()) webView.goBack() else closeWebView()
        }
        findViewById<Button>(R.id.btnForward).setOnClickListener {
            if (webView.canGoForward()) webView.goForward()
        }
        findViewById<Button>(R.id.btnReload).setOnClickListener { webView.reload() }
        findViewById<Button>(R.id.btnHome).setOnClickListener { closeWebView() }
        findViewById<Button>(R.id.btnExternal).setOnClickListener {
            if (currentWebUrl.isNotBlank()) {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentWebUrl)))
            }
        }
    }

    private fun setupControls() {
        fetchButton.setOnClickListener {
            val url = directoryUrlInput.text.toString().trim()
            if (url.isBlank()) {
                Toast.makeText(this, "Enter a directory URL first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit().putString("last_directory_url", url).apply()
            fetchFromDirectory(url)
        }

        searchInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                refreshList()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        favFilterButton.setOnClickListener {
            showFavoritesOnly = !showFavoritesOnly
            favFilterButton.text = if (showFavoritesOnly) "All" else "Saved"
            refreshList()
        }

        addSiteFab.setOnClickListener { showAddSiteDialog() }
    }

    private fun fetchFromDirectory(url: String) {
        statusText.text = "Fetching directory via Rust..."
        fetchButton.isEnabled = false

        scope.launch {
            val rawResponse = withContext(Dispatchers.IO) {
                RustBridge.fetchSources(url)
            }
            fetchButton.isEnabled = true

            val obj = JSONObject(rawResponse)
            if (obj.optBoolean("ok", false)) {
                val fetchedArray = obj.optJSONArray("sources") ?: JSONArray()
                allSourcesJson = fetchedArray.toString()
                prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                statusText.text = "Loaded ${fetchedArray.length()} sources"
                refreshList()
            } else {
                val err = obj.optString("error", "Unknown error")
                statusText.text = "Fetch failed: $err"
                Toast.makeText(this@MainActivity, err, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showAddSiteDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        val nameInput = EditText(this).apply { hint = "Site name" }
        val urlInput = EditText(this).apply { hint = "https://example.com" }
        layout.addView(nameInput)
        layout.addView(urlInput)

        AlertDialog.Builder(this)
            .setTitle("Add Manga Source")
            .setView(layout)
            .setPositiveButton("Add") { _, _ ->
                val name = nameInput.text.toString().trim()
                var url = urlInput.text.toString().trim()
                if (name.isBlank() || url.isBlank()) return@setPositiveButton
                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                    url = "https://$url"
                }
                val arr = JSONArray(allSourcesJson)
                arr.put(JSONObject().apply {
                    put("name", name)
                    put("url", url)
                    put("category", "Custom")
                    put("description", url)
                })
                allSourcesJson = arr.toString()
                prefs.edit().putString("cached_sources_json", allSourcesJson).apply()
                refreshList()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openSite(url: String) {
        currentWebUrl = url
        directoryContainer.visibility = View.GONE
        addSiteFab.visibility = View.GONE
        webContainer.visibility = View.VISIBLE
        webView.loadUrl(url)
    }

    private fun closeWebView() {
        webContainer.visibility = View.GONE
        directoryContainer.visibility = View.VISIBLE
        addSiteFab.visibility = View.VISIBLE
    }

    private fun getFavorites(): MutableSet<String> {
        return prefs.getStringSet("favorite_urls", emptySet())?.toMutableSet() ?: mutableSetOf()
    }

    private fun toggleFavorite(url: String) {
        val favs = getFavorites()
        if (!favs.add(url)) favs.remove(url)
        prefs.edit().putStringSet("favorite_urls", favs).apply()
        refreshList()
    }

    private fun refreshList() {
        val query = searchInput.text.toString()
        val filteredJson = RustBridge.filterSources(allSourcesJson, query)
        val favs = getFavorites()
        val parsed = parseSources(filteredJson).let { list ->
            if (showFavoritesOnly) list.filter { favs.contains(it.url) } else list
        }
        adapter.submit(parsed, favs)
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
