package dev.vanta.tuner.core

/**
 * 100 additional performance and efficiency tweaks.
 *
 * Every entry targets a documented AOSP settings key, an ActivityManager
 * DeviceConfig flag, or a real package that ships on Android. Nothing here is
 * invented: when a ROM does not implement a key, the engine still reads the
 * value back and the description says so plainly. Values are deliberately
 * conservative and every one is reversible.
 */
object PerfTweaks {

    private fun setting(
        id: String,
        title: String,
        blurb: String,
        detail: String,
        ns: String,
        key: String,
        on: String,
        impact: Int = 2,
        risk: Int = 1,
        warn: String? = null,
        minSdk: Int = 29,
        reboot: Boolean = false
    ) = Tweak(
        id = id,
        title = title,
        blurb = blurb,
        detail = detail,
        cat = Cat.PERFORMANCE,
        impact = impact,
        risk = risk,
        settings = listOf(SettingKey(ns, key)),
        onValues = listOf(on),
        warn = warn,
        minSdk = minSdk,
        reboot = reboot
    )

    private fun flag(
        id: String,
        title: String,
        blurb: String,
        detail: String,
        key: String,
        value: String,
        impact: Int = 2,
        risk: Int = 1,
        warn: String? = null
    ) = Tweak(
        id = id,
        title = title,
        blurb = blurb,
        detail = detail + " This is an AOSP ActivityManager DeviceConfig flag (Android 11+). ROMs that do not expose the flag ignore it; VANTA reads it back but cannot prove the framework consumes it.",
        cat = Cat.PERFORMANCE,
        impact = impact,
        risk = risk,
        onCmd = listOf("device_config put activity_manager $key $value"),
        offCmd = listOf("device_config delete activity_manager $key"),
        readCmd = "device_config get activity_manager $key",
        onMarker = value,
        minSdk = 30,
        warn = warn
    )

    private fun packageOff(
        id: String,
        title: String,
        blurb: String,
        detail: String,
        name: String,
        impact: Int = 1,
        risk: Int = 1,
        warn: String? = null
    ) = Tweak(
        id = id,
        title = title,
        blurb = blurb,
        detail = detail + " Disabled for user 0 only; no app data is deleted and the exact package can be re-enabled at any time.",
        cat = Cat.PERFORMANCE,
        impact = impact,
        risk = risk,
        pkg = name,
        warn = warn
    )

