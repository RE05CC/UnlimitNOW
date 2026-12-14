// Offline host comparison. See README.md for the original file and build command.
package com.opencloudgaming.opennow

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder.LITTLE_ENDIAN
import kotlin.random.Random

private const val STEP_NS = 10_000_000L
private const val BLOCKS = 4_000
private val counters = ManagementFactory.getThreadMXBean() as ThreadMXBean
private val game = ByteBuffer.allocateDirect(1_920).order(LITTLE_ENDIAN).apply {
    repeat(960) { putShort((it * 79).toShort()) }
    flip()
}
private val voice = ShortArray(480) { (it * 113).toShort() }

// Reproduce the AndroidStreamRecorder conversion before the old mixer.
private fun oldPacket(input: ShortArray) = ByteBuffer.allocate(input.size * 2).order(LITTLE_ENDIAN).apply {
    asShortBuffer().put(input)
}

private fun checkEquivalence() {
    val old = BaselineRecordingAudioMixer(0)
    val new = RecordingAudioMixer(0)
    val random = Random(222)
    repeat(2_000) { block ->
        val pts = block * STEP_NS
        val time = pts + random.nextLong(-80_000_000, 80_000_001)
        if (random.nextBoolean()) {
            val input = ShortArray(random.nextInt(1, 1_200)) { random.nextInt().toShort() }
            old.queue(BaselineRecordingAudioMixer.Source.Microphone, oldPacket(input), 48_000, 1, time)
            new.queueMicrophone(input, time)
        }
        val rate = listOf(8_000, 24_000, 44_100, 48_000, 48_000, 96_000).random(random)
        val channels = random.nextInt(1, 3)
        val data = oldPacket(ShortArray(rate / 100 * channels) { random.nextInt().toShort() })
        old.queue(BaselineRecordingAudioMixer.Source.Game, data, rate, channels, time)
        new.queue(RecordingAudioMixer.Source.Game, data, rate, channels, time)
        val a = old.poll(pts + STEP_NS)!!
        val b = new.poll(pts + STEP_NS)!!
        check(a.ptsNs == b.ptsNs && a.bytes.contentEquals(b.bytes)) { "Difference at block $block" }
    }
}

private fun trial(run: Int, direct: Boolean): Long {
    val old = BaselineRecordingAudioMixer(0)
    val new = RecordingAudioMixer(0)
    var checksum = 0L
    val allocation = counters.currentThreadAllocatedBytes
    val cpu = counters.currentThreadCpuTime
    repeat(BLOCKS) { i ->
        val pts = i * STEP_NS
        val bytes = if (direct) {
            new.queue(RecordingAudioMixer.Source.Game, game, 48_000, 2, pts)
            new.queueMicrophone(voice, pts)
            new.poll(pts + STEP_NS)!!.bytes
        } else {
            old.queue(BaselineRecordingAudioMixer.Source.Game, game.duplicate(), 48_000, 2, pts)
            old.queue(BaselineRecordingAudioMixer.Source.Microphone, oldPacket(voice), 48_000, 1, pts)
            old.poll(pts + STEP_NS)!!.bytes
        }
        checksum += bytes[i % bytes.size]
    }
    val elapsed = counters.currentThreadCpuTime - cpu
    val allocated = counters.currentThreadAllocatedBytes - allocation
    if (run >= 0) println("$run,$direct,${elapsed / BLOCKS},${allocated / BLOCKS},$checksum")
    return checksum
}

fun main() {
    check(counters.isThreadCpuTimeEnabled && counters.isThreadAllocatedMemoryEnabled)
    checkEquivalence()
    println("run,direct,cpu_ns_per_block,allocated_bytes_per_block,checksum")
    for (run in -4..7) {
        val first = run % 2 == 0
        check(trial(run, first) == trial(run, !first))
    }
}
