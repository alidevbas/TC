package com.tmplayer.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.tmplayer.ui.theme.collectIsFocusVisibleAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tmplayer.data.ViewerProfile
import com.tmplayer.data.ViewerProfiles
import com.tmplayer.ui.components.FocusOnOpen
import com.tmplayer.ui.components.isTouch
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Tone

/**
 * "Who's watching?", Netflix-style: the account's profiles as big coloured tiles, one tap to
 * enter, with an Add tile while there is room for one more. Shown once per launch when the
 * account has profiles at all; Back leaves the app, like the lock and the chats gate. Renaming,
 * choosing chats and deleting stay in Settings, under the account page's Profiles row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileChooser(
    profiles: List<ViewerProfile>,
    onPick: (ViewerProfile) -> Unit,
    onAdd: () -> Unit,
    onLeave: () -> Unit,
) {
    val s = LocalStrings.current
    val touch = isTouch()
    val first = remember { FocusRequester() }
    BackHandler { onLeave() }
    Box(
        Modifier.fillMaxSize().background(Tone.background),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 32.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                s.profilesWhosWatching,
                style = MaterialTheme.typography.headlineLarge,
                color = Tone.text,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(if (touch) 24.dp else 40.dp))
            // A plain row, not a lazy grid: eight profiles at most, so every tile is drawn and
            // the whole set centres on the screen, on a small phone as on a television.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                profiles.forEachIndexed { index, profile ->
                    ProfileTile(
                        profile = profile,
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        onClick = { onPick(profile) },
                    )
                }
                if (profiles.size < ViewerProfiles.MAX_PROFILES) {
                    ProfileAddTile(
                        modifier = if (profiles.isEmpty()) Modifier.focusRequester(first) else Modifier,
                        onClick = onAdd,
                    )
                }
            }
        }
    }
    FocusOnOpen(first)
}

/** One profile as a tile: its colour, its first letter, its name under it. */
@Composable
private fun ProfileTile(
    profile: ViewerProfile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val touch = isTouch()
    val size = if (touch) 104.dp else 136.dp
    val colour = Color(ViewerProfiles.colorFor(profile.colorIndex))
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusVisibleAsState()
    val initial = remember(profile.name) {
        if (profile.name.isEmpty()) "" else String(Character.toChars(profile.name.codePointAt(0))).uppercase()
    }
    Column(
        Modifier.width(size).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier
                .size(size)
                .clip(RoundedCornerShape(16.dp))
                .background(colour)
                .border(if (focused) 3.dp else 0.dp, Tone.text, RoundedCornerShape(16.dp))
                .clickable(interactionSource = interactions, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                initial,
                style = MaterialTheme.typography.headlineLarge,
                color = Tone.readableOn(colour),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            profile.name,
            style = MaterialTheme.typography.titleMedium,
            color = Tone.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The Add tile: a plus on the surface colour, with "Add profile" under it. */
@Composable
private fun ProfileAddTile(
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val s = LocalStrings.current
    val touch = isTouch()
    val size = if (touch) 104.dp else 136.dp
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusVisibleAsState()
    Column(
        Modifier.width(size).semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier
                .size(size)
                .clip(RoundedCornerShape(16.dp))
                .background(Tone.surface)
                .border(if (focused) 3.dp else 2.dp, if (focused) Tone.text else Tone.outline, RoundedCornerShape(16.dp))
                .clickable(interactionSource = interactions, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            M3Icon(
                TmIcons.Add,
                contentDescription = null,
                tint = Tone.text,
                modifier = Modifier.size(40.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            s.profilesAdd,
            style = MaterialTheme.typography.titleMedium,
            color = Tone.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
