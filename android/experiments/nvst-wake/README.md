# NVST command wake-up experiment

**Isolated experiment.** This crate sits outside the Android Cargo workspace. The app does not compile or load it. The [3.2 loopback measurements](../../docs/measurements/3.2/README.md) show higher CPU cost in every tested workload. Keep this prototype out of the app. No battery or physical input measurements were made.

The control worker in `../../nvst/crates/opennow-streamer-transport/src/nvst.rs` checks commands and receives UDP with a short socket timeout. An input command can arrive immediately after the check. The prototype combines a Linux/Android eventfd and UDP readiness with poll. Multiple notifications coalesce. A command-only wake returns `Interrupted` for an immediate recheck. Simultaneous UDP readiness still receives a datagram. Other platforms and descriptor setup failure use the original socket path. Always configure a finite receive timeout first.

After activating the environment, run from `android/`

```sh
cargo test --locked --offline --manifest-path experiments/nvst-wake/Cargo.toml
cargo check --locked --offline --manifest-path experiments/nvst-wake/Cargo.toml --tests --target aarch64-linux-android
```

The ignored release benchmark alternates identical command arrival schedules between the two wait paths. Before reconsidering integration, measure the actual workers on a device. Cover quiet, audio-only, busy video, burst input, full queues and shutdown. Measure wall-clock queue age, p50/p95/p99, CPU, timer wake-ups, datagram starvation, deadline drift and dropped events. Keep the existing MPSC order, backpressure, authentication, recovery deadlines and cross-platform fallback. Test simultaneous send, notification drain and disconnect races. Preserve the 32-command fairness budget. Reject the approach if total CPU, recovery, correctness or stability worsens. Loopback timing alone cannot establish physical end-to-end response.
