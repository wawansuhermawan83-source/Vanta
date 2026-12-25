package dev.vanta.tuner

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.vanta.tuner.core.Brain
import dev.vanta.tuner.core.BrainReport
import dev.vanta.tuner.core.Cat
import dev.vanta.tuner.core.DbEntry
import dev.vanta.tuner.core.DbSnapshotMeta
import dev.vanta.tuner.core.AppGameConfig
import dev.vanta.tuner.core.CommandMode
import dev.vanta.tuner.core.DeviceInfo
import dev.vanta.tuner.core.GameReadback
import dev.vanta.tuner.core.GameScaleGuardService
import dev.vanta.tuner.core.parseCustomModeScale
import dev.vanta.tuner.core.GameStore
import dev.vanta.tuner.core.GameTools
import dev.vanta.tuner.core.DnsPreset
import dev.vanta.tuner.core.GuardService
import dev.vanta.tuner.core.LogEntry
import dev.vanta.tuner.core.OneShot
import dev.vanta.tuner.core.Profile
import dev.vanta.tuner.core.Projection
import dev.vanta.tuner.core.Recommendation
import dev.vanta.tuner.core.SettingsDb
import dev.vanta.tuner.core.Shell
import dev.vanta.tuner.core.ShellMode
import dev.vanta.tuner.core.Stats
import dev.vanta.tuner.core.Store
import dev.vanta.tuner.core.Tweak
import dev.vanta.tuner.core.TweakState
import dev.vanta.tuner.core.Tweaks
import dev.vanta.tuner.core.UpdateInfo
import dev.vanta.tuner.core.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Tab(val label: String, val index: String) {
    CONSOLE("CONSOLE", "01"),
    TUNE("TUNE", "02"),
    APPS("APPS", "03"),
    MONITOR("MONITOR", "04"),
    SHELL("SHELL", "05"),
    DB("DATABASE", "06"),
    BRAIN("BRAIN", "07"),
    GAMES("GAMES", "08")
}

data class AppEntry(
    val pkg: String,
    val label: String,
    val system: Boolean,
    val game: Boolean,
    val enabled: Boolean
)

enum class AppFilter(val label: String) {
    GAMES("GAMES"),
    USER("USER"),
    SYSTEM("SYSTEM"),
    BLOAT("BLOAT")
}

/** Screenshot-only states. The real app never uses these. */
enum class PreviewMode { CONSOLE, TUNE, TUNE_SAMSUNG, APPS, MONITOR, SHELL, SETTINGS, ONBOARDING, DB, BRAIN, GAMES }

sealed interface VSheet {
    data object Resolution : VSheet
    data object Refresh : VSheet
    data object Dns : VSheet
    data class ProfileSheet(val profile: Profile) : VSheet
    data class AppSheet(val app: AppEntry) : VSheet
    data class TweakSheet(val tweak: Tweak) : VSheet
    data class DbEntrySheet(val entry: DbEntry) : VSheet
}

data class ConfirmRequest(
    val title: String,
    val body: String,
    val command: String? = null,
    val danger: Boolean = false,
    val label: String = "APPLY",
    val onConfirm: () -> Unit
)

class VantaViewModel(app: Application) : AndroidViewModel(app) {
    private val vanta = app as VantaApp
    val store: Store = vanta.store
    private val engine = vanta.engine
    private val reader = vanta.device

