# Distracted

A tamper-resistant Android app blocker built for when willpower disappears at 1 AM.

## What It Enforces

- **Real Foreground Usage Limits**: Tracks actual foreground app time via Android `UsageStatsManager` event intervals + a live 1-second foreground monitor. When Instagram hits 30 minutes, it is **done** — no 5-minute warning, no "Ignore for 15 minutes" tap.
- **Un-dismissible Full-Screen Block Overlay**: Draws a full-screen `TYPE_APPLICATION_OVERLAY` shield over restricted apps, captures Back presses and touches, and sends you straight to Home. Killing and reopening the app brings the shield right back instantaneously via the Accessibility Service.
- **Recurring Schedules (Including Overnight Windows)**: Block social media after midnight (`12:00 AM – 6:00 AM`), before noon on weekdays (`12:00 AM – 12:00 PM`, Mon–Fri), or overnight (`11:00 PM – 7:00 AM`).
- **Hard-on-Purpose Rule Changes**:
  - **Asymmetric Lock**: Adding or tightening rules applies immediately. Weakening, disabling, or deleting an active rule is locked.
  - **24-Hour Waiting Period** (configurable 12h–72h): Weakening requests enter a cooling-off queue hardened against manual clock-forward cheating using monotonic uptime (`elapsedRealtime`), with a one-tap **Cancel — Stay Strong** button.
  - **Accountability Partner PIN**: Let a trusted partner (e.g., your sister) set a salted PBKDF2-SHA256 PIN. Supports *Partner PIN or Wait* as well as *Strict Partner PIN Only* (no wait bypass), with 5-attempt lockout protection.
- **Anti-Tamper Defenses**:
  - Optional **Settings Tamper Guard** blocks Distracted's App Info (Force Stop / Uninstall), Accessibility toggle, and Android Date & Time settings while locked.
  - Optional **Uninstall Shield (Device Admin)** prevents impulsive uninstallation.
  - Auto-restarts enforcement automatically on device reboot.

## Building APKs via GitHub Actions

Every APK (debug and release) and unit test suite is built automatically in GitHub Actions via [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml):

1. Push to `main`, open a PR, or trigger **Actions → Build & Test Android APK → Run workflow**.
2. Download `Distracted-debug-apk` or `Distracted-release-apk` from the workflow run's **Artifacts** section.
3. Pushing a tag like `v1.0.0` publishes both APKs directly to a GitHub Release.

### Optional Production Release Signing

By default, CI signs release APKs with an ephemeral key so they can be sideloaded immediately for testing. For persistent production signing across updates, add these GitHub repository secrets:

- `SIGNING_KEYSTORE_BASE64` — base64-encoded `.jks`/`.keystore` file
- `SIGNING_KEYSTORE_PASSWORD`
- `SIGNING_KEY_ALIAS`
- `SIGNING_KEY_PASSWORD`
