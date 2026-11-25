package com.tmplayer.data

/**
 * One genre's videos, for the Categories page: the genres TMDB gives the videos in the
 * viewer's chats, each video under every genre it has. A film that is both comedy and
 * drama stands in both groups.
 */
data class GenreGroup(val name: String, val videos: List<MediaItem>)

/**
 * Groups [resolved] (each video with the genres TMDB gave it) by genre, most videos
 * first, ties by name. Blank genres are skipped, a video with no genres stands nowhere,
 * and a video named twice under one genre stands there once.
 */
fun groupByGenre(resolved: List<Pair<MediaItem, List<String>>>): List<GenreGroup> {
    val byGenre = linkedMapOf<String, LinkedHashMap<String, MediaItem>>()
    for ((item, genres) in resolved) {
        for (raw in genres) {
            val name = raw.trim()
            if (name.isEmpty()) continue
            val videos = byGenre.getOrPut(name) { linkedMapOf() }
            videos.putIfAbsent(item.id, item)
        }
    }
    return byGenre.entries
        .map { (name, videos) -> GenreGroup(name, videos.values.toList()) }
        .sortedWith(compareByDescending<GenreGroup> { it.videos.size }.thenBy { it.name })
}
