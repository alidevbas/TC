package com.tmplayer.iptv

import com.tmplayer.json.JSONArray
import com.tmplayer.json.JSONObject

/**
 * One external feed inside the app: an Xtream Codes panel, or a relay API (fasel style) that
 * hands back search results and rewritten HLS playlists. Both become ordinary MediaItems, so
 * the shelves, the grid and the player never learn where a video came from.
 */
data class IptvAccount(
    val id: String,
    /** Xtream, or Relay for a fasel style API. */
    val kind: Kind,
    val label: String,
    val baseUrl: String,
    /** Xtream only. */
    val username: String = "",
    val password: String = "",
    /** Relay only: the ?t= token, sent back in every address the app builds. */
    val token: String = "",
) {
    enum class Kind { Xtream, Relay }

    /** The stream address for a live channel id. */
    fun liveUrl(streamId: Long, ext: String = "m3u8"): String =
        "$baseUrl/live/$username/$password/$streamId.$ext"

    /** The stream address for a VOD or a series episode id, with its file extension. */
    fun videoUrl(streamId: Long, ext: String): String =
        "$baseUrl/movie/$username/$password/$streamId.$ext"

    /** The stream address for one episode of a series. */
    fun episodeUrl(streamId: Long, ext: String): String =
        "$baseUrl/series/$username/$password/$streamId.$ext"

    /** The relay's rewritten master playlist for an episode page address. */
    fun relayPlay(url: String): String =
        "$baseUrl/play/master?t=$token&url=${java.net.URLEncoder.encode(url, "UTF-8")}"

    fun relaySearch(query: String): String =
        "$baseUrl/search?t=$token&q=${java.net.URLEncoder.encode(query, "UTF-8")}"

    fun relaySeries(url: String): String =
        "$baseUrl/series?t=$token&url=${java.net.URLEncoder.encode(url, "UTF-8")}"

    fun relayStream(url: String): String =
        "$baseUrl/stream?t=$token&url=${java.net.URLEncoder.encode(url, "UTF-8")}"
}

/** A genre square: the bottom bar's tiles, one picture each. */
data class IptvGenre(
    val account: String,
    val categoryId: String,
    val name: String,
    /** The poster of the category's best covered title, for the tile. */
    val poster: String = "",
    /** How many titles sit in it, for the tile's line. */
    val count: Int = 0,
    /** Live, VOD or series categories. */
    val section: Section = Section.Movies,
) {
    enum class Section { Live, Movies, Series }
}

/** One thing a feed offers, before it is flattened into a MediaItem. */
data class IptvTitle(
    val account: String,
    val id: Long,
    val name: String,
    val poster: String = "",
    val categoryId: String = "",
    val ext: String = "mp4",
    /** Live channels only: the direct stream address, built rather than carried. */
    val live: Boolean = false,
    /** A relay title: the page address the stream is fetched through. */
    val pageUrl: String = "",
    val year: Int = 0,
    val rating: Float = 0f,
)

/** One episode of a relay or Xtream series, in order. */
data class IptvEpisode(
    val account: String,
    val id: Long,
    val title: String,
    val season: Int = 0,
    val episode: Int = 0,
    val ext: String = "mp4",
    val pageUrl: String = "",
    val plot: String = "",
)

internal fun JSONArray.optString(i: Int): String = optString(i, "")

internal fun JSONObject.strings(name: String): List<String> {
    val a = optJSONArray(name) ?: return emptyList()
    return (0 until a.length()).map { a.optString(it) }
}
