# UnlimitNOW Android baseline source audit

## Source and build

The baseline starts at OpenCloudGaming/OpenNOW's `android-native` commit `eb2ff2e32063cb731f9630d56cbcf863f467e97a` (OpenNOW 2.6.0, version code 216). The full reachable history contains 971 commits. The checkout includes the Android Kotlin and Compose UI, resources and translations, NDK C++ codec diagnostics, Rust NVST workspace and lockfile, Gradle wrapper, and the inputs used to generate resources. The Android tree has no Git submodule or LFS pointer requirements. The upstream branch also contains desktop source. The private fork builds the Android project from `android/`.

The Android build uses Gradle 9.8.2, AGP 9.4.0, Kotlin plugins 2.3.20, JDK 21 for Gradle and JDK 17 for compilation, Android SDK 37.0, NDK 28.2.13676358, CMake 3.22.1, Python 3, and Cargo with four Android target standard libraries. The lockfile pins the Rust dependency graph. Opus is compiled and statically linked from the source in the locked audiopus_sys crate. Android dependencies resolve through Google's Maven repository, Maven Central, and the Gradle Plugin Portal. The WebRTC library ships as the public `io.github.webrtc-sdk:android:144.7559.14` AAR with native binaries. The build applies classes from `android/buildSrc` to that dependency for audio and texture delivery.

