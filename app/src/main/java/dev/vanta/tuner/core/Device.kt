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
import kotlin.math.roundToInt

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
    val isPixel: Boolean,
    val product: String = "",
    val board: String = "",
    val hardware: String = "",
    val bootloader: String = "",
    val soc: String = "",
    val patch: String = "",
    val abis: List<String> = emptyList(),
    val props: Map<String, String> = emptyMap(),
    val panelWidth: Int = 0,
    val panelHeight: Int = 0,
    val densityDpi: Int = 0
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
    val currentMa: Int = 0,
    val thermalC: Float? = null,
    val cpuSource: String = "proc"
)

class DeviceReader(private val context: Context) {
    private var prevTotal = 0L
    private var prevIdle = 0L
    private var prevRx = -1L
    private var prevTx = -1L
    private var prevNetTime = 0L
    private var cpuZone: String? = null
    private var zonesScanned = false
    private var smoothCpu = -1f

    private val propGet: (String) -> String? by lazy {
        runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val m = cls.getDeclaredMethod("get", String::class.java)
            m.isAccessible = true
            { key: String -> runCatching { m.invoke(null, key) as? String }.getOrNull() }
        }.getOrElse { { _: String -> null } }
    }

    private val deepProps: Map<String, String> by lazy {
        val keys = listOf(
            "ro.product.name", "ro.product.board", "ro.product.cpu.abi", "ro.product.cpu.abilist",
            "ro.board.platform", "ro.hardware", "ro.hardware.chipname", "ro.soc.model", "ro.soc.manufacturer",
            "ro.bootloader", "ro.boot.hardware", "ro.boot.mode", "ro.build.type", "ro.build.tags",
            "ro.build.version.security_patch", "ro.build.version.base_os", "ro.build.display.id",
            "ro.treble.enabled", "ro.vndk.version", "persist.sys.root_status", "init.svc.adbd",
            "ro.kernel.qemu", "gsm.sim.operator.alpha", "gsm.network.type", "wifi.interface"
        )
        keys.associateWith { k -> propGet(k)?.takeIf { it.isNotBlank() } ?: "" }
            .filterValues { it.isNotEmpty() }
    }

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
            isPixel = man.contains("google"),
            product = Build.PRODUCT.orEmpty(),
            board = Build.BOARD.orEmpty(),
            hardware = deepProps["ro.hardware"] ?: Build.HARDWARE.orEmpty(),
            bootloader = deepProps["ro.bootloader"] ?: Build.BOOTLOADER.orEmpty(),
            soc = deepProps["ro.soc.model"] ?: deepProps["ro.hardware.chipname"] ?: deepProps["ro.board.platform"] ?: "unknown",
            patch = deepProps["ro.build.version.security_patch"] ?: "unknown",
            abis = Build.SUPPORTED_ABIS.toList(),
            props = deepProps,
            panelWidth = currentSize().first,
            panelHeight = currentSize().second,
            densityDpi = context.resources.displayMetrics.densityDpi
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
            currentMa = (batteryManager()?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0) / 1000,
            thermalC = cpuTemp() ?: hottestZone(),
            cpuSource = if (smoothCpu >= 0f) "smoothed /proc/stat" else "unavailable"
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
        val line = runCatching { File("/proc/stat").readLines().first { it.startsWith("cpu ") } }.getOrNull()
        val instant = if (line != null) {
            val parts = line.trim().split(Regex("\\s+")).drop(1).mapNotNull { it.toLongOrNull() }
            if (parts.size >= 4) {
                val idle = parts[3] + (parts.getOrNull(4) ?: 0L)
                val total = parts.sum()
                val dTotal = total - prevTotal
                val dIdle = idle - prevIdle
                prevTotal = total
                prevIdle = idle
                if (dTotal > 0) (((dTotal - dIdle) * 100.0) / dTotal).toInt().coerceIn(0, 100)
                else null
            } else null
        } else null
        val fallback = instant ?: runCatching {
            val load = File("/proc/loadavg").readText().trim().split(Regex("\\s+"))
                .firstOrNull()?.toFloatOrNull() ?: 0f
            (load * 100f / max(1, Runtime.getRuntime().availableProcessors())).toInt().coerceIn(0, 100)
        }.getOrDefault(0)
        // Exponential smoothing stops the readout jumping between 0 and 100
        // on a single-sample delta, which is the usual cause of a flat or
        // flickering CPU number.
        smoothCpu = if (smoothCpu < 0f) fallback.toFloat()
                    else smoothCpu * 0.62f + fallback * 0.38f
        return smoothCpu.roundToInt().coerceIn(0, 100)
    }

    private fun hottestZone(): Float? {
        val candidates = runCatching {
            File("/sys/class/thermal").listFiles().orEmpty().mapNotNull { dir ->
                readLong("${dir.absolutePath}/temp")?.let { raw ->
                    val c = if (raw > 1000) raw / 1000f else raw.toFloat()
                    if (c in 1f..120f) c else null
                }
            }
        }.getOrDefault(emptyList())
        return candidates.maxOrNull()
    }

    private fun netBytes(): Pair<Long, Long> {
        var rx = 0L
        var tx = 0L
        runCatching {
            File("/proc/net/dev").readLines().drop(2).forEach { line ->
                val parts = line.split(':')
                if (parts.size != 2 || parts[0].trim() == "lo") return@forEach
                val fields = parts[1].trim().split(Regex("\\s+"))
                if (fields.size >= 9) {
                    rx += fields[0].toLongOrNull() ?: 0L
                    tx += fields[8].toLongOrNull() ?: 0L
                }
            }
        }
        if (rx == 0L && tx == 0L) {
            rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0)
            tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0)
        }
        return rx to tx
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
        val (rx, tx) = netBytes()
        val now = SystemClock.elapsedRealtime()
        if (prevRx < 0 || now <= prevNetTime) {
            prevRx = rx
            prevTx = tx
            prevNetTime = now
            return 0L to 0L
        }
        val dt = max(1L, now - prevNetTime)
        // Bytes per second, measured over the real polling interval.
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
