package com.opencloudgaming.opennow

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class PerformanceHistoryUiInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun opensSavedReportAndComparesDifferentTransports() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "performance-ui-${UUID.randomUUID()}.db"
        val store = PerformanceHistoryStore(context, dbName)
        fun save(game: String, transport: PerformanceTransport, time: Long, fps: Int) {
            val collector = SessionPerformanceCollector(game, StreamSettings(fps = fps), "test", "fixture", time, 0)
            collector.record(1000, StreamRuntimeStats(transport = transport, fps = fps, bitrateKbps = 16000,
                decodedFramesDelta = fps.toLong(), videoIntervalMs = 1_000.0))
            store.save(collector.snapshotIfDue(4000, "stopped")!!)
        }
        try {
            save("Fixture WebRTC", PerformanceTransport.WebRTC, 1, 60)
            save("Fixture NVST", PerformanceTransport.NVST, 2, 30)
            compose.setContent { MaterialTheme { PerformanceHistoryDialog(store = store, onClose = {}) } }
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasText("Fixture NVST")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Fixture NVST").performClick()
            compose.onNodeWithText("Session report").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithContentDescription("Fixture WebRTC", substring = false).performClick()
            compose.onNodeWithContentDescription("Fixture NVST", substring = false).performClick()
            compose.onNodeWithText("Compare sessions").assertIsEnabled().performClick()
            compose.waitUntil(30_000) {
                compose.onAllNodes(hasTestTag("performance-report")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Fixture WebRTC").assertIsDisplayed()
            compose.onNodeWithText("Fixture NVST").assertIsDisplayed()
        } finally {
            store.close()
            context.deleteDatabase(dbName)
        }
    }
}
