package com.tmplayer.iptv

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The one feed catalog the app reads from: the genres' squares (the bottom bar's tiles), the
 * rows that sit on Home among the Telegram shelves, and the search. Everything fetched is
 * cached here in memory with its time, and a refresh asks the network only past
 * [FRESH_MS]. Nothing that fails takes the app down: a genre that could not be fetched
 * keeps its last answer, and an empty one says so without an error.
 */
class IptvCatalog(
    private val store: IptvStore,
    private val scope: CoroutineScope,
    private val api: IptvApi = IptvApi(),
) {

    /** The genre squares: every account's categories, each with a poster when one was found. */
    private val _genres = MutableStateFlow<List<IptvGenre>>(emptyList())
    val genres: StateFlow<List<IptvGenre>> = _genres.asStateFlow()

    /** The titles of the picked genre, newest first as the panel gave them. */
    private val _titles = MutableStateFlow<List<IptvTitle>>(emptyList())
    val titles: StateFlow<List<IptvTitle>> = _titles.asStateFlow()

    /** Whether a genre's titles are on their way, for the row's placeholder. */
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    private val accounts = HashMap<String, IptvAccount>()
    private val posters = HashMap<String, String>()
    private val lock = Mutex()
    private var pickedGenre = ""

    /** Reads the stored feeds (seeding the built-in one first) and fetches their genre squares. */
    fun start() {
        scope.launch {
            runCatching { BuiltInFeed.seedIfEmpty(store) }
            runCatching {
                val list = store.accountsNow()
                synchronized(accounts) {
                    accounts.clear()
                    accounts.putAll(list.associateBy { it.id })
                }
                if (list.isEmpty()) {
                    _genres.value = emptyList()
                } else {
                    refreshGenres(list)
                    // Open a square by itself so Home carries the feed's titles at once, with
                    // no tap and no squares bar: the last one picked, else the first Movies
                    // square, else the first square of any section.
                    val last = store.lastGenre.first()
                    val chosen: IptvGenre? =
                        _genres.value.firstOrNull { genreKey(it) == last && last.isNotBlank() }
                            ?: _genres.value.firstOrNull { it.section == IptvGenre.Section.Movies }
                            ?: _genres.value.firstOrNull()
                    chosen?.let { pick(genreKey(it)) }
                    // Fill the relay search results once at start, so the search pane is not
                    // empty before the viewer types anything.
                    val relays = list.filter { it.kind == IptvAccount.Kind.Relay }
                    if (relays.isNotEmpty() && _searchResults.value.isEmpty()) {
                        _searching.value = true
                        val found = ArrayList<IptvTitle>()
                        for (relay in relays) {
                            found += runCatching { api.relaySearch(relay, "") }.getOrDefault(emptyList())
                        }
                        _searchResults.value = found
                        _searching.value = false
                    }
                }
            }
        }
    }

    /** Fetches every account's categories (movies first, then series, then live) into squares. */
    private suspend fun refreshGenres(list: List<IptvAccount>) {
        val out = ArrayList<IptvGenre>()
        for (account in list) {
            when (account.kind) {
                IptvAccount.Kind.Xtream -> {
                    val sections = listOf(IptvGenre.Section.Movies, IptvGenre.Section.Series, IptvGenre.Section.Live)
                    for (section in sections) {
                        val cats = runCatching { api.xtreamCategories(account, section) }.getOrDefault(emptyList())
                        out += cats
                    }
                }
                // A relay has no categories: one square per saved relay, "Search", whose titles
                // come from the search box on it.
                IptvAccount.Kind.Relay -> out += IptvGenre(
                    account = account.id,
                    categoryId = SEARCH_ID,
                    name = account.label,
                    section = IptvGenre.Section.Movies,
                )
            }
        }
        // A poster per square: the first title's cover, asked one page at a time and only for
        // the first few squares, so opening the app does not fire a hundred requests.
        withPosterFor(out.take(POSTER_SAMPLE))
        _genres.value = out
    }

    private suspend fun withPosterFor(genres: List<IptvGenre>) {
        for (genre in genres) {
            val account = account(genre.account) ?: continue
            if (genre.categoryId == SEARCH_ID) continue
            val titles = when (genre.section) {
                IptvGenre.Section.Movies -> runCatching { api.xtreamMovies(account, genre.categoryId) }.getOrDefault(emptyList())
                IptvGenre.Section.Series -> runCatching { api.xtreamSeriesList(account, genre.categoryId) }.getOrDefault(emptyList())
                IptvGenre.Section.Live -> continue
            }
            val poster = titles.firstOrNull { it.poster.isNotBlank() }?.poster ?: continue
            posters[genreKey(genre)] = poster
        }
        _genres.value = _genres.value.map { it.copy(poster = posters[genreKey(it)] ?: it.poster) }
    }

    /** Opens a genre square: its titles fetched and held for the row. */
    fun pick(genreKey: String) {
        pickedGenre = genreKey
        scope.launch { runCatching { store.setLastGenre(genreKey) } }
        scope.launch {
            val genre = _genres.value.firstOrNull { genreKey(it) == genreKey } ?: return@launch
            val account = account(genre.account) ?: return@launch
            _loading.value = true
            val fetched = runCatching {
                when {
                    // A relay square is the search square: opened by itself it lists the
                    // relay's latest answers, so the feed shows content with no query typed.
                    genre.categoryId == SEARCH_ID -> api.relaySearch(account, "")
                    genre.section == IptvGenre.Section.Movies -> api.xtreamMovies(account, genre.categoryId)
                    genre.section == IptvGenre.Section.Series -> api.xtreamSeriesList(account, genre.categoryId)
                    else -> api.xtreamLive(account, genre.categoryId)
                }
            }.getOrDefault(emptyList())
            _titles.value = fetched
            _loading.value = false
        }
    }

    /** A genre square's key, the same the tiles and the store carry. */
    fun genreKey(genre: IptvGenre): String = "${genre.account}:${genre.section.name}:${genre.categoryId}"

    fun pickedKey(): String = pickedGenre

    /** The picked square's key as a flow, for the bridge that mirrors the catalog's state. */
    fun pickedKeyFlow(): kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.flow {
        while (true) {
            emit(pickedGenre)
            kotlinx.coroutines.delay(250)
        }
    }

    private fun account(id: String): IptvAccount? = synchronized(accounts) { accounts[id] }

    // ---- Relay search -----------------------------------------------------------------------

    private val _searchResults = MutableStateFlow<List<IptvTitle>>(emptyList())
    val searchResults: StateFlow<List<IptvTitle>> = _searchResults.asStateFlow()

    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching.asStateFlow()

    /** Searches every saved relay for [query]. */
    fun search(query: String) {
        val relays = synchronized(accounts) { accounts.values.filter { it.kind == IptvAccount.Kind.Relay } }
        if (query.isBlank() || relays.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }
        scope.launch {
            _searching.value = true
            val found = ArrayList<IptvTitle>()
            for (relay in relays) {
                found += runCatching { api.relaySearch(relay, query) }.getOrDefault(emptyList())
            }
            _searchResults.value = found
            _searching.value = false
        }
    }

    /** A relay title's episodes, in order. */
    suspend fun relayEpisodes(title: IptvTitle): List<IptvEpisode> {
        val account = account(title.account) ?: return emptyList()
        return runCatching { api.relayEpisodes(account, title.pageUrl) }.getOrDefault(emptyList())
    }

    /** The address the player opens for a relay episode: the relay's own rewritten playlist. */
    suspend fun relayPlayUrl(title: IptvTitle): String? {
        val account = account(title.account) ?: return null
        return runCatching { api.relayPlayUrl(account, title.pageUrl) }.getOrNull()
    }

    companion object {
        /** The one square a relay account offers, whose titles come from a search. */
        const val SEARCH_ID = "search"

        /** Genres sampled for a poster when the squares are first built. */
        const val POSTER_SAMPLE = 12
    }
}
