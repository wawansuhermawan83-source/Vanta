# Virtual Gyroscope A16 — prototype 0.4.0

Standalone Android orientation estimator for devices without a physical gyroscope.

## Changes in 0.4.0

- Uses the Android/Samsung `TYPE_GEOMAGNETIC_ROTATION_VECTOR` as the preferred orientation source when exposed by the device.
- Falls back to accelerometer + magnetometer only when a fresh pair of samples is within 60 ms.
- The fallback computes orientation only on a new magnetometer event; it does not repeatedly reuse stale magnetic samples for every accelerometer event.
- Sensor callbacks run on a dedicated `HandlerThread`, separate from the UI thread.
- Uses sensor event timestamps for rotation-rate calculations and displays the measured sample frequency.
- Relative quaternion differencing, a three-sample median, and an adaptive low-pass filter reduce isolated spikes without applying the same heavy smoothing while moving.
- Keeps orientation display, local X/Y/Z estimated rates, display gain, reset, and the 10-second stillness test.

## Data path

1. Prefer the device's geomagnetic rotation-vector sensor, which fuses accelerometer and magnetometer data in the Android/vendor sensor stack.
2. If unavailable, pair the latest accelerometer and magnetometer samples by timestamp; discard pairs separated by more than 60 ms and process only when a new magnetometer sample arrives.
3. Convert each orientation to a normalized quaternion.
4. Calculate relative quaternion change, apply a 3-sample median, then adaptive smoothing.
5. Refresh the UI at up to 50 Hz while processing incoming sensor events on a background thread.

## Important limitations

This app estimates orientation-derived rotation rates; it does **not** measure angular velocity like a physical gyroscope. A geomagnetic rotation vector is still based on accelerometer + magnetometer and can be affected by magnetic interference, device acceleration, and the sensor driver's update rate. The requested 10 ms sampling period is not a guarantee; Android and the device driver determine the actual delivery frequency.

The three rate values are local device X/Y/Z components, not direct yaw/pitch/roll rates. Filtering reduces some noise but cannot remove all magnetic disturbance without adding latency or suppressing real movement. The 10-second stillness test is a diagnostic, not a calibration certificate.

The app does not register a new system sensor, modify Sensor HAL, inject readings into other apps, or enable PUBG's gyroscope option. A normal APK cannot do those things.

## Build

```bash
./gradlew :virtualgyro:assembleDebug
```

APK:

```
virtualgyro/build/outputs/apk/debug/virtualgyro-debug.apk
```

GitHub Actions workflow **Build Virtual Gyroscope Prototype** builds and uploads the APK as an artifact.
