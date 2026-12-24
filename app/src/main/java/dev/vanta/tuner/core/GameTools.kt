package dev.vanta.tuner.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Two real command paths used by Android game-mode implementations. */
enum class CommandMode(val label: String, val detail: String) {
    DEFAULT(
        "cmd game",
        "Per-user override through the game service. Higher priority when the ROM implements it."
    ),
    ALTERNATIVE(
        "device_config",
        "Device-wide game_overlay flags. Use when the ROM rejects cmd game."
    )
}

data class AppGameConfig(
    val pkg: String,
    val label: String = pkg,
    val downscale: Float = 1f,
    val fps: Int = 0,
    val mode: Int = 0,
    val backend: String = "native",
    val angle: Boolean = false,
    val extras: Map<String, String> = emptyMap()
) {
    fun overlayValue(): String = buildString {
        append("downscale=").append(downscale)
        if (fps > 0) append(",frame_rate=").append(fps)
        if (backend != "native") append(",rendering=").append(backend)
        append(",angle=").append(if (angle) 1 else 0)
        extras.forEach { (k, v) -> append(',').append(k).append('=').append(v) }
    }
}

data class GameReadback(
    val configs: String,
    val modes: String,
    val overlay: String,
    val dump: String,
    val anglePkgs: String,
    val angleValues: String
) {
    val hasEvidence: Boolean get() =
        configs.isNotBlank() || overlay.isNotBlank() || dump.isNotBlank() || modes.isNotBlank()
}

data class GameOutcome(val ok: Boolean, val message: String, val readback: GameReadback? = null)

/** Reads the downscale value stored specifically in Android's Custom Game Mode (mode 4). */
fun parseCustomModeScale(configs: String): Float? {
    val modeBlock = Regex("""(?<!\d)4\s*=\s*\[([^\]]*)\]""")
        .find(configs)?.groupValues?.getOrNull(1) ?: return null
    return Regex("""Scaling:\s*([0-9]+(?:\.[0-9]+)?)""")
        .find(modeBlock)?.groupValues?.getOrNull(1)?.toFloatOrNull()
}

/** Experimental keys a vendor ROM may read from game_overlay. */
data class ExperimentalKey(val key: String, val label: String, val detail: String, val values: List<String>)

object GameCatalog {
    val backends = listOf(
        "native" to "Native — no rendering override",
        "angle" to "ANGLE — translation layer, widest compatibility",
        "vulkan" to "Vulkan — low-level API where supported",
        "opengles" to "OpenGL ES — classic driver path",
        "skiavk" to "Skia + Vulkan — 2D renderer over Vulkan",
        "skiagl" to "Skia + GL — 2D renderer over OpenGL"
    )

    val experimental = listOf(
        ExperimentalKey("frameRateLimit", "Frame-rate limit", "Vendor-specific FPS ceiling, usually an integer number of frames.", listOf("", "0", "30", "60", "90", "120", "144")),
        ExperimentalKey("framerateLimit", "Frame-rate limit (alt)", "Alternate spelling used by some OEM frameworks.", listOf("", "0", "30", "60", "90", "120")),
        ExperimentalKey("refreshRate", "Panel refresh rate", "Requests a specific panel refresh rate in Hz.", listOf("", "60", "90", "120", "144")),
        ExperimentalKey("game_refresh_rate", "Game refresh rate", "Game-specific refresh-rate hint found on Realme, Samsung and Infinix builds.", listOf("", "60", "90", "120", "144")),
        ExperimentalKey("game_overlay_refresh_rate", "Overlay refresh rate", "Alternative game refresh-rate key found on some ROMs.", listOf("", "60", "90", "120")),
        ExperimentalKey("touchRate", "Touch sampling rate", "Touch polling rate in Hz, where the ROM exposes it.", listOf("", "120", "240", "360", "960")),
        ExperimentalKey("game_touch_rate", "Game touch rate", "Game-specific touch sampling rate on Samsung and nubia builds.", listOf("", "120", "240", "960")),
        ExperimentalKey("touch_latency", "Touch latency level", "OEM touch-latency mode, usually 0, 1 or 2.", listOf("", "0", "1", "2")),
        ExperimentalKey("upscale", "Upscale", "OEM flag that enables upscaling after a downscale request.", listOf("", "0", "1")),
        ExperimentalKey("scaling", "Scaling", "OEM flag paired with downscaleFactor.", listOf("", "0", "1")),
        ExperimentalKey("downscale", "Downscale", "OEM downscale switch when the ROM keeps it separate from cmd game.", listOf("", "0", "1")),
        ExperimentalKey("skiavkthreaded", "Threaded SkiaVK", "Vendor-specific flag for threaded Skia over Vulkan.", listOf("", "0", "1"))
    )

