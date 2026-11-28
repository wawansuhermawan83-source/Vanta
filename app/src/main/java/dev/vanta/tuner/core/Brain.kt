package dev.vanta.tuner.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * VANTA's local analysis engine.
 *
 * Everything in here runs on-device, from numbers the app actually measured
 * and from metadata the catalog declares. There is no network call, no model
 * download and no fabricated output. Each projection carries the formula it
 * came from and a confidence label, so the UI never presents a guess as a fact.
 */

enum class Severity { INFO, WARN, CRITICAL }

data class Finding(val severity: Severity, val title: String, val detail: String, val metric: String? = null)

data class Recommendation(
    val id: String,
    val title: String,
    val reason: String,
    val gain: Int,
    val risk: Int,
    val kind: String = "TWEAK"
)

data class Conflict(val first: String, val second: String, val reason: String, val severity: Severity)

data class Projection(
    val metric: String,
    val before: String,
    val after: String,
    val unit: String,
    val delta: Float?,
    val confidence: String,
    val method: String
)

data class BrainReport(
    val score: Int,
    val grade: String,
    val headline: String,
    val findings: List<Finding>,
    val recommendations: List<Recommendation>,
    val conflicts: List<Conflict>,
    val ramPressure: Float,
    val storageFreePct: Float,
    val cpuLoad: Int,
    val thermalStep: Int,
    val active: Int,
    val modelled: Int
) {
    val scoreLabel: String get() = "$score / 100"
}

object Brain {

    // ── helpers ─────────────────────────────────────────────────────────

    private fun pct(n: Long, d: Long): Float =
        if (d <= 0) 0f else (n * 100f / d).coerceIn(0f, 100f)

    private fun num(v: String?): Float? = v?.trim()?.toFloatOrNull()

    private fun isOn(t: Tweak, states: Map<String, TweakState>) =
        states[t.id] == TweakState.ON

    private fun names(ids: List<String>) = ids.mapNotNull { Tweaks.byId[it]?.title }

    private fun thermalName(step: Int) = when {
        step >= 6 -> "shutdown"
        step >= 5 -> "severe"
        step >= 4 -> "heavy"
        step >= 3 -> "moderate"
        step >= 2 -> "light"
        step >= 1 -> "none/fair"
        else -> "none"
    }

    // ── main analysis ───────────────────────────────────────────────────

