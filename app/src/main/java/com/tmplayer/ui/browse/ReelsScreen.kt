package com.tmplayer.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.components.isTouch
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Tone
import kotlinx.coroutines.launch

/**
 * The Reels page: short vertical videos from Saved Messages, on the phone's bar and the
 * television's bar alike.
 *
 * A full-screen vertical pager: swipe up and down on touch, D-pad Up and Down on a television.
 * The page on screen plays, the pages beside it are already prepared, a tap pauses and resumes,
 * and only the video shows, with a thin progress line and the upload button over it.
 *
 * The feed is Saved Messages read newest first, kept to the videos that are reels
 * ([ReelsViewModel]), paging on as the viewer nears the end. The phone's tab pager keeps the
 * neighbouring tabs composed, so the feed starts, and a reel plays, only while this tab is the
 * one on screen. The upload button stays visible while a send is in flight (disabled), and a
 * failed send or a failed page says what happened with Try again. A video longer than a reel
 * still uploads: it sits in Saved Messages, it only does not show in the feed.
 *
 * On a television there is no bottom bar, so the page is reached from the top bar's Reels tab,
 * and the bar stays over it with the tab lit, the same as Downloads. The pager takes the focus
 * when the tab opens, so Up and Down page at once; Up on the first reel hands the focus up to
 * the upload button or the bar, and OK on the pager pauses and resumes. Back from the page
 * returns to Home.
 */
