# UnlimitNOW 2.6.0 baseline validation

The Android release was built from source commit `6de9cc79aa33e13422174df88f4510f74ffdf3de`, a descendant of the 971-commit OpenNOW Android history at `eb2ff2e32063cb731f9630d56cbcf863f467e97a`.

| Check | Result |
| --- | --- |
| Original OpenNOW debug APK | Built with all four upstream ABIs. The original Gradle daemon vendor pin was relaxed locally to use Temurin 21. Application sources and dependencies were upstream. |
| Original JVM tests | 1,531 passed. |
| UnlimitNOW JVM tests | 1,521 passed, including 47 gamepad encoder cases, 20 auth-refresh cases and 16 NVST transport cases. The GFN-only build excludes the 10 sideload Boosteroid tests. |
| Native Rust workspace | 193 passed, one ignored by upstream. |
| Gradle build logic | 32 tests passed. |
| Android instrumentation APK | Built for `io.github.re05cc.unlimitnow.test`. |
| ARM64 release | Minified, non-debuggable APK. Package `io.github.re05cc.unlimitnow`, version 2.6.0 (216), min SDK 24, target SDK 37. |
| APK signing | One self-signed RSA 3072-bit release certificate, CN UnlimitNOW Android Release, valid through 28 November 2056. Android v2 and v3 signatures verified. |
| ARM64 page size | ZIP alignment passed `zipalign -c -P 16 4`. All five ARM64 libraries have 16,384-byte ELF LOAD alignment. |
| App identity isolation | Original and fork manifests have different package IDs and zero overlapping provider authorities. The fork uses the `unlimitnow` app-link scheme. The NVIDIA loopback callback ports remain shared. |
| Artifact integrity | The authenticated GitHub download returned the exact locally verified APK. |
| Resumed environment rebuild | The offline ARM64 build, signed again with the retained project key, matched the published APK byte for byte. |
| Localization check | The upstream checker reported 1,652 missing entries across 14 locales. |

The APK SHA-256 is `a32e12fa5c2bdbad5c3f3dcac942045e7084a1529f7e4035e1ec395486a9c612`. The signing certificate SHA-256 is `ea80a6ae25d4cb50179b1b71a247239272c7d6b4710829c341dd4fa45d368bc5`.

The native protocol and operational tests use local cases. Live NVIDIA sign-in, game session launch, stream negotiation, Samsung hardware decoding, Bluetooth or USB controller behavior and sustained play on the Galaxy S26 Ultra require hardware acceptance with the tester's account. The cloud network blocked the NVIDIA and Play endpoints used for external verification. The source audit documents the published Play build-profile differences from source.

[Source audit and Galaxy S26 Ultra test procedure](https://github.com/RE05CC/UnlimitNOW/blob/6de9cc79aa33e13422174df88f4510f74ffdf3de/android/docs/unlimitnow-baseline.md).

## Android runtime

The signed x86_64 release ran on the Android 16 software emulator with a 4 KiB runtime page size. ADB's file-based install succeeded. The original OpenNOW debug APK and the signed UnlimitNOW x86_64 APK were present at distinct installed package paths. Activity Manager logged the UnlimitNOW activity as displayed and the accessibility hierarchy showed **Sign in with NVIDIA** and **Use code sign-in**.

The Android 17 software AVD was unstable during boot. The restored Android 16 AVD took several minutes to boot, the initial streamed install timed out, and the first activity wait timed out shortly before the app rendered. The emulator also showed a System UI ANR. These observations limit emulator timing and stability measurements.

A cold process restart finished with Android's `Status: ok`. UnlimitNOW returned to the sign-in screen and retained dismissal of the first-run note. Android resolved an HTTPS browser activity for the NVIDIA authorize URL.

Three device instrumentation tests passed after precompiling the test packages and disabling the emulator radios for the test run. These covered NVST JNI handle creation and stop, repeated AVC and unsupported-format codec metadata probes, and a saved stream bitrate read back through a fresh settings-store instance. The initial attempts ended during test-process startup under emulator load, before running assertions.

Two additional instrumentation tests passed. The Space UI fixture handled synthetic D-pad and bumper events, changed controller focus, and invoked the fixture's launch callback. The touch overlay test initialized WebRTC, rendered the default gamepad, and verified the explicit switch to keyboard controls and back. The five selected device tests completed with zero failures or skips. These checks exercised the local Android app and fixtures. Actual account login, streaming, Samsung hardware decoding, and physical controller performance remain device acceptance checks.
