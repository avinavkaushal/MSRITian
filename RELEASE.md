# Android production releases

## Signing policy

The first production-signed build is **v1.0.24 (54)**. Existing installations of v1.0.23 and earlier need one uninstall and reinstall, which clears local data. There is no transition build or key rotation. Never ask users on the production certificate to uninstall for ordinary upgrades.

Keep all three properties stable across future releases.

- Production uses `dev.acadence.sessioncheck`. The independent debug package is `dev.acadence.sessioncheck.debug`.
- Sign with the original production key. The [verifier](tools/verify_apk.py) pins the public certificate SHA-256. Never change the pin to accommodate a missing key.
- Increment both `versionName` and `versionCode`. The updater expects a stable `vX.Y.Z` GitHub tag and exactly one matching `MSRITian-vX.Y.Z.apk` asset, including GitHub's SHA-256 digest. It checks the installed package and current signer set before handing off to Android.

## Build and test

Use a trusted checkout on the release Mac with Python 3.11+, Node 24, Android Studio's JDK, SDK platform 37.2 and build tools 36.0.0. No Python dependencies are required. Review changes before running any signing command. Gradle produces an unsigned release. The old debug signing flag fails explicitly.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
python3 -B -m unittest discover -s tools
node --test app/src/test/js/*.mjs
./gradlew --continue -PcompactApk=true \
  :app:assembleDebug :app:testDebugUnitTest :app:assembleDebugAndroidTest \
  :app:lintDebug :app:assembleRelease :app:lintRelease
python3 tools/verify_apk.py app/build/outputs/apk/release/app-release-unsigned.apk --unsigned \
  --debug-apk app/build/outputs/apk/debug/app-debug.apk \
  --test-apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
```

The [workflow](.github/workflows/android.yml) runs build and packaging checks only. Run instrumentation separately on disposable ARM64 devices. Keep private keys and passwords out of Git, GitHub secrets, CI runners, project files, logs and command arguments.

## Sign locally

Set the new version in [app/build.gradle.kts](app/build.gradle.kts) before building. Supply the actual previous public version and code, without the tag's leading v. For example, for the release following v1.0.24 run this after building the newer version.

```sh
python3 tools/sign_release.py --previous-version 1.0.24 --previous-code 54
```

The [signer](tools/sign_release.py) verifies the unsigned release first. It uses an owner-only encrypted PKCS12 keystore outside Git and the local macOS Keychain. It passes the password over standard input and checks the public certificate before signing. It then verifies the actual signed APK, rejects extra or unknown signers and refuses to overwrite a version archive. A missing key or password must stop the release.

The first verified APK is `app/build/verified/1.0.24/MSRITian-v1.0.24.apk`. Each version directory contains an APK and a checksum. Archive the release APK, checksum and matching R8 mapping privately before running Gradle clean. Only distribute the production APK after release approval. No command above publishes anything.

For an independent check, use the expected digest from a trusted release record or GitHub's uploaded asset metadata. Verify against the corresponding checkout. Example for v1.0.24:

```sh
python3 tools/verify_apk.py app/build/verified/1.0.24/MSRITian-v1.0.24.apk \
  --tag v1.0.24 --previous-code 53 \
  --sha256 567b32e2a58b044dcb30e5fc6346d3334887b4d35aea982369de787a61e29ad5
```

## Backup and recovery

The production keystore is under `~/Library/Application Support/MSRITian/Signing/`. A second PKCS12 copy encrypted under an independent password is under `~/Library/Application Support/MSRITian/Recovery/` and in iCloud Drive under `MSRITian Backups/`. The Keychain entries are named **MSRITian Android Production** and **MSRITian Android Recovery**. Keep the recovery password in an independently recoverable password manager or offline safe. Access to the iCloud file alone is insufficient to restore the key.

To test the backup, build the compact unsigned release, then use its actual predecessor values. For the v1.0.24 build:

```sh
python3 tools/sign_release.py --previous-version 1.0.23 --previous-code 53 \
  --check-recovery "$HOME/Library/Mobile Documents/com~apple~CloudDocs/MSRITian Backups/MSRITian-production-backup.p12"
```

This signs a temporary APK with the backup, verifies the pinned signer and discards the result. On a replacement Mac, recover the encrypted file and separate recovery password first. Recreate the recovery Keychain item with account `dev.acadence.sessioncheck` through Keychain Access. Test it before restoring a private working copy to `Signing/production.p12` with owner-only access. The working copy must use its matching Keychain password. Re-encrypt it with a separate working password while preserving the original key and alias `msritian`. Verify the certificate again. See [Android signing](https://developer.android.com/studio/publish/app-signing) and [apksigner](https://developer.android.com/tools/apksigner).

## Update checks and rollback

Test a clean install and an update from a lower production version on an isolated ARM64 emulator. Confirm the version increases, the first-install timestamp stays the same, and the app reopens offline. Check synthetic data separately. Test the in-app installer with a published release when available. ADB installation alone does not verify download and confirmation screens.

If a check fails, leave the public release unchanged. For an already distributed defect, fix forward with a higher version and the same production key. If the key is missing, restore and verify the backup before attempting another release.

## Historical Phase 1 lint triage

Both variants report a compact widget layout difference. [Binding](app/src/main/java/dev/msritian/widget/MsritianHomeWidgetProvider.kt#L1093) writes the compact subtitle only below API 31, where the view exists. Keep physical launcher checks open. [Rich haptics](app/src/main/java/dev/msritian/ui/Notebook.kt#L211) are gated at API 34. The additional debug warning refers to the API 31 legacy transfer setup in [PortalImport](app/src/debug/java/dev/msritian/portal/PortalImport.kt#L54), called by instrumentation. Do not assume this legacy setup works on API 30.

Review the data-extraction warning on Android 11 during the privacy phase. Backup is disabled in the manifest. Seven newer-platform attributes need older-device fallback checks. ARM64 scope, target SDK and dependency updates belong in compatibility planning. Compose parameter order, KTX suggestions and unused resources are maintenance items. One unused release style is referenced by the debug share activity. No lint issues have been suppressed.
