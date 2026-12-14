package com.opencloudgaming.opennow

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive

/**
 * One partial wake lock for a running foreground service AND a live stream.
 * The process may briefly have two clients during activity recreation. No
 * token retains an Activity, service, renderer or client.
 */
internal class StreamWakeLease {
    private val clients = MutableStateFlow(emptySet<Any>())

    fun start(token: Any) = clients.update { it + token }
    fun stop(token: Any) = clients.update { it - token }

    /** The service cancels this collector on STOP, timeout or destruction. */
    suspend fun holdWhileForeground(
        acquire: (Long) -> Unit,
        release: () -> Unit,
        wait: suspend (Long) -> Unit = { delay(it) },
    ) {
        clients.map { it.isNotEmpty() }.distinctUntilChanged().collectLatest { active ->
            if (!active) return@collectLatest
            try {
                while (currentCoroutineContext().isActive) {
                    // Reacquiring a non-reference-counted lock renews the timeout.
                    // If the worker stalls or disappears, Android still has a deadline.
                    acquire(TIMEOUT_MS)
                    wait(TIMEOUT_MS / 2)
                }
            } finally {
                release()
            }
        }
    }

    private companion object {
        const val TIMEOUT_MS = 10L * 60_000
    }
}
