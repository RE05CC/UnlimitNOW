# UnlimitNOW 3.2.0 • Build 222

This Android release build targets ARM64 phones, with the Galaxy S26 Ultra as the primary physical test target. See the [signed build and verification files](https://github.com/RE05CC/UnlimitNOW/tree/artifacts/renaissance-3.2.0), [installation and phone tests](renaissance-phone-qualification.md), [measurement methods](measurements/3.2/README.md) and [engineering handoff](renaissance-handoff.md). Live service performance, power and hardware qualification remain open.

**Switching from 2.8 requires a clean install.** The package ID is unchanged. The owner authorized a permanent new signing identity after the original key was unavailable. Export settings, preserve reports and make sure you can sign in again before uninstalling. See [signing and recovery](renaissance-signing.md).

## Changes since the last public Android build

- Choose one of five streaming goals, keep up to 32 custom profiles and link settings to individual games. Profiles keep login, provider and network routing separate.
- Use Favorites and Recent games in Library and Space. Rotate while searching, manage settings on a compact screen and navigate with touch or a controller. In-stream readings can dock in unused letterbox space or fall back to a floating position.
- Compare local reports across sessions. Review active decoded FPS, bitrate, frame intervals, network samples and recovery. Save measurements through Android's document picker. Reporting remains optional. Opening a single report skips the index query. Returning to history retains the list and its scroll position.
- The Android resource audit found 1,843 strings and seven plural groups in each of 14 translation sets, in addition to English. This closes the handoff's 5,208 missing overrides and includes new copy for controls, account actions, the first-stream guide and timer notices. Formatter and key checks do not assess native-language quality. Server text, proper names, support diagnostics and historical release notes may remain in English. Shared Crowdin files were left intact.
- Automatic system backups stay off. Explicit Android 12+ extraction rules exclude app-private data from cloud and device migration. User-initiated settings export remains available. The app has no self-update integration in this distribution.

## Streaming and reliability

- NVST resets input readiness when channels close, drops queued input from an older connection and restores input on reopen. Android event storage is bounded. A worker failure no longer waits for a second worker to exit before reporting a transport problem. Old gap notifications are retired after recovery.
- The H.264 and HEVC path classifies frames and removes a terminal delimiter in one scan. The decoder queue takes ownership of assembled bytes. Common Opus batches stay inline. The fallback WebRTC decoder pool reuses the smallest suitable allocation and retains at most eight buffers totaling 4 MiB. In-flight buffers are separate.
- The WebRTC input sender reuses a worker and respects per-connection ownership and queue limits. Queued microphone audio is invalidated on mute or reconnect. Permission and routing changes stop stale capture. Optional recording keeps its separate gate. Matched-rate mixing avoids redundant conversion.
- Network listeners retire off the UI thread when a cellular reading expires. Startup moves HTTP initialization and diagnostic work off the main thread. WorkManager initializes on demand. Screen-off wake locks have an upper bound and release when the last stream client leaves. Hidden timer warnings wake less often.
- NVST stays opt-in. Keep 8-bit SDR until a qualified end-to-end HDR path is available. The experimental socket wake-up loop stayed isolated after paired trials showed higher CPU cost. No Samsung-specific codec override was justified by host measurements.

## Measurements

These comparisons use isolated Linux host fixtures or deterministic models against the 3.1 handoff. See the [raw data, benchmark setup, variation and tradeoffs](measurements/3.2/README.md).

| Workload | Handoff | 3.2 |
| --- | ---: | ---: |
| H.264 64 KiB four-slice scan, median | 79,649 ns | 2,152 ns |
| HEVC 64 KiB four-slice scan, median | 80,338 ns | 2,159 ns |
| Input dispatch, 16-packet batches, median CPU per packet | 1,072 ns | 741 ns |
| Same input case, allocated bytes per packet | 217 | 57 |
| Mixer CPU per 10 ms of audio, median | 26.2 µs | 7.3 µs |
| Eight released 2 MiB fallback buffers, capacity reused | 16 MiB | 4 MiB |
| Hidden default timer, scheduled delays in a simulated hour | 3,600 | 60 |
| Microphone empty-read waits in a simulated second | 500 | 200 |

The measurements isolate individual costs. They cannot predict device FPS, player input latency, total memory or battery life. Surface timestamps measure decoder presentation, which is distinct from panel scanout. Compare full sessions on the same phone, server, game scene and network before drawing conclusions.

## Android lint

At `b898bf0` the Kotlin FIR analyzer failed in `OpenNowStreamSurface.kt` even with a larger heap. An isolated run of the `NewApi` check showed heap exhaustion in Kotlin data-flow implication tracking during safe-call resolution. Repeated `session?.sessionId` reads across many independent Compose effects were a trigger. Commit `800b96d` shares a single immutable key per composition. The effects still restart on session changes. No lint baseline or global detector exclusion was introduced.

Separate changes fixed launcher resource placement, activity lookup, current configuration reads, literal percentage formatting and the Indonesian locale alias. A constrained API override is documented at the key dispatch boundary. Full debug lint also caught two non-observable default locale reads in account usage formatting. The fix uses observable Compose configuration and locale values, with a test that switches between US English and German while the panel stays open. The release vital check is enabled. With full release lint requested together with assembly, Gradle may skip the redundant vital report. Debug and release diagnostics are recorded separately in the verification record.

## Related work

The original [2.9 foundations](renaissance-2.9.md), [3.0 phone UI](renaissance-3.0.md), [3.1 profiles](renaissance-3.1.md) and [3.1 handoff](https://github.com/RE05CC/UnlimitNOW/blob/b898bf042b1139b7799755142677c53234daa5f7/android/docs/renaissance-handoff.md) document the earlier milestones. Use the current signing and qualification guides for 3.2.
