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
import kotlin.math.PI

/**
 * Standalone orientation estimator for devices without a physical gyroscope.
 *
 * Accelerometer + magnetometer can estimate device orientation. They cannot
 * measure true angular velocity, so the displayed degrees/second values are
 * differentiated orientation estimates and must never be presented as a real
 * TYPE_GYROSCOPE sensor stream.
 */
class MainActivity : Activity(), SensorEventListener {
    private lateinit var sensorManager: SensorManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var accelerometer: Sensor? = null
    private var magnetometer: Sensor? = null
    private var gravityValues: FloatArray? = null
    private var magneticValues: FloatArray? = null

    private var previousAngles: FloatArray? = null
    private var previousTimeNs: Long = 0L
    private var lastUiTimeNs: Long = 0L
    private val estimatedRates = FloatArray(3)
    private var gain = 1.0f
    private var latestAccuracy = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
    private var hasOrientation = false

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
        if (!SensorManager.getRotationMatrix(rotation, inclination, gravity, magnetic)) {
            return
        }

        val radians = SensorManager.getOrientation(rotation, FloatArray(3))
        val angles = FloatArray(3) { (radians[it] * 180f / PI.toFloat()) }
        angles[0] = normalize360(angles[0])

        val now = SystemClock.elapsedRealtimeNanos()
        val previous = previousAngles
        if (previous != null && previousTimeNs > 0L) {
            val elapsedSeconds = ((now - previousTimeNs) / 1_000_000_000f)
                .coerceIn(0.005f, 0.5f)
            for (index in 0..2) {
                val delta = shortestAngleDelta(previous[index], angles[index])
                val rawRate = delta / elapsedSeconds
                // Smooth the derivative to make the prototype readable.
                estimatedRates[index] = estimatedRates[index] * 0.78f + rawRate * 0.22f
            }
        }
        previousAngles = angles
        previousTimeNs = now
        hasOrientation = true

        if (now - lastUiTimeNs >= 100_000_000L) {
            lastUiTimeNs = now
            val angleCopy = angles.clone()
            val rateCopy = estimatedRates.clone()
            mainHandler.post {
                renderValues(angleCopy, rateCopy)
            }
        }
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
            append("\n\nPaket ini tidak mendaftarkan TYPE_GYROSCOPE ke Android.")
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
            "Prototipe estimasi orientasi dari accelerometer + magnetometer.",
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

        root.addView(sectionTitle("SENSITIVITAS TAMPILAN"))
        val gainCard = card()
        gainValue = text("Gain: 1.00x", 13, Color.WHITE, true)
        gainCard.addView(gainValue)
        val seek = SeekBar(this).apply {
            max = 150
            progress = 50
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    gain = 0.5f + value / 100f
                    gainValue.text = String.format(Locale.US, "Gain: %.2fx", gain)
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
                previousAngles = null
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
                "Nilai orientasi dihitung dari medan gravitasi dan magnet bumi. " +
                "Laju putaran di atas hanya turunan perubahan sudut, bukan keluaran " +
                "sensor gyroscope fisik. Aplikasi ini tidak membuat sensor sistem, " +
                "tidak mengubah Android Sensor HAL, dan tidak mengaktifkan gyro PUBG.",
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
}
