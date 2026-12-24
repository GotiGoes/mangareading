package com.mangahub.app

object RustBridge {
    init {
        System.loadLibrary("mangahub")
    }

    external fun listSources(pluginsJson: String, localDir: String): String
    external fun getMangaList(sourceId: String, page: Int, query: String, pluginsJson: String, localDir: String): String
    external fun getMangaDetails(sourceId: String, mangaId: String, pluginsJson: String, localDir: String): String
    external fun getChapterPages(sourceId: String, chapterId: String, pluginsJson: String, localDir: String, cacheDir: String): String
    external fun validatePluginJson(pluginJson: String): String
    external fun samplePluginJson(): String
}
