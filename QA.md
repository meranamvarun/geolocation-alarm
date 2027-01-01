# Waybell device QA plan

## Before the trip

- Install on a physical Android device and an emulator. Record Android version, device model, app version, battery level, and whether battery saver is enabled.
- Test coordinate entry at ordinary coordinates, each latitude/longitude limit, invalid text, and a custom radius at 50 m and 50 km. Confirm the selected point and radius survive app backgrounding.
- Test place search with a known address, an ambiguous query, an unavailable geocoder, and airplane mode. Test opening a map and receiving a shared `geo:` location.
- Grant precise location and notifications, then deny each once and retry. Also grant approximate location only: verify the app explains that precise access is needed (current service startup checks fine permission).
- Start a trip, background/lock the screen, open another app, and verify the ongoing notification and cancel action. Repeat after swiping Waybell away and verify reboot ends the trip.

## Simulated train approach (emulator)

Use an Android emulator with the app installed and location enabled. In Waybell set destination coordinates to `37.421998, -122.084000` and choose a 250 m radius. Start the alarm. From a host terminal, send fixes with `adb emu geo fix <longitude> <latitude>`; wait for each GPS update. The command order is longitude then latitude.

```sh
adb emu geo fix -122.090000 37.421998
adb emu geo fix -122.087000 37.421998
adb emu geo fix -122.084000 37.421998
```

At this latitude these points are about 530 m, 265 m, and 0 m from the destination. Confirm the service reports decreasing distance and rings at arrival. For a sparse crossing, dismiss, send the first fix before rearming, wait until the app shows the starting distance, then send the second fix 10 to 30 seconds later.

```sh
adb emu geo fix -122.090000 37.421998
adb emu geo fix -122.080000 37.421998
```

For the sparse case, the second fix should cause an alert because the segment passes through the destination radius. If the emulator console is unavailable, use Android Studio Extended Controls > Location and move the pin along the same line. Record notification delay, fix interval, and whether audio/vibration starts while the screen is off. Verify only one alert occurs and dismiss stops sound and vibration.

## Power and memory measurements

Use the same device, route, radius, screen state, and test duration for each comparison. Run a 30-minute stationary control with no active trip, then a 30-minute active trip outside the geofence. Repeat with Battery Saver on. Record battery percentage before/after and keep the device unplugged; percentage is coarse, so use `dumpsys batterystats` deltas when available.

```sh
adb shell dumpsys batterystats > before.txt
# Run the 30-minute interval, then:
adb shell dumpsys batterystats > batterystats.txt
adb shell dumpsys battery
adb shell dumpsys meminfo com.waybell.app
adb shell pidof com.waybell.app
```

Record app PSS and service process state at start, 15 minutes, and 30 minutes. Repeat the meminfo check after an arrival alarm and after dismissal. Review batterystats for GPS/location time, partial wakelocks, and estimated app drain; the service should not hold a partial wakelock during ordinary tracking. Compare against the stationary control and report the absolute deltas with device/build details.

## Recovery and edge cases

- Disable GPS during an active trip, then re-enable it; confirm tracking resumes and notification status updates.
- Enable Battery Saver during an active trip and confirm location sampling continues with the slower budget; disable it and confirm the normal budget returns.
- Kill the app process with `adb shell am kill com.waybell.app` while a trip is active and verify the foreground service/notification and trip state recover. Do not use force-stop for this case because force-stop intentionally blocks service restart.
- Select a custom audio file, start an alarm, then test after reboot or storage permission changes. Verify the fallback alarm sound is used when the selected URI is unavailable.
- Test no GPS fix, inaccurate fixes, stale/noisy emulator fixes, and a destination near the dateline or high latitude. Verify there is no false repeated alert.

## Startup and place suggestions

- Start inside a 250 m radius with a GPS reading less than five seconds old. Check that the alarm starts without waiting for another GPS update. Repeat after moving outside and allowing the cached reading to expire. Verify a stale position alone cannot trigger playback.
- Repeat indoors with network location enabled. Verify the temporary network listener stops on the first accepted GPS fix, on dismissal or after 12 seconds. Check with `adb shell dumpsys location`.
- Type part of a station name, change it quickly, select the second matching address and verify the coordinates. Clear the input while a search is pending and check that old results stay hidden. Repeat offline and confirm manual coordinates still work.

## Version 1.2 release checks

- On a clean install, open Privacy before granting permissions. Check the offline text, license, back navigation, email, hosted policy and large text on a narrow display.
- Set a trip and cancel the disclosure. Verify that no permission prompt appears and no trip starts. Continue on a second attempt, deny precise access, visit Settings, and try both returning without changes and granting precise access.
- Rotate during permission requests and check for duplicate prompts or trips. Disable location services and verify recovery instructions. Deny notifications and check in-app cancellation.
- While tracking, open Privacy and return. Confirm the active destination and alert radius are visible in Waybell, and that the notification does not expose the destination label. Test after locking and unlocking on Android 16.
- Choose audio file A, then B. Verify the old read grant is released while B continues to play. Switch back to the system default and inspect persisted grants again.
