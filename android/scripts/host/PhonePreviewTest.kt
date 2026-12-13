package com.opencloudgaming.opennow

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Host-only fixtures. No ViewModel initialization, provider calls, user files or remote artwork. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w416dp-h900dp-port-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortraitPhonePreviewTest : PhoneScenes("portrait")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w900dp-h416dp-land-xhdpi", application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapePhonePreviewTest : PhoneScenes("landscape")

abstract class PhoneScenes(private val orientation: String) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun catalog() = render("home")
    @Test fun library() = render("library", page = AppPage.Library)
    @Test fun discover() = render("discover", space = true)
    @Test fun game() = render("details", details = true)
    @Test fun settings() = render("settings", page = AppPage.Settings)
    @Test fun launch() = render("queue", queue = true)

    private fun render(name: String, page: AppPage = AppPage.Home, space: Boolean = false,
                       details: Boolean = false, queue: Boolean = false) {
        val vm = mock(OpenNowViewModel::class.java)
        val context = compose.activity
        val artwork = listOf(R.drawable.catalog_colorful_abstract_background,
            R.drawable.catalog_absolute_cinema_background, R.drawable.catalog_default_background)
        val games = listOf("Nightfall", "Horizon Run", "Meridian", "First Light", "Axiom", "Velocity",
            "Voyager", "Undertow", "Skyway", "Uncharted Stars", "Eclipse", "Orbit").mapIndexed { i, title ->
            val uri = "android.resource://${context.packageName}/${artwork[i % artwork.size]}"
            GameInfo(id = (i + 1).toString(), title = title, imageUrl = uri, tvBannerUrl = uri,
                tvCardImageUrl = uri, screenshotUrl = uri, publisherName = "Horizon Studio",
                description = "Explore a city that changes at sunset. Travel the rooftops and uncover the story behind its missing lights.",
                genres = listOf("ACTION", "ADVENTURE"), isInLibrary = true,
                variants = listOf(GameVariant(id = (i + 1).toString(), store = "STEAM")))
        }
        val settings = AppSettings(experimentalSpaceUi = space, controllerBackgroundAnimations = false,
            controllerUiSounds = false, favoriteGameIds = listOf("1", "3"))
        val state = OpenNowUiState(page = page, games = games, libraryGames = games,
            newlyAddedGames = games.take(4), settings = settings,
            catalogResult = CatalogBrowseResult(games),
            selectedGame = games.first().takeIf { details },
            streamGame = games.first().takeIf { queue }, queuePosition = if (queue) 14 else null,
            streamStatus = if (queue) "queued" else "idle")
        compose.runOnUiThread { context.enableEdgeToEdge() }
        compose.setContent {
            OpenNowTheme(settings, physicalControllerConnected = false) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    if (queue) QueueLoadingScreen(state, vm)
                    else MainShell(state, vm, TopBarMusicControl(false, false, false) {}) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        val root = compose.onRoot()
        root.assertIsDisplayed()
        val bitmap = root.captureToImage().asAndroidBitmap()
        assertEquals(orientation == "portrait", bitmap.height > bitmap.width)
        val file = File(System.getProperty("unlimitnow.previews"), "$orientation-$name.png")
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
    }
}
