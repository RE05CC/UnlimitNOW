# UnlimitNOW Android 3.1 · Profiles and in-game readings

Development checkpoint `b28f0c9737344fb4c1c756e45616e8dc1433936d` (`renaissance/3.1.0-dev`, code 221). Continues the [3.0 phone design](renaissance-3.0.md) and [2.9 engineering work](renaissance-2.9.md) on the verified 2.8 branch. Application ID remains `io.github.re05cc.unlimitnow`.

## Choose a target for each game

Under Settings → Stream, apply a goal to the global settings or save the current controls as a named profile. In game details, including Space, select a goal or a saved profile to link it to that game. Return to global settings to remove the link. A global copy can be tuned independently. Updating a linked preset changes the next request for each linked game. Deletion asks first and returns its games to global settings.

| Goal | 16∶9 request | Main trade-off |
| --- | --- | --- |
| Balanced | 1080p60, 35 Mbps | Moderate load |
| Competitive | 1080p120, 45 Mbps | Shorter frame period, more decoding work |
| Visual quality | 1440p120, 75 Mbps | More detail, high network and thermal demand |
| Battery | 720p30, 12 Mbps | Fewer pixels and frames, less motion clarity |
| Unstable network | 720p60, 10 Mbps | More headroom, more compression |

The built-ins honor supported aspect ratios. Up to 32 custom snapshots and 2,048 game links share the existing settings persistence path. Snapshots include resolution, aspect, FPS, bitrate ceiling, codec and color. Transport experiments, credentials, routing and permission choices remain independent.

Plan limits, decoder support, available profiles, server negotiation and the geometry of an existing session can constrain actual output. Session changes and recovery requests leave the saved preset intact. These settings cannot enforce graphics options inside the remote game, save its configuration or change service-side persistence rules. The existing Android SDR guard remains in place.

## Use unused screen space

Open Status bar in Settings → Interface or the in-game quick menu. Select readings, opacity, text size (match style or 9–18 sp) and placement. Floating preserves the existing drag position. Automatic, left/top and right/bottom try the appropriate free area around the measured video. The layout respects cutouts, insets, zoom and pan. If the full grid cannot fit, the saved floating position is used. Stretch or letterboxing drawn *inside* an opaque video view may leave no usable bar. Readings pass touches through to the stream. The optional menu button remains interactive.

Received, decoded, target and output-surface rates are separate. Android 14+ direct surface timings depend on MediaCodec callbacks and cannot measure display scanout. Sample collection follows the visible metrics or local history preference. Session GPU depends on the service exposing it. Battery temperature is the battery sensor, not the processor. An unavailable observation does not inherit the requested value.

## Reproduction and evidence

All checks ran in the Android cloud workspace without GitHub Actions. With the pinned environment active, from `android/` run

```sh
cargo test --locked --offline --manifest-path nvst/Cargo.toml --workspace
./gradlew --offline --no-configuration-cache --console=plain -PunlimitnowAbi=x86_64 :buildSrc:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python3 scripts/test_stream_ui_host.py --offline --extended
python3 scripts/test_stream_ui_host.py --offline --previews /tmp/unlimitnow-phone
npm --prefix ../opennow-stable run locales:check
```

- 1,641 app JVM, 32 build logic, 199 Rust and 137 host Android UI tests passed (2,009). Two optional microbenchmarks were ignored. Two host cases depending on Android network and animated image behavior were skipped. Instrumentation sources compiled.
- A separate host rendering pass produced 40 images of 20 scenes, both orientations. The comparison gallery also contains 16 earlier images. Artwork, service data and overlay readings are fixtures. The gesture tests cover placement fallback, live controls and passing touches through.
- 388 shared localization keys checked. Coverage of translated Android strings remains incomplete.
- 9 release check tests passed. The minified unsigned ARM64 APK contained five native libraries and passed 16 KiB ELF and ZIP alignment checks. SHA-256 `0ec4e09e4c0236901e0928b0f86de46cdf9a9377e7fd99a10dbda7796f8c98eb`. The advertising audit found no listed markers. The offline OSV snapshots matched no advisories among 214 Maven and 143 target Rust versions. These checks cannot rule out all vulnerabilities or tracking.

The key from the verified v2.8 APK is required for an in-place install. Keep the existing installation and data. Only use the protected original keystore with `scripts/release_identity.py` as described in the engineering handoff. No replacement key was created. Neither an installed upgrade, a Galaxy S26 Ultra run nor live GeForce NOW performance has been verified for this checkpoint.

## Qualification next

Validate sample freshness, percentiles and long-session coverage. Add a privacy-limited way to compare sessions locally. Recheck design, input, Android compatibility, native packaging and security. Physical runs with matched games, network, negotiated settings and region remain essential before claiming better latency, battery behavior or stability.
