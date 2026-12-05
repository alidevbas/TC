package com.tmplayer.ui.browse

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tmplayer.data.ChatHistoryPage
import com.tmplayer.data.ChatKind
import com.tmplayer.data.ChatRepository
import com.tmplayer.data.ChatSummary
import com.tmplayer.data.Failures
import com.tmplayer.data.MediaItem
import com.tmplayer.data.MediaMapper
import com.tmplayer.data.SettingsStore
import com.tmplayer.data.Td
import com.tmplayer.data.matchesMusicQuery
import com.tmplayer.data.tracks
import com.tmplayer.data.value
import com.tmplayer.data.valueOrNull
import com.tmplayer.platform.JobFailures
import dev.g000sha256.tdl.TdlClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The music library: what the picked channels hold that is a track, newest first. */
sealed interface MusicLibrary {
    data object Loading : MusicLibrary

    /** [message] says what happened; the screen shows it with Try again. */
    data class Failed(val message: String) : MusicLibrary

    data class Content(
        val items: List<MediaItem>,
        val endReached: Boolean,
        val loadingMore: Boolean,
        /** The last load-more's failure, said in plain words, or null when none is outstanding. */
        val moreFailed: String?,
        /** Rises on every refresh, so the screen can go back to the top for the new list. */
        val generation: Int,
    ) : MusicLibrary
}

/** The channel picker: the account's channels, or why they could not be read. */
sealed interface MusicPicker {
    data object Loading : MusicPicker

    /** [message] says what happened; the picker shows it with Try again. */
    data class Failed(val message: String) : MusicPicker

    /** The account's channels, by title, for ticking. */
    data class Content(val channels: List<ChatSummary>) : MusicPicker
}

/**
 * The Music tab's library and channel picker, held by the process ([ShellViewModels] in
 * MainActivity) rather than the activity: the library is still there when the viewer comes back
 * from another tab, and a load carries on while the picker is open.
 *
 * The library reads the channels the viewer picked in the app ([SettingsStore.musicChannels]),
 * newest first, paging like the Reels feed: one page of chat history per channel at a time, the
 * tracks among it kept ([MediaMapper.audioItems]), merged across channels by date. It reads
 * through [ChatRepository] for the chat list and through the TDLib client itself for history:
 * [ChatRepository.historyPage] lists videos only, so it cannot serve music, and the paging
 * helper here ([audioPage]) is its audio twin. A page with no track in it is walked past (up to
 * [WALK_PAGES] pages a load), so a stretch of text posts does not stall the library, and the
 * walk stops by itself at each channel's start.
 *
 * Playback is not this view model's: tapping a track sets [selectedTrack], and the player starts
 * it with [tracks] as its queue. See the player integration note on [selectTrack].
 */
