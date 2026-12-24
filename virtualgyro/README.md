# Virtual Gyroscope A16 — prototype 0.3.0

Standalone Android orientation estimator for devices without a physical gyroscope.

## Changes in 0.3.0

- Replaced the Euler-angle derivative used for rate estimation with relative quaternion rotation.
- Rate components are reported on the phone's local X/Y/Z axes to avoid suggesting they are direct Euler yaw/pitch/roll rates.
- Uses sensor event timestamps for the sampling interval.
- Requests a 10 ms sensor period (Android/vendor drivers may deliver a different rate).
- Uses a light 45 ms rate smoother instead of the previous slower filtering chain.
- Keeps orientation display, sensor accuracy, gain display control, reset, and the 10-second stillness test.
- Updates the screen at up to 30 Hz while processing every delivered sensor event.

## What it does

- Reads Android accelerometer and magnetic-field sensors.
- Uses Android's rotation matrix to estimate azimuth, pitch, and roll.
- Converts the rotation matrix to a normalized quaternion.
- Computes the relative quaternion between consecutive orientation estimates and converts its axis-angle displacement into estimated local X/Y/Z angular rates.

## Important limitations

This is still an **orientation-derived estimate**, not a physical gyroscope. Accelerometer + magnetometer do not directly measure angular velocity. Quaternion differencing avoids Euler-angle wrap and gimbal singularities in the rate calculation, but cannot recover motion information that these sensors do not observe. The magnetometer can be affected by nearby metal, magnets, speakers, and electrical interference; accelerometer-based tilt can be affected by linear acceleration.

The 45 ms smoothing is deliberately light to reduce algorithmic lag. Lower smoothing improves apparent responsiveness but can make sensor noise more visible. The 10 ms sensor period is only a request; actual delivery depends on Android and the device drivers. UI refresh is capped at approximately 30 Hz.

The app does not register a new system sensor, change Sensor HAL, inject readings into other apps, or enable PUBG's gyroscope option. A normal APK cannot do these things.

## Build

From the repository root:

```bash
./gradlew :virtualgyro:assembleDebug
```

APK:

```
virtualgyro/build/outputs/apk/debug/virtualgyro-debug.apk
```

GitHub Actions workflow **Build Virtual Gyroscope Prototype** builds and uploads the APK as an artifact.
