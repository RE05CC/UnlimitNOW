# UnlimitNOW 3.2.0 · Android build 222

**[Download the signed ARM64 APK](https://github.com/RE05CC/UnlimitNOW/raw/artifacts/renaissance-3.2.0/UnlimitNOW-3.2.0-222-arm64-v8a.apk)** · [All files and checksums](SHA256SUMS) · [Source for this APK](https://github.com/RE05CC/UnlimitNOW/tree/702534b4246cfeb2f4a87913676056a03682c85b/android)

This is the Project Renaissance evaluation build for the owner. It has a new permanent signing certificate. Physical Galaxy S26 Ultra checks and live GeForce NOW sessions are still needed. No GitHub release or store publication is implied.

## Install on a Galaxy phone

1. Download **UnlimitNOW-3.2.0-222-arm64-v8a.apk**. If GitHub shows a file page, choose **Download raw file**. Verify the SHA-256 before removing the existing installation.
2. **Save your old settings first.** Open **Settings → General → App Data → Create settings backup**. Save the file outside the app in a private folder that survives removal. Keep it private because it can include proxy credentials. Export any reports or recordings you need. Confirm you can sign back into GeForce NOW.
3. If you still have an installation signed with the previous key, uninstall it when ready. This erases local data and sign-in state. Android cannot update across these signing identities.
4. Open **My Files → Downloads**, tap the APK and use Android's installer. If you enable installation for that source, turn it back off after installing. Keep device security checks enabled.
5. Open UnlimitNOW, sign in with your provider, then use **Settings → General → App Data → Restore settings backup** for supported settings. Check controls and profiles. Keep the app installed for subsequent updates using the same signer and a higher version code.

The only file needed to install is the APK. The public certificate is for verification. Signing secrets do not belong on the phone or in this archive.

## Verify the file

| Item | Value |
| --- | --- |
| Package | `io.github.re05cc.unlimitnow` |
| Architecture | ARM64, Android 7.0 or later |
| APK size | 33,277,633 bytes |
| APK SHA-256 | `530ceebc122a0d3f4bf606cac37eb0649976b64b6b6fce9926da4d15027d4d75` |
| Certificate SHA-256 | `e29fe1ba15d4c8d5ac82d63d53ca5421e424d1e2e56d0c50ad0ccf7c8a5cf5e3` |

The [offline phone kit](UnlimitNOW-S26-3.2.zip) includes a verifier for a trusted computer with Python, JDK 21 and Android build tools 37.0.0. The [public certificate](UnlimitNOW-3.2-release.pem) and [signature report](evidence/apksigner.txt) support independent checks.

## Evidence and testing

The local regression suite passed 2,122 checks, and the 42 previews matched the last 3.2 renders. Full debug and release lint reported zero errors with 363 and 364 warnings respectively. Android emulator testing is still in progress. The final run record will be added to this branch.

- [Host test cases](evidence/host-tests.csv) · [Lint findings](evidence/lint-findings.csv)
- [Release notes](https://github.com/RE05CC/UnlimitNOW/blob/development/renaissance/android/docs/renaissance-3.2.md) · [Phone instructions](https://github.com/RE05CC/UnlimitNOW/blob/development/renaissance/android/docs/renaissance-phone-qualification.md) · [Engineering handoff](https://github.com/RE05CC/UnlimitNOW/blob/development/renaissance/android/docs/renaissance-handoff.md)
- [Host measurements and limitations](https://github.com/RE05CC/UnlimitNOW/blob/702534b4246cfeb2f4a87913676056a03682c85b/android/docs/measurements/3.2/README.md) · [Raw data](evidence/)
- [Portrait and landscape previews](previews/) contain 42 fixture images. Open `previews/index.html` locally for a gallery. These scenes use sample data. They do not show a live phone session.

For the first live test, start at 1080p and 60 FPS with the default transport. Confirm controller, microphone mute, audio, reconnection and rotation before testing the optional NVST path. Follow the phone protocol for matched 120 FPS, heat and battery measurements. Report only results you observed. Never post personal session data or credentials.
