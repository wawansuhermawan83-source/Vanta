# Virtual Gyroscope A16 — prototype 0.5.0

Standalone Android orientation estimator for devices without a physical gyroscope.

## Changes in 0.5.0

- Adds a motion-diagnostic recorder that captures timestamped orientation, estimated local X/Y/Z rates, measured sample frequency, and processing phase per sample.
- Uses an initial 2.5-second stationary baseline to calculate average absolute noise and peak noise for each axis.
- Detects the first deliberate movement, tracks per-axis peak rates, and estimates recovery time after the final movement threshold crossing.
- Exports the full sample log as CSV using Android's system document picker. No broad storage permission is required.
- The existing 10-second stillness test remains available.

## Diagnostic procedure

1. Open **Log Diagnostik Gerakan** and press **Mulai Rekam Diagnostik**.
2. Keep the phone completely still for the first 2.5 seconds (baseline).
3. Move the phone deliberately for a few seconds.
4. Stop moving and hold it still for at least one second.
5. Press **Selesaikan & Hitung**.
6. Review baseline noise, movement peaks, and estimated return-to-stable time.
7. Press **Ekspor CSV** and save `virtualgyro_diagnostic.csv`. The CSV includes elapsed milliseconds, sample frequency, azimuth/pitch/roll, estimated local X/Y/Z rates, and a phase label for every processed sample.

Movement is detected at a vector rate magnitude of 8 degrees/second. The recovery calculation waits for the vector magnitude to remain at or below 2.5 degrees/second for 450 ms. These are diagnostic thresholds, not universal physical definitions of motion or stability.

## Sensor data path

1. Prefer the device's geomagnetic rotation-vector sensor.
2. If unavailable, pair fresh accelerometer and magnetometer samples by timestamp and discard pairs separated by more than 60 ms.
3. Convert orientation to a normalized quaternion and estimate relative local X/Y/Z rotation rates.
4. Apply a 3-sample median and adaptive smoothing.

Sensor processing runs on a background thread. The UI refreshes at up to 50 Hz.

## Important limitations

This app estimates orientation-derived rotation rates; it does **not** measure angular velocity like a physical gyroscope. The geomagnetic rotation vector is based on accelerometer + magnetometer and can be affected by magnetic interference, device acceleration, and sensor-driver update rate. A requested 10 ms sampling period is not a guarantee; Android and the device driver determine actual delivery.

The three rate values are local device X/Y/Z components, not direct yaw/pitch/roll rates. The stillness and motion tests are diagnostics, not calibration certificates or proof of accuracy against a physical gyroscope.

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
