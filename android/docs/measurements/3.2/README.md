# Streaming host measurements for 3.2

The 2026-12-14 runs used Linux x86-64 on a Xeon Platinum 8573C cloud host with a four-core quota, Rust 1.100.1, release optimizations and a paused emulator. These are component measurements. Galaxy frame pacing, touch-to-photon time, power draw and live service performance still require [phone qualification](../../renaissance-phone-qualification.md).

## H.264 and HEVC access units

The handoff walked each non-keyframe twice to trim a final access unit delimiter and identify keyframes. The new code uses a single byte-pattern search for both. AV1 keeps its own frame-length and keyframe path. The equivalence test compares the keyframe result and the resulting bytes for 23,040 cases covering all header values, truncated input, mixed prefix lengths and AV1 hints.

[Raw scan measurements](annex-b.csv) are nanoseconds per frame. Each trial repeats a fixed synthetic non-keyframe with four slices until it has scanned 4 MiB. The table uses medians of eight trials, alternating order after a discarded warm-up. Both paths ran in the same binary on CPU 4. The percentages of time spent scanning an actual stream and the ARM64 speedup are unknown.

| Codec | Frame bytes | Handoff scalar, ns | Single pass, ns | Ratio |
| --- | ---: | ---: | ---: | ---: |
| H.264 | 4,096 | 5,067 | 141 | 35.9× |
| H.264 | 65,536 | 79,649 | 2,152 | 37.0× |
| H.264 | 262,144 | 309,856.5 | 8,430.5 | 36.8× |
| HEVC | 4,096 | 4,974 | 141 | 35.3× |
| HEVC | 65,536 | 80,338 | 2,159 | 37.2× |
| HEVC | 262,144 | 316,935 | 8,415 | 37.7× |

The decoder queue also takes ownership of the assembled video buffer. A regression test checks allocation identity for a 52 KiB frame in a 64 KiB allocation. The old conversion allocated and copied the full payload. For example, at a constant 52 KiB and 120 frames/s, avoiding this one copy would save 6.09 MiB/s of payload copying. This is an arithmetic example. Actual frame sizes vary. Spare capacity above 32 KiB triggers a shrink, which can move the allocation. Compressed audio retains shared storage. Single-packet audio batches and up to two redundancy headers and blocks use inline storage.

## Control worker wait experiment

**Decision** — Keep the existing socket worker in production. The [isolated experiment](../../../experiments/nvst-wake/README.md) wakes a UDP poll via eventfd. It helps sparse commands on this host, but total measured CPU increases in every workload and the busy case has a worse p95 and timer drift. More wake-ups could hurt battery life. Linux socket timeout granularity influences these results. A requested 1 ms timeout often lasted several milliseconds on this host.

[Raw wait measurements](wake.csv) use microseconds, except for event counts. Four pairs per schedule alternate the original socket wait and eventfd order. Each trial generates 1.25 s of traffic followed by a 10 ms drain window. A bounded channel models 128 pending inputs, the receiver handles at most 32 commands before servicing the socket, and the synthetic timer runs every 10 ms. Timeouts use the lesser of the timer deadline and 1 ms. The simulation omits packet processing, encryption, decoding, real radio conditions and the production input permit implementation.

Each table entry is the median across trials, with socket first and eventfd second. CPU is the sum of producer and worker thread CPU in milliseconds per trial. Queue age is measured from the producer's send attempt until the worker dequeues an accepted input. Rejected inputs never enter the age sample.

