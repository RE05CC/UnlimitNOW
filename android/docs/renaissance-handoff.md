# UnlimitNOW Android · Renaissance handoff

**Resume on `development/renaissance`.** The fixed source handoff is `renaissance/handoff-2026-12-14` at `cd4eb3d5079d56c5295ad7ac829d3e5acd40995b`. The subsequent documentation adds the lint outcome and recovery checks. The [copy-ready prompt](next-codex.md) is for the next Codex session. Continue native Android work for the **Samsung Galaxy S26 Ultra**. The app is **3.1.0-dev (221)** with 3.2 engineering and qualification in progress. There is no qualified 3.2 release.

## Recover the right checkout

The old `main` at `b89e243` contains 2.7. The original 2.8 release is `v2.8.0` at `0b94817`. Its delivery notes brought `development/2.8.0` to `22b65cef39b2623e8fc0dafa9a37f14c6a722e4d`, the verified base. All the work here descends from that commit. The saved cloud draft at revision 3 pins this base. Verify the **working branch** before compiling.

Read [AGENTS.md](../../AGENTS.md). Inspect existing branches, dirty files, stashes and local patches before switching. Preserve any new work. Run this from the repository root with the existing authenticated Git remote. No hosted build, release or CI is needed.

```sh
git status --short --branch
git branch -vv
git fetch --no-tags origin \
  refs/heads/development/renaissance:refs/remotes/origin/development/renaissance \
  refs/tags/renaissance/handoff-2026-12-14:refs/tags/renaissance/handoff-2026-12-14
```

In a clean checkout with **no** local Renaissance branch, create it from the fetched branch. This also works when the cloud checkout follows only main.

```sh
git switch --no-track -c development/renaissance refs/remotes/origin/development/renaissance
```

If the local branch already exists and the worktree is clean, use `git switch development/renaissance` and `git merge --ff-only refs/remotes/origin/development/renaissance`. Preserve divergent local work on its own branch. Never reset or force push. Then verify both ancestry checks exit successfully.

```sh
git rev-parse HEAD
git merge-base --is-ancestor renaissance/handoff-2026-12-14 HEAD
git merge-base --is-ancestor a26c47fe8894fda20a1b0058c1c53afa0f8db083 HEAD
```

| Checkpoint | Commit | Scope |
| --- | --- | --- |
| `renaissance/phase1` | `a0e998d4f9f443b9cd55bef0a5488700bbd00392` | [Original phase-one work](streaming-overhaul.md) preserved, 1,781 passing checks. Do not reapply the patch. |
| `renaissance/2.9.0-dev` | `4c309d65664562620c5d42df0e76bcc1c7067651` | [Engineering foundations, code 219](renaissance-2.9.md) |
| `renaissance/3.0.0-dev` | `02082065dba2879a7c5bb32ac3171f8e92542dce` | [Phone design, code 220](renaissance-3.0.md) |
| `renaissance/3.1.0-dev` | `b28f0c9737344fb4c1c756e45616e8dc1433936d` | [Profiles and overlay, code 221](renaissance-3.1.md) |
| Last application change and verified APK | `a26c47fe8894fda20a1b0058c1c53afa0f8db083` | Post-3.1 qualification work, still code 221 |
| Cloud setup and experiment | `ef42c6045dd1a64f05244c7a4f75dc1567a7d211` | Preserved installer and separate NVST draft. No application change. |

The recovery steps above were exercised in a new GitHub checkout starting at `22b65cef` with only main configured for routine fetches. The original patch was also reconstructed in a temporary index and matched the phase-one Git tree exactly. A complete standalone source bundle passed a fresh clone and `git fsck --full`.

Roll back **source** for comparisons in a separate checkout. A Git tag does not make an Android data downgrade safe.

## Work to retain

- **2.9.** Serialized settings updates and recovery, safe login callbacks, provider-aware routes, validated network handoffs, input queue and controller fixes, audio recovery, decoder capability checks, surface pacing and security audits. Preserve the Android 8-bit SDR guard. See the [engineering notes](renaissance-2.9.md) for upstream comparisons, NVST hypotheses and the limited scope of the translation microbenchmark.
- **3.0.** Compact phone navigation, Home, Space, Discover, Library, search, detail sheets, account, settings, connection and error states, controller focus and an inset-aware Quick Menu. Keep the phone layout responsive in both orientations and respect reduced motion.
- **3.1.** Five stream goals, up to 32 custom profiles and 2,048 game links. Keep credentials, transport and routing separate. In-game readings have individual controls, size, opacity, draggable placement and docking in app-accessible unused bars. Where the grid cannot fit, it falls back to the saved floating position. Remote graphics persistence still depends on service entitlement and game behavior.
- **After 3.1.** Fixed thermal sample freshness and target cadence. Added bounded whole-session surface interval percentiles, coverage-weighted video bitrate, NVST process CPU sampling, local allowlisted JSON export, compact history comparisons and a matched-trial kit. Surface timestamps do not establish panel scanout or input-to-photon latency. The latest microphone worker parks when idle, revokes old capture generations across mute and reconnect, and releases canceled JNI handles. Optional local recording uses its own gate.

