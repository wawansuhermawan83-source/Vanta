package dev.vanta.virtualgyro

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Low-latency orientation and relative-rotation estimator.
 *
 * Accelerometer + magnetometer produce an orientation estimate, not a physical
 * angular-rate measurement. Quaternion differences avoid Euler-angle wrapping
 * and gimbal singularities in the rate calculation, but cannot add the motion
 * information that a real gyroscope sensor would provide.
 */
class MainActivity : Activity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private var gravityValues: FloatArray? = null
    private var magneticValues: FloatArray? = null
    private var gravityTimestampNs = 0L
    private var magneticTimestampNs = 0L

    private var previousQuaternion: Quaternion? = null
    private var previousTimestampNs = 0L
    private var lastUiTimeNs = 0L
    private val estimatedAxisRates = FloatArray(3)
    private var latestAngles = FloatArray(3)
    private var gain = 1.0f
    private var latestAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
    private var hasOrientation = false

    private var stillTestRunning = false
    private var stillTestStartNs = 0L
    private var stillTestStartAngles: FloatArray? = null
    private var stillTestSampleCount = 0
    private val stillTestAbsSums = DoubleArray(3)
    private val stillTestPeakAbs = FloatArray(3)
    private var stillTestLastCountdown = -1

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        magnetometer = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        buildInterface()
        refreshSensorStatus()
    }

    override fun onResume() {
        super.onResume()
        // 10 ms is a request, not a guarantee; Android/vendor drivers choose the actual rate.
        accelerometer?.let { sensorManager.registerListener(this, it, SENSOR_PERIOD_US, 0) }
        magnetometer?.let { sensorManager.registerListener(this, it, SENSOR_PERIOD_US, 0) }
        refreshSensorStatus()
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        if (stillTestRunning) cancelStillTest("Uji dibatalkan karena aplikasi tidak aktif.")
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> {
                gravityValues = event.values.clone()
                gravityTimestampNs = event.timestamp
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                magneticValues = event.values.clone()
                magneticTimestampNs = event.timestamp
            }
        }
        calculateOrientation()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            latestAccuracy = accuracy
            accuracyStatus.text = accuracyLabel(accuracy)
        }
    }

    private fun calculateOrientation() {
        val gravity = gravityValues ?: return
        val magnetic = magneticValues ?: return
        val rotation = FloatArray(9)
        val inclination = FloatArray(9)
        if (!SensorManager.getRotationMatrix(rotation, inclination, gravity, magnetic)) return

        val now = maxOf(gravityTimestampNs, magneticTimestampNs)
        if (now <= 0L || now <= previousTimestampNs) return

        val orientation = SensorManager.getOrientation(rotation, FloatArray(3))
        latestAngles = floatArrayOf(
            normalize360(Math.toDegrees(orientation[0].toDouble()).toFloat()),
            Math.toDegrees(orientation[1].toDouble()).toFloat(),
            Math.toDegrees(orientation[2].toDouble()).toFloat()
        )

        val currentQuaternion = matrixToQuaternion(rotation)
        val previous = previousQuaternion
        if (previous != null) {
            val dt = (now - previousTimestampNs) / 1_000_000_000f
            if (dt in MIN_SAMPLE_DT_SECONDS..MAX_SAMPLE_DT_SECONDS) {
                estimateAngularRate(previous, currentQuaternion, dt)
            } else {
                // A long gap is not interpreted as a sudden phone rotation.
                estimatedAxisRates.fill(0f)
            }
        } else {
            estimatedAxisRates.fill(0f)
        }

        previousQuaternion = currentQuaternion
        previousTimestampNs = now
        hasOrientation = true

        captureStillTestSample(now, latestAngles)

        // Refresh at up to 30 Hz. Sensor processing itself continues at its available rate.
        if (now - lastUiTimeNs >= UI_PERIOD_NS) {
            lastUiTimeNs = now
            renderValues(latestAngles.clone(), estimatedAxisRates.clone())
        }
    }

    /**
     * Relative quaternion qDelta = inverse(qPrevious) * qCurrent.
     * Its axis-angle vector is angular displacement in the phone's local frame.
     * This is still an orientation-derived estimate, not a gyro measurement.
     */
    private fun estimateAngularRate(previous: Quaternion, current: Quaternion, dt: Float) {
        var delta = previous.conjugate() * current
        // q and -q encode the same attitude. Select the shortest representation.
        if (delta.w < 0f) delta = delta.negated()

        val vectorLength = sqrt(
            delta.x * delta.x + delta.y * delta.y + delta.z * delta.z
        )
        if (vectorLength < QUATERNION_EPSILON) {
            val alpha = (1f - exp(-dt / RATE_SMOOTHING_SECONDS)).coerceIn(0.02f, 1f)
            for (i in 0..2) estimatedAxisRates[i] += (0f - estimatedAxisRates[i]) * alpha
            return
        }

        val angleRadians = 2f * atan2(vectorLength, delta.w.coerceIn(0f, 1f))
        val radiansToDegrees = 180f / Math.PI.toFloat()
        val scale = angleRadians / (vectorLength * dt) * radiansToDegrees
        val rawRates = floatArrayOf(delta.x * scale, delta.y * scale, delta.z * scale)

        // A light 45 ms low-pass limits sensor noise without the old 0.3 s lag.
        val alpha = (1f - exp(-dt / RATE_SMOOTHING_SECONDS)).coerceIn(0.02f, 1f)
        for (i in 0..2) {
            val target = rawRates[i].coerceIn(-MAX_RATE_DEG_PER_SEC, MAX_RATE_DEG_PER_SEC)
            estimatedAxisRates[i] += (target - estimatedAxisRates[i]) * alpha
            if (abs(estimatedAxisRates[i]) < RATE_ZERO_THRESHOLD) estimatedAxisRates[i] = 0f
        }
    }

    private fun matrixToQuaternion(m: FloatArray): Quaternion {
        val m00 = m[0]; val m01 = m[1]; val m02 = m[2]
        val m10 = m[3]; val m11 = m[4]; val m12 = m[5]
        val m20 = m[6]; val m21 = m[7]; val m22 = m[8]
        val trace = m00 + m11 + m22

        val q = if (trace > 0f) {
            val s = sqrt(trace + 1f) * 2f
            Quaternion(
                0.25f * s,
                (m21 - m12) / s,
                (m02 - m20) / s,
                (m10 - m01) / s
            )
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            Quaternion(
                (m21 - m12) / s,
                0.25f * s,
                (m01 + m10) / s,
                (m02 + m20) / s
            )
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            Quaternion(
                (m02 - m20) / s,
                (m01 + m10) / s,
                0.25f * s,
                (m12 + m21) / s
            )
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            Quaternion(
                (m10 - m01) / s,
                (m02 + m20) / s,
                (m12 + m21) / s,
                0.25f * s
            )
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

    private fun captureStillTestSample(now: Long, angles: FloatArray) {
        if (!stillTestRunning) return

        stillTestSampleCount++
        for (i in 0..2) {
            val value = abs(estimatedAxisRates[i])
            stillTestAbsSums[i] += value.toDouble()
            if (value > stillTestPeakAbs[i]) stillTestPeakAbs[i] = value
        }

        val elapsed = now - stillTestStartNs
        if (elapsed >= TEST_DURATION_NS) {
            finishStillTest(angles)
            return
        }

        val secondsLeft = ((TEST_DURATION_NS - elapsed + 999_999_999L) /
            1_000_000_000L).toInt().coerceAtLeast(0)
        if (secondsLeft != stillTestLastCountdown) {
            stillTestLastCountdown = secondsLeft
            stillTestButton.text = "UJI BERJALAN • $secondsLeft DETIK"
        }
    }

    private fun startStillTest() {
        if (!hasOrientation) {
            stillTestResults.text = "Sensor belum siap. Tunggu sampai pembacaan aktif."
            return
        }
        stillTestAbsSums.fill(0.0)
        stillTestPeakAbs.fill(0f)
        stillTestSampleCount = 0
        stillTestStartAngles = latestAngles.clone()
        stillTestStartNs = maxOf(gravityTimestampNs, magneticTimestampNs)
        stillTestLastCountdown = -1
        stillTestRunning = true
        stillTestButton.isEnabled = false
        stillTestButton.text = "UJI BERJALAN • 10 DETIK"
        stillTestResults.text =
            "Letakkan ponsel di permukaan datar. Jangan disentuh atau digerakkan selama 10 detik."
    }

    private fun finishStillTest(finalAngles: FloatArray) {
        val start = stillTestStartAngles
        stillTestRunning = false
        stillTestButton.isEnabled = true
        stillTestButton.text = "ULANGI UJI DIAM 10 DETIK"

        if (start == null || stillTestSampleCount == 0) {
            stillTestResults.text = "Data uji tidak cukup. Silakan ulangi."
            return
        }

        val avgX = stillTestAbsSums[0] / stillTestSampleCount
        val avgY = stillTestAbsSums[1] / stillTestSampleCount
        val avgZ = stillTestAbsSums[2] / stillTestSampleCount
        val yawDrift = shortestAngleDelta(start[0], finalAngles[0])
        val pitchDrift = finalAngles[1] - start[1]
        val rollDrift = shortestAngleDelta(start[2], finalAngles[2])

        stillTestResults.text = String.format(
            Locale.US,
            "SELESAI • %d sampel\\n" +
                "RATA-RATA |X| %.1f °/s • PUNCAK %.1f °/s\\n" +
                "RATA-RATA |Y| %.1f °/s • PUNCAK %.1f °/s\\n" +
                "RATA-RATA |Z| %.1f °/s • PUNCAK %.1f °/s\\n" +
                "DRIFT ORIENTASI: yaw %+.1f°, pitch %+.1f°, roll %+.1f°\\n\\n" +
                "Estimasi dari perubahan quaternion, bukan gyro fisik.",
            stillTestSampleCount,
            avgX, stillTestPeakAbs[0],
            avgY, stillTestPeakAbs[1],
            avgZ, stillTestPeakAbs[2],
            yawDrift, pitchDrift, rollDrift
        )
    }

    private fun cancelStillTest(message: String) {
        stillTestRunning = false
        stillTestButton.isEnabled = true
        stillTestButton.text = "UJI DIAM 10 DETIK"
        stillTestResults.text = message
    }

    private fun renderValues(angles: FloatArray, rates: FloatArray) {
        azimuthValue.text = degrees(angles[0])
        pitchValue.text = degrees(angles[1])
        rollValue.text = degrees(angles[2])
        xRateValue.text = rate(rates[0] * gain)
        yRateValue.text = rate(rates[1] * gain)
        zRateValue.text = rate(rates[2] * gain)
        sensorStatus.text = "PEMBACAAN AKTIF"
        accuracyStatus.text = accuracyLabel(latestAccuracy)
    }

    private fun refreshSensorStatus() {
        val accelOk = accelerometer != null
        val magOk = magnetometer != null
        sensorStatus.text = when {
            accelOk && magOk -> if (hasOrientation) "PEMBACAAN AKTIF" else "MENUNGGU DATA SENSOR"
            accelOk -> "MAGNETOMETER TIDAK TERSEDIA"
            magOk -> "ACCELEROMETER TIDAK TERSEDIA"
            else -> "SENSOR INPUT TIDAK TERSEDIA"
        }
        sensorDetails.text = buildString {
            append("Accelerometer: ")
            append(accelerometer?.name ?: "tidak tersedia")
            append("\\nMagnetometer: ")
            append(magnetometer?.name ?: "tidak tersedia")
            append("\\n\\nEstimasi laju dari selisih quaternion, filter 45 ms.")
            append("\\nSumbu laju X/Y/Z adalah sumbu lokal perangkat.")
            append("\\nPaket ini tidak mendaftarkan TYPE_GYROSCOPE ke Android.")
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
            "Quaternion response estimator • low-latency mode",
            13, Color.rgb(170, 170, 170), false
        ))
        root.addView(space(18))

        val statusCard = card()
        sensorStatus = text("MEMERIKSA SENSOR", 14, Color.WHITE, true)
        accuracyStatus = text("Akurasi magnetometer: belum ada data", 12, Color.LTGRAY, false)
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
                previousQuaternion = null
                previousTimestampNs = 0L
                estimatedAxisRates.fill(0f)
                xRateValue.text = "0.0 °/s"
                yRateValue.text = "0.0 °/s"
                zRateValue.text = "0.0 °/s"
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
            "CATATAN TEKNIS\\n" +
                "Orientasi diperoleh dari accelerometer + magnetometer. Laju X/Y/Z " +
                "dihitung dari perubahan quaternion dengan smoothing ringan 45 ms. " +
                "Ini menghindari diferensiasi sudut Euler untuk laju, tetapi tetap " +
                "bukan pengukuran gyro fisik. Filter lebih ringan mengurangi delay " +
                "dengan konsekuensi noise dapat lebih terlihat. Aplikasi ini tidak " +
                "membuat sensor sistem dan tidak mengaktifkan gyro PUBG.",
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
    ).apply {
        setPadding(2, dp(20), 0, dp(9))
    }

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

    private fun accuracyLabel(value: Int): String {
        val label = when (value) {
            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "tinggi"
            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "sedang"
            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> "rendah"
            SensorManager.SENSOR_STATUS_UNRELIABLE -> "tidak andal"
            else -> "belum diketahui"
        }
        return "Akurasi magnetometer: $label"
    }

    companion object {
        private const val SENSOR_PERIOD_US = 10_000
        private const val UI_PERIOD_NS = 33_000_000L
        private const val TEST_DURATION_NS = 10_000_000_000L
        private const val MIN_SAMPLE_DT_SECONDS = 0.001f
        private const val MAX_SAMPLE_DT_SECONDS = 0.25f
        private const val RATE_SMOOTHING_SECONDS = 0.045f
        private const val RATE_ZERO_THRESHOLD = 0.15f
        private const val MAX_RATE_DEG_PER_SEC = 1000f
        private const val QUATERNION_EPSILON = 1e-6f
    }
}
