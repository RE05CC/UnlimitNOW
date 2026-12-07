# UnlimitNOW 2.7.0 release verification

## Artifact and update identity

- Access to the private GitHub repository is required. [Download UnlimitNOW 2.7.0 ARM64](https://github.com/RE05CC/UnlimitNOW/raw/5a9875014b505c3b47ab7573532a63e114e3c66f/UnlimitNOW-2.7.0-arm64.apk)
- Application source `e807ea52e636740383066863cd6bac3c844297eb`, tagged `v2.7.0`. Artifact commit `5a9875014b505c3b47ab7573532a63e114e3c66f`. [Exact application source](https://github.com/RE05CC/UnlimitNOW/tree/e807ea52e636740383066863cd6bac3c844297eb)
- APK SHA-256 `904bfb5d4fb1a57e4d0357b6be6ed5d8781327053a7f84049d1a68fefdacccb9`. Cloud-built bytes matched the copy fetched from Git and the copy downloaded from GitHub's raw content API.
- Package `io.github.re05cc.unlimitnow`, version code 217, minimum SDK 24, target SDK 37. The package ID and signer allow Android to treat it as an update from 2.6.0 code 216.
- Signing certificate SHA-256 `ea80a6ae25d4cb50179b1b71a247239272c7d6b4710829c341dd4fa45d368bc5`, matching the established 2.6.0 identity. RSA-3072, CN UnlimitNOW Android Release, O UnlimitNOW. APK signature schemes v2 and v3 verified. The certificate expires on 2056-11-28. [Public signing certificate](unlimitnow-signing-cert.pem)
- The original signing key and a recovery copy are protected outside Git in the Cloud workspace. A public-certificate export verified the recovery copy. Independent off-Cloud custody is pending.

## Cloud build and checks

| Check | Result |
| --- | --- |
| Gradle Android build | Offline ARM64 release, x86_64 debug, x86_64 release and Android instrument APKs built. The signed releases have byte-identical DEX. |
| Kotlin/JVM | 1,521 tests passed. Zero errors, failures or skips. Includes account/catalog contracts, session reporting, counter resets and controller ownership. |
| Rust workspace | 193 tests passed. One opt-in host benchmark was ignored. |
| Gradle build logic | All 32 tests passed with tasks rerun and build cache disabled. |
| Release ABI | Five packaged native libraries are AArch64 with at least 16 KiB ELF load alignment. All APK native entries also passed 16 KiB ZIP alignment. |
| Android resources | No format-argument errors. The localization coverage checker reports 2,492 missing entries across 14 languages. Of those, 840 are new English fallbacks and 1,652 were already present. |
| Licensing | Upstream MIT notice is in the APK. The notices bundle lists the resolved Android and Rust dependencies, their license declarations and collected notices. The bundled Google SDKs retain their own terms. [Third-party notices](Third-Party-Notices.zip) |

## Advertising audit

The release removed AdMob, Google UMP, bundled test and production ad IDs, ad initialization and retry loops, banners and catalog placements, consent UI, and the appearance reward checks. Settings changes and backup restore use the ordinary appearance paths. The packaged audit passed on Android source, the resolved release runtime, merged manifest and compiled DEX. Default UnlimitNOW builds also omit upstream promotion polling. This is source and binary evidence. No authenticated traffic capture was performed.

NVIDIA queue sponsor media and event reporting are part of the CloudMatch session. The release retains the existing sponsor player, queue progression, authentication and provider entitlement checks. The S26 test should exercise a free-tier queue when NVIDIA supplies a sponsor video. [Advertising audit scope and verification guide](https://github.com/RE05CC/UnlimitNOW/blob/e807ea52e636740383066863cd6bac3c844297eb/android/docs/2.7-validation.md)

## Android emulator results

The instrumentation results below come from an x86_64 software emulator running Android 16 (API 36) with 4 KiB pages. The initial instrumentation build used the APK source. The history and focus retest used subsequent test-only fixture changes. A signed x86_64 release was built with identical DEX for the in-place upgrade check. [Test-by-test results](ANDROID-TESTS.tsv)

- 24 distinct tests passed. Coverage includes bitrate setting persistence, NVST JNI start/stop, audio drain across restart, codec enumeration, session profile resolution, stats SQLite finalization and retention, history comparison, catalog authentication error and refresh fixtures, controller/touch overlay selection, touch mouse activity, foreground service lifecycle and EGL ownership.
- The Space controller navigation fixture failed in the initial focus wait and timed out at the Compose-Espresso idling boundary on retest. The latest isolated attempt was aborted by an Android framework restart before a test result. The aspect-stretch test failed to see the first expected video pixels in the screenshot while waiting for five seconds. The surface and decoder implementation files used by that fixture are unchanged from 2.6.0.
- The RTL keyboard editor and connected Wi-Fi name tests started but did not complete in the recorded groups. Subsequent test launch attempts encountered unavailable Android framework services after the restart. These cases remain open. The instrumentation log has no real GFN account or game session.

## Signed upgrade check

An independent Android 11 x86_64 emulator installed the signed 2.6.0 package at version code 216 and registered signed 2.7.0 at version code 217 with `adb install -r`. Both packages have the release signer listed above. The Android UID remained 10130. SHA-256 matched byte-for-byte across the offline account record, settings file containing a stream preset, accent and favorite, and the two cached game lists. These were synthetic files. The Galaxy S26 Ultra still needs the upgrade check with the actual saved account and preferences.

The initial installer command timed out while ART was optimizing 2.6.0. Package Manager showed the version was installed, so the fixture proceeded from that state. The emulator used ART's `verify` compilation filter during the second installation to reduce the software emulation workload. The result measures package and data preservation.

The signed app reached its main screen on the retry. Android reported the activity resumed, and UI Automator captured 66 app nodes including the cached fixture game. The initial launch was obstructed by a System UI ANR dialog. After dismissal, the ADB launch wait still timed out before the display was captured. Startup timing from this emulator is unavailable.

## Measurements and remaining physical verification

- The signed APK is 32,446,033 bytes, 2,077,863 bytes (6.02%) smaller than the signed 2.6.0 ARM64 APK.
- The recording collector's HotSpot benchmark reused one populated WebRTC sample for 10,800 observation windows in each of 11 trials. The median was 2.05 µs of thread CPU per sample with recording enabled and about 0.001 µs in the optimized disabled loop. The enabled path allocated an extra 2.38 KB per sample. Three synthetic hours retained 135 graph bins and a 187,933-byte serialized record. These host measurements cover collector work and snapshot copying. Android SQLite IO, decoder, network and display timing remain device measurements. [Research, metrics and benchmark procedure](https://github.com/RE05CC/UnlimitNOW/blob/bf4a637/android/docs/2.7-performance.md)
- Sign-in and live game access require an ordinary NVIDIA account and valid GFN entitlement. The distributed build requires no developer-provided advertising key or private OpenNOW service credential. NVIDIA controls access and session allocation. Optional ancillary services are listed in the architecture report. [Architecture and dependencies](https://github.com/RE05CC/UnlimitNOW/blob/e807ea52e636740383066863cd6bac3c844297eb/android/docs/2.7-architecture.md)
- On the Galaxy S26 Ultra, install directly over 2.6.0 without uninstalling or clearing data. Check the saved account, favorites, library and appearance. Run a WebRTC session and an eligible NVST session, exercise controller B/Back and long Start across the stream menu, then compare the two in **Settings → Performance history**. Test the numbered extra buttons Android exposes, and record the model and connection type if a grey overlay recurs. Verify hardware codec use, refresh cadence, battery and thermal reporting through the benchmark procedure. [Full Galaxy S26 Ultra checklist](https://github.com/RE05CC/UnlimitNOW/blob/e807ea52e636740383066863cd6bac3c844297eb/android/docs/2.7-validation.md#galaxy-s26-ultra-acceptance)
