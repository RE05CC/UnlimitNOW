package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneLayoutTest {
    @Test fun gameMenuLeavesSpaceForTheStreamAndLargerText() {
        assertEquals(432, sessionPanelWidthDp(900, 1f))
        assertEquals(388, sessionPanelWidthDp(660, 1f))
        assertEquals(452, sessionPanelWidthDp(1360, 1f))
        assertTrue(sessionPanelWidthDp(900, 1.5f) > sessionPanelWidthDp(900, 1f))
    }

    @Test fun distinguishCatalogTransportProblemsFromMembershipOrLaunchFailures() {
        assertEquals(CatalogProblem.Lookup, catalogProblem("Unable to resolve host example.invalid"))
        assertEquals(CatalogProblem.Lookup, catalogProblem("DNS LOOKUP FAILED"))
        assertEquals(CatalogProblem.Timeout, catalogProblem("java.net.SocketTimeoutException"))
        assertEquals(CatalogProblem.Timeout, catalogProblem("request TIMED OUT"))
        assertEquals(CatalogProblem.Other, catalogProblem("Account needs a membership"))
    }

    @Test fun noticesContainNoBearerValueProxyLoginOrEmailAndStayBounded() {
        val summary = safeErrorSummary(
            "Request failed: Bearer fixtureCredential\nhttps://fake:canary@example.invalid " +
                "test@example.invalid   " + "x".repeat(400),
        )
        assertTrue(summary.startsWith("Request failed"))
        assertFalse("fixtureCredential" in summary)
        assertFalse("canary" in summary)
        assertFalse("test@example.invalid" in summary)
        assertFalse('\n' in summary)
        assertEquals(240, summary.length)
    }

    @Test fun phoneSpotlightSharesOneRowOnlyWithEnoughSpace() {
        assertTrue(splitHomeSpotlight(788f, 416, 112f, 1f, 2, false))
        assertFalse(splitHomeSpotlight(390f, 900, 112f, 1f, 3, false))
        assertFalse(splitHomeSpotlight(788f, 416, 112f, 1.65f, 3, false))
        assertFalse(splitHomeSpotlight(788f, 416, 112f, 1f, 0, false))
        assertFalse(splitHomeSpotlight(788f, 416, 112f, 1f, 3, true))
        assertFalse(splitHomeSpotlight(658f, 360, 150f, 1f, 3, false))
    }

    @Test fun heroHeightDoesNotGrowWithUltrawideScreenWidth() {
        assertEquals(183.04f, phoneHeroHeightDp(880f, 416, true), 0.01f)
        assertEquals(183.04f, phoneHeroHeightDp(1250f, 416, true), 0.01f)
        assertEquals(176.15f, phoneHeroHeightDp(384f, 900, false), 0.1f)
        assertEquals(132f, phoneHeroHeightDp(256f, 280, true))
    }

    @Test fun settingsAdaptToFontScaleAndDoNotChangeTvFocusOrder() {
        assertEquals(2, settingsLandingColumns(788f, 1.25f, false))
        assertEquals(1, settingsLandingColumns(788f, 1.3f, false))
        assertEquals(1, settingsLandingColumns(384f, 1f, false))
        assertEquals(1, settingsLandingColumns(1200f, 1f, true))
    }

    private val catalog = listOf(
        GameInfo(id = "a", title = "Nightfall", lastPlayed = "2026-04-07"),
        GameInfo(id = "b", title = "Horizon", lastPlayed = " "),
        GameInfo(id = "c", title = "Voyager", lastPlayed = "2024-12-01",
            variants = listOf(GameVariant(id = "3", store = "STEAM", lastPlayedDate = "2026-07-11"))),
    )

    @Test fun recentUsesNewestStoreDateAndNeverPromotesUnplayedGames() {
        val recent = libraryCollectionGames(catalog, LibraryCollection.Recent, listOf("b"))
        assertEquals(listOf("c", "a"), recent.map { it.id })
        assertSame(catalog, libraryCollectionGames(catalog, LibraryCollection.All, emptyList()))
        val favorites = libraryCollectionGames(catalog, LibraryCollection.Favorites, listOf("c", "b", "b", "moved"))
        assertEquals(listOf("b", "c"), favorites.map { it.id })
    }

    @Test fun backupAndSpaceLibraryHonorSelectionAndTextSearchTogether() {
        val settings = AppSettings(libraryCollection = LibraryCollection.Favorites, favoriteGameIds = listOf("b", "c"))
        val restored = decodeSettingsBackup(encodeSettingsBackup(settings).inputStream())
        val state = OpenNowUiState(page = AppPage.Library, settings = restored, libraryGames = catalog)
        assertEquals(LibraryCollection.Favorites, restored.libraryCollection)
        assertEquals(setOf("c", "b"), spaceUiGames(state).map { it.id }.toSet())
        assertEquals(listOf("b"), spaceUiGames(state.copy(librarySearch = "horizon")).map { it.id })
        assertTrue(spaceUiGames(state.copy(librarySearch = "Nightfall")).isEmpty())
    }

    @Test fun previousSettingsRetainLegacyAccentsAndShowFullLibrary() {
        val previous = OpenNowJson.decodeFromString<AppSettings>("""{"uiAccent":"Violet","librarySortId":"recent"}""")
        assertEquals(UiAccent.Violet, previous.uiAccent)
        assertEquals(LibraryCollection.All, previous.libraryCollection)
        assertEquals(LIBRARY_SORT_RECENT, previous.librarySortId)
    }
}
