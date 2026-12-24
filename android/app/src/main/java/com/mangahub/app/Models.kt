package com.mangahub.app

data class SourceInfo(
    val id: String,
    val name: String,
    val kind: String,
    val baseUrl: String,
    val description: String
)

data class MangaItem(
    val id: String,
    val sourceId: String,
    val title: String,
    val coverUrl: String,
    val status: String,
    val rating: String,
    val description: String
)

data class MangaChapter(
    val id: String,
    val title: String,
    val chapterNum: String,
    val volume: String,
    val scanlator: String,
    val date: String
)

data class MangaPage(
    val index: Int,
    val imageUrl: String,
    val referer: String?
)