Kotlin lives in [the existing JVM namespace](../app/src/main/java/com/opencloudgaming/opennow/). Start with `Streaming.kt`, `NvstTransport.kt`, `MicrophoneCaptureGate.kt`, `MicrophonePcmCapture.kt`, `AndroidStreamRecorder.kt`, `SessionReport.kt` and `SessionSurfaceTiming.kt`. Native attachment handles and microphone processing live in [nvst/src](../nvst/src/). The [transport loop](../nvst/crates/opennow-streamer-transport/src/nvst.rs) owns command scheduling, packets and deadlines. Preserve JNI names, service authentication, licensing and package identity.

## Reuse the cloud environment

Source the environment in each shell. It enters `/workspace/UnlimitNOW/android` and initializes the dedicated Gradle settings. Do not build inside an unrelated checkout by accident.

```sh
. /workspace/android-tools/activate.sh
git status -sb
git rev-parse HEAD
```

For a new dedicated Linux cloud workspace with this repository at `/workspace/UnlimitNOW`, review and run [android/scripts/cloud/install.sh](../scripts/cloud/install.sh) from the repository root with Bash if the toolchain is missing. It is the saved revision 3 installation script with a header. It expects the cloud base utilities, trusted CA files, Git, curl, tar, unzip, Python and access to the public toolchain repositories. Have Python 3.11+ with `packaging`, Node and npm for the checks below. The installer syntax and live activation block were checked. A second empty-machine provisioning run was not performed. If the draft still needs publishing for future tasks, the owner can review and publish it in Cloud Environment settings. Keep the install and activation configuration and select the Renaissance branch for development.

| Component | Verified environment |
| --- | --- |
| Gradle / Java | Wrapper 9.8.2, Temurin 21.0.13.1 for Gradle, 17.0.21.1 for the app toolchain |
| Android | AGP 9.4.0, min 24, compile and target 37, build tools 37.0.0, NDK 28.2.13676358, CMake 3.22.1 |
| Kotlin / Compose | Kotlin plugins 2.3.20, existing Kotlin language mode 1.9, Compose BOM 2026.08.00 |
| Native | Rust 1.100.1 with aarch64-linux-android, armv7-linux-androideabi, x86_64-linux-android and i686-linux-android |
| Checks | Python 3.12.14, packaging 26.3, Node 24.22.3, npm 11.19.1 |

Run locally, sequentially, from `android/`. A cold cache needs an initial dependency fetch with the same lockfiles. Omit `--offline` for that first run if necessary. Keep the host and ARM64 Gradle runs separate.

```sh
python3 -B -m unittest discover -s scripts
cargo test --locked --offline --manifest-path nvst/Cargo.toml --workspace
./gradlew --offline --no-configuration-cache --console=plain -PunlimitnowAbi=x86_64 \
  :buildSrc:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin
python3 scripts/test_stream_ui_host.py --offline --extended
npm --prefix ../opennow-stable run locales:check
python3 scripts/test_stream_ui_host.py --offline --previews /tmp/phone-previews
./gradlew --offline --no-configuration-cache --console=plain -PunlimitnowAbi=arm64-v8a :app:assembleRelease
python3 -B scripts/release_identity.py --unsigned
```

The first Android lint attempt exhausted the default 6 GiB Gradle heap. This is the separate local command for a machine with enough memory. It does not change the project defaults.

```sh
./gradlew --offline --no-configuration-cache --console=plain -PunlimitnowAbi=x86_64 \
  --no-daemon --max-workers=1 '-Dorg.gradle.jvmargs=-Xmx14g -Dfile.encoding=UTF-8' :app:lintDebug
```

## Verification at a26c47f

| Automated suite | Passed | Coverage limits |
| --- | ---: | --- |
| App JVM | 1,658 | Local fixtures |
| Gradle build logic | 32 | Build tooling |
| Rust | 202 | 52 JNI, 11 protocol, 139 transport. Two optional benchmarks ignored. |
| Host Android | 139 | 29 suites. Two skipped cases require connected Wi-Fi state or animated GIF behavior. |
| Python | 28 | Package checks, session comparison and device sample parsing |
| **Total** | **2,059** | Instrumentation sources also compiled. No installed instrumentation suite. |

