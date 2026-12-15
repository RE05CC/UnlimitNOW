# UnlimitNOW release identity and recovery

## v3.2 and later

The owner authorized a new permanent signing identity after the original key could not be recovered. An earlier provisional certificate (prefix `00948559`) was lost with the temporary workspace before it signed a release. Discard that provisional pin. The package stays `io.github.re05cc.unlimitnow`. From 3.2.0 (222), the signing certificate SHA-256 is

```text
e29fe1ba15d4c8d5ac82d63d53ca5421e424d1e2e56d0c50ad0ccf7c8a5cf5e3
```

RSA 4096, alias `unlimitnow`, certificate valid through 15 December 2076 UTC. Keep this same key for every subsequent release. The v2.8 certificate was `ea80a6ae25d4cb50179b1b71a247239272c7d6b4710829c341dd4fa45d368bc5`. There is no proof-of-rotation lineage between these identities. Android rejects in-place replacement across that boundary. Never try to bypass the check.

**Before switching on the phone**, record the old baseline and verify the new APK hash and signer. Export supported settings with the existing backup feature and store them privately off the device. Check which profiles, mappings and values are included. Keep a separate record of irreplaceable local settings and ensure you can sign in again. Export any reports you need. Do not assume data will be restored. Only the device owner should decide when to uninstall the old app. This deletes its local data, including sign-in state. Install the verified new ARM64 APK, sign in again and review imported settings. Future upgrades require the same new key and an increasing version code. Reverting to a legacy APK requires another clean install. Prefer a forward fix built from a reviewed rollback commit with a higher code.

## Owner backup

The encrypted backup is a PKCS#12 keystore using PBES2, AES-256-CBC, PBKDF2-HMAC-SHA256 with 600,000 iterations and a SHA-256 integrity MAC. The recovery secret is a separate one-line file generated with 48 random bytes. The SHA-256 of the initial encrypted backup is `061904fa6f3a16c780ad7f3be199f3200e1a6e0cb32ce1a1a9304c320536d3b4`. Re-encoding or changing a password changes the file hash. The certificate digest above must remain stable.

1. Retrieve the encrypted keystore and password separately over a private connection. Save the password in a password manager. Keep two offline copies of the encrypted store in independent locations. Limit access to the release owner. Never upload either file to Git, paste secrets into chat, or store them together in a shared snapshot, release archive, log or build cache.
2. Check the initial backup hash with `sha256sum`. Restore a copy and the single-line password file into a private directory **outside** any checkout, with mode 0700 on the directory and 0600 on the files. Use a trusted local POSIX shell. Disable tracing. Set `UNLIMITNOW_KEYSTORE` and `UNLIMITNOW_KEYSTORE_PASSWORD_FILE` to the two absolute paths for signing only. Use the same password for the store and key.
3. Check the public certificate below on a restored copy. Do a signing rehearsal on a trusted machine before removing provisional cloud copies. Remove the cloud copies and the temporary password file once recovery is confirmed. Do not publish or share a workspace containing them. A public certificate or APK alone cannot recover a lost signing key. Stop on a missing file or fingerprint mismatch. Do not create another identity.

```sh
set -eo pipefail
keytool -exportcert -alias unlimitnow -keystore "$UNLIMITNOW_KEYSTORE" \
  -storepass:file "$UNLIMITNOW_KEYSTORE_PASSWORD_FILE" | sha256sum
```

## Local signing

Build and test the reviewed source first, without signing secrets in the Gradle environment. From `android/` use the pinned JDK, SDK and Rust toolchain. The output directory must be private and outside the repository. The signer accepts only the local ARM64 release output and refuses an existing destination.

```sh
./gradlew --no-configuration-cache -PunlimitnowAbi=arm64-v8a :app:assembleRelease
python3 -B scripts/release_identity.py --unsigned
# In the private signing shell, after mounting the two owner files
python3 -B scripts/release_identity.py --sign-to "$PRIVATE_OUTPUT/UnlimitNOW.apk"
python3 -B scripts/release_identity.py "$PRIVATE_OUTPUT/UnlimitNOW.apk"
sha256sum "$PRIVATE_OUTPUT/UnlimitNOW.apk"
```

Verify the printed version, code, APK hash and certificate against the release record. The verifier also checks non-debuggable status, required native libraries and notices, 16 KiB ZIP and ELF alignment and v2/v3 signatures. To inspect an archived old signed APK only, use `--legacy /path/to/old.apk`. This option cannot sign. Distribute only the verified APK, public certificate and public release records.
