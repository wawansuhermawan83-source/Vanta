package dev.virtualgyro.touch

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.Surface
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

class TouchGyroAccessibilityService : AccessibilityService(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: android.content.SharedPreferences

    private var engineThread: HandlerThread? = null
    private var engineHandler: Handler? = null
    private val mainHandler = Handler()

    private var rotationSensor: Sensor? = null
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private var gravity: FloatArray? = null
    private var magnetic: FloatArray? = null
    private var gravityTimestamp = 0L
    private var lastFallbackGravityTimestamp = 0L

    private var foregroundPackage = ""
    private var sensorRegistered = false
    private var previousAngles: FloatArray? = null
    private var previousTimestampNs = 0L

    private var overlay: TextView? = null

    // Gesture state is confined to engineThread.
    private var lastStroke: GestureDescription.StrokeDescription? = null
    private var gesturePending = false
    private var pendingDx = 0f
    private var pendingDy = 0f
    private var pointerX = 0f
    private var pointerY = 0f
    private var anchorX = 0f
    private var anchorY = 0f
    private var screenWidth = 0f
    private var screenHeight = 0f
    private var reanchoring = false
    private var cancelledCount = 0
    @Volatile private var serviceAlive = true

    private val calibrationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == ACTION_CALIBRATE) {
                engineHandler?.post {
                    previousAngles = null
                    previousTimestampNs = 0L
                    pendingDx = 0f
                    pendingDy = 0f
                    updateOverlay("GYRO CAL")
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        sensorManager = getSystemService(SENSOR_SERVICE) as SensorManager
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE)

        engineThread = HandlerThread("TouchGyroEngine").also { it.start() }
        engineHandler = Handler(engineThread!!.looper)

        val filter = IntentFilter(ACTION_CALIBRATE)
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            registerReceiver(calibrationReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(calibrationReceiver, filter)
        }

        createOverlay()
        engineHandler?.post { updateEngineState() }
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (event.eventType != android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        engineHandler?.post {
            foregroundPackage = packageName
            updateEngineState()
        }
    }

    override fun onInterrupt() {
        engineHandler?.post { stopEngine(releaseTouch = true) }
    }

    override fun onDestroy() {
        serviceAlive = false
        try { unregisterReceiver(calibrationReceiver) } catch (_: Exception) { }
        engineHandler?.post { stopEngine(releaseTouch = true) }
        mainHandler.post { removeOverlay() }
        if (::sensorManager.isInitialized) sensorManager.unregisterListener(this)
        engineThread?.quitSafely()
        engineThread = null
        engineHandler = null
        super.onDestroy()
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!isActiveForTarget()) return
        when (event.sensor.type) {
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,
            Sensor.TYPE_ROTATION_VECTOR -> {
                val matrix = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                processRotationMatrix(matrix, event.timestamp)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                gravity = event.values.clone()
                gravityTimestamp = event.timestamp
            }
            Sensor.TYPE_MAGNETIC_FIELD -> processFallback(event.timestamp, event.values)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun updateEngineState() {
        if (!serviceAlive) return
        val enabled = prefs.getBoolean(KEY_ACTIVE, false)
        val target = prefs.getString(KEY_TARGET_PACKAGE, DEFAULT_TARGET) ?: DEFAULT_TARGET
        val shouldRun = enabled && foregroundPackage == target
        if (shouldRun && !sensorRegistered) startEngine()
        if (!shouldRun && sensorRegistered) stopEngine(releaseTouch = true)
        updateOverlay(if (shouldRun) "GYRO ON" else "GYRO OFF")
    }

    private fun isActiveForTarget(): Boolean {
        if (!serviceAlive) return false
        val target = prefs.getString(KEY_TARGET_PACKAGE, DEFAULT_TARGET) ?: DEFAULT_TARGET
        return prefs.getBoolean(KEY_ACTIVE, false) && foregroundPackage == target
    }

    private fun startEngine() {
        if (sensorRegistered) return
        val handler = engineHandler ?: return
        rotationSensor = sensorManager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
            ?: sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)

        var registered = false
        rotationSensor?.let {
            registered = sensorManager.registerListener(
                this, it, SensorManager.SENSOR_DELAY_FASTEST, 0, handler
            )
        }
        if (!registered) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
            magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
            val a = accelerometer
            val m = magnetometer
            val accelRegistered = a != null &&
                sensorManager.registerListener(this, a, SensorManager.SENSOR_DELAY_FASTEST, 0, handler)
            val magneticRegistered = m != null &&
                sensorManager.registerListener(this, m, SensorManager.SENSOR_DELAY_FASTEST, 0, handler)
            registered = accelRegistered && magneticRegistered
        }
        sensorRegistered = registered
        previousAngles = null
        previousTimestampNs = 0L
        gravity = null
        lastFallbackGravityTimestamp = 0L
        pendingDx = 0f
        pendingDy = 0f
        lastStroke = null
        gesturePending = false
        cancelledCount = 0
        if (!registered) {
            sensorManager.unregisterListener(this)
            prefs.edit().putBoolean(KEY_ACTIVE, false).apply()
        }
        updateOverlay(if (registered) "GYRO ON" else "NO SENSOR")
    }

    private fun stopEngine(releaseTouch: Boolean) {
        if (!sensorRegistered && lastStroke == null) return
        if (::sensorManager.isInitialized) sensorManager.unregisterListener(this)
        sensorRegistered = false
        previousAngles = null
        previousTimestampNs = 0L
        pendingDx = 0f
        pendingDy = 0f
        gesturePending = false

        val stroke = lastStroke
        lastStroke = null
        if (releaseTouch && stroke != null && engineHandler != null) {
            try {
                val path = Path().apply { moveTo(pointerX, pointerY); lineTo(pointerX + 0.02f, pointerY) }
                val ending = stroke.continueStroke(path, 0L, GESTURE_DURATION_MS, false)
                dispatchGesture(
                    GestureDescription.Builder().addStroke(ending).build(),
                    object : GestureResultCallback() {},
                    engineHandler
                )
            } catch (_: Exception) { }
        }
        updateOverlay("GYRO OFF")
    }

    private fun processFallback(timestampNs: Long, magneticValues: FloatArray) {
        val g = gravity ?: return
        if (gravityTimestamp <= lastFallbackGravityTimestamp) return
        if (abs(gravityTimestamp - timestampNs) > MAX_PAIR_SKEW_NS) return
        val matrix = FloatArray(9)
        val inclination = FloatArray(9)
        if (!SensorManager.getRotationMatrix(matrix, inclination, g, magneticValues)) return
        lastFallbackGravityTimestamp = gravityTimestamp
        processRotationMatrix(matrix, timestampNs)
    }

    private fun processRotationMatrix(source: FloatArray, timestampNs: Long) {
        if (!isActiveForTarget() || timestampNs <= 0L) return
        val remapped = FloatArray(9)
        @Suppress("DEPRECATION")
        val rotation = try { windowManager.defaultDisplay.rotation } catch (_: Exception) { Surface.ROTATION_0 }
        val remapOk = when (rotation) {
            Surface.ROTATION_90 -> SensorManager.remapCoordinateSystem(
                source, SensorManager.AXIS_Y, SensorManager.AXIS_MINUS_X, remapped
            )
            Surface.ROTATION_180 -> SensorManager.remapCoordinateSystem(
                source, SensorManager.AXIS_MINUS_X, SensorManager.AXIS_MINUS_Y, remapped
            )
            Surface.ROTATION_270 -> SensorManager.remapCoordinateSystem(
                source, SensorManager.AXIS_MINUS_Y, SensorManager.AXIS_X, remapped
            )
            else -> {
                source.copyInto(remapped)
                true
            }
        }
        if (!remapOk) return

        val orientation = FloatArray(3)
        SensorManager.getOrientation(remapped, orientation)
        val current = floatArrayOf(orientation[0], orientation[1], orientation[2])
        val previous = previousAngles
        if (previous == null || previousTimestampNs == 0L || timestampNs <= previousTimestampNs) {
            previousAngles = current
            previousTimestampNs = timestampNs
            if (lastStroke == null && !gesturePending) startPointer()
            return
        }

        val dtNs = timestampNs - previousTimestampNs
        previousAngles = current
        previousTimestampNs = timestampNs
        if (dtNs < MIN_DT_NS || dtNs > MAX_DT_NS) return

        var deltaX = shortestAngleDelta(previous[0], current[0])
        var deltaY = current[1] - previous[1]
        if (abs(deltaX) > MAX_ANGLE_DELTA_RAD || abs(deltaY) > MAX_ANGLE_DELTA_RAD) return

        if (prefs.getBoolean(KEY_INVERT_X, false)) deltaX = -deltaX
        if (prefs.getBoolean(KEY_INVERT_Y, true)) deltaY = -deltaY

        val sx = prefs.getFloat(KEY_SENS_X, DEFAULT_SENSITIVITY)
        val sy = prefs.getFloat(KEY_SENS_Y, DEFAULT_SENSITIVITY)
        if (abs(deltaX) >= MIN_ANGLE_DELTA_RAD) pendingDx += deltaX * RAD_TO_DEG * sx
        if (abs(deltaY) >= MIN_ANGLE_DELTA_RAD) pendingDy += deltaY * RAD_TO_DEG * sy
        dispatchPendingMovement()
    }

    private fun dispatchPendingMovement() {
        if (gesturePending || !isActiveForTarget()) return
        val stroke = lastStroke
        if (stroke == null) {
            startPointer()
            return
        }
        if (abs(pendingDx) < MIN_PIXEL_DELTA && abs(pendingDy) < MIN_PIXEL_DELTA) return

        val dx = pendingDx.coerceIn(-MAX_STEP_PX, MAX_STEP_PX)
        val dy = pendingDy.coerceIn(-MAX_STEP_PX, MAX_STEP_PX)
        pendingDx -= dx
        pendingDy -= dy

        val left = screenWidth * TOUCH_LEFT_BOUND
        val right = screenWidth * TOUCH_RIGHT_BOUND
        val top = screenHeight * TOUCH_TOP_BOUND
        val bottom = screenHeight * TOUCH_BOTTOM_BOUND
        val rawX = pointerX + dx
        val rawY = pointerY + dy
        val nextX = rawX.coerceIn(left, right)
        val nextY = rawY.coerceIn(top, bottom)
        val mustReanchor = abs(rawX - nextX) > 0.5f || abs(rawY - nextY) > 0.5f

        val path = Path().apply { moveTo(pointerX, pointerY); lineTo(nextX, nextY) }
        val nextStroke = try {
            stroke.continueStroke(path, 0L, GESTURE_DURATION_MS, !mustReanchor)
        } catch (_: Exception) {
            lastStroke = null
            startPointer()
            return
        }
        gesturePending = true
        reanchoring = mustReanchor
        if (mustReanchor) {
            pendingDx = 0f
            pendingDy = 0f
        }

        val accepted = dispatchGesture(
            GestureDescription.Builder().addStroke(nextStroke).build(),
            object : GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) {
                    pointerX = nextX
                    pointerY = nextY
                    gesturePending = false
                    if (reanchoring) {
                        reanchoring = false
                        lastStroke = null
                        startPointer()
                    } else {
                        lastStroke = nextStroke
                        dispatchPendingMovement()
                    }
                }

                override fun onCancelled(description: GestureDescription?) {
                    handleCancelledGesture()
                }
            },
            engineHandler
        )
        if (!accepted) {
            gesturePending = false
            lastStroke = null
            updateOverlay("GESTURE FAIL")
        }
    }

    private fun startPointer() {
        if (gesturePending || lastStroke != null || !isActiveForTarget()) return
        refreshScreenBounds()
        anchorX = (screenWidth * TOUCH_ANCHOR_X).coerceAtLeast(1f)
        anchorY = (screenHeight * TOUCH_ANCHOR_Y).coerceAtLeast(1f)
        pointerX = anchorX
        pointerY = anchorY
        val path = Path().apply {
            moveTo(anchorX, anchorY)
            lineTo(anchorX + 0.02f, anchorY)
        }
        val initial = GestureDescription.StrokeDescription(
            path, 0L, GESTURE_DURATION_MS, true
        )
        gesturePending = true
        val accepted = dispatchGesture(
            GestureDescription.Builder().addStroke(initial).build(),
            object : GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) {
                    lastStroke = initial
                    gesturePending = false
                    updateOverlay("GYRO ON")
                    dispatchPendingMovement()
                }

                override fun onCancelled(description: GestureDescription?) {
                    handleCancelledGesture()
                }
            },
            engineHandler
        )
        if (!accepted) {
            gesturePending = false
            updateOverlay("NO INPUT")
        }
    }

    private fun handleCancelledGesture() {
        gesturePending = false
        lastStroke = null
        pendingDx = 0f
        pendingDy = 0f
        cancelledCount++
        updateOverlay("INPUT RESET")
        if (cancelledCount == 1 && isActiveForTarget()) {
            engineHandler?.postDelayed({ startPointer() }, RESTART_AFTER_CANCEL_MS)
        } else if (cancelledCount >= 2) {
            prefs.edit().putBoolean(KEY_ACTIVE, false).apply()
            updateOverlay("GYRO OFF")
        }
    }

    private fun refreshScreenBounds() {
        val metrics = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenWidth = metrics.widthPixels.toFloat()
        screenHeight = metrics.heightPixels.toFloat()
    }

    private fun shortestAngleDelta(from: Float, to: Float): Float {
        var delta = (to - from) % TWO_PI
        if (delta > Math.PI.toFloat()) delta -= TWO_PI
        if (delta < -Math.PI.toFloat()) delta += TWO_PI
        return delta
    }

    private fun createOverlay() {
        val button = TextView(this).apply {
            text = "GYRO OFF"
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(7), dp(10), dp(7))
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(0xE51B2938.toInt())
                setStroke(dp(1), 0xFF8FA5BE.toInt())
                cornerRadius = dp(18).toFloat()
            }
            setOnClickListener {
                val next = !prefs.getBoolean(KEY_ACTIVE, false)
                prefs.edit().putBoolean(KEY_ACTIVE, next).apply()
                engineHandler?.post { updateEngineState() }
            }
        }
        overlay = button
        val params = WindowManager.LayoutParams(
            dp(92),
            dp(42),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(10)
            y = dp(190)
        }
        try { windowManager.addView(button, params) } catch (_: Exception) { }
    }

    private fun removeOverlay() {
        val view = overlay ?: return
        try { windowManager.removeView(view) } catch (_: Exception) { }
        overlay = null
    }

    private fun updateOverlay(text: String) {
        mainHandler.post {
            overlay?.text = text
            overlay?.alpha = if (text == "GYRO ON") 1f else 0.78f
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val PREFS = "virtual_gyro_touch_settings"
        const val ACTION_CALIBRATE = "dev.virtualgyro.touch.CALIBRATE"

        private const val KEY_ACTIVE = "active"
        private const val KEY_TARGET_PACKAGE = "target_package"
        private const val KEY_SENS_X = "sensitivity_x"
        private const val KEY_SENS_Y = "sensitivity_y"
        private const val KEY_INVERT_X = "invert_x"
        private const val KEY_INVERT_Y = "invert_y"
        private const val DEFAULT_TARGET = "com.tencent.igfit"
        private const val DEFAULT_SENSITIVITY = 14f

        private const val MAX_PAIR_SKEW_NS = 60_000_000L
        private const val MIN_DT_NS = 1_000_000L
        private const val MAX_DT_NS = 250_000_000L
        private const val MIN_ANGLE_DELTA_RAD = 0.00026f
        private const val MAX_ANGLE_DELTA_RAD = 0.12f
        private const val RAD_TO_DEG = 180f / Math.PI.toFloat()
        private const val TWO_PI = (2.0 * Math.PI).toFloat()
        private const val MIN_PIXEL_DELTA = 0.25f
        private const val MAX_STEP_PX = 16f
        private const val GESTURE_DURATION_MS = 8L
        private const val RESTART_AFTER_CANCEL_MS = 180L
        private const val TOUCH_ANCHOR_X = 0.66f
        private const val TOUCH_ANCHOR_Y = 0.50f
        private const val TOUCH_LEFT_BOUND = 0.50f
        private const val TOUCH_RIGHT_BOUND = 0.88f
        private const val TOUCH_TOP_BOUND = 0.18f
        private const val TOUCH_BOTTOM_BOUND = 0.82f
    }
}
