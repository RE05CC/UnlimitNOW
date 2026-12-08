package com.opencloudgaming.opennow

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Test

class StreamStatusBoundsTest {
    private val bounds = StreamStatusBounds(Offset(36f, 0f), Offset(700f, 422f))

    @Test fun fullBoundsPositionRoundTripsAtBothLetterboxEdges() {
        for (edge in listOf(0f, 422f)) {
            val expected = Offset(368f, edge)
            val fractions = bounds.fractions(expected)
            val settings = AppSettings(streamStatsCustomX = fractions.x, streamStatsCustomY = fractions.y,
                streamStatsPositionUsesFullBounds = true, streamStatsStyle = StreamStatsStyle.Small)
            val restored = OpenNowJson.decodeFromString<AppSettings>(OpenNowJson.encodeToString(settings))
            assertEquals(expected, bounds.position(restored, margin = 8f))
        }
    }

    @Test fun oldCustomCoordinateKeepsItsVisibleMarginAndResetRestoresPreset() {
        val legacy = OpenNowJson.decodeFromString<AppSettings>(
            """{"streamStatsCustomX":0.0,"streamStatsCustomY":1.0,"streamStatsPosition":"Center"}""",
        )
        assertEquals(Offset(44f, 414f), bounds.position(legacy, margin = 8f))
        val reset = legacy.copy(streamStatsCustomX = null, streamStatsCustomY = null)
        assertEquals(Offset(368f, 8f), bounds.position(reset, margin = 8f))
    }

    @Test fun draggingPastCutoutAndDisplayEdgesCanImmediatelyMoveBackIn() {
        val atEdge = bounds.clamp(Offset(-500f, 900f))
        assertEquals(Offset(36f, 422f), atEdge)
        assertEquals(Offset(40f, 419f), bounds.clamp(atEdge + Offset(4f, -3f)))
    }
}
