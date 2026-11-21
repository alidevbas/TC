package com.tmplayer.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.palette.graphics.Palette
import com.tmplayer.ui.theme.ArtworkTint

// Android's half of the artwork tint: the support Palette, over the poster's pixels.

/**
 * The vibrant and muted swatches of [bitmap], or null where it gave neither. The vibrant one
 * falls back through the light and dark vibrants, the muted one through the dark and light
 * muteds, so a poster that is all one mood still tints its page. Where only one swatch exists
 * it tints both ends of the gradient.
 */
internal fun artworkPalette(bitmap: ImageBitmap): ArtworkTint? {
    val palette = Palette.from(bitmap.asAndroidBitmap()).maximumColorCount(16).generate()
    val vibrant = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.darkVibrantSwatch
    val muted = palette.mutedSwatch ?: palette.darkMutedSwatch ?: palette.lightMutedSwatch
    val top = vibrant ?: muted ?: return null
    val rest = muted ?: vibrant ?: return null
    return ArtworkTint(vibrant = Color(top.rgb), muted = Color(rest.rgb))
}