Sources: [upstream tree](https://github.com/OpenCloudGaming/OpenNOW/tree/eb2ff2e32063cb731f9630d56cbcf863f467e97a), [Android build guide](../README.md), [build definitions](../app/build.gradle.kts), [NVST provenance](../nvst/UPSTREAM.md).

## NVIDIA accounts and service dependencies

| Operation | Source and service |
| --- | --- |
| Provider discovery | `pcs.geforcenow.com/v1/serviceUrls` supplies NVIDIA and alliance providers. The app has a built-in NVIDIA fallback. |
| Sign-in | Android Custom Tabs open NVIDIA authorization at `login.nvidia.com/authorize`. The code flow uses PKCE S256 and a local HTTP callback. Device-code sign-in uses NVIDIA's device authorization and token endpoints. The existing manual-token path verifies identity. |
| Tokens and profile | `login.nvidia.com/token`, `/client_token` and `/userinfo`. Source has named browser and device OAuth client IDs and a GFN client identifier. The inspected flow needs a user's NVIDIA-issued credentials and server acceptance of those IDs. It has no configured NVIDIA client secret or separate developer API key. |
| Catalog and library | NVIDIA GraphQL at `games.geforce.com/graphql` and `apps.gxn.nvidia.com/graphql`. The public list at `static.nvidiagrid.net` is a fallback. Artwork can use other CDNs. |
| Membership and store linking | `mes.geforcenow.com/v4/subscriptions` and `als.geforcenow.com/v1`. Game ownership and account connectors depend on supported store accounts. NVIDIA and its providers enforce entitlements, queue admission, session limits and available stream modes. |
| Session lifecycle | Provider-selected CloudMatch HTTPS endpoints, typically regional `*.cloudmatchbeta.nvidiagrid.net`, implement session creation, polling, claim, resume and termination. Allocations supply signaling and media endpoints. |

`GfnApi.kt`, `GfnServerInfo.kt`, and `GfnSessionConnections.kt` implement these flows. The branch uses upstream GFN client identities and request profiles. An exposed client ID does not establish that NVIDIA authorizes independent clients or will keep accepting those requests.

The browser redirects to `http://localhost` on one of ports 2259, 6460, 7119, 8870 or 9096. The app probes a bound listener before launching the browser. It also accepts intent delivery for registered loopback callbacks. Store linking uses port 2259. The private build preserves NVIDIA's registered callback URI and the original PKCE exchange. Two installed copies can both match the loopback intent fallback. Validate this with the actual device and browser. The local listener is the normal path. Only a server-issued token response can establish login success.

The original stores serialized tokens in app-private SharedPreferences and declares Android backup disabled. The inspected store does not add application-level encryption. The source generates an OAuth nonce and uses PKCE. The inspected callback parser does not implement an explicit OAuth `state` check, and the listener has a wildcard-bind fallback when loopback binding fails. These are upstream review items. Use a trusted device and your own account. This baseline retains the original auth behavior for validation.

## OpenNOW and Google infrastructure

- PrintedWaste supplies queue estimates, a region/server map, app announcements, sideload updates, published bugs, and bug-report submission. The default NVIDIA launch path uses CloudMatch. The upstream public queue selector has a default-route fallback. Upstream announcements and support features can still call PrintedWaste when available. An unavailable queue estimate is distinct from a failure to join NVIDIA's live queue.
- Google's AdMob and consent SDK provide app-supplied ads. The tracked Google Services JSON registers the upstream Android package and supplies Firebase configuration. There is no Firebase OAuth client in that JSON, and the NVIDIA flow does not use Firebase. A separate Android package cannot use that upstream registration for Firebase builds. Private test builds use Google's sample ad IDs and omit upstream Firebase configuration.
- Google Play App Update, Code Scanner, Ads/UMP, and some ML Kit features use Google components or services. ML Kit GenAI support depends on the device and model. These are publicly distributed SDK artifacts. Availability on a device without Google services differs from a Samsung phone with Play services.
- Direct APK builds in upstream include Boosteroid and implement their own update and TV launcher integration. The Play profile omits the Boosteroid implementation and launcher entries, removes the package-install permission and switches update handling to Play. APK and Play profiles have distinct initial defaults, including direct MediaCodec output versus WebRTC MediaCodec/EGL texture output. Play signing, console configuration and live ad/consent setup are external to the source. The checked-in distribution logic establishes these differences. Exact parity with the currently served Play binary requires that binary and its version metadata.

Sources: [Android build guide](../README.md), [APK updater](../app/src/main/java/com/opencloudgaming/opennow/AppUpdate.kt), [NVIDIA API client](../app/src/main/java/com/opencloudgaming/opennow/GfnApi.kt), [bug-report service contract](../BUG_REPORT_API.md), [OpenNOW Play listing](https://play.google.com/store/apps/details?id=com.opencloudgaming.opennow).

## Streaming and advertising

WebRTC is the default. Kotlin handles CloudMatch, WebSocket signaling, track settings and input forwarding. WebRTC and Android MediaCodec/EGL handle negotiated video, with a direct MediaCodec surface path available. Client codec options include AVC/H.264, HEVC/H.265 and AV1. Actual codec, HDR, frame rate, bitrate and resolution depend on the hardware, selected settings and provider allocation.

Optional NVST uses Kotlin JNI bindings to the Rust workspace. The source implements TLS-protected RTSP negotiation, SRTP UDP media, FEC/NACK recovery, Opus and SCTP input. Transport tests use local fixtures. Neither compiling the shared object nor passing those tests demonstrates playback on a live NVIDIA allocation.

OpenNOW ads are implemented in `GoogleAds.kt`, `CatalogAds.kt`, and the queue banner/appearance UI. Catalog ads include top and inline native units on handhelds. The rewarded Colours ad gates customization for the installation. NVIDIA's sponsor ads come from CloudMatch queue metadata and use the queue playback and completion flow, including Media3 when media URLs are provided. Those ads are separate from the local AdMob slots and are part of the provider's queue policy.

Sources: [NVST design](../nvst/UPSTREAM.md), [codec probing](../app/src/main/java/com/opencloudgaming/opennow/StreamCodec.kt), [signaling](../app/src/main/java/com/opencloudgaming/opennow/StreamSignaling.kt), [NVIDIA queue ad state](../app/src/main/java/com/opencloudgaming/opennow/AndroidQueueAds.kt).

## License and operating conclusion

OpenNOW's root license is MIT and its copyright and license travel with the fork and APK. Third-party materials retain their own terms. The repository identifies Inter as SIL OFL 1.1, OpenStroid attribution and Apache 2.0 code in the sideload flavor, and BSD-style Opus terms and associated patent notices. WebRTC contains its own BSD-style and third-party notices. AndroidX, Kotlin, networking libraries, Rust cryptography and transport crates, and Google service SDKs require review in their actual shipped versions. Do not treat the root MIT license as a license to NVIDIA services, Google SDKs or game/CDN content.

Independent compilation and operation are separate. The build dependencies are available without upstream signing keys or private NVIDIA credentials. The primary account, catalog, subscription and session routes point directly at NVIDIA or its providers. The source inspection found no private OpenNOW service in that primary request chain. A complete live account and game session remains required to verify this conclusion in practice. PrintedWaste features, AdMob and Google integrations retain their own dependencies.

Review NVIDIA's current service terms and obtain any authorization needed before public distribution or representing the app as supported. Technical compatibility does not establish permission or affiliation. The private hardware test must use the tester's own NVIDIA account and its ordinary subscription and game entitlements. [NVIDIA GeForce NOW terms of use](https://www.nvidia.com/en-us/geforce-now/terms-of-use/).

## Reproduce the builds

Use the existing UnlimitNOW checkout for local development. The Android working directory is `android/`. Set `ANDROID_HOME` to a standard SDK installation and have JDKs 21 and 17 available to Gradle. The original checkout requires a JetBrains JDK 21 for its Gradle daemon. The fork accepts an installed JDK 21 from any vendor. Kotlin is supplied by the pinned Gradle plugins.

Install the following SDK packages with Android Studio or the Android SDK command-line tools.

```sh
sdkmanager 'platforms;android-37.0' 'build-tools;36.0.0' 'ndk;28.2.13676358' 'cmake;3.22.1' 'platform-tools'
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android i686-linux-android
```

Python 3, a host C/C++ toolchain, and Rust/Cargo are required. The baseline was prepared with Rust 1.100.1 and Temurin JDKs 21.0.13.1 and 17.0.21.1. Cargo's lockfile checksums, the published Gradle wrapper and distribution checksums, and the SDK's downloaded package checks were used. The original build was run with the Gradle daemon's vendor criterion temporarily omitted to use the installed JDK. The application sources and dependency definitions for that build were from the exact upstream revision.

```sh
# From android/
./gradlew :app:assembleRelease
./gradlew :app:testDebugUnitTest -PunlimitnowAbi=x86_64
cargo test --locked --manifest-path nvst/Cargo.toml --workspace
```

The release build defaults to the GFN-only UnlimitNOW profile and ARM64. Use `-PunlimitnowAbi=x86_64` for an x86_64 emulator and `-PunlimitnowBaseline=false` to build the original OpenNOW profile. Original and fork build outputs share Gradle paths, so copy each artifact to a separate directory before building a different profile. The baseline keeps the Kotlin namespace for JNI and installs as `io.github.re05cc.unlimitnow`. Android's launcher label and app-link scheme identify the fork. The standard and Space UI screens use the original resources.

The GFN-only baseline reuses the Play source exclusions for Boosteroid and the optional home launcher. It keeps the APK's streaming defaults, uses AdMob test units, and omits automatic OpenNOW APK updates and upstream Firebase initialization. It retains app ad placements and NVIDIA queue ad handling. The upstream desktop workflows are retained in Git history. The fork does not schedule them on pushes.

### Release signing and verification

The unsigned release is in `app/build/outputs/apk/release/`. Use Android SDK Build Tools 37.0.0 or a compatible installed version. Sign with the existing UnlimitNOW release identity. Keep the encrypted keystore and its password in separate, access-controlled storage. Use a restricted local password file when signing. Preserve both in an owner-controlled backup before replacing the signing environment. Every sideloaded update must reuse the same Android application ID and certificate, and normally increment the version code.

```sh
zipalign -P 16 -f 4 app-release-unsigned.apk aligned.apk
apksigner sign --ks "$UNLIMITNOW_KEYSTORE" --ks-key-alias unlimitnow \
  --ks-pass "file:$UNLIMITNOW_KEYSTORE_PASSWORD_FILE" \
  --out unlimitnow-arm64.apk aligned.apk
apksigner verify --verbose --print-certs unlimitnow-arm64.apk
zipalign -c -P 16 -v 4 unlimitnow-arm64.apk
sha256sum unlimitnow-arm64.apk
```

Use `aapt2 dump badging` to check package, version, SDK levels and ABI. Check the ELF LOAD segments of each packaged `.so` with the NDK's `llvm-readelf -lW`. ZIP offset alignment and ELF segment alignment both matter. The release artifacts include dependency notices and a SHA-256 manifest.

## Test on the Galaxy S26 Ultra

1. Leave OpenNOW installed. Download the private ARM64 APK and compare its SHA-256 to the release manifest. On a trusted computer, `apksigner verify --print-certs APK` should show the published UnlimitNOW signing fingerprint.
2. Open the APK with the Android package installer and approve the installation. You can also run `adb install -r unlimitnow-arm64.apk` with an authorized USB debugging connection. Launch **UnlimitNOW** from the app drawer. Its launcher icon resembles OpenNOW's during this baseline. `adb shell pm path io.github.re05cc.unlimitnow` and `adb shell pm path com.opencloudgaming.opennow` should show separate installed paths.
3. Sign in with your own NVIDIA account through the NVIDIA browser page. If Android offers a callback chooser, select **UnlimitNOW**. Use the app's NVIDIA device-code option if browser callback routing fails. Confirm the account name and membership, then relaunch the app to check account restoration. Keep credentials and callback URLs out of reports.
4. Search for a game your account can play, open its details and launch it with the default WebRTC transport. On a tier that displays a queue or sponsor screen, let the normal flow finish. Verify video, audio, queue or resume behavior, and end the session using the app's controls.
5. Try a conservative profile first, such as 1080p at 60 FPS. Open stream diagnostics and record the negotiated codec, resolution, FPS, bitrate, decoder and any errors. Test HEVC and AV1 only if offered for the chosen device, game and subscription. Repeat with experimental NVST only after recording the default result.
6. Pair a physical controller and check navigation, both sticks, triggers, buttons and vibration in a game. Check overlays and touch separately. Change one stream setting, force-stop and relaunch, then verify the saved setting. Note the Android version and, if using ADB, the output of `adb shell getconf PAGE_SIZE`.
7. Record the step, network type, game and settings for each failure. Redact account identifiers, tokens, callback URLs and session secrets before sharing diagnostics.

NVIDIA login success, live library, launch, streaming performance, controller hardware, codec/HDR support, and stable playback on the S26 Ultra depend on the device and account. The ARM64 APK can be validated statically in the cloud. Behavior observed in the x86_64 emulator represents that emulator.