| Workload | p50 µs | p95 µs | p99 µs | CPU ms | Timer drift p99 µs | Stop µs |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Quiet | 4,289 / 19 | 7,639 / 41 | 7,772.5 / 109.5 | 2.19 / 15.77 | 6,349.5 / 886 | 2,872 / 16 |
| Audio | 2,636 / 28 | 7,134 / 42 | 7,183 / 180.5 | 4.11 / 20.00 | 5,186.5 / 1,034 | 3,024.5 / 30.5 |
| Busy | 11 / 16.5 | 15 / 25 | 88 / 86.5 | 127.44 / 177.86 | 111 / 190 | 2,827.5 / 29.5 |
| Burst | 17 / 18 | 2,534.5 / 1,092.5 | 2,577 / 1,120 | 14.00 / 29.82 | 1,235.5 / 454 | 2,921 / 28 |
| Saturation | 19,882 / 1,672 | 30,893.5 / 3,266.5 | 31,903.5 / 9,643 | 2.61 / 16.86 | 7,447.5 / 1,857.5 | 2,378.5 / 25 |

All 96,101 accepted commands arrived in order and all 44,496 loopback datagrams arrived. Of 203,800 attempts, 107,699 were rejected at the deliberately saturated queue. The median rejected count per saturation trial was 14,192 versus 12,751. No other schedule rejected commands. Quiet timeouts rose from 158 to 1,132 per trial. Busy UDP p99 rose from 87 to 96 µs. The CSV includes each trial so that long outliers and scheduling variation remain visible.

## Reproduction

Run from `android/` with the lockfiles cached. Choose available CPU IDs on other hosts. Allow the machine to idle and pause emulators first.

```sh
taskset -c 4 cargo test --manifest-path nvst/Cargo.toml --locked --offline --release \
  -p opennow-streamer-transport compare_access_unit_scans -- --ignored --nocapture --test-threads=1
taskset -c 2,4 cargo test --manifest-path experiments/nvst-wake/Cargo.toml --locked --offline \
  --release -- --ignored --nocapture --test-threads=1
```

## Optional recording with microphone

[Raw results](mixer.csv) compare the 3.1 handoff with the 48 kHz path in `25fd1c5`. One block represents 10 ms of simultaneous stereo game audio and mono microphone samples. The original path duplicates the incoming buffer and converts the microphone array through a new byte buffer. Both paths include timeline placement, saturating mixing, and output allocation. Neither path encodes AAC or touches a physical device.

| Median across eight runs | Handoff | 3.2 |
| --- | ---: | ---: |
| Current thread CPU time per block | 26,212.5 ns | 7,281.5 ns |
| JVM thread allocations per block | 3,336 B | 2,016 B |

The [comparison program](RecordingMixerComparison.kt) checks timestamps and output bytes against the handoff for 2,000 blocks with seeded inputs, gaps, jitter, ring wraps, clipping and sample rates from 8 to 96 kHz. It then discards four warm-up pairs and measures eight pairs of 4,000 blocks each, alternating execution order. All checksums matched. It uses OpenJDK 21 thread counters on Linux, CPU 4, a paused emulator, Kotlin 2.3.20 in language mode 1.9 and JVM target 17. JVM object sizes, optimizations and timings can differ from ART. The NVST and separate local recording mic both benefit from the mono input path. WebRTC's own mic still uses its existing byte buffer.

To rerun from `android/` on Linux with the handoff object, Kotlin compiler and JDK installed, use a permitted CPU number in place of 4 as needed.

```sh
tmp=$(mktemp -d)
src=app/src/main/java/com/opencloudgaming/opennow/RecordingAudioMixer.kt
git show "b898bf042b1139b7799755142677c53234daa5f7:android/$src" |
  sed 's/RecordingAudioMixer/BaselineRecordingAudioMixer/g' > "$tmp/BaselineRecordingAudioMixer.kt"
kotlinc -jvm-target 17 -language-version 1.9 -include-runtime \
  "$tmp/BaselineRecordingAudioMixer.kt" "$src" docs/measurements/3.2/RecordingMixerComparison.kt -d "$tmp/mixer.jar"
taskset -c 4 java -Xms384m -Xmx384m -XX:+UseSerialGC -XX:ActiveProcessorCount=1 -jar "$tmp/mixer.jar"
```

## Capture scheduling model

