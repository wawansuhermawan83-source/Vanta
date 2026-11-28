package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.AppFilter
import dev.vanta.tuner.Tab
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.TweakState
import dev.vanta.tuner.core.Tweaks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ConsoleScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val info = vm.device
    val s = vm.stats
    val applicable = Tweaks.all.filter { info == null || it.unsupportedReason(info) == null }
    val active = applicable.filter { vm.states[it.id] == TweakState.ON }
    val score = if (applicable.isEmpty()) 0 else (active.size * 100 / applicable.size)
    val ramUsed = s.ramUsed / 1024.0 / 1024.0 / 1024.0
    val ramTotal = s.ramTotal / 1024.0 / 1024.0 / 1024.0
    val freeGb = (s.storageTotal - s.storageUsed) / 1024.0 / 1024.0 / 1024.0
    val totalGb = s.storageTotal / 1024.0 / 1024.0 / 1024.0
    val maxMhz = s.cores.mapNotNull { it.maxMhz }.maxOrNull() ?: 0

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                "01",
                "CONSOLE",
                (info?.model ?: "Android device").uppercase(),
                right = { StatusPill(if (vm.shellMode == dev.vanta.tuner.core.ShellMode.NONE) "READ-ONLY" else vm.shellMode.label, vm.shellMode != dev.vanta.tuner.core.ShellMode.NONE) }
            )
            Mono(
                "${info?.android ?: "—"} · ${info?.abi ?: "—"} · ${info?.ramGb ?: 0} GB · ${info?.cores ?: 0} CORES",
                color = c.dim, size = 9.sp, tracking = 0.7.sp
            )
            Spacer(Modifier.height(6.dp))
            Mono(
                "${info?.let { Tweaks.brandLabel(it) } ?: "GENERIC"} · SDK ${info?.sdk ?: 0}",
                color = c.faint, size = 8.sp, tracking = 1.sp
            )
        }

        item {
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.panel)
                    .border(1.dp, c.line, VantaShape)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.width(104.dp)) {
                    Mono("SYSTEM SIGNAL", color = c.faint, size = 7.sp, tracking = 1.4.sp)
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            s.cpu.toString(),
                            color = c.fg,
                            style = TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Light,
                                fontSize = 26.sp,
                                letterSpacing = (-1).sp,
                                lineHeight = 26.sp
                            )
                        )
                        Mono("%", color = c.dim, size = 9.sp, modifier = Modifier.padding(bottom = 3.dp, start = 2.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Mono("${s.cores.size} CORES · ${s.refresh.roundToInt()} HZ", color = c.faint, size = 7.sp, tracking = 0.8.sp)
                }
                Spacer(Modifier.width(10.dp))
                SignalTrace(
                    modifier = Modifier.weight(1f).height(50.dp),
                    phase = (s.cpu / 100f) * 2.4f
                )
            }
        }

        item {
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.panel)
                    .border(1.dp, c.line, VantaShape)
                    .padding(14.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Column(Modifier.weight(1f)) {
                    Mono("TUNE INDEX", color = c.faint, size = 8.sp, tracking = 1.6.sp)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            score.toString().padStart(2, '0'),
                            color = c.fg,
                            style = TextStyle(
                                fontFamily = FontFamily.SansSerif,
                                fontWeight = FontWeight.Light,
                                fontSize = 58.sp,
                                letterSpacing = (-2.5).sp,
                                lineHeight = 58.sp
                            )
                        )
                        Mono("/100", color = c.dim, size = 10.sp, modifier = Modifier.padding(bottom = 9.dp, start = 4.dp))
                    }
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Mono("${active.size} ACTIVE", color = c.fg, size = 9.sp, tracking = 1.2.sp)
                    Spacer(Modifier.height(2.dp))
                    Mono("${applicable.size} AVAILABLE", color = c.faint, size = 8.sp)
                    Spacer(Modifier.height(10.dp))
                    ProgressLine(score / 100f, Modifier.width(120.dp))
                    Spacer(Modifier.height(9.dp))
                    Mono("GUARD ${vm.guardSeconds}s", color = c.dim, size = 8.sp, tracking = 1.sp)
                }
                Spacer(Modifier.width(12.dp))
                DialPlate(value = score / 100f, modifier = Modifier.size(62.dp))
            }
        }

        item {
            SectionHeader("02", "TELEMETRY", "LIVE")
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    StatCell("CPU LOAD", s.cpu.toString(), "%", "${s.cores.size} CORES${if (maxMhz > 0) " · ${maxMhz} MHZ PEAK" else ""}")
                    Hairline()
                    StatCell("BATTERY", s.battery.toString(), "%", "${"%.1f".format(s.tempC)} °C · ${if (s.charging) "CHARGING" else "DISCHARGING"}")
                    Hairline()
                    StatCell("DISPLAY", s.refresh.roundToInt().toString(), "HZ", "${vm.currentSize?.first ?: 0}×${vm.currentSize?.second ?: 0} · ${vm.currentDensity ?: 0} DPI")
                }
                Box(Modifier.width(1.dp).height(150.dp).background(c.line))
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    StatCell("MEMORY", String.format(Locale.US, "%.1f", ramUsed), "GB", "OF ${String.format(Locale.US, "%.0f", ramTotal)} GB USED")
                    Hairline()
                    StatCell("STORAGE", String.format(Locale.US, "%.0f", freeGb), "GB", "FREE OF ${String.format(Locale.US, "%.0f", totalGb)} GB")
                    Hairline()
                    StatCell("THERMAL", thermalShort(s.thermal), "", "CPU ${s.cpuTempC?.let { "${"%.1f".format(it)} °C" } ?: "N/A"}")
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricMini("↓ ${vm.stats.netDown / 1024} KB/S", Modifier.weight(1f))
                MetricMini("↑ ${vm.stats.netUp / 1024} KB/S", Modifier.weight(1f))
                MetricMini("${s.currentMa} mA", Modifier.weight(1f))
            }
        }

        item {
            SectionHeader("03", "PROFILES", "SNAPSHOT-BACKED")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tweaks.profiles.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { p ->
                            ProfileCard(p, Modifier.weight(1f)) { vm.requestProfile(p) }
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            SectionHeader("04", "QUICK ACTIONS", "EXECUTE")
            Column {
                QuickRow("A-01", "TRIM CACHES", "Free storage · app data untouched") {
                    vm.requestAction(Tweaks.actions.first { it.id == "trim" })
                }
                QuickRow("A-02", "RESOLUTION", "Aspect-correct presets · 15s guard") { vm.openResolution() }
                QuickRow("A-03", "REFRESH RATE", "Lock a supported panel mode") { vm.openRefresh() }
                QuickRow("A-04", "PRIVATE DNS", "System-wide · no VPN") { vm.openDns() }
                QuickRow("A-05", "FREEZE BLOAT", "Per-OEM safe list · reversible") {
                    vm.appFilter = AppFilter.BLOAT
                    vm.goTo(Tab.APPS)
                }
                QuickRow("A-06", if (vm.hudRunning) "STOP HUD" else "LIVE HUD", "Floating CPU/RAM/temp monitor") {
                    if (vm.hudRunning) vm.stopHud() else vm.startHud()
                }
            }
        }

        item {
            SectionHeader("05", "SAFETY", "ARMED")
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Mono("AUTO-REVERT", color = c.faint, size = 8.sp, tracking = 1.4.sp)
                        Spacer(Modifier.height(3.dp))
                        Text("${vm.guardSeconds} seconds", color = c.fg, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Medium))
                    }
                    Column(Modifier.weight(1f)) {
                        Mono("SNAPSHOTS", color = c.faint, size = 8.sp, tracking = 1.4.sp)
                        Spacer(Modifier.height(3.dp))
                        Mono("PER-TWEAK + DNS + DISPLAY", color = c.fg, size = 8.sp)
                    }
                }
                Spacer(Modifier.height(12.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))
                Text(
                    "Risky display changes start a visible countdown. If you do not tap KEEP, VANTA restores the previous state even if the app is backgrounded. Interrupted changes are recovered on next launch.",
                    color = c.dim,
                    style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VantaButton("RESTORE STOCK", { vm.requestRevertAll() }, Modifier.weight(1f), filled = false, compact = true)
                    VantaButton("SAFETY LOG", { vm.settingsOpen = true }, Modifier.weight(1f), filled = true, compact = true)
                }
            }
        }

        item {
            SectionHeader("06", "ACTIVITY", "LOCAL ONLY")
            val logs = vm.logs.take(4)
            if (logs.isEmpty()) {
                Mono("NO ENTRIES YET", color = c.faint, size = 9.sp, modifier = Modifier.padding(vertical = 10.dp))
            } else {
                val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
                logs.forEach { e ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                        Mono(fmt.format(Date(e.time)), color = c.faint, size = 8.sp, modifier = Modifier.width(62.dp))
                        Text(
                            e.text,
                            color = if (e.ok) c.dim else c.fg,
                            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 14.sp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(24.dp))
            Hairline()
            Spacer(Modifier.height(12.dp))
            Mono("NO ROOT · NO ADS · NO PAID TIERS · NO NETWORK PERMISSION", color = c.faint, size = 8.sp, tracking = 1.sp)
            Spacer(Modifier.height(4.dp))
            Mono("EVERY CHANGE IS REVERSIBLE. USE AT YOUR OWN RISK.", color = c.faint, size = 8.sp, tracking = 0.6.sp)
        }
    }
}

