package dev.vanta.tuner.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

data class Outcome(
    val ok: Boolean,
    val message: String,
    val guard: Boolean = false,
    val reboot: Boolean = false
)

/**
 * The only writer of system settings. Every mutating call:
 *  1. checks OEM / API / RAM / thermal preconditions,
 *  2. snapshots original values,
 *  3. writes, then reads the value back,
 *  4. restores the snapshot if the ROM rejects the write.
 */
class TweakEngine(
    context: Context,
    private val store: Store,
    private val device: DeviceReader
) {
    private val appContext = context.applicationContext

    private fun norm(v: String?): String {
        val s = v?.trim()?.removeSurrounding("'")?.removeSurrounding("\"") ?: ""
        return when (s.lowercase()) {
            "true" -> "1"
            "false" -> "0"
            "" -> "null"
            else -> s
        }
    }

    private fun fail(message: String): Outcome {
        store.addLog(message, false)
        return Outcome(false, message)
    }

    private fun ok(message: String, guard: Boolean = false, reboot: Boolean = false): Outcome {
        store.addLog(message, true)
        return Outcome(true, message, guard, reboot)
    }

    suspend fun readStates(tweaks: List<Tweak>): Map<String, Pair<TweakState, String?>> =
        withContext(Dispatchers.IO) {
            if (Shell.refresh() == ShellMode.NONE) {
                return@withContext tweaks.associate { it.id to (TweakState.UNKNOWN to null) }
            }
            val needPkgs = tweaks.any { it.pkg != null }
            val script = buildString {
                tweaks.forEach { t ->
                    if (t.settings.isNotEmpty()) {
                        t.settings.forEach { k ->
                            append("echo \"__${k.id}=\$(settings get ${k.ns} ${k.key})\"\n")
                        }
                    } else if (t.pkg == null) {
                        t.readCmd?.let { append("echo \"__${t.id}=\$($it)\"\n") }
                    }
                }
                if (needPkgs) {
                    append("echo __vanta_disabled__\n")
                    append("pm list packages -d\n")
                    append("echo __vanta_installed__\n")
                    append("pm list packages\n")
                }
            }
            val res = Shell.exec(script, 45_000)
            if (!res.ok && res.out.isBlank()) {
                return@withContext tweaks.associate { it.id to (TweakState.UNKNOWN to null) }
            }
            val values = mutableMapOf<String, String>()
            val disabled = mutableSetOf<String>()
            val installed = mutableSetOf<String>()
            var section = 0
            res.out.lineSequence().forEach { raw ->
                val line = raw.trim()
                when (line) {
                    "__vanta_disabled__" -> {
                        section = 1
                        return@forEach
                    }
                    "__vanta_installed__" -> {
                        section = 2
                        return@forEach
                    }
                }
                if (line.startsWith("package:")) {
                    val p = line.removePrefix("package:").trim()
                    if (p.isNotEmpty()) {
                        if (section == 1) disabled += p
                        else if (section == 2) installed += p
                    }
                } else if (line.startsWith("__")) {
                    val i = line.indexOf('=')
                    if (i > 2) values[line.substring(2, i)] = line.substring(i + 1).trim()
                }
            }
            val packageDataUsable = !needPkgs || installed.isNotEmpty()
            tweaks.associate { t ->
                when {
                    t.pkg != null -> {
                        val pkg = t.pkg
                        when {
                            !packageDataUsable -> t.id to (TweakState.UNKNOWN to null)
                            !installed.contains(pkg) -> t.id to (TweakState.UNSUPPORTED to null)
                            disabled.contains(pkg) -> t.id to (TweakState.ON to "disabled")
                            else -> t.id to (TweakState.OFF to "enabled")
                        }
                    }
                    t.settings.isNotEmpty() -> {
                        val k = t.settings.first()
                        val raw = values[k.id]
                        val actual = norm(raw)
                        val expected = norm(t.onValues.firstOrNull())
                        val state = when {
                            raw == null -> TweakState.UNKNOWN
                            actual == expected -> TweakState.ON
                            else -> TweakState.OFF
                        }
                        t.id to (state to raw)
                    }
                    t.readCmd != null -> {
                        val raw = values[t.id]
                        val state = when {
                            raw == null -> TweakState.UNKNOWN
                            t.onMarker != null && raw.contains(t.onMarker, ignoreCase = true) -> TweakState.ON
                            else -> TweakState.OFF
                        }
                        t.id to (state to raw)
                    }
                    else -> t.id to (TweakState.UNKNOWN to null)
                }
            }
        }

    suspend fun readState(t: Tweak): Pair<TweakState, String?> = readStates(listOf(t))[t.id] ?: (TweakState.UNKNOWN to null)

    private suspend fun preflight(t: Tweak): String? {
        if (Shell.refresh() == ShellMode.NONE) return "Start Shizuku or grant root first."
        val info = device.info()
        t.unsupportedReason(info)?.let { return it }
        if (t.id == "perf" || t.id == "samsung_gamethermal") {
            val s = device.stats()
            if (s.battery in 1..14) return "Battery below 15%. Charge before applying performance tweaks."
            if (s.tempC >= 45f) return "Device is at ${"%.1f".format(s.tempC)} °C. Let it cool first."
        }
        return null
    }

    suspend fun apply(t: Tweak): Outcome = withContext(Dispatchers.IO) {
        preflight(t)?.let { return@withContext fail(it) }
        val (current, _) = readState(t)
        if (current == TweakState.ON) return@withContext ok("${t.title} is already active.")

        if (t.pkg != null) {
            if (!isPackageInstalled(t.pkg)) {
                return@withContext fail("${t.title} is not installed on this device.")
            }
            val r = Shell.exec("pm disable-user --user 0 ${t.pkg}", 30_000)
            if (!r.ok) {
                return@withContext fail("${t.title} was rejected: ${r.text.ifBlank { "exit ${r.code}" }}")
            }
            delay(180)
            val disabled = Shell.exec("pm list packages -d ${t.pkg}", 8_000)
                .out.contains("package:${t.pkg}")
            if (!disabled) {
                return@withContext fail("${t.title} is not honoured by this ROM. Nothing was left changed.")
            }
            store.setTweakState(t.id, "ON")
            return@withContext ok("${t.title} disabled for user 0.")
        }

        val originals = mutableMapOf<String, String?>()
        for (k in t.settings) {
            val r = Shell.exec(k.getCmd(), 8_000)
            if (!r.ok) return@withContext fail("Could not read ${k.key}: ${r.text}")
            originals[k.id] = r.text.trim().takeIf { it.isNotEmpty() && it != "null" }
        }

        for (cmd in t.commands()) {
            val r = Shell.exec(cmd, 30_000)
            if (!r.ok) {
                rollback(t, originals)
                return@withContext fail("${t.title} was rejected: ${r.text.ifBlank { "exit ${r.code}" }}")
            }
        }
        delay(180)

        val verified = if (t.settings.isNotEmpty()) {
            t.settings.indices.all { i ->
                val expected = t.onValues.getOrNull(i) ?: t.onValues.lastOrNull() ?: "1"
                norm(Shell.exec(t.settings[i].getCmd(), 8_000).text) == norm(expected)
            }
        } else if (t.readCmd != null && t.onMarker != null) {
            Shell.exec(t.readCmd, 12_000).text.contains(t.onMarker, ignoreCase = true)
        } else {
            true
        }

        if (!verified) {
            rollback(t, originals)
            return@withContext fail("${t.title} is not honoured by this ROM. Nothing was left changed.")
        }

        store.saveOriginals(t.id, originals)
        store.setTweakState(t.id, "ON")
        ok(
            buildString {
                append("${t.title} active")
                if (t.reboot) append(" · reboot required")
                if (t.guard) append(" · auto-revert armed")
            },
            guard = t.guard,
            reboot = t.reboot
        )
    }

    suspend fun revert(t: Tweak): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")

        if (t.pkg != null) {
            val r = Shell.exec("pm enable ${t.pkg}", 25_000)
            if (!r.ok) {
                return@withContext fail("${t.title}: package manager refused ${r.text.ifBlank { "exit ${r.code}" }}")
            }
            delay(150)
            val stillDisabled = Shell.exec("pm list packages -d ${t.pkg}", 8_000)
                .out.contains("package:${t.pkg}")
            store.setTweakState(t.id, "OFF")
            return@withContext if (stillDisabled) {
                fail("${t.title} is still disabled. Re-enable it from Apps or with pm enable ${t.pkg}.")
            } else {
                ok("${t.title} re-enabled.")
            }
        }

        val originals = store.originals(t.id)
        var problem: String? = null
        for (cmd in t.offCmd) {
            val r = Shell.exec(cmd, 30_000)
            if (!r.ok) problem = r.text
        }
        restore(t, originals)
        store.setTweakState(t.id, "OFF")
        store.clearOriginals(t.id)
        if (problem != null) fail("${t.title}: revert reported ${problem.ifBlank { "an error" }}")
        else ok("${t.title} reverted to the captured original.")
    }

    private suspend fun restore(t: Tweak, originals: Map<String, String?>) {
        t.settings.forEach { k ->
            val original = originals[k.id]
            if (original == null) Shell.exec(k.delCmd(), 8_000)
            else Shell.exec(k.putCmd(original), 8_000)
        }
    }

    /** Undo a partially applied tweak, including command-only tweaks. */
    private suspend fun rollback(t: Tweak, originals: Map<String, String?>) {
        t.pkg?.let { Shell.exec("pm enable $it", 20_000) }
        t.offCmd.forEach { Shell.exec(it, 20_000) }
        restore(t, originals)
    }

    suspend fun applySteps(steps: List<Step>): Outcome = withContext(Dispatchers.IO) {
        var applied = 0
        var skipped = 0
        val failures = mutableListOf<String>()
        for (step in steps) {
            val t = Tweaks.byId[step.id] ?: continue
            if (t.unsupportedReason(device.info()) != null) {
                skipped++
                continue
            }
            val desired = if (step.on) TweakState.ON else TweakState.OFF
            val (current, _) = readState(t)
            if (current == desired) {
                skipped++
                continue
            }
            val out = if (step.on) apply(t) else revert(t)
            if (out.ok) applied++ else failures += t.title
        }
        val msg = buildString {
            append("$applied applied · $skipped already set")
            if (failures.isNotEmpty()) append(" · failed: ${failures.joinToString(", ")}")
        }
        if (failures.isEmpty()) ok(msg) else fail(msg)
    }

    suspend fun revertAll(): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        var count = 0
        store.activeIds().forEach { id ->
            Tweaks.byId[id]?.let { t ->
                if (t.pkg != null) {
                    Shell.exec("pm enable ${t.pkg}", 20_000)
                } else {
                    val originals = store.originals(id)
                    t.offCmd.forEach { Shell.exec(it, 20_000) }
                    restore(t, originals)
                    store.clearOriginals(id)
                }
                store.setTweakState(id, "OFF")
                count++
            }
        }
        resetDisplayRaw()
        resetRefreshRaw()
        resetDnsRaw()
        store.clearPending()
        GuardService.cancel(appContext)
        ok("Restored $count tweaks, display, refresh rate and DNS to stock.")
    }

    // ---------- DISPLAY ----------

    suspend fun nativeResolution(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val out = Shell.exec("wm size", 8_000).out
        val physical = Regex("Physical size:\\s*(\\d+)x(\\d+)").find(out)
        if (physical != null) {
            physical.groupValues[1].toInt() to physical.groupValues[2].toInt()
        } else {
            device.currentSize()
        }
    }

    suspend fun currentResolution(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val out = Shell.exec("wm size", 8_000).out
        val override = Regex("Override size:\\s*(\\d+)x(\\d+)").find(out)
        if (override != null) override.groupValues[1].toInt() to override.groupValues[2].toInt()
        else {
            val physical = Regex("Physical size:\\s*(\\d+)x(\\d+)").find(out)
            if (physical != null) physical.groupValues[1].toInt() to physical.groupValues[2].toInt()
            else device.currentSize()
        }
    }

    suspend fun currentDensity(): Int = withContext(Dispatchers.IO) {
        val out = Shell.exec("wm density", 8_000).out
        Regex("Override density:\\s*(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("Physical density:\\s*(\\d+)").find(out)?.groupValues?.get(1)?.toIntOrNull()
            ?: device.densityDpi()
    }

    private suspend fun sizeOverride(): String? =
        Regex("Override size:\\s*(\\d+)x(\\d+)")
            .find(Shell.exec("wm size", 8_000).out)
            ?.let { "${it.groupValues[1]}x${it.groupValues[2]}" }

    private suspend fun densityOverride(): Int? =
        Regex("Override density:\\s*(\\d+)")
            .find(Shell.exec("wm density", 8_000).out)
            ?.groupValues?.get(1)?.toIntOrNull()

    private suspend fun snapshotDisplayIfNeeded() {
        if (store.hasDisplaySnapshot()) return
        store.saveDisplaySnapshot(sizeOverride(), densityOverride())
    }

    suspend fun applyResolution(w: Int, h: Int): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        store.pending()?.let {
            return@withContext fail("${it.label} is still waiting for KEEP. Keep or revert it first.")
        }
        val (nw, nh) = nativeResolution()
        if (w < 480 || h < 480) return@withContext fail("Resolution is too small.")
        if (w > nw || h > nh) return@withContext fail("Resolution cannot exceed the native ${nw}×${nh} panel.")
        if (w.toDouble() / nw < 0.5 || h.toDouble() / nh < 0.5) {
            return@withContext fail("Refused: below 50% of native resolution is unsafe.")
        }
        snapshotDisplayIfNeeded()
        Shell.exec("wm size ${w}x${h}", 15_000)
        delay(350)
        val applied = currentResolution()
        if (applied.first != w || applied.second != h) {
            restoreDisplayRaw()
            return@withContext fail("The display rejected ${w}×${h}. Previous size restored.")
        }
        val seconds = store.guardSeconds
        store.setPending(Pending("display", emptyList(), System.currentTimeMillis() + seconds * 1000L, "Resolution ${w}×${h}"))
        GuardService.start(appContext, "display", emptyList(), "Resolution ${w}×${h}", seconds)
        ok("Resolution set to ${w}×${h}. Auto-revert in ${seconds}s unless kept.", guard = true)
    }

    suspend fun applyDensity(dpi: Int): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        store.pending()?.let {
            return@withContext fail("${it.label} is still waiting for KEEP. Keep or revert it first.")
        }
        if (dpi !in 200..640) return@withContext fail("DPI must stay between 200 and 640.")
        val before = currentDensity()
        if (dpi.toDouble() / before < 0.65 || dpi.toDouble() / before > 1.45) {
            return@withContext fail("Refused: change is larger than 35% from the current density.")
        }
        snapshotDisplayIfNeeded()
        Shell.exec("wm density $dpi", 15_000)
        delay(300)
        if (currentDensity() != dpi) {
            restoreDisplayRaw()
            return@withContext fail("The display rejected density $dpi. Previous density restored.")
        }
        val seconds = store.guardSeconds
        store.setPending(Pending("display", emptyList(), System.currentTimeMillis() + seconds * 1000L, "Density ${dpi} dpi"))
        GuardService.start(appContext, "display", emptyList(), "Density ${dpi} dpi", seconds)
        ok("Density set to $dpi. Auto-revert in ${seconds}s unless kept.", guard = true)
    }

    suspend fun resetDisplay(): Outcome = withContext(Dispatchers.IO) {
        resetDisplayRaw()
        if (store.pending()?.kind == "display") {
            store.clearPending()
            GuardService.cancel(appContext)
        }
        ok("Display size and density reset to native.")
    }

    private suspend fun resetDisplayRaw() {
        Shell.exec("wm size reset", 15_000)
        Shell.exec("wm density reset", 15_000)
        store.clearDisplaySnapshot()
    }

    /** Undo a guarded display change, restoring an override that existed before it. */
    private suspend fun restoreDisplayRaw() {
        val snap = store.displaySnapshot()
        if (snap == null) {
            resetDisplayRaw()
            return
        }
        val (size, density) = snap
        if (size == null) Shell.exec("wm size reset", 15_000)
        else Shell.exec("wm size $size", 15_000)
        if (density == null) Shell.exec("wm density reset", 15_000)
        else Shell.exec("wm density $density", 15_000)
        store.clearDisplaySnapshot()
    }

    // ---------- REFRESH ----------

    suspend fun applyRefresh(rate: Float): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        store.pending()?.let {
            return@withContext fail("${it.label} is still waiting for KEEP. Keep or revert it first.")
        }
        val supported = device.supportedRefreshRates()
        val match = supported.firstOrNull { abs(it - rate) < 0.6f }
            ?: return@withContext fail("${"%.0f".format(rate)} Hz is not a supported panel mode.")
        val peakRes = Shell.exec("settings get system peak_refresh_rate", 8_000)
        val minRes = Shell.exec("settings get system min_refresh_rate", 8_000)
        val peak = peakRes.text.takeIf { peakRes.ok && it != "null" && it.toFloatOrNull() != null }
        val min = minRes.text.takeIf { minRes.ok && it != "null" && it.toFloatOrNull() != null }
        store.lastRefreshPeak = peak
        store.lastRefreshMin = min

        Shell.exec("settings put system peak_refresh_rate ${"%.1f".format(match)}", 10_000)
        Shell.exec("settings put system min_refresh_rate ${"%.1f".format(match)}", 10_000)
        val modeId = device.displayModeIdFor(match)
        if (modeId != null) {
            store.lastRefreshMode = device.displayModeIdFor(device.stats().refresh) ?: -1
            Shell.exec("cmd display set-user-preferred-display-mode $modeId", 10_000)
        }
        delay(250)
        val actual = Shell.exec("settings get system peak_refresh_rate", 8_000).text
        if (actual.toFloatOrNull()?.let { abs(it - match) < 0.6f } != true) {
            resetRefreshRaw()
            return@withContext fail("This ROM rejected the refresh-rate lock. Previous setting restored.")
        }
        val seconds = store.guardSeconds
        store.setPending(Pending("refresh", emptyList(), System.currentTimeMillis() + seconds * 1000L, "Refresh ${"%.0f".format(match)} Hz"))
        GuardService.start(appContext, "refresh", emptyList(), "Refresh ${"%.0f".format(match)} Hz", seconds)
        ok("Refresh locked to ${"%.0f".format(match)} Hz. Auto-revert in ${seconds}s unless kept.", guard = true)
    }

    suspend fun resetRefresh(): Outcome = withContext(Dispatchers.IO) {
        resetRefreshRaw()
        if (store.pending()?.kind == "refresh") {
            store.clearPending()
            GuardService.cancel(appContext)
        }
        ok("Refresh rate returned to automatic.")
    }

    private suspend fun resetRefreshRaw() {
        val peak = store.lastRefreshPeak
        val min = store.lastRefreshMin
        if (peak == null) Shell.exec("settings delete system peak_refresh_rate", 8_000)
        else Shell.exec("settings put system peak_refresh_rate ${Shell.q(peak)}", 8_000)
        if (min == null) Shell.exec("settings delete system min_refresh_rate", 8_000)
        else Shell.exec("settings put system min_refresh_rate ${Shell.q(min)}", 8_000)
        val mode = store.lastRefreshMode
        if (mode >= 0) Shell.exec("cmd display set-user-preferred-display-mode $mode", 8_000)
        store.lastRefreshPeak = null
        store.lastRefreshMin = null
        store.lastRefreshMode = -1
    }

    suspend fun currentRefresh(): Pair<String, String> = withContext(Dispatchers.IO) {
        val peak = Shell.exec("settings get system peak_refresh_rate", 8_000).text
        val min = Shell.exec("settings get system min_refresh_rate", 8_000).text
        peak to min
    }

    // ---------- DNS ----------

    suspend fun currentDns(): Pair<String, String> = withContext(Dispatchers.IO) {
        val mode = Shell.exec("settings get global private_dns_mode", 8_000).text
        val host = Shell.exec("settings get global private_dns_specifier", 8_000).text
        mode to host
    }

    suspend fun applyDns(preset: DnsPreset, customHost: String? = null): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        val (mode, host) = currentDns()
        store.saveOriginals("dns", mapOf(
            "global/private_dns_mode" to mode.takeIf { it != "null" },
            "global/private_dns_specifier" to host.takeIf { it != "null" }
        ))
        val targetHost = customHost?.trim()?.takeIf { it.isNotBlank() } ?: preset.host
        if (preset.mode == "hostname" && targetHost.isBlank()) return@withContext fail("Enter a DNS hostname.")
        if (preset.mode == "hostname" && !targetHost.matches(Regex("^[A-Za-z0-9.-]{3,253}$"))) {
            return@withContext fail("That hostname is not valid.")
        }
        Shell.exec("settings put global private_dns_mode ${Shell.q(preset.mode)}", 10_000)
        if (preset.mode == "hostname") {
            Shell.exec("settings put global private_dns_specifier ${Shell.q(targetHost)}", 10_000)
        } else {
            Shell.exec("settings delete global private_dns_specifier", 8_000)
        }
        delay(200)
        val readBack = Shell.exec("settings get global private_dns_mode", 8_000).text
        if (readBack != preset.mode) {
            restoreDns(store.originals("dns"))
            return@withContext fail("The ROM rejected the DNS change. Previous values restored.")
        }
        store.setTweakState("dns", "ON")
        ok(
            if (preset.mode == "hostname") "Private DNS set to $targetHost."
            else "Private DNS set to ${preset.label.lowercase()}."
        )
    }

    suspend fun resetDns(): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        resetDnsRaw()
        store.setTweakState("dns", "OFF")
        ok("Private DNS restored to its captured value.")
    }

    private suspend fun resetDnsRaw() {
        val originals = store.originals("dns")
        if (originals.isEmpty()) {
            Shell.exec("settings delete global private_dns_mode", 8_000)
            Shell.exec("settings delete global private_dns_specifier", 8_000)
        } else {
            restoreDns(originals)
        }
        store.clearOriginals("dns")
        store.setTweakState("dns", "OFF")
    }

    private suspend fun restoreDns(originals: Map<String, String?>) {
        val mode = originals["global/private_dns_mode"]
        val host = originals["global/private_dns_specifier"]
        if (mode == null) Shell.exec("settings delete global private_dns_mode", 8_000)
        else Shell.exec("settings put global private_dns_mode ${Shell.q(mode)}", 8_000)
        if (host == null) Shell.exec("settings delete global private_dns_specifier", 8_000)
        else Shell.exec("settings put global private_dns_specifier ${Shell.q(host)}", 8_000)
    }

    // ---------- PENDING / RECOVERY ----------

    suspend fun revertPending(): Outcome = withContext(Dispatchers.IO) {
        val p = store.pending() ?: return@withContext ok("No pending change.")
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext fail("Pending change could not be reverted yet: start Shizuku or root.")
        }
        when (p.kind) {
            "display" -> restoreDisplayRaw()
            "refresh" -> resetRefreshRaw()
            else -> p.ids.forEach { id -> Tweaks.byId[id]?.let { revert(it) } }
        }
        store.clearPending()
        GuardService.cancel(appContext)
        ok("Auto-reverted: ${p.label}.")
    }

    suspend fun recoverOnLaunch(): Pending? = withContext(Dispatchers.IO) {
        val p = store.pending() ?: return@withContext null
        if (p.deadline <= System.currentTimeMillis()) {
            revertPending()
            null
        } else {
            GuardService.start(appContext, p.kind, p.ids, p.label, p.secondsLeft().toInt().coerceAtLeast(1))
            p
        }
    }

    // ---------- ONE-SHOT ACTIONS ----------

    suspend fun runAction(
        action: OneShot,
        onLine: (suspend (String) -> Unit)? = null
    ): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        val res = if (onLine == null) Shell.exec(action.cmd, action.timeoutMs)
        else Shell.execStream(action.cmd, action.timeoutMs, onLine)
        if (res.ok) ok("${action.title} complete.")
        else fail("${action.title}: ${res.text.ifBlank { "exit ${res.code}" }}")
    }

    suspend fun exec(cmd: String, timeoutMs: Long = 60_000): ShellResult =
        Shell.exec(cmd, timeoutMs)

    suspend fun execStream(cmd: String, timeoutMs: Long, onLine: suspend (String) -> Unit): ShellResult =
        Shell.execStream(cmd, timeoutMs, onLine)

    suspend fun setAppCompile(pkg: String, onLine: suspend (String) -> Unit): Outcome =
        withContext(Dispatchers.IO) {
            if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
            val res = Shell.execStream("cmd package compile -m speed-profile -f $pkg", 240_000, onLine)
            if (res.ok) ok("Compiled $pkg with speed profile.")
            else fail("Compile failed: ${res.text.ifBlank { "exit ${res.code}" }}")
        }

    suspend fun setAppEnabled(pkg: String, enabled: Boolean): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        val cmd = if (enabled) "pm enable $pkg" else "pm disable-user --user 0 $pkg"
        val res = Shell.exec(cmd, 25_000)
        if (res.ok) ok(if (enabled) "Unfroze $pkg." else "Froze $pkg.")
        else fail("Package manager refused: ${res.text.ifBlank { "exit ${res.code}" }}")
    }

    suspend fun forceStop(pkg: String): Outcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext fail("Start Shizuku or grant root first.")
        val res = Shell.exec("am force-stop $pkg", 15_000)
        if (res.ok) ok("Stopped $pkg.") else fail("Could not stop $pkg.")
    }

    suspend fun appEnabled(pkg: String): Boolean = withContext(Dispatchers.IO) {
        val out = Shell.exec("pm list packages -d $pkg", 8_000).out
        !out.contains("package:$pkg")
    }

    suspend fun isPackageInstalled(pkg: String): Boolean = withContext(Dispatchers.IO) {
        Shell.exec("pm list packages $pkg", 8_000).out.contains("package:$pkg")
    }

    fun roundToEven(v: Int): Int = (v / 2.0).roundToInt() * 2
}
