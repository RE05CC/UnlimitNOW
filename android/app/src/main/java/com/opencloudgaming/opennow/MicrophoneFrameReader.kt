package com.opencloudgaming.opennow

internal const val MICROPHONE_SAMPLE_RATE = 48_000
internal const val MICROPHONE_FRAME_SAMPLES = MICROPHONE_SAMPLE_RATE / 100
private const val PERMISSION_CHECK_MS = 250L
private const val ROUTE_START_TIMEOUT_MS = 500L

/**
 * One invocation owns one capture generation. Never reuse a partial frame,
 * timestamp or route across a mute, reconnect or recorder restart.
 *
 * The caller has already checked permission before opening AudioRecord. Check
 * periodically even when the device returns no data, without issuing a package
 * manager query per read. Android may revoke the grant or silence capture itself.
 */
internal inline fun readMicrophoneFrames(
    selectedDeviceId: Int?,
    active: () -> Boolean,
    nowMs: () -> Long,
    permissionGranted: () -> Boolean,
    routedDeviceId: () -> Int?,
    read: (ShortArray, Int, Int) -> Int,
    awaitData: (Long) -> Unit,
    send: (ShortArray, Long, Boolean) -> Boolean,
) {
    val samples = ShortArray(MICROPHONE_FRAME_SAMPLES)
    val startedAt = nowMs()
    var nextPermissionCheck = startedAt
    var routeConfirmed = false
    var filled = 0
    var timestamp = 0L
    var restart = true
    var nextFrameAt = startedAt
    while (active()) {
        val count = read(samples, filled, samples.size - filled)
        if (!active()) break
        check(count in 0..samples.size - filled) { "Microphone read failed ($count)" }
        val now = nowMs()
        if (now >= nextPermissionCheck) {
            check(permissionGranted()) { "Microphone permission is unavailable" }
            nextPermissionCheck = now + PERMISSION_CHECK_MS
        }
        if (count == 0) {
            // When caught up, wake just before another 10 ms frame is due.
            // A backlog is always drained immediately. Mute/stop wake this wait.
            awaitData((nextFrameAt - now - 1).coerceIn(2L, 8L))
            continue
        }
        if (selectedDeviceId != null) {
            // setPreferredDevice is only a preference. Never forward samples
            // from a fallback route. Some devices publish their first route late.
            val actual = routedDeviceId()
            if (actual == null && !routeConfirmed && now - startedAt < ROUTE_START_TIMEOUT_MS) continue
            check(actual == selectedDeviceId) { "Selected microphone is unavailable" }
            routeConfirmed = true
        }
        filled += count
        if (filled < samples.size) continue
        if (!active()) break
        if (restart) timestamp = now * (MICROPHONE_SAMPLE_RATE / 1000)
        check(send(samples, timestamp, restart)) { "Microphone transport is unavailable" }
        timestamp += samples.size
        restart = false
        filled = 0
        nextFrameAt = now + 10L
    }
}