    var tab by mutableStateOf(Tab.CONSOLE)
    var settingsOpen by mutableStateOf(false)
    var onboarding by mutableStateOf(!store.onboarded)
    var sheet by mutableStateOf<VSheet?>(null)
    var confirm by mutableStateOf<ConfirmRequest?>(null)
    var toast by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)
    var progress by mutableStateOf<String?>(null)

    var shellMode by mutableStateOf(ShellMode.NONE)
    var device by mutableStateOf<DeviceInfo?>(null)
    var stats by mutableStateOf(Stats())
    var states by mutableStateOf<Map<String, TweakState>>(emptyMap())
    var values by mutableStateOf<Map<String, String?>>(emptyMap())
    var pending by mutableStateOf(store.pending())
    var now by mutableStateOf(System.currentTimeMillis())
    val cpuHistory = mutableStateListOf<Float>()

    var paper by mutableStateOf(store.paper)
        private set
    var guardSeconds by mutableStateOf(store.guardSeconds)
        private set
    var showTechnical by mutableStateOf(store.showTechnical)
        private set
    var haptics by mutableStateOf(store.haptics)
        private set
    var hudRunning by mutableStateOf(store.hudEnabled)
        private set

    var query by mutableStateOf("")
    var category by mutableStateOf<Cat?>(null)
    var appQuery by mutableStateOf("")
    var appFilter by mutableStateOf(AppFilter.GAMES)
    var apps by mutableStateOf<List<AppEntry>>(emptyList())
    var appsLoading by mutableStateOf(false)
    var showSystemApps by mutableStateOf(false)
    var compileLog by mutableStateOf("")

    var shellLines = mutableStateListOf<String>()
    var shellInput by mutableStateOf("")
    var nativeSize by mutableStateOf<Pair<Int, Int>?>(null)
    var currentSize by mutableStateOf<Pair<Int, Int>?>(null)
    var currentDensity by mutableStateOf<Int?>(null)
    var dnsMode by mutableStateOf("auto")
    var dnsHost by mutableStateOf("")
    var refreshRates by mutableStateOf(listOf(60f))

    // ---------- settings database ----------
    private val dbLayer: SettingsDb = SettingsDb.get(store)
    var dbEntries by mutableStateOf<List<DbEntry>>(emptyList())
    var dbCounts by mutableStateOf<Map<String, Int>>(emptyMap())
    var dbError by mutableStateOf<String?>(null)
    var dbQuery by mutableStateOf("")
    var dbNs by mutableStateOf("all")
    var dbDraft by mutableStateOf("")
    var dbProjections by mutableStateOf<List<Projection>>(emptyList())
    val dbSnapshots: List<DbSnapshotMeta> get() = dbLayer.snapshots()

    // ---------- local brain ----------
    var brainReport by mutableStateOf(
        BrainReport(100, "A · CLEAN", "Not analysed yet", emptyList(), emptyList(), emptyList(), 0f, 100f, 0, 0, 0, 0)
    )
    var brainQuery by mutableStateOf("")
    var brainSelected by mutableStateOf<Tweak?>(null)
    var brainProjections by mutableStateOf<List<Projection>>(emptyList())

    // ---------- per-app game engine ----------
    private val games: GameTools = GameStore.get(store)
    var gameQuery by mutableStateOf("")
    var gameSelected by mutableStateOf<AppEntry?>(null)
    var gameConfig by mutableStateOf(AppGameConfig(""))
    var gameReadback by mutableStateOf(GameReadback("", "", "", "", "", ""))
    var gameCommandMode by mutableStateOf(
        if (store.commandMode() == "ALTERNATIVE") CommandMode.ALTERNATIVE else CommandMode.DEFAULT
    )
    var gameBusy by mutableStateOf(false)
    var gameGuardEnabled by mutableStateOf(!store.gameGuardPackage.isNullOrBlank())
        private set
    var romValues by mutableStateOf<Map<String, String>>(emptyMap())
    var romQuery by mutableStateOf("")
    var romDraftKey by mutableStateOf("global/game_driver_fps_limit")
    var romDraftValue by mutableStateOf("")

    // ---------- updater ----------
    var updateInfo by mutableStateOf<UpdateInfo?>(null)
    var updateProgress by mutableStateOf<Float?>(null)
    var updateChecking by mutableStateOf(false)

    var logVersion by mutableStateOf(0)
    val logs: List<LogEntry> get() { logVersion; return store.logs() }

    var overlayToken by mutableStateOf(0)
        private set

    private var appsLoaded = false

    init {
        if (!previewMode) {
            viewModelScope.launch {
                val mode = withContext(Dispatchers.IO) { Shell.detect() }
                shellMode = mode
                val savedGuardPackage = store.gameGuardPackage
                if (mode != ShellMode.NONE && !savedGuardPackage.isNullOrBlank()) {
                    GameScaleGuardService.start(getApplication(), savedGuardPackage)
                }
                val info = withContext(Dispatchers.IO) { reader.info() }
                device = info
                refreshRates = withContext(Dispatchers.IO) { reader.supportedRefreshRates() }
                nativeSize = withContext(Dispatchers.IO) { engine.nativeResolution() }
                currentSize = withContext(Dispatchers.IO) { engine.currentResolution() }
                currentDensity = withContext(Dispatchers.IO) { engine.currentDensity() }
                refreshTweaks()
                withContext(Dispatchers.IO) { engine.recoverOnLaunch() }
                pending = store.pending()
                loadApps()
                tick()
            }
            viewModelScope.launch {
                Updater.purge(getApplication())
                if (System.currentTimeMillis() - store.lastUpdateCheck > 12 * 60 * 60 * 1000L) {
                    delay(3_000)
                    checkUpdate(false)
                }
            }
        }
    }

    private suspend fun tick() {
        var frame = 0
        while (viewModelScope.isActive) {
            val s = withContext(Dispatchers.IO) { runCatching { reader.stats() }.getOrDefault(Stats()) }
            stats = s
            cpuHistory.add(s.cpu.toFloat())
            if (cpuHistory.size > 72) cpuHistory.removeAt(0)
            now = System.currentTimeMillis()
            pending = store.pending()
            if (frame % 15 == 0) {
                shellMode = withContext(Dispatchers.IO) { Shell.refresh() }
            }
            frame++
            delay(1000)
        }
    }

    fun refreshShell() {
        viewModelScope.launch {
            val mode = withContext(Dispatchers.IO) { Shell.detect() }
            shellMode = mode
            if (mode != ShellMode.NONE) refreshTweaks()
            flash(if (mode == ShellMode.NONE) "No privileged shell. Open Shizuku." else "Connected via ${mode.label}.")
        }
    }

    fun refreshTweaks() {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { engine.readStates(Tweaks.all) }
            states = res.mapValues { it.value.first }
            values = res.mapValues { it.value.second }
        }
    }

    fun refreshApps() {
        appsLoaded = false
        loadApps()
    }

    private fun loadApps() {
        if (appsLoaded || appsLoading) return
        appsLoaded = true
        viewModelScope.launch {
            appsLoading = true
            val pm = getApplication<Application>().packageManager
            val list = withContext(Dispatchers.IO) {
                val found = mutableMapOf<String, AppEntry>()
                runCatching {
                    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    val flags = PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES
                    pm.queryIntentActivities(intent, flags).forEach { ri ->
                        val ai = ri.activityInfo?.applicationInfo ?: return@forEach
                        val enabled = runCatching {
                            pm.getApplicationEnabledSetting(ai.packageName) !=
                                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                        }.getOrDefault(true)
                        found[ai.packageName] = AppEntry(
                            pkg = ai.packageName,
                            label = pm.getApplicationLabel(ai).toString(),
                            system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
                            game = ai.category == ApplicationInfo.CATEGORY_GAME,
                            enabled = enabled
                        )
                    }
                }
                Tweaks.bloat.forEach { b ->
                    if (found.containsKey(b.pkg)) return@forEach
                    runCatching {
                        val ai = pm.getApplicationInfo(b.pkg, 0)
                        found[b.pkg] = AppEntry(
                            pkg = b.pkg,
                            label = pm.getApplicationLabel(ai).toString(),
                            system = true,
                            game = false,
                            enabled = pm.getApplicationEnabledSetting(b.pkg) !=
                                PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                        )
                    }
                }
                found.values.sortedWith(compareByDescending<AppEntry> { it.game }.thenBy { it.label.lowercase() })
            }
            apps = list
            appsLoading = false
        }
    }

    fun flash(msg: String) {
        toast = msg
        viewModelScope.launch {
            delay(4200)
            if (toast == msg) toast = null
        }
    }

    fun dismissOnboarding() {
        store.onboarded = true
        onboarding = false
    }

    fun goTo(t: Tab) {
        tab = t
        if (t == Tab.APPS) loadApps()
        if (t == Tab.MONITOR) hudRunning = store.hudEnabled
        if (t == Tab.BRAIN) analyse()
        if (t == Tab.GAMES) { loadApps(); scanRomSettings() }
    }

    // ---------- tweak actions ----------

    fun requestApply(t: Tweak) {
        val reason = device?.let { t.unsupportedReason(it) }
        if (reason != null) {
            flash(reason)
            return
        }
        if (states[t.id] == TweakState.UNSUPPORTED) {
            flash("${t.title} is not installed on this device.")
            return
        }
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Apply ${t.title}",
            body = t.detail + (t.warn?.let { "\n\nWARNING · $it" } ?: ""),
            command = t.commands().joinToString("\n"),
            danger = t.risk >= 3,
            label = if (t.reboot) "APPLY + REBOOT LATER" else "APPLY",
            onConfirm = {
                confirm = null
                applyTweak(t)
            }
        )
    }

    private fun applyTweak(t: Tweak) {
        viewModelScope.launch {
            busy = "Applying ${t.title}"
            val out = withContext(Dispatchers.IO) { engine.apply(t) }
            busy = null
            flash(out.message)
            refreshTweaks()
            pending = store.pending()
            logVersion++
        }
    }

    fun requestRevert(t: Tweak) {
        confirm = ConfirmRequest(
            title = "Revert ${t.title}",
            body = "Restore the exact values captured before VANTA changed this setting. If no snapshot exists, the system default is restored.",
            command = t.revertPreview().joinToString("\n"),
            danger = false,
            label = "REVERT",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Reverting ${t.title}"
                    val out = withContext(Dispatchers.IO) { engine.revert(t) }
                    busy = null
                    flash(out.message)
                    refreshTweaks()
                    logVersion++
                }
            }
        )
    }

    fun requestProfile(p: Profile) {
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Apply ${p.title} profile",
            body = p.detail + "\n\n${p.steps.size} settings will be checked. Existing values are snapshotted per tweak and can be restored individually or all at once.",
            command = p.steps.joinToString("\n") { "${if (it.on) "+" else "−"} ${Tweaks.byId[it.id]?.title ?: it.id}" },
            danger = p.id == "performance" || p.id == "gaming",
            label = "APPLY PROFILE",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Applying ${p.title}"
                    val out = withContext(Dispatchers.IO) { engine.applySteps(p.steps) }
                    busy = null
                    flash(out.message)
                    refreshTweaks()
                    logVersion++
                }
            }
        )
    }

    fun requestRevertAll() {
        confirm = ConfirmRequest(
            title = "Restore everything",
            body = "Revert every VANTA-managed tweak, reset display size/density, unlock refresh rate and restore private DNS to the values captured before any change. This is the panic button.",
            command = "revert all snapshots\nwm size reset\nwm density reset\nsettings delete peak_refresh_rate\nrestore private DNS",
            danger = true,
            label = "RESTORE STOCK",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Restoring stock values"
                    val out = withContext(Dispatchers.IO) { engine.revertAll() }
                    busy = null
                    pending = null
                    flash(out.message)
                    refreshTweaks()
                    logVersion++
                }
            }
        )
    }

    fun requestAction(a: OneShot) {
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = a.title,
            body = a.detail + (a.warn?.let { "\n\nNOTE · $it" } ?: ""),
            command = a.cmd,
            danger = a.risk >= 2,
            label = "RUN",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = a.title
                    val out = withContext(Dispatchers.IO) {
                        engine.runAction(a) { line ->
                            withContext(Dispatchers.Main) {
                                progress = line.take(80)
                            }
                        }
                    }
                    busy = null
                    progress = null
                    flash(out.message)
                    logVersion++
                }
            }
        )
    }

    // ---------- display ----------

    fun openResolution() {
        sheet = VSheet.Resolution
        viewModelScope.launch {
            nativeSize = withContext(Dispatchers.IO) { engine.nativeResolution() }
            currentSize = withContext(Dispatchers.IO) { engine.currentResolution() }
            currentDensity = withContext(Dispatchers.IO) { engine.currentDensity() }
        }
    }

    fun applyResolution(w: Int, h: Int) {
        viewModelScope.launch {
            busy = "Changing resolution"
            val out = withContext(Dispatchers.IO) { engine.applyResolution(w, h) }
            busy = null
            flash(out.message)
            pending = store.pending()
            sheet = null
            refreshTweaks()
            logVersion++
        }
    }

    fun applyDensity(dpi: Int) {
        viewModelScope.launch {
            busy = "Changing density"
            val out = withContext(Dispatchers.IO) { engine.applyDensity(dpi) }
            busy = null
            flash(out.message)
            pending = store.pending()
            sheet = null
            refreshTweaks()
            logVersion++
        }
    }

    fun resetDisplay() {
        viewModelScope.launch {
            busy = "Resetting display"
            val out = withContext(Dispatchers.IO) { engine.resetDisplay() }
            busy = null
            flash(out.message)
            pending = store.pending()
            sheet = null
            logVersion++
        }
    }

    fun openRefresh() {
        sheet = VSheet.Refresh
    }

    fun applyRefresh(rate: Float) {
        viewModelScope.launch {
            busy = "Locking refresh rate"
            val out = withContext(Dispatchers.IO) { engine.applyRefresh(rate) }
            busy = null
            flash(out.message)
            pending = store.pending()
            sheet = null
            logVersion++
        }
    }

    fun resetRefresh() {
        viewModelScope.launch {
            busy = "Resetting refresh rate"
            val out = withContext(Dispatchers.IO) { engine.resetRefresh() }
            busy = null
            flash(out.message)
            pending = store.pending()
            sheet = null
            logVersion++
        }
    }

    // ---------- DNS ----------

    fun openDns() {
        sheet = VSheet.Dns
        viewModelScope.launch {
            val (mode, host) = withContext(Dispatchers.IO) { engine.currentDns() }
            dnsMode = mode
            dnsHost = host.takeIf { it != "null" }.orEmpty()
        }
    }

    fun applyDns(preset: DnsPreset, custom: String?) {
        viewModelScope.launch {
            busy = "Applying DNS"
            val out = withContext(Dispatchers.IO) { engine.applyDns(preset, custom) }
            busy = null
            flash(out.message)
            sheet = null
            logVersion++
        }
    }

    fun resetDns() {
        viewModelScope.launch {
            busy = "Restoring DNS"
            val out = withContext(Dispatchers.IO) { engine.resetDns() }
            busy = null
            flash(out.message)
            sheet = null
            logVersion++
        }
    }

    // ---------- pending guard ----------

    fun keepPending() {
        GuardService.keep(getApplication())
        store.clearPending()
        store.clearDisplaySnapshot()
        pending = null
        flash("Changes kept. Snapshot retained.")
    }

    fun revertPendingNow() {
        GuardService.revertNow(getApplication())
        pending = null
        flash("Reverting now…")
        viewModelScope.launch {
            delay(1200)
            pending = store.pending()
            refreshTweaks()
        }
    }

    // ---------- apps ----------

    fun openAppSheet(a: AppEntry) {
        sheet = VSheet.AppSheet(a)
    }

    fun launchApp(a: AppEntry) {
        val pm = getApplication<Application>().packageManager
        val intent = pm.getLaunchIntentForPackage(a.pkg)
        if (intent == null) {
            flash("No launch activity for ${a.pkg}.")
            return
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
            .onFailure { flash("Could not launch: ${it.message}") }
    }

    fun optimizeApp(a: AppEntry) {
        viewModelScope.launch {
            busy = "Compiling ${a.label}"
            compileLog = ""
            val out = withContext(Dispatchers.IO) {
                engine.setAppCompile(a.pkg) { line ->
                    withContext(Dispatchers.Main) {
                        compileLog = line.take(120)
                        progress = line.take(80)
                    }
                }
            }
            busy = null
            progress = null
            flash(out.message)
            logVersion++
        }
    }

    fun forceStopApp(a: AppEntry) {
        viewModelScope.launch {
            busy = "Stopping ${a.label}"
            val out = withContext(Dispatchers.IO) { engine.forceStop(a.pkg) }
            busy = null
            flash(out.message)
            logVersion++
        }
    }

    fun requestFreeze(a: AppEntry) {
        val freeze = a.enabled
        confirm = ConfirmRequest(
            title = if (freeze) "Freeze ${a.label}?" else "Unfreeze ${a.label}?",
            body = if (freeze)
                "Disables ${a.pkg} for user 0. It disappears from the launcher and stops running. Reversible from this screen or with: pm enable ${a.pkg}"
            else "Re-enables ${a.pkg} for user 0.",
            command = if (freeze) "pm disable-user --user 0 ${a.pkg}" else "pm enable ${a.pkg}",
            danger = freeze,
            label = if (freeze) "FREEZE" else "UNFREEZE",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = if (freeze) "Freezing ${a.label}" else "Unfreezing ${a.label}"
                    val out = withContext(Dispatchers.IO) { engine.setAppEnabled(a.pkg, !freeze) }
                    busy = null
                    flash(out.message)
                    refreshApps()
                    logVersion++
                }
            }
        )
    }

    fun requestAppCompileConfirm(a: AppEntry) {
        confirm = ConfirmRequest(
            title = "Compile ${a.label}",
            body = "Runs a speed-profile AOT compilation. Reduces first-launch and in-game stutter. Can take a minute and warms the device. No data is deleted.",
            command = "cmd package compile -m speed-profile -f ${a.pkg}",
            danger = false,
            label = "COMPILE",
            onConfirm = {
                confirm = null
                sheet = null
                optimizeApp(a)
            }
        )
    }

    // ---------- shell ----------

    fun runShell(cmd: String = shellInput) {
        val c = cmd.trim()
        if (c.isEmpty()) return
        shellInput = ""
        shellLines.add("vanta@${device?.model ?: "android"} ~ $ $c")
        viewModelScope.launch {
            busy = "Running command"
            val res = withContext(Dispatchers.IO) {
                engine.execStream(c, 120_000) { line ->
                    withContext(Dispatchers.Main) {
                        if (shellLines.size > 600) shellLines.removeAt(0)
                        shellLines.add(line)
                    }
                }
            }
            if (res.out.isBlank() && res.text.isNotBlank()) shellLines.add(res.text)
            shellLines.add("— exit ${res.code}${if (res.err.isNotBlank()) " · ${res.err}" else ""}")
            if (shellLines.size > 600) shellLines = shellLines.takeLast(500).toMutableStateList()
            busy = null
            logVersion++
        }
    }

    fun clearShell() {
        shellLines.clear()
    }

    fun shellText(): String = shellLines.joinToString("\n")

    fun runScript(text: String) {
        if (text.isBlank()) {
            flash("Script is empty.")
            return
        }
        confirm = ConfirmRequest(
            title = "Run script",
            body = "The imported script will run line-by-line with shell privileges. Review it first. VANTA cannot snapshot arbitrary script changes.",
            command = text.take(4000),
            danger = true,
            label = "RUN SCRIPT",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    shellLines.add("vanta@device ~ $ [script ${text.lines().size} lines]")
                    busy = "Running script"
                    val res = withContext(Dispatchers.IO) {
                        engine.execStream(text, 180_000) { line ->
                            withContext(Dispatchers.Main) {
                                shellLines.add(line)
                                progress = line.take(80)
                            }
                        }
                    }
                    shellLines.add("— exit ${res.code}")
                    busy = null
                    progress = null
                    tab = Tab.SHELL
                    logVersion++
                }
            }
        )
    }

    // ---------- settings database ----------

    fun scanDb() {
        if (shellMode == ShellMode.NONE) {
            val message = "Start Shizuku or grant root to read the settings tables."
            dbError = message
            flash(message)
            return
        }
        viewModelScope.launch {
            busy = "Scanning settings tables"
            val res = withContext(Dispatchers.IO) { dbLayer.scan() }
            busy = null
            dbEntries = res.entries
            dbCounts = res.counts
            dbError = res.error
            if (res.error == null) flash("Scanned ${res.entries.size} keys across ${res.counts.size} tables.")
        }
    }

    fun openDbEntry(entry: DbEntry) {
        dbDraft = entry.value
        dbProjections = Brain.whatIfValue(entry, entry.value, stats)
        sheet = VSheet.DbEntrySheet(entry)
    }

    fun previewDbValue(entry: DbEntry, next: String) {
        dbDraft = next
        dbProjections = Brain.whatIfValue(entry, next, stats)
    }

    fun requestDbPut(entry: DbEntry) {
        val value = dbDraft
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Set ${entry.key}",
            body = "${entry.ns} / ${entry.key}\n${entry.detail}\n\nOld: ${entry.value}\nNew: ${value.ifBlank { "(null)" }}\n\nThe value will be read back and the old value restored if the ROM rejects the write. Snapshot the table first if you are unsure.",
            command = "settings put ${entry.ns} ${entry.key} '$value'",
            danger = entry.risk >= 2,
            label = "SET VALUE",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Writing ${entry.key}"
                    val res = withContext(Dispatchers.IO) { dbLayer.put(entry.ns, entry.key, value) }
                    busy = null
                    flash(
                        when {
                            !res.verified -> "Write was not honoured. Original value restored."
                            res.after == null -> "${entry.key} deleted."
                            else -> "${entry.key} = ${res.after} · verified."
                        }
                    )
                    sheet = null
                    scanDb()
                    logVersion++
                }
            }
        )
    }

    fun requestDbDelete(entry: DbEntry) {
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Delete ${entry.key}?",
            body = "Removes ${entry.ns}/${entry.key} so the platform falls back to its default. The previous value is captured first and restored automatically if the delete is rejected.",
            command = "settings delete ${entry.ns} ${entry.key}",
            danger = entry.risk >= 2,
            label = "DELETE KEY",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Deleting ${entry.key}"
                    val res = withContext(Dispatchers.IO) { dbLayer.delete(entry.ns, entry.key) }
                    busy = null
                    flash(if (res.verified) "${entry.key} deleted." else "Delete was not honoured. Original restored.")
                    sheet = null
                    scanDb()
                    logVersion++
                }
            }
        )
    }

    fun snapshotDb() {
        if (dbEntries.isEmpty()) {
            flash("Scan the tables first.")
            return
        }
        val meta = dbLayer.saveSnapshot("Manual snapshot", dbEntries)
        flash("Saved ${meta.count} keys. Restore is available at the bottom of the Database tab.")
    }

    fun requestDbRestore(id: String) {
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Restore full settings snapshot?",
            body = "Every key in the three tables will be written back to the captured value, and keys added since the snapshot will be deleted. This is a broad change — use the per-key edit for small adjustments.",
            command = "settings put/delete for every captured key",
            danger = true,
            label = "RESTORE TABLES",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Restoring settings snapshot"
                    val res = withContext(Dispatchers.IO) { dbLayer.restoreSnapshot(id) }
                    busy = null
                    flash(if (res.verified) "Snapshot restored: ${res.after}." else "Snapshot restore had failures. Check the log.")
                    scanDb()
                    logVersion++
                }
            }
        )
    }

    fun deleteDbSnapshot(id: String) {
        dbLayer.deleteSnapshot(id)
        flash("Snapshot deleted.")
    }

    // ---------- per-app game engine ----------

    fun goToGames() {
        goTo(Tab.GAMES)
        scanRomSettings()
    }

    fun selectGame(app: AppEntry) {
        gameSelected = app
        gameConfig = store.gameConfig(app.pkg) ?: AppGameConfig(app.pkg, app.label)
        gameGuardEnabled = store.gameGuardPackage == app.pkg
        gameReadback = GameReadback("", "", "", "", "", "")
        tab = Tab.GAMES
        if (shellMode != ShellMode.NONE) {
            viewModelScope.launch {
                gameBusy = true
                gameReadback = withContext(Dispatchers.IO) { games.read(app.pkg) }
                gameBusy = false
            }
        }
    }

    fun changeGameConfig(block: (AppGameConfig) -> AppGameConfig) {
        gameConfig = block(gameConfig)
    }

    /** True only for a selected PUBG package/name; other apps keep the generic editor. */
    val isPubgSelected: Boolean
        get() = gameSelected?.let { app ->
            app.pkg.startsWith("com.tencent.ig", ignoreCase = true) ||
                app.pkg == "com.pubg.imobile" ||
                app.label.contains("PUBG", ignoreCase = true)
        } == true

    fun stagePubgProfile(profile: String) {
        val app = gameSelected ?: return
        gameConfig = when (profile) {
            "STABLE" -> gameConfig.copy(
                pkg = app.pkg, label = app.label, downscale = 1f, fps = 60,
                mode = 1, backend = "native", angle = false
            )
            "GPU LIGHT" -> gameConfig.copy(
                pkg = app.pkg, label = app.label, downscale = 0.75f, fps = 60,
                mode = 1, backend = "native", angle = false
            )
            "VISUAL" -> gameConfig.copy(
                pkg = app.pkg, label = app.label, downscale = 1f, fps = 0,
                mode = 1, backend = "native", angle = false
            )
            else -> AppGameConfig(app.pkg, app.label)
        }
        flash("PUBG profile staged: $profile. Press APPLY to write and verify it.")
    }

    fun openSelectedGameBatterySettings() {
        val app = gameSelected ?: return
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${app.pkg}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { getApplication<Application>().startActivity(intent) }
            .onFailure { flash("Could not open PUBG app settings: ${it.message}") }
    }

    fun requestDisableBatterySaver() {
        if (shellMode == ShellMode.NONE) {
            flash("Connect Shizuku first to request this system change.")
            return
        }
        confirm = ConfirmRequest(
            title = "Disable Battery Saver",
            body = "VANTA will ask Android's PowerManager to turn Battery Saver off, then read back the low_power setting. This does not change PUBG's per-app battery restriction.",
            command = "cmd power set-mode 0\nsettings get global low_power",
            danger = false,
            label = "TURN OFF",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Disabling Battery Saver"
                    val write = withContext(Dispatchers.IO) { Shell.exec("cmd power set-mode 0", 15_000) }
                    val read = withContext(Dispatchers.IO) { Shell.exec("settings get global low_power", 10_000) }
                    busy = null
                    val state = read.text.trim()
                    flash(
                        if (write.ok && state == "0") "Battery Saver is OFF (read-back verified)."
                        else "Could not verify Battery Saver OFF. Command: ${write.text.ifBlank { "exit ${write.code}" }} · low_power=${state.ifBlank { "unknown" }}"
                    )
                    logVersion++
                }
            }
        )
    }

    fun requestCleanupBackgroundApps() {
        if (shellMode == ShellMode.NONE) {
            flash("Connect Shizuku first to clean cached background processes.")
            return
        }
        confirm = ConfirmRequest(
            title = "Clean background processes?",
            body = "Runs Android's am kill-all for cached background processes. This does not add physical RAM; apps may reload when opened. Unsaved background work may be lost.",
            command = "am kill-all",
            danger = false,
            label = "CLEAN",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Cleaning cached processes"
                    val result = withContext(Dispatchers.IO) { Shell.exec("am kill-all", 20_000) }
                    busy = null
                    flash(if (result.ok) "Android accepted the cached-process cleanup command." else "Cleanup was not confirmed: ${result.text.ifBlank { "exit ${result.code}" }}")
                    logVersion++
                }
            }
        )
    }

    fun requestPubgPerformanceMode() {
        val app = gameSelected ?: return
        if (shellMode == ShellMode.NONE) {
            flash("Connect Shizuku first.")
            return
        }
        if (!gameReadback.modes.contains("performance", ignoreCase = true)) {
            flash("This ROM does not expose a Performance game mode for PUBG. VANTA will not fake a CPU boost.")
            return
        }
        confirm = ConfirmRequest(
            title = "Enable PUBG Performance mode?",
            body = "Android reports that this game exposes Performance mode. VANTA will request it and then read the mode list again. This is a GameManager mode, not a manual CPU-frequency lock.",
            command = "cmd game mode performance ${app.pkg}",
            danger = false,
            label = "ENABLE",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Setting PUBG Performance mode"
                    val result = withContext(Dispatchers.IO) { Shell.exec("cmd game mode performance ${app.pkg}", 20_000) }
                    gameReadback = withContext(Dispatchers.IO) { games.read(app.pkg) }
                    busy = null
                    flash(if (result.ok) "Performance mode request sent. Check the live read-back below." else "Performance mode rejected: ${result.text}")
                    logVersion++
                }
            }
        )
    }

    fun setCommandMode(mode: CommandMode) {
        gameCommandMode = mode
        store.commandMode(mode.name)
        flash("Command mode: ${mode.label}.")
    }

    fun requestApplyGame() {
        val cfg = gameConfig
        if (cfg.pkg.isBlank()) {
            flash("Pick an app first.")
            return
        }
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Apply game config · ${cfg.label}",
            body = buildString {
                append("Downscale ${cfg.downscale} · FPS cap ${if (cfg.fps > 0) cfg.fps else "default"} · mode ${cfg.mode}")
                append(" · renderer ${cfg.backend} · ANGLE ${if (cfg.angle) "on" else "default"}.")
                append("\n\nPath: ${gameCommandMode.label}. ${gameCommandMode.detail}")
                append("\n\nThe previous config is read first. If the ROM does not report the new config back, VANTA says so instead of claiming success.")
                if (cfg.downscale < 1f || cfg.angle) append("\n\nSome games break with a renderer or resolution override. Reset this app to return to defaults.")
            },
            command = if (gameCommandMode == CommandMode.DEFAULT)
                "cmd game set ${if (cfg.mode == 4) "--mode 4 " else ""}--downscale ${if (cfg.downscale == 1f) "disable" else cfg.downscale} ${if (cfg.fps > 0) "--fps ${cfg.fps} " else ""}${cfg.pkg}" +
                    if (cfg.mode > 0) "\ncmd game mode ${if (cfg.mode == 4) "custom" else cfg.mode} ${cfg.pkg}" else ""
            else "device_config put game_overlay ${cfg.pkg} '${cfg.overlayValue()}'\ncmd game mode ${cfg.mode} ${cfg.pkg}",
            danger = cfg.downscale < 1f || cfg.angle,
            label = "APPLY CONFIG",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Applying ${cfg.label} config"
                    val out = withContext(Dispatchers.IO) { games.apply(cfg, gameCommandMode) }
                    busy = null
                    gameReadback = out.readback ?: games.read(cfg.pkg)
                    flash(out.message)
                    logVersion++
                }
            }
        )
    }

    fun requestResetGame() {
        val app = gameSelected ?: return
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = "Reset ${app.label} game config?",
            body = "Runs cmd game reset, disables downscale, deletes the game_overlay entry and removes this package from the global ANGLE override. VANTA also forgets its saved config for this app.",
            command = "cmd game reset ${app.pkg}\ncmd game downscale 0 ${app.pkg}\ndevice_config delete game_overlay ${app.pkg}",
            danger = false,
            label = "RESET",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Resetting ${app.label}"
                    val out = withContext(Dispatchers.IO) { games.reset(app.pkg) }
                    busy = null
                    gameReadback = out.readback ?: GameReadback("", "", "", "", "", "")
                    gameConfig = AppGameConfig(app.pkg, app.label)
                    flash(out.message)
                    logVersion++
                }
            }
        )
    }

    fun enableGameScaleGuard() {
        val app = gameSelected ?: return
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        if (!gameReadback.modes.contains("custom", ignoreCase = true)) {
            flash("This game does not expose Custom Game Mode 4.")
            return
        }
        if (gameConfig.downscale >= 1f) {
            flash("Choose a downscale below 1.0 before enabling the scale guard.")
            return
        }
        if (gameCommandMode != CommandMode.DEFAULT) {
            gameCommandMode = CommandMode.DEFAULT
            store.commandMode(CommandMode.DEFAULT.name)
        }
        val cfg = gameConfig.copy(mode = 4, label = app.label)
        viewModelScope.launch {
            gameBusy = true
            val out = withContext(Dispatchers.IO) { games.apply(cfg, CommandMode.DEFAULT) }
            val readback = out.readback ?: withContext(Dispatchers.IO) { games.read(cfg.pkg) }
            gameReadback = readback
            val storedScale = parseCustomModeScale(readback.configs)
            if (storedScale == cfg.downscale) {
                store.saveGameConfig(cfg)
                val started = GameScaleGuardService.start(getApplication(), cfg.pkg)
                gameConfig = cfg
                gameGuardEnabled = started
                flash(
                    if (started) "Scale guard active. VANTA will check and restore Custom Mode every 12 seconds."
                    else "Scale was set, but Android did not allow the guard service to start."
                )
            } else {
                gameGuardEnabled = false
                flash("Custom Mode 4 did not read back as ${cfg.downscale}; guard was not started.")
            }
            gameBusy = false
            logVersion++
        }
    }

    fun disableGameScaleGuard() {
        GameScaleGuardService.stop(getApplication())
        gameGuardEnabled = false
        flash("Scale guard stopped. The last Android setting was left unchanged.")
    }

    fun refreshGameReadback() {
        val app = gameSelected ?: return
        viewModelScope.launch {
            gameBusy = true
            gameReadback = withContext(Dispatchers.IO) { games.read(app.pkg) }
            gameBusy = false
            flash(if (gameReadback.hasEvidence) "Live config read back." else "This ROM exposes no active config for ${app.pkg}.")
        }
    }

    fun scanRomSettings() {
        viewModelScope.launch {
            busy = "Reading ROM settings"
            val pairs = withContext(Dispatchers.IO) {
                dev.vanta.tuner.core.GameCatalog.romKeys.map { it.ns + "/" + it.key to games.romValue(it.ns, it.key) }
            }
            romValues = pairs.toMap()
            busy = null
        }
    }

    fun applyRomValue(ns: String, key: String, value: String, delete: Boolean) {
        if (shellMode == ShellMode.NONE) {
            flash("Start Shizuku or grant root first.")
            return
        }
        confirm = ConfirmRequest(
            title = if (delete) "Delete $key" else "Set $key",
            body = "Writes $ns/$key through settings ${if (delete) "delete" else "put"} and reads it back. Vendor ROMs may ignore keys they do not implement.",
            command = if (delete) "settings delete $ns $key" else "settings put $ns $key $value",
            danger = true,
            label = if (delete) "DELETE" else "SET",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Writing $key"
                    val out = withContext(Dispatchers.IO) { games.setRom(ns, key, value, delete) }
                    busy = null
                    flash(out.message)
                    scanRomSettings()
                    logVersion++
                }
            }
        )
    }

    // ---------- local brain ----------

    fun analyse() {
        brainReport = Brain.analyse(device ?: reader.info(), stats, states, values, dbEntries)
    }

    fun simulateTweak(t: Tweak) {
        brainSelected = t
        brainProjections = Brain.whatIf(t, stats, states, values)
    }

    fun simulateRecommendation(rec: Recommendation) {
        brainQuery = rec.title
        val t = Tweaks.byId[rec.id] ?: Tweaks.byId[rec.id.removePrefix("revert_")]
        if (t != null) {
            simulateTweak(t)
            return
        }
        val entry = dbEntries.firstOrNull { it.id == rec.id }
        if (entry != null) {
            val next = entry.suggest ?: when {
                entry.value == "1" && rec.title.contains("Stop") -> "0"
                entry.value == "0" && rec.title.contains("Enable") -> "1"
                else -> entry.value
            }
            brainSelected = null
            brainProjections = Brain.whatIfValue(entry, next, stats)
            dbDraft = next
            flash("Open the Database tab to apply ${entry.key} = $next.")
        } else {
            val action = Tweaks.actions.firstOrNull { it.id == rec.id }
            if (action != null) {
                flash("Action ready: ${action.title}. Apply it from the Console.")
                brainProjections = listOf(
                    Projection(action.title, "not run", "run now", "action", null, "NONE",
                        "One-shot actions are verified by their command exit code; no numeric outcome is claimed.")
                )
                brainSelected = null
            } else {
                flash("No tunable entry matched this recommendation.")
            }
        }
    }

    // ---------- HUD ----------

    fun startHud() {
        val ctx = getApplication<Application>()
        if (!android.provider.Settings.canDrawOverlays(ctx)) {
            overlayToken++
            flash("Grant 'Display over other apps' to run the HUD.")
            return
        }
        if (!dev.vanta.tuner.overlay.HudService.start(ctx)) {
            flash("Android refused to start the HUD service. Try again from the foreground.")
            return
        }
        store.hudEnabled = true
        hudRunning = true
        flash("HUD running. Drag to move, long-press to close.")
    }

    fun stopHud() {
        dev.vanta.tuner.overlay.HudService.stop(getApplication())
        store.hudEnabled = false
        hudRunning = false
        flash("HUD stopped.")
    }

    fun overlayRequestToken(): Int = overlayToken

    // ---------- settings ----------

    fun choosePaper(v: Boolean) {
        paper = v
        store.paper = v
    }

    fun chooseGuardSeconds(v: Int) {
        guardSeconds = v
        store.guardSeconds = v
    }

    fun setTechnical(v: Boolean) {
        showTechnical = v
        store.showTechnical = v
    }

    fun chooseHaptics(v: Boolean) {
        haptics = v
        store.haptics = v
    }

    fun exportJson(): String = store.export()

    fun importConfig(text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull()
        if (json == null) {
            flash("That is not a VANTA export file.")
            return
        }
        val statesJson = json.optJSONObject("states") ?: run {
            flash("Export has no states.")
            return
        }
        val steps = mutableListOf<dev.vanta.tuner.core.Step>()
        statesJson.keys().forEach { id ->
            if (Tweaks.byId.containsKey(id)) {
                steps += dev.vanta.tuner.core.Step(id, statesJson.optString(id) == "ON")
            }
        }
        if (steps.isEmpty()) {
            flash("No known tweaks in that file.")
            return
        }
        confirm = ConfirmRequest(
            title = "Import ${steps.size} settings",
            body = "VANTA will match the imported on/off states. Current values are snapshotted first, so every change stays reversible.",
            command = steps.joinToString("\n") { "${if (it.on) "+" else "−"} ${Tweaks.byId[it.id]?.title}" },
            danger = true,
            label = "IMPORT",
            onConfirm = {
                confirm = null
                viewModelScope.launch {
                    busy = "Importing settings"
                    val out = withContext(Dispatchers.IO) { engine.applySteps(steps) }
                    busy = null
                    flash(out.message)
                    refreshTweaks()
                    logVersion++
                }
            }
        )
    }

    fun clearLogs() {
        store.clearLogs()
        logVersion++
    }

    // ---------- updater ----------

    fun checkUpdate(manual: Boolean) {
        if (updateChecking) return
        viewModelScope.launch {
            updateChecking = true
            if (manual) busy = "Checking for updates"
            val result = runCatching {
                withContext(Dispatchers.IO) { Updater.check(BuildConfig.VERSION_NAME) }
            }
            updateChecking = false
            if (manual) busy = null
            val info = result.getOrNull()
            if (info == null) {
                if (manual) flash("You are on the latest published version.")
                store.lastUpdateCheck = System.currentTimeMillis()
                return@launch
            }
            store.lastUpdateCheck = System.currentTimeMillis()
            if (store.updateDismissedTag != info.tag) updateInfo = info
        }
    }

    fun downloadUpdate() {
        val info = updateInfo ?: return
        viewModelScope.launch {
            busy = "Downloading ${info.assetName}"
            updateProgress = 0f
            val file = runCatching {
                withContext(Dispatchers.IO) {
                    Updater.download(getApplication(), info) { p ->
                        viewModelScope.launch(Dispatchers.Main) { updateProgress = p }
                    }
                }
            }
            busy = null
            updateProgress = null
            val apk = file.getOrNull()
            if (apk == null) {
                flash(file.exceptionOrNull()?.message ?: "Download failed.")
                return@launch
            }
            val intent = Updater.installIntent(getApplication(), apk)
            if (intent == null) {
                flash("Downloaded file could not be opened.")
                return@launch
            }
            updateInfo = null
            flash("Installer opened. The downloaded APK is removed automatically.")
            runCatching { getApplication<Application>().startActivity(intent) }
                .onFailure { flash("Could not open the installer. Allow installing unknown apps for VANTA.") }
            viewModelScope.launch {
                delay(90_000)
                withContext(Dispatchers.IO) { Updater.purge(getApplication()) }
            }
        }
    }

    fun dismissUpdate() {
        updateInfo?.let { store.updateDismissedTag = it.tag }
        updateInfo = null
    }

    fun requestOpenShizuku() {
        val ctx = getApplication<Application>()
        val pm = ctx.packageManager
        val intent = pm.getLaunchIntentForPackage("moe.shizuku.privileged.api")
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { ctx.startActivity(intent) }.onFailure { flash("Could not open Shizuku.") }
        } else {
            flash("Shizuku is not installed.")
        }
    }

    fun requestShizukuPermission() {
        if (!Shell.requestShizuku()) {
            flash("Shizuku service is not running. Open Shizuku and start it first.")
        }
    }

    fun onShizukuResult(granted: Boolean) {
        if (granted) {
            flash("Shizuku granted. Console online.")
            refreshShell()
            settingsOpen = false
            sheet = null
            goTo(Tab.CONSOLE)
        } else {
            flash("Shizuku permission denied.")
        }
    }

    fun shellTest() {
        viewModelScope.launch {
            busy = "Testing shell"
            val res = withContext(Dispatchers.IO) { Shell.exec("id; getprop ro.product.model") }
            busy = null
            flash(if (res.ok) res.text.replace("\n", " · ") else res.text)
        }
    }

    fun totalActive(): Int = states.count { it.value == TweakState.ON }

    /** Deterministic state used only by the Roborazzi screenshot host. */
    fun seedPreview(mode: PreviewMode) {
        tab = when (mode) {
            PreviewMode.CONSOLE, PreviewMode.ONBOARDING -> Tab.CONSOLE
            PreviewMode.TUNE, PreviewMode.TUNE_SAMSUNG -> Tab.TUNE
            PreviewMode.APPS -> Tab.APPS
            PreviewMode.MONITOR -> Tab.MONITOR
            PreviewMode.SHELL -> Tab.SHELL
            PreviewMode.DB -> Tab.DB
            PreviewMode.BRAIN -> Tab.BRAIN
            PreviewMode.GAMES -> Tab.GAMES
            PreviewMode.SETTINGS -> Tab.CONSOLE
        }
        settingsOpen = mode == PreviewMode.SETTINGS
        onboarding = mode == PreviewMode.ONBOARDING
        category = when (mode) {
            PreviewMode.TUNE_SAMSUNG -> Cat.SAMSUNG
            PreviewMode.TUNE -> Cat.PERFORMANCE
            else -> null
        }
        appFilter = AppFilter.BLOAT
        shellMode = ShellMode.SHIZUKU
        device = DeviceInfo(
            brand = "samsung",
            manufacturer = "samsung",
            model = "SM-S928B",
            device = "e3q",
            android = "15",
            sdk = 35,
            abi = "arm64-v8a",
            buildId = "AP3A.240905.015.A2",
            ramGb = 12,
            cores = 8,
            isSamsung = true,
            isXiaomi = false,
            isOnePlus = false,
            isPixel = false
        )
        val coreFreqs = listOf(2802, 2802, 2600, 2400, 2000, 1800, 1500, 1200)
            .mapIndexed { i, mhz -> dev.vanta.tuner.core.CoreFreq(i, (mhz * 0.72f).toInt(), mhz) }
        stats = Stats(
            cpu = 34,
            ramUsed = (5.4 * 1024 * 1024 * 1024).toLong(),
            ramTotal = (11.2 * 1024 * 1024 * 1024).toLong(),
            storageUsed = (172.0 * 1024 * 1024 * 1024).toLong(),
            storageTotal = (256.0 * 1024 * 1024 * 1024).toLong(),
            battery = 78,
            charging = false,
            tempC = 36.4f,
            cpuTempC = 42.8f,
            refresh = 120f,
            netDown = 1_240_000,
            netUp = 86_000,
            cores = coreFreqs,
            thermal = 0,
            uptime = 183_420_000,
            currentMa = -420
        )
        cpuHistory.clear()
        listOf(
            22f, 31f, 27f, 44f, 38f, 52f, 47f, 34f, 29f, 41f, 56f, 48f,
            33f, 26f, 31f, 45f, 39f, 28f, 24f, 36f, 42f, 51f, 46f, 32f
        ).forEach { cpuHistory.add(it) }
        nativeSize = 1440 to 3120
        currentSize = 1440 to 3120
        currentDensity = 450
        refreshRates = listOf(24f, 30f, 60f, 96f, 120f)
        dnsMode = "hostname"
        dnsHost = "dns.adguard-dns.com"
        guardSeconds = 15
        paper = false
        pending = null
        hudRunning = false

        val activeCore = setOf(
            "anim", "blur", "transparency", "longpress", "multipress", "actlog",
            "fancyime", "cachedfreezer", "wifips", "netrec", "netscore", "headsup",
            "samsung_cpu", "samsung_aod", "samsung_battpct", "avrcp", "timeout",
            "haptics", "notifbadge", "smartreply", "secreport", "senderr", "skiphints",
            "wifiwake", "adaptnotif", "samsung_gamehome", "samsung_gamesdk"
        )
        val activePkg = setOf(
            "sam_bixby_agent", "sam_bixby_wakeup", "sam_bixby_home", "sam_members",
            "sam_tips", "sam_themes", "sam_cloud", "sam_pass", "sam_aremoji",
            "sam_video", "sam_quickshare", "sam_smartswitch"
        )
        states = Tweaks.all.associate { t ->
            val state = when {
                t.cat == Cat.SAMSUNG ->
                    if (t.id in activeCore || t.id in activePkg) TweakState.ON else TweakState.OFF
                t.cat == Cat.XIAOMI || t.cat == Cat.OPLUS || t.cat == Cat.ONEPLUS ||
                    t.cat == Cat.HONOR || t.cat == Cat.TRANSSION || t.cat == Cat.VIVO ->
                    TweakState.UNSUPPORTED
                t.cat == Cat.OTHER && t.pkg != null -> TweakState.UNSUPPORTED
                t.id in activeCore -> TweakState.ON
                else -> TweakState.OFF
            }
            t.id to state
        }
        values = mapOf(
            "global/window_animation_scale" to "0.5",
            "global/transition_animation_scale" to "0.5",
            "global/animator_duration_scale" to "0.5",
            "secure/long_press_timeout" to "250",
            "secure/multi_press_timeout" to "250",
            "global/wifi_power_save" to "0",
            "global/disable_window_blurs" to "1",
            "system/aod_mode" to "0",
            "system/status_bar_show_battery_percent" to "1",
            "global/bluetooth_avrcp_version" to "1.6",
            "system/screen_off_timeout" to "60000"
        )
        apps = listOf(
            AppEntry("com.android.chrome", "Chrome", false, false, true),
            AppEntry("com.google.android.youtube", "YouTube", false, false, true),
            AppEntry("com.supercell.clashofclans", "Clash of Clans", false, true, true),
            AppEntry("com.android.settings", "Settings", true, false, true),
            AppEntry("com.samsung.android.bixby.agent", "Bixby Voice", true, false, false),
            AppEntry("com.samsung.android.voc", "Samsung Members", true, false, false),
            AppEntry("com.samsung.android.app.tips", "Samsung Tips", true, false, true),
            AppEntry("com.miui.analytics", "MIUI Analytics", true, false, false),
            AppEntry("com.mi.globalbrowser", "Mi Browser", true, false, true),
            AppEntry("com.oplus.statistics", "OPlus Statistics", true, false, false),
            AppEntry("com.google.android.apps.tachyon", "Google Meet", true, false, true),
            AppEntry("com.motorola.motocare", "Moto Care", true, false, false)
        )
        shellLines.clear()
        shellLines.addAll(
            listOf(
                "vanta@SM-S928B ~ $ id",
                "uid=2000(shell) gid=2000(shell) groups=2000(shell),1004(input),1007(log),1011(adb),1015(sdcard_rw),1028(sdcard_r),3001(net_bt_admin),3002(net_bt),3003(inet),3006(net_bw_stats),3009(readproc),3011(uhid),3012(readtracefs) context=u:r:shell:s0",
                "vanta@SM-S928B ~ $ getprop ro.product.model",
                "SM-S928B",
                "vanta@SM-S928B ~ $ settings get global cached_apps_freezer",
                "enabled",
                "vanta@SM-S928B ~ $ pm list packages -d | head -n 6",
                "package:com.samsung.android.bixby.agent",
                "package:com.samsung.android.bixby.wakeup",
                "package:com.samsung.android.app.spage",
                "package:com.samsung.android.voc",
                "package:com.samsung.android.app.tips",
                "package:com.samsung.android.themestore",
                "vanta@SM-S928B ~ $"
            )
        )
        dbEntries = listOf(
            "system|screen_off_timeout|60000",
            "system|peak_refresh_rate|120",
            "system|min_refresh_rate|60",
            "system|show_touches|0",
            "system|pointer_location|1",
            "system|font_scale|1.0",
            "global|window_animation_scale|0.5",
            "global|transition_animation_scale|0.5",
            "global|animator_duration_scale|1.0",
            "global|low_power|0",
            "global|cached_apps_freezer|enabled",
            "global|wifi_scan_always_enabled|1",
            "global|private_dns_mode|hostname",
            "global|private_dns_specifier|dns.adguard-dns.com",
            "global|always_finish_activities|0",
            "global|debug_layout|1",
            "global|night_display_activated|0",
            "secure|long_press_timeout|400",
            "secure|doze_enabled|1",
            "secure|spell_checker_enabled|0",
            "secure|camera_lift_trigger_enabled|1",
            "secure|samsung_edge_lighting|1"
        ).mapNotNull { raw ->
            val p = raw.split('|')
            runCatching {
                dev.vanta.tuner.core.DbCatalog.describe(p[0], p[1], p[2])
            }.getOrNull()
        }
        dbCounts = mapOf("system" to 6, "secure" to 5, "global" to 11)
        dbNs = "all"
        dbError = null
        brainReport = Brain.analyse(device!!, stats, states, values, dbEntries)
        brainSelected = Tweaks.byId["anim"]
        brainProjections = brainSelected?.let { Brain.whatIf(it, stats, states, values) } ?: emptyList()

        gameSelected = apps.firstOrNull { it.game } ?: apps.firstOrNull()
        gameConfig = AppGameConfig(
            pkg = "com.supercell.clashofclans",
            label = "Clash of Clans",
            downscale = 0.75f,
            fps = 90,
            mode = 1,
            backend = "vulkan",
            angle = false,
            extras = mapOf("touchRate" to "240")
        )
        gameReadback = GameReadback(
            "downscale=0.75,frame_rate=90,rendering=vulkan",
            "available game modes: [1, 2, 3]",
            "downscale=0.75,frame_rate=90,rendering=vulkan,angle=0",
            "GamePackage: com.supercell.clashofclans", "", ""
        )
        romValues = mapOf(
            "global/game_driver_fps_limit" to "90",
            "global/game_default_frame_rate" to "60",
            "global/game_refresh_rate" to "120",
            "global/angle_gl_driver_selection_pkgs" to "null",
            "secure/game_overlay" to "null",
            "system/touch_latency" to "1"
        )

        toast = null
        busy = null
        progress = null
    }

    companion object {
        /** When true, the real device polling loop is skipped for JVM screenshots. */
        @Volatile
        var previewMode: Boolean = false
    }
}