@Composable
private fun MetricMini(text: String, modifier: Modifier = Modifier) {
    val c = LocalV.current
    Box(
        modifier.border(1.dp, c.line, VantaShape).padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Mono(text, color = c.dim, size = 8.sp, tracking = 0.6.sp)
    }
}

@Composable
private fun ProfileCard(
    p: dev.vanta.tuner.core.Profile,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val c = LocalV.current
    Column(
        modifier
            .height(92.dp)
            .background(c.panel)
            .border(1.dp, c.line, VantaShape)
            .clickable(onClick = onClick)
            .padding(11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Mono(p.title, color = c.fg, size = 9.sp, weight = FontWeight.Medium, tracking = 1.3.sp)
            Spacer(Modifier.weight(1f))
            Mono("→", color = c.faint, size = 10.sp)
        }
        Spacer(Modifier.height(5.dp))
        Text(p.sub, color = c.dim, style = TextStyle(fontSize = 10.5.sp, lineHeight = 14.sp))
        Spacer(Modifier.weight(1f))
        Mono("${p.steps.size} SETTINGS", color = c.faint, size = 7.sp, tracking = 1.sp)
    }
}

@Composable
private fun QuickRow(index: String, title: String, blurb: String, onClick: () -> Unit) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
            Mono(index, color = c.faint, size = 8.sp, modifier = Modifier.width(44.dp))
            Column(Modifier.weight(1f)) {
                Mono(title, color = c.fg, size = 10.sp, weight = FontWeight.Medium, tracking = 1.1.sp)
                Spacer(Modifier.height(3.dp))
                Text(blurb, color = c.dim, style = TextStyle(fontSize = 11.5.sp))
            }
            Mono("→", color = c.faint, size = 12.sp)
        }
        Hairline()
    }
}

private fun thermalShort(v: Int): String = when (v) {
    0 -> "NONE"
    1 -> "LIGHT"
    2 -> "MOD"
    3 -> "SEVERE"
    4 -> "CRIT"
    5 -> "EMERG"
    6 -> "SHUT"
    else -> "N/A"
}

