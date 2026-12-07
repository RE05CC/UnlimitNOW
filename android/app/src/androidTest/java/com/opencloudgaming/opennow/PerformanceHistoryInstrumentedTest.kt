package com.opencloudgaming.opennow

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class PerformanceHistoryInstrumentedTest {
    @Test fun finalCheckpointSurvivesReopenStaleWriteAndRetention() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-performance-${UUID.randomUUID()}.db"
        fun session(at: Long) = SessionPerformanceCollector("game", StreamSettings(), null, "test", at, 0)
        val archived = session(2)
        archived.record(1000, StreamRuntimeStats(fps = 0, transport = PerformanceTransport.WebRTC))
        val checkpoint = archived.snapshotIfDue(1000)!!
        val final = archived.snapshotIfDue(2000, "stopped")!!
        try {
            PerformanceHistoryStore(context, name).use { db ->
                db.setRetention(2)
                db.save(session(1).snapshotIfDue(100)!!)
                db.save(checkpoint)
                db.save(final)
                db.save(checkpoint)
                db.save(session(3).snapshotIfDue(300)!!)
            }
            PerformanceHistoryStore(context, name).use { db ->
                assertEquals(2, db.retention())
                assertEquals(listOf(3L, 2L), db.entries().map { it.startEpochMs })
                assertEquals(final, db.read(final.id))
                db.setRetention(1)
                assertNull(db.read(final.id))
                assertNull(db.entries().single().end)
            }
        } finally { context.deleteDatabase(name) }
    }
}
