**English** · [Русский](README.ru.md)

# TG WS Ram for Android

Run a local MTProto proxy for Telegram on your phone. TG WS Ram wraps [Flowseal/tg-ws-proxy](https://github.com/Flowseal/tg-ws-proxy) (MIT). It is independent of Telegram and Flowseal.

**Android 8.0+** · **arm64-v8a and x86_64** · [Releases](https://github.com/anridro/tg-ws-android/releases)

## Release status

Version **0.2.0** has been tested on Wi-Fi and mobile data. [Download the signed APK and checksums](https://github.com/anridro/tg-ws-android/releases/tag/v0.2.0). Version **0.3.0** is a test candidate until device testing and release review are complete. GitHub Actions debug artifacts are for testing only and may have incompatible signing certificates.

## Connect Telegram (0.3.0)

1. Complete the setup screen: enable TG WS Ram notifications and review battery settings for both the proxy and Telegram. Choose unrestricted background operation if your Android build offers it.
2. Start the proxy, open Telegram from the app and confirm the local proxy.
3. Send a message and a media file. A listening local port alone does not establish that Telegram is reachable.
4. Test switching networks, background delivery with the screen off and stopping and restarting the proxy.

Android exposes app notification status, the proxy's notification channel, and the system power allowlist. Telegram notifications and manufacturer-specific sleep/background restrictions require manual checks. TG WS Ram rechecks the available signals when returning from settings.

Stopping the proxy ends its separate process. Upstream fallback routes can use third-party domains. Automatic proxy startup is not implemented.

## Updates and installation safety (0.3.0)

Enabled by default, the automatic stable release check runs when opening the app, at most once per day after a successful check; turn it off or check manually under Updates. Download is user-initiated. For in-app installation the published APK needs an official build-numbered filename, GitHub's SHA-256 asset digest, the same package and a higher version code, and the pinned official signing certificate matching the installed APK. The verified APK stays in private cache and is passed to the Android system installer only on confirmation. The installer may require per-app permission to install APKs; no silent install is attempted.

Android may warn about APKs installed outside Google Play. Open source alone does not establish that a file is safe. Keep Play Protect enabled. Check the source, SHA-256 checksum and signing certificate before installing. If built-in installation is unavailable, the official release page remains available.

Earlier CI builds used temporary debug keys. Android can reject an in-place update when certificates differ. Moving to a consistently signed release may require a one-time reinstall. Uninstalling clears local app data.

## Diagnostics and feedback

The diagnostics screen displays a local port check, Android network status, available battery and notification signals and recognized Telegram variants. It does not test Telegram reachability, send telemetry, include proxy secrets, IPs of external servers, user messages, or upload logs. Preview, copy or share the report with a support contact of your choice. No GitHub account is required to share a report. Developer: [anridro](https://github.com/anridro).

## Build a debug APK

Use JDK 17, Android SDK 35, Gradle 8.9 and Python 3.11.

```bash
bash fetch-upstream.sh
gradle :app:testDebugUnitTest :app:assembleDebug
```

The upstream core is pinned to `22e3bb111c68856f873bd1514be59afadc07e605`. GitHub Actions also builds debug APKs. The signed release workflow and signing key are unchanged.

See [v0.3.0 test checklist](TESTING-0.3.0.md) before publishing.

## Troubleshooting

Inspect local logs with `adb logcat -s TgWsProxy python.stderr python.stdout`. Remove proxy secrets, private URLs and identifying details before sharing an error report.
