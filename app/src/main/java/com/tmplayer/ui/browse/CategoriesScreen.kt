package com.tmplayer.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tmplayer.data.ChatCategory
import com.tmplayer.data.ChatKind
import com.tmplayer.data.ChatSummary
import com.tmplayer.data.categorizeChats
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Tone

/**
 * The Categories page, reached from the phone's bottom bar: every chat as a category tile,
 * grouped by kind (channels, then groups, then people), so the viewer browses by channel
 * rather than by the search. A tile opens that chat's videos, as its row on the Chats page
 * does. The list pages the same way the Chats page does, so a large account reads its older
 * chats as the grid's end comes near.
 *
 * On a television there is no bottom bar, so this page is a phone page in this pass: the same
 * chats are one tap away on the television's rail, under Chats.
 */
@Composable
internal fun CategoriesScreen(
    chats: List<ChatSummary>,
    favorites: Set<Long>,
    launchChatId: Long = 0L,
    paging: ChatPaging = ChatPaging(),
    /** Reads the chat list's next chats, as its end comes near. */
    onMoreChats: () -> Unit = {},
    onOpenChat: (ChatSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val groups = remember(chats) { categorizeChats(chats) }
    val gridState = rememberLazyGridState()
    TouchPage(TouchPageSpec(current = TouchDestination.Categories))
    ScrollToTopOnReselect(TouchDestination.Categories) { animate -> gridState.toTop(animate) }
    // Telegram's older chats read as the end of the grid comes near, a screen ahead.
    val readMore = paging.more && !paging.loading && paging.failure == null
    com.tmplayer.ui.components.LoadMoreAhead(gridState, readMore, onLoadMore = onMoreChats)

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 16.dp,
            bottom = LocalBottomChrome.current + 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().background(Tone.background),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(s.browseTabCategoriesHeading, style = MaterialTheme.typography.titleLarge, color = Tone.text)
                Text(s.browseTabCategoriesBlurb, style = MaterialTheme.typography.bodyMedium, color = Tone.muted)
                Text(
                    s.browseChatsCount(chats.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tone.muted,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (chats.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                if (paging.loading) {
                    CategoriesSkeleton()
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth().padding(top = 64.dp),
                    ) {
                        Icon(TmIcons.Grid, contentDescription = null, tint = Tone.muted, modifier = Modifier.size(64.dp))
                        Text(
                            s.browseTabCategoriesBlurb,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Tone.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 16.dp),
                        )
                        // A first read that failed says so, with Try again, rather than
                        // looking like an account with no chats.
                        com.tmplayer.ui.components.PageFoot(paging.loading, paging.failure, onRetry = onMoreChats) {
                            CategoriesSkeleton()
                        }
                    }
                }
            }
        } else {
            groups.forEach { (category, groupChats) ->
                item(span = { GridItemSpan(2) }) {
                    Text(
                        category.label(),
                        style = MaterialTheme.typography.titleSmall,
                        color = Tone.muted,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                }
                items(groupChats, key = { it.id }) { chat ->
                    ChatTile(
                        chat = chat,
                        favorite = chat.id in favorites,
                        opensOnLaunch = chat.id == launchChatId,
                        onClick = { onOpenChat(chat) },
                        // The hold menu is the Chats page's for now: a tile's hold opens the
                        // menu for starring or removing that chat, which lives on that page.
                        onHold = {},
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item(span = { GridItemSpan(2) }) {
                com.tmplayer.ui.components.PageFoot(paging.loading, paging.failure, onRetry = onMoreChats) {
                    CategoriesSkeleton()
                }
            }
        }
    }
}

/** A group's heading: the kind's own word for it, in the UI language. */
private fun ChatCategory.label(): String = when (this) {
    ChatCategory.Channels -> ChatKind.Channel.label
    ChatCategory.Groups -> ChatKind.Group.label
    ChatCategory.People -> ChatKind.Direct.label
}

/** Placeholder tiles while the next chats are read. */
@Composable
private fun CategoriesSkeleton() {
    val shimmer = com.tmplayer.ui.components.rememberShimmer()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            com.tmplayer.ui.components.SkeletonBox(
                shimmer,
                Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(16.dp)),
            )
        }
    }
}
