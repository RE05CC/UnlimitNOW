package com.opencloudgaming.opennow

import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.coroutines.resume
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine

/** Warm once, then time up to two TCP connects. DNS and the warmup are excluded.
 * A selector measurement describes a front door, never a stream RTT or a specific rig.
 */
internal suspend fun measureGfnRoute(
    connect: suspend () -> Long?,
    separateSamples: suspend () -> Unit = { delay(50) },
): Long? {
    currentCoroutineContext().ensureActive()
    val warmed = connect() != null
    currentCoroutineContext().ensureActive()
    val first = connect()
    if (!warmed && first == null) return null
    separateSamples()
    currentCoroutineContext().ensureActive()
    val second = connect()
    return when {
        first == null -> second
        second == null -> first
        else -> (first + second + 1L) / 2L
    }
}

/** Called on IO. Closing the socket cancels a connect if the selector is dismissed. */
internal suspend fun timeGfnConnect(address: InetSocketAddress): Long? =
    suspendCancellableCoroutine { continuation ->
        val socket = Socket()
        continuation.invokeOnCancellation { runCatching { socket.close() } }
        val result = try {
            socket.use {
                val start = System.nanoTime()
                it.connect(address, 750)
                ((System.nanoTime() - start + 500_000L) / 1_000_000L).coerceAtLeast(1)
            }
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
        continuation.resume(result)
    }
