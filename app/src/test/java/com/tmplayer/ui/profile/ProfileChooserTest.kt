package com.tmplayer.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.tmplayer.data.FormFactor
import com.tmplayer.data.ViewerProfile
import com.tmplayer.ui.theme.TMPlayerTheme
import com.tmplayer.ui.theme.Tone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * "Who's watching?", Netflix-style: one tap on a tile enters that profile, the Add tile opens
 * the name dialog, and on a television the remote lands on the first tile and walks across the
 * grid and down to the next row.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileChooserTest {

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val profiles = listOf(
        ViewerProfile(id = "p1", name = "Ahmed", colorIndex = 0),
        ViewerProfile(id = "p2", name = "Sara", colorIndex = 1),
        ViewerProfile(id = "p3", name = "Kids", colorIndex = 2),
        ViewerProfile(id = "p4", name = "Mama", colorIndex = 3),
        ViewerProfile(id = "p5", name = "Baba", colorIndex = 4),
        ViewerProfile(id = "p6", name = "Guest", colorIndex = 5),
    )

    @After
    fun tearDown() {
        FormFactor.override(false)
    }

    /** Every window out of touch mode, the newest one holding focus, as under a remote. */
    private fun remoteMode() {
        val global = Class.forName("android.view.WindowManagerGlobal").getMethod("getInstance").invoke(null)
        val roots = org.robolectric.util.ReflectionHelpers.getField<List<Any>>(global, "mRoots").toList()
        for (viewRoot in roots) {
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(
                viewRoot, "ensureTouchMode",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, false),
            )
            org.robolectric.util.ReflectionHelpers.callInstanceMethod<Any>(
                viewRoot, "windowFocusChanged",
                org.robolectric.util.ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, roots.last() === viewRoot),
            )
        }
        rule.waitForIdle()
    }

    private fun show(tv: Boolean, onPick: (ViewerProfile) -> Unit, onAdd: () -> Unit) {
        FormFactor.override(tv)
        rule.setContent {
            TMPlayerTheme {
                Box(Modifier.fillMaxSize().background(Tone.background)) {
                    ProfileChooser(profiles = profiles, onPick = onPick, onAdd = onAdd, onLeave = {})
                }
            }
        }
        // Focus the window before the first frame, so the chooser's FocusOnOpen lands.
        if (tv) remoteMode() else rule.waitForIdle()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-port-night-xhdpi")
    fun `a tap on a tile enters that profile and the Add tile adds one`() {
        var picked: ViewerProfile? = null
        var added = false
        show(tv = false, onPick = { picked = it }, onAdd = { added = true })
        rule.onNodeWithText("Who's watching?").assertExists()
        rule.onNode(hasText("Sara", substring = true) and hasClickAction()).performClick()
        rule.waitForIdle()
        assertEquals("p2", picked?.id)
        rule.onNode(hasText("Add profile") and hasClickAction()).performClick()
        rule.waitForIdle()
        assertTrue(added)
    }

    @Test
    @Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
    fun `the remote lands on the first tile and walks across and down the grid`() {
        show(tv = true, onPick = {}, onAdd = {})
        val ahmed = hasText("Ahmed", substring = true) and hasClickAction()
        val sara = hasText("Sara", substring = true) and hasClickAction()
        val guest = hasText("Guest", substring = true) and hasClickAction()
        rule.onNode(ahmed).assertIsFocused()
        rule.onNode(ahmed).performKeyInput { pressKey(Key.DirectionRight) }
        rule.waitForIdle()
        rule.onNode(sara).assertIsFocused()
        rule.onNode(sara).performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle()
        rule.onNode(ahmed).assertIsFocused()
        // Down from the first column lands on the first tile of the next row.
        rule.onNode(ahmed).performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNode(guest).assertIsFocused()
    }
}
