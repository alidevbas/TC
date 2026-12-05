package com.tmplayer.ui.browse

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmplayer.data.MediaItem
import com.tmplayer.data.MediaMapper
import com.tmplayer.data.trackPerformer
import com.tmplayer.data.trackTitle
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.components.MediaPreview
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Corner
import com.tmplayer.ui.theme.Tone

/**
 * The Music page: the tracks of the channels the viewer picked, on the phone's bar and the
 * television's bar alike.
 *
 * A list, newest first: each row is a track, its cover art where the message carries one and
 * a letter tile where it does not, tapping one selects it for the player (the player itself is
 * not this screen: see [MusicViewModel.selectTrack]), and the star on a row keeps it in the
 * music favourites. The row of the track now playing carries its bars over its art. The search
 * field looks through what is loaded, and the Favourites switch shows only the starred tracks.
 * The Channels button opens the picker, which lives inside this tab ([MusicChannelsScreen]),
 * and an empty library says so with a way to open it. Tapping a track selects it for the
 * player (the player itself is not this screen: see [MusicViewModel.selectTrack]); the selected
 * row takes the accent, and the player's own now playing bar ([NowPlayingBar]) shows above the
 * tab bar once it loads the track.
 *
 * The phone's tab pager keeps the neighbouring tabs composed, so the library starts only while
 * this tab is the one on screen. Paging reads on as the viewer nears the end of what is loaded.
 *
 * @param isPlaying whether the player is playing now: the selected row's bars move only then.
 * The television's page leaves it off, so its rows keep the accent alone.
 */
@Composable
internal fun MusicScreen(viewModel: MusicViewModel, isPlaying: Boolean = false) {
    val s = LocalStrings.current
    TouchPage(TouchPageSpec(current = TouchDestination.Music))
    val onScreen = LocalPageOnScreen.current
    LaunchedEffect(onScreen) { if (onScreen) viewModel.start() }

    val library by viewModel.library.collectAsStateWithLifecycle()
    val visible by viewModel.visibleTracks.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val favouritesOnly by viewModel.favouritesOnly.collectAsStateWithLifecycle()
    val favourites by viewModel.musicFavorites.collectAsStateWithLifecycle()
    val channels by viewModel.channels.collectAsStateWithLifecycle()
    val selected by viewModel.selectedTrack.collectAsStateWithLifecycle()
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        MusicChannelsScreen(viewModel = viewModel, onClose = { showPicker = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                s.browseTabMusicHeading,
                style = MaterialTheme.typography.titleLarge,
                color = Tone.text,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { showPicker = true }) {
                Text(s.musicChannelsTitle)
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { viewModel.search(it) },
                singleLine = true,
                placeholder = { Text(s.musicSearch) },
                leadingIcon = { Icon(TmIcons.Search, contentDescription = null) },
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilterChip(
                selected = favouritesOnly,
                onClick = { viewModel.setFavouritesOnly(!favouritesOnly) },
                label = { Text(s.musicFavourites) },
                leadingIcon = {
                    Icon(
                        if (favouritesOnly) TmIcons.Star else TmIcons.StarOutline,
                        contentDescription = null,
                        modifier = Modifier.size(FilterChipDefaults.IconSize),
                    )
                },
            )
        }

        val content = library as? MusicLibrary.Content
        val failed = library as? MusicLibrary.Failed
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                library is MusicLibrary.Loading -> {
                    CircularProgressIndicator(
                        color = Tone.text,
                        strokeWidth = 3.dp,
                        modifier = Modifier.align(Alignment.Center).size(44.dp),
                    )
                }
                failed != null -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    ) {
                        Text(
                            failed.message,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = { viewModel.refresh() },
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text(s.commonTryAgain)
                        }
                    }
                }
                content != null -> {
                    when {
                        // Nothing picked yet: the library is empty because there is nowhere to
                        // read from, and the button opens the picker.
                        channels.isNullOrEmpty() -> {
                            MusicEmpty(
                                title = s.musicEmpty,
                                hint = s.musicEmptyHint,
                                action = s.musicAddChannels,
                                onAction = { showPicker = true },
                            )
                        }
                        // Channels picked, nothing found in the pages read so far: more pages
                        // may hold music, so the button reads on rather than opening the picker.
                        content.items.isEmpty() && !content.endReached -> {
                            MusicEmpty(
                                title = s.musicEmpty,
                                hint = null,
                                action = s.commonKeepLooking,
                                onAction = { viewModel.loadMore() },
                            )
                        }
                        // Channels picked and read to their start, still nothing: the picker is
                        // the way out, to pick channels that hold music.
                        content.items.isEmpty() -> {
                            MusicEmpty(
                                title = s.musicEmpty,
                                hint = s.musicEmptyHint,
                                action = s.musicAddChannels,
                                onAction = { showPicker = true },
                            )
                        }
                        visible.isEmpty() && query.isNotBlank() -> {
                            MusicEmpty(title = s.musicNoResults, hint = null, action = null, onAction = {})
                        }
                        visible.isEmpty() && favouritesOnly -> {
                            MusicEmpty(title = s.musicNoFavourites, hint = null, action = null, onAction = {})
                        }
                        else -> {
                            MusicTrackList(
                                tracks = visible,
                                favourites = favourites,
                                selected = selected,
                                isPlaying = isPlaying,
                                loadingMore = content.loadingMore,
                                endReached = content.endReached,
                                moreFailed = content.moreFailed,
                                onLoadMore = { viewModel.loadMore() },
                                onSelect = { viewModel.selectTrack(it) },
                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                            )
                        }
                    }
                    if (content.loadingMore) {
                        CircularProgressIndicator(
                            color = Tone.text,
                            strokeWidth = 3.dp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = LocalBottomChrome.current + 16.dp)
                                .size(32.dp),
                        )
                    }
                    val moreReason = content.moreFailed
                    if (moreReason != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(bottom = LocalBottomChrome.current + 16.dp)
                                .padding(horizontal = 24.dp),
                        ) {
                            Text(
                                moreReason,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = { viewModel.loadMore() },
                                modifier = Modifier.padding(top = 8.dp),
                            ) {
                                Text(s.commonTryAgain)
                            }
                        }
                    }
                }
            }
        }

        // The selection showing is the row itself: the tapped track's title and icon take the
        // accent, so the viewer sees what is selected. The now playing bar is the player's own
        // ([NowPlayingBar]); nothing here starts playback or duplicates it.
    }
}

