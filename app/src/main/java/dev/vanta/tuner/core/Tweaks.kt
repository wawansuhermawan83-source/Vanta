package dev.vanta.tuner.core

enum class Cat(val label: String, val code: String) {
    PERFORMANCE("PERFORMANCE", "P"),
    DISPLAY("DISPLAY", "D"),
    TOUCH("TOUCH", "T"),
    NETWORK("NETWORK", "N"),
    BATTERY("BATTERY", "B"),
    PRIVACY("PRIVACY", "V"),
    SYSTEM("SYSTEM", "S"),
    SAMSUNG("SAMSUNG / ONE UI", "A"),
    XIAOMI("XIAOMI / HYPEROS", "X"),
    OPLUS("OPPO / COLOROS / REALME", "C"),
    ONEPLUS("ONEPLUS / OXYGENOS", "Q"),
    HONOR("HONOR / MAGICOS", "H"),
    TRANSSION("INFINIX / TECNO / ITEL", "I"),
    VIVO("VIVO / ORIGINOS", "Y"),
    OTHER("OTHER OEM", "Z")
}

enum class TweakState { ON, OFF, UNKNOWN, UNSUPPORTED, WORKING }

data class SettingKey(val ns: String, val key: String) {
    val id: String get() = "$ns/$key"
    fun getCmd(): String = "settings get $ns $key"
    fun putCmd(value: String): String = "settings put $ns $key ${Shell.q(value)}"
    fun delCmd(): String = "settings delete $ns $key"
}

data class Tweak(
    val id: String,
    val title: String,
    val blurb: String,
    val detail: String,
    val cat: Cat,
    val impact: Int,
    val risk: Int = 1,
    val settings: List<SettingKey> = emptyList(),
    val onValues: List<String> = emptyList(),
    val onCmd: List<String> = emptyList(),
    val offCmd: List<String> = emptyList(),
    /** When set, apply disables this package for user 0 and revert enables it again. */
    val pkg: String? = null,
    val readCmd: String? = null,
    val onMarker: String? = null,
    val brands: Set<String> = emptySet(),
    val minSdk: Int = 29,
    val minRamGb: Int = 0,
    val guard: Boolean = false,
    val reboot: Boolean = false,
    val oneShot: Boolean = false,
    val warn: String? = null
) {
    fun commands(): List<String> {
        val out = mutableListOf<String>()
        if (pkg != null) out += "pm disable-user --user 0 $pkg"
        settings.forEachIndexed { i, key ->
            val v = onValues.getOrNull(i) ?: onValues.lastOrNull() ?: "1"
            out += key.putCmd(v)
        }
        out += onCmd
        return out
    }

    fun revertPreview(): List<String> {
        val out = mutableListOf<String>()
        if (pkg != null) out += "pm enable $pkg"
        out += offCmd
        settings.forEach { out += it.delCmd() }
        return out
    }

    fun revertCommands(): List<String> {
        val out = mutableListOf<String>()
        if (pkg != null) out += "pm enable $pkg"
        out += offCmd
        return out
    }

    fun unsupportedReason(info: DeviceInfo): String? {
        if (info.sdk < minSdk) return "Requires Android ${minSdk}+"
        if (brands.isNotEmpty()) {
            val deviceBrands = listOf(info.brand, info.manufacturer).joinToString(" ")
            if (brands.none { deviceBrands.contains(it) }) return "Not supported on this OEM"
        }
        if (minRamGb > 0 && info.ramGb < minRamGb) return "Requires ${minRamGb} GB RAM"
        return null
    }

    fun currentValue(states: Map<String, String?>): String? =
        settings.firstOrNull()?.let { states[it.id] }
}

data class OneShot(
    val id: String,
    val title: String,
    val blurb: String,
    val detail: String,
    val cmd: String,
    val timeoutMs: Long = 60_000,
    val risk: Int = 1,
    val warn: String? = null
)

data class Step(val id: String, val on: Boolean = true)
data class Profile(
    val id: String,
    val title: String,
    val sub: String,
    val detail: String,
    val steps: List<Step>
)

data class DnsPreset(val id: String, val label: String, val mode: String, val host: String)

data class Bloat(val pkg: String, val label: String, val brand: String = "", val note: String = "")

object Tweaks {
    private fun key(ns: String, k: String) = SettingKey(ns, k)

    private fun toggle(
        id: String,
        title: String,
        blurb: String,
        detail: String,
        cat: Cat,
        impact: Int,
        risk: Int,
        ns: String,
        k: String,
        on: String,
        warn: String? = null,
        brands: Set<String> = emptySet(),
        minRamGb: Int = 0,
        minSdk: Int = 29,
        reboot: Boolean = false
    ) = Tweak(
        id = id, title = title, blurb = blurb, detail = detail, cat = cat,
        impact = impact, risk = risk, settings = listOf(key(ns, k)), onValues = listOf(on),
        warn = warn, brands = brands, minRamGb = minRamGb, minSdk = minSdk, reboot = reboot
    )

    private val SAM = setOf("samsung")
    private val MI = setOf("xiaomi", "redmi", "poco")
    private val OPLUS = setOf("oppo", "realme", "oneplus")
    private val ONEPLUS = setOf("oneplus")
    private val HONOR = setOf("honor")
    private val TRANS = setOf("infinix", "tecno", "itel", "transsion")
    private val VIVO = setOf("vivo", "iqoo")
    private val MOTO = setOf("motorola")
    private val ASUS = setOf("asus")
    private val SONY = setOf("sony")
    private val NOKIA = setOf("hmd", "nokia")
    private val GOOGLE = emptySet<String>()

    private fun pkgTweak(
        id: String,
        title: String,
        blurb: String,
        cat: Cat,
        impact: Int,
        risk: Int,
        name: String,
        brands: Set<String>,
        warn: String? = null
    ) = Tweak(
        id = id,
        title = title,
        blurb = blurb,
        detail = "Disables $title ($name) for user 0. The app disappears from the launcher and stops running, syncing or collecting data in the background. No app data is deleted. Revert re-enables the exact package, and Restore Everything re-enables every package VANTA disabled.",
        cat = cat,
        impact = impact,
        risk = risk,
        pkg = name,
        brands = brands,
        warn = warn
    )