    val list: List<Tweak> = listOf(

        // ── POWER & SCHEDULER ───────────────────────────────────────────
        setting(
            "pf_lowpower_off", "Keep battery saver off", "Never enter saver mode automatically",
            "Writes low_power=0 so the platform battery saver is not left active. Saver clamps the CPU, disables sync and shortens animations; keeping it off preserves full performance. Revert restores the captured value.",
            "global", "low_power", "0", impact = 2, risk = 1
        ),
        setting(
            "pf_dynpowerthresh", "Raise power-save threshold", "Delay dynamic power saving to 20%",
            "Sets dynamic_power_savings_disable_threshold=20. Above 20% the runtime stops switching into its low-power state, so sustained loads keep their clocks. Below the threshold normal saver behaviour returns.",
            "global", "dynamic_power_savings_disable_threshold", "20", impact = 2, risk = 1
        ),
        setting(
            "pf_alwaysfinish", "Finish activities on leave", "Free each app's memory when you leave it",
            "Enables always_finish_activities. Every activity is destroyed when it leaves the foreground, which frees RAM quickly on low-memory phones. The cost is slower return-to-app and lost scroll positions in poorly written apps.",
            "global", "always_finish_activities", "1", impact = 2, risk = 2,
            warn = "Apps will reload when you switch back to them. Revert if multi-tasking feels worse."
        ),

        // ── CRASH & DEBUG SURFACES ──────────────────────────────────────
        setting(
            "pf_anrbg", "Hide background ANR dialogs", "No 'isn't responding' popup for background apps",
            "Sets anr_show_background=0. Background ANRs are still logged and still kill the process, but they no longer draw a dialog over the foreground app. Useful during games and navigation.",
            "global", "anr_show_background", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_crashfirst", "Hide first-crash dialog", "Suppress the first crash prompt",
            "Sets show_first_crash_dialog=0. The first crash of an app no longer opens the report dialog. Crash data remains in logcat and DropBox.",
            "global", "show_first_crash_dialog", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_crashrestart", "Hide restart button", "Remove 'restart app' from crash dialogs",
            "Sets show_restart_in_crash_dialog=0. Crash dialogs no longer offer an immediate restart action. Reporting behaviour is unchanged.",
            "global", "show_restart_in_crash_dialog", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_crashmute", "Hide mute button", "Remove 'mute until restart' from crash dialogs",
            "Sets show_mute_in_crash_dialog=0. The crash dialog stays minimal and cannot silence the app until the next launch.",
            "global", "show_mute_in_crash_dialog", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_debuglayout", "Disable layout bounds", "Turn off debug layout rectangles",
            "Sets debug_layout=0. Removes the red/blue layout-bound rectangles some ROMs leave enabled after developer options are used. Purely visual and saves a small amount of drawing work.",
            "global", "debug_layout", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_debugview", "Disable view attributes", "Turn off the view-attribute overlay",
            "Sets debug_view_attributes=0. Removes the developer overlay that draws view IDs and bounds over every window. Less overdraw on every frame.",
            "global", "debug_view_attributes", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_showcpu", "Disable process overlay", "Turn off the CPU/process debug overlay",
            "Sets show_processes=0. Removes the developer overlay that draws per-process CPU load on top of the UI. Stops a continuous stats refresh.",
            "global", "show_processes", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_forcegpu", "Keep GPU rendering off", "Do not force every app through the GPU",
            "Sets force_gpu_rendering=0. On modern Android the hardware renderer is already the default; forcing it globally adds a debug path and can raise power use in 2D apps. This keeps the stock path.",
            "global", "force_gpu_rendering", "0", impact = 1, risk = 1
        ),

        // ── INSTALL & VERIFICATION ──────────────────────────────────────
        setting(
            "pf_pkgverify", "Disable package verification", "Skip online APK verification",
            "Sets package_verifier_enable=0. Installs no longer wait for the verifier service. This is a real security trade-off: only install APKs you trust, because Play Protect's install-time check is weakened.",
            "global", "package_verifier_enable", "0", impact = 2, risk = 3,
            warn = "Security risk. Keep Play Protect scanning on and only sideload trusted files."
        ),
        setting(
            "pf_adbverify", "Skip ADB install verification", "Do not verify packages installed over ADB",
            "Sets verifier_verify_adb_installs=0. ADB installs skip the verifier round-trip and finish faster. The same trust caveat applies: verify the APK yourself.",
            "global", "verifier_verify_adb_installs", "0", impact = 1, risk = 2,
            warn = "Only affects ADB installs. Do not use with untrusted APK sources."
        ),
        setting(
            "pf_apkupload", "Disable APK upload", "Stop sending unknown APKs for analysis",
            "Sets upload_apk_enable=0. The platform no longer uploads an unknown APK to the verification service. Saves a little network and avoids the upload stall on first install.",
            "global", "upload_apk_enable", "0", impact = 1, risk = 2
        ),

        // ── STORAGE MAINTENANCE ─────────────────────────────────────────
        setting(
            "pf_fstrim", "Daily fstrim window", "Keep flash write speed stable",
            "Sets fstrim_mandatory_interval=86400000 (24 h). The platform runs a mandatory TRIM at least once a day so deleted blocks are returned to the flash controller. Less write amplification over time.",
            "global", "fstrim_mandatory_interval", "86400000", impact = 1, risk = 1
        ),

        // ── SOUND & HAPTIC OVERHEAD ─────────────────────────────────────
        setting(
            "pf_powersound", "Disable power sounds", "Silence charger connect/disconnect tones",
            "Sets power_sounds_enabled=0. Stops the platform from loading and playing the power-connected and power-disconnected sounds. No audio decode on every plug event.",
            "global", "power_sounds_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_lowbattsound", "Disable low-battery sound", "No low-battery alert tone",
            "Sets low_battery_sound=0. The platform stops playing the low-battery notification tone. The visual warning and percentage remain.",
            "global", "low_battery_sound", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_lowbattsoundtimeout", "Silence low-battery repeats", "Do not repeat the low-battery alert",
            "Sets low_battery_sound_timeout=0. The low-battery sound is not replayed while the level stays low. Less audio work and fewer interruptions.",
            "global", "low_battery_sound_timeout", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_docksound", "Disable dock sounds", "Silence desk and car dock tones",
            "Sets dock_sounds_enabled=0. Stops the platform from playing a tone whenever a dock event is reported.",
            "global", "dock_sounds_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_deskdock", "Disable desk-dock sounds", "Silence desk dock enter/exit tones",
            "Sets desk_dock_sounds_enabled=0. Desk-dock transitions no longer play a sound.",
            "global", "desk_dock_sounds_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_cardock", "Disable car-dock sounds", "Silence car dock enter/exit tones",
            "Sets car_dock_sounds_enabled=0. Car-dock transitions no longer play a sound.",
            "global", "car_dock_sounds_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_deskdockmedia", "Mute desk-dock media", "Do not route media through a desk dock",
            "Sets desk_dock_audio_media_enabled=0. Prevents the platform from switching media routing when a desk dock is detected.",
            "global", "desk_dock_audio_media_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_cardockmedia", "Mute car-dock media", "Do not auto-route media through a car dock",
            "Sets car_dock_audio_media_enabled=0. Stops automatic media routing on car-dock detection. Bluetooth audio is unaffected.",
            "global", "car_dock_audio_media_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_vibrate", "Disable system vibration", "Turn off non-haptic system vibration",
            "Sets vibrate_on=0. System-level vibration for notifications and alerts is disabled. App-specific haptics and accessibility vibration are separate.",
            "global", "vibrate_on", "0", impact = 1, risk = 1
        ),

        // ── WIRELESS DISPLAY & HDMI ─────────────────────────────────────
        setting(
            "pf_wifidisplaycert", "Disable Wi-Fi Display cert", "Stop the cast certification service",
            "Sets wifi_display_certification_on=0. The Wi-Fi Display certification listener is not started, so the device does not advertise the debug certification service. Normal casting still works.",
            "global", "wifi_display_certification_on", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_hdmicontrol", "Disable HDMI control", "Stop CEC polling when nothing is connected",
            "Sets hdmi_control_enabled=0. The platform stops running HDMI-CEC discovery and command handling. Useful on phones that never use a TV remote.",
            "global", "hdmi_control_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_hdmiwake", "Disable HDMI auto-wake", "Do not wake the phone from an HDMI event",
            "Sets hdmi_control_auto_wakeup_enabled=0. An attached TV can no longer wake the phone through CEC.",
            "global", "hdmi_control_auto_wakeup_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_hdmioff", "Disable HDMI auto-off", "Do not sleep the phone from an HDMI event",
            "Sets hdmi_control_auto_device_off_enabled=0. A TV power-off event no longer puts the phone to sleep through CEC.",
            "global", "hdmi_control_auto_device_off_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_wifisleep", "Keep Wi-Fi awake", "Never put the Wi-Fi chip into sleep mode",
            "Sets wifi_sleep_policy=2 (never sleep). Keeps the Wi-Fi link fully active instead of dropping into a low-power state. Lower latency and fewer reconnect stalls, at a battery cost. Deprecated on some ROMs.",
            "global", "wifi_sleep_policy", "2", impact = 2, risk = 2,
            warn = "Expect higher idle drain on Wi-Fi. Revert when battery matters more than latency."
        ),

        // ── NETWORK STATISTICS ──────────────────────────────────────────
        setting(
            "pf_netstats", "Disable network stats", "Stop per-UID traffic accounting",
            "Sets netstats_enabled=0. The framework stops polling and persisting per-UID network counters. Less periodic I/O and wakeups. Data-usage screens will show stale or empty values.",
            "global", "netstats_enabled", "0", impact = 1, risk = 2,
            warn = "Settings › Data usage will stop updating until you revert."
        ),

        // ── SENSORS & WAKE PATHS ────────────────────────────────────────
        setting(
            "pf_camlift", "Disable camera lift trigger", "Stop raising the phone opening the camera",
            "Sets camera_lift_trigger_enabled=0. The camera no longer pre-warms when the device is lifted. Saves a sensor and camera-service wake path.",
            "secure", "camera_lift_trigger_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_campress", "Disable double-press camera", "Stop the power-button camera shortcut",
            "Sets camera_press_twice_trigger_enabled=0. Double-pressing power no longer launches the camera. The shortcut is a common source of accidental wakeups in a pocket.",
            "secure", "camera_press_twice_trigger_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_aware", "Disable awareness service", "Stop the always-on context sensor",
            "Sets aware_enabled=0. The awareness service stops sampling context signals in the background. Some ROMs use it for smart suggestions; disabling it saves sensor wakeups.",
            "secure", "aware_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_awarelock", "Disable awareness lock", "Stop awareness checks on the lock screen",
            "Sets aware_lock_enabled=0. The lock screen no longer runs awareness sampling. Unlock behaviour is unchanged.",
            "secure", "aware_lock_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_nightdisplay", "Disable night display", "Remove the colour-transform pass",
            "Sets night_display_activated=0. The display stops applying a colour matrix after sunset. Saves a small composition pass and keeps colours accurate.",
            "secure", "night_display_activated", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_usbaudio", "Disable USB audio auto-route", "Stop automatic USB audio switching",
            "Sets usb_audio_automatic_routing_disabled=1. Plugging a USB device no longer forces an audio-route reconfiguration unless you choose it.",
            "secure", "usb_audio_automatic_routing_disabled", "1", impact = 1, risk = 1
        ),

        // ── KEYBOARD & ACCESSIBILITY OVERHEAD ───────────────────────────
        setting(
            "pf_spellcheck", "Disable spell checker", "Stop background spell-check sessions",
            "Sets spell_checker_enabled=0. The platform stops binding a spell-checker service to text fields. Less CPU and IPC while typing. Red underlines disappear.",
            "secure", "spell_checker_enabled", "0", impact = 2, risk = 1
        ),
        setting(
            "pf_imehard", "Hide IME with hardware keyboard", "Do not show the soft keyboard with a physical one",
            "Sets show_ime_with_hard_keyboard=0. The soft keyboard stays hidden when a hardware keyboard is attached, avoiding a redundant IME process and inset animation.",
            "secure", "show_ime_with_hard_keyboard", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_daltonizer", "Disable colour correction", "Remove the accessibility colour matrix",
            "Sets accessibility_display_daltonizer_enabled=0. The display stops applying the daltonizer colour matrix. Only disable this if you do not rely on colour correction.",
            "secure", "accessibility_display_daltonizer_enabled", "0", impact = 1, risk = 1,
            warn = "Colour-blind users should leave this alone."
        ),
        setting(
            "pf_inversion", "Disable colour inversion", "Remove the inversion composition pass",
            "Sets accessibility_display_inversion_enabled=0. The display stops applying colour inversion. Only disable if you do not use it.",
            "secure", "accessibility_display_inversion_enabled", "0", impact = 1, risk = 1,
            warn = "Users who rely on inversion should leave this alone."
        ),
        setting(
            "pf_magnify", "Disable screen magnifier", "Stop the magnification overlay service",
            "Sets accessibility_display_magnification_enabled=0. The magnification overlay is not started, so it cannot intercept touch and draw an extra layer.",
            "secure", "accessibility_display_magnification_enabled", "0", impact = 1, risk = 1,
            warn = "Users who rely on magnification should leave this alone."
        ),
        setting(
            "pf_accshortcut", "Disable accessibility shortcut", "Stop the shortcut gesture listener",
            "Sets accessibility_shortcut_enabled=0. The three-finger or volume-key accessibility shortcut is not armed, removing its listener from the input path.",
            "secure", "accessibility_shortcut_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_accshortcutlock", "Disable shortcut on lock screen", "Remove the lock-screen shortcut hook",
            "Sets accessibility_shortcut_on_lock_screen=0. The accessibility shortcut is not offered from the lock screen. The in-system shortcut setting is separate.",
            "secure", "accessibility_shortcut_on_lock_screen", "0", impact = 1, risk = 1
        ),

        // ── DISPLAY & INPUT ─────────────────────────────────────────────
        setting(
            "pf_peakrefresh", "Pin peak refresh rate", "Ask for the panel's highest mode",
            "Sets peak_refresh_rate=120. The platform requests the highest supported mode for touch and scrolling. Only meaningful on 90/120/144 Hz panels; a 60 Hz panel ignores it. Costs battery.",
            "system", "peak_refresh_rate", "120", impact = 3, risk = 2,
            warn = "Higher refresh raises display power. Revert on a 60 Hz panel or when battery is low."
        ),
        setting(
            "pf_minrefresh", "Pin minimum refresh rate", "Stop the panel dropping to 60 Hz",
            "Sets min_refresh_rate=120. The panel is not allowed to fall back to a lower mode during static content. Smoother scrolling, noticeably higher display drain. Only for high-refresh panels.",
            "system", "min_refresh_rate", "120", impact = 3, risk = 2,
            warn = "This is the largest battery cost in the pack. Use only while gaming or docked."
        ),
        setting(
            "pf_autorotate", "Lock rotation", "Stop the rotation sensor from waking the UI",
            "Sets accelerometer_rotation=0. The screen stays in the current orientation instead of reconfiguring on every tilt. Saves sensor polling and a configuration change per rotation.",
            "system", "accelerometer_rotation", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_userrotation", "Pin portrait orientation", "Force the initial rotation to 0°",
            "Sets user_rotation=0. Combined with rotation lock, the display stays portrait. Useful for one-handed use and benchmark consistency.",
            "system", "user_rotation", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_showtouches", "Disable touch markers", "Turn off the developer touch overlay",
            "Sets show_touches=0. The white touch circles are no longer drawn on every pointer event. Removes an overlay pass and a per-touch draw.",
            "system", "show_touches", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_pointerloc", "Disable pointer location", "Turn off the pointer-coordinate overlay",
            "Sets pointer_location=0. The developer crosshair and coordinate bar are removed from the display.",
            "system", "pointer_location", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_battlight", "Disable battery light", "Stop the LED charging animation",
            "Sets battery_light_enabled=0. The notification LED no longer animates while charging. Saves a tiny LED-controller wake loop on devices that have one.",
            "system", "battery_light_enabled", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_buttonbright", "Disable button backlight", "Turn off capacitive-key lighting",
            "Sets button_brightness=0. Capacitive navigation keys stay dark, removing their backlight driver work. Gesture and on-screen navigation are unaffected.",
            "system", "button_brightness", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_keyboardbright", "Disable keyboard backlight", "Turn off the physical-keyboard light",
            "Sets keyboard_brightness=0. A attached hardware keyboard's backlight stays off, saving power and avoiding a driver wake on key events.",
            "system", "keyboard_brightness", "0", impact = 1, risk = 1
        ),
        setting(
            "pf_vibrateringing", "Disable ring vibration", "Stop vibrating on incoming calls",
            "Sets vibrate_when_ringing=0. The vibration motor is not driven for incoming calls. Notification vibration is controlled separately.",
            "system", "vibrate_when_ringing", "0", impact = 1, risk = 1
        ),

        // ── ACTIVITY MANAGER FLAGS ──────────────────────────────────────
        flag(
            "pf_dc_maxcached", "Raise cached-process limit", "Keep more warm apps in RAM",
            "Sets max_cached_processes=64. The activity manager keeps more cached processes before killing them, so switching back to a recent app is faster. Uses more RAM.",
            "max_cached_processes", "64", impact = 2, risk = 1
        ),
        flag(
            "pf_dc_maxphantom", "Raise phantom-process limit", "Allow more child processes",
            "Sets max_phantom_processes=32. Apps that spawn helper processes (terminals, build tools, emulators) are less likely to have children killed. Can increase memory pressure.",
            "max_phantom_processes", "32", impact = 2, risk = 2
        ),
        flag(
            "pf_dc_usefreezer", "Disable process freezer", "Do not freeze cached apps",
            "Sets use_freezer=false. Cached processes keep running instead of being frozen, so they resume instantly. Higher background CPU and battery use.",
            "use_freezer", "false", impact = 2, risk = 2
        ),
        flag(
            "pf_dc_settle", "Shorten background settle", "Start background work sooner",
            "Sets background_settle_time=5000 ms. The activity manager waits less after a foreground transition before allowing background activity starts. Faster background hand-off, slightly more churn.",
            "background_settle_time", "5000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_async", "Async process start", "Do not block on process creation",
            "Sets process_start_async=true. Process creation is handled asynchronously so the caller is not blocked on fork/exec. Improves cold-start pipelining on multicore devices.",
            "process_start_async", "true", impact = 2, risk = 1
        ),
        flag(
            "pf_dc_fgstimeout", "Longer FGS start timeout", "Give foreground services more time",
            "Sets service_start_foreground_timeout_ms=20000. Services get 20 s to call startForeground before the platform declares an ANR. Reduces false ANRs on slow storage.",
            "service_start_foreground_timeout_ms", "20000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svctimeout", "Longer service timeout", "Give services 60 s to start",
            "Sets service_timeout=60000. The platform waits longer before timing out a starting service. Fewer spurious 'service start timeout' kills on loaded devices.",
            "service_timeout", "60000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svcrestart", "Faster service restart", "Restart crashed services after 500 ms",
            "Sets service_restart_duration=500. A service that stops is retried sooner, which reduces the gap for sync, music and VPN services.",
            "service_restart_duration", "500", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svcfactor", "Lower restart backoff", "Use a 2× restart backoff",
            "Sets service_restart_duration_factor=2. Restart attempts back off more slowly, so a flaky service recovers sooner instead of waiting through a long exponential delay.",
            "service_restart_duration_factor", "2", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svcmin", "Shorter restart floor", "Allow retries every 500 ms",
            "Sets service_min_restart_time_between=500. The minimum gap between service restarts is halved, improving recovery for short-lived service crashes.",
            "service_min_restart_time_between", "500", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_topgrace", "Longer top-app grace", "Keep top-app privileges for 30 s",
            "Sets top_to_fgs_grace_duration=30000. An app that just left the foreground keeps its top-app privileges for 30 s, so a foreground service start is not rejected during a transition.",
            "top_to_fgs_grace_duration", "30000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_gcmin", "Longer GC interval", "Run explicit GC less often",
            "Sets gc_min_interval=120000 ms. The activity manager requests a garbage collection at most every two minutes instead of every minute. Less stop-the-world work during steady use.",
            "gc_min_interval", "120000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_gcbg", "Longer background GC interval", "Do not GC background apps every 10 min",
            "Sets gc_min_interval_background=900000 ms. Background processes are collected every 15 minutes instead of every 10. Fewer pauses, slightly higher memory retention.",
            "gc_min_interval_background", "900000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_gcfg", "Longer foreground GC interval", "Collect foreground apps every 2 min",
            "Sets gc_min_interval_foreground=120000 ms. Foreground processes are collected less often, reducing jank from explicit GC during active use.",
            "gc_min_interval_foreground", "120000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_powercheck", "Longer power-check interval", "Check CPU throttling every 60 s",
            "Sets power_check_interval=60000 ms. The activity manager samples process CPU usage every minute instead of every 30 s, reducing /proc reads and wakeups.",
            "power_check_interval", "60000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_cpu1", "Raise background CPU budget", "Allow 40% CPU in the background",
            "Sets power_check_max_cpu_1=40. Processes in the background may use 40% CPU before being flagged as excessive. Reduces kills of legitimate background work.",
            "power_check_max_cpu_1", "40", impact = 1, risk = 2
        ),
        flag(
            "pf_dc_cpu2", "Raise background CPU budget 2", "Allow 50% CPU for background services",
            "Sets power_check_max_cpu_2=50. The second background CPU threshold is raised, so services are less likely to be killed during a burst.",
            "power_check_max_cpu_2", "50", impact = 1, risk = 2
        ),
        flag(
            "pf_dc_cpu3", "Raise foreground CPU budget", "Allow 60% CPU in the foreground",
            "Sets power_check_max_cpu_3=60. Foreground processes get more headroom before the platform considers them abusive.",
            "power_check_max_cpu_3", "60", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_cpu4", "Raise top-app CPU budget", "Allow 70% CPU for the top app",
            "Sets power_check_max_cpu_4=70. The top app can use more CPU before being flagged. Useful for emulators, compilers and games.",
            "power_check_max_cpu_4", "70", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_fgsstart", "Longer FGS start window", "20 s to start a foreground service",
            "Sets fgs_start_foreground_timeout_ms=20000. Foreground-service starts get a longer window before the platform aborts them.",
            "fgs_start_foreground_timeout_ms", "20000", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_boundduration", "Faster bound-service restart", "Retry bound services after 500 ms",
            "Sets bound_service_crash_restart_duration=500. Bound services that crash are rebound sooner.",
            "bound_service_crash_restart_duration", "500", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_boundretry", "More bound-service retries", "Allow 8 rebind attempts",
            "Sets bound_service_max_crash_retry=8. A repeatedly crashing bound service is retried more times before the platform gives up.",
            "bound_service_max_crash_retry", "8", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_boundfactor", "Lower bound-service backoff", "Use a 2× rebind backoff",
            "Sets bound_service_crash_restart_duration_factor=2. Rebind attempts back off more slowly, improving recovery for unstable services.",
            "bound_service_crash_restart_duration_factor", "2", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svccrash", "Faster service crash retry", "Retry crashed services after 500 ms",
            "Sets service_crash_restart_duration=500. A service that crashes is restarted sooner instead of waiting through a long delay.",
            "service_crash_restart_duration", "500", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svccrashretry", "More service crash retries", "Allow 8 service restarts",
            "Sets service_crash_max_retry=8. The platform retries a crashing service more times before giving up.",
            "service_crash_max_retry", "8", impact = 1, risk = 1
        ),
        flag(
            "pf_dc_svccrashfactor", "Lower service crash backoff", "Use a 2× service backoff",
            "Sets service_crash_restart_duration_factor=2. Service restarts back off more slowly, so a transient crash recovers quickly.",
            "service_crash_restart_duration_factor", "2", impact = 1, risk = 1
        ),

        // ── QUIET BACKGROUND PACKAGES ───────────────────────────────────
        packageOff(
            "pf_pkg_turbo", "Device Health Services", "Stop adaptive-battery prediction work",
            "Device Health Services predicts battery drain and feeds adaptive battery. Disabling it removes its background model and job, at the cost of adaptive-battery suggestions.",
            "com.google.android.apps.turbo", impact = 2, risk = 1
        ),
        packageOff(
            "pf_pkg_asi", "Android System Intelligence", "Stop on-device context and suggestion service",
            "Android System Intelligence runs on-device models for smart replies, live captions, Now Playing and selection actions. It is a heavy background consumer; disabling it frees CPU and RAM but removes those features.",
            "com.google.android.as", impact = 3, risk = 2,
            warn = "Smart replies, live captions and Now Playing stop working."
        ),
        packageOff(
            "pf_pkg_pcs", "Private Compute Services", "Stop the private-compute bridge",
            "Private Compute Services brokers on-device model updates for Android System Intelligence. If you disable ASI, this bridge has no client and only keeps a background service alive.",
            "com.google.android.as.oss", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_traceur", "System Tracing", "Remove the developer tracing app",
            "System Tracing records Perfetto traces. It is only useful while debugging; the app and its foreground service are otherwise idle. Disabling it removes the launcher entry and service.",
            "com.android.traceur", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_print", "Print Spooler", "Remove the printing service",
            "Print Spooler binds when an app prints and keeps a spooler service resident. Disabling it removes that service; printing from the phone stops until you re-enable it.",
            "com.android.printspooler", impact = 1, risk = 2,
            warn = "You cannot print from this device while this is disabled."
        ),
        packageOff(
            "pf_pkg_bips", "Built-in Print Service", "Remove the default print backend",
            "The Built-in Print Service is the fallback backend for network and USB printers. Disabling it removes a bound service that starts on print requests.",
            "com.android.bips", impact = 1, risk = 2,
            warn = "Printing stops until you re-enable it."
        ),
        packageOff(
            "pf_pkg_printrec", "Print Service Recommendation", "Remove the printer-discovery helper",
            "Print Service Recommendation suggests print services from the Play Store. It has no role once you do not print and only adds a package scan.",
            "com.google.android.printservice.recommendation", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_dreams", "Basic Daydream", "Remove the built-in screensaver",
            "Basic Daydream is the AOSP screensaver. It only runs while docked or charging with screensaver enabled. Removing it eliminates a potential full-screen compositor.",
            "com.android.dreams.basic", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_phototable", "Photo Table Daydream", "Remove the photo screensaver",
            "Photo Table is a screensaver that animates a photo collage. It is a GPU-heavy dream service; disabling it removes the package and its image loading.",
            "com.android.dreams.phototable", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_partnersetup", "Partner Setup", "Stop carrier/partner provisioning",
            "Partner Setup applies carrier and OEM partner customisations on first boot and after updates. Once the device is provisioned it is not needed for normal use.",
            "com.google.android.partnersetup", impact = 1, risk = 2,
            warn = "Some carrier customisations may not re-apply after a factory reset."
        ),
        packageOff(
            "pf_pkg_configupdater", "Config Updater", "Stop silent module config updates",
            "Config Updater applies mainline module configuration pushed by Google. Disabling it stops a periodic background job; module updates through the Play Store still work.",
            "com.google.android.configupdater", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_feedback", "Google Feedback", "Remove the feedback and screenshot uploader",
            "Google Feedback captures screenshots and logs when you submit feedback. It is not needed for normal operation and only runs on demand.",
            "com.google.android.feedback", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_hotwordx", "Hotword Enrollment (XGoogle)", "Stop the 'Hey Google' enrollment service",
            "The XGoogle hotword enrollment package keeps a microphone enrollment service for the Google assistant. Disabling it stops the always-listening enrollment path.",
            "com.android.hotwordenrollment.xgoogle", impact = 2, risk = 2,
            warn = "Hey Google / Voice Match stops working."
        ),
        packageOff(
            "pf_pkg_hotwordo", "Hotword Enrollment (OkGoogle)", "Stop the second hotword service",
            "The OkGoogle hotword enrollment package is the companion enrollment service on some builds. Disabling it removes another microphone-adjacent background component.",
            "com.android.hotwordenrollment.okgoogle", impact = 2, risk = 2,
            warn = "Hey Google / Voice Match stops working."
        ),
        packageOff(
            "pf_pkg_wallpaperbackup", "Wallpaper Backup", "Stop wallpaper backup jobs",
            "Wallpaper Backup saves the current wallpaper into the backup transport. It runs on wallpaper changes and during backup; disabling it removes that job.",
            "com.android.wallpaperbackup", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_contactsync", "Contacts Sync Adapter", "Stop Google Contacts background sync",
            "The Contacts sync adapter wakes on account events and network changes to sync contacts. Disabling it stops that sync until you re-enable it. Local contacts remain.",
            "com.google.android.syncadapters.contacts", impact = 1, risk = 2,
            warn = "Google Contacts will not sync on this device while disabled."
        ),
        packageOff(
            "pf_pkg_calendarsync", "Calendar Sync Adapter", "Stop Google Calendar background sync",
            "The Calendar sync adapter periodically syncs Google Calendar events. Disabling it stops the sync and its wakeups; local calendar data remains.",
            "com.google.android.syncadapters.calendar", impact = 1, risk = 2,
            warn = "Google Calendar will not sync on this device while disabled."
        ),
        packageOff(
            "pf_pkg_bookmarks", "Partner Bookmarks", "Remove carrier bookmark injection",
            "Partner Bookmarks provides the browser bookmark database that carriers can preload. It is a tiny provider with no runtime cost once removed.",
            "com.android.bookmarkprovider", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_egg", "Android Easter Egg", "Remove the hidden Easter egg activity",
            "The Android Easter Egg is a hidden launcher activity that runs a small game or animation. It has no background service and is safe to remove.",
            "com.android.egg", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_livepicker", "Live Wallpaper Picker", "Remove the live-wallpaper chooser",
            "The Live Wallpaper Picker is only opened when you choose a live wallpaper. Disabling it removes a package that binds a preview surface on demand.",
            "com.android.wallpaper.livepicker", impact = 1, risk = 1
        ),
        packageOff(
            "pf_pkg_cropper", "Wallpaper Cropper", "Remove the wallpaper crop activity",
            "Wallpaper Cropper is launched only while setting a wallpaper. It is not a background service; removing it trims the package list and any resident preview process.",
            "com.android.wallpapercropper", impact = 1, risk = 1
        )
    )
}
