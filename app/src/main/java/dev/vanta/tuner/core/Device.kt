package dev.vanta.tuner.core

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.view.WindowManager
import java.io.File
import kotlin.math.max

data class CoreFreq(val index: Int, val curMhz: Int?, val maxMhz: Int?)

data class DeviceInfo(
    val brand: String,
    val manufacturer: String,
    val model: String,
    val device: String,
    val android: String,
    val sdk: Int,
    val abi: String,
    val buildId: String,
    val ramGb: Int,
    val cores: Int,
    val isSamsung: Boolean,
    val isXiaomi: Boolean,
    val isOnePlus: Boolean,
    val isPixel: Boolean
)

data class Stats(
    val cpu: Int = 0,
    val ramUsed: Long = 0,
    val ramTotal: Long = 0,
    val storageUsed: Long = 0,
    val storageTotal: Long = 0,
    val battery: Int = 0,
    val charging: Boolean = false,
    val tempC: Float = 0f,
    val cpuTempC: Float? = null,
    val refresh: Float = 60f,
    val netDown: Long = 0,
    val netUp: Long = 0,
    val cores: List<CoreFreq> = emptyList(),
    val thermal: Int = 0,
    val uptime: Long = 0,
    val currentMa: Int = 0
)

class DeviceReader(private val context: Context) {
    private var prevTotal = 0L
    private var prevIdle = 0L
    private var prevRx = -1L
    private var prevTx = -1L
    private var prevNetTime = 0L
    private var cpuZone: String? = null
    private var zonesScanned = false

    fun info(): DeviceInfo {
        val act = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { act?.getMemoryInfo(it) }
        val brand = Build.BRAND.orEmpty().lowercase()
        val man = Build.MANUFACTURER.orEmpty().lowercase()
        return DeviceInfo(
            brand = brand,
            manufacturer = man,
            model = Build.MODEL.orEmpty().ifBlank { "Android device" },
            device = Build.DEVICE.orEmpty(),
            android = Build.VERSION.RELEASE.orEmpty(),
            sdk = Build.VERSION.SDK_INT,
            abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown",
            buildId = Build.ID.orEmpty(),
            ramGb = max(1, ((mem.totalMem / 1024L / 1024L / 1024L) + 0.5).toInt()),
            cores = Runtime.getRuntime().availableProcessors(),
            isSamsung = brand.contains("samsung") || man.contains("samsung"),
            isXiaomi = brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco") || man.contains("xiaomi"),
            isOnePlus = brand.contains("oneplus") || man.contains("oneplus") || brand.contains("oppo") || brand.contains("realme"),
            isPixel = man.contains("google")
        )
    }

    fun stats(): Stats {
        val act = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { act?.getMemoryInfo(it) }
        val stat = StatFs(Environment.getDataDirectory().path)
        val battery = battery()
        val cpu = cpuLoad()
        val net = network()
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(0)
        val pm = context.getSystemService(PowerManager::class.java)

        return Stats(
            cpu = cpu,
            ramUsed = mem.totalMem - mem.availMem,
            ramTotal = mem.totalMem,
            storageUsed = stat.totalBytes - stat.availableBytes,
            storageTotal = stat.totalBytes,
            battery = battery.first,
            charging = battery.second,
            tempC = battery.third,
            cpuTempC = cpuTemp(),
            refresh = display?.refreshRate ?: 60f,
            netDown = net.first,
            netUp = net.second,
            cores = coreFreqs(),
            thermal = if (Build.VERSION.SDK_INT >= 29) pm?.currentThermalStatus ?: 0 else 0,
            uptime = SystemClock.elapsedRealtime(),
            currentMa = (batteryManager()?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0) / 1000
        )
    }

    private fun batteryManager(): BatteryManager? = context.getSystemService(BatteryManager::class.java)

