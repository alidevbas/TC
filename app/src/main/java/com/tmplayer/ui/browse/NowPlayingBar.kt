package com.tmplayer.ui.browse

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmplayer.data.MediaItem
import com.tmplayer.data.MediaText
import com.tmplayer.data.OfflineDownloads
import com.tmplayer.data.SettingsStore
import com.tmplayer.ui.components.MediaPreview
import com.tmplayer.ui.components.rememberToast
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Corner
import kotlinx.coroutines.launch

/**
 * The mini player above the bottom bar, and the full now playing screen behind it.
 *
 * The bar shows only while a track is loaded: the title and performer, a play and pause button,
 * and a progress line. Tapping anywhere else on it opens the full screen, a full-screen dialog
 * owned by this file: the big title and performer, a seek bar, previous, play and next, shuffle
 * and repeat, a download button for the track, and the queue, where a tap jumps to that track.
 */
@Composable
fun NowPlayingBar(viewModel: MusicPlayerViewModel) {
    val s = LocalStrings.current
    val current by viewModel.current.collectAsStateWithLifecycle()
    val track = current ?: return
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionSec by viewModel.positionSec.collectAsStateWithLifecycle()
    val durationSec by viewModel.durationSec.collectAsStateWithLifecycle()
    val display = trackDisplay(track)
    var expanded by remember { mutableStateOf(false) }
    // The track went away underneath (the notification swiped, the app swiped): the full screen
    // goes with it rather than standing over an empty bar.
    LaunchedEffect(current) {
        if (current == null) expanded = false
    }
    val progress = if (durationSec > 0) positionSec.toFloat() / durationSec else 0f
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 4.dp,
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { expanded = true }.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MediaPreview(
                    miniThumbnail = track.miniThumbnail,
                    thumbnailFileId = track.thumbnailFileId,
                    fallbackLabel = display.title,
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(Corner.Small)),
                    showCoverTitle = false,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        display.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (display.performer.isNotBlank()) {
                        Text(
                            display.performer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { viewModel.togglePlay() }) {
                    Icon(
                        if (isPlaying) TmIcons.Pause else TmIcons.Play,
                        contentDescription = if (isPlaying) s.playerPause else s.playerPlay,
                    )
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
        }
    }
    if (expanded) {
        NowPlayingScreen(viewModel = viewModel, onClose = { expanded = false })
    }
}

