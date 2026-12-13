package com.opencloudgaming.opennow

import org.junit.Assert.*
import org.junit.Test

class NvstDecodeWindowTest {
    @Test fun startupAndMissingSamplesAreNotZeroLatency() {
        val window = NvstDecodeWindow()
        assertEquals(NvstDecodeWindow.Sample(0, null, null, null, null), window.drain())
        window.decoded(0L, null)
        assertEquals(NvstDecodeWindow.Sample(1, null, null, null, null), window.drain())
        window.decoded(8_000_000L, -1)
        assertEquals(NvstDecodeWindow.Sample(1, null, 8.0, null, 8.0), window.drain())
    }

    @Test fun usesEveryMeasuredDecodeAndTracksLocalCadenceAcrossPollBoundaries() {
        val window = NvstDecodeWindow()
        window.decoded(0, 8)
        window.decoded(8_000_000, null)
        window.decoded(20_000_000, 2)
        assertEquals(NvstDecodeWindow.Sample(3, 5.0, 10.0, 2.0, 12.0), window.drain())
        assertNull(window.drain().meanIntervalMs)
        window.decoded(1_220_000_000, 0)
        assertEquals(NvstDecodeWindow.Sample(1, 0.0, 1200.0, null, 1200.0), window.drain())
    }

    @Test fun repeatedTimestampsKeepRealBurstsAndClockRegressionIsNotNegativeLatency() {
        val window = NvstDecodeWindow()
        window.decoded(900, 1)
        window.decoded(800, 1)
        window.decoded(800, 1)
        window.decoded(16_000_800, 1)
        assertEquals(NvstDecodeWindow.Sample(4, 1.0, 8.0, 8.0, 16.0), window.drain())
    }

    @Test fun extendedHighRefreshWindowsKeepStablePrecision() {
        val window = NvstDecodeWindow()
        var now = 8_100_000_000_000_000L
        repeat(3600) {
            repeat(120) {
                window.decoded(now, 5)
                now += 8_333_333
            }
            val sample = window.drain()
            assertEquals(120, sample.frames)
            assertEquals(8.333333, sample.meanIntervalMs!!, 0.000001)
            assertEquals(0.0, sample.intervalDeviationMs!!, 0.000001)
        }
    }
}
