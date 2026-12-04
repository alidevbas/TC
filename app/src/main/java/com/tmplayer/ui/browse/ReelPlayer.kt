package com.tmplayer.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.PlayerView
import com.tmplayer.data.Failures
import com.tmplayer.data.MediaItem
import com.tmplayer.player.TdDataSource
import com.tmplayer.player.streamType
import com.tmplayer.player.tdFileUri
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.i18n.LocalStrings
import dev.g000sha256.tdl.TdlClient
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.delay

/**
 * One reel playing inline, in the feed's vertical pager.
 *
 * This is the app's own player, not a second one: the ExoPlayer is built the way the playback
 * test builds its inline one, with the renderers PlayerActivity uses
 * ([NextRenderersFactory]) and the same TDLib data source ([TdDataSource] over `tdfile://`),
 * so a reel streams straight from Telegram like a video in the full player. No subtitles, no
 * cast, no track picking: a reel is one short video. A video cut into byte pieces
 * ([MediaItem.pieces]) is not a reel, so the joined source the full player needs is not here.
 *
 * One player per page: the pager keeps the page before and after the one showing, so the next
 * reel is already prepared when the viewer swipes to it. [playing] is true only for the page on
 * screen; a page that leaves the screen pauses, and nothing plays while the app is in the
 * background. The player is released when its page leaves the pager.
 */
@OptIn(UnstableApi::class)
@Composable
internal fun ReelPlayer(
    item: MediaItem,
    client: TdlClient,
    playing: Boolean,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val context = LocalContext.current
    val exo = remember(item, client) {
        runCatching {
            val renderers = NextRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            ExoPlayer.Builder(context, renderers)
                .setMediaSourceFactory(
                    DefaultMediaSourceFactory(
                        DefaultDataSource.Factory(context, TdDataSource.Factory(client)),
                        DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
                    ),
                )
                .build()
        }.getOrNull()
    }
    var failed by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(false) }
    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                failed = Failures.humanise(error)
                buffering = false
            }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) failed = null
            }
        }
        exo?.addListener(listener)
        onDispose {
            exo?.removeListener(listener)
            exo?.release()
        }
    }
    LaunchedEffect(exo, item) {
        loadItem(exo, item)
    }
    // Out of sight, nothing plays: paused as the app leaves the screen, resumed on its return.
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val visible = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(exo, playing, visible) {
        exo?.playWhenReady = playing && visible
    }
    var progress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(exo, playing, visible) {
        while (playing && visible) {
            val player = exo
            if (player != null) {
                val duration = player.duration
                progress = if (duration > 0) (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f) else 0f
            }
            delay(PROGRESS_TICK_MS)
        }
    }
    Box(modifier.fillMaxSize().background(Color.Black)) {
        if (exo != null) {
            AndroidView(
                factory = { PlayerView(it).apply { useController = false } },
                update = { it.player = exo },
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (buffering && failed == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier.align(Alignment.Center).size(44.dp),
            )
        }
        val reason = failed
        if (reason != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
            ) {
                Text(
                    reason,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
                Button(
                    onClick = {
                        failed = null
                        loadItem(exo, item)
                    },
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Text(s.commonTryAgain)
                }
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.25f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(2.dp)
                .padding(bottom = LocalBottomChrome.current + 4.dp),
        )
    }
}

/** The reel's video on [exo], looping, ready to play when its page is on screen. */
private fun loadItem(exo: ExoPlayer?, item: MediaItem) {
    val player = exo ?: return
    runCatching {
        player.setMediaItem(Media3Item.fromUri(tdFileUri(item.fileId, streamType(item.mimeType, item.fileName))))
        player.repeatMode = Player.REPEAT_MODE_ONE
        player.prepare()
    }
}

/** How often the progress line is read off the player. */
private const val PROGRESS_TICK_MS = 250L
