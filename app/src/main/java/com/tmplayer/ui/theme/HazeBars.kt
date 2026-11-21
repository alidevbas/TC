package com.tmplayer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials

/**
 * The frosted-glass bar, BitChord style: a real blur of the content scrolling under the bar,
 * tinted with the theme surface, rather than the translucent fill [Glass] used to draw.
 *
 * The bar samples whatever is drawn beneath it, so the composable that hosts the bar marks its
 * scrolling content with `hazeSource` from the same [HazeState]; a bar without a source blurs
 * nothing and draws only its tint. Haze is Android only, so this lives in :app and the shared
 * module keeps its own [Glass] fills.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
fun Modifier.hazeBar(state: HazeState): Modifier =
    hazeEffect(state = state, style = HazeMaterials.regular(MaterialTheme.colorScheme.surface))