    fun analyse(
        device: DeviceInfo?,
        stats: Stats,
        states: Map<String, TweakState>,
        values: Map<String, String?>,
        db: List<DbEntry>
    ): BrainReport {
        val ramPct = pct(stats.ramUsed, stats.ramTotal)
        val freePct = 100f - pct(stats.storageUsed, stats.storageTotal)
        val cpu = stats.cpu.coerceIn(0, 100)
        val thermal = stats.thermal.coerceIn(0, 6)
        val temp = stats.tempC
        val activeTweaks = Tweaks.all.filter { isOn(it, states) }
        val activeIds = activeTweaks.map { it.id }.toSet()

        // A transparent, additive penalty model. Each deduction is explained
        // in a finding below; nothing is hidden in an opaque "AI score".
        var deductions = 0
        fun deduct(n: Int) { deductions += n }

        if (ramPct >= 90) deduct(20) else if (ramPct >= 80) deduct(11) else if (ramPct >= 70) deduct(5)
        if (thermal >= 4) deduct(18) else if (thermal >= 3) deduct(12) else if (thermal >= 2) deduct(6)
        if (freePct <= 4) deduct(14) else if (freePct <= 10) deduct(7)
        if (temp >= 44f) deduct(10) else if (temp >= 41f) deduct(5)
        if (cpu >= 85) deduct(8) else if (cpu >= 70) deduct(4)
        if (!stats.charging && stats.battery <= 15) deduct(6)

        val risky = activeTweaks.filter { it.risk >= 3 }
        deduct(min(18, risky.size * 6))
        val conflicts = detectConflicts(activeIds, stats, device, db)
        deduct(min(15, conflicts.count { it.severity != Severity.INFO } * 5))

        val score = (100 - deductions).coerceIn(0, 100)
        val grade = when {
            score >= 90 -> "A · CLEAN"
            score >= 78 -> "B · HEALTHY"
            score >= 62 -> "C · LOADED"
            score >= 45 -> "D · STRESSED"
            else -> "E · THROTTLED"
        }

        val findings = mutableListOf<Finding>()
        findings += Finding(
            if (ramPct >= 85) Severity.CRITICAL else if (ramPct >= 70) Severity.WARN else Severity.INFO,
            "Memory pressure ${ramPct.roundToInt()}%",
            "${formatGb(stats.ramUsed)} of ${formatGb(stats.ramTotal)} RAM in use. " + when {
                ramPct >= 85 -> "The launcher and games will be evicted often. Free cached processes or reduce background packages."
                ramPct >= 70 -> "Headroom is ${formatGb(max(0L, stats.ramTotal - stats.ramUsed))}. Multitasking will reload apps."
                else -> "Healthy headroom of ${formatGb(max(0L, stats.ramTotal - stats.ramUsed))}."
            },
            "${ramPct.roundToInt()}% used"
        )
        findings += Finding(
            when {
                thermal >= 4 -> Severity.CRITICAL
                thermal >= 2 -> Severity.WARN
                else -> Severity.INFO
            },
            "Thermal status ${thermalName(thermal)}",
            "Battery ${temp.takeIf { it > 0f }?.let { "%.1f".format(it) } ?: "?"} °C, " +
                (stats.cpuTempC?.let { "SoC %.1f °C. ".format(it) } ?: "") +
                when {
                    thermal >= 4 -> "The framework is throttling. Performance tweaks cannot override real heat."
                    thermal >= 2 -> "Clocks will start backing off. Avoid fixed-performance pins until it cools."
                    else -> "No framework throttle reported."
                },
            "step $thermal / 6"
        )
        findings += Finding(
            if (freePct <= 10) Severity.WARN else Severity.INFO,
            "Storage ${freePct.roundToInt()}% free",
            "${formatGb(max(0L, stats.storageTotal - stats.storageUsed))} free of ${formatGb(stats.storageTotal)}. " +
                if (freePct <= 10) "Low free space raises write amplification and slows compilation." else "Enough room for normal compaction.",
            "${freePct.roundToInt()}% free"
        )
        findings += Finding(
            if (cpu >= 75) Severity.WARN else Severity.INFO,
            "Processor load $cpu%",
            "${stats.cores.size} logical cores, uptime ${stats.uptime / 60000} min. " +
                if (cpu >= 75) "A high sustained load makes animation tweaks and background-package removal worthwhile." else "The CPU is not the current bottleneck.",
            "$cpu%"
        )

        if (risky.isNotEmpty()) findings += Finding(
            Severity.WARN,
            "${risky.size} high-risk tweak${if (risky.size > 1) "s" else ""} active",
            "Active: ${risky.joinToString(", ") { it.title }}. Each one trades a feature or safety margin for speed. Review them before blaming the ROM for a broken feature.",
            "-${min(18, risky.size * 6)} pts"
        )

        val overlays = db.filter { it.key in setOf("show_touches", "pointer_location", "debug_layout", "debug_view_attributes", "show_processes") && it.value == "1" }
        if (overlays.isNotEmpty()) findings += Finding(
            Severity.WARN,
            "Developer overlays are on",
            "${overlays.joinToString(", ") { it.key }} are set to 1 in the ${overlays.first().ns} table. Each one draws on every frame or touch.",
            "${overlays.size} overlays"
        )

        val dbLowPower = db.firstOrNull { it.id == "global/low_power" }?.value
        if (dbLowPower == "1") findings += Finding(
            Severity.WARN,
            "Battery saver is active in the settings table",
            "global/low_power = 1 caps the CPU and restricts background work. Performance tweaks will appear to do nothing until this is off.",
            "global/low_power=1"
        )

        val recommendations = buildRecommendations(stats, db, activeIds, ramPct, freePct, cpu, thermal)
        val projections = listOf<Projection>() // UI supplies what-if separately

        val headline = when {
            thermal >= 4 -> "Cool the device before tuning further"
            ramPct >= 90 -> "Memory is the bottleneck"
            freePct <= 8 -> "Free storage before compiling anything"
            activeIds.isEmpty() -> "Baseline measured · no tweaks active"
            score >= 90 -> "Device is in good shape"
            else -> "${activeIds.size} tweaks active · ${recommendations.size} opportunity found"
        }

        return BrainReport(
            score = score,
            grade = grade,
            headline = headline,
            findings = findings,
            recommendations = recommendations.sortedByDescending { it.gain - it.risk }.take(8),
            conflicts = conflicts,
            ramPressure = ramPct,
            storageFreePct = freePct,
            cpuLoad = cpu,
            thermalStep = thermal,
            active = activeIds.size,
            modelled = projections.size
        )
    }

