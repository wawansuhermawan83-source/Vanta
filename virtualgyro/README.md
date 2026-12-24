# Virtual Gyroscope A16 — prototype 0.1.0

A standalone Android prototype for testing orientation estimation on devices that do not expose a physical gyroscope.

## What it does

- Reads the Android accelerometer and magnetic-field sensors.
- Uses Android's rotation-matrix and orientation utilities to estimate azimuth, pitch and roll.
- Calculates a smoothed derivative of those angles and displays it as an estimated rotational rate.
- Shows sensor availability and magnetometer accuracy.
- Offers a display gain control and an estimator reset button.

## Important limitation

The estimated degrees-per-second values are **not** physical gyroscope measurements. Accelerometer + magnetometer do not provide angular velocity with the same semantics, latency or accuracy as `Sensor.TYPE_GYROSCOPE`.

This app does not register a new system sensor, change Sensor HAL, inject events into other apps, or enable PUBG's gyroscope option. A normal APK cannot do those things. The prototype is only the first measurement and algorithm validation step.

## Build

From the repository root:

```bash
./gradlew :virtualgyro:assembleDebug
```

APK:

```
virtualgyro/build/outputs/apk/debug/virtualgyro-debug.apk
```

The GitHub Actions workflow `Build Virtual Gyroscope Prototype` builds and uploads this APK as an artifact.
