package com.opencloudgaming.opennow

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Isolate packet scheduling and pending-slot accounting on one FIFO sender. No networking,
 * JNI, packet creation, channel lock, Android clock or diagnostics. Both paths use the same
 * payload callback, executor, batch limit and completion barrier.
 */
private class Sender : AutoCloseable {
    private val worker = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + worker.asCoroutineDispatcher())
    private val handoffPending = AtomicInteger()
    private val candidate = WebRtcInputSendQueue(worker)
    private val stats = ManagementFactory.getThreadMXBean() as ThreadMXBean
    private val ownerId = Thread.currentThread().id
    private val workerId = worker.submit<Long> { Thread.currentThread().id }.get()
    private var delivered = 0

    private fun accept(sequence: Int) {
        check(sequence == delivered)
        delivered++
    }

    // Matches b898bf0 Streaming.kt sendInput's scheduling of a non-suspending worker call.
    private fun handoff(sequence: Int) {
        check(handoffPending.incrementAndGet() <= 256)
        scope.launch {
            try {
                accept(sequence)
            } finally {
                handoffPending.decrementAndGet()
            }
        }
    }

    private fun current(sequence: Int) {
        check(candidate.enqueue { accept(sequence) } == WebRtcInputSendQueue.Admission.Queued)
    }

    private fun cpu() = stats.getThreadCpuTime(ownerId) + stats.getThreadCpuTime(workerId)
    private fun bytes() = stats.getThreadAllocatedBytes(ownerId) + stats.getThreadAllocatedBytes(workerId)

    fun measure(trial: Int, original: Boolean, batch: Int) {
        check(stats.isThreadCpuTimeEnabled && stats.isThreadAllocatedMemoryEnabled)
        val count = 32_768
        check(count % batch == 0)
        delivered = 0
        var sequence = 0
        val before = bytes()
        val started = cpu()
        repeat(count / batch) {
            repeat(batch) {
                if (original) handoff(sequence++) else current(sequence++)
            }
            // The barrier provides the happens-before edge and the same overhead for both runs.
            worker.submit {}.get(10, TimeUnit.SECONDS)
            check(delivered == sequence && handoffPending.get() == 0 && candidate.size == 0)
        }
        val nanos = cpu() - started
        val allocated = bytes() - before
        if (trial > 0) {
            println(String.format(Locale.US, "%d,%s,%d,%d,%.2f,%.2f",
                trial, if (original) "b898bf0" else "3.2", batch, count,
                nanos.toDouble() / count, allocated.toDouble() / count))
        }
    }

    override fun close() {
        scope.cancel()
        worker.shutdown()
        check(worker.awaitTermination(10, TimeUnit.SECONDS))
    }
}

fun main() {
    println("trial,version,batch,packets,cpu_ns_per_packet,allocated_bytes_per_packet")
    Sender().use { sender ->
        for (batch in listOf(16, 128)) {
            for (trial in -4..12) {
                sender.measure(trial, trial % 2 == 0, batch)
                sender.measure(trial, trial % 2 != 0, batch)
            }
        }
    }
}
