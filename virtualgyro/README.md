# Virtual Gyroscope A16 — prototype 0.7.0

Orientation-derived rotation-rate estimator for devices without a physical gyroscope.

## Changes in 0.7.0

- Increases the median window to 9 samples to reject brief orientation spikes.
- Adds time-confirmed motion/rest hysteresis to prevent short magnetic disturbances from switching the estimator into fast-motion mode.
- Uses slower rest filtering and a small per-axis rest noise gate, while preserving a faster response after sustained movement is confirmed.
- Adds time confirmation to diagnostic movement detection and keeps phase changes from flipping on isolated samples.
- Keeps the display awake during timed tests and recordings; short Activity pauses do not immediately tear down sensor sampling.
- Adds a dedicated adaptive launcher icon for Virtual Gyroscope A16.

## Important limitations

The app estimates angular rates from orientation changes. It is not a physical gyroscope and does not register or inject an Android TYPE_GYROSCOPE sensor. Orientation still comes from accelerometer and magnetometer fusion, so device acceleration, magnetic interference, and the vendor sensor implementation can cause errors. Filtering reduces brief spikes but adds latency and may suppress very slow movements.

A normal non-rooted Android app cannot make PUBG's gyroscope setting appear or inject gyro values into PUBG. This app is an orientation estimator and diagnostic tool only.

## Build

GitHub Actions workflow: .github/workflows/build-virtual-gyro.yml.
