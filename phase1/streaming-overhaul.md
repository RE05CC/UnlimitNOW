# Galaxy S26 Ultra streaming work

## Starting point

The original checkout followed `main` at `b89e243` (2.7.0). The signed 2.8.0 release corresponds to `v2.8.0` at `0b94817`. The checkout advanced by fast-forward to `development/2.8.0` at `22b65cef39b2623e8fc0dafa9a37f14c6a722e4d`, which adds only handoff and verification notes after that tag. It includes the Space UI work.

This development build keeps package `io.github.re05cc.unlimitnow`, version 2.8.0 (218), storage and preferences. The [existing release record](https://github.com/RE05CC/UnlimitNOW/blob/22b65cef39b2623e8fc0dafa9a37f14c6a722e4d/android/docs/2.8-validation.md) has the verified APK and certificate fingerprints. The local ARM64 build is unsigned. Keep the installed application and its data in place. Before distributing an update, assign a higher version code, sign with the original protected identity and compare the certificate with the release record.

## Behavior and measurements

* The display and visible video surface follow the server's returned rate, then the negotiated profile, then the launch target. Short decoded FPS dips leave this choice unchanged. Entering picture-in-picture clears the refresh requests. Android controls the physical mode.
* Direct SDR on an approved `c2.qti.` decoder can request Android low latency at 120 FPS and above when the codec advertises support. This preserves the existing vendor opt-in, texture fallback, 60 FPS AVC guard and HDR path. The `surface-tuning` diagnostic records the request. Actual codec behavior requires a device trace.
* Direct NVST output submits frames less than one interval late immediately and retains the next media deadline. Pauses and timestamp resets re-anchor the clock. Burst scheduling stays within two intervals. WebRTC keeps its own pacing.
* In direct surface diagnostics, `peakQueueDepth` counts queued and in-codec inputs. `peakDecodeMs` spans enqueue to codec callback, including time waiting for an input slot. `peakSubmitGapUs` is the largest gap between submissions to the surface. Each peak covers the period since the previous progress entry. These measurements end before panel scanout.
* The detailed overlay shows decoded FPS against the target and uses general stream FPS if decoded FPS is unavailable. Receiver interval and deviation appear when available with latency enabled. The overlay reuses recent system readings and fetches missing values only for selected metrics. The initial battery sample supports the session delta. Wi-Fi names stay out of history.

## Cloud checks

Run from `android/` with the configured JDK, SDK and Rust toolchains. In this workspace, `. /workspace/android-tools/activate.sh` selects them and enters that directory. Run Gradle commands sequentially. If the Kotlin daemon fails during compilation, retry with `-Pkotlin.compiler.execution.strategy=in-process`.

```bash
./gradlew --no-configuration-cache -PunlimitnowAbi=x86_64 :buildSrc:test :app:testDebugUnitTest
./gradlew --no-configuration-cache -PunlimitnowAbi=x86_64 :app:compileDebugAndroidTestKotlin
cargo test --locked --manifest-path nvst/Cargo.toml --workspace
python3 scripts/test_stream_ui_host.py
./gradlew --no-configuration-cache -PunlimitnowAbi=arm64-v8a :app:assembleRelease
./gradlew --no-configuration-cache -PunlimitnowAbi=arm64-v8a :app:dependencies --configuration releaseRuntimeClasspath > /tmp/unlimit-runtime.txt
apk=app/build/outputs/apk/release/app-release-unsigned.apk
bt="$ANDROID_HOME/build-tools/37.0.0"
python3 scripts/audit_release_ads.py "$apk" /tmp/unlimit-runtime.txt "$bt/aapt2"
"$bt/aapt2" dump badging "$apk"
"$bt/zipalign" -c -P 16 4 "$apk"
```

The optional host runner adds Robolectric 4.18.1 only to its own Gradle invocation. It runs temporary copies of five Android test classes on API 35 with a 900 × 416 dp landscape window. The first run needs access to Maven for the Android image and test dependencies. Reports are in `app/build/reports/tests/streamUiHost/`. A connected Wi-Fi network and precise location permission are required for the positive SSID test.

| Local verification | Observed result |
| --- | --- |
| Android unit and build logic | 1,546 app tests and 32 build tests passed |
| Android UI and storage | 10 host fixtures passed, one connected Wi-Fi check skipped. Android instrumentation sources compiled. No connected device was available. |
| Rust | 193 passed, isolated GCM setup benchmark ignored |
| ARM64 release | Unsigned build passed the advertising audit and ZIP alignment check. All five AArch64 libraries have at least 16 KiB ELF LOAD alignment. |
| Comparison with signed 218 | Compiled manifest bytes and resource dumps matched. Three libraries matched byte-for-byte. The C++ library differed only in its build ID. The NVST binary includes different Cargo paths and differs in size. Native sources are unchanged and exported JNI names match. |

The separate `python3 scripts/check_translations.py` check reports 194 missing overrides in each of 14 locales. A fresh export of the original 2.8.0 tag produced identical output. Android falls back to English for those keys.

## Physical comparison still required

1. On the Galaxy S26 Ultra, record the original signed build's account state, favorites, library, saved settings and a prior performance report. Verify these again after a signed in-place update. Do not uninstall or clear data.
2. Follow the [paired network protocol](https://github.com/RE05CC/UnlimitNOW/blob/22b65cef39b2623e8fc0dafa9a37f14c6a722e4d/android/docs/2.8-streaming.md#physical-comparison-protocol). Keep the game, scene, region, network, codec, resolution, brightness, charging state and starting temperature comparable. Capture at least three runs per build. Start with WebRTC at 120 FPS and a 60 FPS control. Test NVST separately.
3. Compare decoded FPS, stalls, recovery, packet loss, receiver intervals, the queue peaks and Android frame timing. Check the active display mode and actual decoder. Measure input-to-display delay with synchronized physical input and display capture. Use matched longer runs for battery drain and thermal throttling.
4. Check 21:9 letterboxing, touch pass-through, external mouse, controller, picture-in-picture return, rotation, HDR, sharpening and recording transitions. Include the [previously unresolved stretch screenshot check](https://github.com/RE05CC/UnlimitNOW/blob/22b65cef39b2623e8fc0dafa9a37f14c6a722e4d/android/docs/2.8-validation.md). Record the session profile and any fallback before interpreting changes.