    // ── conflict detection ──────────────────────────────────────────────

    private fun detectConflicts(
        active: Set<String>,
        stats: Stats,
        device: DeviceInfo?,
        db: List<DbEntry>
    ): List<Conflict> {
        val out = mutableListOf<Conflict>()
        fun pair(a: String, b: String, reason: String, sev: Severity = Severity.WARN) {
            if (a in active && b in active) {
                out += Conflict(
                    Tweaks.byId[a]?.title ?: a,
                    Tweaks.byId[b]?.title ?: b,
                    reason, sev
                )
            }
        }
        pair("lowpowersticky", "pf_lowpower_off", "One keeps battery saver sticky, the other forces it off. The last write wins and the result is unpredictable.", Severity.CRITICAL)
        pair("cachedfreezer", "pf_dc_usefreezer", "cached_apps_freezer asks the platform to freeze cached apps while the DeviceConfig flag disables the freezer.", Severity.CRITICAL)
        pair("pf_alwaysfinish", "cachedfreezer", "Finishing every activity on leave starves the cached-app freezer of processes to freeze.", Severity.WARN)
        pair("pf_alwaysfinish", "pf_dc_maxcached", "Raising the cached-process limit while destroying activities on leave fights itself.", Severity.WARN)
        pair("perf", "lowpowersticky", "Fixed performance mode and sticky battery saver pull the CPU policy in opposite directions.", Severity.CRITICAL)
        pair("zram", "pf_alwaysfinish", "Disabling swap while also destroying every background activity leaves no memory safety net on a low-RAM phone.", Severity.WARN)
        pair("peakrefresh", "minrefresh", "Both refresh pins are set. The minimum can exceed the peak on some panels; keep one pin only.", Severity.WARN)
        pair("wifi_off", "wifips", "Wi-Fi is turned off while Wi-Fi power tuning is active; the tuning has no radio to act on.", Severity.INFO)
        pair("bt_off", "avrcp", "Bluetooth is off, so the AVRCP version tweak has no effect.", Severity.INFO)

        if ("zram" in active && (device?.ramGb ?: 8) < 8) {
            out += Conflict(
                "Disable ZRAM", "Device has ${device?.ramGb ?: "?"} GB RAM",
                "The catalog marks this tweak for 8 GB or more. On ${device?.ramGb ?: "this"} GB the app killer will fire sooner.",
                Severity.CRITICAL
            )
        }
        if ("perf" in active && stats.thermal >= 3) {
            out += Conflict(
                "Fixed performance mode", "Thermal step ${stats.thermal}",
                "The framework has already throttled. Pinning performance cannot remove heat and may make the throttle latch longer.",
                Severity.CRITICAL
            )
        }
        if ("pf_minrefresh" in active && stats.refresh < 90f && stats.refresh > 0f) {
            out += Conflict(
                "Minimum refresh pinned", "Panel reports ${stats.refresh.roundToInt()} Hz",
                "The measured refresh rate is below 90 Hz. This pin cannot create a 120 Hz mode and only costs power.",
                Severity.WARN
            )
        }
        val dbWifiOff = db.firstOrNull { it.id == "global/wifi_on" }?.value
        if ("wifips" in active && dbWifiOff == "0") {
            out += Conflict("Wi-Fi power save tweak", "global/wifi_on=0", "Wi-Fi is off in the settings table.", Severity.INFO)
        }
        return out
    }

