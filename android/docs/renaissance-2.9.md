# UnlimitNOW engineering checkpoint

The Android development build at `4c309d65664562620c5d42df0e76bcc1c7067651` is
2.9.0-dev (219). This is an unsigned engineering checkpoint for the Galaxy S26 Ultra.
Production package `io.github.re05cc.unlimitnow` and the upstream JVM and JNI
namespace are unchanged. Do not uninstall the existing app.

## Source and rollback

The specified 2.8.0 (218) branch was at `22b65cef39b2623e8fc0dafa9a37f14c6a722e4d`.
The original main checkout was a 2.7 line. Development continues locally on
`development/renaissance`. The exact first-phase work is preserved at
`renaissance/phase1` (`a0e998d4f9f443b9cd55bef0a5488700bbd00392`).
The external first-phase patch and APK remain unchanged. Use a separate worktree
for comparisons. Database downgrade behavior is outside source rollback.

## What changed

- A shared settings owner serializes writes, preserves an earlier valid copy,
  recovers damaged fields independently and rebases rapid UI edits. Recommended
  values and launch-time capability adjustments no longer overwrite unrelated
  choices. File recovery and account login are tested with synthetic data.
- Browser sign-in requires the active OAuth request, closes canceled listeners,
  bounds requests and listens only on loopback. Proxy credentials stay local.
  A restored region is honored only when advertised by the active provider.
  Android app-private storage and disabled backups remain the boundary for
  local login state. No authentication migration is required.
- Qualified direct MediaCodec surfaces on Android 14+ report callback timestamp
  intervals separately from decoder output and WebRTC SDK counters. A callback
  may arrive in a batch. These are surface render timestamps, not a measurement
  of panel scanout. Decoder capabilities include size-specific frame rate
  limits and profile support. Driver declarations do not guarantee sustained
  rates. No unverified Qualcomm extension, buffer removal or forced low-latency
  override was enabled.
- Device adjustments continue to request 8-bit SDR. The HDR and 10-bit selection
  remains saved and the UI explains the actual launch format. Qualification
  needs known HDR content, codec and format negotiation, color and luminance
  checks on the phone before enabling the guarded path.
- Wi-Fi performance locks follow the current network. Android validation can
  defer a pending restart by up to 10 seconds, without masking a persistent
  stall or restarting a healthy stream on every route change. Media progress
  and connection generation guard stale callbacks.
- Automatic server discovery stays provider-controlled. Manual routes never
  silently transfer between providers. The optional selector times TCP connects
  excluding DNS and warmup, cancels dismissed probes and compares alternative
  advertised routes inside a chosen location. A TCP connection to discovery
  infrastructure does not measure game traffic. Regional storage remains
  authoritative for eligible Install-to-Play sessions.
- USB and Bluetooth input use the declared trigger ranges. A fifth pad cannot
  occupy player one. Removed slots drop pending motion and held keys, active
  pads keep short reconciliation intervals and idle scans back off only with
  a registered listener. Extra keys still require real input events. Touch
  edges separate reused pointer slots and rejected positions can be retried.
- [Audio behavior](low-latency-audio.md) includes a 100 ms bounded PCM ring,
  independent drain and one retry for a dead output track. Hardware routing,
  end-to-end delay and sync remain unmeasured.

## NVST compared with WebRTC

NVST and WebRTC use different congestion control, loss recovery, audio workers
and frame submission paths. Native startup targets the configured ceiling while
WebRTC starts near one quarter subject to its floor. Reorder and retransmission
waits can hold a damaged frame. Without a trace, a high startup rate, missing
packets, decode pressure and route latency are competing hypotheses. No single
cause of the reported difference has been established.

The client removed the second NVST input worker and duplicate diagnostic
parsing. The bounded 128-packet command queue rejects excess input without
blocking the UI on the UDP socket. Recent loss, fresh authenticated STUN RTT,
attachment RTT, peak input queue time, assembly time and decode submission are
distinct. Compare under matched conditions before changing network thresholds.

A local x86-64 release-mode experiment compared the previous input translator
at `69ef856` (including the old additional trace parse) with the new path.
Four runs per version alternated in ABBA order twice, pinned to the same CPU.
Each run used eleven batches of 250,000 reports and discarded the first batch.
Across 40 retained batch means per version, median cost was 110 versus 44 ns
per report and the 95th percentile was 130 versus 69 ns. These numbers cover
host packet translation only. They say nothing about a controller's scan rate,
Android scheduling, radio, remote simulation, network travel or display latency.

## User data and service limits

Local preferences cannot force a remote game to honor graphics settings.
The supported GeForce NOW option depends on entitlement, game support and
starting a new session. Test with a supported title and a visible graphics
setting after ending the previous session fully. Keep server-side prompts and
account authentication intact.

## Sources reviewed

- [OpenNOW Android](https://github.com/OpenCloudGaming/OpenNOW/tree/da7f627047173254a58a69850e330a9082563aa3/android)
  for transport, persistence and UI behavior.
- [Moonlight Android](https://github.com/moonlight-stream/moonlight-android/tree/b48494cb96bff23d8886c4775cc4f39a1075495d)
  for decoder and frame-pacing design.
- [Better xCloud](https://github.com/redphx/better-xcloud/tree/ea4d19f2800cee9cfa387a0c9c37b3711cf208c7)
  for compact configurable telemetry.
- [MediaCodec frame callbacks](https://developer.android.com/reference/android/media/MediaCodec.OnFrameRenderedListener)
  for timestamp semantics.

The last two clients provided design references. No code or assets were
imported from them. The Opus update retains native notices.

## Local verification

| Check | Observed |
| --- | --- |
| JVM and build logic | 1,603 and 32 passed. Instrumentation sources compiled. |
| UI and storage | 17 host tests passed, one connected Wi-Fi check skipped. |
| Rust workspace | 199 passed. Two isolated benchmark tests excluded from normal counts. |
| Packaging checks | Nine Python fixtures passed. All five ARM64 libraries and the APK passed 16 KiB checks. |
| Developer advertising | No forbidden markers found in the scanned sources, merged manifest, classes and runtime. Service-required queue behavior remains intact. |
| Dependency advisories | The downloaded OSV archives matched no entries for the resolved 214 Maven and 143 ARM64 Rust versions. A snapshot cannot exclude unknown vulnerabilities or flaws in bundled binaries. |
| Physical and service | No Galaxy, live account, video quality, input-to-photon or battery qualification. |

Unsigned APK SHA-256 is
`5a82ad9ab877e357491db548f6e9630f3fa2045075f16ad8e079f286ad243eea`.
It cannot update an installed app until the owner supplies the matching signing
material. The original certificate, authentication and stored application data
have not been changed. The next milestones address phone presentation, profiles,
telemetry customization and controlled comparison.
