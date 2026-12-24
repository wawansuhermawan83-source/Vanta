# Virtual Gyro Touch — 0.1.0

Non-root motion-to-touch prototype for Android.

## Scope
- Reads the geomagnetic rotation vector when available, with accelerometer + magnetometer fallback.
- Converts relative orientation changes into screen-space touch movement.
- Uses Android AccessibilityService gesture dispatch with continued strokes.
- Shows a small accessibility overlay toggle.
- Restricts input to the configured foreground package (default: com.tencent.igfit).
- Exposes independent horizontal/vertical sensitivity and axis inversion.

## Setup
1. Install the APK.
2. Open the app and enable Virtual Gyro Touch Input in Android Accessibility settings.
3. Return to the app, enable the control, and launch the configured target game.
4. Use the floating GYRO control to enable or disable motion input.
5. Calibrate after holding the phone in the normal playing position.

## Latency and compatibility notes
The estimator does not add a median/smoothing queue; it processes each available orientation update and asks Android to dispatch an 8 ms continued stroke. The sensor stack, Android input scheduler, game frame pacing, and device firmware still add latency. Zero latency cannot be guaranteed.

Android's public AccessibilityService.dispatchGesture() API cancels gestures already in progress when a new gesture is dispatched. Continued strokes can preserve the injected pointer between segments, but simultaneous physical multi-touch behavior must be tested on the target firmware and game. This prototype must not be described as PUBG-compatible until that test passes.

This app does not register or inject TYPE_GYROSCOPE into Android. It converts orientation changes into synthetic touch gestures.
