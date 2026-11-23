package com.tmplayer.iptv

import com.tmplayer.online.HttpRequest
import com.tmplayer.online.HttpTransport
import com.tmplayer.online.RateLimiter
import com.tmplayer.online.defaultTransport
import kotlinx.coroutines.delay
import com.tmplayer.json.JSONArray
import com.tmplayer.json.JSONObject

/**
 * Why a feed call gave nothing, sorted into what the screens tell apart. Mirrors the online
 * providers' [com.tmplayer.online.Reply] shapes so the same UI rules hold here.
 */
sealed interface IptvReply<out T> {
    data class Ok<T>(val value: T) : IptvReply<T>
    data object Unauthorized : IptvReply<Nothing>
    data class Failed(val code: Int) : IptvReply<Nothing>
}

/**
 * One feed's calls, over the same transport the online providers use. Nothing here is trusted:
 * a bad answer is an empty list, never an exception out.
 */
class IptvApi(
    private val http: HttpTransport = defaultTransport,
    private val limiter: RateLimiter = RateLimiter(400, System::currentTimeMillis) { delay(it) },
    private val userAgent: String = "TMPlayer",
) {

    private suspend fun get(url: String): Pair<Int, String> {
        limiter.acquire()
        val response = try {
            http.send(HttpRequest("GET", url, mapOf("User-Agent" to userAgent, "Accept" to "*/*")))
        } catch (e: Exception) {
            return 0 to ""
        }
        return response.code to response.text
    }

    // ---- Xtream Codes -----------------------------------------------------------------------

    suspend fun xtreamUser(account: IptvAccount): IptvReply<JSONObject> {
        val (code, body) = get(account.baseUrl + "/player_api.php?username=" +
            enc(account.username) + "&password=" + enc(account.password))
        if (code == 401 || code == 403) return IptvReply.Unauthorized
        if (code !in 200..299) return IptvReply.Failed(code)
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return IptvReply.Failed(code)
        if (json.optJSONObject("user_info")?.optInt("status", 0) == 0) return IptvReply.Unauthorized
        return IptvReply.Ok(json)
    }

    suspend fun xtreamCategories(account: IptvAccount, section: IptvGenre.Section): List<IptvGenre> {
        val action = when (section) {
            IptvGenre.Section.Live -> "get_live_categories"
            IptvGenre.Section.Movies -> "get_vod_categories"
            IptvGenre.Section.Series -> "get_series_categories"
        }
        val (_, body) = get(xtreamAction(account, action))
        val list = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("category_id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            IptvGenre(
                account = account.id,
                categoryId = id,
                name = o.optString("category_name"),
                section = section,
            )
        }
    }

    suspend fun xtreamLive(account: IptvAccount, categoryId: String): List<IptvTitle> =
        xtreamStreams(account, "get_live_streams", categoryId, live = true)

    suspend fun xtreamMovies(account: IptvAccount, categoryId: String): List<IptvTitle> =
        xtreamStreams(account, "get_vod_streams", categoryId)

    suspend fun xtreamSeriesList(account: IptvAccount, categoryId: String): List<IptvTitle> {
        val (_, body) = get(xtreamAction(account, "get_series") +
            if (categoryId.isNotBlank()) "&category_id=" + enc(categoryId) else "")
        val list = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("series_id", 0L).takeIf { it > 0 } ?: return@mapNotNull null
            IptvTitle(
                account = account.id,
                id = id,
                name = o.optString("name"),
                poster = o.optString("cover"),
                categoryId = o.optString("category_id"),
                year = o.optString("year").trim().take(4).toIntOrNull() ?: 0,
                rating = o.optString("rating").toFloatOrNull() ?: 0f,
            )
        }
    }

    /** A series' episodes, grouped by season, as the panel answers get_series_info. */
    suspend fun xtreamEpisodes(account: IptvAccount, seriesId: Long): List<IptvEpisode> {
        val (_, body) = get(xtreamAction(account, "get_series_info") + "&series_id=$seriesId")
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
        val seasons = json.optJSONObject("episodes") ?: return emptyList()
        val out = ArrayList<IptvEpisode>()
        for (key in seasons.keys()) {
            val list = seasons.optJSONArray(key) ?: continue
            for (i in 0 until list.length()) {
                val o = list.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L).takeIf { it > 0 } ?: continue
                out += IptvEpisode(
                    account = account.id,
                    id = id,
                    title = o.optString("title").ifBlank { "E$o.optString(\"episode_num\")" },
                    season = key.toIntOrNull() ?: 0,
                    episode = o.optInt("episode_num", 0),
                    ext = o.optString("container_extension").ifBlank { "mp4" },
                    plot = o.optString("info").take(300),
                )
            }
        }
        return out.sortedWith(compareBy({ it.season }, { it.episode }))
    }

    private suspend fun xtreamStreams(account: IptvAccount, action: String, categoryId: String, live: Boolean = false): List<IptvTitle> {
        val (_, body) = get(xtreamAction(account, action) +
            if (categoryId.isNotBlank()) "&category_id=" + enc(categoryId) else "")
        val list = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optLong("stream_id", 0L).takeIf { it > 0 } ?: return@mapNotNull null
            IptvTitle(
                account = account.id,
                id = id,
                name = o.optString("name"),
                poster = o.optString(if (live) "stream_icon" else "stream_icon" + "" + "").ifBlank { o.optString("cover") },
                categoryId = o.optString("category_id"),
                ext = if (live) "m3u8" else o.optString("container_extension").ifBlank { "mp4" },
                live = live,
            )
        }
    }

    private fun xtreamAction(account: IptvAccount, action: String) =
        account.baseUrl + "/player_api.php?username=" + enc(account.username) +
            "&password=" + enc(account.password) + "&action=" + action

    // ---- Relay (fasel style) ----------------------------------------------------------------

    suspend fun relaySearch(account: IptvAccount, query: String): List<IptvTitle> {
        val (_, body) = get(account.relaySearch(query))
        val list = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapNotNull { i ->
            val o = list.optJSONObject(i) ?: return@mapNotNull null
            val url = o.optString("url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            IptvTitle(
                account = account.id,
                id = url.hashCode().toLong(),
                name = o.optString("title").ifBlank { url.substringAfterLast('/').replace('-', ' ') },
                pageUrl = url,
            )
        }
    }

    suspend fun relayEpisodes(account: IptvAccount, url: String): List<IptvEpisode> {
        val (_, body) = get(account.relaySeries(url))
        val list = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        return (0 until list.length()).mapIndexedNotNull { i, _ ->
            val v = list.optString(i)
            val url2 = v.takeIf { it.startsWith("http") } ?: return@mapIndexedNotNull null
            IptvEpisode(
                account = account.id,
                id = url2.hashCode().toLong(),
                title = url2.substringAfterLast('/').replace('-', ' ').substringBeforeLast('.'),
                season = 1,
                episode = i + 1,
                pageUrl = url2,
            )
        }
    }

    /** The rewritten master playlist the player opens directly. */
    suspend fun relayPlayUrl(account: IptvAccount, pageUrl: String): String? {
        val (code, body) = get(account.relayStream(pageUrl))
        if (code !in 200..299) return null
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        return json.optString("master").takeIf { it.startsWith("http") }
            ?: account.relayPlay(json.optString("master"))
    }

    private fun enc(v: String) = java.net.URLEncoder.encode(v, "UTF-8")

    /**
     * A picture's bytes for the poster cache: a plain GET, any host, no JSON. Null when the
     * answer is not a picture's, so the square keeps its initial.
     */
    suspend fun fetchBytes(url: String): ByteArray? {
        limiter.acquire()
        val response = try {
            http.send(HttpRequest("GET", url, mapOf("User-Agent" to userAgent, "Accept" to "image/*")))
        } catch (e: Exception) {
            return null
        }
        if (response.code !in 200..299) return null
        return response.body.takeIf { it.isNotEmpty() }
    }
}
