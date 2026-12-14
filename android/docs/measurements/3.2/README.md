# NVST host measurements for 3.2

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
