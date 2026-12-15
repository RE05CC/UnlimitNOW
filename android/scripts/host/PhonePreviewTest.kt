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
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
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

/** The same three local drawables fill different sizes. Reusing a larger cached
 * decode for a smaller card makes its resampling depend on request order. */
class PhonePreviewApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context).memoryCache(null).diskCache(null).build()
}

/** Host-only fixtures. No ViewModel initialization, provider calls, user files or remote artwork. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w416dp-h900dp-port-xhdpi", application = PhonePreviewApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PortraitPhonePreviewTest : PhoneScenes("portrait")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w900dp-h416dp-land-xhdpi", application = PhonePreviewApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LandscapePhonePreviewTest : PhoneScenes("landscape")

abstract class PhoneScenes(private val orientation: String) {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun report() {
        val context = compose.activity
        val dbName = "preview-${java.util.UUID.randomUUID()}.db"
        val store = PerformanceHistoryStore(context, dbName)
        try {
            val settings = AppSettings()
            val collector = SessionPerformanceCollector(
                "Simulated session", StreamSettings(fps = 120, maxBitrateMbps = 45,
                    codec = VideoCodec.H265, resolution = "1920x1080"),
                "TEST", BuildConfig.VERSION_NAME, 1_757_555_100_000, 0, startupToVideoMs = 1520,
            )
            val window = SurfaceRenderWindow()
            var at = 0L
            window.rendered(at)
            repeat(60) { i ->
                repeat(120) { index ->
                    at += if (i % 15 == 0 && index == 0) 16_666_666L else 8_333_333L
                    window.rendered(at)
                }
                collector.record((i + 1) * 1000L, StreamRuntimeStats(
                    transport = PerformanceTransport.WebRTC, videoIntervalMs = 1000.0,
                    surfaceRender = window.drain(at), receivedFps = 120, decodedFramesDelta = (119 + i % 2).toLong(),
                    resolution = "1920x1080", codec = "H265", pingMs = 18 + i % 7,
                ))
            }
            val session = collector.snapshotIfDue(60100, "stopped")!!
            store.save(session)
            assertEquals("Preview report failed its database round trip", session.id, store.read(session.id)?.id)
            compose.runOnUiThread { context.enableEdgeToEdge() }
            compose.setContent {
                OpenNowTheme(settings, physicalControllerConnected = false) {
                    PerformanceHistoryDialog(store, {}, initialId = session.id)
                }
            }
            val unavailable = context.getString(R.string.performance_report_unavailable)
            compose.waitUntil(20_000) {
                compose.onNodeWithText(unavailable).assertDoesNotExist()
                compose.onAllNodes(hasTestTag("performance-report")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Simulated session").assertIsDisplayed()
            compose.onNodeWithContentDescription("Save measurements").assertIsDisplayed().assertIsEnabled()
            val root = compose.onNode(isDialog())
            val bitmap = root.captureToImage().asAndroidBitmap()
            assertEquals(orientation == "portrait", bitmap.height > bitmap.width)
            val file = File(System.getProperty("unlimitnow.previews"), "$orientation-report.png")
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            store.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test fun catalog() = render("home")
    @Test fun library() = render("library", page = AppPage.Library)
    @Test fun discover() = render("discover", space = true)
    @Test fun game() = render("details", details = true)
    @Test fun settings() = render("settings", page = AppPage.Settings)
    @Test fun launch() = render("queue", queue = true)
    @Test fun pending() = render("connection", queue = true)
    @Test fun waitingError() = render("connection-error", queue = true)
    @Test fun searchLibrary() = render("search", page = AppPage.Library)
    @Test fun missingLibrary() = render("no-results", page = AppPage.Library)
    @Test fun libraryInSpace() = render("space-library", page = AppPage.Library, space = true)
    @Test fun streamSettings() = render("stream-settings", page = AppPage.Settings)
    @Test fun account() = render("account", page = AppPage.Settings)
    @Test fun controls() = render("quick-menu")
    @Test fun profiles() = render("profiles")
    @Test fun overlay() = render("overlay")
    @Test fun floating() = render("floating")
    @Test fun firstFrame() = render("decoder")
    @Test fun networkIssue() = render("network-error")
    @Test fun emptyCatalog() = render("loading")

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
        val inQueue = name == "queue"
        val library = games.takeUnless { name == "loading" }.orEmpty()
        val state = OpenNowUiState(page = page, games = library, libraryGames = library,
            loadingGames = name == "loading",
            newlyAddedGames = library.take(4), settings = settings,
            catalogResult = CatalogBrowseResult(library),
            authSession = if (name == "account") AuthSession(
                defaultProvider(), AuthTokens("", expiresAt = 0),
                AuthUser("fixture", "Night Sky", membershipTier = "Ultimate"),
            ) else null,
            librarySearch = when (name) {
                "search" -> "Night"
                "no-results" -> "Polar Lights"
                else -> ""
            },
            settingsRouteTarget = when (name) {
                "stream-settings" -> SettingsRouteTarget.Stream
                "account" -> SettingsRouteTarget.Account
                else -> null
            },
            selectedGame = games.first().takeIf { details },
            streamGame = games.first().takeIf { queue }, queuePosition = if (inQueue) 14 else null,
            launchPhase = if (queue && !inQueue) "Connecting stream" else "",
            error = when (name) {
                "connection-error" -> "Connection interrupted. Check your network."
                "network-error" -> "Unable to resolve host fixture.invalid"
                else -> null
            },
            streamStatus = if (inQueue) "queued" else if (queue) "connecting" else "idle")
        compose.runOnUiThread { context.enableEdgeToEdge() }
        val pendingImages = java.util.concurrent.atomic.AtomicInteger()
        val observedImages = java.util.concurrent.atomic.AtomicBoolean()
        val trackImages: (Int) -> Unit = { delta ->
            if (delta > 0) observedImages.set(true)
            check(pendingImages.addAndGet(delta) >= 0) { "Unbalanced artwork requests for $name" }
        }
        compose.setContent {
            OpenNowTheme(settings, physicalControllerConnected = false) {
                CompositionLocalProvider(LocalImageLoadingTracker provides trackImages) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        if (name == "overlay" || name == "floating") PreviewOverlay(name == "floating")
                        else if (name == "profiles") Box(Modifier.fillMaxSize(),
                            contentAlignment = androidx.compose.ui.Alignment.Center) {
                            StreamProfilePicker(settings, null, {}) {}
                        }
                        else if (name == "quick-menu") PreviewSessionPanel(settings, games.first())
                        else if (name == "decoder") InitialStreamConnectionOverlay(games.first().title,
                            initialStreamConnectionStatus("connecting"))
                        else if (queue) QueueLoadingScreen(state, vm)
                        else MainShell(state, vm, TopBarMusicControl(false, false, false) {}) {}
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitUntil(5_000) {
            // Pump the host looper as well as Compose's frame clock for Coil completions.
            compose.waitForIdle()
            pendingImages.get() == 0
        }
        if (name == "home" || name == "library") {
            assertTrue("Nested artwork requests went unobserved for $name", observedImages.get())
        }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        val root = compose.onRoot()
        root.assertIsDisplayed()
        when {
            name == "overlay" || name == "floating" -> {
                val hud = compose.onNodeWithTag("preview-hud").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val picture = compose.onNodeWithTag("preview-picture").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
                val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
                assertTrue(hud.left >= 0 && hud.right <= screen.right && hud.top >= 0 && hud.bottom <= screen.bottom)
                if (name == "overlay") {
                    compose.onNodeWithTag("bar-SurfaceFps").assertIsDisplayed()
                    compose.onNodeWithTag("bar-TargetFps").assertIsDisplayed()
                    assertTrue(!hud.overlaps(picture))
                } else {
                    compose.onNodeWithTag("bar-SurfaceFps").assertDoesNotExist()
                    compose.onNodeWithText("119 / 120").assertIsDisplayed()
                }
            }
            name == "profiles" -> {
                compose.onNodeWithTag("profile-save-current").assertIsDisplayed().assertHasClickAction()
                compose.onNodeWithTag("profile-balanced").assertIsDisplayed().assertHasClickAction()
                compose.onNodeWithTag("profile-competitive").assertHeightIsAtLeast(48.dp)
            }
            name == "decoder" -> {
                compose.onNodeWithText(context.getString(R.string.stream_connection_starting_title)).assertIsDisplayed()
            }
            name == "network-error" -> {
                compose.onNodeWithText(context.getString(R.string.catalog_dns_title)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.catalog_refresh_games)).assertIsDisplayed().assertHasClickAction()
                compose.onNodeWithText("fixture.invalid", substring = true).assertDoesNotExist()
            }
            name == "quick-menu" -> {
                compose.onNodeWithText(context.getString(R.string.stream_panel_title)).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.stream_panel_exit)).assertHasClickAction()
                    .assertHeightIsAtLeast(48.dp).assertIsDisplayed()
                if (orientation == "landscape") {
                    val width = compose.onNodeWithTag("session-panel").fetchSemanticsNode().size.width
                    assertTrue(width <= compose.onRoot().fetchSemanticsNode().size.width * .55f)
                }
            }
            queue -> {
                val status = if (inQueue) context.getString(R.string.queue_position, 14)
                    else context.getString(R.string.queue_connecting_stream)
                compose.onNodeWithTag("launch-status").assertTextEquals(status).assertIsDisplayed()
                compose.onNodeWithText(context.getString(R.string.action_minimize))
                    .assertHasClickAction().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                compose.onNodeWithText(context.getString(R.string.action_cancel))
                    .assertHasClickAction().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
                state.error?.let { compose.onNodeWithText(it).assertIsDisplayed() }
            }
            name == "discover" -> {
                compose.onNodeWithTag("space-hero-open").assertHasClickAction().assertIsDisplayed()
                compose.onNodeWithTag("space-game-rail").assertIsDisplayed()
            }
            state.librarySearch.isNotEmpty() -> {
                compose.onNode(hasSetTextAction() and hasText(state.librarySearch)).assertIsDisplayed()
                compose.onNodeWithContentDescription(context.getString(R.string.search_clear)).assertIsDisplayed()
            }
            name == "library" -> compose.onNodeWithText(context.getString(R.string.store_favorites))
                .assertHasClickAction().assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
        val bitmap = root.captureToImage().asAndroidBitmap()
        assertEquals(orientation == "portrait", bitmap.height > bitmap.width)
        val file = File(System.getProperty("unlimitnow.previews"), "$orientation-$name.png")
        file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        if (name == "quick-menu") {
            compose.onNodeWithContentDescription(context.getString(R.string.stream_panel_expand)).performClick()
            compose.onNodeWithContentDescription(context.getString(R.string.stream_panel_collapse)).assertIsDisplayed()
            assertEquals(root.fetchSemanticsNode().size.width,
                compose.onNodeWithTag("session-panel").fetchSemanticsNode().size.width)
        }
    }
}
