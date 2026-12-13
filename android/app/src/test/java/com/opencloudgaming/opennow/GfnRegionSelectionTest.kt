package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GfnRegionSelectionTest {
    private val provider = defaultProvider()
    private val europe = StreamRegion("West", "https://eu.provider.example/")
    private val regions = listOf(europe, StreamRegion("East", "https://east.provider.example/"))
    private val state = OpenNowUiState(regions = regions)

    @Test fun autoAndAdvertisedManualAddressesAreDistinct() {
        val auto = state.regionSelection(configured = "")
        assertEquals(provider.streamingServiceUrl, auto.baseUrl)
        assertNull(auto.manualRegion)
        assertFalse(auto.savedUnavailable)
        val manual = state.regionSelection(configured = "  https://EU.provider.example:443  ")
        assertEquals(europe, manual.manualRegion)
        assertEquals(europe.url, manual.baseUrl)
        assertFalse(manual.savedUnavailable)
    }

    @Test fun switchingProvidersCannotReuseAnOldCatalogOfDestinations() {
        val partner = provider.copy(streamingServiceUrl = "https://service.partner.example/")
        val switched = state.copy(selectedProvider = partner)
        assertTrue(switched.regionsFor().isEmpty())
        val route = switched.regionSelection(configured = europe.url)
        assertEquals(partner.streamingServiceUrl, route.baseUrl)
        assertTrue(route.savedUnavailable)
        assertEquals(europe, switched.regionSelection(provider, europe.url).manualRegion)
    }

    @Test fun restoredRouteMustBeAnExactAdvertisedOrigin() {
        listOf(
            "https://eu.provider.example.evil.example/",
            "http://eu.provider.example/",
            "https://user@eu.provider.example/",
            "https://eu.provider.example/?x",
            "https://eu.provider.example/#x",
            "https://eu.provider.example:8080/",
            "https://eu.provider.example/other",
            "server-id",
        ).forEach { saved ->
            val route = state.regionSelection(configured = saved)
            assertEquals(provider.streamingServiceUrl, route.baseUrl)
            assertTrue(route.savedUnavailable)
            assertNull(route.manualRegion)
        }
    }

    @Test fun sameNameRegionsAndAutoStayIndividuallySelectable() {
        val options = listOf(europe, regions.last().copy(name = "West"), StreamRegion("Auto", "https://central.example/"))
        val labels = regionChoiceLabels(options, "Auto")
        assertEquals(options, labels.values.toList())
        assertFalse("Auto" in labels)
        assertTrue(labels.keys.all { " · " in it })
    }

    @Test fun unavailableDoesNotOverwriteSelectionAndResolvesWhenCatalogReturns() {
        val local = AppSettings(stream = StreamSettings(region = europe.url))
        val restored = decodeSettingsBackup(encodeSettingsBackup(local).inputStream())
        val launching = state.copy(settings = restored, regions = emptyList())
        assertTrue(launching.regionSelection().savedUnavailable)
        assertEquals(europe.url, launching.settings.stream.region)
        assertEquals(europe, launching.copy(regions = regions).regionSelection().manualRegion)
    }
}
