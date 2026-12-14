package com.opencloudgaming.opennow

/**
 * The user switch and the input channel are independent. Park the capture
 * worker while either is off. A fast disconnect/reconnect must invalidate
 * both the partial PCM buffer and the permission carried by queued packets.
 *
 * [publish] only updates the native permit. Never record, encode or wait for
 * the network while holding this monitor.
 */
internal class MicrophoneCaptureGate(private val publish: (Long) -> Unit) {
    private val change = Object()
    private var requested = false
    private var ready = false
    private var closed = false
    private var sequence = 0L
    @Volatile private var active = 0L

    fun setEnabled(value: Boolean) = synchronized(change) {
        if (!closed && requested != value) {
            requested = value
            update()
        }
    }

    fun setReady(value: Boolean) = synchronized(change) {
        if (!closed && ready != value) {
            ready = value
            update()
        }
    }

    fun awaitCapture(): Long? = synchronized(change) {
        while (!closed && active == 0L) change.wait()
        if (closed) null else active
    }

    fun isActive(generation: Long): Boolean = generation != 0L && active == generation

    fun awaitData(generation: Long, delayMs: Long) = synchronized(change) {
        if (isActive(generation)) change.wait(delayMs)
    }

    fun disableIfCurrent(generation: Long): Boolean = synchronized(change) {
        if (!isActive(generation)) return false
        requested = false
        update()
        true
    }

    fun close() = synchronized(change) {
        if (!closed) {
            closed = true
            update()
        }
    }

    private fun update() {
        if (requested && ready && !closed) {
            val next = ++sequence
            publish(next)
            active = next
        } else if (active != 0L) {
            active = 0
            publish(0)
        }
        change.notifyAll()
    }
}