- ARM64 release assembly succeeded. Five packaged native libraries passed ELF and ZIP 16 KiB alignment checks. A separate NVST cross-build checked 16 KiB load alignment and seven JNI exports on all four ABIs.
- No listed developer-ad markers were found in the scanned source, release runtime, merged manifest or DEX. Offline OSV snapshots matched no advisories across 214 Maven and 143 target Rust versions. Refresh these checks before release. They do not establish complete security.
- Shared locale validation passed for 388 keys. **Android translation coverage fails** under `python3 scripts/check_translations.py`. There are 372 missing overrides in each of 14 languages, 5,208 total compared with 2,716 at 2.8. Review the [missing Android keys](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/evidence/missing-android-strings.txt) and follow the repository's Crowdin rules. Do not fill translations with guesses. Rust also reports a `fetch_update` deprecation in the transport.
- The earlier Android 17 software emulator passed three context-free ART tests. No KVM was available and full boot was unstable. Those checks predate the latest JNI work. They are excluded from the total.
- **No signed upgrade, Galaxy hardware run or live streaming comparison was completed.** Performance, HDR, extended use, actual controller latency, temperature, energy and server behavior still need physical qualification.

## Android lint follow-up

**Incomplete.** The larger-heap command above ran for 16 min 45 s and failed in `:app:lintAnalyzeDebug`. The Kotlin analyzer raised `KotlinIllegalArgumentExceptionWithAttachments` while resolving `LLFirPartialBodyResolveTarget` to `BODY_RESOLVE` in `OpenNowStreamSurface.kt`. The trace includes `FirKotlinUastResolveProviderService.resolveSyntheticJavaPropertyAccessorCall`. There is no final lint report. This is an analysis failure. Its location alone does not identify an app defect. Gradle release assembly and the regression suites are separate checks.

The installed AGP 9.4.0 uses K2 for lint. Its `android.lint.useK2Uast` option was removed in 9.3. Keep the existing app Kotlin language mode. For a local reproduction, set `LINT_PRINT_STACKTRACE=true` for the command above and inspect the innermost cause privately. Do not upload logs or build scans. Before changing production code, isolate the triggering expression in a disposable checkout. Avoid hiding the crash with a blanket suppression.

The unfinished `lint-definite.xml` recorded **1 fatal, 52 error, 157 warning and 13 informational entries**. The list below identifies the 53 most severe entries at `a26c47f`. Counts include repeat findings on the same line. No complete 2.8 lint comparison exists. Git blame places 52 entries on unchanged lines from the base or earlier. The catalog rail line was edited in `ccbff71`, but 2.8 already used the same layout container there.

| Rule | Count | Files and lines to inspect |
| --- | ---: | --- |
| `ReferenceType` | 1 | `res/values/unlimitnow_brand.xml` 3, launcher mipmap alias to drawable. Retain the existing adaptive and fallback icons. |
| `RestrictedApi` | 9 | `MainActivity.kt` 265, 271, 298, 864, 880. Review AndroidX key dispatch and preserve volume, controller and fallback routing. |
| `ContextCastToActivity` | 2 | `OpenNowScreens.kt` 2256 and `OpenNowStreamControls.kt` 830. Check `LocalActivity` and null behavior. |
| `LocalContextGetResourceValueCall` | 40 | `GameDetailInteractions.kt` 26, `OpenNowCatalogScreens.kt` 5334 and 5374, `OpenNowDeveloperOptions.kt` 26 entries on lines 110–301, `OpenNowLoginScreens.kt` 125, 132 and 287, `OpenNowSettingsPanels.kt` 531, 538, 858, 870, 879 and 1621, `OpenNowSettingsScreens.kt` 721 and 1033. Retest configuration and locale changes. |
| `UnusedBoxWithConstraintsScope` | 1 | `OpenNowCatalogScreens.kt` 2448. Compare a regular `Box` for the rail, including width, bleed, padding and scrolling in both orientations. |

The separate provisional file had 43 conditional entries, including eight `MissingPermission` and one `NotificationPermission`. Check the merged manifest, runtime grants and API guards before interpreting those. Do not add permissions from an incomplete report. No lint rule, build setting or application behavior was changed for this handoff.

## Artifacts and signing