    private val base: List<Tweak> = listOf(
        Tweak(
            id = "anim", title = "UI animation speed", blurb = "Cut system animations to 0.5×",
            detail = "Scales window, transition and animator durations to half speed. Navigation and app launches feel immediate without breaking animation callbacks. Revert restores each original scale exactly.",
            cat = Cat.PERFORMANCE, impact = 3, risk = 1,
            settings = listOf(key("global", "window_animation_scale"), key("global", "transition_animation_scale"), key("global", "animator_duration_scale")),
            onValues = listOf("0.5", "0.5", "0.5")
        ),
        toggle(
            "blur", "Disable window blurs", "Remove real-time background blur passes",
            "Turns off the system window blur effect (Android 12+). Frees GPU time during app switches, notification shade pulls and quick settings. Purely visual.",
            Cat.DISPLAY, 2, 1, "global", "disable_window_blurs", "1"
        ),
        toggle(
            "transparency", "Reduce transparency", "Flatten translucent system surfaces",
            "Asks the system to reduce transparency in surfaces and dialogs. Lower GPU composition cost, slightly more readable text over busy wallpapers.",
            Cat.DISPLAY, 2, 1, "global", "accessibility_reduce_transparency", "1"
        ),
        toggle(
            "longpress", "Faster long-press", "Long-press timeout 250 ms",
            "Shortens the long-press recognition window. Useful for games and dense lists. 250 ms is conservative; the ROM may clamp the value.",
            Cat.TOUCH, 2, 1, "secure", "long_press_timeout", "250"
        ),
        toggle(
            "multipress", "Faster multi-press", "Double-tap timeout 250 ms",
            "Reduces the multi-press window so double taps register sooner. Does not change single-tap latency.",
            Cat.TOUCH, 1, 1, "secure", "multi_press_timeout", "250"
        ),
        toggle(
            "touchblock", "Minimal touch blocking", "Remove post-gesture touch dead time",
            "Drops the touch blocking period to zero. On most ROMs this removes a small post-gesture delay. A few ROMs use it as a debounce, so test scrolling after applying.",
            Cat.TOUCH, 2, 2, "secure", "touch_blocking_period", "0",
            warn = "If you see ghost taps or accidental double taps, revert immediately."
        ),
        toggle(
            "actlog", "Disable activity logging", "Stop per-launch activity start records",
            "Turns off the system's activity-start logging. Slightly reduces I/O during app launches. No effect on crash logs.",
            Cat.PERFORMANCE, 2, 1, "global", "activity_starts_logging_enabled", "0"
        ),
        toggle(
            "apperr", "Hide crash dialogs", "Suppress system app-error popups",
            "Prevents the 'app has stopped' dialog from interrupting the foreground app. Crashes are still logged. Useful for gaming; can hide a real problem, so use deliberately.",
            Cat.SYSTEM, 1, 2, "global", "hide_error_dialogs", "1"
        ),
        toggle(
            "secreport", "Disable security reports", "Stop automatic security report uploads",
            "Disables the system's periodic security report upload. Saves a little background network and CPU. Google Play Protect scanning is unaffected.",
            Cat.PRIVACY, 1, 1, "system", "send_security_reports", "0"
        ),
        toggle(
            "senderr", "Disable error reporting", "Stop app-error report broadcasts",
            "Stops the framework from sending app error reports. Reduces background work after crashes. Crash data stays local.",
            Cat.PRIVACY, 1, 1, "secure", "send_action_app_error", "0"
        ),
        toggle(
            "headsup", "Suppress heads-up banners", "Keep notifications out of the game",
            "Disables floating heads-up notification banners. Notifications still arrive in the shade and on the lock screen. Ideal for matches and screen recording.",
            Cat.SYSTEM, 2, 1, "global", "heads_up_notifications_enabled", "0"
        ),
        Tweak(
            id = "perf", title = "Fixed performance mode", blurb = "Pin CPU/GPU to sustained maximum",
            detail = "Asks the platform to hold a fixed high-performance state. Reduces scheduler ramp-up and throttling hysteresis during long sessions. Generates heat and drains battery; not a thermal override.",
            cat = Cat.PERFORMANCE, impact = 3, risk = 3,
            onCmd = listOf("cmd power set-fixed-performance-mode-enabled true"),
            offCmd = listOf("cmd power set-fixed-performance-mode-enabled false"),
            readCmd = "dumpsys power | grep -m1 mFixedPerformanceModeEnabled",
            onMarker = "true",
            warn = "This can raise surface temperature and shorten battery life. VANTA blocks it below 15% battery or above 45 °C."
        ),
        Tweak(
            id = "zram", title = "Disable ZRAM", blurb = "Stop swap compression on 8 GB+ devices",
            detail = "Disables compressed swap. On devices with enough physical RAM this removes compression CPU overhead and can reduce stutter. On low-RAM phones it will cause aggressive app reloads.",
            cat = Cat.PERFORMANCE, impact = 2, risk = 3,
            settings = listOf(key("global", "zram_enabled")), onValues = listOf("0"),
            minRamGb = 8,
            warn = "Only for 8 GB+ devices. Reboot may be required. Revert if apps start reloading."
        ),
        toggle(
            "wifips", "Disable Wi-Fi power save", "Keep the Wi-Fi radio at full power",
            "Disables Wi-Fi power-save polling. Can reduce latency spikes and packet loss at the cost of battery. Most visible in online games and large downloads.",
            Cat.NETWORK, 2, 2, "global", "wifi_power_save", "0",
            warn = "Expect a small battery cost. Revert when you do not need low latency."
        ),
        toggle(
            "mobilealways", "Mobile data always active", "Faster Wi-Fi/cellular handoff",
            "Keeps cellular data active while on Wi-Fi so the handoff is instant. Increases standby drain and may use carrier data during weak Wi-Fi.",
            Cat.NETWORK, 1, 2, "global", "mobile_data_always_on", "1",
            warn = "Carrier data may be used during Wi-Fi dropouts."
        ),
        toggle(
            "ble", "Disable background BLE scan", "Stop always-on Bluetooth LE scanning",
            "Turns off the always-on BLE scan used by nearby/beacon features. Reduces background wakeups and radio time.",
            Cat.BATTERY, 1, 1, "global", "ble_scan_always_enabled", "0"
        ),
        toggle(
            "netrec", "Disable network suggestions", "Stop automatic network recommendations",
            "Prevents the system from recommending and probing open networks. Less background scanning and fewer notification prompts.",
            Cat.NETWORK, 1, 1, "global", "network_recommendations_enabled", "0"
        ),
        toggle(
            "netscore", "Disable network scoring UI", "Turn off quality-scoring overlays",
            "Stops the network quality scoring interface from running. A small reduction in connectivity background work.",
            Cat.NETWORK, 1, 1, "global", "network_scoring_ui_enabled", "0"
        ),
        toggle(
            "tether", "Hardware tether offload", "Use the modem's tethering engine",
            "Re-enables hardware offload for USB/Wi-Fi tethering, reducing CPU load and improving throughput while sharing a connection.",
            Cat.NETWORK, 1, 1, "global", "tether_offload_disabled", "0"
        ),
        toggle(
            "cellboot", "Cellular on boot", "Restore mobile data automatically",
            "Enables cellular data automatically at boot. Avoids a dead connection until you unlock and toggle data manually.",
            Cat.NETWORK, 1, 1, "global", "enable_cellular_on_boot", "1"
        ),
        toggle(
            "autops", "Disable auto power save", "No surprise battery-saver throttling",
            "Stops the system from automatically entering power-save mode. Keeps frame pacing consistent at low battery; battery will drain faster.",
            Cat.BATTERY, 1, 2, "global", "automatic_power_save_mode", "0"
        ),
        toggle(
            "adaptivebat", "Disable adaptive battery", "Stop learned background throttling",
            "Disables adaptive battery's learned app throttling. Can keep background apps alive more consistently, at a battery cost. Profiles can re-enable it.",
            Cat.BATTERY, 1, 2, "global", "adaptive_battery_management_enabled", "0"
        ),
        toggle(
            "apprestrict", "Restrict background activity", "Tighter background app limits",
            "Enables the platform's app-restriction policy for background activity. Saves battery but may delay notifications from restricted apps.",
            Cat.BATTERY, 2, 2, "global", "app_restriction_enabled", "true",
            warn = "Test messaging and alarm apps after applying."
        ),
        toggle(
            "sleepsense", "Disable intelligent sleep", "Stop attention-based screen timeout",
            "Turns off intelligent sleep, which uses sensors to keep the screen awake while you look at it. Saves sensor wakeups; the screen may time out while reading.",
            Cat.BATTERY, 1, 1, "system", "intelligent_sleep_mode", "0"
        ),
        toggle(
            "adaptsleep", "Disable adaptive sleep", "Turn off screen attention",
            "Disables the camera/sensor based screen-attention feature. Saves power and avoids camera sensor wakeups.",
            Cat.BATTERY, 1, 1, "secure", "adaptive_sleep", "0"
        ),
        toggle(
            "devopts", "Hide developer options", "Reduce rooted/debug device signals",
            "Turns off the Developer options master switch. Some banking and anti-cheat apps check it. Shizuku keeps running until reboot, but USB debugging and wireless debugging stop.",
            Cat.SYSTEM, 2, 3, "global", "development_settings_enabled", "0",
            warn = "You will lose USB/wireless debugging until you re-enable Developer options in Settings. Do this last."
        ),
        Tweak(
            id = "freeform", title = "Freeform windows", blurb = "Enable resizable floating app windows",
            detail = "Enables the hidden freeform window manager support and makes activities resizable. After a reboot, apps can open in floating windows on supported ROMs. Many OEM ROMs ignore this flag.",
            cat = Cat.DISPLAY, impact = 2, risk = 2,
            settings = listOf(key("global", "enable_freeform_support"), key("global", "force_resizable_activities")),
            onValues = listOf("1", "1"), reboot = true,
            warn = "Requires a reboot. Some OEM launchers ignore freeform support."
        ),
        toggle(
            "wifiscan", "Disable always-on Wi-Fi scan", "Stop background Wi-Fi location scans",
            "Disables always-on Wi-Fi scanning used for location. Reduces background radio activity and improves privacy.",
            Cat.PRIVACY, 1, 1, "global", "wifi_scan_always_enabled", "0"
        ),
        toggle(
            "wifithrottle", "Disable Wi-Fi scan throttle", "Scan more often when searching",
            "Removes the scan throttle so the device can scan for networks more frequently. Faster reconnects, slightly more battery use.",
            Cat.NETWORK, 1, 1, "global", "wifi_scan_throttle_enabled", "0"
        ),
        toggle(
            "samsung_gamesdk", "Samsung Game SDK off", "Stop the Samsung game SDK service",
            "Disables Samsung's Game SDK integration. Reduces background game-related services and some OEM throttling hooks.",
            Cat.SAMSUNG, 2, 2, "secure", "gamesdk_version", "0", brands = SAM
        ),
        toggle(
            "samsung_gamehome", "Samsung Game Home off", "Remove the Game Launcher home layer",
            "Turns off Samsung's Game Launcher home surface. Games still launch normally; the extra home layer and its background services stop.",
            Cat.SAMSUNG, 1, 1, "secure", "game_home_enable", "0", brands = SAM
        ),
        toggle(
            "samsung_bixby", "Block Bixby during games", "Stop Bixby game interruptions",
            "Blocks Bixby activation while a game is in the foreground. Prevents accidental voice-assistant overlays during play.",
            Cat.SAMSUNG, 1, 1, "secure", "game_bixby_block", "1", brands = SAM
        ),
        toggle(
            "samsung_gamethermal", "Samsung game thermal control off", "Disable Samsung game auto-throttling",
            "Disables Samsung's game auto temperature control. Higher sustained clocks, higher surface temperature. The platform thermal HAL still protects the device.",
            Cat.SAMSUNG, 2, 3, "secure", "game_auto_temperature_control", "0",
            brands = SAM,
            warn = "Heat risk. Do not combine with fixed performance mode in hot environments."
        ),
        toggle(
            "samsung_cpu", "Samsung enhanced CPU response", "Allow faster CPU frequency spikes",
            "Enables Samsung's enhanced CPU responsiveness, letting cores ramp to peak frequency sooner without leaving optimized mode.",
            Cat.SAMSUNG, 1, 1, "global", "sem_enhanced_cpu_responsiveness", "1", brands = SAM
        ),
        toggle(
            "samsung_ramplus", "Disable Samsung RAM Plus", "Remove virtual RAM expansion",
            "Disables Samsung RAM Plus. Frees storage and avoids swapping to slow flash on 8 GB+ devices. Not recommended on 6 GB or lower.",
            Cat.SAMSUNG, 2, 2, "global", "ram_expand_size_list", "0",
            brands = SAM, minRamGb = 8,
            warn = "8 GB+ only. Re-enable if apps reload aggressively."
        ),
        toggle(
            "samsung_aod", "Disable Samsung AOD", "Turn off Always On Display",
            "Disables Samsung's Always On Display. Saves panel power and a constant low-power compositor pass. The lock screen still works normally.",
            Cat.SAMSUNG, 2, 1, "system", "aod_mode", "0", brands = SAM
        ),
        toggle(
            "samsung_battpct", "Battery percentage in bar", "Show the exact charge level",
            "Shows the numeric battery percentage next to the status-bar icon. Purely informational; no background work.",
            Cat.SAMSUNG, 1, 1, "system", "status_bar_show_battery_percent", "1", brands = SAM
        ),
        toggle(
            "samsung_autobright", "Disable Samsung auto brightness", "Lock the brightness you choose",
            "Disables Samsung's adaptive brightness curve. The panel stays at the level you set instead of ramping with the light sensor. Saves sensor wakeups but can wash out outdoors.",
            Cat.SAMSUNG, 1, 1, "system", "screen_brightness_mode", "0", brands = SAM
        ),
        toggle(
            "samsung_motion", "Disable Samsung motion gestures", "Stop palm and tilt gesture sensing",
            "Turns off Samsung's motion and gesture engine. Saves sensor wakeups used by palm swipe, smart alert and tilt features.",
            Cat.SAMSUNG, 1, 1, "system", "master_motion", "0", brands = SAM
        ),
        // ---------- core additions ----------
        toggle(
            "fancyime", "Disable IME animations", "Remove keyboard open/close animation",
            "Turns off the fancy input-method animation. The keyboard appears instantly instead of sliding and fading, which also removes a small GPU pass on every text field focus.",
            Cat.PERFORMANCE, 2, 1, "global", "fancy_ime_animations", "0"
        ),
        toggle(
            "cachedfreezer", "Cached app freezer", "Freeze cached processes instead of killing",
            "Enables Android's cached-app freezer. Cached processes are frozen rather than repeatedly killed and restarted, which reduces CPU wakeups and background drain. Apps resume from the same state.",
            Cat.BATTERY, 2, 1, "global", "cached_apps_freezer", "enabled"
        ),
        toggle(
            "appstandby", "Disable app standby", "Keep background apps responsive",
            "Disables App Standby buckets. Apps are less aggressively restricted, so notifications and sync stay prompt, at a measurable battery cost. The opposite of the battery profile.",
            Cat.BATTERY, 2, 2, "global", "app_standby_enabled", "0",
            warn = "Expect higher standby drain. Use only when background reliability matters more than endurance."
        ),
        toggle(
            "phantom", "Keep phantom processes", "Stop the phantom-process killer",
            "Disables the phantom-process monitor that kills child processes when too many run. Keeps shells, terminal sessions and background helpers alive. Can increase memory pressure.",
            Cat.PERFORMANCE, 2, 2, "global", "settings_enable_monitor_phantom_procs", "false",
            warn = "Memory pressure can rise. Revert if the device starts killing foreground apps."
        ),
        toggle(
            "dynpower", "Disable dynamic power saving", "Stop runtime power-state switching",
            "Disables the platform's dynamic power-saving state machine. Reduces frequency of policy transitions during sustained loads, at a small battery cost.",
            Cat.PERFORMANCE, 1, 1, "global", "dynamic_power_savings_enabled", "0"
        ),
        toggle(
            "autobright", "Disable auto brightness", "Lock the brightness level",
            "Turns off the adaptive brightness loop. The panel stays where you set it, avoiding slow ramps and sensor polling. Revert restores the original mode.",
            Cat.DISPLAY, 1, 1, "system", "screen_brightness_mode", "0"
        ),
        toggle(
            "aod", "Disable always-on display", "Turn off the doze panel clock",
            "Turns off the always-on display where the ROM exposes it as a setting. Saves panel and compositor power overnight. The lock screen still wakes on raise or tap.",
            Cat.BATTERY, 2, 1, "system", "doze_always_on", "0"
        ),
        Tweak(
            id = "captive", title = "Disable captive portal checks", blurb = "Stop repeated connectivity probes",
            detail = "Disables captive-portal detection and its periodic HTTP probe. Saves a little radio and CPU time on every network change. The trade-off: a hotel or airport login page will not open automatically.",
            cat = Cat.NETWORK, impact = 1, risk = 1,
            settings = listOf(key("global", "captive_portal_mode"), key("global", "captive_portal_detection_enabled")),
            onValues = listOf("0", "0"),
            warn = "Public Wi-Fi login pages must be opened manually."
        ),
        toggle(
            "wifiwake", "Disable Wi-Fi wakeup", "Stop Wi-Fi from waking the device",
            "Prevents the Wi-Fi stack from waking the application processor for background traffic. Reduces idle drain; push delivery may be slightly delayed on some networks.",
            Cat.BATTERY, 1, 1, "global", "wifi_wakeup_enabled", "0"
        ),
        toggle(
            "wifiaggr", "Aggressive Wi-Fi handover", "Switch access points sooner",
            "Lets the Wi-Fi stack roam to a better access point more aggressively. Helps mesh and multi-AP homes; may cause a brief reconnect on the edge of coverage.",
            Cat.NETWORK, 1, 1, "global", "wifi_aggressive_handover", "1"
        ),
        toggle(
            "wifitrans", "Wi-Fi to cellular handover", "Keep the session alive when Wi-Fi drops",
            "Enables the platform's Wi-Fi to cellular transition path. Calls and downloads recover faster when you walk out of range. Uses a little cellular data during the handoff.",
            Cat.NETWORK, 1, 1, "global", "wifi_mobile_data_transition", "1"
        ),
        toggle(
            "wifiopen", "Hide open-network prompts", "Stop 'available networks' alerts",
            "Disables the notification that appears when an open Wi-Fi network is nearby. Less scanning-related UI and fewer interruptions.",
            Cat.NETWORK, 1, 1, "global", "wifi_networks_available_notification_on", "0"
        ),
        toggle(
            "wifidisplay", "Disable Wi-Fi Display", "Turn off Miracast discovery",
            "Disables Wi-Fi Display (Miracast) discovery and its background service. Screen casting to a TV over Miracast stops working; Chromecast is unaffected.",
            Cat.NETWORK, 1, 1, "global", "wifi_display_on", "0"
        ),
        toggle(
            "datasaver", "Enable Data Saver", "Restrict background cellular data",
            "Turns on the platform Data Saver. Background apps are held back from cellular data unless allowlisted, which saves metered data and some battery. Foreground apps are unaffected.",
            Cat.NETWORK, 1, 1, "global", "data_saver_mode", "enabled"
        ),
        toggle(
            "avrcp", "Bluetooth AVRCP 1.6", "Newer media metadata and controls",
            "Raises the Bluetooth AVRCP profile version to 1.6. Improves track metadata, browsing and absolute volume on modern headphones and car kits. Older receivers may fall back automatically.",
            Cat.NETWORK, 2, 1, "global", "bluetooth_avrcp_version", "1.6"
        ),
        toggle(
            "adaptnotif", "Disable adaptive notifications", "Stop notification ranking work",
            "Turns off adaptive notification ranking. Reduces background model updates and keeps the notification order stable. You lose automatic priority sorting.",
            Cat.BATTERY, 1, 1, "global", "adaptive_notifications_enabled", "0"
        ),
        toggle(
            "nothistory", "Disable notification history", "Stop storing past notifications",
            "Turns off the notification history database. Less local storage and fewer writes. You can no longer review dismissed notifications in Settings.",
            Cat.PRIVACY, 1, 1, "secure", "notification_history_enabled", "0"
        ),
        toggle(
            "smartreply", "Disable smart replies", "Stop on-device reply suggestions",
            "Disables smart reply suggestions in notifications. Removes a small on-device inference pass and keeps message content out of the suggestion pipeline.",
            Cat.PRIVACY, 1, 1, "global", "smart_replies_enabled", "0"
        ),
        toggle(
            "notifbadge", "Disable notification badges", "Remove numeric and dot badges",
            "Turns off launcher notification badges. Less per-notification launcher work and a quieter home screen. Notifications still arrive normally.",
            Cat.PRIVACY, 1, 1, "secure", "notification_badging", "0"
        ),
        toggle(
            "lockprivate", "Hide sensitive lock content", "Redact notification bodies on the lock screen",
            "Hides notification content on the lock screen while still showing that something arrived. Useful on shared desks and in public.",
            Cat.PRIVACY, 1, 1, "secure", "lock_screen_allow_private_notifications", "0"
        ),
        toggle(
            "locknotif", "Hide all lock notifications", "No notification content before unlock",
            "Stops notifications from appearing on the lock screen at all. Maximum shoulder-surfing protection, at the cost of glanceable alerts.",
            Cat.PRIVACY, 1, 2, "secure", "lock_screen_show_notifications", "0",
            warn = "You will not see any notification content until the device is unlocked."
        ),
        toggle(
            "mockloc", "Disable mock locations", "Block fake location providers",
            "Disables mock location apps. Anti-cheat and banking apps sometimes check this flag; disabling it also prevents a mock provider from silently replacing your position.",
            Cat.PRIVACY, 1, 1, "secure", "mock_location", "0"
        ),
        toggle(
            "camgesture", "Disable camera gesture", "Stop double-press power to open camera",
            "Disables the double-press-power camera shortcut. Prevents accidental camera launches in a pocket and removes the associated gesture listener.",
            Cat.SYSTEM, 1, 1, "secure", "camera_double_tap_power_gesture_disabled", "1"
        ),
        toggle(
            "skiphints", "Skip first-use hints", "Suppress onboarding tooltips",
            "Marks first-use hints as already seen. Fewer overlay windows and less setup noise after a reset or a new profile.",
            Cat.SYSTEM, 1, 1, "secure", "skip_first_use_hints", "1"
        ),
        toggle(
            "immersive", "Hide immersive warnings", "Skip the full-screen gesture prompt",
            "Confirms the immersive-mode disclosure so the system stops showing the 'swipe to exit' prompt. Saves a tap when entering full-screen apps.",
            Cat.SYSTEM, 1, 1, "secure", "immersive_mode_confirmations", "confirmed"
        ),
        toggle(
            "screensaver", "Disable screensaver", "No daydream while docked or idle",
            "Turns off the system screensaver. Prevents a docked or idle device from running a full-screen animation and keeps the panel off.",
            Cat.BATTERY, 1, 1, "secure", "screensaver_enabled", "0"
        ),
        toggle(
            "dreamdock", "No dock screensaver", "Stop screensaver on dock",
            "Prevents the screensaver from starting when the device is docked. The display simply turns off instead.",
            Cat.BATTERY, 1, 1, "secure", "screensaver_activate_on_dock", "0"
        ),
        toggle(
            "dreamsleep", "No sleep screensaver", "Stop screensaver on idle",
            "Prevents the screensaver from starting after the idle timeout. Saves panel power and avoids an extra wake lock.",
            Cat.BATTERY, 1, 1, "secure", "screensaver_activate_on_sleep", "0"
        ),
        toggle(
            "chargesound", "Mute charging sounds", "Silence plug and unplug tones",
            "Turns off the charging connection sound. Minor, but useful for bedside charging and quiet rooms.",
            Cat.SYSTEM, 1, 1, "system", "charging_sounds_enabled", "0"
        ),
        toggle(
            "locksound", "Mute lock sounds", "Silence screen lock and unlock clicks",
            "Turns off lock-screen sound effects. No functional change.",
            Cat.SYSTEM, 1, 1, "system", "lockscreen_sounds_enabled", "0"
        ),
        toggle(
            "haptics", "Disable haptic feedback", "Stop vibration on taps and keys",
            "Turns off system haptic feedback. Saves a small amount of vibration-motor power and removes constant micro-buzzes during typing and navigation.",
            Cat.BATTERY, 1, 1, "system", "haptic_feedback_enabled", "0"
        ),
        toggle(
            "soundfx", "Disable sound effects", "Turn off UI click and touch tones",
            "Disables system sound effects such as touch tones and key clicks. Quieter and marginally less audio-pipeline work.",
            Cat.SYSTEM, 1, 1, "system", "sound_effects_enabled", "0"
        ),
        toggle(
            "dtmf", "Disable DTMF tones", "Silence dial-pad tones",
            "Turns off DTMF tones from the dialer. Useful when navigating automated phone menus is not needed.",
            Cat.SYSTEM, 1, 1, "system", "dtmf_tone", "0"
        ),
        toggle(
            "notiflight", "Disable notification LED", "Stop the LED blink service",
            "Turns off the notification LED pulse where the hardware still has one. Saves a tiny amount of power and removes a background LED service.",
            Cat.BATTERY, 1, 1, "system", "notification_light_pulse", "0"
        ),
        toggle(
            "timeout", "Shorter screen timeout", "Turn the panel off after 60 seconds",
            "Sets the screen-off timeout to one minute. One of the simplest battery wins on a device that is often put down unlocked.",
            Cat.BATTERY, 1, 1, "system", "screen_off_timeout", "60000"
        ),
        toggle(
            "lowpowersticky", "Keep battery saver on", "Stay in saver mode while charging state changes",
            "Keeps the platform battery saver sticky instead of letting the system drop out of it. Sustained background restrictions and reduced animation, at the cost of performance.",
            Cat.BATTERY, 2, 2, "global", "low_power_sticky", "1",
            warn = "Performance and background sync will be reduced until you revert."
        ),
        toggle(
            "lowpowertrigger", "Battery saver at 25%", "Start saver earlier",
            "Raises the automatic battery-saver trigger from the ROM default to 25%. More endurance in the last quarter of the charge.",
            Cat.BATTERY, 1, 1, "global", "low_power_trigger_level", "25"
        ),
        toggle(
            "avoidbadwifi", "Disable bad-Wi-Fi avoidance", "Stay on a weak network if you choose",
            "Turns off the platform's automatic avoidance of bad Wi-Fi. The device will not silently switch to cellular when Wi-Fi quality drops. Can save carrier data, can also keep you on a poor link.",
            Cat.NETWORK, 1, 2, "global", "network_avoid_bad_wifi", "0",
            warn = "You may stay on a slow or unstable Wi-Fi network instead of falling back to cellular."
        ),
        toggle(
            "bluetoothboot", "Bluetooth off at boot", "Start with the radio disabled",
            "Sets the saved Bluetooth state to off at boot. Saves radio power until you enable it manually. Wearables and car kits will not reconnect automatically.",
            Cat.BATTERY, 1, 2, "global", "bluetooth_on", "0",
            warn = "Wearables, car kits and Bluetooth audio will not reconnect until you turn Bluetooth on."
        ),
        toggle(
            "ownerinfo", "Hide lock-screen owner info", "Remove the owner text from the lock screen",
            "Hides the owner-info line on the lock screen. Small privacy win if you previously added a name or contact detail.",
            Cat.PRIVACY, 1, 1, "secure", "lock_screen_owner_info_enabled", "0"
        ),
        toggle(
            "touchsounds", "Disable touch sounds", "Silence tap and key clicks",
            "Turns off touch sound effects across the system. Quieter UI and slightly less audio work on every tap.",
            Cat.SYSTEM, 1, 1, "system", "sound_effects_enabled", "0"
        ),
        toggle(
            "wifi_boot", "Wi-Fi off at boot", "Start with Wi-Fi disabled",
            "Sets the saved Wi-Fi state to off at boot. Saves radio power until you connect manually. Not recommended if you rely on Wi-Fi calling.",
            Cat.BATTERY, 1, 2, "global", "wifi_on", "0",
            warn = "Wi-Fi stays off after a reboot until you enable it in Quick Settings."
        ),
        toggle(
            "ambient", "Disable ambient display", "Stop the low-power doze panel",
            "Turns off the ambient/doze display where the ROM exposes it as a secure setting. Saves panel and sensor wakeups while the phone is idle. Raise-to-wake still works if enabled.",
            Cat.BATTERY, 2, 1, "secure", "doze_enabled", "0"
        ),
        toggle(
            "doubletapwake", "Disable double-tap wake", "Stop tap-to-wake screen activation",
            "Disables double-tap-to-wake so accidental taps in a pocket do not light the panel. The power button still wakes the device.",
            Cat.BATTERY, 1, 1, "secure", "double_tap_to_wake", "0"
        ),
        toggle(
            "lifttowake", "Disable lift-to-wake", "Stop raising the phone lighting the screen",
            "Disables lift-to-wake. Saves the accelerometer wake path and stops the screen lighting every time you pick the phone up.",
            Cat.BATTERY, 1, 1, "secure", "lift_to_wake", "0"
        ),
        toggle(
            "clockseconds", "Seconds in status clock", "Show seconds in the status-bar clock",
            "Adds seconds to the status-bar clock. Purely informational; the clock redraws once per second, which is negligible.",
            Cat.SYSTEM, 1, 1, "secure", "clock_seconds", "1"
        ),
        toggle(
            "timeformat", "24-hour clock", "Use 24-hour time system-wide",
            "Sets the system time format to 24-hour. Affects the status bar, lock screen and apps that follow the system preference.",
            Cat.SYSTEM, 1, 1, "system", "time_12_24", "24"
        ),
        toggle(
            "battpct", "Battery percentage", "Show the numeric charge level",
            "Shows the battery percentage in the status bar on ROMs that expose the generic key. No background work.",
            Cat.SYSTEM, 1, 1, "system", "status_bar_show_battery_percent", "1"
        ),
        toggle(
            "rotationsuggest", "Disable rotation suggestions", "Stop the rotate button prompt",
            "Turns off the navigation-bar rotate suggestion. The screen still rotates when auto-rotate is enabled; the prompt simply stops appearing.",
            Cat.SYSTEM, 1, 1, "secure", "show_rotation_suggestions", "0"
        ),
        toggle(
            "limitads", "Limit ad tracking", "Reset the advertising ID and opt out",
            "Enables the platform limit-ad-tracking flag. Apps that respect it stop using the advertising ID for personalisation. Apps that ignore it are unaffected.",
            Cat.PRIVACY, 1, 1, "secure", "limit_ad_tracking", "1"
        ),
        toggle(
            "adaptiveconn", "Disable adaptive connectivity", "Stop predictive network switching",
            "Turns off adaptive connectivity, which pre-switches between Wi-Fi and cellular based on predicted quality. Keeps the active link stable and reduces background radio churn.",
            Cat.NETWORK, 1, 1, "global", "adaptive_connectivity_enabled", "0"
        ),
        toggle(
            "wifiverbose", "Disable Wi-Fi verbose logs", "Stop detailed Wi-Fi logging",
            "Disables verbose Wi-Fi logging. Less background I/O and a smaller log buffer footprint. Diagnostics still work at the normal level.",
            Cat.PRIVACY, 1, 1, "global", "wifi_verbose_logging_enabled", "0"
        ),
        toggle(
            "vibratecharge", "Disable charging vibration", "Silence the plug-in buzz",
            "Turns off the short vibration when a charger is connected. Useful for bedside and desk charging.",
            Cat.SYSTEM, 1, 1, "global", "charging_vibration_enabled", "0"
        )
    )

