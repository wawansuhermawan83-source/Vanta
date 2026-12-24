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
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp

/**
 * Standalone orientation estimator for devices without a physical gyroscope.
 *
 * Accelerometer + magnetometer estimate orientation only. The displayed
 * degrees/second values are filtered derivatives of orientation, never a
 * physical TYPE_GYROSCOPE data stream.
 */
class MainActivity : Activity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private var gravityValues: FloatArray? = null
    private var magneticValues: FloatArray? = null

    private var filteredAngles: FloatArray? = null
    private var previousTimeNs: Long = 0L
    private var lastUiTimeNs: Long = 0L
    private val estimatedRates = FloatArray(3)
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
    private lateinit var yawRateValue: TextView
    private lateinit var pitchRateValue: TextView
    private lateinit var rollRateValue: TextView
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
        accelerometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        magnetometer?.let {
            sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
        }
        refreshSensorStatus()
    }

    override fun onPause() {
        sensorManager.unregisterListener(this)
        if (stillTestRunning) cancelStillTest("Uji dibatalkan karena aplikasi tidak aktif.")
        super.onPause()
    }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> gravityValues = event.values.clone()
            Sensor.TYPE_MAGNETIC_FIELD -> magneticValues = event.values.clone()
        }
        calculateOrientation()
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (sensor?.type == Sensor.TYPE_MAGNETIC_FIELD) {
            latestAccuracy = accuracy
            runOnUiThread { accuracyStatus.text = accuracyLabel(accuracy) }
        }
    }

    private fun calculateOrientation() {
        val gravity = gravityValues ?: return
        val magnetic = magneticValues ?: return
        val rotation = FloatArray(9)
        val inclination = FloatArray(9)
        if (!SensorManager.getRotationMatrix(rotation, inclination, gravity, magnetic)) return

        val radians = SensorManager.getOrientation(rotation, FloatArray(3))
        val rawAngles = FloatArray(3) {
            radians[it] * 180f / Math.PI.toFloat()
        }
        rawAngles[0] = normalize360(rawAngles[0])

        val now = SystemClock.elapsedRealtimeNanos()
        val previous = filteredAngles
        val filtered = FloatArray(3)

        if (previous == null || previousTimeNs == 0L) {
            for (i in 0..2) filtered[i] = rawAngles[i]
            estimatedRates.fill(0f)
        } else {
            val dt = ((now - previousTimeNs) / 1_000_000_000f).coerceIn(0.01f, 0.25f)
            for (i in 0..2) {
                val timeConstant = if (i == 0) 0.55f else 0.22f
                val angleAlpha = (1f - exp(-dt / timeConstant)).coerceIn(0.01f, 1f)
                val delta = shortestAngleDelta(previous[i], rawAngles[i])
                val nextAngle = previous[i] + delta * angleAlpha
                filtered[i] = if (i == 0) normalize360(nextAngle) else wrapAngle(nextAngle)

                var targetRate = shortestAngleDelta(previous[i], filtered[i]) / dt
                val deadband = if (i == 0) 1.8f else 0.8f
                if (abs(targetRate) < deadband) targetRate = 0f

                // Reject implausible single-sample magnetic/orientation spikes.
                targetRate = targetRate.coerceIn(-240f, 240f)
                val rateAlpha = (1f - exp(-dt / 0.32f)).coerceIn(0.01f, 1f)
                estimatedRates[i] += (targetRate - estimatedRates[i]) * rateAlpha
                if (abs(estimatedRates[i]) < 0.35f) estimatedRates[i] = 0f
            }
        }

        filteredAngles = filtered
        previousTimeNs = now
        hasOrientation = true
        captureStillTestSample(now, filtered)

        if (now - lastUiTimeNs >= 100_000_000L) {
            lastUiTimeNs = now
            val angleCopy = filtered.clone()
            val rateCopy = estimatedRates.clone()
            mainHandler.post { renderValues(angleCopy, rateCopy) }
        }
    }

    private fun captureStillTestSample(now: Long, angles: FloatArray) {
        if (!stillTestRunning) return

        stillTestSampleCount++
        for (i in 0..2) {
            val value = abs(estimatedRates[i])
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
        val current = filteredAngles
        if (!hasOrientation || current == null) {
            stillTestResults.text = "Sensor belum siap. Tunggu sampai pembacaan aktif."
            return
        }
        stillTestAbsSums.fill(0.0)
        stillTestPeakAbs.fill(0f)
        stillTestSampleCount = 0
        stillTestStartAngles = current.clone()
        stillTestStartNs = SystemClock.elapsedRealtimeNanos()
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

        val avgYaw = stillTestAbsSums[0] / stillTestSampleCount
        val avgPitch = stillTestAbsSums[1] / stillTestSampleCount
        val avgRoll = stillTestAbsSums[2] / stillTestSampleCount
        val yawDrift = shortestAngleDelta(start[0], finalAngles[0])
        val pitchDrift = shortestAngleDelta(start[1], finalAngles[1])
        val rollDrift = shortestAngleDelta(start[2], finalAngles[2])

        stillTestResults.text = String.format(
            Locale.US,
            "SELESAI • %d sampel\n" +
                "RATA-RATA |YAW|   %.1f °/s   • PUNCAK %.1f °/s\n" +
                "RATA-RATA |PITCH| %.1f °/s   • PUNCAK %.1f °/s\n" +
                "RATA-RATA |ROLL|  %.1f °/s   • PUNCAK %.1f °/s\n" +
                "PERUBAHAN SUDUT: yaw %+.1f°, pitch %+.1f°, roll %+.1f°\n\n" +
                "Ini statistik estimasi orientasi, bukan pengukuran gyro fisik.",
            stillTestSampleCount,
            avgYaw, stillTestPeakAbs[0],
            avgPitch, stillTestPeakAbs[1],
            avgRoll, stillTestPeakAbs[2],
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

        yawRateValue.text = rate(rates[0] * gain)
        pitchRateValue.text = rate(rates[1] * gain)
        rollRateValue.text = rate(rates[2] * gain)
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
            append("\nMagnetometer: ")
            append(magnetometer?.name ?: "tidak tersedia")
            append("\n\nFilter sudut melingkar + peredam laju estimasi aktif.")
            append("\nPaket ini tidak mendaftarkan TYPE_GYROSCOPE ke Android.")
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
            "Estimasi orientasi dengan filter noise untuk perangkat tanpa gyro fisik.",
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

        root.addView(sectionTitle("LAJU PUTARAN ESTIMASI"))
        val rateCard = card()
        yawRateValue = addMetric(rateCard, "YAW EST.", "— °/s")
        pitchRateValue = addMetric(rateCard, "PITCH EST.", "— °/s")
        rollRateValue = addMetric(rateCard, "ROLL EST.", "— °/s")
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
                filteredAngles = null
                previousTimeNs = 0L
                estimatedRates.fill(0f)
                yawRateValue.text = "0.0 °/s"
                pitchRateValue.text = "0.0 °/s"
                rollRateValue.text = "0.0 °/s"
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
                "Orientasi dihitung dari accelerometer dan magnetometer. Filter dapat " +
                "mengurangi noise tetapi juga menambah keterlambatan. Laju putaran " +
                "adalah turunan sudut yang sudah difilter, bukan keluaran gyroscope " +
                "fisik. Aplikasi ini tidak membuat sensor sistem, tidak mengubah " +
                "Android Sensor HAL, dan tidak mengaktifkan gyro PUBG.",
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

    private fun wrapAngle(value: Float): Float {
        var result = value % 360f
        if (result > 180f) result -= 360f
        if (result < -180f) result += 360f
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
        private const val TEST_DURATION_NS = 10_000_000_000L
    }
}
