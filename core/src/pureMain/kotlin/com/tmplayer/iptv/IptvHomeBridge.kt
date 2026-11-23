package com.tmplayer.iptv

import com.tmplayer.data.HomeRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The one bridge between the feed catalog and the app's screens: the catalog's picked titles
 * become [HomeRow.Feed] rows here, so Home draws them among its own without learning the feed's
 * shapes, and the bottom bar reads the catalog's squares for its tiles. One catalog for the
 * whole process, built on the first ask.
 */
object IptvHomeBridge {

    /** The bridge's own scope: the catalog outlives any one screen. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var catalogRef: IptvCatalog? = null

    /** The catalog, started on its first ask. Null where android.content.Context is absent (tests). */
    @Volatile
    var starter: ((IptvStore) -> IptvCatalog)? = null
        private set

    private val _rows = MutableStateFlow<List<HomeRow>>(emptyList())
    val rows: StateFlow<List<HomeRow>> = _rows.asStateFlow()

    private val _genres = MutableStateFlow<List<IptvGenre>>(emptyList())
    val genres: StateFlow<List<IptvGenre>> = _genres.asStateFlow()

    private val _picked = MutableStateFlow("")
    val picked: StateFlow<String> = _picked.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** The accounts the catalog holds, for a title's MediaItem build. */
    private var accounts: Map<String, IptvAccount> = emptyMap()

    private fun account(id: String): IptvAccount? = accounts[id]

    /** Built once per process from the app's own [IptvStore]; later calls return the same one. */
    fun catalog(store: IptvStore, api: IptvApi = IptvApi()): IptvCatalog {
        catalogRef?.let { return it }
        synchronized(this) {
            catalogRef?.let { return it }
            val made = IptvCatalog(store, scope, api)
            catalogRef = made
            made.start()
            scope.launch {
                store.accounts.collect { list -> accounts = list.associateBy { it.id } }
            }
            scope.launch {
                made.titles.collect { titles ->
                    val genre = made.pickedKey()
                    _rows.value = if (titles.isEmpty() || genre.isBlank()) emptyList() else {
                        val name = _genres.value.firstOrNull { keyOf(it) == genre }?.name ?: genre
                        // Each title as the app's own MediaItem, its stream address in externalUrl.
                        val items = titles.mapNotNull { title ->
                            val account = account(title.account) ?: return@mapNotNull null
                            IptvMedia.item(account, title)
                        }
                        listOf(HomeRow.Feed(genre, name, items))
                    }
                }
            }
            scope.launch {
                made.genres.collect { _genres.value = it }
            }
            scope.launch {
                made.pickedKeyFlow().collect { _picked.value = it }
            }
            scope.launch {
                made.loading.collect { _loading.value = it }
            }
            return made
        }
    }

    /** The catalog that is up, or null when none was built yet (a screen before [catalog]). */
    fun current(): IptvCatalog? = catalogRef

    fun keyOf(genre: IptvGenre): String = catalogRef?.genreKey(genre) ?: "${genre.account}:${genre.section.name}:${genre.categoryId}"

    /** Presses a square: its titles fetched and shown as Home's feed row. */
    fun pick(key: String) {
        catalogRef?.pick(key)
    }
}
