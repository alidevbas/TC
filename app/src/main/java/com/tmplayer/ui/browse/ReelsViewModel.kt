package com.tmplayer.ui.browse

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tmplayer.data.ChatRepository
import com.tmplayer.data.Failures
import com.tmplayer.data.MediaItem
import com.tmplayer.data.ReelUpload
import com.tmplayer.data.ReelsUpload
import com.tmplayer.data.Td
import com.tmplayer.data.reels
import com.tmplayer.platform.JobFailures
import dev.g000sha256.tdl.TdlClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The Reels feed: what Saved Messages holds that is a reel, newest first. */
sealed interface ReelsFeed {
    data object Loading : ReelsFeed

    /** [message] says what happened; the screen shows it with Try again. */
    data class Failed(val message: String) : ReelsFeed

    data class Content(
        val items: List<MediaItem>,
        val endReached: Boolean,
        val loadingMore: Boolean,
        /** The last load-more's failure, said in plain words, or null when none is outstanding. */
        val moreFailed: String?,
        /** Rises on every refresh, so the screen can go back to the top for the new reel. */
        val generation: Int,
    ) : ReelsFeed
}

/** The upload of one picked video to Saved Messages. */
sealed interface ReelsUploadState {
    data object Idle : ReelsUploadState
    data object Uploading : ReelsUploadState

    /** [reason] says what happened; Try again re-sends the same picked video. */
    data class Failed(val reason: String) : ReelsUploadState
}

/**
 * The Reels tab's feed and upload, held by the process ([ShellViewModels] in MainActivity) rather
 * than the activity: an upload carries on while the viewer looks elsewhere, and the feed is still
 * there when they come back.
 *
 * The feed reads one chat only, Saved Messages, in pages of 100, and only while the tab is open:
 * the screen starts the load when it appears and nothing here pages on its own. A page with no
 * reel in it is walked past (up to [WALK_PAGES] pages a load), so a stretch of long videos does
 * not stall the feed, and the walk stops by itself at the chat's start.
 */
class ReelsViewModel(
    private val appContext: Context,
) : ViewModel(JobFailures.viewModelScope("Reels")) {

    private val _feed = MutableStateFlow<ReelsFeed>(ReelsFeed.Loading)
    val feed: StateFlow<ReelsFeed> = _feed.asStateFlow()

    private val _upload = MutableStateFlow<ReelsUploadState>(ReelsUploadState.Idle)
    val upload: StateFlow<ReelsUploadState> = _upload.asStateFlow()

    /** The client the feed was read with, for the inline players to stream from. */
    private val _client = MutableStateFlow<TdlClient?>(null)
    val client: StateFlow<TdlClient?> = _client.asStateFlow()

    private var chatId: Long = 0L
    private var nextFromId: Long = 0L
    private var generation: Int = 0
    private var started: Boolean = false
    private var loadJob: Job? = null
    private var moreJob: Job? = null
    private var lastPicked: Uri? = null

    /** Begins the first load, once: the screen calls this when it appears. */
    fun start() {
        if (started) return
        started = true
        refresh()
    }

    /** The first page, or the whole feed again after a failure or a sent reel. */
    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _feed.value = ReelsFeed.Loading
            try {
                val session = Td.awaitConnectedSessionOrNull(SESSION_TIMEOUT_MS) ?: run {
                    _feed.value = ReelsFeed.Failed(Failures.OFFLINE)
                    return@launch
                }
                _client.value = session.client
                val repository = ChatRepository(session.client)
                val saved = repository.savedMessages() ?: run {
                    _feed.value = ReelsFeed.Failed(Failures.OFFLINE)
                    return@launch
                }
                chatId = saved.id
                nextFromId = 0L
                val walked = walk(repository, fromId = 0L, untilReels = 1, maxPages = FIRST_WALK_PAGES)
                nextFromId = walked.next
                generation += 1
                _feed.value = ReelsFeed.Content(walked.items, walked.endReached, loadingMore = false, moreFailed = null, generation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _feed.value = ReelsFeed.Failed(Failures.humanise(e))
            }
        }
    }

    /** The next page, when the viewer nears the end of what is loaded. One at a time. */
    fun loadMore() {
        val current = _feed.value as? ReelsFeed.Content ?: return
        if (current.loadingMore || current.endReached || moreJob?.isActive == true) return
        val repository = _client.value?.let { ChatRepository(it) } ?: return
        moreJob = viewModelScope.launch {
            _feed.value = current.copy(loadingMore = true, moreFailed = null)
            try {
                val walked = walk(repository, fromId = nextFromId, untilReels = 1, maxPages = WALK_PAGES)
                nextFromId = walked.next
                // A refresh in the meantime replaces the feed: only this load's own state takes
                // the page, so a late answer never overwrites the fresh list.
                val live = _feed.value as? ReelsFeed.Content
                if (live?.generation == current.generation && live.loadingMore) {
                    _feed.value = live.copy(
                        items = live.items + walked.items,
                        endReached = walked.endReached,
                        loadingMore = false,
                        moreFailed = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val live = _feed.value as? ReelsFeed.Content
                if (live?.generation == current.generation && live.loadingMore) {
                    _feed.value = live.copy(loadingMore = false, moreFailed = Failures.humanise(e))
                }
            }
        }
    }

    /** Sends [uri] to Saved Messages. One send at a time; a second pick while one runs is ignored. */
    fun upload(uri: Uri) {
        if (_upload.value is ReelsUploadState.Uploading) return
        lastPicked = uri
        _upload.value = ReelsUploadState.Uploading
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { ReelsUpload.send(appContext, uri) }
            when (result) {
                is ReelUpload.Sent -> {
                    _upload.value = ReelsUploadState.Idle
                    refresh()
                }
                is ReelUpload.Failed -> _upload.value = ReelsUploadState.Failed(result.reason)
            }
        }
    }

    /** Try again for a failed upload: the same picked video, sent again. Nothing when none was picked. */
    fun retryUpload() {
        val uri = lastPicked ?: return
        if (_upload.value is ReelsUploadState.Uploading) return
        upload(uri)
    }

    /**
     * Pages of Saved Messages from [fromId] (0 for the newest), keeping only the reels, until
     * [untilReels] reels are found, [maxPages] pages are read, or the chat's start is reached.
     * The next page starts at the oldest message read, so nothing is passed over.
     */
    private suspend fun walk(repository: ChatRepository, fromId: Long, untilReels: Int, maxPages: Int): Walked {
        var from = fromId
        var end = false
        val found = mutableListOf<MediaItem>()
        var pages = 0
        while (pages < maxPages && found.size < untilReels && !end) {
            val page = repository.historyPage(chatId, from, PAGE_LIMIT, false)
            found += page.items.reels()
            from = page.next
            end = page.next == 0L
            pages += 1
        }
        return Walked(found, from, end)
    }

    private data class Walked(val items: List<MediaItem>, val next: Long, val endReached: Boolean)

    private companion object {
        /** One page of Saved Messages. */
        const val PAGE_LIMIT = 100

        /** How long a connection is waited for before the feed says it is offline. */
        const val SESSION_TIMEOUT_MS = 5_000L

        /** Pages walked for the first reel on opening the tab. */
        const val FIRST_WALK_PAGES = 5

        /** Pages walked per load-more, looking for the next reel. */
        const val WALK_PAGES = 8
    }
}