    private fun battery(): Triple<Int, Boolean, Float> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val temp = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        return Triple(pct, charging, temp)
    }

    private fun cpuLoad(): Int {
        val line = runCatching { File("/proc/stat").readLines().first { it.startsWith("cpu ") } }
            .getOrNull() ?: return 0
        val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
        if (parts.size < 4) return 0
        val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
        val total = parts.sum()
        val dTotal = total - prevTotal
        val dIdle = idle - prevIdle
        prevTotal = total
        prevIdle = idle
        if (dTotal <= 0) return 0
        return (((dTotal - dIdle) * 100.0) / dTotal).toInt().coerceIn(0, 100)
    }

    private fun coreFreqs(): List<CoreFreq> = (0 until Runtime.getRuntime().availableProcessors()).map { i ->
        val cur = readLong("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
        val max = readLong("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
            ?: readLong("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_max_freq")
        CoreFreq(
            index = i,
            curMhz = cur?.let { (it / 1000).toInt() },
            maxMhz = max?.let { (it / 1000).toInt() }
        )
    }

    private fun readLong(path: String): Long? = runCatching { File(path).readText().trim().toLong() }.getOrNull()

    private fun cpuTemp(): Float? {
        if (!zonesScanned) {
            zonesScanned = true
            runCatching {
                File("/sys/class/thermal").listFiles()?.forEach { zone ->
                    val type = runCatching { File(zone, "type").readText().trim().lowercase() }.getOrNull() ?: return@forEach
                    if (cpuZone == null && listOf("cpu", "soc", "tsens", "silver", "gold", "prime", "apc").any { type.contains(it) }) {
                        cpuZone = zone.absolutePath
                    }
                }
            }
        }
        val path = cpuZone ?: return null
        val raw = readLong("$path/temp") ?: return null
        val c = if (raw > 1000) raw / 1000f else raw.toFloat()
        return if (c in 1f..120f) c else null
    }

    private fun network(): Pair<Long, Long> {
        val rx = TrafficStats.getTotalRxBytes()
        val tx = TrafficStats.getTotalTxBytes()
        val now = SystemClock.elapsedRealtime()
        if (prevRx < 0 || now <= prevNetTime) {
            prevRx = rx
            prevTx = tx
            prevNetTime = now
            return 0L to 0L
        }
        val dt = max(1L, now - prevNetTime)
        val down = ((rx - prevRx) * 1000 / dt).coerceAtLeast(0)
        val up = ((tx - prevTx) * 1000 / dt).coerceAtLeast(0)
        prevRx = rx
        prevTx = tx
        prevNetTime = now
        return down to up
    }

    fun supportedRefreshRates(): List<Float> {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(0)
            ?: return listOf(60f)
        return runCatching {
            display.supportedModes.map { it.refreshRate }
                .filter { it in 24f..240f }
                .distinctBy { (it * 10).toInt() }
                .sorted()
        }.getOrDefault(listOf(60f))
    }

    fun displayModeIdFor(rate: Float): Int? {
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(0) ?: return null
        return runCatching {
            display.supportedModes.minByOrNull { kotlin.math.abs(it.refreshRate - rate) }?.modeId
        }.getOrNull()
    }

    fun currentSize(): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm!!.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.getRealMetrics(dm)
            (dm.widthPixels) to (dm.heightPixels)
        }
    }

    fun densityDpi(): Int = context.resources.displayMetrics.densityDpi

    fun thermalLabel(status: Int): String = when (status) {
        0 -> "NONE"
        1 -> "LIGHT"
        2 -> "MODERATE"
        3 -> "SEVERE"
        4 -> "CRITICAL"
        5 -> "EMERGENCY"
        6 -> "SHUTDOWN"
        else -> "UNKNOWN"
    }

    fun fmtBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format("%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format("%.0f MB", mb)
        val gb = mb / 1024.0
        return String.format("%.1f GB", gb)
    }

    fun fmtSpeed(bps: Long): String = when {
        bps < 1024 -> "$bps B/s"
        bps < 1024 * 1024 -> String.format("%.0f KB/s", bps / 1024.0)
        else -> String.format("%.1f MB/s", bps / 1024.0 / 1024.0)
    }
}
