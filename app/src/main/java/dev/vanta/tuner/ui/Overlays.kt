package dev.vanta.tuner.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.vanta.tuner.AppEntry
import dev.vanta.tuner.ConfirmRequest
import dev.vanta.tuner.VSheet
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.DnsPreset
import dev.vanta.tuner.core.Profile
import dev.vanta.tuner.core.Shell
import dev.vanta.tuner.core.Tweak
import dev.vanta.tuner.core.TweakState
import dev.vanta.tuner.core.Tweaks
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VantaSheets(vm: VantaViewModel) {
    val sheet = vm.sheet ?: return
    val c = LocalV.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { vm.sheet = null },
        sheetState = state,
        shape = RectangleShape,
        containerColor = c.bg,
        contentColor = c.fg,
        scrimColor = Color.Black.copy(alpha = 0.72f),
        dragHandle = {
            Column(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(36.dp).height(2.dp).background(c.lineStrong))
            }
        }
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp)
        ) {
            when (sheet) {
                is VSheet.TweakSheet -> TweakSheet(vm, sheet.tweak)
                VSheet.Resolution -> ResolutionSheet(vm)
                VSheet.Refresh -> RefreshSheet(vm)
                VSheet.Dns -> DnsSheet(vm)
                is VSheet.ProfileSheet -> ProfileSheet(vm, sheet.profile)
                is VSheet.AppSheet -> AppSheet(vm, sheet.app)
                is VSheet.DbEntrySheet -> DbEntrySheet(vm, sheet.entry)
            }
            Spacer(Modifier.navigationBarsPadding().height(6.dp))
        }
    }
}

@Composable
fun SheetHeader(code: String, title: String, onClose: () -> Unit) {
    val c = LocalV.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Mono(code, color = c.faint, size = 8.sp, tracking = 1.2.sp)
        Spacer(Modifier.width(8.dp))
        Mono(title, color = c.dim, size = 8.sp, tracking = 1.6.sp)
        Spacer(Modifier.weight(1f))
        Box(Modifier.border(1.dp, c.line, VantaShape).clickable(onClick = onClose).padding(horizontal = 8.dp, vertical = 5.dp)) {
            Mono("CLOSE", color = c.fg, size = 8.sp)
        }
    }
    Hairline()
}

@Composable
private fun SheetTitle(text: String) {
    val c = LocalV.current
    Text(
        text,
        color = c.fg,
        style = TextStyle(
            fontFamily = FontFamily.SansSerif,
            fontWeight = FontWeight.Medium,
            fontSize = 23.sp,
            letterSpacing = (-0.6).sp,
            lineHeight = 28.sp
        ),
        modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
    )
}

@Composable
private fun CommandBlock(text: String) {
    val c = LocalV.current
    Column(
        Modifier.fillMaxWidth().background(c.bg).border(1.dp, c.line, VantaShape).padding(10.dp)
    ) {
        text.lines().forEach { line ->
            Text(
                line,
                color = if (line.startsWith("+")) c.fg else c.dim,
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 8.5.sp, lineHeight = 13.sp)
            )
        }
    }
}

