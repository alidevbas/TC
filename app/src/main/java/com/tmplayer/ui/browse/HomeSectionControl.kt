package com.tmplayer.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as M3Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tmplayer.data.HomeSection
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.theme.Glass
import com.tmplayer.ui.theme.Tone
import com.tmplayer.ui.theme.focusRing
import com.tmplayer.ui.theme.glassSurface

/**
 * Home's All / Movies / TV Shows switch: one glass pill with three options, under the carousel.
 * The chosen option carries an accent tint; the others are plain text on the glass. A television
 * reaches it with the remote like any row: each option is focusable and takes the focus ring.
 */
@Composable
internal fun HomeSectionControl(
    section: HomeSection,
    onSection: (HomeSection) -> Unit,
    touch: Boolean,
    start: Dp,
    end: Dp,
) {
    val s = LocalStrings.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = start, end = end, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.Start,
    ) {
        Box(
            Modifier
                .glassSurface(Glass.fillSoft, CircleShape)
                .padding(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                HomeSection.entries.forEach { option ->
                    SectionOption(
                        label = when (option) {
                            HomeSection.All -> s.homeSectionAll
                            HomeSection.Movies -> s.homeSectionMovies
                            HomeSection.Series -> s.homeSectionSeries
                        },
                        selected = option == section,
                        onClick = { onSection(option) },
                    )
                }
            }
        }
    }
}

@Composable
internal fun SectionOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val pressed by interactions.collectIsPressedAsState()
    val fill = when {
        selected -> Tone.accent.copy(alpha = 0.25f)
        focused || pressed -> Tone.surfaceHigh
        else -> Color.Transparent
    }
    Box(
        Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(fill)
            .focusRing(focused, CircleShape)
            .clickable(interactionSource = interactions, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        M3Text(
            label,
            color = if (selected) Tone.text else Tone.muted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** The line a section shows when it keeps no cards. */
@Composable
internal fun SectionEmpty(start: Dp, end: Dp) {
    val s = LocalStrings.current
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = start, end = end, top = 32.dp, bottom = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        M3Text(s.homeSectionEmpty, color = Tone.muted, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * TC's category chips: All, then each starred chat that has videos. The chosen chip carries the
 * accent tint, as the section control's options do. A television reaches the chips with the
 * remote like any row: each chip is focusable and takes the focus ring.
 */
@Composable
internal fun HomeCategoryRow(
    picked: Long,
    categories: List<Pair<Long, String>>,
    onPick: (Long) -> Unit,
    touch: Boolean,
    start: Dp,
    end: Dp,
) {
    val s = LocalStrings.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = start, end = end, top = 4.dp, bottom = 4.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box(
            Modifier
                .glassSurface(Glass.fillSoft, CircleShape)
                .padding(4.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                SectionOption(
                    label = s.homeSectionAll,
                    selected = picked == -1L,
                    onClick = { onPick(-1L) },
                )
                categories.forEach { (chatId, title) ->
                    SectionOption(
                        label = title,
                        selected = picked == chatId,
                        onClick = { onPick(chatId) },
                    )
                }
            }
        }
    }
}
