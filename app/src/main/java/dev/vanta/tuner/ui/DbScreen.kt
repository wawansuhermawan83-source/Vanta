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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.DbEntry
import dev.vanta.tuner.core.DbKind
import dev.vanta.tuner.core.Projection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DbScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val query = vm.dbQuery.trim()
    val filtered = vm.dbEntries.filter { e ->
        (vm.dbNs == "all" || e.ns == vm.dbNs) &&
            (query.isBlank() || e.key.contains(query, true) || e.title.contains(query, true) ||
                e.value.contains(query, true) || e.detail.contains(query, true))
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ScreenHeader(
            "06", "SETTINGS DATABASE",
            "Read the real system, secure and global tables. Every edit is verified and reversible."
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VantaButton("SCAN TABLES", { vm.scanDb() }, Modifier.weight(1f), compact = true,
                enabled = vm.shellMode.name != "NONE")
            VantaButton("SNAPSHOT", { vm.snapshotDb() }, Modifier.weight(1f), compact = true,
                enabled = vm.dbEntries.isNotEmpty())
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("all", "system", "secure", "global").forEach { ns ->
                VantaChip(
                    if (ns == "all") "ALL" else ns.uppercase(),
                    vm.dbNs == ns,
                    { vm.dbNs = ns }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        SearchField(vm.dbQuery, { vm.dbQuery = it }, "SEARCH KEY, VALUE OR DESCRIPTION")

        vm.dbError?.let { err ->
            Text(err, color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp))
            Spacer(Modifier.height(8.dp))
        }

        Row(Modifier.fillMaxWidth()) {
            Mono("${filtered.size} KEYS · ${vm.dbCounts.values.sum()} SCANNED", color = c.faint, size = 8.sp)
            Spacer(Modifier.weight(1f))
            Mono("TAP A KEY TO EDIT", color = c.faint, size = 8.sp)
        }
        Hairline()

        if (filtered.isEmpty()) {
            EmptyState(
                if (vm.dbEntries.isEmpty()) "NO SCAN YET" else "NO MATCHES",
                if (vm.dbEntries.isEmpty())
                    "Start Shizuku or grant root, then tap SCAN TABLES. VANTA runs settings list on each table and reads the real values back."
                else "Try another key name, value or description."
            )
        } else {
            LazyColumn(Modifier.fillMaxWidth()) {
                items(filtered, key = { it.id }) { entry -> DbRow(entry) { vm.openDbEntry(it) } }
                item {
                    Spacer(Modifier.height(18.dp))
                    SnapshotSection(vm)
                }
            }
        }
    }
}

@Composable
private fun DbRow(entry: DbEntry, onClick: (DbEntry) -> Unit) {
    val c = LocalV.current
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { onClick(entry) }
            .padding(vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Mono(entry.ns.uppercase().take(3), color = c.faint, size = 7.sp, tracking = 1.sp)
            Spacer(Modifier.width(8.dp))
            Mono(entry.key, color = c.fg, size = 10.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Spacer(Modifier.width(6.dp))
            RiskBars(entry.risk)
        }
        Spacer(Modifier.height(3.dp))
        Row(Modifier.fillMaxWidth()) {
            Mono(entry.title, color = c.dim, size = 9.sp, modifier = Modifier.weight(1f))
            Mono(
                when (entry.kind) {
                    DbKind.CURATED -> "VERIFIED"
                    DbKind.INFERRED -> "INFERRED"
                    DbKind.UNKNOWN -> "RAW KEY"
                },
                color = if (entry.kind == DbKind.CURATED) c.dim else c.faint, size = 7.sp
            )
        }
        Spacer(Modifier.height(3.dp))
        Mono("= ${if (entry.sensitive) "••••••••" else entry.value}", color = c.fg, size = 9.sp, maxLines = 2)
        Hairline()
    }
}

@Composable
private fun SnapshotSection(vm: VantaViewModel) {
    val c = LocalV.current
    SectionHeader("S", "TABLE SNAPSHOTS", "${vm.dbSnapshots.size} SAVED")
    val snaps = vm.dbSnapshots
    if (snaps.isEmpty()) {
        Mono(
            "No snapshot yet. A snapshot stores every key and value in all three tables so the whole device can be restored.",
            color = c.faint, size = 9.sp, maxLines = 3
        )
        return
    }
    val fmt = rememberFormatter()
    snaps.forEach { s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Mono(s.label, color = c.fg, size = 9.sp)
                Spacer(Modifier.height(3.dp))
                Mono("${fmt.format(Date(s.time))} · ${s.count} KEYS", color = c.faint, size = 8.sp)
            }
            Mono("RESTORE", color = c.fg, size = 8.sp, modifier = Modifier.clickable { vm.requestDbRestore(s.id) })
            Spacer(Modifier.width(12.dp))
            Mono("DEL", color = c.dim, size = 8.sp, modifier = Modifier.clickable { vm.deleteDbSnapshot(s.id) })
        }
        Hairline()
    }
}

