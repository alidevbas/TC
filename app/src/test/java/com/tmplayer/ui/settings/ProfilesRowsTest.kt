package com.tmplayer.ui.settings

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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.tmplayer.data.FormFactor
import com.tmplayer.data.SettingsStore
import com.tmplayer.ui.theme.TMPlayerTheme
import com.tmplayer.ui.theme.Tone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Viewer profiles under Account: the picker lists the profiles with the chats each allows, a
 * new profile is named and coloured in the dialog and put in use at once, and deleting one asks
 * first. On a television the remote lands on the profile in use and walks down to Add profile.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfilesRowsTest {

    private companion object {
        /** How long a store write may take on a slow runner before the test gives up. */
        const val WRITE_MS = 10_000L
    }

    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val settings get() = SettingsStore(RuntimeEnvironment.getApplication())

    @Before
    fun clean() {
        runBlocking { settings.viewerProfilesNow().forEach { settings.deleteViewerProfile(it.id) } }
    }

    @After
    fun tearDown() {
        runBlocking { settings.viewerProfilesNow().forEach { settings.deleteViewerProfile(it.id) } }
        FormFactor.override(false)
    }

    /** Scrolls whichever list holds [matcher] to it: a lazy list has no node for a row it has not drawn. */
    private fun reveal(matcher: androidx.compose.ui.test.SemanticsMatcher) {
        val lists = rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction()).fetchSemanticsNodes().size
        for (i in 0 until lists) {
            if (rule.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()) return
            runCatching { rule.onAllNodes(androidx.compose.ui.test.hasScrollToNodeAction())[i].performScrollToNode(matcher) }
        }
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

    private fun show(tv: Boolean) {
        FormFactor.override(tv)
        rule.setContent {
            TMPlayerTheme {
                Box(Modifier.fillMaxSize().background(Tone.background)) {
                    SettingsScreen(chats = emptyList(), onLoggedOut = {}, initialPage = SettingsPage.Account, accountFolders = emptyList())
                }
            }
        }
        if (tv) remoteMode() else rule.waitForIdle()
    }

    private fun openPicker(tv: Boolean = false) {
        show(tv)
        reveal(hasText("Profiles"))
        rule.onNode(hasText("Profiles") and hasClickAction()).performClick()
        rule.waitForIdle()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-port-night-xhdpi")
    fun `a new profile is added from the picker and put in use`() {
        openPicker()
        rule.onNodeWithText("Add profile").assertExists()
        rule.onNode(hasText("Add profile") and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("New profile").assertExists()
        // The dialog is its own window: give it the focus before typing, so the field's input
        // connection settles once the field takes it.
        remoteMode()
        rule.onNodeWithText("Name").performTextInput("Kids")
        rule.onNodeWithText("OK").performClick()
        rule.waitUntil(WRITE_MS) { runBlocking { settings.activeProfileNow()?.name == "Kids" } }
        rule.waitForIdle()
        // The picker stays open under the name dialog, and lists the new profile at once.
        rule.onNodeWithText("Kids").assertExists()
        rule.onNodeWithText("All chats").assertExists()
        rule.onNodeWithContentDescription("Close").performClick()
        rule.waitForIdle()
        reveal(hasText("Kids is in use"))
        rule.onNodeWithText("Kids is in use", substring = true).assertExists()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h891dp-port-night-xhdpi")
    fun `a profile is deleted after it asks first`() {
        val added = runBlocking { settings.addViewerProfile("Kids", 1) }
        assertNotNull(added)
        openPicker()
        rule.onNode(hasText("Kids") and hasClickAction()).performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Delete profile").assertExists()
        rule.onNode(hasText("Delete") and hasClickAction()).performClick()
        rule.waitUntil(WRITE_MS) { runBlocking { settings.viewerProfilesNow().isEmpty() } }
        rule.waitForIdle()
        assertTrue(runBlocking { settings.activeProfileNow() == null })
    }

    @Test
    @Config(sdk = [35], qualifiers = "w960dp-h540dp-land-television-night-xhdpi")
    fun `the remote reaches a profile in the picker on a television`() {
        runBlocking { settings.addViewerProfile("Kids", 1) }
        openPicker(tv = true)
        // The sheet is its own window: give it the focus a remote gives it, then the remote
        // lands on the profile in use and walks down to Add profile.
        remoteMode()
        rule.onNode(hasText("Kids") and hasClickAction()).requestFocus()
        rule.onNode(hasText("Kids") and hasClickAction()).assertIsFocused()
        rule.onNode(hasText("Kids") and hasClickAction()).performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNode(hasText("Add profile") and hasClickAction()).assertIsFocused()
    }
}
