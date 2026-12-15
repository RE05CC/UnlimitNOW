# UnlimitNOW Android • Renaissance handoff

**Continue on `development/renaissance`.** The active Android version is **3.2.0 (222)**. Start with [changes since 2.8](renaissance-3.2.md), [verification](measurements/3.2/verification.json), [signed APK and evidence](https://github.com/RE05CC/UnlimitNOW/tree/artifacts/renaissance-3.2.0), [signing recovery](renaissance-signing.md) and [phone qualification](renaissance-phone-qualification.md). The [short continuation guide](next-codex.md) summarizes the constraints. The signed build is for owner evaluation. Galaxy hardware, live sessions and comparison with the official client remain unqualified.

## Recover the intended source

Read [AGENTS.md](../../AGENTS.md). Inspect status, local branches, worktrees, stashes and any local patches. Preserve new work. Fetch this branch explicitly without touching `main`. Run from the repository root with the authenticated project remote.

```sh
git status --short --branch
git branch -vv
git worktree list
git stash list
git fetch --no-tags origin \
  refs/heads/development/renaissance:refs/remotes/origin/development/renaissance \
  refs/tags/renaissance/handoff-2026-12-14:refs/tags/renaissance/handoff-2026-12-14
```

On a clean checkout with no local development branch, use `git switch --no-track -c development/renaissance refs/remotes/origin/development/renaissance`. If the branch already exists, switch to it and run `git merge --ff-only refs/remotes/origin/development/renaissance`. Preserve any divergence separately. Avoid resets, force pushes and history rewrites. Verify ancestry and inspect changes after the release input.

```sh
git merge-base --is-ancestor renaissance/handoff-2026-12-14 HEAD
git merge-base --is-ancestor b898bf042b1139b7799755142677c53234daa5f7 HEAD
git merge-base --is-ancestor f6d5565214564692adfb0eb9c5253481ac161ce1 HEAD
git log --oneline f6d5565214564692adfb0eb9c5253481ac161ce1..HEAD
```

| Rollback point | Meaning |
| --- | --- |
| `0b94817` / `22b65cef` | 2.8 release and development base |
| `a0e998d` | Original phase one, already applied |
| `4c309d6` / `0208206` / `b28f0c9` | 2.9, 3.0 and 3.1 development checkpoints |
| `a26c47f` / `cd4eb3d` / `b898bf0` | Earlier ARM64 source, fixed handoff tag and [accepted handoff](https://github.com/RE05CC/UnlimitNOW/blob/b898bf042b1139b7799755142677c53234daa5f7/android/docs/renaissance-handoff.md) |
| `c4b0e78` | Owner-requested 3.2 development checkpoint before transfer policy and final history changes |
| `f26b005` | Session history retention fix and regression test |
| `82f8cda` | Deterministic host artwork decoding |
| `f6d5565` | 3.2 application source with live usage formatting and regression test |

The [previous artifact archive](https://github.com/RE05CC/UnlimitNOW/tree/932cf6232812a5b2c4efd999b52c1f9aa6d6c592) contains unsigned engineering builds and the old qualification kit. The handoff was checked against its source and archive, including the 76 top-level checksums and four nested phase-one checksums. The legacy [2.8 archive](https://github.com/RE05CC/UnlimitNOW/tree/f39a3b2e4a65fdf8c731c4769ba10051737e79f6) has a different signer. Keep historical evidence separate from current APK downloads.

For rollback, branch from the reviewed checkpoint or revert scoped commits on a new development branch. Rebuild, repeat verification, then sign with the same Renaissance key and a higher version code. A Git rollback does not guarantee a compatible Android data downgrade. Do not clear a phone's data to test rollback.

## Local environment

The native app uses Kotlin, Compose, C++ and Rust. On a fresh dedicated Linux workspace, check out the branch at `/workspace/UnlimitNOW` and run `bash android/scripts/cloud/install.sh` from the repository root. This uses Git, curl, Python, tar, unzip, CA certificates and access to the pinned toolchain downloads. Use Python 3.11+ with `packaging`, Node and npm for the additional checks. Activate each shell with `. /workspace/unlimit-env.sh` or `. /workspace/android-tools/activate.sh`. Both enter the native project. Only use these paths in the matching workspace.

| Component | Verified versions |
| --- | --- |
| Android | min SDK 24, target/compile 37, build tools 37.0.0, NDK 28.2.13676358, CMake 3.22.1 |
| JVM | Temurin 21 for Gradle, JDK 17 toolchain, wrapper 9.8.2, Android Gradle Plugin 9.4.0, Kotlin 2.3.20, existing language level 1.9 |
| Native | Rust 1.100.1, locked dependencies. Use `arm64-v8a` for distribution and `x86_64` for host/emulator testing. |

The Android SDK license for the installed components was accepted in the build environment with the owner's authorization. Current command-line tools may report `sdkmanager --licenses` as deprecated. A new machine or a package with different terms may require separate review. Do not copy signing material into setup scripts, caches, environment drafts or snapshots. Use local builds and tests only. Never use GitHub Actions.

## Reproduce the checks

The following commands run from `android/` with caches populated. On a new installation, allow the first dependency resolution to use the network. Keep Gradle jobs sequential because the host UI script and unit suite have different test sources. The tests below use no account or signing material.

```sh
./gradlew --offline --no-configuration-cache --max-workers=2 -PunlimitnowAbi=x86_64 \
  :buildSrc:test :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin \
  :app:assembleDebug :app:assembleDebugAndroidTest
python3 -B scripts/test_stream_ui_host.py --extended --offline --max-workers=2
python3 -B scripts/test_stream_ui_host.py --previews "$(mktemp -d)" --offline --max-workers=2
python3 -B -m unittest discover -s scripts -p 'test_*.py'
python3 -B scripts/check_translations.py
npm --prefix ../opennow-stable run locales:check
cargo test --locked --offline --manifest-path nvst/Cargo.toml --workspace
cargo test --locked --offline --manifest-path experiments/nvst-wake/Cargo.toml
./gradlew --offline --no-configuration-cache --max-workers=1 -PunlimitnowAbi=x86_64 :app:lintDebug
./gradlew --offline --no-configuration-cache --max-workers=1 --no-daemon \
  '-Dorg.gradle.jvmargs=-Xmx11g -Dfile.encoding=UTF-8' -PunlimitnowAbi=arm64-v8a \
  :app:assembleRelease :app:lintRelease
python3 -B scripts/release_identity.py --unsigned
```

Read the generated lint XML for both variants. The analyzer fix lets the full debug run finish with the project default heap. The larger release heap here covers combined optimization and lint. Keep fatal checks enabled. The release and debug builds share intermediates. Do not assume a stale APK or earlier lint report matches the current source.

For an additional four-ABI native check use `python3 -B scripts/build_nvst.py "$ANDROID_HOME/ndk/28.2.13676358" "$(mktemp -d)"` and verify alignment and the seven expected JNI symbols. For ad and dependency reviews, create a fresh release graph and compare against dated offline snapshots. The scripts use explicit arguments.

```sh
evidence=$(mktemp -d)
./gradlew --offline --no-configuration-cache --console=plain -PunlimitnowAbi=arm64-v8a \
  :app:dependencies --configuration releaseRuntimeClasspath > "$evidence/runtime"
cargo tree --locked --offline --manifest-path nvst/Cargo.toml --target aarch64-linux-android \
  --edges normal,build --prefix none > "$evidence/native"
python3 -B scripts/audit_release_ads.py app/build/outputs/apk/release/app-release-unsigned.apk \
  "$evidence/runtime" "$ANDROID_HOME/build-tools/37.0.0/aapt2"
python3 -B scripts/audit_dependencies.py "$evidence/runtime" "$evidence/native" \
  "$OSV_DIR/Maven.zip" "$OSV_DIR/crates.io.zip"
```

Set `OSV_DIR` to a trusted local directory containing both ecosystem archives from the OSV data exports. A zero-match result is limited to the supplied versions, coverage and snapshot dates. Check updates independently before a future release.

## Signing, delivery and next work

Follow the [owner recovery steps](renaissance-signing.md). The signing tool checks the permanent certificate, app identity, non-debuggable status, ZIP and ELF alignment, required native components, license notices and v2/v3 signatures. Check the exact version, code and file hash against the delivery record. Never commit the keystore, password, private logs or mapping file. The public certificate alone cannot authorize future updates.

The [Galaxy plan](renaissance-phone-qualification.md) covers migration, controller and audio routes, screen state, NVST/WebRTC recovery, 60 and 120 FPS, hardware codecs, long sessions and matched measurements. See [raw host data](measurements/3.2/README.md) for the limits of the reported improvements. Preserve the opt-in transport and SDR constraints unless device evidence warrants a change. Keep account access, logs and measurements private. Do not present emulator tests or fixture previews as live phone results.
