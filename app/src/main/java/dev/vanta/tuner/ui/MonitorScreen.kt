package dev.vanta.tuner.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.VantaViewModel
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MonitorScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val s = vm.stats
    val info = vm.device
    val cpu = s.cpu
    val history = vm.cpuHistory

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                "04", "MONITOR", "Live, low-overhead.",
                right = { StatusPill("1 SEC", true) }
            )
            Column(
                Modifier.fillMaxWidth().background(c.panel).border(1.dp, c.line, VantaShape).padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Mono("CPU LOAD", color = c.faint, size = 8.sp, tracking = 1.4.sp)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "$cpu",
                        color = c.fg,
                        style = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
                    )
                    Mono("%", color = c.dim, size = 9.sp, modifier = Modifier.padding(bottom = 4.dp, start = 2.dp))
                }
                Spacer(Modifier.height(6.dp))
                Canvas(Modifier.fillMaxWidth().height(104.dp)) {
                    val w = size.width
                    val h = size.height
                    val line = c.line
                    repeat(5) { i ->
                        val y = h * i / 4f
                        drawLine(line, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
                    }
                    repeat(6) { i ->
                        val x = w * i / 5f
                        drawLine(line, Offset(x, 0f), Offset(x, h), strokeWidth = 1f)
                    }
                    val values = if (history.isEmpty()) List(10) { 0f } else history.toList()
                    if (values.size > 1) {
                        val path = Path()
                        values.forEachIndexed { i, v ->
                            val x = w * i / (values.size - 1).toFloat()
                            val y = h - (v / 100f).coerceIn(0f, 1f) * h
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, c.fg, style = Stroke(width = 1.6.dp.toPx()))
                        val last = values.last()
                        drawCircle(
                            c.fg,
                            radius = 2.5.dp.toPx(),
                            center = Offset(w, h - (last / 100f).coerceIn(0f, 1f) * h)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    Mono("60s WINDOW · ${s.cpuSource.uppercase()}", color = c.faint, size = 7.sp)
                    Spacer(Modifier.weight(1f))
                    Mono("NOW · ${cpu}%", color = c.dim, size = 7.sp)
                }
            }
        }

        item {
            SectionHeader("01", "SYSTEM", "READ-ONLY")
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    StatCell("MEMORY", String.format(Locale.US, "%.1f", s.ramUsed / 1024.0 / 1024.0 / 1024.0), "GB", "OF ${String.format(Locale.US, "%.0f", s.ramTotal / 1024.0 / 1024.0 / 1024.0)} GB")
                    Hairline()
                    StatCell("BATTERY TEMP", String.format(Locale.US, "%.1f", s.tempC), "°C", "${if (s.charging) "CHARGING" else "ON BATTERY"} · ${s.currentMa} mA")
                }
                Box(Modifier.width(1.dp).height(150.dp).background(c.line))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    StatCell(
                        "THERMAL",
                        s.thermalC?.let { String.format(Locale.US, "%.1f", it) } ?: thermalLabel(s.thermal),
                        if (s.thermalC != null) "°C" else "",
                        "STATUS ${s.thermal} / 6 · ${thermalLabel(s.thermal)}"
                    )
                    Hairline()
                    StatCell("UPTIME", uptime(s.uptime), "", "SINCE LAST BOOT")
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).border(1.dp, c.line, VantaShape).padding(9.dp)) {
                    Column {
                        Mono("NETWORK", color = c.faint, size = 7.sp, tracking = 1.2.sp)
                        Spacer(Modifier.height(4.dp))
                        Mono("↓ ${fmtSpeed(s.netDown)}", color = c.fg, size = 9.sp)
                        Mono("↑ ${fmtSpeed(s.netUp)}", color = c.dim, size = 9.sp)
                    }
                }
                Box(Modifier.weight(1f).border(1.dp, c.line, VantaShape).padding(9.dp)) {
                    Column {
                        Mono("DISPLAY", color = c.faint, size = 7.sp, tracking = 1.2.sp)
                        Spacer(Modifier.height(4.dp))
                        Mono("${s.refresh.roundToInt()} Hz", color = c.fg, size = 9.sp)
                        Mono("${vm.currentSize?.first ?: 0}×${vm.currentSize?.second ?: 0}", color = c.dim, size = 9.sp)
                    }
                }
            }
        }

        item {
            SectionHeader("02", "CPU CORES", "${s.cores.size} ONLINE")
            s.cores.forEach { core ->
                Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Mono("C${core.index.toString().padStart(2, '0')}", color = c.faint, size = 8.sp, modifier = Modifier.width(34.dp))
                    Box(Modifier.weight(1f).height(3.dp).background(c.line)) {
                        val frac = if (core.maxMhz != null && core.maxMhz > 0 && core.curMhz != null) {
                            core.curMhz.toFloat() / core.maxMhz
                        } else 0f
                        Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(3.dp).background(c.fg))
                    }
                    Spacer(Modifier.width(10.dp))
                    Mono(
                        if (core.curMhz != null) "${core.curMhz} MHz" else "N/A",
                        color = c.dim, size = 8.sp, modifier = Modifier.width(72.dp)
                    )
                }
                Hairline()
            }
        }

        item {
            SectionHeader("03", "FLOATING HUD", if (vm.hudRunning) "ACTIVE" else "STOPPED")
            Panel {
                Text(
                    "A draggable overlay with CPU, RAM, battery, temperature, refresh rate and network throughput. Runs as a foreground service; long-press the panel to close.",
                    color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
                )
                Spacer(Modifier.height(12.dp))
                VantaButton(
                    if (vm.hudRunning) "STOP HUD" else "START HUD",
                    { if (vm.hudRunning) vm.stopHud() else vm.startHud() },
                    Modifier.fillMaxWidth(), filled = !vm.hudRunning, compact = true
                )
                Spacer(Modifier.height(8.dp))
                Mono("NEEDS 'DISPLAY OVER OTHER APPS' · NO ACCESSIBILITY ACCESS", color = c.faint, size = 8.sp, tracking = 0.5.sp)
            }
        }

        item {
            SectionHeader("04", "DISPLAY", "GUARDED")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VantaButton("RESOLUTION", { vm.openResolution() }, Modifier.weight(1f), filled = false, compact = true)
                VantaButton("REFRESH RATE", { vm.openRefresh() }, Modifier.weight(1f), filled = false, compact = true)
            }
            Spacer(Modifier.height(8.dp))
            Mono(
                "BOTH ACTIONS ARM A ${vm.guardSeconds}s AUTO-REVERT AND VALIDATE THE PANEL BEFORE APPLYING.",
                color = c.faint, size = 8.sp, tracking = 0.5.sp
            )
        }

        item {
            SectionHeader("05", "DEVICE", "STATIC")
            KV("MODEL", info?.model ?: "—")
            KV("BRAND", info?.brand?.uppercase() ?: "—")
            KV("ANDROID", "${info?.android ?: "—"} / SDK ${info?.sdk ?: 0}")
            KV("ABI", info?.abi ?: "—")
            KV("RAM", "${info?.ramGb ?: 0} GB")
            KV("CORES", "${info?.cores ?: 0}")
            KV("BUILD", info?.buildId ?: "—")
            KV("PRODUCT", info?.product?.takeIf { it.isNotBlank() } ?: "—")
            KV("BOARD", info?.board?.takeIf { it.isNotBlank() } ?: "—")
            KV("SOC", info?.soc ?: "—")
            KV("BOOTLOADER", info?.bootloader?.takeIf { it.isNotBlank() } ?: "—")
            KV("PATCH", info?.patch ?: "—")
            KV("PANEL", "${info?.panelWidth ?: 0}×${info?.panelHeight ?: 0} @ ${info?.densityDpi ?: 0} dpi")
            KV("TREBLE", info?.props?.get("ro.treble.enabled") ?: "—")
            KV("VNDK", info?.props?.get("ro.vndk.version") ?: "—")
            KV("ABIS", info?.abis?.joinToString(" · ") ?: "—")
            KV("SHELL", vm.shellMode.label)
        }
    }
}

private fun thermalLabel(v: Int): String = when (v) {
    0 -> "NONE"
    1 -> "LIGHT"
    2 -> "MODERATE"
    3 -> "SEVERE"
    4 -> "CRITICAL"
    5 -> "EMERGENCY"
    6 -> "SHUTDOWN"
    else -> "UNKNOWN"
}

private fun fmtSpeed(bytesPerSecond: Long): String = when {
    bytesPerSecond < 1024 -> "$bytesPerSecond B/s"
    bytesPerSecond < 1024 * 1024 -> String.format(Locale.US, "%.0f KB/s", bytesPerSecond / 1024.0)
    else -> String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1024.0 / 1024.0)
}

private fun uptime(ms: Long): String {
    val h = ms / 1000 / 3600
    val m = (ms / 1000 % 3600) / 60
    return "${h}h ${m}m"
}

