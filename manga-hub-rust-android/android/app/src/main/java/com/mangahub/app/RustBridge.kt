package com.mangahub.app

object RustBridge {
    init {
        System.loadLibrary("mangahub")
    }

    external fun defaultSources(): String
    external fun fetchSources(url: String): String
    external fun filterSources(sourcesJson: String, query: String): String
}
