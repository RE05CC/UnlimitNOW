# UnlimitNOW · Android engineering artifacts

**All APKs here are unsigned. They cannot be installed or used for an upgrade. Keep your current app and data.** These are development checkpoints for source review. No production release, signing material, live service trace or physical phone result is included.

- Continue on [development/renaissance](https://github.com/RE05CC/UnlimitNOW/tree/development/renaissance). The application source through [a26c47f](https://github.com/RE05CC/UnlimitNOW/commit/a26c47fe8894fda20a1b0058c1c53afa0f8db083) follows the verified 2.8.0 development commit `22b65cef`. Read the [handoff](https://github.com/RE05CC/UnlimitNOW/blob/development/renaissance/android/docs/renaissance-handoff.md).
- [Original phase-one work](phase1) includes the exact patch already preserved in `renaissance/phase1`. **Do not reapply it.** Its SHA256SUMS uses paths relative to that folder.
- [ARM64 builds](apks) follow tags `renaissance/2.9.0-dev`, `renaissance/3.0.0-dev` and `renaissance/3.1.0-dev`. Post-3.1 work still carries version 221. The newest file includes its application revision in the filename to avoid confusion.
- [Before](previews/before) and [after](previews/after) contain native Compose host captures with bundled art and synthetic readings. Open `previews/index.html` in a downloaded copy of this branch to compare them. The after set matches UI checkpoint `5c9b7d1`. The data and account are fictional.
- [Qualification kit](UnlimitNOW-S26-qualification-6e1345f.zip) contains an empty template, scripts, protocol, synthetic test data and tests. The [evidence directory](evidence) holds package checks and the earlier isolated host packet-translation measurements. The latter are nanoseconds per translated report, with no network or display path.
- Run `sha256sum -c SHA256SUMS` at the branch root to check the archive after download. Always match source by Git SHA. Releases require the original signing certificate and explicit physical qualification.