/** The full now playing screen: seek, transport, shuffle and repeat, download, and the queue. */
@Composable
private fun NowPlayingScreen(viewModel: MusicPlayerViewModel, onClose: () -> Unit) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val toast = rememberToast()
    val scope = rememberCoroutineScope()
    val current by viewModel.current.collectAsStateWithLifecycle()
    val track = current ?: return
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val positionSec by viewModel.positionSec.collectAsStateWithLifecycle()
    val durationSec by viewModel.durationSec.collectAsStateWithLifecycle()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val currentIndex by viewModel.currentIndex.collectAsStateWithLifecycle()
    val shuffle by viewModel.shuffle.collectAsStateWithLifecycle()
    val repeat by viewModel.repeat.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val display = trackDisplay(track)
    // The seek bar's own value while a thumb is held, so it does not fight the ticking clock.
    var dragging by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(track.id) {
        dragging = null
    }
    val shownPosition = dragging ?: positionSec
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(TmIcons.ChevronDown, contentDescription = s.commonClose)
                    }
                    Text(s.musicNowPlaying, style = MaterialTheme.typography.titleMedium)
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    MediaPreview(
                        miniThumbnail = track.miniThumbnail,
                        thumbnailFileId = track.thumbnailFileId,
                        fallbackLabel = display.title,
                        modifier = Modifier.size(200.dp).clip(RoundedCornerShape(Corner.Large)),
                        showCoverTitle = false,
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(
                        display.title,
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (display.performer.isNotBlank()) {
                        Text(
                            display.performer,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(24.dp))
                    Slider(
                        value = shownPosition.toFloat(),
                        onValueChange = { dragging = it.toInt() },
                        valueRange = 0f..durationSec.toFloat().coerceAtLeast(1f),
                        onValueChangeFinished = {
                            dragging?.let { viewModel.seekTo(it) }
                            dragging = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            MediaText.formatDuration(shownPosition),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            MediaText.formatDuration(durationSec),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val failure = error
                    if (failure != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                failure,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { viewModel.clearError() }) {
                                Icon(TmIcons.Close, contentDescription = s.commonDismiss)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = { viewModel.toggleShuffle() }) {
                            Icon(
                                TmIcons.Shuffle,
                                contentDescription = s.musicShuffle,
                                tint = if (shuffle) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                            )
                        }
                        IconButton(onClick = { viewModel.previous() }) {
                            Icon(TmIcons.SkipPrevious, contentDescription = s.playerPrevious)
                        }
                        IconButton(
                            onClick = { viewModel.togglePlay() },
                            modifier = Modifier.size(64.dp),
                        ) {
                            Icon(
                                if (isPlaying) TmIcons.Pause else TmIcons.Play,
                                contentDescription = if (isPlaying) s.playerPause else s.playerPlay,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        IconButton(onClick = { viewModel.next() }) {
                            Icon(TmIcons.SkipNext, contentDescription = s.playerNext)
                        }
                        IconButton(onClick = { viewModel.cycleRepeat() }) {
                            Box(Modifier.size(24.dp)) {
                                Icon(
                                    TmIcons.Repeat,
                                    contentDescription = when (repeat) {
                                        MusicRepeatMode.Off -> s.musicRepeatOff
                                        MusicRepeatMode.All -> s.musicRepeatAll
                                        MusicRepeatMode.One -> s.musicRepeatOne
                                    },
                                    tint = if (repeat != MusicRepeatMode.Off) MaterialTheme.colorScheme.primary else LocalContentColor.current,
                                )
                                if (repeat == MusicRepeatMode.One) {
                                    Text(
                                        "1",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.align(Alignment.BottomEnd),
                                    )
                                }
                            }
                        }
                    }
                    if (track.canBeSaved) {
                        DownloadRow(
                            track = track,
                            onDownload = {
                                scope.launch {
                                    queueDownloads(context, SettingsStore(context), listOf(track)) { "" }
                                        ?.let(toast)
                                }
                            },
                        )
                    }
                }
                Text(
                    s.musicQueue,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                LazyColumn(
                    Modifier.weight(1f),
                    // The queue ends above the navigation bar, so the last row is never half
                    // under it.
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    itemsIndexed(items = queue, key = { _, item -> item.id }) { index, item ->
                        QueueRow(
                            item = item,
                            isCurrent = index == currentIndex,
                            onClick = { viewModel.playAt(index) },
                        )
                    }
                }
            }
        }
    }
}

/**
 * The track's download button: Download, a spinner while it is coming down, Downloaded once
 * its copy is in the Downloads folder. The press goes through the app's own download queue
 * ([queueDownloads]), so the room check, the watch cache and the queue are the same as a
 * video's; a chat that restricts saving hides the button altogether ([MediaItem.canBeSaved]).
 */
@Composable
private fun DownloadRow(track: MediaItem, onDownload: () -> Unit) {
    val s = LocalStrings.current
    val downloads by OfflineDownloads.active.collectAsStateWithLifecycle()
    val downloading = downloads.containsKey(track.fileId)
    val downloaded = track.locality == MediaItem.Locality.Downloaded
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when {
            downloading -> {
                CircularProgressIndicator(
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    s.musicDownload,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            downloaded -> {
                Icon(TmIcons.Check, contentDescription = null)
                Text(
                    s.musicDownloaded,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            else -> {
                IconButton(onClick = onDownload) {
                    Icon(TmIcons.Download, contentDescription = s.musicDownload)
                }
                Text(s.musicDownload, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** One queue row: the title and performer, the length, and the playing one in the accent. */
@Composable
private fun QueueRow(item: MediaItem, isCurrent: Boolean, onClick: () -> Unit) {
    val display = trackDisplay(item)
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                display.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            )
            if (display.performer.isNotBlank()) {
                Text(
                    display.performer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            MediaText.formatDuration(item.durationSec),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}
