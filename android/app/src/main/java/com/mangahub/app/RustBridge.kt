package com.mangahub.app

object RustBridge {
    init {
        System.loadLibrary("mangahub")
    }

    external fun defaultSources(): String
    external fun fetchSources(url: String): String
    external fun extractFromCapturedAndHtml(capturedJson: String, html: String, baseUrl: String): String
    external fun fetchDiscoverManga(query: String): String
    external fun mergeSources(existingJson: String, incomingJson: String): String
    external fun filterSources(sourcesJson: String, query: String, category: String): String
    external fun isBlockedUrl(url: String): Boolean
}