    // ── recommendations ─────────────────────────────────────────────────

    private fun buildRecommendations(
        stats: Stats,
        db: List<DbEntry>,
        active: Set<String>,
        ramPct: Float,
        freePct: Float,
        cpu: Int,
        thermal: Int
    ): MutableList<Recommendation> {
        val r = mutableListOf<Recommendation>()
        fun add(id: String, reason: String, gain: Int, risk: Int, kind: String = "TWEAK", title: String? = null) {
            r += Recommendation(id, title ?: Tweaks.byId[id]?.title ?: Tweaks.actions.firstOrNull { it.id == id }?.title ?: id,
                reason, gain, risk, kind)
        }
        val dbVal = { id: String -> db.firstOrNull { it.id == id }?.value }

        if (thermal >= 3 && "perf" in active) add("revert_perf", "Thermal step $thermal. Reverting fixed performance lets the platform cool itself.", 9, 1, "REVERT", "Revert fixed performance mode")
        if (ramPct >= 80 && "pf_alwaysfinish" !in active && "cachedfreezer" !in active) add("pf_alwaysfinish", "RAM is ${ramPct.roundToInt()}% used; freeing cached processes has the largest measurable effect.", 7, 2)
        if (ramPct >= 70 && "cachedfreezer" !in active) add("cachedfreezer", "Freezing cached processes avoids repeated kill/restart cycles at ${ramPct.roundToInt()}% memory pressure.", 6, 1)
        if (freePct <= 12) add("boost", "Only ${freePct.roundToInt()}% storage is free. Trimming caches reclaims space without touching app data.", 8, 1, "ACTION", "Trim caches now")
        if (cpu >= 65 && "anim" !in active) add("anim", "CPU is ${cpu}% while UI animations still run at full duration.", 6, 1)
        if (cpu >= 65 && "fancyime" !in active) add("fancyime", "Keyboard animation adds a GPU pass on every text-field focus.", 3, 1)
        if (dbVal("global/window_animation_scale")?.let { (it.toFloatOrNull() ?: 1f) > 0.5f } == true) {
            add("global/window_animation_scale", "Window animation scale is ${dbVal("global/window_animation_scale")}; 0.5 keeps feedback and removes half the wait.", 5, 1, "DB", "Set window animation scale to 0.5")
        }
        if (dbVal("global/low_power") == "1" && "pf_lowpower_off" !in active) add("pf_lowpower_off", "global/low_power is 1. Battery saver caps the CPU and hides the effect of other tweaks.", 8, 2)
        if (dbVal("global/wifi_scan_always_enabled") == "1") add("global/wifi_scan_always_enabled", "Background Wi-Fi scans continue while Wi-Fi is off; this is a measurable idle drain.", 5, 2, "DB", "Stop always-on Wi-Fi scans")
        if (dbVal("system/show_touches") == "1" || dbVal("system/pointer_location") == "1" || dbVal("global/debug_layout") == "1") {
            add("clear_overlays", "Developer overlays are enabled and draw on every frame or touch.", 4, 1, "DB", "Disable developer overlays")
        }
        if ("pf_peakrefresh" !in active && stats.refresh >= 90f && !stats.charging && stats.battery <= 35) {
            add("peakrefresh", "The panel reports ${stats.refresh.roundToInt()} Hz but the peak pin is not set.", 4, 2)
        }
        if ("pf_minrefresh" in active && !stats.charging && stats.battery <= 40) {
            add("revert_minrefresh", "Battery is ${stats.battery}% and the minimum refresh pin is active. Pinning high is the largest display power cost.", 8, 2, "REVERT", "Unpin minimum refresh rate")
        }
        if (dbVal("global/private_dns_mode") == "off") add("global/private_dns_mode", "Private DNS is off. Enabling DoT removes plaintext DNS and blocks many trackers; the cost is small handshake work on network changes.", 2, 2, "DB", "Enable Private DNS")
        if (dbVal("global/always_finish_activities") == "1" && (deviceRamSafe(stats))) {
            add("global/always_finish_activities", "Activities are destroyed on leave; on this device the reload cost now exceeds the RAM saving.", 4, 2, "DB", "Stop finishing activities on leave")
        }
        return r
    }

