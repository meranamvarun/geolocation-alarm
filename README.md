# Waybell

Waybell runs one destination alarm on Android 8.0 or later. It uses native Android views, GPS and audio APIs with no third-party runtime libraries. It has no ads, analytics, embedded map or app server.

## Set an alarm

1. Type at least two characters and pause briefly to see up to five place suggestions. Tap a result and check it on a map, enter coordinates, or open a coordinate-based geo URI in Waybell. Place search uses the device geocoder and may require connectivity.
2. Select **5 km** for an early train alert, another preset, or any whole number of metres from 50 to 50,000.
3. Choose a system alarm or an audio file. Pick a locally available file for offline travel. Check the phone's alarm volume and Do Not Disturb settings.
4. Tap **Set destination alarm**, allow precise location and enable notifications for quick dismissal. If you are already inside the radius, a recent reading can trigger the alarm immediately. Otherwise wait for the first GPS distance before relying on the trip. You can lock the screen.
5. Stop the trip or dismiss the looping alarm from Waybell or the notification.

The distance is a straight line to the chosen point. A route may pass close to a station before reaching it. The app favors a slightly early alert by including the GPS accuracy estimate, limited to the smaller of 75 m and a quarter of the radius. Starting inside the radius can ring immediately. Poor GPS reception, tunnels and device power restrictions can delay or prevent an alert. Force stop and reboot end tracking.

## Resource use

At startup, Waybell checks the latest available location and briefly requests network location while GPS starts. A reading up to five seconds old can trigger an immediate alert if the entire accuracy circle falls within the radius and reported accuracy is 75 m or better. A cold GPS start may still take several seconds. Tracking starts only for an armed trip and ends when ringing begins or the trip is canceled. The service requests updates less frequently far away and as often as once per second near the boundary. Android and the GPS hardware determine actual delivery and energy cost. The app stores the active trip privately, keeps live progress in memory, and clears the trip on dismissal. The UI updates on service events. A wake lock is used for playback only.

See [architecture](ARCHITECTURE.md) and the [device test plan](QA.md). APK size measures the download, not RAM usage. Power, memory and real route accuracy still need device measurements.

## Build

Use JDK 17, Android SDK platform 36 and build tools 35.0.0. Set ANDROID_HOME or configure the SDK path in Android Studio.

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug bundleRelease
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Linux or macOS run `sh gradlew testDebugUnitTest lintDebug assembleDebug bundleRelease`. The debug APK is for testing. A distribution build needs a private release signing key.

## Version 1.2

Open **Privacy** in the header for the offline policy and MIT license. When you first arm a trip, Waybell explains ongoing location use and asks you to continue before it requests precise location. Notification access is optional. If disabled, open the app to stop the trip or dismiss the alarm.

The [standalone policy](docs/index.html) is intended for [GitHub Pages](https://meranamvarun.github.io/geolocation-alarm/). Keep the page and the in-app text in sync when data handling changes.

The debug APK is in `app/build/outputs/apk/debug/`. The Gradle release bundle in `app/build/outputs/bundle/release/` is unsigned until you supply a private upload key. See the [publishing checklist](PLAY_STORE.md).

## Signed Windows releases

From the project root, run `powershell.exe -NoProfile -ExecutionPolicy Bypass -File .\release.ps1`. It uses the local JDK 17 and Gradle cache when available. After signature verification, upload **app/build/outputs/bundle/release/Waybell-signed.aab**. Increase versionCode before each new upload.

The first upload key already exists on the original Windows machine. Keep an encrypted backup of `%LOCALAPPDATA%\Waybell\Signing\upload.p12` (alias `upload`). Save its password separately in a password manager. The password.dpapi file depends on the original Windows profile. To reveal the password locally in a private PowerShell window on that machine, run this outside recorded sessions and close the window afterward.

```powershell
$secure = Get-Content "$env:LOCALAPPDATA\Waybell\Signing\password.dpapi" | ConvertTo-SecureString
[System.Net.NetworkCredential]::new('', $secure).Password
```

On a replacement machine, restore the keystore to the same relative location and save the original password using `Read-Host -AsSecureString | ConvertFrom-SecureString | Set-Content "$env:LOCALAPPDATA\Waybell\Signing\password.dpapi" -Encoding ASCII`. Never commit signing files.