@Composable
private fun TweakSheet(vm: VantaViewModel, t: Tweak) {
    val c = LocalV.current
    val state = vm.states[t.id] ?: TweakState.UNKNOWN
    val reason = vm.device?.let { t.unsupportedReason(it) }
    val missing = state == TweakState.UNSUPPORTED
    val on = state == TweakState.ON
    SheetHeader(Tweaks.indexOf(t), t.cat.label) { vm.sheet = null }
    SheetTitle(t.title)
    Text(t.blurb, color = c.dim, style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp))
    Spacer(Modifier.height(10.dp))
    Text(t.detail, color = c.dim, style = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp))
    Spacer(Modifier.height(14.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column {
            Mono("IMPACT", color = c.faint, size = 7.sp, tracking = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            RiskBars(t.impact)
        }
        Column {
            Mono("RISK", color = c.faint, size = 7.sp, tracking = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            RiskBars(t.risk)
        }
        Column {
            Mono("STATE", color = c.faint, size = 7.sp, tracking = 1.2.sp)
            Spacer(Modifier.height(5.dp))
            Mono(if (on) "ON" else "OFF", color = if (on) c.fg else c.dim, size = 8.sp, weight = FontWeight.Medium)
        }
        if (t.reboot) {
            Column {
                Mono("REBOOT", color = c.faint, size = 7.sp, tracking = 1.2.sp)
                Spacer(Modifier.height(5.dp))
                Mono("REQUIRED", color = c.fg, size = 8.sp)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Hairline()
    Spacer(Modifier.height(12.dp))
    val current = vm.values[t.settings.firstOrNull()?.id.orEmpty()]
    KV("CURRENT VALUE", current ?: when {
        reason != null -> reason
        missing -> "NOT INSTALLED"
        else -> "DEFAULT / UNSET"
    })
    if (t.settings.isNotEmpty()) KV("TARGET", t.onValues.joinToString(", "))
    if (t.minRamGb > 0) KV("REQUIRES", "${t.minRamGb} GB RAM")
    if (t.brands.isNotEmpty()) KV("OEM", t.brands.joinToString(", ").uppercase())
    if (t.warn != null) {
        Spacer(Modifier.height(10.dp))
        Column(Modifier.fillMaxWidth().border(1.dp, c.lineStrong, VantaShape).padding(10.dp)) {
            Mono("CAUTION", color = c.fg, size = 8.sp, weight = FontWeight.Medium, tracking = 1.2.sp)
            Spacer(Modifier.height(4.dp))
            Text(t.warn, color = c.dim, style = TextStyle(fontSize = 11.5.sp, lineHeight = 16.sp))
        }
    }
    if (vm.showTechnical) {
        Spacer(Modifier.height(12.dp))
        Mono("COMMANDS", color = c.faint, size = 8.sp, tracking = 1.2.sp)
        Spacer(Modifier.height(6.dp))
        CommandBlock((t.commands() + t.revertPreview()).joinToString("\n"))
    }
    Spacer(Modifier.height(16.dp))
    if (reason != null || missing) {
        Panel {
            Mono(
                if (reason != null) "NOT SUPPORTED · $reason"
                else "NOT INSTALLED · ${t.pkg ?: "package"}",
                color = c.fg, size = 9.sp
            )
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (on) {
                VantaButton("REVERT TO CAPTURED VALUE", { vm.requestRevert(t) }, Modifier.weight(1f), filled = true)
            } else {
                VantaButton(if (t.risk >= 3) "APPLY · HIGH RISK" else "APPLY", { vm.requestApply(t) }, Modifier.weight(1f), filled = true)
            }
            VantaButton("COPY", {
                val ctx = vm.getApplication<android.app.Application>()
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("VANTA commands", (t.commands() + t.revertPreview()).joinToString("\n")))
                vm.flash("Commands copied.")
            }, Modifier.width(76.dp), filled = false)
        }
    }
    Spacer(Modifier.height(8.dp))
    Mono(
        "Snapshot is taken before every write and verified by reading it back.",
        color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 2
    )
}

@Composable
private fun ResolutionSheet(vm: VantaViewModel) {
    val c = LocalV.current
    val native = vm.nativeSize
    val current = vm.currentSize
    val density = vm.currentDensity
    SheetHeader("D", "DISPLAY / SIZE") { vm.sheet = null }
    SheetTitle("Resolution")
    Text(
        "Aspect-correct presets. The panel is validated against the native mode; anything below 50% is refused. A ${vm.guardSeconds}s auto-revert is armed before the change.",
        color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
    )
    Spacer(Modifier.height(12.dp))
    KV("NATIVE", native?.let { "${it.first}×${it.second}" } ?: "READING…")
    KV("CURRENT", current?.let { "${it.first}×${it.second}" } ?: "READING…")
    KV("DENSITY", density?.let { "$it dpi" } ?: "READING…")
    Spacer(Modifier.height(12.dp))
    if (native != null) {
        listOf(100, 90, 85, 75, 66).forEach { pct ->
            val w = even(native.first * pct / 100.0)
            val h = even(native.second * pct / 100.0)
            ChoiceRow(
                "$pct%",
                "${w}×${h}${if (current == (w to h)) " · ACTIVE" else ""}",
                selected = current == (w to h),
                onClick = { vm.applyResolution(w, h) }
            )
        }
        Spacer(Modifier.height(12.dp))
        Hairline()
        Spacer(Modifier.height(10.dp))
        Mono("DENSITY PRESETS", color = c.faint, size = 8.sp, tracking = 1.2.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            density?.let { d ->
                listOf(100, 90, 85).forEach { pct ->
                    val target = ((d * pct / 100.0) / 5.0).roundToInt() * 5
                    VantaChip("${pct}% · $target", false, onClick = { vm.applyDensity(target) })
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        VantaButton("RESET TO NATIVE", { vm.resetDisplay() }, Modifier.fillMaxWidth(), filled = false)
    } else {
        EmptyState("READING PANEL", "Waiting for wm size. Make sure Shizuku is running.")
    }
    Spacer(Modifier.height(10.dp))
    Mono(
        "The screen may flicker once. Keep the app open until you tap KEEP in the guard bar.",
        color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 2
    )
}

@Composable
private fun RefreshSheet(vm: VantaViewModel) {
    val c = LocalV.current
    SheetHeader("D", "DISPLAY / REFRESH") { vm.sheet = null }
    SheetTitle("Refresh rate")
    Text(
        "Only panel modes reported by the display are offered. Locking a rate writes peak and minimum refresh plus the preferred display mode, then verifies the read-back. Auto-revert in ${vm.guardSeconds}s.",
        color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
    )
    Spacer(Modifier.height(12.dp))
    KV("SUPPORTED", vm.refreshRates.joinToString(" · ") { "${it.roundToInt()}" } + " Hz")
    KV("CURRENT", "${vm.stats.refresh.roundToInt()} Hz")
    Spacer(Modifier.height(12.dp))
    vm.refreshRates.forEach { rate ->
        ChoiceRow(
            "${rate.roundToInt()} Hz",
            if (rate == vm.refreshRates.maxOrNull()) "PANEL MAXIMUM" else "PANEL MODE",
            selected = kotlin.math.abs(vm.stats.refresh - rate) < 0.6f,
            onClick = { vm.applyRefresh(rate) }
        )
    }
    Spacer(Modifier.height(12.dp))
    VantaButton("AUTO / RESET", { vm.resetRefresh() }, Modifier.fillMaxWidth(), filled = false)
    Spacer(Modifier.height(10.dp))
    Mono(
        "Higher rates cost battery. Some OEM skins override this value after a reboot; re-apply if needed.",
        color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 2
    )
}

@Composable
private fun DnsSheet(vm: VantaViewModel) {
    val c = LocalV.current
    var selected by remember { mutableStateOf(Tweaks.dnsPresets.firstOrNull { it.mode == vm.dnsMode } ?: Tweaks.dnsPresets.first()) }
    var custom by remember { mutableStateOf("") }
    SheetHeader("N", "NETWORK / DNS") { vm.sheet = null }
    SheetTitle("Private DNS")
    Text(
        "Encrypted DNS without a VPN. Applied at the system level through Settings.Global, verified on read-back, and restorable to the captured values.",
        color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
    )
    Spacer(Modifier.height(10.dp))
    KV("MODE", vm.dnsMode.uppercase())
    KV("HOST", vm.dnsHost.ifBlank { "—" })
    Spacer(Modifier.height(12.dp))
    Tweaks.dnsPresets.forEach { p ->
        ChoiceRow(
            p.label,
            when (p.mode) {
                "off" -> "NO ENCRYPTED DNS"
                "auto" -> "OPPORTUNISTIC / NETWORK DEFAULT"
                else -> p.host
            },
            selected = selected.id == p.id,
            onClick = {
                selected = p
                custom = ""
            }
        )
    }
    Spacer(Modifier.height(10.dp))
    Mono("CUSTOM HOSTNAME (OPTIONAL)", color = c.faint, size = 8.sp, tracking = 1.2.sp)
    Spacer(Modifier.height(6.dp))
    Box(Modifier.fillMaxWidth().border(1.dp, c.line, VantaShape).padding(10.dp)) {
        if (custom.isEmpty()) Mono("dns.example.com", color = c.faint, size = 9.sp)
        BasicTextField(
            value = custom,
            onValueChange = { custom = it },
            singleLine = true,
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = c.fg),
            cursorBrush = SolidColor(c.fg),
            modifier = Modifier.fillMaxWidth()
        )
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VantaButton(
            if (custom.isNotBlank()) "APPLY CUSTOM" else "APPLY ${selected.label}",
            { vm.applyDns(if (custom.isNotBlank()) DnsPreset("custom", "CUSTOM", "hostname", custom) else selected, custom.takeIf { it.isNotBlank() }) },
            Modifier.weight(1f)
        )
        VantaButton("RESTORE", { vm.resetDns() }, Modifier.weight(1f), filled = false)
    }
    Spacer(Modifier.height(10.dp))
    Mono(
        "Some DNS hosts block ads or adult content. Test connectivity after applying.",
        color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 2
    )
}

@Composable
private fun ProfileSheet(vm: VantaViewModel, p: Profile) {
    val c = LocalV.current
    SheetHeader("P", "PROFILE") { vm.sheet = null }
    SheetTitle(p.title)
    Text(p.detail, color = c.dim, style = TextStyle(fontSize = 12.5.sp, lineHeight = 19.sp))
    Spacer(Modifier.height(12.dp))
    p.steps.forEach { step ->
        val t = Tweaks.byId[step.id] ?: return@forEach
        val active = vm.states[t.id] == TweakState.ON
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Mono(if (step.on) "+" else "−", color = c.faint, size = 10.sp, modifier = Modifier.width(16.dp))
            Text(t.title, color = c.fg, style = TextStyle(fontSize = 12.5.sp), modifier = Modifier.weight(1f))
            Mono(if (active) "ON" else "OFF", color = if (active) c.fg else c.faint, size = 8.sp)
        }
        Hairline()
    }
    Spacer(Modifier.height(14.dp))
    VantaButton("APPLY PROFILE", { vm.requestProfile(p) }, Modifier.fillMaxWidth())
}

@Composable
private fun AppSheet(vm: VantaViewModel, app: AppEntry) {
    val c = LocalV.current
    val ctx = LocalContext.current
    val bloat = Tweaks.bloat.firstOrNull { it.pkg == app.pkg }
    SheetHeader("A", "APPLICATION") { vm.sheet = null }
    Spacer(Modifier.height(14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(app.pkg, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, color = c.fg, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium))
            Spacer(Modifier.height(3.dp))
            Mono(app.pkg, color = c.faint, size = 8.sp, maxLines = 2)
        }
    }
    Spacer(Modifier.height(12.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (app.game) StatusPill("GAME", true)
        if (app.system) StatusPill("SYSTEM", false)
        if (!app.enabled) StatusPill("FROZEN", true)
        if (bloat != null) StatusPill("BLOAT LIST", false)
    }
    if (bloat?.note?.isNotBlank() == true) {
        Spacer(Modifier.height(8.dp))
        Text(bloat.note, color = c.dim, style = TextStyle(fontSize = 11.sp, lineHeight = 16.sp))
    }
    Spacer(Modifier.height(16.dp))
    VantaButton("LAUNCH", { vm.launchApp(app) }, Modifier.fillMaxWidth())
    Spacer(Modifier.height(8.dp))
    VantaButton("COMPILE SPEED PROFILE", { vm.requestAppCompileConfirm(app) }, Modifier.fillMaxWidth(), filled = false)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VantaButton("FORCE STOP", { vm.forceStopApp(app) }, Modifier.weight(1f), filled = false)
        VantaButton(if (app.enabled) "FREEZE" else "UNFREEZE", { vm.requestFreeze(app) }, Modifier.weight(1f), filled = false)
    }
    Spacer(Modifier.height(8.dp))
    VantaButton("COPY PACKAGE", {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("package", app.pkg))
        vm.flash("Package name copied.")
    }, Modifier.fillMaxWidth(), filled = false)
    Spacer(Modifier.height(10.dp))
    Mono(
        "Compilation uses cmd package compile. Freezing uses pm disable-user and never deletes data.",
        color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 2
    )
}

@Composable
private fun ChoiceRow(label: String, meta: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalV.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.width(10.dp).height(10.dp).border(1.dp, if (selected) c.fg else c.lineStrong)
                .background(if (selected) c.fg else Color.Transparent)
        )
        Spacer(Modifier.width(12.dp))
        Text(label, color = c.fg, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium), modifier = Modifier.weight(1f))
        Mono(meta, color = c.dim, size = 8.sp, maxLines = 1)
    }
    Hairline()
}