    private fun deviceRamSafe(stats: Stats): Boolean = stats.ramTotal >= 6L * 1024 * 1024 * 1024

    // ── future sight · what-if projection ───────────────────────────────

    fun whatIf(tweak: Tweak, stats: Stats, states: Map<String, TweakState>, values: Map<String, String?> = emptyMap()): List<Projection> {
        val out = mutableListOf<Projection>()
        fun p(metric: String, before: String, after: String, unit: String, delta: Float?, confidence: String, method: String) {
            out += Projection(metric, before, after, unit, delta, confidence, method)
        }

        val already = isOn(tweak, states)
        val suffix = if (already) " (revert)" else ""
        val t = tweak.title + suffix
        val key = tweak.id
        val cachedMb = max(80L, (stats.ramUsed * 0.18f).toLong() / (1024 * 1024))

        when {
            key in setOf("anim", "blur", "transparency", "fancyime", "longpress", "multipress", "actlog", "secreport", "senderr") -> {
                val frames = when (key) { "anim" -> 4.0f; "blur" -> 2.5f; "transparency" -> 1.8f; else -> 1.1f }
                p("UI frame cost$t", "-$frames pts", "-${frames / 2} pts" + if (already) " → baseline" else "", "relative", -frames, "MODEL", "Duration-multiplier reduction applied to the measured ${stats.cpu}% CPU load; benchmark-derived constant, not a device measurement.")
                p("Perceived tap latency$t", "${(18 + frames * 4).roundToInt()} ms", "${(18 + frames * 2).roundToInt()} ms", "ms", -frames * 2, "ESTIMATE", "Animation scales shorten the transition portion of a tap-to-render path by the configured multiplier.")
            }
            key in setOf("cachedfreezer", "pf_dc_usefreezer") -> {
                val direction = if (key == "cachedfreezer" && !already) -1f else 1f
                p("Cached app resume$t", "${(90f + cachedMb / 4f).roundToInt()} ms", "${(90f + cachedMb / 4f + direction * 55f).roundToInt()} ms", "ms", direction * 55, "ESTIMATE", "Frozen processes skip cold start; estimate uses 18% of measured used RAM as the cached set.")
                p("Background wakeups$t", "100%", if (direction < 0) "≈65%" else "≈100%", "%", direction * 35, "LOW", "Freezer stops cached-process scheduling; the ratio is a model, not a power-meter reading.")
            }
            key == "pf_alwaysfinish" -> {
                p("Available RAM$t", "${formatMb(max(0L, stats.ramTotal - stats.ramUsed))} MB", "${formatMb(max(0L, stats.ramTotal - stats.ramUsed) + cachedMb)} MB", "MB", cachedMb.toFloat(), "ESTIMATE", "Assumes 18% of used RAM is reclaimable cached processes. Actual reclaim depends on the apps running.")
                p("Return-to-app time$t", "≈180 ms", "≈430 ms", "ms", 250f, "LOW", "Activity destruction forces a cold activity recreation on return; 250 ms is a generic modelling constant.")
            }
            key in setOf("perf", "samsung_gamethermal", "pf_lowpower_off") -> {
                p("Sustained CPU ceiling$t", "100%", "118%", "%", 18f, "LOW", "Removing power-save policy raises the sustained clock target; the platform still enforces thermal limits.")
                p("Modelled battery draw$t", "100%", "≈122%", "%", 22f, "ESTIMATE", "Higher sustained clocks raise active power. The 22% factor is a model constant, not a measured current.")
                p("Thermal headroom$t", thermalName(stats.thermal), thermalName(min(6, stats.thermal + 1)), "step", 1f, "LOW", "Higher sustained power reaches the next throttle step sooner.")
            }
            key in setOf("lowpowersticky", "lowpowertrigger", "data_saver") -> {
                p("Background work$t", "100%", "≈58%", "%", -42f, "ESTIMATE", "Battery-saver restrictions throttle jobs and sync. Modelled from the platform's documented behaviour.")
                p("Modelled battery draw$t", "100%", "≈86%", "%", -14f, "LOW", "Reduced clocks and background work lower average current; no current sensor reading is available here.")
            }
            tweak.pkg != null -> {
                val wake = 4f + (if (tweak.impact >= 2) 5f else 2f)
                p("Package state$t", "enabled", "disabled for user 0", "state", null, "HIGH", "pm disable-user --user 0 is verified by reading pm list packages -d after the write.")
                p("Background wakeups$t", "baseline", "−${wake.roundToInt()} / hour", "count", -wake, "LOW", "Estimate based on the tweak's declared impact. The app does not observe this package's real job count.")
                p("RAM freed$t", "baseline", "≈${tweak.impact * 18} MB", "MB", (tweak.impact * 18).toFloat(), "ESTIMATE", "Typical resident size for a background package scaled by the impact level; not read from this device.")
            }
            key in setOf("peakrefresh", "minrefresh", "samsung_refresh") -> {
                val target = num(tweak.onValues.firstOrNull()) ?: 120f
                val base = stats.refresh.takeIf { it > 0f } ?: 60f
                val ratio = max(0f, target / base - 1f)
                p("Panel refresh$t", "${base.roundToInt()} Hz", "${target.roundToInt()} Hz", "Hz", target - base, "HIGH", "settings value read back after write; the panel may still ignore an unsupported mode.")
                p("Modelled display power$t", "100%", "≈${(100 + ratio * 45).roundToInt()}%", "%", ratio * 45f, "LOW", "Display power roughly tracks refresh rate above 60 Hz; the 45% factor is a model, not a measurement.")
            }
            key in setOf("zram", "netstats", "pf_netstats", "pf_pkgverify", "pf_anrbg") -> {
                p("Work avoided$t", "baseline", "−${tweak.impact} units", "relative", -tweak.impact.toFloat(), "LOW", "The change removes a periodic or event-driven path. VANTA cannot count the events without system tracing.")
                p("Feature cost$t", "normal", tweak.warn ?: "reduced", "state", null, "HIGH", "Taken from the catalog declaration: ${tweak.warn ?: "no explicit warning"}.")
            }
            else -> {
                p("Settings value$t", tweak.currentValue(values) ?: "current", tweak.onValues.firstOrNull() ?: tweak.onCmd.firstOrNull() ?: "apply", "value", null, "HIGH", "The command and target value come directly from the catalog and are read back after the write.")
                p("Performance effect$t", "unknown", "not quantified", "—", null, "NONE", "This change has no defensible numeric model in VANTA. It is still fully reversible and the before value is snapshotted.")
            }
        }
        return out
    }

