package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.Conflict
import dev.vanta.tuner.core.Finding
import dev.vanta.tuner.core.Recommendation
import dev.vanta.tuner.core.Severity
import dev.vanta.tuner.core.TweakState
import dev.vanta.tuner.core.Tweaks

@Composable
fun BrainScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val r = vm.brainReport

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ScreenHeader("07", "LOCAL BRAIN", "Deterministic analysis of this device. No network, no guesswork presented as fact.")
        VantaButton("RECALCULATE FROM LIVE DATA", { vm.analyse() }, Modifier.fillMaxWidth(), compact = true)
        Spacer(Modifier.height(14.dp))

        Panel(selected = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    r.score.toString(),
                    color = c.fg,
                    style = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Light, fontSize = 54.sp, letterSpacing = (-3).sp)
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.padding(bottom = 10.dp)) {
                    Mono("/ 100", color = c.faint, size = 9.sp)
                    Spacer(Modifier.height(2.dp))
                    Mono(r.grade, color = c.fg, size = 10.sp, weight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(6.dp))
            ProgressLine(r.score / 100f, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            Mono(r.headline, color = c.dim, size = 10.sp, maxLines = 2)
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth()) {
            MetricCell("RAM", "${r.ramPressure.toInt()}%", "PRESSURE", Modifier.weight(1f))
            MetricCell("CPU", "${r.cpuLoad}%", "LOAD", Modifier.weight(1f))
            MetricCell("THERMAL", "${r.thermalStep}/6", "STEP", Modifier.weight(1f))
            MetricCell("FREE", "${r.storageFreePct.toInt()}%", "STORAGE", Modifier.weight(1f))
        }
        SectionHeader("1", "FINDINGS", "${r.findings.size} SIGNALS")
        r.findings.forEach { FindingRow(it) }

        SectionHeader("2", "CONFLICTS", "${r.conflicts.size} DETECTED")
        if (r.conflicts.isEmpty()) {
            Mono("No opposing active tweaks detected.", color = c.faint, size = 9.sp)
        } else {
            r.conflicts.forEach { ConflictRow(it) }
        }

        SectionHeader("3", "OPPORTUNITIES", "${r.recommendations.size} RANKED")
        if (r.recommendations.isEmpty()) {
            Mono("Nothing obvious right now. Local metrics are inside their normal ranges.", color = c.faint, size = 9.sp)
        } else {
            r.recommendations.forEach { RecommendationRow(vm, it) }
        }

        SectionHeader("4", "FUTURE SIGHT", "SIMULATION")
        Mono("Pick any tweak to see modelled outcomes before applying it.", color = c.faint, size = 9.sp)
        Spacer(Modifier.height(6.dp))
        SearchField(vm.brainQuery, { vm.brainQuery = it }, "SIMULATE A TWEAK BY NAME")

        vm.brainSelected?.let { t ->
            Column(Modifier.fillMaxWidth().background(c.panel).border(1.dp, c.fg).padding(10.dp)) {
                Mono("SELECTED · ${t.title}", color = c.fg, size = 9.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Mono(
                    "Current: ${vm.states[t.id]?.name ?: "UNKNOWN"} · ${vm.states[t.id] == TweakState.ON}",
                    color = c.dim, size = 8.sp
                )
                Spacer(Modifier.height(8.dp))
                ProjectionRows(vm.brainProjections)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VantaButton("APPLY", { vm.requestApply(t) }, Modifier.weight(1f), compact = true,
                        enabled = vm.shellMode.name != "NONE")
                    if (vm.states[t.id] == TweakState.ON) {
                        VantaButton("REVERT", { vm.requestRevert(t) }, Modifier.weight(1f), compact = true,
                            filled = false)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        val q = vm.brainQuery.trim()
        val matches = if (q.isBlank()) emptyList() else
            Tweaks.all.filter { it.title.contains(q, true) || it.id.contains(q, true) || it.blurb.contains(q, true) }.take(12)
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
            items(matches, key = { it.id }) { t ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.simulateTweak(t) }.padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Mono(t.title, color = c.fg, size = 9.sp)
                        Spacer(Modifier.height(2.dp))
                        Mono(t.blurb, color = c.faint, size = 8.sp, maxLines = 1)
                    }
                    Spacer(Modifier.width(8.dp))
                    Mono((vm.states[t.id] ?: TweakState.UNKNOWN).name, color = c.dim, size = 8.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            }
        }
        Spacer(Modifier.height(16.dp))
        Mono(
            "SCORE MODEL · 100 − memory(5/11/20) − thermal(6/12/18) − storage(7/14) − heat(5/10) − CPU(4/8) − risky tweaks(6 each, cap 18) − conflicts(5 each, cap 15). Every deduction is listed above.",
            color = c.faint, size = 7.sp, maxLines = 6, lineHeight = 10.sp
        )
    }
}

@Composable
private fun MetricCell(label: String, value: String, note: String, modifier: Modifier) {
    val c = LocalV.current
    Column(modifier.padding(vertical = 8.dp)) {
        Mono(label, color = c.faint, size = 7.sp, tracking = 1.2.sp)
        Spacer(Modifier.height(3.dp))
        Mono(value, color = c.fg, size = 15.sp, weight = FontWeight.Light)
        Spacer(Modifier.height(2.dp))
        Mono(note, color = c.faint, size = 7.sp)
    }
}

@Composable
private fun FindingRow(f: Finding) {
    val c = LocalV.current
    val color = when (f.severity) {
        Severity.CRITICAL -> c.fg
        Severity.WARN -> c.dim
        Severity.INFO -> c.faint
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Mono(
                when (f.severity) { Severity.CRITICAL -> "!!"; Severity.WARN -> "! "; else -> "· " },
                color = color, size = 8.sp
            )
            Spacer(Modifier.width(6.dp))
            Mono(f.title, color = color, size = 10.sp, modifier = Modifier.weight(1f))
            f.metric?.let { Mono(it, color = c.dim, size = 8.sp) }
        }
        Spacer(Modifier.height(3.dp))
        Mono(f.detail, color = c.faint, size = 8.sp, maxLines = 5, lineHeight = 12.sp)
        Hairline()
    }
}

@Composable
private fun ConflictRow(conf: Conflict) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Mono("${conf.first}  ×  ${conf.second}", color = c.fg, size = 9.sp, maxLines = 2)
        Spacer(Modifier.height(3.dp))
        Mono(conf.reason, color = c.dim, size = 8.sp, maxLines = 4, lineHeight = 12.sp)
        Hairline()
    }
}

@Composable
private fun RecommendationRow(vm: VantaViewModel, rec: Recommendation) {
    val c = LocalV.current
    Column(Modifier.fillMaxWidth().clickable { vm.simulateRecommendation(rec) }.padding(vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            Mono(rec.title, color = c.fg, size = 9.sp, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Mono("GAIN ${rec.gain} · RISK ${rec.risk}", color = c.dim, size = 8.sp)
        }
        Spacer(Modifier.height(3.dp))
        Mono(rec.reason, color = c.faint, size = 8.sp, maxLines = 4, lineHeight = 12.sp)
        Hairline()
    }
}