@Composable
fun ConfirmDialog(vm: VantaViewModel) {
    val req = vm.confirm ?: return
    val c = LocalV.current
    var ack by remember(req) { mutableStateOf(false) }
    Dialog(onDismissRequest = { vm.confirm = null }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(c.bg)
                .border(1.dp, c.lineStrong, VantaShape)
                .padding(16.dp)
        ) {
            Mono(if (req.danger) "HIGH RISK / CONFIRM" else "CONFIRM", color = c.faint, size = 8.sp, tracking = 1.4.sp)
            Spacer(Modifier.height(8.dp))
            Text(req.title, color = c.fg, style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = (-0.3).sp))
            Spacer(Modifier.height(8.dp))
            Text(req.body, color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp))
            if (req.command != null) {
                Spacer(Modifier.height(10.dp))
                CommandBlock(req.command)
            }
            if (req.danger) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { ack = !ack },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VantaToggle(ack, { ack = it })
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "I understand this changes system behaviour and can be reverted.",
                        color = c.dim, style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VantaButton("CANCEL", { vm.confirm = null }, Modifier.weight(1f), filled = false)
                VantaButton(req.label, { req.onConfirm() }, Modifier.weight(1f), enabled = !req.danger || ack)
            }
        }
    }
}

@Composable
fun Onboarding(vm: VantaViewModel) {
    val c = LocalV.current
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(c.bg).statusBarsPadding().navigationBarsPadding()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 26.dp)
        ) {
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                VantaMark(Modifier.size(76.dp), c.fg)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Mono("CALIBRATION / 01", color = c.faint, size = 8.sp, tracking = 1.6.sp)
                    Spacer(Modifier.height(7.dp))
                    CalibrationStrip(Modifier.fillMaxWidth().height(18.dp), c.fg)
                    Spacer(Modifier.height(7.dp))
                    Mono("NO NETWORK · NO ACCOUNTS · NO ADS", color = c.dim, size = 7.sp, tracking = 1.1.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "VANTA",
                color = c.fg,
                style = TextStyle(
                    fontFamily = FontFamily.SansSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 46.sp,
                    letterSpacing = 10.sp,
                    lineHeight = 50.sp
                )
            )
            Spacer(Modifier.height(6.dp))
            Mono("ANDROID TUNING CONSOLE", color = c.dim, size = 9.sp, tracking = 2.4.sp)
            Spacer(Modifier.height(20.dp))
            Hairline(strong = true)
            Spacer(Modifier.height(22.dp))
            Text(
                "A black-and-white instrument panel for the settings Android hides. No root, no ads, no accounts, no paid tiers.",
                color = c.fg, style = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp)
            )
            Spacer(Modifier.height(26.dp))
            Step("01", "CONNECT SHIZUKU", "Shizuku runs an ADB shell on-device. Start it once using Wireless debugging on Android 11+, then grant VANTA access. Root also works.")
            Step("02", "EVERY WRITE IS SNAPSHOTTED", "VANTA reads the original value before changing anything, verifies the new value, and restores the snapshot if the ROM refuses it.")
            Step("03", "RISKY CHANGES REVERT", "Display size, density and refresh rate start a visible countdown. Ignore it and the previous state returns automatically — even in the background.")
            Spacer(Modifier.height(10.dp))
            Panel {
                Mono("WHAT VANTA WILL NEVER DO", color = c.faint, size = 8.sp, tracking = 1.4.sp)
                Spacer(Modifier.height(7.dp))
                listOf(
                    "No ads, billing, telemetry or paid features",
                    "No INTERNET permission",
                    "No arbitrary scripts from tweak buttons",
                    "No thermal override without an explicit warning",
                    "No hidden root requirement"
                ).forEach {
                    Text("—  $it", color = c.dim, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 9.sp, lineHeight = 15.sp))
                }
            }
            Spacer(Modifier.height(24.dp))
            VantaButton("GRANT SHIZUKU", {
                if (Shell.shizukuAlive()) vm.requestShizukuPermission() else vm.requestOpenShizuku()
            }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            VantaButton("GET SHIZUKU", {
                runCatching {
                    ctx.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }, Modifier.fillMaxWidth(), filled = false)
            Spacer(Modifier.height(8.dp))
            VantaButton("CONTINUE READ-ONLY", { vm.dismissOnboarding() }, Modifier.fillMaxWidth(), filled = false)
            Spacer(Modifier.height(18.dp))
            Text(
                "Use at your own risk. Forcing unsupported display modes or disabling thermal limits can cause instability or heat. Restore Everything is always one tap away.",
                color = c.faint, style = TextStyle(fontSize = 11.sp, lineHeight = 16.sp)
            )
            Spacer(Modifier.height(30.dp))
        }
    }
}

