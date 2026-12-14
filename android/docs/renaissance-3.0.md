# UnlimitNOW phone design checkpoint

The Android development build at `02082065dba2879a7c5bb32ac3171f8e92542dce`
is 3.0.0-dev (220). The original package `io.github.re05cc.unlimitnow`,
stored data, authentication and production certificate requirement are unchanged.
[Engineering baseline](renaissance-2.9.md) records the source and rollback history.

## What changed

- The phone shell uses graphite, aqua and a compact wordmark. Portrait keeps
  primary navigation within thumb reach. Short wide displays use a side rail.
  Home makes room for personal shelves alongside the lead game. The regular
  library and Space share All, Favorites and Recent collections. Recent uses
  available game and launcher dates. Existing shelf visibility stays intact.
- Search can clear or submit from the keyboard and survives rotation. Back
  dismisses search. Space keeps its artwork, focus treatment and navigation.
  The details sheet exposes Favorites in both orientations and separates the
  description, metadata and launcher choices. Larger text gets more room.
- The settings index adapts to width and text scale. The active account comes
  first. Sign-out requires confirmation, which expires on an account change.
  Bounded text editors avoid repeated layout with a soft keyboard.
- The queue and connection views show actual launch stages. The elapsed-time
  percentage is gone. The initial stream overlay distinguishes route setup,
  the first frame, disconnect, retry and safe video recovery. Catalog lookup
  failures and timeouts offer a catalog refresh without replaying a launch.
- The Quick Menu respects safe insets and leaves more of a wide game visible.
  Motion respects the reduced-motion option. The alternative expanded menu
  remains available.

## Reproduce the checks

Run in the configured Android shell from `android/`. All compilation, capture
and testing took place in the workspace. No hosted job, release or cloud game
session was started.

```sh
cargo test --locked --offline --manifest-path nvst/Cargo.toml --workspace
./gradlew --offline --no-configuration-cache -PunlimitnowAbi=x86_64 \
    :buildSrc:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python3 scripts/test_stream_ui_host.py --offline --extended
python3 scripts/test_stream_ui_host.py --offline --previews /tmp/phone-previews
npm --prefix ../opennow-stable run locales:check
```

| Check | Result |
| --- | --- |
| Kotlin and build logic | 1,613 app tests and 32 build tests passed. Instrumentation compiled. |
| Rust | 199 passed. Two benchmarks excluded from regression counts. |
| Host verification | 128 passed across 27 suites. Connected Wi-Fi identity and legacy GIF decoding skipped. |
| Preview checks | 34 passed in 17 scenes. The gallery adds 16 earlier captures for comparison. |
| Locales | All 388 references checked by the repository script passed. Crowdin coverage is separate. |
| ARM64 artifact | Nine Python checks passed. All five ARM64 libraries and the APK passed 16 KiB verification. No forbidden ad markers or advisory matches in the two offline OSV snapshots. |

The gallery uses Android 15 host rendering at 416 by 900 dp and 900 by 416 dp,
with synthetic data and bundled artwork. Six comparison pairs per orientation
start at `ccc96a9` and the Quick Menu and decoder start at `33e7fb6`. Captures
were made immediately before the version metadata bump. The HTML controls and
PNG dimensions were checked offline. These fixtures do not test Samsung One UI,
surface composition, a real camera cutout, controller hardware or live streaming.

An earlier isolated Android 17 x86-64 emulator run passed native startup, codec
metadata and audio drain tests using ART. The software emulator did not provide
a stable full boot. None of those results establishes a signed upgrade, live
decoder performance, Wi-Fi handoff, HDR, battery consumption or touch latency.

Unsigned APK SHA-256 is `9b7bff1c5f410f1d1b00ecba579d87a56b83a7078158f4739bde5adf11caf4cd`. Only use the matching original key for
an upgrade. Do not uninstall the production app. Next steps are per-game
profiles, an individually configurable overlay with safe black-bar placement
and repeatable comparison against the previous client and other applications.
