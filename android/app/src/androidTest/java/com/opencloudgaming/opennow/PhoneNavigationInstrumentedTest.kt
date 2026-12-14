package com.opencloudgaming.opennow

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PhoneNavigationInstrumentedTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun portraitFavoriteDoesNotLaunch() = exerciseFavorite()
    @Test fun landscapeFavoriteDoesNotLaunch() = exerciseFavorite()

    private fun exerciseFavorite() {
        var saved by mutableStateOf(false)
        val events = mutableListOf<String>()
        compose.setContent {
            OpenNowTheme(AppSettings(), physicalControllerConnected = false) {
                GameDetailsSheet(
                    game = GameInfo(id = "fixture", title = "Nightfall"),
                    favorite = saved, defaultVariantId = null, fullScreen = false, safeAreaPadding = 0.dp,
                    onFavorite = { events += it; saved = !saved },
                    onPlay = { events += "play" }, onChooseStore = { events += "store" },
                    onDismiss = { events += "dismiss" }, connectedTvName = null,
                    onPlayOnTv = { events += "cast" },
                )
            }
        }
        val save = context.getString(R.string.action_save)
        val remove = context.getString(R.string.action_saved)
        compose.onNodeWithContentDescription(save)
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).assertHasClickAction()
            .performTouchInput { click() }
        compose.onNodeWithContentDescription(remove).assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription(save).assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf("fixture", "fixture"), events) }
    }

    @Test fun clearingAQueryKeepsFocusAndTheKeyboardActionLeavesResults() {
        var query by mutableStateOf("Star")
        compose.setContent {
            OpenNowTheme(AppSettings(), physicalControllerConnected = false) {
                NativeSearchField(query, { query = it }, "Find games")
            }
        }
        val editor = compose.onNode(hasSetTextAction())
        editor.performClick().assertIsFocused()
        compose.onNodeWithContentDescription(context.getString(R.string.search_clear)).performClick()
        editor.assertIsDisplayed().assertIsFocused().performTextInput("Dusk")
        editor.performImeAction()
        editor.assertIsNotFocused()
        compose.runOnIdle { assertEquals("Dusk", query) }
    }
}
