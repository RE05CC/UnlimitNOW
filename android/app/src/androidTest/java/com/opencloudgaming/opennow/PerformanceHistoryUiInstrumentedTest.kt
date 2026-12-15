package com.opencloudgaming.opennow

import android.app.Activity
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.core.app.ActivityOptionsCompat
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    @Test fun portraitSessionReportSurvivesCanceledExport() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "export-ui-${UUID.randomUUID()}.db"
        val store = PerformanceHistoryStore(context, dbName)
        val destination = AtomicReference<String>()
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?,
                ) {
                    check(contract is ActivityResultContracts.CreateDocument)
                    destination.set(input as String)
                    dispatchResult(requestCode, Activity.RESULT_CANCELED, null)
                }
            }
        }
        try {
            val collector = SessionPerformanceCollector("Private title", StreamSettings(fps = 120), null, "3.2.0-dev", 1, 0)
            val surface = SurfaceRenderWindow()
            repeat(121) { surface.rendered(it * 8_333_333L) }
            collector.record(1000, StreamRuntimeStats(
                transport = PerformanceTransport.WebRTC, surfaceRender = surface.drain(1_000_000_000L),
                decodedFramesDelta = 120, videoIntervalMs = 1000.0, processCpuPercent = 125.0,
            ))
            val session = collector.snapshotIfDue(1200, "stopped")!!
            store.save(session)
            compose.setContent {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                    MaterialTheme { PerformanceHistoryDialog(store = store, onClose = {}, initialId = session.id) }
                }
            }
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag("performance-report")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("performance-report").performScrollToNode(hasTestTag("surface-timing"))
            compose.onNodeWithText("120 intervals", substring = true).assertIsDisplayed()
            compose.onNodeWithText("p95 8.4 ms", substring = true).assertIsDisplayed()
            compose.onNodeWithTag("report-Device").performClick()
            compose.onNodeWithText("App CPU usage", substring = true).assertIsDisplayed()
            compose.onNodeWithTag("report-Events").performClick()
            compose.onNodeWithText("Session measurements").assertIsDisplayed()
            compose.onNodeWithTag("report-Video").performClick()
            compose.onNodeWithTag("surface-timing").assertIsDisplayed()
            compose.onNodeWithTag("report-Summary").performClick()
            compose.onNodeWithContentDescription("Save measurements").assertIsEnabled().performClick()
            compose.onNodeWithText("Choose destination").performClick()
            compose.waitUntil(20_000) {
                destination.get() != null &&
                    compose.onAllNodes(hasContentDescription("Save measurements") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals("UnlimitNOW-measurements.json", destination.get())
            compose.onNodeWithText("Session report").assertIsDisplayed()
            compose.onNodeWithContentDescription("Save measurements").performClick()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNodeWithContentDescription("Save measurements").assertIsEnabled()
        } finally {
            store.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test fun directReportLoadsHistoryOnRequestAndBackRetainsScrolledRow() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dbName = "history-return-${UUID.randomUUID()}.db"
        val store = PerformanceHistoryStore(context, dbName)
        try {
            val sessions = (1..18).map { number ->
                val collector = SessionPerformanceCollector("Game $number", StreamSettings(), "test", "fixture",
                    number.toLong(), 0)
                collector.snapshotIfDue(4000, "stopped")!!.also { store.save(it) }
            }
            compose.setContent {
                MaterialTheme { PerformanceHistoryDialog(store, onClose = {}, initialId = sessions.last().id) }
            }
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag("performance-report")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Performance history").performClick()
            compose.waitUntil(20_000) {
                compose.onAllNodes(hasTestTag("performance-history-list")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithTag("performance-history-list").performScrollToNode(hasText("Game 1"))
            compose.onNodeWithText("Game 1").assertIsDisplayed().performClick()
            compose.onNodeWithText("Session report").assertIsDisplayed()
            compose.onNodeWithContentDescription("Back").performClick()
            compose.onNodeWithText("Game 1").assertIsDisplayed()
        } finally {
            store.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test fun writesOnlyPickerDocumentsAndClosesOnFailure() {
        val file = Uri.parse("content://documents.example/fixture")
        val sink = ByteArrayOutputStream()
        writeMeasurementDocument(file, "{\"metric\":42}") { sink }
        assertEquals("{\"metric\":42}", sink.toString("UTF-8"))
        for (ref in listOf("file:///tmp/example", "content://", "content://10@${BuildConfig.APPLICATION_ID}.updates/user")) {
            assertThrows(IllegalArgumentException::class.java) {
                writeMeasurementDocument(Uri.parse(ref), "{}") { error("Unexpected open") }
            }
        }
        assertThrows(IllegalArgumentException::class.java) { writeMeasurementDocument(file, "{}") { null } }
        val broken = object : OutputStream() {
            var closed = false
            override fun write(value: Int) { throw IOException("Provider write failed") }
            override fun close() { closed = true }
        }
        assertThrows(IOException::class.java) { writeMeasurementDocument(file, "{}") { broken } }
        assertTrue(broken.closed)
    }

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
            compose.onNodeWithText("1 · Fixture WebRTC").assertIsDisplayed()
            compose.onNodeWithText("2 · Fixture NVST").assertIsDisplayed()
            compose.onNodeWithContentDescription("Save measurements").assertIsEnabled().performClick()
            compose.onNodeWithText("Choose destination").assertIsDisplayed()
        } finally {
            store.close()
            context.deleteDatabase(dbName)
        }
    }
}
