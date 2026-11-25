package com.tmplayer.ui.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.tmplayer.data.GenreGroup
import com.tmplayer.data.MediaItem
import com.tmplayer.data.VideoCorrections
import com.tmplayer.data.groupByGenre
import com.tmplayer.online.MetaResult
import com.tmplayer.online.OnlineMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * What the Categories page knows so far: the genres TMDB gave the videos it was given,
 * and whether the pass that finds them is still running.
 */
data class GenreGroupsState(val groups: List<GenreGroup>, val resolving: Boolean)

/**
 * The genres of [videos], resolved in the background for the Categories page, two titles
 * at a time and only while no video plays ([HomeViewModel.untilIdle], the same gate as
 * Home's poster prefetch, so the pass never steals the line or the CPU from playback).
 *
 * A title's genres come from its TMDB details ([OnlineMetadata.extras]), read from the
 * memory and disk caches where an earlier visit already fetched them, so a second visit
 * costs no request at all. A title TMDB does not know, or whose details say nothing, is
 * skipped and the rest go on. The groups land as they are found, most videos first.
 */
@Composable
fun rememberGenreGroups(videos: List<MediaItem>, model: HomeViewModel): GenreGroupsState {
    var groups by remember { mutableStateOf<List<GenreGroup>>(emptyList()) }
    var resolving by remember { mutableStateOf(false) }
    LaunchedEffect(videos) {
        val online = OnlineMetadata.current
        if (online == null || videos.isEmpty()) {
            groups = emptyList()
            resolving = false
            return@LaunchedEffect
        }
        resolving = true
        val gate = Semaphore(GENRE_PARALLEL)
        val lock = Mutex()
        val resolved = mutableListOf<Pair<MediaItem, List<String>>>()
        coroutineScope {
            videos.forEach { item ->
                launch(Dispatchers.IO) {
                    gate.withPermit {
                        model.untilIdle()
                        val query = VideoCorrections.queryOf(item) ?: return@withPermit
                        val info = (online.peek(query) as? MetaResult.Found)?.info
                            ?: runCatching { online.lookup(query) as? MetaResult.Found }
                                .getOrNull()?.info ?: return@withPermit
                        val genres = runCatching { online.extras(info)?.genres.orEmpty() }
                            .getOrNull().orEmpty()
                            .map { it.trim() }.filter { it.isNotBlank() }
                        if (genres.isEmpty()) return@withPermit
                        val snapshot = lock.withLock {
                            resolved += item to genres
                            resolved.toList()
                        }
                        withContext(Dispatchers.Main) { groups = groupByGenre(snapshot) }
                    }
                }
            }
        }
        resolving = false
    }
    return GenreGroupsState(groups, resolving)
}

/** Titles whose genres are looked up at once, under Home's own prefetch: TMDB's spacing is shared with it. */
private const val GENRE_PARALLEL = 2
