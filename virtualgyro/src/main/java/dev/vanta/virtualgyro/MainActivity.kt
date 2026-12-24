package dev.vanta.virtualgyro

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Orientation-derived rotation estimator for devices without a physical gyroscope.
 *
 * Preferred source: Android/Samsung GEOMAGNETIC_ROTATION_VECTOR, which performs
 * the accelerometer/magnetometer fusion inside the sensor stack.
 * Fallback: timestamp-matched accelerometer + magnetometer samples. The fallback
 * processes only on a fresh magnetometer event, never reusing one magnetic sample
 * for every accelerometer event.
 *
 * This app does not create or inject a physical TYPE_GYROSCOPE sensor.
 */
class MainActivity : Activity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var geomagneticRotationSensor: Sensor? = null
    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private var activeSource = "Belum dipilih"
    private var useGeomagneticRotation = false

    private var sensorThread: HandlerThread? = null
    private var sensorHandler: Handler? = null

    // Accessed on the sensor thread unless marked volatile.
    private var gravityValues: FloatArray? = null
    private var magneticValues: FloatArray? = null
    private var gravityTimestampNs = 0L
    private var magneticTimestampNs = 0L
    private var lastFallbackAccelUsedNs = 0L

    private var previousQuaternion: Quaternion? = null
    private var previousTimestampNs = 0L
    private var lastUiTimestampNs = 0L
    private val rateHistory = Array(3) { FloatArray(RATE_MEDIAN_WINDOW) }
    private var rateHistoryCount = 0
    private var rateHistoryIndex = 0
    private val estimatedRates = FloatArray(3)
    // Hysteresis state is updated only on the sensor callback thread.
    private var motionActive = false
    private var motionCandidateSinceNs = 0L
    private var restCandidateSinceNs = 0L

    @Volatile private var hasOrientation = false
    @Volatile private var actualSampleHz = 0f
    @Volatile private var latestHeadingAccuracyDeg = Float.NaN
    @Volatile private var latestAccuracy = SensorManager.SENSOR_STATUS_UNRELIABLE

    private var latestAngles = FloatArray(3)
    private var gain = 1.0f

    @Volatile private var stillTestRunning = false
    private var stillTestStartNs = 0L
    private var stillTestStartAngles: FloatArray? = null
    private var stillTestSampleCount = 0
    private val stillTestAbsSums = DoubleArray(3)
    private val stillTestPeakAbs = FloatArray(3)
    private var stillTestLastCountdown = -1

    // Diagnostic recording is owned by the sensor thread.
    @Volatile private var diagnosticRecording = false
    private var diagnosticStartNs = 0L
    private var diagnosticRows = ArrayList<String>()
    private var diagnosticBaselineSamples = 0
    private val diagnosticBaselineAbs = DoubleArray(3)
    private val diagnosticBaselinePeak = FloatArray(3)
    private val diagnosticMotionPeak = FloatArray(3)
    private var diagnosticMotionDetected = false
    private var diagnosticLastMovingNs = 0L
    private var diagnosticStableSinceNs = 0L
    private var diagnosticMoveCandidateSinceNs = 0L
    private var diagnosticRecoveryMs = -1L
    @Volatile private var diagnosticCsv = ""

    private lateinit var sensorStatus: TextView
    private lateinit var accuracyStatus: TextView
    private lateinit var azimuthValue: TextView
    private lateinit var pitchValue: TextView
    private lateinit var rollValue: TextView
    private lateinit var xRateValue: TextView
    private lateinit var yRateValue: TextView
    private lateinit var zRateValue: TextView
    private lateinit var gainValue: TextView
    private lateinit var sensorDetails: TextView
    private lateinit var stillTestButton: Button
    private lateinit var stillTestResults: TextView
    private lateinit var diagnosticButton: Button
    private lateinit var diagnosticExportButton: Button
    private lateinit var diagnosticStatus: TextView
    private lateinit var diagnosticResults: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        geomagneticRotationSensor =
            sensorManager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        buildInterface()
        refreshSensorStatus()
    }

    override fun onResume() {
        super.onResume()
        if (sensorThread != null) return
        val thread = HandlerThread("VirtualGyroSensors").apply { start() }
        sensorThread = thread
        val handler = Handler(thread.looper)
        sensorHandler = handler

        val preferred = geomagneticRotationSensor
        useGeomagneticRotation = preferred != null &&
            sensorManager.registerListener(this, preferred, SENSOR_PERIOD_US, 0, handler)

        if (useGeomagneticRotation) {
            activeSource = preferred?.name ?: "Geomagnetic Rotation Vector"
        } else {
            activeSource = "Fallback accelerometer + magnetometer tersinkron"
            accelerometer?.let {
                sensorManager.registerListener(this, it, SENSOR_PERIOD_US, 0, handler)
            }
            magnetometer?.let {
                sensorManager.registerListener(this, it, SENSOR_PERIOD_US, 0, handler)
            }
        }
        refreshSensorStatus()
    }

    // Keep sampling through brief pauses (for example, a system overlay).
    // Tear down only when the Activity is actually stopped.
    override fun onPause() {
        super.onPause()
    }

    override fun onStop() {
        val testWasRunning = stillTestRunning
        stillTestRunning = false
        sensorHandler?.post {
            if (diagnosticRecording) finishDiagnosticRecordingInternal(
                "Rekaman otomatis diselesaikan karena aplikasi masuk latar belakang."
            )
        }
        sensorManager.unregisterListener(this)
        sensorHandler = null
        sensorThread?.quitSafely()
        sensorThread = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (testWasRunning) {
            mainHandler.post {
                stillTestButton.isEnabled = true
                stillTestButton.text = "UJI DIAM 10 DETIK"
                stillTestResults.text = "Uji dihentikan karena aplikasi masuk latar belakang."
            }
        }
        super.onStop()
    }

    @Deprecated("Deprecated in Android API, retained for compatibility with Activity result callbacks.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CSV_CREATE_REQUEST && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri == null) {
                diagnosticStatus.text = "Ekspor dibatalkan."
                return
            }
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                    it.write(diagnosticCsv)
                } ?: throw IllegalStateException("Tidak dapat membuka file tujuan.")
                diagnosticStatus.text = "CSV berhasil disimpan."
            } catch (error: Exception) {
                diagnosticStatus.text = "Gagal menyimpan CSV: ${error.message ?: "kesalahan tidak diketahui"}"
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR -> processRotationVector(event)
            Sensor.TYPE_ACCELEROMETER -> {
                gravityValues = event.values.clone()
                gravityTimestampNs = event.timestamp
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magneticValues = event.values.clone()
                magneticTimestampNs = event.timestamp
                if (!useGeomagneticRotation) processSynchronizedFallback(event.timestamp)
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor == null) return
        if (sensor.type == Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR ||
            sensor.type == Sensor.TYPE_MAGNETIC_FIELD
        ) {
            latestAccuracy = accuracy
            mainHandler.post {
                accuracyStatus.text = accuracyLabel(accuracy, latestHeadingAccuracyDeg)
            }
        }
    }

    private fun processRotationVector(event: SensorEvent) {
        if (event.values.size < 3) return

        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val w = if (event.values.size >= 4) {
            event.values[3]
        } else {
            sqrt(max(0f, 1f - x * x - y * y - z * z))
        }

        val rotationVector = floatArrayOf(x, y, z, w)
        val matrix = FloatArray(9)
        SensorManager.getRotationMatrixFromVector(matrix, rotationVector)

        latestHeadingAccuracyDeg = if (event.values.size >= 5 && event.values[4] >= 0f) {
            Math.toDegrees(event.values[4].toDouble()).toFloat()
        } else {
            Float.NaN
        }

        processOrientation(
            Quaternion(w, x, y, z).normalized(),
            matrix,
            event.timestamp
        )
    }

    /**
     * Fallback is evaluated only on a new magnetic-field event. The newest
     * accelerometer sample must be close in time; stale pairs are discarded.
     */
    private fun processSynchronizedFallback(magneticTimeNs: Long) {
        val gravity = gravityValues ?: return
        val magnetic = magneticValues ?: return
        if (gravityTimestampNs <= lastFallbackAccelUsedNs) return
        if (abs(gravityTimestampNs - magneticTimeNs) > MAX_SENSOR_PAIR_SKEW_NS) return

        val matrix = FloatArray(9)
        val inclination = FloatArray(9)
        if (!SensorManager.getRotationMatrix(matrix, inclination, gravity, magnetic)) return

        lastFallbackAccelUsedNs = gravityTimestampNs
        latestHeadingAccuracyDeg = Float.NaN
        processOrientation(matrixToQuaternion(matrix), matrix, magneticTimeNs)
    }

    private fun processOrientation(
        currentQuaternion: Quaternion,
        rotationMatrix: FloatArray,
        timestampNs: Long
    ) {
        if (timestampNs <= 0L || timestampNs <= previousTimestampNs) return

        val orientation = SensorManager.getOrientation(rotationMatrix, FloatArray(3))
        latestAngles = floatArrayOf(
            normalize360(Math.toDegrees(orientation[0].toDouble()).toFloat()),
            Math.toDegrees(orientation[1].toDouble()).toFloat(),
            Math.toDegrees(orientation[2].toDouble()).toFloat()
        )

        val previous = previousQuaternion
        if (previous != null) {
            val dt = (timestampNs - previousTimestampNs) / 1_000_000_000f
            if (dt in MIN_SAMPLE_DT_SECONDS..MAX_SAMPLE_DT_SECONDS) {
                updateSampleFrequency(dt)
                estimateAngularRates(previous, currentQuaternion, dt, timestampNs)
            } else {
                clearRateHistory()
                estimatedRates.fill(0f)
                actualSampleHz = 0f
            }
        } else {
            estimatedRates.fill(0f)
        }

        previousQuaternion = currentQuaternion
        previousTimestampNs = timestampNs
        hasOrientation = true
        captureStillTestSample(timestampNs, latestAngles)
        captureDiagnosticSample(timestampNs, latestAngles)

        if (timestampNs - lastUiTimestampNs >= UI_PERIOD_NS) {
            lastUiTimestampNs = timestampNs
            val angleCopy = latestAngles.clone()
            val rateCopy = estimatedRates.clone()
            val hzCopy = actualSampleHz
            val accuracyCopy = latestAccuracy
            val headingCopy = latestHeadingAccuracyDeg
            mainHandler.post {
                renderValues(angleCopy, rateCopy, hzCopy, accuracyCopy, headingCopy)
            }
        }
    }

    private fun updateSampleFrequency(dt: Float) {
        val instantHz = (1f / dt).coerceIn(1f, 250f)
        actualSampleHz = if (actualSampleHz <= 0f) {
            instantHz
        } else {
            actualSampleHz + (instantHz - actualSampleHz) * SAMPLE_RATE_EMA_ALPHA
        }
    }

    /**
     * Relative quaternion gives the shortest attitude change between samples.
     * A three-sample median rejects isolated spikes before a light adaptive EMA.
     */
    private fun estimateAngularRates(
        previous: Quaternion,
        current: Quaternion,
        dt: Float,
        timestampNs: Long
    ) {
        var delta = previous.conjugate() * current
        if (delta.w < 0f) delta = delta.negated()

        val vectorLength = sqrt(
            delta.x * delta.x + delta.y * delta.y + delta.z * delta.z
        )
        val raw = FloatArray(3)
        if (vectorLength >= QUATERNION_EPSILON) {
            val angleRadians = 2f * atan2(vectorLength, delta.w.coerceAtLeast(0f))
            val scale = angleRadians /
                (vectorLength * dt) * (180f / Math.PI.toFloat())
            raw[0] = delta.x * scale
            raw[1] = delta.y * scale
            raw[2] = delta.z * scale
        }

        for (axis in 0..2) {
            rateHistory[axis][rateHistoryIndex] =
                raw[axis].coerceIn(-MAX_RATE_DEG_PER_SEC, MAX_RATE_DEG_PER_SEC)
        }
        rateHistoryIndex = (rateHistoryIndex + 1) % RATE_MEDIAN_WINDOW
        rateHistoryCount = (rateHistoryCount + 1).coerceAtMost(RATE_MEDIAN_WINDOW)

        val medianRates = FloatArray(3)
        for (axis in 0..2) {
            val sorted = rateHistory[axis].copyOf(rateHistoryCount).sortedArray()
            medianRates[axis] = sorted[rateHistoryCount / 2]
        }

        val magnitude = sqrt(
            medianRates[0] * medianRates[0] +
                medianRates[1] * medianRates[1] +
                medianRates[2] * medianRates[2]
        )

        // Require sustained evidence before changing filter modes.
        if (!motionActive) {
            if (magnitude >= MOTION_ENTER_DEG_PER_SEC) {
                if (motionCandidateSinceNs == 0L) motionCandidateSinceNs = timestampNs
                if (timestampNs - motionCandidateSinceNs >= MOTION_ENTER_HOLD_NS) {
                    motionActive = true
                    restCandidateSinceNs = 0L
                }
            } else {
                motionCandidateSinceNs = 0L
            }
        } else {
            if (magnitude <= MOTION_EXIT_DEG_PER_SEC) {
                if (restCandidateSinceNs == 0L) restCandidateSinceNs = timestampNs
                if (timestampNs - restCandidateSinceNs >= MOTION_EXIT_HOLD_NS) {
                    motionActive = false
                    motionCandidateSinceNs = 0L
                }
            } else {
                restCandidateSinceNs = 0L
            }
        }

        val timeConstant = if (motionActive) MOVING_SMOOTHING_SECONDS else REST_SMOOTHING_SECONDS
        val alpha = (1f - exp(-dt / timeConstant)).coerceIn(0.01f, 1f)
        for (axis in 0..2) {
            val axisMagnitude = abs(medianRates[axis])
            val target = if (
                axisMagnitude < RATE_ZERO_THRESHOLD ||
                (!motionActive && axisMagnitude < REST_AXIS_NOISE_GATE_DEG_PER_SEC)
            ) 0f else medianRates[axis]

            estimatedRates[axis] += (target - estimatedRates[axis]) * alpha
            if (abs(estimatedRates[axis]) < RATE_DISPLAY_ZERO_THRESHOLD) estimatedRates[axis] = 0f
        }
    }

    private fun matrixToQuaternion(m: FloatArray): Quaternion {
        val m00 = m[0]; val m01 = m[1]; val m02 = m[2]
        val m10 = m[3]; val m11 = m[4]; val m12 = m[5]
        val m20 = m[6]; val m21 = m[7]; val m22 = m[8]
        val trace = m00 + m11 + m22

        val q = if (trace > 0f) {
            val s = sqrt(trace + 1f) * 2f
            Quaternion(0.25f * s, (m21 - m12) / s, (m02 - m20) / s, (m10 - m01) / s)
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            Quaternion((m21 - m12) / s, 0.25f * s, (m01 + m10) / s, (m02 + m20) / s)
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            Quaternion((m02 - m20) / s, (m01 + m10) / s, 0.25f * s, (m12 + m21) / s)
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            Quaternion((m10 - m01) / s, (m02 + m20) / s, (m12 + m21) / s, 0.25f * s)
        }
        return q.normalized()
    }

    private data class Quaternion(val w: Float, val x: Float, val y: Float, val z: Float) {
        fun conjugate() = Quaternion(w, -x, -y, -z)
        fun negated() = Quaternion(-w, -x, -y, -z)

        fun normalized(): Quaternion {
            val length = sqrt(w * w + x * x + y * y + z * z)
            if (length < QUATERNION_EPSILON) return IDENTITY
            return Quaternion(w / length, x / length, y / length, z / length)
        }

        operator fun times(other: Quaternion) = Quaternion(
            w * other.w - x * other.x - y * other.y - z * other.z,
            w * other.x + x * other.w + y * other.z - z * other.y,
            w * other.y - x * other.z + y * other.w + z * other.x,
            w * other.z + x * other.y - y * other.x + z * other.w
        )

        companion object {
            val IDENTITY = Quaternion(1f, 0f, 0f, 0f)
        }
    }

    private fun clearRateHistory() {
        rateHistory.forEach { it.fill(0f) }
        rateHistoryCount = 0
        rateHistoryIndex = 0
    }

    // Prevent Android from dimming the screen during a timed sensor capture.
    // All calls are made on the main thread.
    private fun updateKeepScreenOn() {
        if (stillTestRunning || diagnosticRecording) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun captureStillTestSample(timestampNs: Long, angles: FloatArray) {
        if (!stillTestRunning) return

        stillTestSampleCount++
        for (axis in 0..2) {
            val value = abs(estimatedRates[axis])
            stillTestAbsSums[axis] += value.toDouble()
            if (value > stillTestPeakAbs[axis]) stillTestPeakAbs[axis] = value
        }

        val elapsed = timestampNs - stillTestStartNs
        if (elapsed >= TEST_DURATION_NS) {
            finishStillTest(angles)
            return
        }

        val secondsLeft = ((TEST_DURATION_NS - elapsed + 999_999_999L) /
            1_000_000_000L).toInt().coerceAtLeast(0)
        if (secondsLeft != stillTestLastCountdown) {
            stillTestLastCountdown = secondsLeft
            mainHandler.post { stillTestButton.text = "UJI BERJALAN • $secondsLeft DETIK" }
        }
    }

    private fun startStillTest() {
        val handler = sensorHandler
        if (handler == null) {
            stillTestResults.text = "Sensor belum aktif. Buka ulang aplikasi."
            return
        }
        handler.post {
            if (!hasOrientation || previousTimestampNs == 0L) {
                mainHandler.post { stillTestResults.text = "Sensor belum siap. Tunggu pembacaan aktif." }
                return@post
            }
            stillTestAbsSums.fill(0.0)
            stillTestPeakAbs.fill(0f)
            stillTestSampleCount = 0
            stillTestStartAngles = latestAngles.clone()
            stillTestStartNs = previousTimestampNs
            stillTestLastCountdown = -1
            stillTestRunning = true
            mainHandler.post {
                stillTestButton.isEnabled = false
                stillTestButton.text = "UJI BERJALAN • 10 DETIK"
                stillTestResults.text =
                    "Letakkan ponsel di permukaan datar. Jangan disentuh atau digerakkan selama 10 detik."
                updateKeepScreenOn()
            }
        }
    }

    private fun finishStillTest(finalAngles: FloatArray) {
        val start = stillTestStartAngles
        stillTestRunning = false
        if (start == null || stillTestSampleCount == 0) {
            mainHandler.post {
                stillTestButton.isEnabled = true
                stillTestButton.text = "UJI DIAM 10 DETIK"
                stillTestResults.text = "Data uji tidak cukup. Silakan ulangi."
                updateKeepScreenOn()
            }
            return
        }

        val avgX = stillTestAbsSums[0] / stillTestSampleCount
        val avgY = stillTestAbsSums[1] / stillTestSampleCount
        val avgZ = stillTestAbsSums[2] / stillTestSampleCount
        val yawDrift = shortestAngleDelta(start[0], finalAngles[0])
        val pitchDrift = finalAngles[1] - start[1]
        val rollDrift = shortestAngleDelta(start[2], finalAngles[2])
        val result = String.format(
            Locale.US,
            "SELESAI • %d sampel • %.1f Hz\n" +
                "RATA-RATA |X| %.1f °/s • PUNCAK %.1f °/s\n" +
                "RATA-RATA |Y| %.1f °/s • PUNCAK %.1f °/s\n" +
                "RATA-RATA |Z| %.1f °/s • PUNCAK %.1f °/s\n" +
                "DRIFT: yaw %+.1f°, pitch %+.1f°, roll %+.1f°\n\n" +
                "Estimasi orientasi, bukan gyro fisik.",
            stillTestSampleCount, actualSampleHz,
            avgX, stillTestPeakAbs[0],
            avgY, stillTestPeakAbs[1],
            avgZ, stillTestPeakAbs[2],
            yawDrift, pitchDrift, rollDrift
        )
        mainHandler.post {
            stillTestButton.isEnabled = true
            stillTestButton.text = "ULANGI UJI DIAM 10 DETIK"
            stillTestResults.text = result
            updateKeepScreenOn()
        }
    }


    private fun toggleDiagnosticRecording() {
        val handler = sensorHandler
        if (handler == null) {
            diagnosticStatus.text = "Sensor belum aktif. Buka ulang aplikasi."
            return
        }
        handler.post {
            if (diagnosticRecording) {
                finishDiagnosticRecordingInternal()
            } else {
                startDiagnosticRecordingInternal()
            }
        }
    }

    private fun startDiagnosticRecordingInternal() {
        diagnosticRows = ArrayList()
        diagnosticBaselineSamples = 0
        diagnosticBaselineAbs.fill(0.0)
        diagnosticBaselinePeak.fill(0f)
        diagnosticMotionPeak.fill(0f)
        diagnosticMotionDetected = false
        diagnosticLastMovingNs = 0L
        diagnosticStableSinceNs = 0L
        diagnosticRecoveryMs = -1L
        diagnosticMoveCandidateSinceNs = 0L
        diagnosticStableSinceNs = 0L
        diagnosticStartNs = previousTimestampNs
        diagnosticCsv = ""
        diagnosticRecording = true

        mainHandler.post {
            diagnosticButton.text = "SELESAIKAN & HITUNG"
            diagnosticExportButton.isEnabled = false
            diagnosticResults.text = "Merekam. 2,5 detik pertama untuk baseline diam; lalu gerakkan HP dan berhenti selama minimal 1 detik."
            diagnosticStatus.text = "Perekaman diagnostik aktif."
            updateKeepScreenOn()
        }
    }

    private fun captureDiagnosticSample(timestampNs: Long, angles: FloatArray) {
        if (!diagnosticRecording) return
        val elapsedNs = timestampNs - diagnosticStartNs
        if (elapsedNs < 0L) return
        val rates = estimatedRates.clone()
        val magnitude = sqrt(rates[0] * rates[0] + rates[1] * rates[1] + rates[2] * rates[2])
        val elapsedMs = elapsedNs / 1_000_000L
        var phase = "WAIT_BASELINE"

        if (elapsedNs <= DIAGNOSTIC_BASELINE_NS) {
            phase = "BASELINE"
            diagnosticBaselineSamples++
            for (axis in 0..2) {
                val value = abs(rates[axis])
                diagnosticBaselineAbs[axis] += value.toDouble()
                if (value > diagnosticBaselinePeak[axis]) diagnosticBaselinePeak[axis] = value
            }
        } else if (!diagnosticMotionDetected) {
            phase = "WAIT_MOVE"
            if (magnitude >= DIAGNOSTIC_MOTION_ON_DEG_PER_SEC) {
                if (diagnosticMoveCandidateSinceNs == 0L) diagnosticMoveCandidateSinceNs = timestampNs
                if (timestampNs - diagnosticMoveCandidateSinceNs >= DIAGNOSTIC_MOTION_CONFIRM_NS) {
                    diagnosticMotionDetected = true
                    diagnosticLastMovingNs = timestampNs
                    diagnosticStableSinceNs = 0L
                    phase = "MOVING"
                }
            } else {
                diagnosticMoveCandidateSinceNs = 0L
            }
        } else {
            for (axis in 0..2) {
                val value = abs(rates[axis])
                if (value > diagnosticMotionPeak[axis]) diagnosticMotionPeak[axis] = value
            }

            if (magnitude >= DIAGNOSTIC_MOTION_OFF_DEG_PER_SEC) {
                diagnosticLastMovingNs = timestampNs
                diagnosticStableSinceNs = 0L
                diagnosticRecoveryMs = -1L
                phase = "MOVING"
            } else if (magnitude <= DIAGNOSTIC_SETTLED_DEG_PER_SEC) {
                if (diagnosticStableSinceNs == 0L) diagnosticStableSinceNs = timestampNs
                phase = "SETTLING"
                if (timestampNs - diagnosticStableSinceNs >= DIAGNOSTIC_SETTLE_HOLD_NS) {
                    diagnosticRecoveryMs =
                        (diagnosticStableSinceNs - diagnosticLastMovingNs).coerceAtLeast(0L) / 1_000_000L
                    phase = "SETTLED"
                    mainHandler.post {
                        diagnosticStatus.text = "Gerakan terdeteksi; estimasi kembali stabil."
                    }
                }
            } else {
                diagnosticStableSinceNs = 0L
                phase = if (diagnosticRecoveryMs >= 0L) "POST_SETTLE" else "SETTLING"
            }
        }

        diagnosticRows.add(
            String.format(
                Locale.US,
                "%d,%.2f,%.1f,%.1f,%.1f,%.2f,%.2f,%.2f,%s",
                elapsedMs, actualSampleHz,
                angles[0], angles[1], angles[2],
                rates[0], rates[1], rates[2], phase
            )
        )

        if (diagnosticRows.size >= DIAGNOSTIC_MAX_ROWS) {
            finishDiagnosticRecordingInternal("Batas jumlah sampel tercapai; rekaman dihentikan otomatis.")
        }
    }

    private fun finishDiagnosticRecordingInternal(message: String? = null) {
        if (!diagnosticRecording) return
        diagnosticRecording = false
        val baselineCount = diagnosticBaselineSamples.coerceAtLeast(1)
        val avgX = diagnosticBaselineAbs[0] / baselineCount
        val avgY = diagnosticBaselineAbs[1] / baselineCount
        val avgZ = diagnosticBaselineAbs[2] / baselineCount
        val rows = diagnosticRows
        diagnosticCsv = buildString {
            append("elapsed_ms,sample_hz,azimuth_deg,pitch_deg,roll_deg,rot_x_dps,rot_y_dps,rot_z_dps,phase\n")
            rows.forEach { append(it).append('\n') }
        }
        val motionText = if (!diagnosticMotionDetected) {
            "Gerakan belum terdeteksi. Ulangi dan gerakkan HP setelah baseline."
        } else if (diagnosticRecoveryMs >= 0L) {
            "Waktu kembali stabil: ${diagnosticRecoveryMs} ms setelah gerakan terakhir."
        } else {
            "Kondisi stabil belum tercapai. Tahan HP diam lebih lama sebelum selesai."
        }
        val summary = String.format(
            Locale.US,
            "SAMPEL: %d • FREKUENSI AKHIR: %.1f Hz\n" +
                "BASELINE DIAM |X| %.2f • PUNCAK %.1f °/s\n" +
                "BASELINE DIAM |Y| %.2f • PUNCAK %.1f °/s\n" +
                "BASELINE DIAM |Z| %.2f • PUNCAK %.1f °/s\n" +
                "PUNCAK SAAT GERAK X/Y/Z: %.1f / %.1f / %.1f °/s\n" +
                "%s\n" +
                "CSV berisi data per sampel.",
            rows.size, actualSampleHz,
            avgX, diagnosticBaselinePeak[0],
            avgY, diagnosticBaselinePeak[1],
            avgZ, diagnosticBaselinePeak[2],
            diagnosticMotionPeak[0], diagnosticMotionPeak[1], diagnosticMotionPeak[2],
            motionText
        )
        mainHandler.post {
            diagnosticButton.text = "MULAI REKAM DIAGNOSTIK"
            diagnosticExportButton.isEnabled = rows.isNotEmpty()
            diagnosticResults.text = summary
            diagnosticStatus.text = message ?: "Rekaman selesai."
            updateKeepScreenOn()
        }
    }

    private fun exportDiagnosticCsv() {
        if (diagnosticCsv.isBlank()) {
            diagnosticStatus.text = "Belum ada CSV. Jalankan rekaman diagnostik terlebih dahulu."
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "virtualgyro_diagnostic.csv")
        }
        try {
            startActivityForResult(intent, CSV_CREATE_REQUEST)
        } catch (error: Exception) {
            diagnosticStatus.text = "Tidak dapat membuka pemilih lokasi penyimpanan."
        }
    }

    private fun renderValues(
        angles: FloatArray,
        rates: FloatArray,
        hz: Float,
        accuracy: Int,
        headingAccuracy: Float
    ) {
        azimuthValue.text = degrees(angles[0])
        pitchValue.text = degrees(angles[1])
        rollValue.text = degrees(angles[2])
        xRateValue.text = rate(rates[0] * gain)
        yRateValue.text = rate(rates[1] * gain)
        zRateValue.text = rate(rates[2] * gain)
        sensorStatus.text = String.format(Locale.US, "PEMBACAAN AKTIF • %.1f Hz", hz)
        accuracyStatus.text = accuracyLabel(accuracy, headingAccuracy)
    }

    private fun refreshSensorStatus() {
        val primaryAvailable = geomagneticRotationSensor != null
        val fallbackAvailable = accelerometer != null && magnetometer != null
        sensorStatus.text = when {
            hasOrientation -> "PEMBACAAN AKTIF • %.1f Hz".format(Locale.US, actualSampleHz)
            primaryAvailable -> "MENUNGGU GEOMAGNETIC ROTATION VECTOR"
            fallbackAvailable -> "MENUNGGU SENSOR ACCELEROMETER + MAGNETOMETER"
            accelerometer != null -> "MAGNETOMETER TIDAK TERSEDIA"
            magnetometer != null -> "ACCELEROMETER TIDAK TERSEDIA"
            else -> "SENSOR INPUT TIDAK TERSEDIA"
        }
        accuracyStatus.text = accuracyLabel(latestAccuracy, latestHeadingAccuracyDeg)
        sensorDetails.text = buildString {
            append("Sumber utama: ")
            append(geomagneticRotationSensor?.name ?: "tidak tersedia")
            append("\nSumber aktif: ")
            append(activeSource)
            append("\nFallback: hanya memproses pasangan sampel baru dengan selisih waktu maksimal 60 ms.")
            append("\nLaju X/Y/Z dihitung dari quaternion relatif.")
            append("\nPaket ini tidak mendaftarkan TYPE_GYROSCOPE ke Android.")
        }
    }

    private fun accuracyLabel(status: Int, headingAccuracy: Float): String {
        val statusText = when (status) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "tinggi"
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "sedang"
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "rendah"
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "tidak andal"
            else -> "belum diketahui"
        }
        return if (headingAccuracy.isFinite()) {
            String.format(Locale.US, "Status: %s • Akurasi arah: ±%.1f°", statusText, headingAccuracy)
        } else {
            "Status sensor: $statusText"
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(24))
            setBackgroundColor(Color.rgb(7, 7, 7))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)

        root.addView(text("VIRTUAL GYROSCOPE", 12, Color.LTGRAY, true))
        root.addView(text("A16 / SENSOR LAB", 25, Color.WHITE, true).apply {
            setPadding(0, dp(7), 0, dp(6))
        })
        root.addView(text(
            "Synchronized orientation source • adaptive low-latency estimator",
            13, Color.rgb(170, 170, 170), false
        ))
        root.addView(space(18))

        val statusCard = card()
        sensorStatus = text("MEMERIKSA SENSOR", 14, Color.WHITE, true)
        accuracyStatus = text("Memeriksa akurasi sensor...", 12, Color.LTGRAY, false)
        statusCard.addView(sensorStatus)
        statusCard.addView(space(7))
        statusCard.addView(accuracyStatus)
        root.addView(statusCard)

        root.addView(sectionTitle("ORIENTASI PERANGKAT"))
        val angleCard = card()
        azimuthValue = addMetric(angleCard, "AZIMUTH / YAW", "—")
        pitchValue = addMetric(angleCard, "PITCH", "—")
        rollValue = addMetric(angleCard, "ROLL", "—")
        root.addView(angleCard)

        root.addView(sectionTitle("LAJU ROTASI ESTIMASI • SUMBU LOKAL"))
        val rateCard = card()
        xRateValue = addMetric(rateCard, "ROT X EST.", "— °/s")
        yRateValue = addMetric(rateCard, "ROT Y EST.", "— °/s")
        zRateValue = addMetric(rateCard, "ROT Z EST.", "— °/s")
        root.addView(rateCard)

        root.addView(sectionTitle("UJI DIAM 10 DETIK"))
        val testCard = card()
        testCard.addView(text(
            "Letakkan ponsel di permukaan datar dan jangan disentuh selama pengujian.",
            12, Color.LTGRAY, false
        ))
        stillTestButton = Button(this).apply {
            text = "UJI DIAM 10 DETIK"
            isAllCaps = false
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            setOnClickListener { startStillTest() }
        }
        testCard.addView(stillTestButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(10) })
        stillTestResults = text(
            "Hasil pengujian akan muncul di sini.",
            12, Color.rgb(210, 210, 210), false
        ).apply { setPadding(0, dp(12), 0, 0) }
        testCard.addView(stillTestResults)
        root.addView(testCard)

        root.addView(sectionTitle("LOG DIAGNOSTIK GERAKAN"))
        val diagnosticCard = card()
        diagnosticCard.addView(text(
            "Urutan: mulai rekam → diam 2,5 detik → gerakkan HP → berhenti dan tahan diam minimal 1 detik → selesaikan. CSV menyimpan data per sampel.",
            12, Color.LTGRAY, false
        ))
        diagnosticButton = Button(this).apply {
            text = "MULAI REKAM DIAGNOSTIK"
            isAllCaps = false
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            setOnClickListener { toggleDiagnosticRecording() }
        }
        diagnosticCard.addView(diagnosticButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { topMargin = dp(10) })
        diagnosticExportButton = Button(this).apply {
            text = "EKSPOR CSV"
            isAllCaps = false
            isEnabled = false
            setOnClickListener { exportDiagnosticCsv() }
        }
        diagnosticCard.addView(diagnosticExportButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(6) })
        diagnosticStatus = text("Belum ada rekaman diagnostik.", 12, Color.LTGRAY, false)
            .apply { setPadding(0, dp(10), 0, 0) }
        diagnosticCard.addView(diagnosticStatus)
        diagnosticResults = text("Ringkasan hasil akan muncul setelah rekaman dihentikan.", 12, Color.rgb(210, 210, 210), false)
            .apply { setPadding(0, dp(8), 0, 0) }
        diagnosticCard.addView(diagnosticResults)
        root.addView(diagnosticCard)

        root.addView(sectionTitle("GAIN TAMPILAN"))
        val gainCard = card()
        gainValue = text("Gain tampilan: 1.00x", 13, Color.WHITE, true)
        gainCard.addView(gainValue)
        val seek = SeekBar(this).apply {
            max = 150
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    gain = 0.5f + value / 100f
                    gainValue.text = String.format(Locale.US, "Gain tampilan: %.2fx", gain)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
        gainCard.addView(seek)
        root.addView(gainCard)

        val reset = Button(this).apply {
            text = "RESET ESTIMASI"
            isAllCaps = false
            setTextColor(Color.BLACK)
            setBackgroundColor(Color.WHITE)
            setOnClickListener {
                sensorHandler?.post {
                    previousQuaternion = null
                    previousTimestampNs = 0L
                    actualSampleHz = 0f
                    estimatedRates.fill(0f)
                    motionActive = false
                    motionCandidateSinceNs = 0L
                    restCandidateSinceNs = 0L
                    clearRateHistory()
                    mainHandler.post {
                        xRateValue.text = "0.0 °/s"
                        yRateValue.text = "0.0 °/s"
                        zRateValue.text = "0.0 °/s"
                    }
                }
            }
        }
        root.addView(reset, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(50)
        ).apply { topMargin = dp(18) })

        root.addView(sectionTitle("DETAIL SENSOR"))
        val detailCard = card()
        sensorDetails = text("Memeriksa sensor...", 12, Color.LTGRAY, false)
        detailCard.addView(sensorDetails)
        root.addView(detailCard)

        root.addView(space(18))
        root.addView(text(
            "CATATAN TEKNIS\n" +
                "Versi ini memakai Samsung Geomagnetic Rotation Vector bila tersedia. " +
                "Fallback memasangkan sampel accelerometer dan magnetometer berdasarkan " +
                "timestamp agar data magnetometer lama tidak dipakai berulang. Median " +
                "9 sampel dan histeresis menekan lonjakan singkat; filter lebih cepat " +
                "setelah gerakan terkonfirmasi dan lebih halus saat diam. Ini tetap estimasi orientasi, " +
                "bukan gyro fisik. Aplikasi tidak membuat sensor sistem atau mengaktifkan PUBG.",
            12, Color.rgb(170, 170, 170), false
        ))
    }

    private fun addMetric(parent: LinearLayout, label: String, initial: String): TextView {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(7), 0, dp(7))
        }
        row.addView(text(label, 12, Color.LTGRAY, true), LinearLayout.LayoutParams(0, -2, 1f))
        val value = text(initial, 19, Color.WHITE, true).apply {
            typeface = Typeface.MONOSPACE
        }
        row.addView(value)
        parent.addView(row)
        return value
    }

    private fun sectionTitle(title: String): TextView = text(
        title, 11, Color.rgb(190, 190, 190), true
    ).apply { setPadding(2, dp(20), 0, dp(9)) }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(13), dp(15), dp(13))
        background = GradientDrawable().apply {
            setColor(Color.rgb(20, 20, 20))
            setStroke(dp(1), Color.rgb(48, 48, 48))
            cornerRadius = dp(10).toFloat()
        }
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD)
                else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private fun space(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun normalize360(value: Float): Float {
        var result = value % 360f
        if (result < 0f) result += 360f
        return result
    }

    private fun shortestAngleDelta(from: Float, to: Float): Float {
        var delta = (to - from) % 360f
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return delta
    }

    private fun degrees(value: Float): String =
        String.format(Locale.US, "%.1f°", value)

    private fun rate(value: Float): String =
        String.format(Locale.US, "%.1f °/s", value)

    companion object {
        private const val SENSOR_PERIOD_US = 10_000
        private const val UI_PERIOD_NS = 20_000_000L
        private const val TEST_DURATION_NS = 10_000_000_000L
        private const val MAX_SENSOR_PAIR_SKEW_NS = 60_000_000L
        private const val MIN_SAMPLE_DT_SECONDS = 0.001f
        private const val MAX_SAMPLE_DT_SECONDS = 0.25f
        private const val RATE_MEDIAN_WINDOW = 9
        private const val MOVING_SMOOTHING_SECONDS = 0.045f
        private const val REST_SMOOTHING_SECONDS = 0.32f
        private const val MOTION_ENTER_DEG_PER_SEC = 14.0f
        private const val MOTION_EXIT_DEG_PER_SEC = 5.5f
        private const val MOTION_ENTER_HOLD_NS = 80_000_000L
        private const val MOTION_EXIT_HOLD_NS = 280_000_000L
        private const val RATE_ZERO_THRESHOLD = 3.8f
        private const val REST_AXIS_NOISE_GATE_DEG_PER_SEC = 5.0f
        private const val RATE_DISPLAY_ZERO_THRESHOLD = 0.8f
        private const val MAX_RATE_DEG_PER_SEC = 720f
        private const val SAMPLE_RATE_EMA_ALPHA = 0.15f
        private const val QUATERNION_EPSILON = 1e-6f
        private const val CSV_CREATE_REQUEST = 4501
        private const val DIAGNOSTIC_BASELINE_NS = 2_500_000_000L
        private const val DIAGNOSTIC_MOTION_ON_DEG_PER_SEC = 12.0f
        private const val DIAGNOSTIC_MOTION_OFF_DEG_PER_SEC = 6.0f
        private const val DIAGNOSTIC_SETTLED_DEG_PER_SEC = 3.2f
        private const val DIAGNOSTIC_MOTION_CONFIRM_NS = 80_000_000L
        private const val DIAGNOSTIC_SETTLE_HOLD_NS = 650_000_000L
        private const val DIAGNOSTIC_MAX_ROWS = 15_000
    }
}