    private val oem: List<Tweak> = listOf(
        // ---------- SAMSUNG / ONE UI ----------
        pkgTweak("sam_bixby_agent", "Bixby Voice", "Stop the Bixby voice assistant", Cat.SAMSUNG, 2, 1, "com.samsung.android.bixby.agent", SAM),
        pkgTweak("sam_bixby_wakeup", "Bixby wake-up", "Stop always-listening Bixby activation", Cat.SAMSUNG, 2, 1, "com.samsung.android.bixby.wakeup", SAM),
        pkgTweak("sam_bixby_home", "Bixby Home / Samsung Free", "Remove the Bixby content surface", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.spage", SAM),
        pkgTweak("sam_game_home", "Game Launcher", "Remove the game home layer", Cat.SAMSUNG, 1, 1, "com.samsung.android.game.gamehome", SAM),
        pkgTweak("sam_game_tools", "Game Tools", "Remove the in-game overlay", Cat.SAMSUNG, 1, 1, "com.samsung.android.game.gametools", SAM),
        pkgTweak("sam_gos", "Game Optimizing Service", "Stop Samsung's game throttling service", Cat.SAMSUNG, 3, 2, "com.samsung.android.game.gos", SAM,
            warn = "Samsung uses GOS to cap game performance and heat. Disabling it can raise frame rate and surface temperature. Revert if the device overheats."),
        pkgTweak("sam_members", "Samsung Members", "Remove the support and diagnostics app", Cat.SAMSUNG, 1, 1, "com.samsung.android.voc", SAM),
        pkgTweak("sam_tips", "Samsung Tips", "Remove the tips and promotions app", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.tips", SAM),
        pkgTweak("sam_themes", "Galaxy Themes", "Remove the theme store", Cat.SAMSUNG, 1, 1, "com.samsung.android.themestore", SAM),
        pkgTweak("sam_wearable", "Galaxy Wearable", "Remove the watch and buds manager", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.watchmanager", SAM),
        pkgTweak("sam_smartthings", "SmartThings", "Remove the smart-home hub", Cat.SAMSUNG, 1, 1, "com.samsung.android.oneconnect", SAM),
        pkgTweak("sam_cloud", "Samsung Cloud", "Stop Samsung cloud sync", Cat.SAMSUNG, 1, 1, "com.samsung.android.scloud", SAM),
        pkgTweak("sam_pass", "Samsung Pass", "Remove the biometric password vault", Cat.SAMSUNG, 1, 1, "com.samsung.android.samsungpass", SAM),
        pkgTweak("sam_wallet", "Samsung Wallet", "Remove the wallet and payment app", Cat.SAMSUNG, 1, 1, "com.samsung.android.spay", SAM),
        pkgTweak("sam_aremoji", "AR Emoji", "Remove the avatar engine", Cat.SAMSUNG, 1, 1, "com.samsung.android.aremoji", SAM),
        pkgTweak("sam_kids", "Samsung Kids", "Remove the child-mode launcher", Cat.SAMSUNG, 1, 1, "com.samsung.android.kidsinstaller", SAM),
        pkgTweak("sam_reminder", "Samsung Reminder", "Remove the reminder app", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.reminder", SAM),
        pkgTweak("sam_notes", "Samsung Notes", "Remove the notes app", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.notes", SAM),
        pkgTweak("sam_internet", "Samsung Internet", "Remove the bundled browser", Cat.SAMSUNG, 1, 1, "com.sec.android.app.sbrowser", SAM),
        pkgTweak("sam_video", "Samsung Video", "Remove the video player", Cat.SAMSUNG, 1, 1, "com.samsung.android.video", SAM),
        pkgTweak("sam_quickshare", "Quick Share", "Remove the local share service", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.sharelive", SAM),
        pkgTweak("sam_linkwindows", "Link to Windows", "Stop the Microsoft phone-link service", Cat.SAMSUNG, 1, 1, "com.samsung.android.mdx", SAM),
        pkgTweak("sam_smartswitch", "Smart Switch", "Remove the migration tool", Cat.SAMSUNG, 1, 1, "com.samsung.android.smartswitchassistant", SAM),
        pkgTweak("sam_voicerec", "Samsung Voice Recorder", "Remove the recorder app", Cat.SAMSUNG, 1, 1, "com.sec.android.app.voicenote", SAM),

        // ---------- XIAOMI / HYPEROS ----------
        pkgTweak("mi_analytics", "MIUI Analytics", "Stop Xiaomi telemetry collection", Cat.XIAOMI, 2, 1, "com.miui.analytics", MI),
        pkgTweak("mi_msa", "MSA ad service", "Stop the system ad SDK", Cat.XIAOMI, 2, 1, "com.miui.msa.global", MI),
        pkgTweak("mi_getapps", "GetApps", "Remove the Xiaomi app store", Cat.XIAOMI, 1, 1, "com.xiaomi.mipicks", MI),
        pkgTweak("mi_feedback", "MIUI Feedback", "Remove the feedback and log uploader", Cat.XIAOMI, 1, 1, "com.miui.bugreport", MI),
        pkgTweak("mi_video", "MIUI Video", "Remove the bundled video player", Cat.XIAOMI, 1, 1, "com.miui.videoplayer", MI),
        pkgTweak("mi_browser", "Mi Browser", "Remove the bundled browser", Cat.XIAOMI, 1, 1, "com.mi.globalbrowser", MI),
        pkgTweak("mi_music", "Mi Music", "Remove the bundled music app", Cat.XIAOMI, 1, 1, "com.miui.player", MI),
        pkgTweak("mi_games", "Xiaomi Games", "Remove the game center", Cat.XIAOMI, 1, 1, "com.xiaomi.glgm", MI),
        pkgTweak("mi_joyose", "Joyose", "Stop the performance and telemetry daemon", Cat.XIAOMI, 3, 2, "com.xiaomi.joyose", MI,
            warn = "Joyose applies Xiaomi's game tuning and collects performance data. Disabling it can improve sustained frame rate, but thermal behaviour may change."),
        pkgTweak("mi_cleaner", "Mi Cleaner", "Remove the storage cleaner", Cat.XIAOMI, 1, 1, "com.miui.cleanmaster", MI),
        pkgTweak("mi_cloud", "Mi Cloud", "Stop Xiaomi cloud sync", Cat.XIAOMI, 1, 1, "com.miui.cloudservice", MI),
        pkgTweak("mi_cloudbackup", "Mi Cloud Backup", "Stop cloud backup jobs", Cat.XIAOMI, 1, 1, "com.miui.cloudbackup", MI),
        pkgTweak("mi_service", "Services & Feedback", "Remove the support app", Cat.XIAOMI, 1, 1, "com.miui.miservice", MI),
        pkgTweak("mi_quickapps", "Quick Apps", "Remove the hybrid mini-app engine", Cat.XIAOMI, 2, 1, "com.miui.hybrid", MI),
        pkgTweak("mi_quickapps_acc", "Quick Apps accessory", "Remove the mini-app accessory layer", Cat.XIAOMI, 1, 1, "com.miui.hybrid.accessory", MI),
        pkgTweak("mi_yellowpage", "Yellow Pages", "Remove the caller ID database app", Cat.XIAOMI, 1, 1, "com.miui.yellowpage", MI),
        pkgTweak("mi_notes", "Mi Notes", "Remove the notes app", Cat.XIAOMI, 1, 1, "com.miui.notes", MI),
        pkgTweak("mi_weather", "Mi Weather", "Remove the weather app", Cat.XIAOMI, 1, 1, "com.miui.weather2", MI),
        pkgTweak("mi_virtualsim", "Virtual SIM", "Remove the virtual SIM service", Cat.XIAOMI, 1, 1, "com.miui.virtualsim", MI),
        pkgTweak("mi_quickball", "Quick Ball", "Remove the floating quick-ball overlay", Cat.XIAOMI, 1, 1, "com.miui.touchassistant", MI),
        pkgTweak("mi_aod", "Mi Always On Display", "Remove the AOD service", Cat.XIAOMI, 1, 1, "com.miui.aod", MI),
        pkgTweak("mi_contentext", "Content Extension", "Remove the content recommendation service", Cat.XIAOMI, 1, 1, "com.miui.contentextension", MI),
        pkgTweak("mi_carousel", "Wallpaper Carousel", "Stop lock-screen wallpaper downloads", Cat.XIAOMI, 1, 1, "com.miui.android.fashiongallery", MI),
        pkgTweak("mi_appvault", "App Vault", "Remove the minus-one screen", Cat.XIAOMI, 1, 1, "com.miui.personalassistant", MI),
        pkgTweak("mi_push", "Xiaomi Push Service", "Stop the Xiaomi push channel", Cat.XIAOMI, 2, 2, "com.xiaomi.xmsf", MI,
            warn = "Some third-party apps rely on Xiaomi Push for notifications. Test messaging apps before keeping this disabled."),

        // ---------- OPPO / COLOROS / REALME ----------
        pkgTweak("op_stats", "OPlus Statistics", "Stop OPPO telemetry", Cat.OPLUS, 2, 1, "com.oplus.statistics", OPLUS),
        pkgTweak("op_logkit", "OPlus LogKit", "Stop the OEM log collector", Cat.OPLUS, 2, 1, "com.oplus.logkit", OPLUS),
        pkgTweak("op_assistant", "Smart Assistant", "Remove the minus-one screen", Cat.OPLUS, 1, 1, "com.coloros.assistantscreen", OPLUS),
        pkgTweak("op_weather", "ColorOS Weather", "Remove the weather app", Cat.OPLUS, 1, 1, "com.coloros.weather2", OPLUS),
        pkgTweak("op_video", "ColorOS Video", "Remove the bundled video player", Cat.OPLUS, 1, 1, "com.coloros.video", OPLUS),
        pkgTweak("op_compass", "ColorOS Compass", "Remove the compass app", Cat.OPLUS, 1, 1, "com.coloros.compass2", OPLUS),
        pkgTweak("op_recorder", "ColorOS Recorder", "Remove the sound recorder", Cat.OPLUS, 1, 1, "com.coloros.soundrecorder", OPLUS),
        pkgTweak("op_oshare", "OPPO Share", "Remove the local share service", Cat.OPLUS, 1, 1, "com.coloros.oshare", OPLUS),
        pkgTweak("op_browser", "HeyTap Browser", "Remove the bundled browser", Cat.OPLUS, 1, 1, "com.heytap.browser", OPLUS),
        pkgTweak("op_themes", "HeyTap Themes", "Remove the theme store", Cat.OPLUS, 1, 1, "com.heytap.themestore", OPLUS),
        pkgTweak("op_music", "HeyTap Music", "Remove the bundled music app", Cat.OPLUS, 1, 1, "com.heytap.music", OPLUS),
        pkgTweak("op_market", "App Market", "Remove the HeyTap app store", Cat.OPLUS, 1, 1, "com.heytap.market", OPLUS),
        pkgTweak("op_msp", "Mobile Services", "Remove the HeyTap service framework", Cat.OPLUS, 2, 1, "com.heytap.msp", OPLUS),
        pkgTweak("op_accessory", "HeyTap Accessory", "Remove the accessory manager", Cat.OPLUS, 1, 1, "com.heytap.accessory", OPLUS),
        pkgTweak("op_cloud", "HeyTap Cloud", "Stop OPPO cloud sync", Cat.OPLUS, 1, 1, "com.heytap.cloud", OPLUS),
        pkgTweak("op_magazine", "Lock Screen Magazine", "Stop lock-screen content downloads", Cat.OPLUS, 1, 1, "com.heytap.pictorial", OPLUS),
        pkgTweak("op_usercenter", "HeyTap User Center", "Remove the account center", Cat.OPLUS, 1, 1, "com.heytap.usercenter", OPLUS),
        pkgTweak("op_search", "Quick Search Box", "Remove the global search surface", Cat.OPLUS, 1, 1, "com.oppo.quicksearchbox", OPLUS),
        pkgTweak("op_omoji", "OPlus Omoji", "Remove the avatar engine", Cat.OPLUS, 1, 1, "com.oplus.omoji", OPLUS),
        pkgTweak("op_synergy", "Multi-Screen Connect", "Remove the PC synergy service", Cat.OPLUS, 1, 1, "com.oplus.synergy", OPLUS),
        pkgTweak("op_screenrec", "Screen Recorder", "Remove the OEM recorder", Cat.OPLUS, 1, 1, "com.oplus.screenrecorder", OPLUS),
        pkgTweak("op_games", "OPlus Games", "Remove the game center", Cat.OPLUS, 1, 1, "com.oplus.games", OPLUS),

        // ---------- ONEPLUS / OXYGENOS ----------
        pkgTweak("one_bugreport", "OnePlus Bug Report", "Remove the log uploader", Cat.ONEPLUS, 1, 1, "com.oneplus.opbugreport", ONEPLUS),
        pkgTweak("one_zenmode", "Zen Mode", "Remove the focus-mode app", Cat.ONEPLUS, 1, 1, "com.oneplus.brickmode", ONEPLUS),
        pkgTweak("one_notes", "OnePlus Notes", "Remove the notes app", Cat.ONEPLUS, 1, 1, "com.oneplus.note", ONEPLUS),
        pkgTweak("one_gamespace", "Game Space", "Remove the game overlay", Cat.ONEPLUS, 1, 1, "com.oneplus.gamespace", ONEPLUS),
        pkgTweak("one_screenrec", "OnePlus Screen Recorder", "Remove the recorder", Cat.ONEPLUS, 1, 1, "com.oneplus.screenrecord", ONEPLUS),
        pkgTweak("one_weather", "OnePlus Weather", "Remove the weather app", Cat.ONEPLUS, 1, 1, "com.oneplus.weather", ONEPLUS),
        pkgTweak("one_account", "OnePlus Account", "Remove the account service", Cat.ONEPLUS, 1, 1, "com.oneplus.account", ONEPLUS),
        pkgTweak("one_store", "OnePlus Store", "Remove the store app", Cat.ONEPLUS, 1, 1, "com.oneplus.store", ONEPLUS),
        pkgTweak("one_community", "OnePlus Community", "Remove the community app", Cat.ONEPLUS, 1, 1, "com.oneplus.community", ONEPLUS),
        pkgTweak("one_recorder", "OnePlus Recorder", "Remove the sound recorder", Cat.ONEPLUS, 1, 1, "com.oneplus.soundrecorder", ONEPLUS),
        pkgTweak("one_membership", "Red Cable Club", "Remove the membership app", Cat.ONEPLUS, 1, 1, "com.oneplus.membership", ONEPLUS),
        pkgTweak("one_slog", "OnePlus SLog", "Stop the OEM log service", Cat.ONEPLUS, 2, 1, "com.oneplus.slog", ONEPLUS),
        pkgTweak("one_traceur", "OnePlus Traceur", "Stop the tracing service", Cat.ONEPLUS, 2, 1, "com.oneplus.traceur", ONEPLUS),

        // ---------- HONOR / MAGICOS ----------
        pkgTweak("hon_support", "Honor Support", "Remove the support app", Cat.HONOR, 1, 1, "com.hihonor.phoneservice", HONOR),
        pkgTweak("hon_mall", "Honor Mall", "Remove the store app", Cat.HONOR, 1, 1, "com.hihonor.vmall", HONOR),
        pkgTweak("hon_market", "Honor App Market", "Remove the Honor app store", Cat.HONOR, 1, 1, "com.hihonor.appmarket", HONOR),
        pkgTweak("hon_cloud", "Honor Cloud", "Stop Honor cloud sync", Cat.HONOR, 1, 1, "com.hihonor.cloudservice", HONOR),
        pkgTweak("hon_id", "Honor ID", "Remove the account service", Cat.HONOR, 1, 1, "com.hihonor.id", HONOR),
        pkgTweak("hon_magazine", "Lock Screen Magazine", "Stop lock-screen content downloads", Cat.HONOR, 1, 1, "com.hihonor.magazine", HONOR),
        pkgTweak("hon_weather", "Honor Weather", "Remove the weather app", Cat.HONOR, 1, 1, "com.hihonor.weather", HONOR),
        pkgTweak("hon_music", "Honor Music", "Remove the bundled music app", Cat.HONOR, 1, 1, "com.hihonor.music", HONOR),
        pkgTweak("hon_video", "Honor Video", "Remove the bundled video app", Cat.HONOR, 1, 1, "com.hihonor.video", HONOR),
        pkgTweak("hon_browser", "Honor Browser", "Remove the bundled browser", Cat.HONOR, 1, 1, "com.hihonor.browser", HONOR),
        pkgTweak("hon_themes", "Honor Themes", "Remove the theme store", Cat.HONOR, 1, 1, "com.hihonor.themestore", HONOR),
        pkgTweak("hon_games", "Honor Game Center", "Remove the game center", Cat.HONOR, 1, 1, "com.hihonor.gamecenter", HONOR),
        pkgTweak("hon_assistant", "Honor Assistant", "Remove the smart assistant", Cat.HONOR, 1, 1, "com.hihonor.assistant", HONOR),
        pkgTweak("hon_health", "Honor Health", "Remove the health app", Cat.HONOR, 1, 1, "com.hihonor.health", HONOR),
        pkgTweak("hon_wallet", "Honor Wallet", "Remove the wallet app", Cat.HONOR, 1, 1, "com.hihonor.wallet", HONOR),
        pkgTweak("hon_find", "Find My Device", "Remove the Honor device finder", Cat.HONOR, 1, 1, "com.hihonor.findmydevice", HONOR),
        pkgTweak("hon_notes", "Honor Notes", "Remove the notes app", Cat.HONOR, 1, 1, "com.hihonor.notepad", HONOR),
        pkgTweak("hon_reminder", "Honor Reminder", "Remove the reminder app", Cat.HONOR, 1, 1, "com.hihonor.reminder", HONOR),
        pkgTweak("hon_recorder", "Honor Recorder", "Remove the sound recorder", Cat.HONOR, 1, 1, "com.hihonor.soundrecorder", HONOR),
        pkgTweak("hon_tips", "Honor Tips", "Remove the tips app", Cat.HONOR, 1, 1, "com.hihonor.tips", HONOR),
        pkgTweak("hon_hiboard", "HiBoard", "Remove the minus-one screen", Cat.HONOR, 1, 1, "com.hihonor.hiboard", HONOR),
        pkgTweak("hon_clone", "Phone Clone", "Remove the migration tool", Cat.HONOR, 1, 1, "com.hihonor.phoneclone", HONOR),

        // ---------- INFINIX / TECNO / ITEL ----------
        pkgTweak("tr_phoenix", "Phoenix Browser", "Remove the Transsion browser", Cat.TRANSSION, 1, 1, "com.transsion.phoenix", TRANS),
        pkgTweak("tr_carlcare", "Carlcare", "Remove the after-sales support app", Cat.TRANSSION, 1, 1, "com.transsion.carlcare", TRANS),
        pkgTweak("tr_phonemaster", "Phone Master", "Remove the cleanup and booster app", Cat.TRANSSION, 2, 1, "com.transsion.phonemaster", TRANS),
        pkgTweak("tr_health", "Health Life", "Remove the health tracking app", Cat.TRANSSION, 1, 1, "com.transsion.healthlife", TRANS),
        pkgTweak("tr_music", "Transsion Music", "Remove the bundled music app", Cat.TRANSSION, 1, 1, "com.transsion.music", TRANS),
        pkgTweak("tr_palmstore", "Palm Store", "Remove the Transsion app store", Cat.TRANSSION, 1, 1, "com.transsion.palmstore", TRANS),
        pkgTweak("tr_xclub", "XClub", "Remove the Infinix community app", Cat.TRANSSION, 1, 1, "com.infinix.xclub", TRANS),
        pkgTweak("tr_xpark", "XPark", "Remove the Infinix game center", Cat.TRANSSION, 1, 1, "com.infinix.xpark", TRANS),
        pkgTweak("tr_boomplay", "Boomplay", "Remove the bundled music streaming app", Cat.TRANSSION, 1, 1, "com.boomplay", TRANS),
        pkgTweak("tr_video", "Video Mate", "Remove the bundled video player", Cat.TRANSSION, 1, 1, "com.transsion.videomate", TRANS),
        pkgTweak("tr_weather", "Transsion Weather", "Remove the weather app", Cat.TRANSSION, 1, 1, "com.transsion.weather", TRANS),
        pkgTweak("tr_theme", "Transsion Themes", "Remove the theme store", Cat.TRANSSION, 1, 1, "com.transsion.theme", TRANS),
        pkgTweak("tr_appstore", "Transsion App Store", "Remove the bundled app store", Cat.TRANSSION, 1, 1, "com.transsion.appstore", TRANS),
        pkgTweak("tr_notes", "Transsion Notes", "Remove the notes app", Cat.TRANSSION, 1, 1, "com.transsion.note", TRANS),
        pkgTweak("tr_tips", "Transsion Tips", "Remove the tips app", Cat.TRANSSION, 1, 1, "com.transsion.tips", TRANS),
        pkgTweak("tr_game", "Transsion Games", "Remove the game center", Cat.TRANSSION, 1, 1, "com.transsion.game", TRANS),

        // ---------- VIVO / ORIGINOS ----------
        pkgTweak("vivo_abe", "Vivo Analytics", "Stop Vivo telemetry collection", Cat.VIVO, 2, 1, "com.vivo.abe", VIVO),
        pkgTweak("vivo_browser", "Vivo Browser", "Remove the bundled browser", Cat.VIVO, 1, 1, "com.vivo.browser", VIVO),
        pkgTweak("vivo_store", "Vivo App Store", "Remove the Vivo app store", Cat.VIVO, 1, 1, "com.vivo.appstore", VIVO),
        pkgTweak("vivo_music", "Vivo Music", "Remove the bundled music app", Cat.VIVO, 1, 1, "com.vivo.music", VIVO),
        pkgTweak("vivo_video", "Vivo Video", "Remove the bundled video app", Cat.VIVO, 1, 1, "com.vivo.video", VIVO),
        pkgTweak("vivo_weather", "Vivo Weather", "Remove the weather app", Cat.VIVO, 1, 1, "com.vivo.weather", VIVO),
        pkgTweak("vivo_share", "Easy Share", "Remove the local share service", Cat.VIVO, 1, 1, "com.vivo.easyshare", VIVO),
        pkgTweak("vivo_gamebox", "Game Box", "Remove the game overlay", Cat.VIVO, 1, 1, "com.vivo.gamebox", VIVO),
        pkgTweak("vivo_wallet", "Vivo Wallet", "Remove the wallet app", Cat.VIVO, 1, 1, "com.vivo.wallet", VIVO),
        pkgTweak("vivo_theme", "iTheme", "Remove the theme store", Cat.VIVO, 1, 1, "com.bbk.theme", VIVO),
        pkgTweak("vivo_cloud", "Vivo Cloud", "Stop Vivo cloud sync", Cat.VIVO, 1, 1, "com.bbk.cloud", VIVO),
        pkgTweak("vivo_account", "Vivo Account", "Remove the account service", Cat.VIVO, 1, 1, "com.bbk.account", VIVO),
        pkgTweak("vivo_gamecenter", "iQOO Game Center", "Remove the game center", Cat.VIVO, 1, 1, "com.iqoo.gamecenter", VIVO),
        pkgTweak("vivo_tips", "Vivo Tips", "Remove the tips app", Cat.VIVO, 1, 1, "com.vivo.tips", VIVO),
        pkgTweak("vivo_recorder", "Vivo Recorder", "Remove the sound recorder", Cat.VIVO, 1, 1, "com.vivo.soundrecorder", VIVO),

        // ---------- GOOGLE ----------
        pkgTweak("g_meet", "Google Meet", "Remove the video-call app", Cat.OTHER, 1, 1, "com.google.android.apps.tachyon", GOOGLE),
        pkgTweak("g_tv", "Google TV", "Remove the video store", Cat.OTHER, 1, 1, "com.google.android.videos", GOOGLE),
        pkgTweak("g_news", "Google News", "Remove the news app", Cat.OTHER, 1, 1, "com.google.android.apps.magazines", GOOGLE),
        pkgTweak("g_one", "Google One", "Remove the subscription app", Cat.OTHER, 1, 1, "com.google.android.apps.subscriptions.red", GOOGLE),
        pkgTweak("g_wellbeing", "Digital Wellbeing", "Stop screen-time tracking", Cat.OTHER, 1, 1, "com.google.android.apps.wellbeing", GOOGLE,
            warn = "Screen-time reports and app timers stop working."),
        pkgTweak("g_drive", "Google Drive", "Remove the cloud storage app", Cat.OTHER, 1, 1, "com.google.android.apps.docs", GOOGLE),
        pkgTweak("g_assistant", "Google Assistant", "Remove the assistant app", Cat.OTHER, 2, 2, "com.google.android.apps.googleassistant", GOOGLE,
            warn = "Voice activation and the Assistant gesture stop working."),
        pkgTweak("g_home", "Google Home", "Remove the smart-home app", Cat.OTHER, 1, 1, "com.google.android.apps.chromecast.app", GOOGLE),
        pkgTweak("g_auto", "Android Auto", "Remove the car projection app", Cat.OTHER, 1, 1, "com.google.android.projection.gearhead", GOOGLE),
        pkgTweak("g_books", "Play Books", "Remove the books app", Cat.OTHER, 1, 1, "com.google.android.apps.books", GOOGLE),
        pkgTweak("g_podcasts", "Google Podcasts", "Remove the podcast app", Cat.OTHER, 1, 1, "com.google.android.apps.podcasts", GOOGLE),
        pkgTweak("g_fitness", "Fit", "Remove the fitness tracker", Cat.OTHER, 1, 1, "com.google.android.apps.fitness", GOOGLE),
        pkgTweak("g_safety", "Personal Safety", "Remove the safety app", Cat.OTHER, 1, 1, "com.google.android.apps.safetyhub", GOOGLE),

        // ---------- OTHER OEM ----------
        pkgTweak("oem_motocare", "Moto Care", "Remove the Motorola support app", Cat.OTHER, 1, 1, "com.motorola.motocare", MOTO),
        pkgTweak("oem_motohelp", "Moto Help", "Remove the help app", Cat.OTHER, 1, 1, "com.motorola.help", MOTO),
        pkgTweak("oem_motodemo", "Moto Demo", "Remove the retail demo mode", Cat.OTHER, 2, 1, "com.motorola.demo", MOTO),
        pkgTweak("oem_asuslog", "ASUS Log Uploader", "Stop ASUS log uploads", Cat.OTHER, 2, 1, "com.asus.loguploader", ASUS),
        pkgTweak("oem_asusfeedback", "ASUS Feedback", "Remove the feedback app", Cat.OTHER, 1, 1, "com.asus.userfeedback", ASUS),
        pkgTweak("oem_sonysupport", "Sony Support", "Remove the Sony support app", Cat.OTHER, 1, 1, "com.sonymobile.support", SONY),
        pkgTweak("oem_nokiasupport", "Nokia Support", "Remove the HMD support app", Cat.OTHER, 1, 1, "com.hmdglobal.support", NOKIA),

        // ---------- SAMSUNG / ONE UI · SECOND PASS ----------
        pkgTweak("sam_edge_panels", "Edge panels", "Remove the edge panel service", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.cocktailbarservice", SAM),
        pkgTweak("sam_edge_apps", "Apps edge", "Remove the apps edge panel", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.appsedge", SAM),
        pkgTweak("sam_edge_tasks", "Tasks edge", "Remove the tasks edge panel", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.taskedge", SAM),
        pkgTweak("sam_edge_people", "People edge", "Remove the people edge panel", Cat.SAMSUNG, 1, 1, "com.samsung.android.service.peoplestripe", SAM),
        pkgTweak("sam_edge_clip", "Clipboard edge", "Remove the clipboard edge panel", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.clipboardedge", SAM),
        pkgTweak("sam_smartview", "Smart View", "Remove screen mirroring and casting", Cat.SAMSUNG, 1, 1, "com.samsung.android.smartmirroring", SAM),
        pkgTweak("sam_fileshare", "File sharing service", "Stop the local file-share service", Cat.SAMSUNG, 1, 1, "com.samsung.android.allshare.service.fileshare", SAM),
        pkgTweak("sam_mediashare", "Media sharing service", "Stop the local media-share service", Cat.SAMSUNG, 1, 1, "com.samsung.android.allshare.service.mediashare", SAM),
        pkgTweak("sam_finder", "Finder search", "Remove the global Finder surface", Cat.SAMSUNG, 1, 1, "com.samsung.android.app.galaxyfinder", SAM),
        pkgTweak("sam_bixbyvision", "Bixby Vision", "Remove the camera vision service", Cat.SAMSUNG, 1, 1, "com.samsung.android.bixbyvision.framework", SAM),
        pkgTweak("sam_wellbeing", "Samsung Digital Wellbeing", "Stop Samsung screen-time tracking", Cat.SAMSUNG, 1, 1, "com.samsung.android.forest", SAM,
            warn = "Screen-time reports and app timers from Samsung stop working."),
        pkgTweak("sam_ar_editor", "AR Emoji editor", "Remove the AR Emoji editor", Cat.SAMSUNG, 1, 1, "com.samsung.android.aremojieditor", SAM),
        pkgTweak("sam_mobile_service", "Samsung Experience Service", "Remove the cross-app service layer", Cat.SAMSUNG, 1, 1, "com.samsung.android.mobileservice", SAM),
        pkgTweak("sam_galaxy_store", "Galaxy Store", "Remove the Samsung app store", Cat.SAMSUNG, 1, 1, "com.sec.android.app.samsungapps", SAM,
            warn = "App updates for Samsung apps stop until you re-enable the store."),
        pkgTweak("sam_update", "Software update", "Stop automatic Samsung update checks", Cat.SAMSUNG, 1, 2, "com.samsung.android.app.updatecenter", SAM,
            warn = "System and security updates will not be checked automatically. Re-enable before updating."),

        // ---------- XIAOMI / HYPEROS · SECOND PASS ----------
        pkgTweak("mi_finddevice", "Find My Device", "Remove the Xiaomi device finder", Cat.XIAOMI, 1, 1, "com.xiaomi.finddevice", MI),
        pkgTweak("mi_mirror", "Mi Mirror", "Remove the screen mirroring service", Cat.XIAOMI, 1, 1, "com.xiaomi.mirror", MI),
        pkgTweak("mi_connect", "Mi Connect", "Remove the cross-device service", Cat.XIAOMI, 1, 1, "com.xiaomi.mi_connect_service", MI),
        pkgTweak("mi_wallet", "Mi Wallet", "Remove the wallet app", Cat.XIAOMI, 1, 1, "com.miui.wallet", MI),
        pkgTweak("mi_health", "Mi Health", "Remove the health app", Cat.XIAOMI, 1, 1, "com.mi.health", MI),
        pkgTweak("mi_compass", "Mi Compass", "Remove the compass app", Cat.XIAOMI, 1, 1, "com.miui.compass", MI),
        pkgTweak("mi_screenrec", "Mi Screen Recorder", "Remove the screen recorder", Cat.XIAOMI, 1, 1, "com.miui.screenrecorder", MI),
        pkgTweak("mi_soundrec", "Mi Sound Recorder", "Remove the sound recorder", Cat.XIAOMI, 1, 1, "com.miui.soundrecorder", MI),
        pkgTweak("mi_scanner", "Mi Scanner", "Remove the document scanner", Cat.XIAOMI, 1, 1, "com.xiaomi.scanner", MI),
        pkgTweak("mi_fm", "Mi FM Radio", "Remove the FM radio app", Cat.XIAOMI, 1, 1, "com.miui.fm", MI),
        pkgTweak("mi_email", "Mi Email", "Remove the bundled email app", Cat.XIAOMI, 1, 1, "com.miui.email", MI),
        pkgTweak("mi_calendar", "Mi Calendar", "Remove the bundled calendar", Cat.XIAOMI, 1, 1, "com.miui.calendar", MI),

        // ---------- OPPO / COLOROS / REALME · SECOND PASS ----------
        pkgTweak("op_breeno", "Breeno", "Remove the Breeno assistant", Cat.OPLUS, 2, 1, "com.oplus.breeno", OPLUS),
        pkgTweak("op_voice", "ColorOS Voice Assistant", "Remove the voice assistant", Cat.OPLUS, 1, 1, "com.coloros.voiceassistant", OPLUS),
        pkgTweak("op_calendar", "ColorOS Calendar", "Remove the bundled calendar", Cat.OPLUS, 1, 1, "com.coloros.calendar", OPLUS),
        pkgTweak("op_notes", "ColorOS Notes", "Remove the notes app", Cat.OPLUS, 1, 1, "com.coloros.note", OPLUS),
        pkgTweak("op_email", "ColorOS Email", "Remove the bundled email app", Cat.OPLUS, 1, 1, "com.coloros.email", OPLUS),
        pkgTweak("op_fm", "ColorOS FM Radio", "Remove the FM radio app", Cat.OPLUS, 1, 1, "com.coloros.fm", OPLUS),
        pkgTweak("op_backup", "Backup & Restore", "Remove the local backup tool", Cat.OPLUS, 1, 1, "com.coloros.backuprestore", OPLUS),
        pkgTweak("op_smartdrive", "Smart Drive", "Remove the driving mode", Cat.OPLUS, 1, 1, "com.coloros.smartdrive", OPLUS),
        pkgTweak("op_smartside", "Smart Sidebar", "Remove the floating sidebar", Cat.OPLUS, 1, 1, "com.coloros.smartsidebar", OPLUS),

        // ---------- ONEPLUS / OXYGENOS · SECOND PASS ----------
        pkgTweak("one_calendar", "OnePlus Calendar", "Remove the bundled calendar", Cat.ONEPLUS, 1, 1, "com.oneplus.calendar", ONEPLUS),
        pkgTweak("one_music", "OnePlus Music", "Remove the bundled music app", Cat.ONEPLUS, 1, 1, "com.oneplus.music", ONEPLUS),
        pkgTweak("one_fm", "OnePlus FM Radio", "Remove the FM radio app", Cat.ONEPLUS, 1, 1, "com.oneplus.fm", ONEPLUS),
        pkgTweak("one_feedback", "OnePlus Feedback", "Remove the feedback and log uploader", Cat.ONEPLUS, 1, 1, "com.oneplus.feedback", ONEPLUS),
        pkgTweak("one_health", "OnePlus Health", "Remove the health app", Cat.ONEPLUS, 1, 1, "com.oneplus.health", ONEPLUS),
        pkgTweak("one_cloud", "OnePlus Cloud", "Stop OnePlus cloud sync", Cat.ONEPLUS, 1, 1, "com.oneplus.cloud", ONEPLUS),
        pkgTweak("one_shelf", "OnePlus Shelf", "Remove the minus-one shelf", Cat.ONEPLUS, 1, 1, "com.oneplus.shelf", ONEPLUS),
        pkgTweak("one_diag", "OnePlus Diagnostics", "Stop the diagnostics collector", Cat.ONEPLUS, 1, 1, "com.oneplus.diag", ONEPLUS),

        // ---------- HONOR / MAGICOS · SECOND PASS ----------
        pkgTweak("hon_email", "Honor Email", "Remove the bundled email app", Cat.HONOR, 1, 1, "com.hihonor.email", HONOR),
        pkgTweak("hon_calendar", "Honor Calendar", "Remove the bundled calendar", Cat.HONOR, 1, 1, "com.hihonor.calendar", HONOR),
        pkgTweak("hon_fm", "Honor FM Radio", "Remove the FM radio app", Cat.HONOR, 1, 1, "com.hihonor.fm", HONOR),
        pkgTweak("hon_reader", "Honor Reader", "Remove the reading app", Cat.HONOR, 1, 1, "com.hihonor.reader", HONOR),
        pkgTweak("hon_books", "Honor Books", "Remove the books store", Cat.HONOR, 1, 1, "com.hihonor.books", HONOR),
        pkgTweak("hon_mirror", "Honor Mirror", "Remove the screen mirroring service", Cat.HONOR, 1, 1, "com.hihonor.mirror", HONOR),
        pkgTweak("hon_voice", "Honor Voice Assistant", "Remove the voice assistant", Cat.HONOR, 1, 1, "com.hihonor.voiceassistant", HONOR),

        // ---------- INFINIX / TECNO / ITEL · SECOND PASS ----------
        pkgTweak("tr_fm", "Transsion FM Radio", "Remove the FM radio app", Cat.TRANSSION, 1, 1, "com.transsion.fm", TRANS),
        pkgTweak("tr_calendar", "Transsion Calendar", "Remove the bundled calendar", Cat.TRANSSION, 1, 1, "com.transsion.calendar", TRANS),
        pkgTweak("tr_email", "Transsion Email", "Remove the bundled email app", Cat.TRANSSION, 1, 1, "com.transsion.email", TRANS),
        pkgTweak("tr_soundrec", "Transsion Sound Recorder", "Remove the sound recorder", Cat.TRANSSION, 1, 1, "com.transsion.soundrecorder", TRANS),
        pkgTweak("tr_compass", "Transsion Compass", "Remove the compass app", Cat.TRANSSION, 1, 1, "com.transsion.compass", TRANS),
        pkgTweak("tr_news", "Transsion News", "Remove the news and content app", Cat.TRANSSION, 1, 1, "com.transsion.news", TRANS),
        pkgTweak("tr_assistant", "Transsion Assistant", "Remove the smart assistant", Cat.TRANSSION, 1, 1, "com.transsion.assistant", TRANS),
        pkgTweak("tr_reader", "Transsion Reader", "Remove the reading app", Cat.TRANSSION, 1, 1, "com.transsion.reader", TRANS),

        // ---------- VIVO / ORIGINOS · SECOND PASS ----------
        pkgTweak("vivo_email", "Vivo Email", "Remove the bundled email app", Cat.VIVO, 1, 1, "com.vivo.email", VIVO),
        pkgTweak("vivo_calendar", "Vivo Calendar", "Remove the bundled calendar", Cat.VIVO, 1, 1, "com.vivo.calendar", VIVO),
        pkgTweak("vivo_notepad", "Vivo Notes", "Remove the notes app", Cat.VIVO, 1, 1, "com.vivo.notepad", VIVO),
        pkgTweak("vivo_fm", "Vivo FM Radio", "Remove the FM radio app", Cat.VIVO, 1, 1, "com.vivo.fm", VIVO),
        pkgTweak("vivo_compass", "Vivo Compass", "Remove the compass app", Cat.VIVO, 1, 1, "com.vivo.compass", VIVO),
        pkgTweak("vivo_health", "Vivo Health", "Remove the health app", Cat.VIVO, 1, 1, "com.vivo.health", VIVO),
        pkgTweak("vivo_voice", "Vivo Voice Assistant", "Remove the voice assistant", Cat.VIVO, 1, 1, "com.vivo.voiceassistant", VIVO),
        pkgTweak("vivo_reader", "Vivo Reader", "Remove the reading app", Cat.VIVO, 1, 1, "com.vivo.reader", VIVO),

        // ---------- GOOGLE / OTHER · SECOND PASS ----------
        pkgTweak("g_keep", "Google Keep", "Remove the notes app", Cat.OTHER, 1, 1, "com.google.android.keep", GOOGLE),
        pkgTweak("g_recorder", "Recorder", "Remove the voice recorder", Cat.OTHER, 1, 1, "com.google.android.apps.recorder", GOOGLE),
        pkgTweak("g_wallet", "Google Wallet", "Remove the wallet app", Cat.OTHER, 1, 1, "com.google.android.apps.walletnfcrel", GOOGLE),
        pkgTweak("g_family", "Family Link", "Remove the family controls app", Cat.OTHER, 1, 1, "com.google.android.apps.kids.familylink", GOOGLE),
        pkgTweak("oem_motogames", "Moto Game Mode", "Remove the Motorola game overlay", Cat.OTHER, 1, 1, "com.motorola.gamemode", MOTO),
        pkgTweak("oem_sonywhatsnew", "Sony What's New", "Remove the Sony promotions app", Cat.OTHER, 1, 1, "com.sonymobile.whatsnew", SONY)
    )

    val all: List<Tweak> = base + oem + PerfTweaks.list

    val byId: Map<String, Tweak> = all.associateBy { it.id }

    fun indexOf(t: Tweak): String {
        val n = all.filter { it.cat == t.cat }.indexOfFirst { it.id == t.id } + 1
        return "${t.cat.code}-${n.toString().padStart(2, '0')}"
    }

    val actions: List<OneShot> = listOf(
        OneShot(
            "trim", "Trim all app caches", "Free storage without touching app data",
            "Asks PackageManager to evict cached files across all apps. Accounts, saves and settings are untouched. Safe to run any time.",
            "pm trim-caches 128G", 90_000, 1
        ),
        OneShot(
            "fstrim", "Fstrim storage", "Restore write speed on flash storage",
            "Sends TRIM to the storage controller so deleted blocks are reclaimed. Can improve write performance on heavily used devices. Some ROMs deny this to shell.",
            "sm fstrim", 60_000, 1
        ),
        OneShot(
            "killbg", "Kill background apps", "Reclaim RAM from cached processes",
            "Kills background processes. The foreground app is untouched. Background music, downloads and sync jobs may restart.",
            "am kill-all", 30_000, 1,
            warn = "Downloads and background playback may be interrupted."
        ),
        OneShot(
            "compile", "Compile all apps (speed)", "AOT-compile installed apps",
            "Runs a speed-profile compilation pass over every app. This can take several minutes, warms the device and uses storage, but reduces first-launch jank. Best while charging.",
            "cmd package compile -m speed-profile -a", 420_000, 2,
            warn = "Long operation. Keep the screen on and the device cool."
        ),
        OneShot(
            "dexopt", "Run background dexopt", "Re-optimize apps in the background",
            "Starts the platform's background dexopt job. It recompiles bytecode using idle CPU time and can improve launch speed after an update. Safe to run while charging.",
            "cmd package bg-dexopt-job", 600_000, 1,
            warn = "The device may stay warm and busy for several minutes."
        ),
        OneShot(
            "art_speed", "Full AOT compile (speed)", "Compile everything for maximum speed",
            "Compiles every installed app with the speed filter. Uses more storage and takes longer than speed-profile, but removes JIT warm-up entirely. Best on a charger.",
            "cmd package compile -m speed -a", 900_000, 2,
            warn = "Long operation with significant storage use. Do not interrupt."
        ),
        OneShot(
            "doze", "Force Doze now", "Enter deep idle immediately",
            "Asks DeviceIdleController to enter idle immediately. Useful for testing standby drain. The device wakes normally on motion, notifications or charging.",
            "dumpsys deviceidle force-idle", 30_000, 1
        ),
        OneShot(
            "idle_maint", "Run idle maintenance", "Trigger Doze maintenance jobs",
            "Runs the DeviceIdle maintenance window now instead of waiting for the overnight schedule. Lets jobs, sync and dexopt run at a controlled time.",
            "cmd deviceidle maintenance", 60_000, 1
        ),
        OneShot(
            "battery_stats", "Reset battery statistics", "Start a clean drain measurement",
            "Clears the battery statistics database so the next discharge cycle is measured from zero. Does not change any system setting.",
            "dumpsys batterystats --reset", 60_000, 1
        ),
        OneShot(
            "logcat", "Clear system logs", "Drop buffered logcat data",
            "Clears every logcat buffer. Frees a small amount of RAM used by log buffers. New logs continue to be written.",
            "logcat -b all -c", 30_000, 1
        ),
        OneShot(
            "wifi_scan", "Trigger Wi-Fi scan", "Refresh visible networks now",
            "Asks Wi-Fi service to start a scan immediately. Useful after moving rooms or when the network list looks stale.",
            "cmd wifi start-scan", 30_000, 1
        ),
        OneShot(
            "bt_off", "Turn Bluetooth off", "Disable the Bluetooth radio",
            "Turns Bluetooth off through the service manager. Re-enable it from Quick Settings when needed.",
            "svc bluetooth disable", 30_000, 1
        ),
        OneShot(
            "wifi_off", "Turn Wi-Fi off", "Disable the Wi-Fi radio",
            "Turns Wi-Fi off through the service manager. Re-enable it from Quick Settings when needed.",
            "svc wifi disable", 30_000, 1
        ),
        OneShot(
            "boost", "Boost now", "Trim caches across every app at once",
            "Runs PackageManager's cache trim with an effectively unlimited quota, so every app gives back its cached files immediately. Accounts, saves and settings are untouched. This is the same operation as Trim all app caches with the largest quota the platform accepts.",
            "pm trim-caches 999G", 120_000, 1
        ),
        OneShot(
            "thermal_reset", "Reset thermal state", "Clear a stuck throttle latch",
            "Asks ThermalService to reset its cached throttling state. Some ROMs latch a severe throttle after a hot session and keep it until reboot; this clears that latch. It cannot remove real heat, so let the device cool first.",
            "cmd thermalservice reset", 30_000, 1,
            warn = "Only useful on a device that is already cool. Heat itself is not removed."
        )
    )

    val profiles: List<Profile> = listOf(
        Profile(
            "balanced", "BALANCED", "Daily driver · low risk",
            "Removes visual overhead, tightens touch response and trims background logging. No performance pinning, no display overrides.",
            listOf(
                Step("anim"), Step("blur"), Step("transparency"), Step("longpress"),
                Step("multipress"), Step("actlog"), Step("secreport"), Step("senderr"),
                Step("netrec"), Step("netscore"), Step("fancyime")
            )
        ),
        Profile(
            "performance", "PERFORMANCE", "Maximum sustained speed",
            "Balanced plus fixed performance mode, ZRAM off (8 GB+), phantom processes kept and network tuning. Heat and battery use will rise. Every step is snapshot-backed.",
            listOf(
                Step("anim"), Step("blur"), Step("transparency"), Step("actlog"),
                Step("perf"), Step("zram"), Step("wifips"), Step("netrec"),
                Step("netscore"), Step("samsung_cpu"), Step("phantom"), Step("dynpower")
            )
        ),
        Profile(
            "battery", "BATTERY", "Quiet, cool, long-running",
            "Enables adaptive and automatic power saving, freezes cached apps, disables always-on radios and attention sensors, and keeps animations short. Display refresh is untouched.",
            listOf(
                Step("anim"), Step("blur"), Step("transparency"), Step("ble"),
                Step("netrec"), Step("netscore"), Step("wifips", false),
                Step("mobilealways", false), Step("autops", false),
                Step("adaptivebat", false), Step("sleepsense", false),
                Step("adaptsleep", false), Step("cachedfreezer"), Step("wifiwake"),
                Step("aod"), Step("adaptnotif")
            )
        ),
        Profile(
            "gaming", "GAMING", "Low interruption, high frame rate",
            "Fixed performance mode, suppressed heads-up banners, faster touch and Samsung game services disabled. Designed for a plugged-in session.",
            listOf(
                Step("anim"), Step("blur"), Step("transparency"), Step("longpress"),
                Step("multipress"), Step("headsup"), Step("perf"), Step("zram"),
                Step("samsung_gamesdk"), Step("samsung_gamehome"), Step("samsung_bixby"),
                Step("fancyime"), Step("phantom")
            )
        ),
        Profile(
            "privacy", "PRIVACY", "Fewer background reports and scans",
            "Turns off security/error reporting, notification history, smart replies, mock locations and always-on Wi-Fi/BLE scanning. Does not touch app permissions or accounts.",
            listOf(
                Step("secreport"), Step("senderr"), Step("ble"), Step("netrec"),
                Step("netscore"), Step("wifiscan"), Step("nothistory"), Step("smartreply"),
                Step("notifbadge"), Step("lockprivate"), Step("mockloc"), Step("ownerinfo")
            )
        ),
        Profile(
            "latency", "LOW LATENCY", "Fast taps, fast handoff",
            "Shortens every input timeout, keeps the Wi-Fi radio awake, enables aggressive roaming and the Wi-Fi-to-cellular handoff. Built for competitive games and calls.",
            listOf(
                Step("anim"), Step("blur"), Step("transparency"), Step("longpress"),
                Step("multipress"), Step("touchblock"), Step("wifips"), Step("wifiaggr"),
                Step("wifitrans"), Step("avrcp"), Step("mobilealways")
            )
        ),
        Profile(
            "thermal", "THERMAL RELIEF", "Cool the device down",
            "Turns off AOD, auto brightness, haptics, charging sounds and background notification work, and freezes cached apps. Drops heat without touching the thermal HAL.",
            listOf(
                Step("aod"), Step("autobright"), Step("haptics"), Step("chargesound"),
                Step("notiflight"), Step("cachedfreezer"), Step("adaptnotif"),
                Step("wifiwake"), Step("ble"), Step("screensaver"), Step("dreamsleep")
            )
        ),
        Profile(
            "media", "MEDIA / AUDIO", "Clean playback and metadata",
            "Raises AVRCP to 1.6, removes UI sounds and haptics, keeps network handoff alive and trims animation work during playback.",
            listOf(
                Step("avrcp"), Step("soundfx"), Step("touchsounds"), Step("dtmf"),
                Step("haptics"), Step("chargesound"), Step("locksound"),
                Step("headsup", false), Step("wifitrans")
            )
        ),
        Profile(
            "minimal", "MINIMAL", "Quiet system, no extras",
            "Removes screensaver, notification history, badges, smart replies, lock-screen previews and UI sound. Keeps the device silent and predictable.",
            listOf(
                Step("screensaver"), Step("dreamdock"), Step("dreamsleep"),
                Step("nothistory"), Step("smartreply"), Step("notifbadge"),
                Step("lockprivate"), Step("locknotif"), Step("skiphints"),
                Step("soundfx"), Step("touchsounds"), Step("dtmf"), Step("ownerinfo")
            )
        )
    )

    val dnsPresets: List<DnsPreset> = listOf(
        DnsPreset("off", "OFF", "off", ""),
        DnsPreset("auto", "AUTOMATIC", "auto", ""),
        DnsPreset("cloudflare", "CLOUDFLARE", "hostname", "one.one.one.one"),
        DnsPreset("adguard", "ADGUARD", "hostname", "dns.adguard-dns.com"),
        DnsPreset("quad9", "QUAD9", "hostname", "dns.quad9.net"),
        DnsPreset("controld", "CONTROLD", "hostname", "p2.freedns.controld.com"),
        DnsPreset("cleanbrowsing", "CLEANBROWSING", "hostname", "family-filter-dns.cleanbrowsing.org"),
        DnsPreset("google", "GOOGLE", "hostname", "dns.google"),
        DnsPreset("nextdns", "NEXTDNS", "hostname", "doh.nextdns.io"),
        DnsPreset("mullvad", "MULLVAD", "hostname", "dns.mullvad.net"),
        DnsPreset("dns0", "DNS0.EU", "hostname", "dns0.eu"),
        DnsPreset("adguard_family", "ADGUARD FAMILY", "hostname", "family.adguard-dns.com"),
        DnsPreset("cloudflare_family", "CLOUDFLARE FAMILY", "hostname", "family.cloudflare-dns.com"),
        DnsPreset("opendns", "OPENDNS", "hostname", "doh.opendns.com"),
        DnsPreset("blahdns", "BLAHDNS", "hostname", "doh.blahdns.com")
    )

    val bloat: List<Bloat> = (
        listOf(
            Bloat("com.samsung.android.bixby.agent", "Bixby Voice", "samsung"),
            Bloat("com.samsung.android.bixby.wakeup", "Bixby wake-up", "samsung"),
            Bloat("com.samsung.android.app.spage", "Bixby Home", "samsung"),
            Bloat("com.samsung.android.game.gamehome", "Game Launcher", "samsung", "Game services still work without the launcher."),
            Bloat("com.samsung.android.voc", "Samsung Members", "samsung"),
            Bloat("com.samsung.android.app.tips", "Samsung Tips", "samsung"),
            Bloat("com.samsung.android.themestore", "Galaxy Themes", "samsung"),
            Bloat("com.google.android.apps.tachyon", "Google Meet", "google"),
            Bloat("com.google.android.videos", "Google TV", "google"),
            Bloat("com.google.android.apps.magazines", "Google News", "google"),
            Bloat("com.google.android.apps.subscriptions.red", "Google One", "google"),
            Bloat("com.google.android.apps.wellbeing", "Digital Wellbeing", "google", "Screen-time tracking stops."),
            Bloat("com.miui.analytics", "MIUI Analytics", "xiaomi"),
            Bloat("com.miui.msa.global", "MSA ad service", "xiaomi"),
            Bloat("com.xiaomi.mipicks", "GetApps", "xiaomi"),
            Bloat("com.miui.bugreport", "MIUI Feedback", "xiaomi"),
            Bloat("com.miui.videoplayer", "MIUI Video", "xiaomi"),
            Bloat("com.mi.globalbrowser", "Mi Browser", "xiaomi"),
            Bloat("com.oplus.statistics", "OPlus Statistics", "oneplus"),
            Bloat("com.oplus.logkit", "OPlus LogKit", "oneplus"),
            Bloat("com.oneplus.opbugreport", "OnePlus Bug Report", "oneplus"),
            Bloat("com.vivo.abe", "Vivo analytics", "vivo"),
            Bloat("com.motorola.motocare", "Moto Care", "motorola"),
            Bloat("com.motorola.help", "Moto Help", "motorola"),
            Bloat("com.asus.loguploader", "ASUS log uploader", "asus"),
            Bloat("com.asus.userfeedback", "ASUS feedback", "asus")
        ) + oem.mapNotNull { t ->
            t.pkg?.let { p -> Bloat(p, t.title, brandOf(t.cat), t.blurb) }
        }
    ).distinctBy { it.pkg }

    fun brandLabel(info: DeviceInfo): String = when {
        info.isSamsung -> "SAMSUNG"
        info.isXiaomi -> "XIAOMI / REDMI / POCO"
        info.isOnePlus -> "ONEPLUS / OPPO / REALME"
        info.isPixel -> "GOOGLE PIXEL"
        info.brand.contains("honor") || info.manufacturer.contains("honor") -> "HONOR / MAGICOS"
        info.brand.contains("vivo") || info.brand.contains("iqoo") -> "VIVO / IQOO"
        info.brand.contains("infinix") || info.brand.contains("tecno") || info.brand.contains("itel") -> "TRANSSION"
        else -> info.manufacturer.uppercase().ifBlank { "GENERIC" }
    }

    private fun brandOf(cat: Cat): String = when (cat) {
        Cat.SAMSUNG -> "samsung"
        Cat.XIAOMI -> "xiaomi"
        Cat.OPLUS -> "oppo"
        Cat.ONEPLUS -> "oneplus"
        Cat.HONOR -> "honor"
        Cat.TRANSSION -> "transsion"
        Cat.VIVO -> "vivo"
        Cat.OTHER -> "google"
        else -> ""
    }
}