@Composable
private fun Step(index: String, title: String, body: String) {
    val c = LocalV.current
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), verticalAlignment = Alignment.Top) {
        Mono(index, color = c.faint, size = 9.sp, modifier = Modifier.width(30.dp))
        Column(Modifier.weight(1f)) {
            Mono(title, color = c.fg, size = 9.sp, weight = FontWeight.Medium, tracking = 1.4.sp)
            Spacer(Modifier.height(5.dp))
            Text(body, color = c.dim, style = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp))
        }
    }
    Hairline()
    Spacer(Modifier.height(18.dp))
}

@Composable
fun PendingBar(vm: VantaViewModel) {
    val pending = vm.pending ?: return
    val c = LocalV.current
    val left = pending.secondsLeft()
    Column(
        Modifier
            .fillMaxWidth()
            .background(c.bg)
            .border(1.dp, c.fg)
            .padding(horizontal = 12.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (left > 0) "AUTO-REVERT IN ${left}s" else "REVERTING…",
                color = c.fg,
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            )
            Spacer(Modifier.weight(1f))
            Mono(pending.label, color = c.dim, size = 8.sp, maxLines = 1)
        }
        Spacer(Modifier.height(7.dp))
        ProgressLine((left.toFloat() / vm.guardSeconds.coerceAtLeast(1)).coerceIn(0f, 1f))
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VantaButton("KEEP CHANGES", { vm.keepPending() }, Modifier.weight(1f), compact = true)
            VantaButton("REVERT NOW", { vm.revertPendingNow() }, Modifier.weight(1f), filled = false, compact = true)
        }
    }
}