/** The empty library, or an empty search, said plainly with a way out where there is one. */
@Composable
private fun MusicEmpty(
    title: String,
    hint: String?,
    action: String?,
    onAction: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().padding(24.dp),
    ) {
        Spacer(Modifier.weight(1f))
        Icon(
            TmIcons.Play,
            contentDescription = null,
            tint = Tone.muted,
            modifier = Modifier.size(64.dp),
        )
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 12.dp),
        )
        if (hint != null) {
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = Tone.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (action != null) {
            Button(
                onClick = onAction,
                modifier = Modifier.padding(top = 12.dp),
            ) {
                Text(action)
            }
        }
        Spacer(Modifier.weight(1f))
    }
}

/** The track rows, paging on as the viewer nears the end of what is loaded. */
@Composable
private fun MusicTrackList(
    tracks: List<MediaItem>,
    favourites: Set<String>,
    selected: MediaItem?,
    isPlaying: Boolean,
    loadingMore: Boolean,
    endReached: Boolean,
    moreFailed: String?,
    onLoadMore: () -> Unit,
    onSelect: (MediaItem) -> Unit,
    onToggleFavorite: (MediaItem) -> Unit,
) {
    val listState = rememberLazyListState()
    // The tab pressed again goes back to the top.
    ScrollToTopOnReselect(TouchDestination.Music) { animate ->
        if (animate) listState.animateScrollToItem(0) else listState.scrollToItem(0)
    }
    val latestEnd by rememberUpdatedState(endReached)
    val latestLoading by rememberUpdatedState(loadingMore)
    val latestFailed by rememberUpdatedState(moreFailed)
    // The snapshot reads the list from the state in hand, so a refresh that replaces it while
    // the effect runs never pages the list that is gone.
    val latestTracks by rememberUpdatedState(tracks)
    // Near the end of what is loaded, the next page is read, so the list does not stop.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }.collect { last ->
            val list = latestTracks
            if (last != null && list.isNotEmpty() && last >= (list.size - 5).coerceAtLeast(0) &&
                !latestEnd && !latestLoading && latestFailed == null
            ) {
                onLoadMore()
            }
        }
    }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // The list ends above the tabs and the mini player, so the last tracks are never
        // half under them.
        contentPadding = PaddingValues(bottom = LocalBottomChrome.current + 16.dp),
    ) {
        items(tracks, key = { it.id }) { track ->
            MusicTrackRow(
                track = track,
                isFavorite = track.id in favourites,
                isSelected = track.id == selected?.id,
                isPlaying = isPlaying && track.id == selected?.id,
                onSelect = { onSelect(track) },
                onToggleFavorite = { onToggleFavorite(track) },
            )
        }
    }
}

/** One track: its cover art, its title and performer, its length, and its star. Tapping selects it. */
@Composable
private fun MusicTrackRow(
    track: MediaItem,
    isFavorite: Boolean,
    isSelected: Boolean,
    isPlaying: Boolean,
    onSelect: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val s = LocalStrings.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Box(
            Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(Corner.Small)),
        ) {
            MediaPreview(
                miniThumbnail = track.miniThumbnail,
                thumbnailFileId = track.thumbnailFileId,
                fallbackLabel = track.trackTitle(),
                modifier = Modifier.fillMaxSize(),
                showCoverTitle = false,
            )
            if (isPlaying) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                ) {
                    PlayingBars()
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.trackTitle(),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSelected) Tone.accent else Tone.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val performer = track.trackPerformer()
            if (performer.isNotBlank()) {
                Text(
                    performer,
                    style = MaterialTheme.typography.bodySmall,
                    color = Tone.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            MediaMapper.formatDuration(track.durationSec),
            style = MaterialTheme.typography.bodySmall,
            color = Tone.muted,
            modifier = Modifier.padding(start = 12.dp),
        )
        IconButton(onClick = onToggleFavorite) {
            Icon(
                if (isFavorite) TmIcons.Star else TmIcons.StarOutline,
                contentDescription = s.musicFavourites,
                tint = if (isFavorite) Tone.accent else Tone.muted,
            )
        }
    }
}

/** Three bars that rise and fall while a track plays, over its art. */
@Composable
private fun PlayingBars() {
    val transition = rememberInfiniteTransition(label = "playing")
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.height(12.dp),
    ) {
        listOf(520, 640, 470).forEachIndexed { index, duration ->
            val height by transition.animateFloat(
                initialValue = 4f,
                targetValue = 12f,
                animationSpec = infiniteRepeatable(
                    animation = tween(duration, easing = FastOutSlowInEasing, delayMillis = index * 130),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar$index",
            )
            Box(
                Modifier
                    .width(3.dp)
                    .height(height.dp)
                    .background(Color.White, RoundedCornerShape(1.dp)),
            )
        }
    }
}