`MicrophoneFrameReaderTest.emptyReadCadenceBacksOffWithoutSlowingABacklog` simulates complete 480-sample frames becoming available every 10 ms. Over one simulated second there are 100 intervals between 101 frames. Empty reads trigger 200 timed waits, compared with 500 under the handoff's fixed 2 ms sleep. The reader checks permission five times including both endpoints. A mute, disconnect or stop wakes the monitor immediately. Real driver packet sizes and scheduler delays vary. The model gives no battery or latency estimate for the phone.

## Fallback decoder buffer capacity

On 15 December 2026 the [comparison](FramePoolComparison.kt) ran against the original handoff implementation and the bounded pool from `20b5b09`. For each size it held eight owned WebRTC frames, overwrote the source to check ownership, released all eight and requested eight simultaneous one-byte frames. Object identity and capacity show which old buffers the decoder cache offered for reuse. Both versions returned the correct bytes and lengths.

| Encoded size per frame | Handoff capacity reused | 3.2 capacity reused |
| --- | ---: | ---: |
| 64 KiB | 512 KiB | 512 KiB |
| 256 KiB | 2 MiB | 2 MiB |
| 512 KiB | 4 MiB | 4 MiB |
| 1 MiB | 8 MiB | 4 MiB |
| 2 MiB | 16 MiB | 4 MiB |
| 4 MiB plus 1 byte | 32 MiB plus 8 bytes | 0 |

These synthetic bursts exercise the owned-copy fallback. Synchronous decoders borrow their inputs and skip this cache. The new pool retains at most eight buffers totaling 4 MiB, measured by capacity even after the decoder changes the limit. Very large repeated frames may require more allocations. In-flight pictures and the hardware decoder have separate memory costs. This test does not measure process memory, garbage collection, FPS or battery use.

[Raw byte counts](frame-pools.csv) were reproduced on Linux with JDK 21, Kotlin 2.3.20 and WebRTC 144.7559.14. From `android/`, with the handoff Git object, Kotlin compiler on PATH and release dependencies cached, run

```sh
bash docs/measurements/3.2/compare-frame-pools.sh | diff -u docs/measurements/3.2/frame-pools.csv -
```

## WebRTC input scheduling

[Raw measurements](input-queue.csv) were recorded on 15 December 2026. The [Kotlin harness](InputQueueComparison.kt) compares the coroutine launch and slot accounting from `b898bf0` with the production `WebRtcInputSendQueue`. Each pair uses a single FIFO executor, sends 32,768 synthetic sequence numbers and checks delivery order and a zero backlog after each batch. Five warm-up pairs precede twelve measured pairs per batch size. The order alternates. Each number below is the median across measured runs. The same completion barrier is included on both paths.

| Packets per batch | CPU per packet before | CPU per packet in 3.2 | Allocated before | Allocated in 3.2 |
| ---: | ---: | ---: | ---: | ---: |
| 16 | 1,072 ns | 741 ns | 217 B | 57 B |
| 128 | 241 ns | 96 ns | 210 B | 50 B |

JDK 21's thread management bean sums CPU and allocated bytes on the producer and sender. The Linux x86-64 host was shared with a software emulator. Scheduling was noisy and some pairs reversed. The test isolates dispatch overhead. No transport, Android input event, packet allocation, radio, server or JNI call was measured. These figures cannot establish controller latency or phone battery savings.

Run `bash docs/measurements/3.2/compare-input-queue.sh` from `android/` with Kotlin 2.3.20 and the Gradle cache for coroutines 1.11.0. The separate JVM queue tests include overflow, contention, failed dispatch and worker exceptions. The installed instrumentation test exercises real client dispatch with an injected DataChannel.

## Session timer scheduling

The deterministic `SessionTimerScheduleTest` runs a one-hour countdown and six- and eight-hour sessions with a stable clock. The default counter previously scheduled 3,600 delays per hour with the menu closed and no playtime overlay. In this model it now schedules 60 per hour, delivering the 30, 10, 5, 3 and 1 minute notices at the same elapsed times. It realigns a visible timer to the next elapsed second. The Android power panel also checks battery optimization on resume instead of querying the service every second. Timer schedules are separate from measured CPU wakeups and power draw.
