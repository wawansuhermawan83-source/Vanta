package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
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
import dev.vanta.tuner.AppEntry
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.AppGameConfig
import dev.vanta.tuner.core.CommandMode
import dev.vanta.tuner.core.GameCatalog

@Composable
fun GamesScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val query = vm.gameQuery.trim()
    val list = vm.apps
        .filter { query.isBlank() || it.label.contains(query, true) || it.pkg.contains(query, true) }
        .sortedByDescending { it.game }

    LazyColumn(
        Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 28.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                ScreenHeader(
                    "08", "GAME ENGINE",
                    "Per-app resolution, FPS caps, game mode and renderer overrides."
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CommandMode.entries.forEach { mode ->
                        VantaChip(mode.label, vm.gameCommandMode == mode, { vm.setCommandMode(mode) })
                    }
                }
                Spacer(Modifier.height(4.dp))
                Mono(vm.gameCommandMode.detail, color = c.faint, size = 8.sp, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                SearchField(vm.gameQuery, { vm.gameQuery = it }, "FIND AN APP OR GAME")
                Spacer(Modifier.height(6.dp))
                Mono(
                    "${list.size} APPS · ${list.count { it.game }} GAMES",
                    color = c.faint, size = 8.sp
                )
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .heightIn(max = 176.dp)
                    .border(1.dp, c.line, VantaShape)
                    .verticalScroll(rememberScrollState())
            ) {
                Column {
                    list.forEach { app -> AppPickRow(app, vm.gameSelected?.pkg == app.pkg) { vm.selectGame(it) } }
                    if (list.isEmpty()) EmptyState("NO APPS LOADED", "Open the Apps tab once to build the installed-app list.")
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                val app = vm.gameSelected
                SectionHeader("1", "PER-APP CONFIG", app?.label?.uppercase() ?: "NO APP")
                if (app == null) {
                    EmptyState("PICK AN APP", "Select an app above to edit its real game configuration.")
                } else {
                    ConfigEditor(vm, vm.gameConfig)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VantaButton("APPLY", { vm.requestApplyGame() }, Modifier.weight(1f), compact = true)
                        VantaButton("RESET", { vm.requestResetGame() }, Modifier.weight(1f), compact = true, filled = false)
                    }
                    if (vm.gameReadback.modes.contains("custom", ignoreCase = true) && vm.gameConfig.downscale < 1f) {
                        Spacer(Modifier.height(7.dp))
                        VantaButton(
                            if (vm.gameGuardEnabled) "STOP SCALE GUARD" else "KEEP SCALE AFTER GAME",
                            {
                                if (vm.gameGuardEnabled) vm.disableGameScaleGuard()
                                else vm.enableGameScaleGuard()
                            },
                            Modifier.fillMaxWidth(),
                            compact = true,
                            filled = vm.gameGuardEnabled
                        )
                        Spacer(Modifier.height(3.dp))
                        Mono(
                            "Optional foreground service checks Custom Mode every 12 seconds and restores the saved scale if the ROM resets it. Requires Shizuku/root and an ongoing notification.",
                            color = c.faint, size = 7.sp, maxLines = 3
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    VantaButton("READ BACK FROM DEVICE", { vm.refreshGameReadback() }, Modifier.fillMaxWidth(),
                        compact = true, filled = false)
                    Spacer(Modifier.height(10.dp))
                    ReadbackPanel(vm)
                }
            }
        }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SectionHeader("2", "EXPERIMENTAL CONFIGS", "DEVICE-SPECIFIC")
                Mono(
                    "These flags are written into game_overlay for the selected app. ROMs ignore keys they do not implement; VANTA never claims an ignored flag worked.",
                    color = c.faint, size = 8.sp, maxLines = 3
                )
                Spacer(Modifier.height(8.dp))
                GameCatalog.experimental.forEach { key ->
                    val current = vm.gameConfig.extras[key.key]
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Mono(key.label, color = c.fg, size = 9.sp)
                        Spacer(Modifier.height(2.dp))
                        Mono(key.detail, color = c.faint, size = 8.sp, maxLines = 3)
                        Spacer(Modifier.height(5.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            key.values.forEach { v ->
                                VantaChip(
                                    if (v.isBlank()) "DEFAULT" else v,
                                    current == v && current != null,
                                    {
                                        vm.changeGameConfig { cfg ->
                                            val next = cfg.extras.toMutableMap()
                                            if (v.isBlank()) next.remove(key.key) else next[key.key] = v
                                            cfg.copy(extras = next)
                                        }
                                    }
                                )
                            }
                        }
                    }
                    Hairline()
                }
            }
        }

        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                SectionHeader("3", "ROM SETTINGS", "DEVICE-WIDE")
                VantaButton("RE-READ ROM SETTINGS", { vm.scanRomSettings() }, Modifier.fillMaxWidth(), compact = true)
                Spacer(Modifier.height(8.dp))
                GameCatalog.romKeys.forEach { key ->
                    val id = key.ns + "/" + key.key
                    val value = vm.romValues[id].orEmpty()
                    Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                        Row(Modifier.fillMaxWidth()) {
                            Mono(key.label, color = c.fg, size = 9.sp, modifier = Modifier.weight(1f))
                            Mono(key.ns.uppercase(), color = c.faint, size = 7.sp)
                        }
                        Spacer(Modifier.height(2.dp))
                        Mono(key.detail, color = c.faint, size = 8.sp, maxLines = 2)
                        Spacer(Modifier.height(3.dp))
                        Mono("= ${value.ifBlank { "(unset)" }}", color = c.dim, size = 9.sp)
                        Spacer(Modifier.height(5.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            key.values.filter { it.isNotBlank() }.forEach { v ->
                                VantaChip(v, value == v, { vm.applyRomValue(key.ns, key.key, v, false) })
                            }
                            if (value.isNotBlank()) {
                                VantaChip("DELETE", false, { vm.applyRomValue(key.ns, key.key, "", true) })
                            }
                        }
                    }
                    Hairline()
                }
            }
        }
    }
}

