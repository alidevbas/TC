package com.tmplayer.data

import androidx.compose.ui.graphics.ImageBitmap
import com.tmplayer.ui.theme.ArtworkTint

// The desktop has no Palette yet, so a title's page keeps its theme surface there.

/** The artwork tint is Android only for now: no swatch, so the page falls back to its surface. */
@Suppress("UNUSED_PARAMETER")
internal fun artworkPalette(bitmap: ImageBitmap): ArtworkTint? = null
