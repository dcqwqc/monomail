# Maintained release
Based on upstream v1.8.15 (final archived upstream release, `a16fb88`). The application ID is `de.qwqc.monomail` so the official app and its data remain intact side by side. The maintained build keeps the original interface and GPL-3.0 license.

## Scope
- Upstream v1.8.15 baseline (including PRs #156-#159: SMTP port handling, IMAP inbox refresh, body download alerts, and background sync fixes).
- iCloud IMAP LOGIN fallback (`b9f3c07`) with TLS-only LOGIN compatibility and preset support.
- Persistent IMAP IDLE push monitoring (`c3cb779`, `InboxPushService` + `InboxSyncEngine`) for the GitHub flavor while preserving atomic `advanceLastKnownEmailTimestamp` deduplication.
- Per-account sender & `@domain` blocking with server-side Spam/Junk quarantine (`d5c9ab2`, PR #2): `BlockedSenderRules`, `moveToSpam`/`reportNotSpam` across IMAP/Outlook/Gmail, IMAP Junk folder matching & self-move fixes, auto-quarantine on block and sync/IDLE, filtered inbox/search/notifications, and HTML rendering hardening (12 s WebView render timeout, removed fade-alpha stall, cached-body short-circuit).
- GitHub flavor only. Microsoft OAuth needs a separately registered application/signature and validated redirect configuration before it can be enabled in this distribution. Gmail uses permitted app-specific passwords. Do not copy upstream signing keys or attempt to bypass OAuth registration.

## Build and update
Use the upstream Gradle wrapper, JDK 17 and Android SDK 37. Run `:core:network:testGithubDebugUnitTest`, `:core:data:testGithubDebugUnitTest`, and `:app:assembleGithubRelease`. Without configured release signing the APK is unsigned. Sign using a dedicated, protected maintenance key outside the source tree, verify the signature and artifact SHA-256, and install only after acceptance. Never delete the official package or transfer its credential store. Keep the same maintenance certificate for future updates. Never commit signing material, account credentials, mailbox data or logs.

## Local signing
`scripts/sign-maintained-release.sh UNSIGNED_APK OUTPUT_APK` checks the maintained package ID, rejects debug and already signed artifacts, aligns the APK, signs with the isolated release key, verifies the certificate against its pinned SHA-256 and refuses to overwrite an existing output. The script auto-detects the newest installed Android build-tools directory containing `aapt2`, `apksigner`, and `zipalign` (or uses `ANDROID_BUILD_TOOLS_DIR` if set). The signing directory is outside Git. On Philipedia the password is protected using a user-scoped encrypted systemd credential.