@Composable
private fun AppPickRow(app: AppEntry, selected: Boolean, onClick: (AppEntry) -> Unit) {
    val c = LocalV.current
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (selected) c.panel else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { onClick(app) }
            .padding(vertical = 9.dp, horizontal = 8.dp)
    ) {
        Row(Modifier.fillMaxWidth()) {
            Mono(if (app.game) "GAME" else "APP", color = if (app.game) c.fg else c.faint, size = 7.sp)
            Spacer(Modifier.width(8.dp))
            Mono(app.label, color = c.fg, size = 9.sp, modifier = Modifier.weight(1f), maxLines = 1)
            Mono(if (app.enabled) "" else "FROZEN", color = c.dim, size = 7.sp)
        }
        Spacer(Modifier.height(2.dp))
        Mono(app.pkg, color = c.faint, size = 8.sp, maxLines = 1)
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String) {
    val c = LocalV.current
    Box(
        Modifier
            .width(84.dp)
            .height(34.dp)
            .border(1.dp, c.lineStrong, VantaShape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Mono(label, color = c.faint, size = 9.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = c.fg),
            cursorBrush = SolidColor(c.fg),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ConfigEditor(vm: VantaViewModel, cfg: AppGameConfig) {
    val c = LocalV.current
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Mono("DOWNSCALE", color = c.faint, size = 8.sp, modifier = Modifier.width(84.dp))
            NumberField(
                if (cfg.downscale == 1f) "" else cfg.downscale.toString(),
                { raw -> vm.changeGameConfig { it.copy(downscale = raw.toFloatOrNull()?.coerceIn(0.1f, 2f) ?: 1f) } },
                "1.0"
            )
            Spacer(Modifier.width(6.dp))
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                listOf(1f, 0.75f, 0.5f, 0.33f).forEach { v ->
                    VantaChip(v.toString(), cfg.downscale == v,
                        { vm.changeGameConfig { it.copy(downscale = v) } })
                    Spacer(Modifier.width(4.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Mono("Renders below native resolution. Integer ratios (1/2, 1/3) are safer.", color = c.faint, size = 7.sp, maxLines = 2)

        Spacer(Modifier.height(12.dp))
        Mono("FPS CAP", color = c.faint, size = 8.sp)
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            listOf(0, 30, 60, 90, 120, 144).forEach { v ->
                VantaChip(if (v == 0) "DEFAULT" else v.toString(), cfg.fps == v,
                    { vm.changeGameConfig { it.copy(fps = v) } })
                Spacer(Modifier.width(4.dp))
            }
        }

        Spacer(Modifier.height(12.dp))
        Mono("GAME MODE", color = c.faint, size = 8.sp)
        Spacer(Modifier.height(5.dp))
        Row(Modifier.fillMaxWidth()) {
            val modeOptions = if (vm.gameReadback.modes.contains("custom", ignoreCase = true)) listOf(0, 4) else (0..3).toList()
            modeOptions.forEach { v ->
                val modeLabel = when (v) {
                    0 -> "SYSTEM"
                    4 -> "CUSTOM"
                    else -> "MODE $v"
                }
                VantaChip(modeLabel, cfg.mode == v,
                    { vm.changeGameConfig { it.copy(mode = v) } })
                Spacer(Modifier.width(4.dp))
            }
        }
        Spacer(Modifier.height(3.dp))
        Mono("Mode numbers are passed verbatim to cmd game. ROMs map them differently.", color = c.faint, size = 7.sp, maxLines = 2)

        Spacer(Modifier.height(12.dp))
        Mono("GRAPHICS BACKEND", color = c.faint, size = 8.sp)
        Spacer(Modifier.height(5.dp))
        Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                GameCatalog.backends.forEach { (id, label) ->
                    VantaChip(id.uppercase(), cfg.backend == id,
                        { vm.changeGameConfig { it.copy(backend = id) } })
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Mono(GameCatalog.backends.firstOrNull { it.first == cfg.backend }?.second.orEmpty(), color = c.dim, size = 7.sp, maxLines = 2)
        Spacer(Modifier.height(4.dp))
        Mono("Changing the renderer can stop a game from starting. Reset restores defaults.", color = c.faint, size = 7.sp, maxLines = 2)

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Mono("GLOBAL ANGLE OVERRIDE", color = c.faint, size = 8.sp, modifier = Modifier.weight(1f))
            VantaToggle(cfg.angle) { on -> vm.changeGameConfig { it.copy(angle = on) } }
        }
    }
}

@Composable
private fun ReadbackPanel(vm: VantaViewModel) {
    val c = LocalV.current
    val r = vm.gameReadback
    Panel {
        Mono("LIVE READBACK", color = c.fg, size = 8.sp, weight = FontWeight.Medium, tracking = 1.2.sp)
        Spacer(Modifier.height(6.dp))
        listOf(
            "CONFIG" to r.configs,
            "MODES" to r.modes,
            "OVERLAY" to r.overlay,
            "GAME DUMP" to r.dump,
            "ANGLE PKGS" to r.anglePkgs,
            "ANGLE VALUES" to r.angleValues
        ).forEach { (label, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Mono(label, color = c.faint, size = 7.sp, modifier = Modifier.width(78.dp))
                Mono(value.ifBlank { "—" }, color = c.dim, size = 8.sp, modifier = Modifier.weight(1f), maxLines = 2)
            }
        }
        Spacer(Modifier.height(4.dp))
        Mono(
            if (r.hasEvidence) "This ROM reports a live config." else "This ROM exposes no readable config. Writes still happen but cannot be proven.",
            color = c.fg, size = 7.sp, maxLines = 2
        )
    }
}
