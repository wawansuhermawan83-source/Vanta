# Virtual Gyroscope A16 — prototype 0.2.0

A standalone Android app for measuring how stable an accelerometer + magnetometer orientation estimate is on a device that does not expose a physical gyroscope.

## What changed in 0.2.0

- Circular angle filtering keeps azimuth continuous across the 0°/360° boundary.
- Low-pass filtering reduces short-term magnetometer and orientation noise.
- A small rate deadband suppresses tiny residual changes; implausible single-sample spikes are bounded.
- A 10-second stillness test reports average absolute estimated rates, peak estimated rates, sample count, and net angle changes.
- The gain control is explicitly a display multiplier, not sensor sensitivity.

## What it does

- Reads the Android accelerometer and magnetic-field sensors.
- Uses Android's rotation matrix and orientation utilities to estimate azimuth, pitch, and roll.
- Calculates filtered derivatives of those angles and displays them as estimated rotational rates.
- Shows sensor availability and magnetometer accuracy.

## Important limitation

Accelerometer + magnetometer estimate orientation; they do not measure true angular velocity with the same semantics, latency, or accuracy as `Sensor.TYPE_GYROSCOPE`. The estimated degrees-per-second values are **not physical gyroscope measurements**. Filtering can reduce noise but also adds delay and can suppress small or fast changes.

The 10-second test is a diagnostic of this estimator while the phone is kept still. It does not certify sensor accuracy and does not turn the phone into a physical gyroscope.

This app does not register a new system sensor, change Sensor HAL, inject events into other apps, or enable PUBG's gyroscope option. A normal APK cannot do those things. This prototype is for testing the orientation-estimation algorithm only.

## Build

From the repository root:

```bash
./gradlew :virtualgyro:assembleDebug
```

APK:

```
virtualgyro/build/outputs/apk/debug/virtualgyro-debug.apk
```

GitHub Actions workflow **Build Virtual Gyroscope Prototype** builds and uploads this APK as an artifact.
