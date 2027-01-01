# TripEngine

`app/src/main/java/com/waybell/app/TripEngine.java` is a pure Java policy object. It has no Android imports, so Android location and battery APIs stay in the application layer. The app passes location fixes into `onLocation` and schedules its next request using `Decision.nextIntervalMillis`.

## Location and trigger policy

- Reject fixes that are too old, from the future, out of coordinate range, over the configured accuracy limit, or not newer than the last accepted fix. Rejected fixes do not advance route state.
- Compute endpoint distance with the WGS84 mean Earth radius and the haversine formula.
- Trigger once when a fix is within `radiusMeters + fix.accuracyMeters`. Also test the segment between consecutive accepted fixes at most 60 seconds apart and at most 120 m/s apart in implied speed against that boundary, so a vehicle that moves across the destination between callbacks can still trigger.
- Derive speed from consecutive accepted fixes. At or above `fastTrainSpeedMetersPerSecond`, a segment crossing gets the `FAST_TRAIN_CROSSED` reason and during the last two estimated minutes the recommended interval is capped at `fastTrainIntervalMillis`.
- Return `NaN` distance/speed when a fix is rejected or no speed estimate exists.

## Sampling policy

The caller supplies normal and low battery base intervals. Low battery selects the longer budget configured by the caller. When movement speed is available, the engine aims to sample after roughly 20% of the estimated time to the geofence, clamped to the configured minimum and maximum interval, and never later than the selected base interval. Even for stationary or first fixes, remaining distance divided by 120 m/s caps the delay, down to the one-second minimum. The service requests 30 seconds far away, or 45 seconds in Battery Saver. For a fast approach within two estimated minutes, the cap is 10 seconds. All interval fields are milliseconds.

This policy only recommends timing; it does not request Android location updates or infer battery state. The app should call `setLowBattery` when its battery policy changes.

## API sketch

```java
TripEngine engine = new TripEngine(new TripEngine.Config(
    targetLat, targetLon, radiusMeters, maxAccuracyMeters, maxFixAgeMillis,
    normalIntervalMillis, lowBatteryIntervalMillis, minimumIntervalMillis,
    maximumIntervalMillis, fastTrainIntervalMillis,
    fastTrainSpeedMetersPerSecond, minimumUsefulSpeedMetersPerSecond,
    lowBattery));
TripEngine.Decision decision = engine.onLocation(
    new TripEngine.Fix(latitude, longitude, accuracyMeters, fixTimeMillis), nowMillis);
if (decision.shouldAlert) { /* deliver the one-shot trip alert */ }
scheduleNextLocation(decision.nextIntervalMillis);
```
