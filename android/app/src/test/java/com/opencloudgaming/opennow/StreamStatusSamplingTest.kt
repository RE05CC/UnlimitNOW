package com.opencloudgaming.opennow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamStatusSamplingTest {
    private val passive = StreamStatsMetrics(battery = false, connection = false)
    private val sample = AndroidRuntimeDiagnosticsSnapshot(batteryPercent = 62, networkKind = AndroidNetworkKind.Wifi)
    private val calls = mutableListOf<String>()

    private fun read(metrics: StreamStatsMetrics, recent: AndroidRuntimeDiagnosticsSnapshot? = null) =
        readStreamStatus(
            metrics, recent,
            readBattery = { calls += "battery"; sample },
            readNetwork = { calls += "network"; sample },
            readWifiName = { calls += "ssid"; "Test" },
        )

    @Test fun temperatureUsesTheRecentSensorWithoutNetworkOrLevelPermission() {
        val temperature = passive.copy(batteryTemperature = true)
        val recent = AndroidRuntimeDiagnosticsSnapshot(batteryTemperatureC = 37.4f)
        assertEquals(37.4f, read(temperature, recent).batteryTemperatureC)
        assertTrue(calls.isEmpty())
        assertNull(read(temperature, sample).batteryTemperatureC)
        assertEquals(listOf("battery"), calls)
        assertNull(read(passive, recent).batteryTemperatureC)
    }

    @Test fun fpsAndPingNeedNoAndroidServiceCalls() {
        assertEquals(CompactStreamDeviceStatus(), read(passive))
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun defaultOverlayReusesBothSamplesWithoutReadingTheNetworkName() {
        val status = read(StreamStatsMetrics(), sample)
        assertEquals(62, status.batteryPercent)
        assertEquals(AndroidNetworkKind.Wifi, status.networkKind)
        assertNull(status.wifiName)
        assertEquals(emptyList<String>(), calls)
    }

    @Test fun missingMeasurementsOnlyQuerySelectedServices() {
        assertEquals(62, read(passive.copy(sessionBattery = true)).batteryPercent)
        assertEquals(listOf("battery"), calls)
        val network = read(passive.copy(connection = true))
        assertNull(network.batteryPercent)
        assertEquals(listOf("battery", "network"), calls)
        assertEquals("Test", read(passive.copy(wifiSsid = true), sample).wifiName)
        assertEquals(listOf("battery", "network", "ssid"), calls)
    }

    @Test fun networkRevocationDoesNotBreakBatteryOrAttemptSsidLookup() {
        val status = readStreamStatus(
            StreamStatsMetrics(wifiSsid = true), null, { sample },
            { throw SecurityException("unavailable") }, { calls += "ssid"; "Test" },
        )
        assertEquals(62, status.batteryPercent)
        assertEquals(AndroidNetworkKind.Unknown, status.networkKind)
        assertEquals(emptyList<String>(), calls)
    }
}
