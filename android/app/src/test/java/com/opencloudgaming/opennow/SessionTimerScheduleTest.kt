package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionTimerScheduleTest {
    @Test
    fun visibleTicksFollowTheSessionBoundaryAfterJitter() {
        assertEquals(1_000L, sessionTimerDelayMs(0, 60, visible = true))
        assertEquals(1_000L, sessionTimerDelayMs(-120, 60, visible = true))
        assertEquals(743L, sessionTimerDelayMs(4_257, 0, visible = true))
        assertEquals(1L, sessionTimerDelayMs(8_999, 1, visible = true))
    }

    @Test
    fun hiddenTimerSleepsUntilTheNextWarningOrClockCheck() {
        assertEquals(60_000L, sessionTimerDelayMs(0, 28_800, visible = false))
        assertEquals(60_000L, sessionTimerDelayMs(0, 60, visible = false))
        assertEquals(60_000L, sessionTimerDelayMs(0, 0, visible = false))
        for (threshold in SESSION_WARNING_THRESHOLDS_SECONDS) {
            assertEquals(1L, sessionTimerDelayMs(999, threshold + 1, visible = false))
            assertEquals(18_876L, sessionTimerDelayMs(1_124, threshold + 19, visible = false))
        }
    }

    @Test
    fun eachPlanWakesOnceAMinuteAndHitsEveryWarningExactlyOnTime() {
        for (hours in listOf(1, 6, 8)) {
            val limit = SmartSessionLimit("Test", hours, SessionTimerMode.Stopwatch)
            val warnings = SessionTimerWarnings()
            val received = mutableListOf<Int>()
            var nowMs = 0L
            var intervals = 0
            while (nowMs < hours * 3_600_000L) {
                val remaining = sessionRemainingSeconds(limit, 0, nowMs)
                warnings.advance(remaining)?.let {
                    assertEquals(it, remaining)
                    received.add(it)
                }
                nowMs += sessionTimerDelayMs(nowMs, remaining, visible = false)
                intervals++
            }
            assertEquals(SESSION_WARNING_THRESHOLDS_SECONDS, received)
            assertEquals(hours * 60, intervals)
        }
    }

    @Test
    fun resumingAfterMultipleThresholdsOnlyWarnsForTheMostRecentOne() {
        val warnings = SessionTimerWarnings()
        assertNull(warnings.advance(1_900))
        assertEquals(300, warnings.advance(292))
        assertNull(warnings.advance(650))
        assertNull(warnings.advance(600))
        assertNull(warnings.advance(300))
        assertEquals(180, warnings.advance(180))
        assertNull(warnings.advance(0))
    }

    @Test
    fun reconnectAndMenuTogglesCannotReplayOrMissAThreshold() {
        val warnings = SessionTimerWarnings()
        assertNull(warnings.advance(301))
        assertEquals(300, warnings.advance(300))
        assertNull(warnings.advance(300))
        assertNull(SessionTimerWarnings().advance(300))
    }
}
