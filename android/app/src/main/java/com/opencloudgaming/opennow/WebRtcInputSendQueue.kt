package com.opencloudgaming.opennow

import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shares the single FIFO executor used by pointer flushes. Count both waiting and in-flight
 * sends. Never run a rejected task inline, even when the worker is shutting down.
 */
internal class WebRtcInputSendQueue(private val worker: Executor) {
    enum class Admission { Queued, Full, Closed }

    private val pending = AtomicInteger(0)
    val size: Int get() = pending.get()

    // One Runnable per packet. A coroutine Job per send is unnecessary for non-suspending JNI.
    inline fun enqueue(crossinline send: () -> Unit): Admission {
        if (pending.incrementAndGet() > CAPACITY) {
            pending.decrementAndGet()
            return Admission.Full
        }
        return try {
            worker.execute {
                try {
                    send()
                } finally {
                    pending.decrementAndGet()
                }
            }
            Admission.Queued
        } catch (_: RejectedExecutionException) {
            pending.decrementAndGet()
            Admission.Closed
        }
    }

    companion object {
        const val CAPACITY = 256
    }
}
