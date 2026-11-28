package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.Cat
import dev.vanta.tuner.core.OneShot
import dev.vanta.tuner.core.Tweak
import dev.vanta.tuner.core.TweakState
import dev.vanta.tuner.core.Tweaks

@Composable
fun TuneScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val info = vm.device
    val q = vm.query.trim().lowercase()
    val filtered = remember(q, vm.category, vm.device) {
        Tweaks.all.filter { t ->
            (vm.category == null || t.cat == vm.category) &&
                (q.isEmpty() || t.title.lowercase().contains(q) || t.blurb.lowercase().contains(q) || t.detail.lowercase().contains(q) || t.id.contains(q))
        }
    }
    val active = Tweaks.all.count { vm.states[it.id] == TweakState.ON }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                "02", "TUNING", "Every switch, snapshot-backed.",
                right = { Mono("$active ON", color = c.dim, size = 8.sp, tracking = 1.sp) }
            )
            SearchField(vm.query, { vm.query = it }, "Search settings, brands, effects")
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                VantaChip("ALL ${Tweaks.all.size}", vm.category == null, onClick = { vm.category = null })
                Cat.entries.forEach { cat ->
                    val count = Tweaks.all.count { it.cat == cat }
                    VantaChip("${cat.label} $count", vm.category == cat, onClick = {
                        vm.category = if (vm.category == cat) null else cat
                    })
                }
            }
        }

        if (q.isEmpty() && vm.category == null) {
            item {
                SectionHeader("ACTIONS", "ONE-SHOT", "NO SNAPSHOT NEEDED")
            }
            items(Tweaks.actions, key = { it.id }) { a ->
                ActionRow(a, onRun = { vm.requestAction(a) })
            }
        }

        if (filtered.isEmpty()) {
            item { EmptyState("NO MATCHES", "Try a different term, or clear the category filter.") }
        }

        val groups = filtered.groupBy { it.cat }
        Cat.entries.forEach { cat ->
            val list = groups[cat] ?: return@forEach
            item(key = "head_${cat.name}") {
                SectionHeader(cat.code, cat.label, "${list.count { vm.states[it.id] == TweakState.ON }} / ${list.size} ON")
            }
            items(list, key = { it.id }) { t ->
                TweakRow(
                    t = t,
                    state = vm.states[t.id] ?: TweakState.UNKNOWN,
                    unsupported = info?.let { t.unsupportedReason(it) },
                    onClick = { vm.sheet = dev.vanta.tuner.VSheet.TweakSheet(t) }
                )
            }
        }

        item {
            Spacer(Modifier.height(20.dp))
            Hairline()
            Spacer(Modifier.height(10.dp))
            Mono("RISK IS SHOWN AS 1–3 BARS · HIGH-RISK CHANGES REQUIRE ACKNOWLEDGEMENT", color = c.faint, size = 8.sp, tracking = 0.7.sp)
        }
    }
}

@Composable
private fun TweakRow(t: Tweak, state: TweakState, unsupported: String?, onClick: () -> Unit) {
    val c = LocalV.current
    val on = state == TweakState.ON
    val missing = state == TweakState.UNSUPPORTED
    val blocked = unsupported != null || missing
    val note = unsupported ?: if (missing) "Not installed on this device" else null
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(2.dp).height(34.dp).background(if (on) c.fg else c.line))
        Spacer(Modifier.width(10.dp))
        Mono(Tweaks.indexOf(t), color = if (blocked) c.faint else c.dim, size = 8.sp, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    t.title,
                    color = if (blocked) c.faint else c.fg,
                    style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp)
                )
                if (t.risk >= 3) {
                    Spacer(Modifier.width(6.dp))
                    Mono("HIGH", color = c.fg, size = 7.sp, tracking = 1.sp)
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                note ?: t.blurb,
                color = if (blocked) c.faint else c.dim,
                style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .width(8.dp)
                        .height(8.dp)
                        .background(if (on) c.fg else c.line)
                )
                Spacer(Modifier.width(6.dp))
                Mono(
                    if (blocked) "N/A" else if (on) "ON" else "OFF",
                    color = if (on) c.fg else c.faint,
                    size = 8.sp,
                    weight = if (on) FontWeight.Medium else FontWeight.Normal,
                    tracking = 1.sp
                )
            }
            Spacer(Modifier.height(6.dp))
            RiskBars(t.risk)
        }
    }
    Hairline()
}

@Composable
private fun ActionRow(a: OneShot, onRun: () -> Unit) {
    val c = LocalV.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onRun)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(2.dp).height(30.dp).background(c.line))
        Spacer(Modifier.width(10.dp))
        Mono("RUN", color = c.faint, size = 8.sp, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(a.title, color = c.fg, style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Medium))
            Spacer(Modifier.height(2.dp))
            Text(a.blurb, color = c.dim, style = TextStyle(fontSize = 11.sp))
        }
        Mono("→", color = c.faint, size = 12.sp)
    }
    Hairline()
}