    data class RomKey(val ns: String, val key: String, val label: String, val detail: String, val values: List<String>)

    val romKeys = listOf(
        RomKey("global", "game_driver_fps_limit", "Game driver FPS limit", "Device-wide frame-rate cap read by some vendor game drivers.", listOf("0", "30", "60", "90", "120", "144")),
        RomKey("global", "game_default_frame_rate", "Default game frame rate", "Fallback frame rate the framework offers to games that do not set one.", listOf("30", "60", "90", "120")),
        RomKey("global", "game_refresh_rate", "Game refresh rate", "Device-wide game refresh-rate hint.", listOf("60", "90", "120", "144")),
        RomKey("global", "game_overlay_refresh_rate", "Overlay refresh rate", "Alternative device-wide refresh-rate hint.", listOf("60", "90", "120")),
        RomKey("secure", "game_overlay", "Game overlay table", "Raw game_overlay string some ROMs read instead of device_config.", listOf("")),
        RomKey("global", "angle_gl_driver_selection_pkgs", "ANGLE package list", "Packages with an explicit ANGLE driver selection. Semicolon-separated.", listOf("")),
        RomKey("global", "angle_gl_driver_selection_values", "ANGLE driver values", "Driver names matched positionally to the package list. Use 'angle' or 'native'.", listOf("angle", "native")),
        RomKey("system", "touch_latency", "Touch latency", "OEM touch-latency level.", listOf("0", "1", "2")),
        RomKey("system", "upscale", "Upscale flag", "OEM upscale flag used with scaling.", listOf("0", "1")),
        RomKey("system", "scaling", "Scaling flag", "OEM scaling flag used with downscaleFactor.", listOf("0", "1"))
    )
}

/** Reads and writes real per-app game configuration through Shizuku/root. */
class GameTools(private val store: Store) {