@Composable
internal fun ReelsScreen(
    viewModel: ReelsViewModel,
    onUpload: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val touch = isTouch()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val upload by viewModel.upload.collectAsStateWithLifecycle()
    val client by viewModel.client.collectAsStateWithLifecycle()
    TouchPage(TouchPageSpec(current = TouchDestination.Reels))
    // The phone's tab pager keeps the neighbouring tabs composed: the feed starts, and a reel
    // plays, only while this tab is the one on screen. On a television the screen stands alone,
    // so the default (on screen) holds.
    val onScreen = LocalPageOnScreen.current
    LaunchedEffect(onScreen) { if (onScreen) viewModel.start() }

    val content = feed as? ReelsFeed.Content
    val items = content?.items.orEmpty()
    val pagerState = rememberPagerState(initialPage = 0) { items.size.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()
    val latestItems by rememberUpdatedState(items)
    val latestEnd by rememberUpdatedState(content?.endReached ?: false)
    // Near the end of what is loaded, the next page is read, so the feed does not stop.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            val list = latestItems
            if (list.isNotEmpty() && page >= (list.size - 2).coerceAtLeast(0) && !latestEnd) viewModel.loadMore()
        }
    }
    // The tab pressed again, or the feed refreshed after a sent reel, goes back to the top.
    ScrollToTopOnReselect(TouchDestination.Reels) { animate ->
        if (animate) pagerState.animateScrollToPage(0) else pagerState.scrollToPage(0)
    }
    val generation = content?.generation ?: 0
    LaunchedEffect(generation) { pagerState.scrollToPage(0) }

    var paused by remember { mutableStateOf(false) }
    val currentPage = pagerState.currentPage
    // A new reel plays, and a return to the tab plays again: a pause is for the reel it was
    // pressed on, not the next one, and not one left behind on another tab.
    LaunchedEffect(currentPage, onScreen) { paused = false }

    val pagerFocus = remember { FocusRequester() }
    var pagerFocused by remember { mutableStateOf(false) }
    // The remote lands on the pager when the tab opens, so Up and Down page at once.
    LaunchedEffect(touch) {
        if (touch) return@LaunchedEffect
        runCatching { pagerFocus.requestFocus() }
    }
    // Television keys, seen before the focused child: Up and Down page while the pager holds the
    // focus, OK pauses and resumes. Anything else is left to the focus system, so Up on the first
    // reel moves up to the upload button or the bar, and OK on the button uploads.
    val keyModifier = if (touch) {
        Modifier
    } else {
        Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            if (!pagerFocused) return@onPreviewKeyEvent false
            when (event.key) {
                Key.DirectionDown -> {
                    if (currentPage < items.size - 1) {
                        scope.launch { pagerState.animateScrollToPage(currentPage + 1) }
                        true
                    } else {
                        false
                    }
                }
                Key.DirectionUp -> {
                    if (currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(currentPage - 1) }
                        true
                    } else {
                        false
                    }
                }
                Key.DirectionCenter, Key.Enter -> {
                    paused = !paused
                    true
                }
                else -> false
            }
        }
    }

    Box(modifier.fillMaxSize().then(keyModifier)) {
        val failedUpload = upload as? ReelsUploadState.Failed
        when (val shown = feed) {
            is ReelsFeed.Loading -> {
                CircularProgressIndicator(
                    color = Tone.text,
                    strokeWidth = 3.dp,
                    modifier = Modifier.align(Alignment.Center).size(44.dp),
                )
            }
            is ReelsFeed.Failed -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                ) {
                    Text(
                        shown.message,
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
            is ReelsFeed.Content -> {
                if (items.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    ) {
                        Icon(
                            TmIcons.Play,
                            contentDescription = null,
                            tint = Tone.muted,
                            modifier = Modifier.size(64.dp),
                        )
                        Text(
                            s.browseReelsEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 12.dp),
                        )
                        Text(
                            s.browseReelsEmptyHint,
                            style = MaterialTheme.typography.bodySmall,
                            color = Tone.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                } else {
                    VerticalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .focusRequester(pagerFocus)
                            .onFocusChanged { pagerFocused = it.isFocused }
                            .focusable(enabled = !touch),
                    ) { page ->
                        val item = items.getOrNull(page) ?: return@VerticalPager
                        val td = client ?: return@VerticalPager
                        val tapSource = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black)
                                .then(
                                    if (touch) {
                                        Modifier.clickable(
                                            interactionSource = tapSource,
                                            indication = null,
                                            role = Role.Button,
                                            onClickLabel = s.commonPause,
                                            onClick = { if (page == currentPage) paused = !paused },
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                        ) {
                            // Off screen the page stays black and holds no player: nothing
                            // buffers or plays for a tab the viewer is not on.
                            if (onScreen) {
                                ReelPlayer(
                                    item = item,
                                    client = td,
                                    playing = page == currentPage && !paused,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            if (page == currentPage && paused) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(72.dp)
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.6f)),
                                ) {
                                    Icon(
                                        TmIcons.Play,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                if (shown.loadingMore && failedUpload == null) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 3.dp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = LocalBottomChrome.current + 16.dp)
                            .size(32.dp),
                    )
                }
                val moreReason = shown.moreFailed
                if (moreReason != null && failedUpload == null) {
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
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.6f))
                                .padding(horizontal = 16.dp, vertical = 10.dp),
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
        if (failedUpload != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(bottom = LocalBottomChrome.current + 16.dp)
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    s.browseReelsUploadFailed,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
                Text(
                    failedUpload.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Button(
                    onClick = { viewModel.retryUpload() },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(s.commonTryAgain)
                }
            }
        }
        // The upload button stays visible while a send is in flight, disabled, at the top on a
        // phone (clear of the tab bar) and at the bottom on a television (clear of the top bar).
        val uploading = upload is ReelsUploadState.Uploading
        Button(
            onClick = onUpload,
            enabled = !uploading,
            modifier = Modifier
                .align(if (touch) Alignment.TopEnd else Alignment.BottomEnd)
                .then(
                    if (touch) {
                        Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)
                    } else {
                        Modifier.padding(24.dp)
                    },
                ),
        ) {
            Icon(TmIcons.Add, contentDescription = null)
            Text(
                if (uploading) s.browseReelsUploading else s.browseReelsUpload,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}
