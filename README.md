# UnlimitNOW 2.6.0 private Android baseline

- APK `UnlimitNOW-2.6.0-baseline-arm64.apk`
- Android application ID `io.github.re05cc.unlimitnow`
- ARM64 only, version code 216, minimum SDK 24 and target SDK 37
- [Exact source commit](https://github.com/RE05CC/UnlimitNOW/commit/6de9cc79aa33e13422174df88f4510f74ffdf3de)
- [Source audit and Galaxy S26 Ultra test procedure](https://github.com/RE05CC/UnlimitNOW/blob/6de9cc79aa33e13422174df88f4510f74ffdf3de/android/docs/unlimitnow-baseline.md)
- [APK and companion file checksums](SHA256SUMS.txt)
- [Public signing certificate](unlimitnow-signing-cert.pem)
- [Dependency licenses and notices](Third-Party-Notices.zip)
- [Build and device validation](VALIDATION.md)

The minified ARM64 build completed. The signed APK passed signature verification with schemes v2 and v3, 16 KiB ZIP alignment, ABI verification and 16 KiB ELF LOAD alignment for all five native libraries.

The original OpenNOW debug APK built at upstream commit `eb2ff2e32063cb731f9630d56cbcf863f467e97a` and passed 1,531 JVM tests. The Rust host tests passed 193 cases with one ignored. The Gradle build-logic tests passed 32 cases.

Use an authorized NVIDIA account on the Galaxy S26 Ultra for sign-in, game launch, controller, codec and streaming acceptance. Refer to the source audit for external service and license coverage.