    suspend fun read(pkg: String): GameReadback = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext GameReadback("", "", "", "", "", "")
        }
        val script = buildString {
            append("echo __CFG__; cmd game list-configs $pkg 2>&1\n")
            append("echo __MODES__; cmd game list-modes $pkg 2>&1\n")
            append("echo __OVERLAY__; device_config get game_overlay $pkg 2>&1\n")
            append("echo __DUMP__; dumpsys game 2>&1 | grep -m 20 -F '$pkg'\n")
            append("echo __ANGLE_PKGS__; settings get global angle_gl_driver_selection_pkgs 2>&1\n")
            append("echo __ANGLE_VALS__; settings get global angle_gl_driver_selection_values 2>&1\n")
        }
        val res = Shell.exec(script, 60_000)
        val sections = HashMap<String, StringBuilder>()
        var current = ""
        res.out.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            if (line.startsWith("__") && line.endsWith("__")) {
                current = line.removePrefix("__").removeSuffix("__")
                sections[current] = StringBuilder()
                return@forEach
            }
            if (current.isNotEmpty() && !line.startsWith("__")) {
                sections.getOrPut(current) { StringBuilder() }.append(line).append('\n')
            }
        }
        fun get(k: String) = sections[k]?.toString()?.trim()?.removePrefix("null").orEmpty()
        GameReadback(
            get("CFG"), get("MODES"), get("OVERLAY"), get("DUMP"),
            get("ANGLE_PKGS"), get("ANGLE_VALS")
        )
    }

    suspend fun apply(cfg: AppGameConfig, mode: CommandMode): GameOutcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext GameOutcome(false, "Start Shizuku or grant root first.")
        }
        if (!cfg.pkg.matches(Regex("[A-Za-z0-9_.]+"))) {
            return@withContext GameOutcome(false, "Invalid Android package name.")
        }
        if (cfg.downscale !in listOf(1f, 0.9f, 0.85f, 0.8f, 0.75f, 0.7f, 0.65f, 0.6f, 0.55f, 0.5f, 0.45f, 0.4f, 0.35f, 0.3f)) {
            return@withContext GameOutcome(false, "Unsupported downscale value.")
        }
        val before = read(cfg.pkg)
        val cmds = mutableListOf<String>()
        when (mode) {
            CommandMode.DEFAULT -> {
                // Android 17: use the supported custom intervention command.
                // Do not reset first; reset can clear the selected game mode.
                val scaleArg = if (cfg.downscale == 1f) "disable" else cfg.downscale.toString()
                val fpsArg = if (cfg.fps > 0) " --fps ${cfg.fps}" else ""
                val modeArg = if (cfg.mode == 4) " --mode 4" else ""
                cmds += "cmd game set$modeArg --downscale $scaleArg$fpsArg ${cfg.pkg}"
                if (cfg.mode > 0) {
                    val selectedMode = if (cfg.mode == 4) "custom" else cfg.mode.toString()
                    cmds += "cmd game mode $selectedMode ${cfg.pkg}"
                }
            }
            CommandMode.ALTERNATIVE -> {
                cmds += "cmd game reset ${cfg.pkg} >/dev/null 2>&1 || true"
                cmds += "device_config put game_overlay ${cfg.pkg} '${cfg.overlayValue().replace("'", "'\\''")}'"
                if (cfg.mode > 0) cmds += "cmd game mode ${cfg.mode} ${cfg.pkg}"
            }
        }
        if (cfg.angle) cmds += angleCommand(cfg.pkg, before)

        var failure: String? = null
        for (cmd in cmds) {
            val r = Shell.exec(cmd, 30_000)
            if (!r.ok) {
                failure = r.text.ifBlank { "exit ${r.code}" }
                break
            }
        }
        if (failure != null) {
            return@withContext GameOutcome(false, "Rejected: $failure. Nothing further was written.")
        }
        delay(200)
        val after = read(cfg.pkg)
        val expectedScale = cfg.downscale
        val configMatches = when (mode) {
            CommandMode.DEFAULT -> after.configs.contains("Scaling:${cfg.downscale}")
            CommandMode.ALTERNATIVE -> after.overlay.contains("downscale=${cfg.downscale}") ||
                after.configs.contains("Scaling:${cfg.downscale}")
        }
        // Some ROMs expose a second, runtime-oriented view through dumpsys game.
        // If it reports a different scale, do not treat the stored intervention as active.
        val dumpScale = Regex("""Scaling:\s*([0-9]+(?:\.[0-9]+)?)""")
            .find(after.dump)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        val runtimeConflict = dumpScale != null && kotlin.math.abs(dumpScale - expectedScale) > 0.001f
        val verified = configMatches && !runtimeConflict
        if (verified) store.saveGameConfig(cfg)
        val status = when {
            runtimeConflict -> "stored config conflicts with GAME DUMP (runtime scaling not verified)"
            verified && dumpScale != null -> "config and GAME DUMP agree"
            verified -> "config stored; runtime scaling is not exposed by this ROM"
            else -> "not verified"
        }
        store.addLog(
            "Game ${cfg.pkg}: $status (${mode.label}) ${cfg.overlayValue()}",
            verified
        )
        GameOutcome(
            !runtimeConflict,
            when {
                runtimeConflict -> "Config is stored as ${cfg.downscale}, but GAME DUMP reports Scaling:$dumpScale. Runtime scaling is not verified; config was not saved as active."
                verified && dumpScale != null -> "Config stored and GAME DUMP matches the requested scaling."
                verified -> "Config stored and read back. This ROM does not expose runtime scaling, so active rendering cannot be confirmed."
                else -> "Android did not confirm the requested scale. The config was not saved as active."
            },
            after
        )
    }

    private fun angleCommand(pkg: String, before: GameReadback): String {
        val pkgs = before.anglePkgs.split(';').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.toMutableList()
        val vals = before.angleValues.split(';').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.toMutableList()
        val index = pkgs.indexOf(pkg)
        if (index >= 0) {
            if (index < vals.size) vals[index] = "angle"
        } else {
            pkgs += pkg
            vals += "angle"
        }
        return "settings put global angle_gl_driver_selection_pkgs '${pkgs.joinToString(";")}' ; " +
            "settings put global angle_gl_driver_selection_values '${vals.joinToString(";")}'"
    }

    suspend fun reset(pkg: String): GameOutcome = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext GameOutcome(false, "Start Shizuku or grant root first.")
        }
        if (!pkg.matches(Regex("[A-Za-z0-9_.]+"))) {
            return@withContext GameOutcome(false, "Invalid Android package name.")
        }
        val before = read(pkg)
        val pkgs = before.anglePkgs.split(';').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.toMutableList()
        val vals = before.angleValues.split(';').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.toMutableList()
        val index = pkgs.indexOf(pkg)
        val commands = mutableListOf<String>(
            "cmd game reset $pkg >/dev/null 2>&1 || true",
            "device_config delete game_overlay $pkg >/dev/null 2>&1 || true"
        )
        if (index >= 0) {
            pkgs.removeAt(index)
            if (index < vals.size) vals.removeAt(index)
            commands += "settings put global angle_gl_driver_selection_pkgs '${pkgs.joinToString(";")}'"
            commands += "settings put global angle_gl_driver_selection_values '${vals.joinToString(";")}'"
        }
        commands.forEach { Shell.exec(it, 25_000) }
        store.deleteGameConfig(pkg)
        delay(150)
        val after = read(pkg)
        store.addLog("Game config reset for $pkg", true)
        GameOutcome(true, "Per-app config reset. Device defaults are in force again.", after)
    }

    suspend fun romValue(ns: String, key: String): String = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext ""
        Shell.exec("settings get $ns $key", 10_000).text.trim().removePrefix("null")
    }

    suspend fun setRom(ns: String, key: String, value: String, delete: Boolean): Outcome =
        withContext(Dispatchers.IO) {
            if (Shell.refresh() == ShellMode.NONE) return@withContext Outcome(false, "No privileged shell.")
            val cmd = if (delete) "settings delete $ns $key"
                      else "settings put $ns $key ${Shell.q(value)}"
            val write = Shell.exec(cmd, 20_000)
            if (!write.ok) {
                val msg = "ROM setting $ns/$key rejected: ${write.text}"
                store.addLog(msg, false)
                return@withContext Outcome(false, msg)
            }
            delay(120)
            val after = romValue(ns, key)
            val verified = if (delete) after.isBlank() else after == value
            val msg = if (verified) "$ns/$key = ${if (delete) "(deleted)" else value} · verified"
                      else "$ns/$key written but read-back differs: '$after'"
            store.addLog(msg, verified)
            Outcome(verified, msg)
        }
}

object GameStore {
    fun get(store: Store): GameTools = holder ?: synchronized(this) {
        holder ?: GameTools(store).also { holder = it }
    }
    @Volatile
    private var holder: GameTools? = null
}