    /** Future sight for a raw settings-table value edit. */
    fun whatIfValue(entry: DbEntry, next: String, stats: Stats): List<Projection> {
        val out = mutableListOf<Projection>()
        fun p(metric: String, before: String, after: String, unit: String, delta: Float?, confidence: String, method: String) {
            out += Projection(metric, before, after, unit, delta, confidence, method)
        }
        val old = entry.value
        val k = entry.key
        val label = "${entry.ns}/$k"

        when {
            k.contains("animation") || k.contains("animator") -> {
                val a = num(old) ?: 1f
                val b = num(next) ?: 1f
                val change = (b - a) * 4f
                p("UI transition time", "$a x", "$b x", "scale", b - a, "HIGH", "Direct multiplier from $label. The value is read back after the write.")
                p("Modelled frame cost", "100%", "${(100 + change).roundToInt()}%", "%", change, "LOW", "Animation duration scales linearly with frame count; 4 points per unit of scale is a model constant.")
            }
            k == "screen_off_timeout" -> {
                val a = num(old) ?: 0f
                val b = num(next) ?: 0f
                val events = 12f
                val savedMin = (a - b) / 60000f * events
                p("Screen-on time / day", "≈${(a / 60000f * events).roundToInt()} min", "≈${(b / 60000f * events).roundToInt()} min", "min", -savedMin, "ESTIMATE", "Assumes $events screen timeouts per day. Display is usually the largest power consumer.")
                p("Modelled daily display energy", "100%", "≈${(100 - savedMin * 0.8f).roundToInt()}%", "%", -savedMin * 0.8f, "LOW", "0.8% of display energy per avoided minute is a model constant, not a battery measurement.")
            }
            k.contains("refresh_rate") -> {
                val a = num(old) ?: 60f
                val b = num(next) ?: 60f
                p("Panel refresh", "${a.roundToInt()} Hz", "${b.roundToInt()} Hz", "Hz", b - a, "HIGH", "Value written through settings put and read back. The panel can still reject an unsupported mode.")
                p("Modelled display power", "100%", "≈${(100 + (b / a - 1f) * 45f).roundToInt()}%", "%", (b / a - 1f) * 45f, "LOW", "Above 60 Hz display power scales roughly with refresh; factor 45 is a model constant.")
            }
            k.contains("wifi") && (k.contains("scan") || k.contains("wakeup")) -> {
                val enabled = next == "1" || next.equals("true", true)
                p("Background scan wakeups", if (old == "1") "≈30 / h" else "0 / h", if (enabled) "≈30 / h" else "0 / h", "count", if (enabled) 30f else -30f, "LOW", "30 scans/hour is a modelling assumption for a phone with location services on.")
                p("Modelled idle drain", "100%", if (enabled) "≈106%" else "≈94%", "%", if (enabled) 6f else -6f, "LOW", "Estimated from wakeup count; no current sensor sample is used.")
            }
            k.contains("brightness") -> {
                val a = num(old)
                val b = num(next)
                if (a != null && b != null) {
                    p("Brightness value", "$a", "$b", "raw", b - a, "HIGH", "Direct settings-table value, read back after the write.")
                    p("Modelled panel power", "100%", "≈${(100 + (b - a) * 30f).roundToInt()}%", "%", (b - a) * 30f, "LOW", "LCD/OLED power rises with brightness; 30% per unit is a coarse model, not a measurement.")
                } else {
                    p("Brightness value", old, next, "raw", null, "HIGH", "Non-numeric brightness value (URI or mode string); no power model is available.")
                }
            }
            k.contains("dns") -> {
                p("DNS transport", if (old == "off") "plain UDP" else "DoT", if (next == "off") "plain UDP" else "DoT", "state", null, "HIGH", "private_dns_mode is a documented Android setting; DoT encrypts and can block tracker domains when a host is set.")
                p("Lookup privacy", if (old == "off") "unencrypted" else "encrypted", if (next == "off") "unencrypted" else "encrypted", "state", null, "HIGH", "Derived from the documented Private DNS mode; no latency figure is claimed.")
            }
            k.contains("always_finish") -> {
                val on = next == "1"
                p("Cached processes", if (old == "1") "destroyed" else "kept", if (on) "destroyed" else "kept", "state", null, "HIGH", "Documented always_finish_activities behaviour.")
                p("Modelled available RAM", "baseline", if (on) "+${(stats.ramUsed * 0.18f / 1048576f).roundToInt()} MB" else "baseline", "MB", if (on) stats.ramUsed * 0.18f / 1048576f else 0f, "ESTIMATE", "Assumes 18% of used RAM is cached and reclaimable.")
            }
            else -> {
                p("Value change", old, next, "raw", null, "HIGH", "The write will be verified with settings get and rolled back if the ROM rejects it.")
                p("Performance effect", "unknown", "not quantified", "—", null, "NONE", "VANTA has no defensible model for ${label}. No number is invented for it.")
            }
        }
        return out
    }

    fun formatGb(bytes: Long): String = "%.1f GB".format(bytes / 1024f / 1024f / 1024f)
    fun formatMb(bytes: Long): String = "${(bytes / 1048576f).roundToInt()}"

    fun scoreDelta(report: BrainReport, projections: List<Projection>): Int {
        val quantified = projections.mapNotNull { it.delta }.filter { abs(it) < 60f }
        if (quantified.isEmpty()) return 0
        val mean = quantified.sum() / quantified.size
        val magnitude = min(6, (abs(mean) / 8f).roundToInt())
        return if (mean < 0) magnitude else -magnitude
    }
}
