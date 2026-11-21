package com.tmplayer.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.tmplayer.data.Thumbnails
import com.tmplayer.data.artworkPalette
import com.tmplayer.online.OnlineMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The two swatches a title's artwork tints its page with: the colour that stands out, and the
 * one that sits back.
 */
data class ArtworkTint(val vibrant: Color, val muted: Color)

// The palette itself comes from [artworkPalette], one twin per platform beside [Thumbnails]' own:
// Android's Palette, nothing on the desktop or iOS yet, so those fall back to the theme surface.

/**
 * The tint of the artwork at [url], once its picture is on the disk and decoded; null until
 * then, and null where the picture gave no swatch, so the page keeps its theme surface.
 *
 * A small copy is enough for a palette (200 pixels across), and it is fetched through the same
 * cache the tiles draw from, so a poster already on the device costs nothing new. The palette
 * itself runs off the main thread, so a slow picture never holds a frame, and a failure there
 * leaves the page on its surface rather than taking it down.
 */
@Composable
fun rememberArtworkTint(url: String?): ArtworkTint? {
    val online = OnlineMetadata.current ?: return null
    var tint by remember(url) { mutableStateOf<ArtworkTint?>(null) }
    LaunchedEffect(url) {
        if (url == null) return@LaunchedEffect
        val bitmap = Thumbnails.sharp(url, TINT_WIDTH, TINT_WIDTH) { online.image(it) } ?: return@LaunchedEffect
        tint = withContext(Dispatchers.Default) { runCatching { artworkPalette(bitmap) }.getOrNull() }
    }
    return tint
}

/** The decode width a palette is taken at: small enough to be quick, wide enough to be true. */
private const val TINT_WIDTH = 200

/**
 * The page's ground from [tint]: the vibrant swatch washed into the background at the top, the
 * muted one half way down, the background itself at the foot, so a title's colour tints the page
 * without ever fighting the text on it. The theme surface where there is no tint.
 */
@Composable
fun artworkBackground(tint: ArtworkTint?): Brush {
    val ground = Tone.background
    if (tint == null) return Brush.verticalGradient(listOf(ground, ground))
    return Brush.verticalGradient(
        0f to lerp(ground, tint.vibrant, 0.28f),
        0.45f to lerp(ground, tint.muted, 0.14f),
        1f to ground,
    )
}
