package com.opencloudgaming.opennow

internal class PerformanceHistorySummary(val session: SessionPerformance) {
    private val ranges = session.buckets.flatMap { it.metrics.entries }.groupBy({ it.key }, { it.value })
        .mapValues { (_, observations) ->
            PerformanceRange(
                count = observations.sumOf { it.count },
                total = observations.sumOf { it.total },
                minimum = observations.minOf { it.minimum },
                maximum = observations.maxOf { it.maximum },
                last = observations.last().last,
            )
        }

    fun range(metric: PerformanceMetric): PerformanceRange? = ranges[metric]

    val activeDecodedFps: Double?
        get() = session.videoTiming?.takeIf { it.observedFpsMs > 0 }
            ?.let { it.decodedFrameCount * 1000.0 / it.observedFpsMs }

    val measuredVideoKbps: Double?
        get() {
            val timing = session.videoTiming ?: return null
            val elapsedMs = timing.observedBitrateMs?.takeIf { it > 0 } ?: return null
            return timing.receivedVideoBytes?.let { it * 8.0 / elapsedMs }
        }

    val webRtcLossPercent: Double?
        get() {
            val lost = range(PerformanceMetric.LostPackets)?.total ?: return null
            val received = range(PerformanceMetric.ReceivedPackets)?.total ?: return null
            return if (received + lost > 0) lost * 100 / (received + lost) else null
        }

    val batteryDropPoints: Int?
        get() {
            val first = session.firstBatteryPercent ?: return null
            val last = session.lastBatteryPercent ?: return null
            val count = range(PerformanceMetric.BatteryPercent)?.count ?: return null
            return (first - last).takeIf { count >= 2 && session.observedCharging == false && it >= 0 }
        }
}
