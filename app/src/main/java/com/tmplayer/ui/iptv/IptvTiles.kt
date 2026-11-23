package com.tmplayer.iptv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tmplayer.data.MediaItem
import com.tmplayer.data.Thumbnails
import com.tmplayer.iptv.IptvApi

/**
 * A poster for a feed square or tile: fetched once through [fetchPoster], decoded and kept by
 * the app's own picture cache ([Thumbnails.online]), so it costs no memory of its own. Nothing
 * while the picture is still on its way: the square's initial stands in.
 */
@Composable
fun IptvPoster(url: String, size: Dp, modifier: Modifier = Modifier, fallbackLetter: String = "") {
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        if (url.isNotBlank()) bitmap = Thumbnails.online(url, size.value.toInt()) { fetchPoster(url) }
    }
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val image = bitmap
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else if (fallbackLetter.isNotBlank()) {
            Text(fallbackLetter.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
        }
    }
}

/** The poster's bytes as a file for the cache, fetched on the caller's IO dispatcher. */
private suspend fun fetchPoster(url: String): java.io.File? {
    val bytes = IptvApi().fetchBytes(url) ?: return null
    return runCatching {
        java.io.File.createTempFile("iptv_poster", ".img").apply {
            writeBytes(bytes)
            deleteOnExit()
        }
    }.getOrNull()
}

/**
 * The bottom bar's genre squares: one tile per category, its poster as its picture, its name
 * under it. A press opens that category's titles as a feed row on Home, exactly the way the
 * app's own rows open. Empty (no feeds) draws nothing at all.
 */
@Composable
fun IptvGenresRow(
    genres: List<IptvGenre>,
    picked: String,
    keyOf: (IptvGenre) -> String,
    onPick: (IptvGenre) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (genres.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        items(genres, key = { keyOf(it) }) { genre ->
            val chosen = keyOf(genre) == picked
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clickable { onPick(genre) },
            ) {
                IptvPoster(genre.poster, 72.dp, fallbackLetter = genre.name)
                Text(
                    genre.name,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp).width(72.dp),
                )
            }
        }
    }
}

/** A feed's titles as one Home row, using the app's own tile size. */
@Composable
fun IptvTitleRow(
    titles: List<MediaItem>,
    loading: Boolean,
    title: String,
    onPlay: (MediaItem) -> Unit,
) {
    if (titles.isEmpty()) return
    Column(Modifier.padding(top = 8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
        ) {
            items(titles, key = { "iptv_${it.chatId}_${it.messageId}" }) { item ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable { onPlay(item) },
                ) {
                    IptvPoster(item.externalPoster, 160.dp, fallbackLetter = item.title)
                    Text(
                        item.title,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp).width(160.dp),
                    )
                }
            }
        }
    }
}