The [artifact branch at 932cf62](https://github.com/RE05CC/UnlimitNOW/tree/932cf6232812a5b2c4efd999b52c1f9aa6d6c592) is separate from source. Download it or fetch `artifacts/renaissance-a26c47f` in a separate checkout. Run `sha256sum -c SHA256SUMS` there. The archive includes the original patch (SHA-256 `829d8faad602f19ccca786648b3d1ead407828f554cad2cae49fcef0cbee71ba`) and fixture, all milestone APKs, [automated evidence](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/evidence/verification.json), the offline Galaxy qualification kit and a gallery. Open `previews/index.html` locally. It compares 16 earlier and 42 later Compose host snapshots at 416 × 900 and 900 × 416 dp. The later UI revision was `5c9b7d1`. The account and stream data in the previews are fixtures. The remote archive was fetched in a new repository and all 76 listed checksums plus the four nested phase-one checksums passed. The extracted Galaxy kit passed all 19 tests and reproduced its blank template. Those tests are included in the Python total above.

| Host preview | Portrait | Landscape |
| --- | --- | --- |
| Home | [Earlier](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/before/portrait-home.png) · [Later](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/portrait-home.png) | [Earlier](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/before/landscape-home.png) · [Later](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/landscape-home.png) |
| Quick Menu | [Earlier](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/before/portrait-quick-menu.png) · [Later](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/portrait-quick-menu.png) | [Earlier](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/before/landscape-quick-menu.png) · [Later](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/landscape-quick-menu.png) |
| Performance | [Overlay](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/portrait-overlay.png) · [Session report](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/portrait-report.png) | [Overlay](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/landscape-overlay.png) · [Session report](https://github.com/RE05CC/UnlimitNOW/blob/932cf6232812a5b2c4efd999b52c1f9aa6d6c592/previews/after/landscape-report.png) |

The newest file is `apks/UnlimitNOW-3.1.0-dev-a26c47f-arm64-unsigned.apk`, SHA-256 `6478187a7c989be779d0a4a71e21c2b602df17eb56f34396098124349b3379c0`. **It cannot be installed unsigned.** Keep the current app installed. Never clear its storage.

The [original signed 2.8 artifact](https://github.com/RE05CC/UnlimitNOW/tree/f39a3b2e4a65fdf8c731c4769ba10051737e79f6) was verified for `io.github.re05cc.unlimitnow` with v2/v3 signatures. The signed APK SHA-256 is `deed92f46f43496010774dad13e4645787e4c6eb2552cb7491aedd549e2bad29`. The production certificate SHA-256 is `ea80a6ae25d4cb50179b1b71a247239272c7d6b4710829c341dd4fa45d368bc5`. The previous signing helper at `/workspace/unlimitnow-build/2.7/build-final.sh` and the private key are unavailable here. A certificate or signed APK cannot restore the private key.

**Owner action for release signing.** Restore the original keystore with alias `unlimitnow` and its password file from the protected workspace or backup. Mount both as owner-only files outside the repository. Set `UNLIMITNOW_KEYSTORE` and `UNLIMITNOW_KEYSTORE_PASSWORD_FILE` to their file paths in the private build environment. Never put their contents in chat, Git, build logs or this document.

Only after those bindings exist, use `python3 scripts/release_identity.py --sign-to /private/new.apk` with a new file in a real private directory. The verifier checks the original certificate, local ARM64 release output, version code above 218 and signatures before saving the file locally. Confirm the installed version is eligible for upgrade. Never generate another key, uninstall, downgrade data or publish a production release to work around this blocker.

## Next engineering work

1. Validate microphone permission changes, mute, rapid reconnect, canceled attachment, recorder independence and shutdown. Rerun [the ART smoke harness](../scripts/test_emulator_art.py) on an isolated emulator when supported. Use physical tests for actual recording, routing, reconnect and audio sync.
2. Benchmark the [isolated NVST wake-up draft](../experiments/nvst-wake/README.md). Its two host loopback checks and Android ARM64 test compilation passed separately. It is outside the production workspace. Compare against the current 1 ms socket wait with realistic command and media bursts, idle periods and loss. Preserve the 32-command fairness limit, timeouts, bounded queues, authentication, cancellation and fallback. Measure tails, timer drift, starvation and CPU. Do not enable it from loopback results alone.
3. Investigate NVST versus WebRTC under comparable settings. Test startup bitrate, reordering, loss, recovery, decode pressure, network transitions and region choice independently. Keep server, network, Android and client measurements distinct. Protect controller reconnect behavior and phone accessibility. Address open tooling and localization failures with regression coverage.
4. Follow the [Galaxy S26 Ultra protocol](renaissance-phone-qualification.md) with matched GeForce NOW, OpenNOW, 2.8 and candidate sessions. Include USB-C, Bluetooth, touch, AV1, HEVC, H.264, high refresh, A/V drift, network interruptions and long sessions. Confirm the original app data, login, favorites, profiles and settings survive an authorized in-place upgrade. Separate simulated and physical evidence. Do not claim gains or qualify 3.2 without measured results.

Keep work local to this Android project. Never run GitHub Actions, incur unapproved costs, bypass authentication, add tracking or expose secrets. Keep organized commits and the rollback points. Report exact revisions, evidence, regressions and blockers with each milestone.
