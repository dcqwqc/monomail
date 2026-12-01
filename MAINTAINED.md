# Maintained release
Based on upstream v1.8.13. The application ID is de.qwqc.monomail so the official app and its data remain intact during acceptance. The maintained build keeps the original interface and GPL license.

## Scope
SMTP port fix from upstream PR #156. GitHub flavor only. Microsoft OAuth needs a separately registered application/signature and validated redirect configuration before it can be enabled in this distribution. Gmail uses permitted app-specific passwords. Do not copy upstream signing keys or attempt to bypass OAuth registration.

## Build and update
Use the upstream Gradle wrapper, JDK 17 and Android SDK 37. Run :core:network:testGithubDebugUnitTest and :app:assembleGithubRelease. Without configured release signing the APK is unsigned. Sign using a dedicated, protected maintenance key outside the source tree, verify the signature and artifact SHA-256, and install only after acceptance. Never delete the official package or transfer its credential store. Keep the same maintenance certificate for future updates. Never commit signing material, account credentials, mailbox data or logs. Review upstream releases and cherry-pick or retire local fixes after tests pass.

## Local signing
`scripts/sign-maintained-release.sh UNSIGNED_APK OUTPUT_APK` checks the maintained package ID, rejects debug and already signed artifacts, aligns the APK, signs with the isolated release key, verifies the certificate against its pinned SHA-256 and refuses to overwrite an existing output. The signing directory is outside Git. On Philipedia the password is protected using a user-scoped encrypted systemd credential. The host-bound credential is not a portable backup; a separately authorized recovery/backup procedure is required before relying on long-term distribution.
