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
import dev.vanta.tuner.AppEntry
import dev.vanta.tuner.AppFilter
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.Tweaks

@Composable
fun AppsScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val all = vm.apps
    val bloatPkgs = remember { Tweaks.bloat.map { it.pkg }.toSet() }
    val source = remember(vm.apps, vm.appFilter) {
        when (vm.appFilter) {
            AppFilter.GAMES -> all.filter { it.game }
            AppFilter.USER -> all.filter { !it.system }
            AppFilter.SYSTEM -> all.filter { it.system }
            AppFilter.BLOAT -> all.filter { it.pkg in bloatPkgs }
        }
    }
    val q = vm.appQuery.trim().lowercase()
    val list = source.filter {
        q.isEmpty() || it.label.lowercase().contains(q) || it.pkg.contains(q)
    }.sortedWith(compareByDescending<AppEntry> { it.enabled }.thenBy { it.label.lowercase() })

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 30.dp)
    ) {
        item {
            ScreenHeader(
                "03", "APPS", "Launch, compile, freeze.",
                right = { Mono("${all.size} FOUND", color = c.dim, size = 8.sp, tracking = 1.sp) }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat("GAMES", all.count { it.game }.toString(), Modifier.weight(1f))
                MiniStat("USER", all.count { !it.system }.toString(), Modifier.weight(1f))
                MiniStat("BLOAT", all.count { it.pkg in bloatPkgs }.toString(), Modifier.weight(1f))
                MiniStat("FROZEN", all.count { !it.enabled }.toString(), Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            SearchField(vm.appQuery, { vm.appQuery = it }, "Search apps or package names")
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AppFilter.entries.forEach { f ->
                    VantaChip(f.label, vm.appFilter == f, onClick = { vm.appFilter = f })
                }
                VantaChip("REFRESH", false, onClick = { vm.refreshApps() })
            }
        }

        if (vm.busy != null) {
            item {
                Spacer(Modifier.height(8.dp))
                Panel {
                    Mono(vm.busy ?: "", color = c.fg, size = 9.sp, tracking = 1.sp)
                    if (vm.progress != null) {
                        Spacer(Modifier.height(5.dp))
                        Mono(vm.progress ?: "", color = c.dim, size = 8.sp, maxLines = 2)
                    }
                    Spacer(Modifier.height(8.dp))
                    ProgressLine(0.6f)
                }
            }
        }

        if (vm.appsLoading) {
            item { EmptyState("SCANNING", "Reading launcher activities and package state…") }
        } else if (list.isEmpty()) {
            item {
                EmptyState(
                    if (vm.appFilter == AppFilter.GAMES) "NO GAMES FOUND" else "NOTHING HERE",
                    if (vm.appFilter == AppFilter.GAMES)
                        "Games are detected from the launcher's game category. If your games are hidden, check the USER tab."
                    else "No installed package matched this filter."
                )
            }
        } else {
            if (vm.appFilter == AppFilter.BLOAT) {
                item {
                    SectionHeader("SAFE", "OEM BLOAT LIST", "REVERSIBLE")
                    Text(
                        "These packages are analytics, feedback, promo or duplicate services. Freezing removes them from the launcher and stops background work. Unfreeze any time.",
                        color = c.dim,
                        style = TextStyle(fontSize = 11.5.sp, lineHeight = 17.sp),
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
            items(list, key = { it.pkg }) { app ->
                AppRow(app, bloatPkgs.contains(app.pkg)) { vm.openAppSheet(app) }
            }
        }

        item {
            Spacer(Modifier.height(18.dp))
            Hairline()
            Spacer(Modifier.height(10.dp))
            Mono("FREEZING USES pm disable-user · FULLY REVERSIBLE · NO DATA DELETED", color = c.faint, size = 8.sp, tracking = 0.6.sp)
        }
    }
}

@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    val c = LocalV.current
    Column(modifier.background(c.panel).padding(horizontal = 9.dp, vertical = 8.dp)) {
        Mono(label, color = c.faint, size = 7.sp, tracking = 1.2.sp)
        Spacer(Modifier.height(3.dp))
        Text(value, color = c.fg, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Light))
    }
}

@Composable
private fun AppRow(app: AppEntry, bloat: Boolean, onClick: () -> Unit) {
    val c = LocalV.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(app.pkg, 34.dp)
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    app.label,
                    color = if (app.enabled) c.fg else c.faint,
                    style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Medium),
                    maxLines = 1
                )
                if (!app.enabled) {
                    Spacer(Modifier.width(7.dp))
                    Mono("FROZEN", color = c.fg, size = 7.sp, tracking = 1.sp)
                }
                if (app.game) {
                    Spacer(Modifier.width(7.dp))
                    Mono("GAME", color = c.dim, size = 7.sp, tracking = 1.sp)
                }
            }
            Spacer(Modifier.height(2.dp))
            Mono(app.pkg, color = c.faint, size = 8.sp, tracking = 0.2.sp)
        }
        if (bloat) {
            Mono("BLOAT", color = c.faint, size = 7.sp, tracking = 1.sp)
            Spacer(Modifier.width(10.dp))
        }
        Mono("···", color = c.dim, size = 13.sp)
    }
    Hairline()
}
