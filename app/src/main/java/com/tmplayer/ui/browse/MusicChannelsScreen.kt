package com.tmplayer.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmplayer.data.ChatSummary
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Tone

/**
 * The music channel picker, hosted inside the Music tab: the account's channels, ticked, for
 * the music library to read.
 *
 * It follows the Add chats picker ([AddChatsPage]): a search field over the list, a tick per
 * row, and Done writing the whole choice at once. It is simpler on purpose: no video counts
 * and no Recommended band, since a music channel is picked by name and the library reads
 * whatever it holds. The ticks live only in the picker until Done: Back or Cancel leaves the
 * stored choice as it was. Done writes the choice and reads the library again from the new
 * channels, then the picker closes.
 *
 * Only channels are offered: music comes from channels, and a group or a chat is not one.
 * A channel the viewer left, or one Telegram deleted, keeps its stored id until it is unticked
 * here; the library simply reads nothing from it.
 */
@Composable
internal fun MusicChannelsScreen(
    viewModel: MusicViewModel,
    onClose: () -> Unit,
) {
    val s = LocalStrings.current
    val picker by viewModel.picker.collectAsStateWithLifecycle()
    val stored by viewModel.channels.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }

    // The ticks start from the stored choice, once the store has answered it. A tick made
    // before the read lands is kept: the stored ids are added to it, never replace it.
    var ticked by remember { mutableStateOf<Set<Long>?>(null) }
    LaunchedEffect(stored) {
        if (ticked == null && stored != null) ticked = stored
    }
    val current = ticked ?: emptySet()

    LaunchedEffect(Unit) { viewModel.loadPicker() }
    BackHandler(onBack = onClose)

    Column(Modifier.fillMaxSize()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                s.musicChannelsTitle,
                style = MaterialTheme.typography.titleLarge,
                color = Tone.text,
                modifier = Modifier.weight(1f),
            )
            OutlinedButton(onClick = onClose) {
                Text(s.commonCancel)
            }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = {
                    viewModel.saveMusicChannels(current)
                    onClose()
                },
            ) {
                Text(s.commonDone)
            }
        }
        Text(
            s.musicChannelsHint,
            style = MaterialTheme.typography.bodySmall,
            color = Tone.muted,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(MAX_PICKER_QUERY) },
            singleLine = true,
            placeholder = { Text(s.musicSearch) },
            leadingIcon = { Icon(TmIcons.Search, contentDescription = null) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        )

        val shown = picker as? MusicPicker.Content
        val failed = picker as? MusicPicker.Failed
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                picker is MusicPicker.Loading -> {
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
                            onClick = { viewModel.loadPicker() },
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text(s.commonTryAgain)
                        }
                    }
                }
                shown != null -> {
                    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
                    val rows = shown.channels.filter { channel ->
                        words.all { word -> channel.title.lowercase().contains(word) }
                    }
                    if (rows.isEmpty()) {
                        Text(
                            s.musicChannelsHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Tone.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                        )
                    } else {
                        LazyColumn(
                            Modifier.fillMaxSize(),
                            // The list ends above the tabs and the mini player, so the last
                            // channels are never half under them.
                            contentPadding = PaddingValues(bottom = LocalBottomChrome.current + 16.dp),
                        ) {
                            items(rows, key = { it.id }) { channel ->
                                MusicChannelRow(
                                    channel = channel,
                                    ticked = channel.id in current,
                                    onToggle = {
                                        ticked = if (channel.id in current) current - channel.id else current + channel.id
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One channel: its title and its kind, with a tick when it feeds the library. */
@Composable
private fun MusicChannelRow(
    channel: ChatSummary,
    ticked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                channel.title,
                style = MaterialTheme.typography.bodyLarge,
                color = Tone.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                channel.kind.label,
                style = MaterialTheme.typography.bodySmall,
                color = Tone.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (ticked) {
            Icon(
                TmIcons.Check,
                contentDescription = null,
                tint = Tone.accent,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private const val MAX_PICKER_QUERY = 100