class MusicViewModel(
    private val appContext: Context,
) : ViewModel(JobFailures.viewModelScope("Music")) {

    private val settings: SettingsStore = SettingsStore(appContext)

    private val _library = MutableStateFlow<MusicLibrary>(MusicLibrary.Loading)
    val library: StateFlow<MusicLibrary> = _library.asStateFlow()

    /**
     * Every track loaded so far, newest first: the queue the player plays from. The screen reads
     * [visibleTracks] instead, which is this under the search words and the favourites switch.
     */
    private val _tracks = MutableStateFlow<List<MediaItem>>(emptyList())
    val tracks: StateFlow<List<MediaItem>> = _tracks.asStateFlow()

    /**
     * The track the viewer tapped: the player starts it, with [tracks] as its queue. Null until
     * a track is tapped, and again when the selection is cleared.
     */
    private val _selectedTrack = MutableStateFlow<MediaItem?>(null)
    val selectedTrack: StateFlow<MediaItem?> = _selectedTrack.asStateFlow()

    /** The client the library was read with, for the player to stream from. */
    private val _client = MutableStateFlow<TdlClient?>(null)
    val client: StateFlow<TdlClient?> = _client.asStateFlow()

    /**
     * The picked music channels, as stored. Null until the store has answered, so a screen never
     * reads the initial empty set as "nothing picked".
     */
    val channels: StateFlow<Set<Long>?> =
        settings.musicChannels.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The favourite tracks, by "chatId:messageId". See [SettingsStore.musicFavorites]. */
    val musicFavorites: StateFlow<Set<String>> =
        settings.musicFavorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _favouritesOnly = MutableStateFlow(false)
    val favouritesOnly: StateFlow<Boolean> = _favouritesOnly.asStateFlow()

    /** The tracks on screen: [tracks] under the search words and the favourites switch. */
    val visibleTracks: StateFlow<List<MediaItem>> =
        combine(_tracks, _query, _favouritesOnly, musicFavorites) { all, query, favOnly, favs ->
            val words = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            all.filter { item ->
                (if (favOnly) item.id in favs else true) &&
                    words.all { word -> item.matchesMusicQuery(word) }
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _picker = MutableStateFlow<MusicPicker>(MusicPicker.Loading)
    val picker: StateFlow<MusicPicker> = _picker.asStateFlow()

    private var pickedChannels: Set<Long> = emptySet()
    private var cursors: Map<Long, Long> = emptyMap()
    private var channelDone: Set<Long> = emptySet()
    private var generation: Int = 0
    private var started: Boolean = false
    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var pickerJob: Job? = null

    /** Begins the first load, once: the screen calls this when it appears. */
    fun start() {
        if (started) return
        started = true
        refresh()
    }

    /**
     * The first page, or the whole library again after a failure or a changed pick. A load
     * already running is stopped and started again: the picker saves while one runs, and the
     * library must come back from the new channels, not finish the old ones.
     */
    fun refresh() {
        loadJob?.cancel()
        moreJob?.cancel()
        loadJob = viewModelScope.launch {
            _library.value = MusicLibrary.Loading
            try {
                val session = Td.awaitConnectedSessionOrNull(SESSION_TIMEOUT_MS) ?: run {
                    _library.value = MusicLibrary.Failed(Failures.OFFLINE)
                    return@launch
                }
                _client.value = session.client
                val picked = settings.musicChannels.first()
                pickedChannels = picked
                cursors = picked.associateWith { 0L }
                channelDone = emptySet()
                if (picked.isEmpty()) {
                    _tracks.value = emptyList()
                    generation += 1
                    _library.value = MusicLibrary.Content(
                        emptyList(), endReached = true, loadingMore = false, moreFailed = null, generation,
                    )
                    return@launch
                }
                val found = walk(session.client, untilTracks = 1, maxPages = FIRST_WALK_PAGES, existing = emptyList())
                _tracks.value = found
                generation += 1
                _library.value = MusicLibrary.Content(
                    found, endReached = channelDone.size >= picked.size,
                    loadingMore = false, moreFailed = null, generation,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _library.value = MusicLibrary.Failed(Failures.humanise(e))
            }
        }
    }

    /** The next page, when the viewer nears the end of what is loaded. One at a time. */
    fun loadMore() {
        val current = _library.value as? MusicLibrary.Content ?: return
        if (current.loadingMore || current.endReached || moreJob?.isActive == true) return
        val client = _client.value ?: return
        moreJob = viewModelScope.launch {
            _library.value = current.copy(loadingMore = true, moreFailed = null)
            try {
                val merged = walk(client, untilTracks = LOAD_MORE_TRACKS, maxPages = WALK_PAGES, existing = current.items)
                val live = _library.value as? MusicLibrary.Content
                if (live?.generation == current.generation && live.loadingMore) {
                    _tracks.value = merged
                    _library.value = live.copy(
                        items = merged,
                        endReached = channelDone.size >= pickedChannels.size,
                        loadingMore = false,
                        moreFailed = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val live = _library.value as? MusicLibrary.Content
                if (live?.generation == current.generation && live.loadingMore) {
                    _library.value = live.copy(loadingMore = false, moreFailed = Failures.humanise(e))
                }
            }
        }
    }

    /**
     * Pages each unfinished channel from its cursor, keeping only the tracks, until
     * [untilTracks] new tracks are found, [maxPages] pages are read per channel, or every
     * channel is read to its start. The channels are read side by side, so a slow one does not
     * hold up the rest, and the answer is merged newest first, so a channel that posts daily
     * does not bury one that posts weekly. The next page of a channel starts at the oldest
     * message read, so nothing is passed over.
     */
    private suspend fun walk(
        client: TdlClient,
        untilTracks: Int,
        maxPages: Int,
        existing: List<MediaItem>,
    ): List<MediaItem> {
        val found = mutableListOf<MediaItem>()
        val live = cursors.toMutableMap()
        var pages = 0
        while (pages < maxPages && found.size < untilTracks && live.isNotEmpty()) {
            val results = coroutineScope {
                live.entries.map { (channelId, from) ->
                    async { channelId to audioPage(client, channelId, from) }
                }.awaitAll()
            }
            for ((channelId, page) in results) {
                found += page.items.tracks()
                if (page.next == 0L) {
                    live.remove(channelId)
                    channelDone = channelDone + channelId
                } else {
                    live[channelId] = page.next
                }
            }
            cursors = live.toMap()
            pages += 1
        }
        return (existing + found).distinctBy { it.id }
            .sortedWith(compareByDescending<MediaItem> { it.date }.thenByDescending { it.messageId })
    }

    /**
     * One page of [chatId]'s history, keeping only the music: [ChatRepository.historyPage]'s
     * audio twin. [onlyLocal] is never set here: the library reads what Telegram holds, the
     * way the Reels feed does.
     */
    private suspend fun audioPage(client: TdlClient, chatId: Long, fromMessageId: Long): ChatHistoryPage =
        withContext(Dispatchers.IO) {
            val chatProtected = runCatching { client.getChat(chatId).valueOrNull?.hasProtectedContent }.getOrNull() ?: false
            val found = client.getChatHistory(chatId, fromMessageId, 0, PAGE_LIMIT, false).value()
            val messages = found.messages.filterNotNull()
            val items = MediaMapper.audioItems(messages, chatProtected)
            ChatHistoryPage(items, messages.size, messages.minOfOrNull { it.id } ?: 0L)
        }

    /** The viewer tapped [track]: the player starts it, with [tracks] as its queue. */
    fun selectTrack(track: MediaItem) {
        _selectedTrack.value = track
    }

    /** Clears the selection, for the player finishing or the viewer leaving the tab. */
    fun clearSelection() {
        _selectedTrack.value = null
    }

    /** The search words, for [visibleTracks]. */
    fun search(text: String) {
        _query.value = text.take(MAX_QUERY)
    }

    /** Whether the list shows the favourites only, or every track. */
    fun setFavouritesOnly(on: Boolean) {
        _favouritesOnly.value = on
    }

    /** Stars or unstars [track] in the music favourites. */
    fun toggleFavorite(track: MediaItem) {
        viewModelScope.launch { settings.toggleMusicFavorite(track.id) }
    }

    /**
     * Reads the account's channels for the picker: the cached list now, so the screen is not
     * empty while TDLib answers, then the fresh list after. Only channels are offered: music
     * comes from channels, and a group or a chat is not one. A failed sync keeps the cached
     * list, which is stale rather than empty.
     */
    fun loadPicker() {
        if (pickerJob?.isActive == true) return
        pickerJob = viewModelScope.launch {
            _picker.value = MusicPicker.Loading
            try {
                val session = Td.awaitConnectedSessionOrNull(SESSION_TIMEOUT_MS) ?: run {
                    _picker.value = MusicPicker.Failed(Failures.OFFLINE)
                    return@launch
                }
                _client.value = session.client
                val repository = ChatRepository(session.client)
                val cached = repository.cachedChats().chats
                if (cached.isNotEmpty()) publishPicker(cached)
                val synced = repository.syncChats()
                if (synced.chats.isNotEmpty()) publishPicker(synced.chats)
                if (_picker.value is MusicPicker.Loading) publishPicker(emptyList())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_picker.value is MusicPicker.Loading) _picker.value = MusicPicker.Failed(Failures.humanise(e))
            }
        }
    }

    private fun publishPicker(chats: List<ChatSummary>) {
        val channels = chats.filter { it.kind == ChatKind.Channel }
            .distinctBy { it.id }.sortedBy { it.title.lowercase() }
        _picker.value = MusicPicker.Content(channels)
    }

    /** Writes the picker's choice, then reads the library again from the new channels. */
    fun saveMusicChannels(ids: Set<Long>) {
        viewModelScope.launch {
            settings.setMusicChannels(ids)
            refresh()
        }
    }

    private companion object {
        /** One page of a channel's history. */
        const val PAGE_LIMIT = 100

        /** How long a connection is waited for before the library says it is offline. */
        const val SESSION_TIMEOUT_MS = 5_000L

        /** Pages walked for the first track on opening the tab. */
        const val FIRST_WALK_PAGES = 5

        /** Pages walked per load-more, looking for the next tracks. */
        const val WALK_PAGES = 8

        /** Tracks a load-more reads until, across all channels. */
        const val LOAD_MORE_TRACKS = 20

        /** The longest search the field keeps. */
        const val MAX_QUERY = 100
    }
}