@Composable
private fun rememberFormatter(): SimpleDateFormat =
    androidx.compose.runtime.remember { SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()) }

/** Sheet body for editing one real settings-table key. */
@Composable
fun DbEntrySheet(vm: VantaViewModel, entry: DbEntry) {
    val c = LocalV.current
    SheetHeader("${entry.ns.uppercase()} / ${entry.key.take(18)}", "SETTINGS DB") { vm.sheet = null }
    Text(entry.title, color = c.fg, style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium))
    Spacer(Modifier.height(6.dp))
    Mono("${entry.ns} / ${entry.key}", color = c.dim, size = 10.sp)
    Spacer(Modifier.height(12.dp))
    Text(entry.detail, color = c.dim, style = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp))
    Spacer(Modifier.height(12.dp))

    Row(Modifier.fillMaxWidth()) {
        Mono("CURRENT", color = c.faint, size = 8.sp, modifier = Modifier.width(64.dp))
        Mono(if (entry.sensitive) "••••••••" else entry.value, color = c.fg, size = 11.sp)
    }
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth()) {
        Mono("SOURCE", color = c.faint, size = 8.sp, modifier = Modifier.width(64.dp))
        Mono(
            when (entry.kind) {
                DbKind.CURATED -> "CURATED · VERIFIED DESCRIPTION"
                DbKind.INFERRED -> "INFERRED FROM KEY NAME"
                DbKind.UNKNOWN -> "UNDOCUMENTED · NO CLAIM MADE"
            },
            color = c.dim, size = 9.sp
        )
    }
    Spacer(Modifier.height(16.dp))

    Mono("NEW VALUE", color = c.faint, size = 8.sp, tracking = 1.3.sp)
    Box(
        Modifier
            .fillMaxWidth()
            .background(c.bg)
            .border(1.dp, c.lineStrong, VantaShape)
            .padding(12.dp)
    ) {
        if (vm.dbDraft.isEmpty()) Mono("(empty = null)", color = c.faint, size = 11.sp)
        BasicTextField(
            value = vm.dbDraft,
            onValueChange = { vm.previewDbValue(entry, it) },
            singleLine = false,
            maxLines = 4,
            textStyle = TextStyle(
                fontFamily = FontFamily.Monospace, fontSize = 11.sp,
                color = c.fg, lineHeight = 17.sp
            ),
            cursorBrush = SolidColor(c.fg),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(8.dp))
    entry.suggest?.let {
        Mono("SUGGESTED: $it", color = c.dim, size = 8.sp,
            modifier = Modifier.clickable { vm.previewDbValue(entry, it) })
        Spacer(Modifier.height(8.dp))
    }
    if (entry.risk >= 2) {
        Mono("RISK ${entry.risk}/3 · SNAPSHOT THE TABLE BEFORE CHANGING THIS KEY", color = c.fg, size = 8.sp)
        Spacer(Modifier.height(8.dp))
    }

    ProjectionRows(vm.dbProjections)

    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VantaButton("SET VALUE", { vm.requestDbPut(entry) }, Modifier.weight(1f), compact = true)
        VantaButton("DELETE KEY", { vm.requestDbDelete(entry) }, Modifier.weight(1f), compact = true,
            filled = false)
    }
    Spacer(Modifier.height(6.dp))
    Mono(
        "VANTA writes with settings put/delete, reads the value back, and restores the captured value if the ROM rejects the change.",
        color = c.faint, size = 8.sp, maxLines = 3
    )
}

/** Shared, honest what-if readout. Every number shows its confidence and method. */
@Composable
fun ProjectionRows(projections: List<Projection>) {
    val c = LocalV.current
    if (projections.isEmpty()) return
    Column(Modifier.fillMaxWidth().background(c.panel).border(1.dp, c.line, VantaShape).padding(12.dp)) {
        Mono("FUTURE SIGHT · MODELLED OUTCOME", color = c.fg, size = 8.sp, weight = FontWeight.Medium, tracking = 1.2.sp)
        Spacer(Modifier.height(10.dp))
        projections.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Mono(p.metric, color = c.dim, size = 9.sp, maxLines = 2)
                    Spacer(Modifier.height(2.dp))
                    Mono(p.method, color = c.faint, size = 7.sp, maxLines = 4, lineHeight = 10.sp)
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Mono("${p.before} → ${p.after} ${p.unit}", color = c.fg, size = 9.sp, maxLines = 2)
                    Spacer(Modifier.height(2.dp))
                    Mono(p.confidence, color = if (p.confidence == "NONE") c.faint else c.dim, size = 7.sp)
                }
            }
        }
    }
}
