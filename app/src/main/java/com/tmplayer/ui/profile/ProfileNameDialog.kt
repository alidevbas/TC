package com.tmplayer.ui.profile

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.tmplayer.data.ViewerProfiles
import com.tmplayer.ui.auth.PaneField
import com.tmplayer.ui.components.TvConfirm
import com.tmplayer.ui.i18n.LocalStrings
import com.tmplayer.ui.icons.TmIcons
import com.tmplayer.ui.theme.Tone

/**
 * A viewer profile being named: null id for a new one, the profile's id for a rename. The
 * colour travels with the name, so a rename can change both in one save.
 */
data class ProfileNameEdit(val id: String?, val name: String, val colorIndex: Int)

/**
 * A profile's name and colour, for a new profile and for a rename. A blank name is not an
 * error: a new profile takes the next numbered name, a rename keeps the old one, and the colour
 * still saves either way.
 */
@Composable
fun ProfileNameDialog(
    edit: ProfileNameEdit,
    onClose: () -> Unit,
    onSave: (name: String, colorIndex: Int) -> Unit,
) {
    val s = LocalStrings.current
    var name by remember(edit.id) { mutableStateOf(edit.name) }
    var color by remember(edit.id) { mutableStateOf(edit.colorIndex) }
    TvConfirm(
        title = if (edit.id == null) s.profilesNewTitle else s.profilesRenameTitle,
        message = s.profilesNameMessage,
        confirmLabel = s.commonOk,
        destructive = false,
        icon = TmIcons.Person,
        onDismiss = onClose,
        onConfirm = {
            onSave(name, color)
            onClose()
        },
        extra = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PaneField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = s.profilesNamePlaceholder,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done, autoCorrectEnabled = false),
                )
                ProfileSwatches(selected = color, onPick = { color = it })
            }
        },
    )
}

/** The six colours a profile may take, as a row of discs: a tick on the one in use. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileSwatches(selected: Int, onPick: (Int) -> Unit) {
    val s = LocalStrings.current
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        ViewerProfiles.PALETTE.forEachIndexed { index, argb ->
            ProfileSwatch(
                argb = argb,
                chosen = index == selected,
                description = s.profilesColorName(index + 1),
                onPick = { onPick(index) },
            )
        }
    }
}

/** One disc of [ProfileSwatches]: a ring while focused, a tick while chosen. */
@Composable
private fun ProfileSwatch(
    argb: Long,
    chosen: Boolean,
    description: String,
    onPick: () -> Unit,
) {
    val colour = Color(argb)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusVisibleAsState()
    val ring = when {
        focused -> Tone.text
        chosen -> colour
        else -> Color.Transparent
    }
    Box(
        Modifier
            .size(44.dp)
            .border(if (focused) 3.dp else 2.dp, ring, CircleShape)
            .padding(5.dp)
            .semantics {
                contentDescription = description
                this.selected = chosen
            }
            .clickable(
                interactionSource = interactions,
                indication = null,
                role = Role.RadioButton,
                onClick = onPick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(colour))
        if (chosen) {
            M3Icon(
                TmIcons.Check,
                contentDescription = null,
                tint = Tone.readableOn(colour),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
