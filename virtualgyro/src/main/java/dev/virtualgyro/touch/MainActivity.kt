package dev.virtualgyro.touch

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences(TouchGyroAccessibilityService.PREFS, MODE_PRIVATE) }
    private lateinit var serviceStatus: TextView
    private lateinit var activeStatus: TextView
    private lateinit var targetPackage: EditText
    private lateinit var sensitivityX: TextView
    private lateinit var sensitivityY: TextView
    private lateinit var invertXButton: Button
    private lateinit var invertYButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(28))
            setBackgroundColor(Color.rgb(8, 12, 18))
        }
        val scroll = android.widget.ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        }
        setContentView(scroll)

        root.addView(label("MOTION INPUT ENGINE", 11, 0xFF9FB2C9.toInt(), true))
        root.addView(label("Virtual Gyro Touch", 28, Color.WHITE, true).apply {
            setPadding(0, dp(5), 0, dp(5))
        })
        root.addView(label(
            "Kontrol bidikan berbasis gerakan melalui Accessibility Service.",
            13, 0xFFB8C4D2.toInt(), false
        ))
        root.addView(space(18))

        val statusCard = card()
        serviceStatus = label("Memeriksa layanan…", 14, Color.WHITE, true)
        activeStatus = label("Kontrol belum aktif.", 12, 0xFFB8C4D2.toInt(), false)
        statusCard.addView(serviceStatus)
        statusCard.addView(space(7))
        statusCard.addView(activeStatus)
        root.addView(statusCard)

        root.addView(section("PENYIAPAN"))
        val setupCard = card()
        setupCard.addView(label(
            "1. Aktifkan layanan aksesibilitas aplikasi ini. 2. Kembali ke sini, aktifkan kontrol, lalu buka PUBG. Tombol kecil GYRO akan muncul sebagai pengendali saat layanan berjalan.",
            12, 0xFFD0D8E2.toInt(), false
        ))
        setupCard.addView(actionButton("BUKA PENGATURAN AKSESIBILITAS") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        })
        setupCard.addView(actionButton("AKTIFKAN KONTROL") {
            if (!isAccessibilityEnabled()) {
                Toast.makeText(this, "Aktifkan layanan aksesibilitas terlebih dahulu.", Toast.LENGTH_LONG).show()
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                prefs.edit().putBoolean(KEY_ACTIVE, true).apply()
                refreshStatus()
                Toast.makeText(this, "Kontrol siap. Buka aplikasi target.", Toast.LENGTH_SHORT).show()
            }
        })
        setupCard.addView(actionButton("MATIKAN KONTROL") {
            prefs.edit().putBoolean(KEY_ACTIVE, false).apply()
            refreshStatus()
        })
        setupCard.addView(actionButton("KALIBRASI POSISI SAAT INI") {
            sendBroadcast(Intent(TouchGyroAccessibilityService.ACTION_CALIBRATE).setPackage(packageName))
            Toast.makeText(this, "Kalibrasi dikirim ke layanan.", Toast.LENGTH_SHORT).show()
        })
        root.addView(setupCard)

        root.addView(section("TARGET APLIKASI"))
        val targetCard = card()
        targetPackage = EditText(this).apply {
            setSingleLine(true)
            textSize = 14f
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF8190A2.toInt())
            hint = "Contoh: com.tencent.igfit"
            setText(prefs.getString(KEY_TARGET_PACKAGE, DEFAULT_TARGET))
            imeOptions = EditorInfo.IME_ACTION_DONE
            setBackgroundColor(0xFF17212D.toInt())
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        targetCard.addView(targetPackage, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ))
        targetCard.addView(actionButton("SIMPAN TARGET") {
            val value = targetPackage.text.toString().trim()
            if (value.isBlank() || !value.contains(".")) {
                targetPackage.error = "Masukkan package name yang valid."
            } else {
                prefs.edit().putString(KEY_TARGET_PACKAGE, value).apply()
                Toast.makeText(this, "Target disimpan.", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(targetCard)

        root.addView(section("RESPONS DAN SENSITIVITAS"))
        val sensitivityCard = card()
        val x = prefs.getFloat(KEY_SENS_X, 14f).coerceIn(4f, 40f)
        val y = prefs.getFloat(KEY_SENS_Y, 14f).coerceIn(4f, 40f)
        sensitivityX = label("", 13, Color.WHITE, true)
        sensitivityY = label("", 13, Color.WHITE, true)
        sensitivityCard.addView(sensitivityX)
        sensitivityCard.addView(seekBar(x) { value ->
            prefs.edit().putFloat(KEY_SENS_X, value).apply()
            updateSensitivityLabels()
        })
        sensitivityCard.addView(space(8))
        sensitivityCard.addView(sensitivityY)
        sensitivityCard.addView(seekBar(y) { value ->
            prefs.edit().putFloat(KEY_SENS_Y, value).apply()
            updateSensitivityLabels()
        })
        invertXButton = actionButton("") {
            val next = !prefs.getBoolean(KEY_INVERT_X, false)
            prefs.edit().putBoolean(KEY_INVERT_X, next).apply()
            updateAxisButtons()
        }
        invertYButton = actionButton("") {
            val next = !prefs.getBoolean(KEY_INVERT_Y, true)
            prefs.edit().putBoolean(KEY_INVERT_Y, next).apply()
            updateAxisButtons()
        }
        sensitivityCard.addView(invertXButton)
        sensitivityCard.addView(invertYButton)
        root.addView(sensitivityCard)
        updateSensitivityLabels()
        updateAxisButtons()

        root.addView(space(18))
        root.addView(label(
            "CATATAN KOMPATIBILITAS\n" +
                "Aplikasi mengubah perubahan orientasi menjadi gerakan sentuh. Android mengatur pengiriman gesture melalui AccessibilityService; perilaku input bersamaan dengan sentuhan fisik harus diuji pada perangkat dan game target. Tidak ada janji nol-latensi atau kompatibilitas PUBG sebelum uji langsung.",
            12, 0xFF9BAABD.toInt(), false
        ))
    }

    private fun seekBar(initial: Float, changed: (Float) -> Unit): SeekBar {
        return SeekBar(this).apply {
            max = 360
            progress = ((initial - 4f) * 10f).toInt().coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) changed(4f + progress / 10f)
                }
                override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                override fun onStopTrackingTouch(bar: SeekBar?) = Unit
            })
        }
    }

    private fun updateSensitivityLabels() {
        val x = prefs.getFloat(KEY_SENS_X, 14f)
        val y = prefs.getFloat(KEY_SENS_Y, 14f)
        sensitivityX.text = String.format(Locale.US, "SENSITIVITAS HORIZONTAL  %.1f px/°", x)
        sensitivityY.text = String.format(Locale.US, "SENSITIVITAS VERTIKAL  %.1f px/°", y)
    }

    private fun updateAxisButtons() {
        val ix = prefs.getBoolean(KEY_INVERT_X, false)
        val iy = prefs.getBoolean(KEY_INVERT_Y, true)
        invertXButton.text = if (ix) "BALIK SUMBU HORIZONTAL: AKTIF" else "BALIK SUMBU HORIZONTAL: NONAKTIF"
        invertYButton.text = if (iy) "BALIK SUMBU VERTIKAL: AKTIF" else "BALIK SUMBU VERTIKAL: NONAKTIF"
    }

    private fun refreshStatus() {
        if (!::serviceStatus.isInitialized) return
        val enabled = isAccessibilityEnabled()
        val active = prefs.getBoolean(KEY_ACTIVE, false)
        serviceStatus.text = if (enabled) "ACCESSIBILITY SERVICE: AKTIF" else "ACCESSIBILITY SERVICE: BELUM AKTIF"
        serviceStatus.setTextColor(if (enabled) 0xFF71D6A4.toInt() else 0xFFFFC36B.toInt())
        activeStatus.text = if (active) {
            "Kontrol diaktifkan. Input hanya diproses saat aplikasi target berada di depan."
        } else {
            "Kontrol nonaktif. Aktifkan sebelum membuka aplikasi target."
        }
    }

    private fun isAccessibilityEnabled(): Boolean {
        val enabled = Settings.Secure.getString(
            contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val expected = ComponentName(this, TouchGyroAccessibilityService::class.java)
            .flattenToString()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }

    private fun section(value: String) = label(value, 11, 0xFF8FA5BE.toInt(), true).apply {
        setPadding(dp(2), dp(20), 0, dp(8))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(15), dp(14), dp(15), dp(14))
        background = GradientDrawable().apply {
            setColor(0xFF121C28.toInt())
            setStroke(dp(1), 0xFF253547.toInt())
            cornerRadius = dp(12).toFloat()
        }
    }

    private fun actionButton(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        isAllCaps = false
        textSize = 12f
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            setColor(0xFF263A50.toInt())
            cornerRadius = dp(9).toFloat()
        }
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(46)
        ).apply { topMargin = dp(8) }
    }

    private fun label(value: String, size: Int, color: Int, bold: Boolean) =
        TextView(this).apply {
            text = value
            textSize = size.toFloat()
            setTextColor(color)
            typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD)
                else Typeface.create("sans-serif", Typeface.NORMAL)
        }

    private fun space(height: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(height))
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val KEY_ACTIVE = "active"
        private const val KEY_TARGET_PACKAGE = "target_package"
        private const val KEY_SENS_X = "sensitivity_x"
        private const val KEY_SENS_Y = "sensitivity_y"
        private const val KEY_INVERT_X = "invert_x"
        private const val KEY_INVERT_Y = "invert_y"
        private const val DEFAULT_TARGET = "com.tencent.igfit"
    }
}
