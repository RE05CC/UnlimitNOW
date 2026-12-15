package com.opencloudgaming.opennow

import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DISPLAY_IDLE_MS = 15_000L

/**
 * One subscription shared by the overlay and diagnostics. Their regular network samples renew
 * it. One-off reports and stopped streams release it after three normal sampling intervals.
 * Each callback writes only to its own subscription, even after a delayed unregister.
 */
internal class CellularDisplayMonitor(
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = SystemClock::elapsedRealtime,
    private val waitMs: suspend (Long) -> Unit = { delay(it) },
) {
    private class Subscription(var lastReadMs: Long) {
        @Volatile var label: String? = null
        var job: Job? = null
    }

    @Volatile private var active: Subscription? = null

    @Synchronized
    fun sample(register: (update: (String?) -> Unit) -> AutoCloseable?): String? {
        val now = nowMs()
        active?.let {
            it.lastReadMs = now
            return it.label
        }

        val subscription = Subscription(now)
        active = subscription
        subscription.job = scope.launch {
            try {
                val registration = register { subscription.label = it } ?: return@launch
                registration.use {
                    while (true) {
                        val remaining = synchronized(this@CellularDisplayMonitor) {
                            if (active !== subscription) return@launch
                            val left = DISPLAY_IDLE_MS - (nowMs() - subscription.lastReadMs)
                            if (left <= 0L) {
                                active = null
                                return@launch
                            }
                            left
                        }
                        waitMs(remaining)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                // Carrier services may be missing or deny access. Network stats still work.
            } finally {
                synchronized(this@CellularDisplayMonitor) {
                    if (active === subscription) active = null
                }
            }
        }
        return subscription.label
    }

    fun stop() {
        if (active == null) return
        val previous = synchronized(this) { active.also { active = null } }
        previous?.job?.cancel()
    }
}
