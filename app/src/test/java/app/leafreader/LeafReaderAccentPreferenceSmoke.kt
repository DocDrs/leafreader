package app.leafreader

import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h760dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LeafReaderAccentPreferenceSmoke {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun settingsAtBottom() {
        compose.onNodeWithTag("tab-settings").performClick().assertIsSelected()
        compose.onNodeWithTag("home-accent-selector").performScrollTo()
        compose.onNodeWithTag("settings-page").performTouchInput { swipeUp() }
        compose.waitForIdle()
    }

    @Test fun selectsPersistsAndRestoresClassicWithFullWidthNavigation() {
        settingsAtBottom()
        compose.onNodeWithTag("home-accent-selector").assertIsDisplayed().assertTextEquals("经典").performClick()
        compose.onNodeWithTag("home-accent-prism").performClick()
        compose.onNodeWithTag("home-accent-selector").assertTextEquals("赛博棱镜")
        val prefs = compose.activity.getSharedPreferences("visual-effects-v1", 0)
        compose.runOnIdle { assertEquals("prism", prefs.getString("home-accent", null)) }
        compose.activityRule.scenario.recreate()
        settingsAtBottom()
        compose.onNodeWithTag("home-accent-selector").assertTextEquals("赛博棱镜")
        val bar = compose.onNodeWithTag("floating-home-nav").fetchSemanticsNode().boundsInRoot
        assertEquals(0f, bar.left, 1f)
        assertEquals(compose.activity.window.decorView.width.toFloat(), bar.right, 1f)
        val tabs = listOf("shelf", "find", "settings").map {
            compose.onNodeWithTag("tab-$it").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        }
        assertTrue(tabs.all { it.height >= compose.activity.resources.displayMetrics.density * 48f })
        compose.onNodeWithTag("home-accent-selector").assertIsDisplayed().performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5000) { compose.onAllNodesWithTag("home-accent-classic").fetchSemanticsNodes().size == 1 }
        compose.onNodeWithTag("home-accent-classic").performClick()
        compose.runOnIdle { assertEquals("classic", prefs.getString("home-accent", null)) }
        compose.onNodeWithTag("home-accent-selector").assertTextEquals("经典")
        compose.onNodeWithTag("tab-find").performClick().assertIsSelected()
        compose.onNodeWithTag("tab-shelf").performClick().assertIsSelected()
    }
}
