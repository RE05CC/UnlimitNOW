package com.opencloudgaming.opennow

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.opencloudgaming.opennow.ui.theme.LocalReduceForegroundMotion
import com.opencloudgaming.opennow.ui.theme.LocalReduceMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class SpaceUiChromeInstrumentedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun landscapeCatalogAndProfileMenuKeepDirectionalNavigation() {
        val previousTouchMode = compose.runOnIdle { compose.activity.window.decorView.isInTouchMode }
        instrumentation.setInTouchMode(false)
        try {
            var spaceEnabled = true
            var refreshes = 0
            openCatalog(landscape = true, onRefresh = { refreshes++ }, onSpaceUiChange = { spaceEnabled = it })
            checkCatalogLayout("landscape")
            val firstGame = compose.onNodeWithTag("space-game-1")
            firstGame.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            firstGame.assertIsFocused()
            save("landscape-catalog", compose.onNodeWithTag("space-ui").captureToImage().asAndroidBitmap())
            firstGame.performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithTag("space-game-2").assertIsFocused()

            val profile = control(R.string.profile_menu_description)
            profile.performSemanticsAction(SemanticsActions.RequestFocus) { it() }
            profile.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
            control(R.string.space_ui_discover).assertIsFocused()
            control(R.string.space_ui_refresh).performClick()
            compose.runOnIdle { assertEquals(1, refreshes) }

            profile.performClick()
            compose.onNodeWithText("alex@example.test").assertIsDisplayed()
            val toggle = compose.onNodeWithText(context.getString(R.string.space_ui_name)).assertIsDisplayed()
            assertTouchTarget(toggle)
            save("landscape-account-menu", checkNotNull(instrumentation.uiAutomation.takeScreenshot()))
            toggle.performClick()
            compose.runOnIdle { assertFalse(spaceEnabled) }
        } finally {
            instrumentation.setInTouchMode(previousTouchMode)
        }
    }

    @Test fun portraitCatalogControlsKeepTheirTouchTargets() {
        var refreshes = 0
        openCatalog(landscape = false, onRefresh = { refreshes++ })
        checkCatalogLayout("portrait")
        val scene = compose.onNodeWithTag("space-ui")
        save("portrait-catalog", scene.captureToImage().asAndroidBitmap())
        val refresh = control(R.string.space_ui_refresh).fetchSemanticsNode().boundsInRoot
        val sceneOrigin = scene.fetchSemanticsNode().boundsInRoot.topLeft
        scene.performTouchInput {
            click(Offset(refresh.center.x, refresh.top - 2.dp.toPx()) - sceneOrigin)
        }
        compose.runOnIdle { assertEquals(1, refreshes) }
        control(R.string.catalog_sort_filter).performClick()
        compose.onNodeWithText(context.getString(R.string.catalog_sort_section)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.stream_panel_done)).performClick()
        compose.onNodeWithTag("space-catalog-back").performClick()
        compose.onNodeWithTag("space-game-rail").assertIsDisplayed()
    }

    private fun openCatalog(landscape: Boolean, onRefresh: () -> Unit = {}, onSpaceUiChange: (Boolean) -> Unit = {}) {
        compose.runOnUiThread {
            compose.activity.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        val orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        compose.waitUntil(15_000) { compose.activity.resources.configuration.orientation == orientation }
        compose.runOnUiThread { applyOpenNowSystemBars(compose.activity.window, immersive = landscape) }
        val artwork = listOf(R.drawable.catalog_colorful_abstract_background,
            R.drawable.catalog_default_background, R.drawable.catalog_absolute_cinema_background)
        val titles = listOf("Beyond the Horizon", "Signal Drift", "Midnight Circuit", "Northbound", "Quiet Orbit",
            "Blue Meridian", "Iron Vale", "Afterlight", "The Last Current", "Low Tide", "Glass Frontier", "Solstice")
        val games = titles.mapIndexed { index, title ->
            val image = "android.resource://${context.packageName}/${artwork[index % artwork.size]}"
            GameInfo(id = "${index + 1}", title = title, imageUrl = image, tvBannerUrl = image)
        }
        var page by mutableStateOf(AppPage.Home)
        compose.setContent {
            // The landscape case drives D-pad focus without a paired hardware controller.
            val inputMode = if (landscape) KeyboardInput else LocalInputModeManager.current
            CompositionLocalProvider(
                LocalReduceMotion provides true,
                LocalReduceForegroundMotion provides true,
                LocalInputModeManager provides inputMode,
            ) {
                SpaceUiTheme {
                    SpaceUiScreen(
                        state = OpenNowUiState(page = page, games = games, libraryGames = games,
                            savedAccounts = listOf(SavedAccount("preview-account", "Alex Morgan", "alex@example.test",
                                membershipTier = "ULTIMATE")), settings = AppSettings(experimentalSpaceUi = true)),
                        onNavigate = { page = it }, onSelectGame = {}, onRefresh = onRefresh, onSearchChange = {},
                        onResumeSession = {}, inputEnabled = true, settingsContent = { Text("Settings") },
                        onSpaceUiChange = onSpaceUiChange,
                        catalogControls = {
                            CatalogSortFilterMenu(emptyList(), DEFAULT_CATALOG_SORT_ID, emptyList(), emptyList(), {}, {})
                        },
                    )
                }
            }
        }
        compose.onNodeWithTag("space-browse-all").assertIsDisplayed().performClick()
        compose.onNodeWithTag("space-discover-catalog").assertIsDisplayed()
    }

    private fun checkCatalogLayout(orientation: String) {
        val scene = compose.onNodeWithTag("space-scene-content").getUnclippedBoundsInRoot()
        val rail = compose.onNodeWithTag("space-top-rail").getUnclippedBoundsInRoot()
        val tab = control(R.string.space_ui_discover).getUnclippedBoundsInRoot()
        val grid = compose.onNodeWithTag("space-discover-catalog").getUnclippedBoundsInRoot()
        val cover = compose.onNodeWithTag("space-game-art-1", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("The full first cover fits in the scene", cover.bottom <= scene.bottom)
        val chrome = maxOf(rail.bottom, tab.bottom) - scene.top
        Log.i("SpaceUiChromeTest", "$orientation chrome=${chrome.value} gridTop=${(grid.top - scene.top).value} " +
            "coverTop=${(cover.top - scene.top).value} coverWidth=${(cover.right - cover.left).value}")
        for (id in listOf(R.string.profile_menu_description, R.string.nav_search, R.string.space_ui_refresh,
            R.string.space_ui_discover, R.string.nav_library, R.string.nav_settings, R.string.catalog_sort_filter)) {
            assertTouchTarget(control(id))
        }
        assertTouchTarget(compose.onNodeWithTag("space-catalog-back"))
    }

    private fun control(id: Int) = compose.onNodeWithContentDescription(context.getString(id))

    private object KeyboardInput : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode): Boolean = inputMode == this.inputMode
    }

    private fun assertTouchTarget(node: SemanticsNodeInteraction) {
        val bounds = node.assertIsDisplayed().fetchSemanticsNode().touchBoundsInRoot
        val minimumPx = 48 * compose.activity.resources.displayMetrics.density
        assertTrue("Touch bounds $bounds are smaller than 48 dp", bounds.width >= minimumPx - 1f && bounds.height >= minimumPx - 1f)
    }

    private fun save(name: String, bitmap: Bitmap) {
        File(context.getExternalFilesDir(null), "$name.png").outputStream().use {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
        }
    }
}
