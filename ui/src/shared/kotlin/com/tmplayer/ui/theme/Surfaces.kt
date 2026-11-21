package com.tmplayer.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme as M3
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/*
 * Everything that floats above a screen (a dialog, a sheet, a menu, a card that is not part of the
 * page) and every focus edge, as one set of figures the phone's Material theme, the television's
 * tv-material screens and the desktop all read. Before these existed the television drew its own
 * panels with their own fill, scrim and border, and it looked like a different app.
 *
 * The figures are the phone's, which are Material 3's own: a dialog is surfaceContainerHigh, a
 * sheet surfaceContainerLow and a menu surfaceContainer, the window behind any of them is dimmed
 * by 60 per cent, and each carries a hairline in [Tone.outline] so its edge reads in daylight,
 * where the fill is only a shade off the page.
 */
object Floating {
    /** The hairline every floating surface carries, on every platform. */
    val Border = 1.dp

    /**
     * How far the screen behind a dialog is dimmed: Android's and the desktop's own dialog dim, so
     * a panel the app draws itself and a stock Material dialog sit over the same shade.
     */
    const val SCRIM_ALPHA = 0.6f

    /** Dialogs, sheets and the television's centred menus. */
    val DialogShape: Shape = RoundedCornerShape(Corner.ExtraLarge)

    /** A sheet pinned to the bottom of a phone: rounded where it meets the screen above it, 12dp,
     * the BitChord sheet radius. */
    val SheetShape: Shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)

    /** A menu hanging off a pointer or a button: Material's own menu corner. */
    val MenuShape: Shape = RoundedCornerShape(Corner.ExtraSmall)
}

/**
 * The edge that says "this is where the remote, or the keyboard, is".
 *
 * Focus is never carried by colour alone. On a video tile it is three things at once, all over
 * [Motion.Fast]: an [Edge] ring in [Tone.accent] round the art only (no panel round the caption),
 * the art growing to [Motion.FocusScale] about its centre, and the caption going from
 * [Tone.muted] to [Tone.text]. A row or a pill that fills under focus has its fill as the second
 * signal instead of the scale. With reduced motion ([rememberReducedMotion]) the scale is dropped
 * and the ring remains.
 *
 * These are the phone's and the desktop's widths. What a screen draws is [FocusStyle] (read from
 * [LocalFocusStyle] by [focusRing], [focusEdge], [focusDrawn] and [focusScale]): these two values on a
 * phone, a thicker ring on the television, and thicker still with its High contrast focus switch.
 */
object Focus {
    /** Round a tile, a card or a chat row: thick enough to find from a sofa. */
    val Edge = 3.dp

    /**
     * Round a row that also fills under focus, in daylight only (see [focusRing]): the fill is the
     * signal there, and the ring is what lifts it above the page.
     */
    val Ring = 2.dp
}

/**
 * True inside a dialog or a sheet. A control at rest takes the step above the surface it sits on,
 * and a dialog is already [Tone.dialog], so its controls take the step above that.
 */
val LocalOnFloating = staticCompositionLocalOf { false }

/** The role each floating thing is filled with, by what it is. */
object FloatingTone {
    /** A dialog: a question, a prompt, the QR codes. */
    val dialog: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerHigh

    /** A sheet of choices, and the television's menu, which is the phone's sheet in the middle of the screen. */
    val sheet: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerLow

    /** A menu hanging off a pointer or a button. */
    val menu: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainer

    /** The dim behind a dialog. */
    val scrim: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.scrim.copy(alpha = Floating.SCRIM_ALPHA)

    /**
     * A control at rest (a button, a row): one step above whatever it sits on, so it is still a
     * shape when the remote is somewhere else.
     */
    val control: Color
        @Composable @ReadOnlyComposable get() =
            if (LocalOnFloating.current) M3.colorScheme.surfaceContainerHighest else M3.colorScheme.surfaceContainerHigh
}

/** The hairline round a floating surface, in the scheme's outline. */
@Composable
@ReadOnlyComposable
fun floatingBorder(): BorderStroke = BorderStroke(Floating.Border, Tone.outline)

/**
 * A panel the app draws itself as a floating surface: clipped to [shape], filled with [fill] and
 * edged with the same hairline a stock Material dialog is given here.
 */
@Composable
fun Modifier.floatingSurface(
    fill: Color = FloatingTone.dialog,
    shape: Shape = Floating.DialogShape,
): Modifier = clip(shape).background(fill).border(floatingBorder(), shape)

/**
 * Liquid glass: a translucent fill with a specular top edge, for the chrome that floats over art
 * or content: the navigation bars, the hero pills, the section control. A dialog keeps its opaque
 * fill, so text and QR codes stay readable over any page.
 */
object Glass {
    /** The fill of a glass panel: the scheme's high surface, thinned so the art shows through. */
    val fill: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)

    /** The fill of the navigation bars: a step stronger, so icons stay readable while scrolling. */
    val fillStrong: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f)

    /** The fill of a small chip on art: thinner, so the picture carries it. */
    val fillSoft: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f)

    /** The fill of a content card: between a chip and a panel, so a card reads as glass over the page. */
    val fillCard: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)

    /** The specular sheen: bright at the top edge, gone by the middle, so the panel reads as glass. */
    val sheen: Brush
        @Composable @ReadOnlyComposable get() = Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = 0.22f),
                Color.White.copy(alpha = 0.05f),
                Color.Transparent,
            ),
        )

    /** The hairline round a glass panel, in the scheme's outline. */
    val border: Color
        @Composable @ReadOnlyComposable get() = M3.colorScheme.outline.copy(alpha = 0.5f)
}

/** The hairline round a glass surface. */
@Composable
@ReadOnlyComposable
fun glassBorder(): BorderStroke = BorderStroke(Floating.Border, Glass.border)

/**
 * A panel drawn as liquid glass: clipped to [shape], filled with a translucent [fill], lit by the
 * specular sheen, and edged with the glass hairline. The fill is translucent on purpose, so the
 * panel must sit over art or a page, never over plain text it has to stay readable against.
 */
@Composable
fun Modifier.glassSurface(
    fill: Color = Glass.fill,
    shape: Shape = Floating.DialogShape,
): Modifier = clip(shape).background(fill).background(Glass.sheen, shape).border(glassBorder(), shape)

/**
 * A content card drawn as liquid glass: the card fill, lit by the specular sheen and edged with
 * the glass hairline. For the cards on the Downloads page, the storage card and the rows, so the
 * whole page reads as glass over the page behind it.
 */
@Composable
fun Modifier.glassCard(
    shape: Shape = Floating.DialogShape,
): Modifier = glassSurface(fill = Glass.fillCard, shape = shape)
