package com.tmplayer.ui.browse

import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tmplayer.data.GenreGroup
import com.tmplayer.data.MediaItem
import com.tmplayer.ui.components.CoverArt
import com.tmplayer.ui.components.GeneratedCover
import com.tmplayer.ui.components.LocalBottomChrome
import com.tmplayer.ui.components.LocalStrings
import com.tmplayer.ui.components.TmIcons
import com.tmplayer.ui.theme.Tone

/**
 * The Categories page: the viewer's videos as genre cards (Comedy, Drama, and the rest),
 * each opening that genre's videos, on the phone's bar and the television's bar alike.
 *
 * The genres are TMDB's, for the videos Home already knows ([videos]): the newest across
 * every chat, the starred chats', and the viewer's own lists. They are found in the
 * background, two titles at a time and only while no video plays, and land as they are
 * found, most videos first, so the page is never held up by the pass. A video TMDB does
 * not know stands nowhere; a film that is both comedy and drama stands in both.
 *
 * On a television there is no bottom bar, so the page is reached from the top bar's
 * Categories tab, and the bar stays over it with the tab lit, the same as Downloads.
 * The genre a card opens is kept across a rotation; Back from it returns to the cards,
 * and Back from the cards returns to Home.
 */
@Composable
internal fun CategoriesScreen(
    videos: List<MediaItem>,
    model: HomeViewModel,
    onPlay: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberGenreGroups(videos, model)
    var openGenre by rememberSaveable { mutableStateOf<String?>(null) }
    val open = openGenre?.let { name -> state.groups.firstOrNull { it.name == name } }
    TouchPage(TouchPageSpec(current = TouchDestination.Categories))
    if (open != null) {
        BackHandler(onBack = { openGenre = null })
        GenreVideosPage(genre = open, onPlay = onPlay, modifier = modifier)
    } else {
        GenreCardsPage(state = state, onOpenGenre = { openGenre = it }, modifier = modifier)
    }
}

/** How many videos the genre pass looks at: the newest and the viewer's own, never the whole library. */
internal const val CATEGORIES_VIDEO_CAP = 200

@Composable
private fun GenreCardsPage(
    state: GenreGroupsState,
    onOpenGenre: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val gridState = rememberLazyGridState()
    ScrollToTopOnReselect(TouchDestination.Categories) { animate -> gridState.toTop(animate) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        contentPadding = PaddingValues(bottom = LocalBottomChrome.current + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(s.browseTabCategoriesHeading, style = MaterialTheme.typography.titleLarge)
                Text(
                    s.browseTabCategoriesBlurb,
                    style = MaterialTheme.typography.bodySmall,
                    color = Tone.muted,
                )
                if (state.resolving) {
                    Text(
                        s.browseGenresResolving,
                        style = MaterialTheme.typography.bodySmall,
                        color = Tone.muted,
                    )
                }
            }
        }
        when {
            state.groups.isEmpty() && state.resolving -> item(span = { GridItemSpan(2) }) {
                CategoriesSkeleton()
            }

            state.groups.isEmpty() -> item(span = { GridItemSpan(2) }) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().padding(top = 48.dp),
                ) {
                    Icon(
                        TmIcons.Grid,
                        contentDescription = null,
                        tint = Tone.muted,
                        modifier = Modifier.size(64.dp),
                    )
                    Text(
                        s.browseGenresEmpty,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }

            else -> items(state.groups, key = { it.name }) { group ->
                // The name is written on the art, so the tile keeps only the count under it.
                VideoTile(
                    title = group.name,
                    onClick = { onOpenGenre(group.name) },
                    showTitle = false,
                    meta = { ink ->
                        Text(
                            s.browseVideosCount(group.videos.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = ink(),
                        )
                    },
                    art = {
                        GeneratedCover(
                            cover = remember(group.name) { CoverArt.of(0L, group.name) },
                            modifier = Modifier.fillMaxSize(),
                            showTitle = true,
                            playMark = false,
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun GenreVideosPage(
    genre: GenreGroup,
    onPlay: (MediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = LocalStrings.current
    val gridState = rememberLazyGridState()
    ScrollToTopOnReselect(TouchDestination.Categories) { animate -> gridState.toTop(animate) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        state = gridState,
        contentPadding = PaddingValues(bottom = LocalBottomChrome.current + 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                Text(genre.name, style = MaterialTheme.typography.titleLarge)
                Text(
                    s.browseVideosCount(genre.videos.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = Tone.muted,
                )
            }
        }
        items(genre.videos, key = { it.id }) { item ->
            MediaCard(item = item, watched = null, onClick = { onPlay(item) })
        }
    }
}

/** Two shimmer tiles while the genre pass has found nothing yet. */
@Composable
private fun CategoriesSkeleton() {
    val shimmer = com.tmplayer.ui.components.rememberShimmer()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(2) {
            com.tmplayer.ui.components.SkeletonBox(
                shimmer,
                Modifier.fillMaxWidth().height(148.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
    }
}
