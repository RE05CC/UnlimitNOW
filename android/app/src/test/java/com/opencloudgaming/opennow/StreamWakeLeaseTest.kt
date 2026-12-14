package com.opencloudgaming.opennow

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test

class StreamWakeLeaseTest {
    @Test fun foregroundWithoutPlaybackTakesNoLockAndRenewalStopsWithLastClient() = runBlocking {
        withTimeout(5_000) {
            val lease = StreamWakeLease()
            val a = Any()
            val b = Any()
            val events = Channel<Long>(Channel.UNLIMITED)
            val advance = Channel<Unit>(Channel.UNLIMITED)
            val worker = launch {
                lease.holdWhileForeground(
                    acquire = { events.trySend(it).getOrThrow() },
                    release = { events.trySend(0).getOrThrow() },
                    wait = { interval ->
                        assertEquals(300_000L, interval)
                        advance.receive()
                    },
                )
            }
            yield()
            assertTrue(events.tryReceive().isFailure)
            lease.start(a)
            assertEquals(600_000L, events.receive())
            lease.start(a)
            lease.start(b)
            lease.stop(a)
            lease.stop(a)
            advance.send(Unit)
            assertEquals(600_000L, events.receive())
            lease.stop(b)
            assertEquals(0L, events.receive())
            advance.send(Unit)
            worker.cancelAndJoin()
            assertTrue(events.tryReceive().isFailure)
        }
    }

    @Test fun serviceRestartWithRunningClientReleasesEachLockExactlyOnce() = runBlocking {
        withTimeout(5_000) {
            val lease = StreamWakeLease()
            val token = Any()
            lease.start(token)
            repeat(3) {
                val acquired = CompletableDeferred<Unit>()
                var releases = 0
                val worker = launch {
                    lease.holdWhileForeground({ acquired.complete(Unit) }, { releases++ })
                }
                acquired.await()
                worker.cancelAndJoin()
                assertEquals(1, releases)
            }
            lease.stop(token)
        }
    }
}
