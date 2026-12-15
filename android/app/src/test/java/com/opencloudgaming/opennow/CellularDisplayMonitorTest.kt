package com.opencloudgaming.opennow

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CellularDisplayMonitorTest {
    private class Carrier {
        val callbacks = mutableListOf<(String?) -> Unit>()
        var closed = 0

        fun register(update: (String?) -> Unit): AutoCloseable {
            callbacks += update
            return AutoCloseable { closed++ }
        }
    }

    @Test
    fun frequentSamplesReuseTheListenerThenIdleClosesIt() = runBlocking {
        withTimeout(5_000L) {
            var now = 0L
            val waits = Channel<Long>(Channel.UNLIMITED)
            val resume = Channel<Unit>(Channel.UNLIMITED)
            val carrier = Carrier()
            val monitor = CellularDisplayMonitor(this, { now }) { waits.send(it); resume.receive() }
            assertNull(monitor.sample(carrier::register))
            assertEquals(15_000L, waits.receive())
            carrier.callbacks.single()("5G+")
            now = 5_000L
            assertEquals("5G+", monitor.sample(carrier::register))
            now = 15_000L
            resume.send(Unit)
            assertEquals(5_000L, waits.receive())
            assertEquals(0, carrier.closed)
            now = 20_000L
            resume.send(Unit)
            yield()
            assertEquals(1, carrier.closed)
            assertNull(monitor.sample(carrier::register))
            assertEquals(15_000L, waits.receive())
            monitor.stop()
            yield()
            assertEquals(2, carrier.closed)
        }
    }

    @Test
    fun networkSwitchRetiresThePreviousCallbackEvenIfItArrivesLate() = runBlocking {
        val carrier = Carrier()
        val monitor = CellularDisplayMonitor(this, { 0L })
        monitor.sample(carrier::register)
        yield()
        carrier.callbacks.first()("LTE")
        monitor.stop()
        monitor.stop()
        assertNull(monitor.sample(carrier::register))
        yield()
        carrier.callbacks.last()("5G")
        carrier.callbacks.first()("LTE+")
        assertEquals("5G", monitor.sample(carrier::register))
        assertEquals(2, carrier.callbacks.size)
        assertEquals(1, carrier.closed)
        monitor.stop()
        yield()
        assertEquals(2, carrier.closed)
    }

    @Test
    fun missingOrDeniedServiceNeverBreaksStreamingAndCanRecover() = runBlocking {
        val carrier = Carrier()
        val monitor = CellularDisplayMonitor(this, { 0L })
        assertNull(monitor.sample { throw SecurityException() })
        yield()
        assertNull(monitor.sample { null })
        yield()
        assertNull(monitor.sample(carrier::register))
        yield()
        carrier.callbacks.single()("LTE")
        assertEquals("LTE", monitor.sample(carrier::register))
        monitor.stop()
    }
}