@Composable
fun ToastBar(vm: VantaViewModel) {
    val c = LocalV.current
    AnimatedVisibility(
        visible = vm.toast != null,
        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
    ) {
        val msg = vm.toast ?: return@AnimatedVisibility
        Row(
            Modifier
                .fillMaxWidth()
                .background(c.inverse, VantaShape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Mono("VANTA", color = c.inverseFg, size = 7.sp, tracking = 1.2.sp)
            Spacer(Modifier.width(8.dp))
            Text(
                msg,
                color = c.inverseFg,
                style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun BusyBar(vm: VantaViewModel) {
    val c = LocalV.current
    AnimatedVisibility(
        visible = vm.busy != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        val busy = vm.busy ?: return@AnimatedVisibility
        Column(
            Modifier.fillMaxWidth().background(c.panel, VantaShape)
                .border(1.dp, c.line, VantaShape).padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mono("RUNNING", color = c.fg, size = 8.sp, weight = FontWeight.Medium, tracking = 1.2.sp)
                Spacer(Modifier.width(8.dp))
                Text(busy, color = c.dim, style = TextStyle(fontSize = 10.sp), modifier = Modifier.weight(1f), maxLines = 1)
                if (vm.progress != null) Mono(vm.progress ?: "", color = c.faint, size = 7.sp, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            ProgressLine(0.45f)
        }
    }
}

private fun even(v: Double): Int {
    val i = v.roundToInt()
    return if (i % 2 == 0) i else i + 1
}
