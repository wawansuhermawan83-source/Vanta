package dev.vanta.tuner.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Honest descriptions for keys VANTA can explain with confidence.
 * Everything else is labelled as inferred, never presented as fact.
 */
data class KeyDoc(
    val title: String,
    val detail: String,
    val risk: Int = 1,
    val suggest: String? = null,
    val sensitive: Boolean = false
)

enum class DbKind { CURATED, INFERRED, UNKNOWN }

data class DbEntry(
    val ns: String,
    val key: String,
    val value: String,
    val kind: DbKind,
    val title: String,
    val detail: String,
    val risk: Int,
    val suggest: String? = null,
    val sensitive: Boolean = false
) {
    val id: String get() = "$ns/$key"
    val namespaceLabel: String get() = ns.uppercase()
}

data class DbScan(
    val entries: List<DbEntry>,
    val counts: Map<String, Int>,
    val error: String?
)

data class DbChange(
    val ns: String,
    val key: String,
    val before: String?,
    val after: String?,
    val verified: Boolean
)

/** A saved, full-table snapshot. It stores raw ns/key/value triples, not app state. */
data class DbSnapshotMeta(val id: String, val label: String, val time: Long, val count: Int)

object DbCatalog {

    private val docs = HashMap<String, KeyDoc>()

    private fun d(ns: String, key: String, title: String, detail: String, risk: Int = 1,
                  suggest: String? = null, sensitive: Boolean = false) {
        docs["$ns/$key"] = KeyDoc(title, detail, risk, suggest, sensitive)
    }

    fun doc(ns: String, key: String): KeyDoc? = docs["$ns/$key"]

    init {
        // ── GLOBAL · power, scheduler and performance ────────────────────
        d("global", "low_power", "Battery saver", "Master switch for Android's battery saver. While on, the runtime caps CPU frequency, limits background sync and reduces visual effects. Turning it off restores full performance and increases drain.", 2, "0")
        d("global", "low_power_trigger_level", "Battery saver trigger", "The battery percentage at which Android automatically turns on battery saver. A higher value gives more endurance with less peak performance.", 1, "20")
        d("global", "low_power_sticky", "Sticky battery saver", "Keeps battery saver active across charging-state changes instead of dropping out when the cable is plugged in.", 2)
        d("global", "adaptive_battery_management_enabled", "Adaptive Battery", "Lets the platform learn app usage and restrict rarely used apps. Disabling it keeps all apps unrestricted at a measurable battery cost.", 2)
        d("global", "app_standby_enabled", "App Standby", "Places idle apps into standby buckets that throttle jobs and network. Turning it off keeps background apps prompt but increases wakeups.", 2)
        d("global", "cached_apps_freezer", "Cached app freezer", "Freezes cached processes instead of repeatedly killing them. Frozen apps resume from their existing state with less CPU work, but some ROMs need 'enabled' rather than '1'.", 1, "enabled")
        d("global", "dynamic_power_savings_enabled", "Dynamic power savings", "Lets the runtime switch into a low-power profile while the screen is on. Turning it off holds higher clocks at the cost of battery.", 2)
        d("global", "dynamic_power_savings_disable_threshold", "Dynamic saver threshold", "Battery percentage above which dynamic power saving is disabled. Raising it keeps full clocks longer.", 1, "20")
        d("global", "always_finish_activities", "Finish activities on leave", "Destroys each activity as soon as you leave it. Frees RAM immediately on low-memory devices, but apps reload when you return and scroll positions are lost.", 2)
        d("global", "zram_enabled", "ZRAM compressed swap", "Enables compressed RAM swap. Turning it off frees the swap partition but makes low-RAM devices kill apps much more often. Only consider disabling on 8 GB or more.", 3, "1")
        d("global", "fstrim_mandatory_interval", "Mandatory TRIM interval", "Maximum time in milliseconds between mandatory fstrim runs. Keeping TRIM frequent preserves write speed on flash storage.", 1, "86400000")
        d("global", "netstats_enabled", "Network statistics", "Enables per-UID traffic accounting. Turning it off stops periodic counter writes and wakeups, but Settings › Data usage no longer updates.", 2)
        d("global", "force_gpu_rendering", "Force GPU rendering", "Developer option that routes 2D drawing through the GPU. On modern Android the hardware renderer is already the default so this adds a debug path rather than speed.", 1, "0")
        d("global", "debug_layout", "Debug layout bounds", "Developer option that draws layout rectangles on every window. Purely visual; disable to remove the extra draw pass.", 1, "0")
        d("global", "debug_view_attributes", "Debug view attributes", "Developer option that overlays view IDs and bounds. Disable to stop an extra composition layer.", 1, "0")
        d("global", "show_processes", "Process CPU overlay", "Developer option that draws per-process CPU load over the screen. Disable to stop continuous stats polling.", 1, "0")
        d("global", "anr_show_background", "Background ANR dialogs", "When enabled, a background app that stops responding shows a dialog on top of whatever you are doing. Disabling keeps the log but hides the popup.", 1, "0")
        d("global", "show_first_crash_dialog", "First crash dialog", "Controls the dialog shown on an app's first crash. Disabling it leaves the crash in logcat and DropBox without interrupting the foreground app.", 1)
        d("global", "wait_for_debugger", "Wait for debugger", "Blocks app startup until a debugger attaches. Must be off for normal use or apps will hang on a splash screen.", 1, "0")
        d("global", "development_settings_enabled", "Developer options", "Master visibility switch for Developer options. Leaving it on is harmless; the individual toggles underneath are what consume resources.", 1)
        d("global", "package_verifier_enable", "Package verification", "Install-time APK verification. Disabling it speeds up sideloads but weakens a real security check — only change this if you verify APKs yourself.", 3, "1")
        d("global", "verifier_verify_adb_installs", "Verify ADB installs", "Runs the package verifier for APKs installed over ADB. Disabling it removes that round-trip; the same trust caveat applies.", 2)
        d("global", "upload_apk_enable", "Upload unknown APK", "Allows an unknown APK to be uploaded for analysis. Disabling it avoids a network stall during first install.", 2)
        d("global", "private_dns_mode", "Private DNS mode", "DNS-over-TLS setting: 'off', 'automatic' or 'hostname' with private_dns_specifier supplying the host. 'off' avoids TLS handshake work on every network change; 'hostname' adds privacy and blocks trackers.", 2)
        d("global", "private_dns_specifier", "Private DNS host", "The DoT hostname used when private_dns_mode is 'hostname' — for example dns.adguard-dns.com or 1dot1dot1dot1.cloudflare-dns.com.", 2)
        d("global", "captive_portal_mode", "Captive portal detection", "How Android probes for a login portal: 0 disables, 1 warns, 2 disables network access until login. Disabling removes a request after every network change.", 1)
        d("global", "captive_portal_detection_enabled", "Captive portal probe", "Legacy master switch for captive-portal probes. Disabling it avoids a small request and radio wake on each new network.", 1)
        d("global", "network_recommendations_enabled", "Network recommendations", "Lets the platform score and suggest Wi-Fi networks by scanning and reporting. Turning it off removes background scans and uploads.", 1, "0")
        d("global", "network_avoid_bad_wifi", "Avoid bad Wi-Fi", "Allows Android to switch to mobile data when Wi-Fi has no internet. Keep this on unless you rely on a captive network.", 2)
        d("global", "wifi_scan_always_enabled", "Always scan Wi-Fi", "Allows scans even with Wi-Fi off, used by location accuracy. A major source of idle drain; disable unless you need Wi-Fi-based location.", 2, "0")
        d("global", "wifi_wakeup_enabled", "Wi-Fi wakeup", "Wakes the device to rejoin a known, saved network. Disable if you prefer the phone to stay asleep until you unlock it.", 1)
        d("global", "wifi_verbose_logging_enabled", "Verbose Wi-Fi logging", "Developer logging for the Wi-Fi stack. Disable to stop continuous log writes.", 1, "0")
        d("global", "wifi_display_on", "Wi-Fi Display", "Miracast / wireless display transmitter. When off, the device stops advertising and scanning for cast sinks.", 1)
        d("global", "wifi_display_certification_on", "Wi-Fi Display certification", "Debug certification listener for Miracast. Not needed for normal casting.", 1)
        d("global", "wifi_sleep_policy", "Wi-Fi sleep policy", "Legacy policy for when the Wi-Fi chip may sleep: 1 only when plugged in, 2 never. 'Never' lowers latency but costs battery and is ignored on many ROMs.", 2)
        d("global", "mobile_data", "Mobile data", "Master switch for the cellular data connection.", 3)
        d("global", "mobile_data_always_on", "Keep mobile data always on", "Keeps the data connection active even when Wi-Fi is connected. Improves hand-off latency, costs noticeable battery.", 2, "0")
        d("global", "data_saver_mode", "Data Saver", "Restricts background data for apps. Reduces network wakeups but delays sync and notifications.", 2)
        d("global", "ble_scan_always_enabled", "Always scan Bluetooth LE", "Lets apps perform BLE scans in the background for beacons and device discovery. A common source of small but constant drain.", 2)
        d("global", "bluetooth_on", "Bluetooth", "Master switch for the Bluetooth radio. Keeping it off when unused removes scanner and connection work.", 1)
        d("global", "bluetooth_avrcp_version", "Bluetooth AVRCP version", "The AVRCP profile version used for media control metadata. Lower values can fix stuttering or track-info bugs with cheap headsets.", 1)
        d("global", "hdmi_control_enabled", "HDMI-CEC", "HDMI consumer-electronics control. On phones it keeps a CEC listener alive for TV remotes; disabling it removes that work.", 1)
        d("global", "hdmi_control_auto_wakeup_enabled", "HDMI auto wake", "Lets a TV wake the phone through CEC. Usually unwanted on a phone.", 1)
        d("global", "hdmi_control_auto_device_off_enabled", "HDMI auto off", "Lets a TV put the phone to sleep through CEC.", 1)
        d("global", "power_sounds_enabled", "Power connect sounds", "Plays a tone when the charger is connected or disconnected.", 1)
        d("global", "low_battery_sound", "Low-battery sound", "Tone played when the battery reaches a low threshold. The visual warning is separate.", 1)
        d("global", "low_battery_sound_timeout", "Low-battery sound repeat", "Interval in milliseconds before the low-battery tone repeats. Zero disables the repeat.", 1)
        d("global", "charging_sounds_enabled", "Charging sounds", "Charging-related sound events on devices that implement them.", 1)
        d("global", "charging_vibration_enabled", "Charging vibration", "Haptic feedback when charging starts.", 1)
        d("global", "dock_sounds_enabled", "Dock sounds", "Tone played when entering or leaving a dock.", 1)
        d("global", "vibrate_on", "System vibration", "Master switch for non-haptic system vibration such as alerts.", 1)
        d("global", "haptic_feedback_enabled", "Haptic feedback", "System haptics on taps and key presses. Disabling it stops the motor driver on every interaction.", 1)
        d("global", "notification_light_pulse", "Notification LED", "Enables pulse patterns on the notification LED where one exists.", 1)
        d("global", "display_density_forced", "Display density override", "A density override applied through the settings table. Prefer wm density for a reversible override with a verified original.", 2)
        d("global", "ram_expand_size", "RAM expansion (vendor)", "Samsung-style RAM Plus / virtual RAM size. Values are vendor-specific: 0 disables swap-based expansion on many builds, but the range differs by ROM.", 2)

        // ── GLOBAL · UI scales ───────────────────────────────────────────
        d("global", "window_animation_scale", "Window animation scale", "Duration multiplier for activity open/close animations. 0.5 halves them, 0 removes them; 1 is stock.", 1, "0.5")
        d("global", "transition_animation_scale", "Transition animation scale", "Duration multiplier for transitions between activities. 0.5 removes much of the perceived lag without removing feedback.", 1, "0.5")
        d("global", "animator_duration_scale", "Animator duration scale", "Duration multiplier for property animators used throughout the UI and by many apps.", 1, "0.5")
        d("global", "fancy_ime_animations", "Keyboard animations", "Sliding/fading animation when the soft keyboard opens. Disabling it makes the keyboard appear instantly.", 1, "0")

        // ── SECURE ───────────────────────────────────────────────────────
        d("secure", "android_id", "Android ID", "A device-specific 64-bit identifier used by apps for licensing and analytics. It is sensitive: treat it like an identifier, not a tuning knob.", 3, null, true)
        d("secure", "bluetooth_name", "Bluetooth name", "The name broadcast to nearby Bluetooth devices.", 1, null, true)
        d("secure", "bluetooth_address", "Bluetooth MAC address", "The hardware Bluetooth address. On modern Android this is randomised per connection and cannot normally be changed from shell.", 3, null, true)
        d("secure", "default_input_method", "Current keyboard", "The active input method component, for example com.google.android.inputmethod.latin/.LatinIME.", 2)
        d("secure", "enabled_input_methods", "Enabled keyboards", "Colon-separated list of input methods the current user has enabled.", 2)
        d("secure", "sms_default_application", "Default SMS app", "The component that handles SMS and MMS. Changing it can break message delivery if the target is not a full SMS app.", 3)
        d("secure", "location_mode", "Location mode", "Legacy location setting: 0 off, 1 high accuracy, 2 battery saving, 3 device only. Modern Android uses location providers instead.", 2)
        d("secure", "location_providers_allowed", "Location providers", "Comma-separated list of enabled location sources such as gps and network.", 2)
        d("secure", "mock_location", "Mock location", "Allows an app to inject fake GPS positions. Should stay off outside of testing.", 3, "0")
        d("secure", "install_non_market_apps", "Install unknown apps", "Legacy master switch for installing APKs outside the Play Store. Modern Android controls this per app.", 3)
        d("secure", "accessibility_enabled", "Accessibility master", "Master switch for accessibility services. Do not disable if you rely on TalkBack, switch access or other assistive tools.", 3)
        d("secure", "enabled_accessibility_services", "Enabled accessibility services", "Colon-separated accessibility components currently running. Each one receives input and screen events.", 3)
        d("secure", "accessibility_display_daltonizer_enabled", "Colour correction", "Applies a colour-space transform for colour-blind users. Only disable if you do not need it.", 2)
        d("secure", "accessibility_display_inversion_enabled", "Colour inversion", "Inverts display colours. Only disable if you do not rely on it.", 2)
        d("secure", "accessibility_display_magnification_enabled", "Screen magnifier", "Runs a magnification overlay that intercepts gestures and draws an extra layer.", 2)
        d("secure", "accessibility_shortcut_enabled", "Accessibility shortcut", "Arms the volume-key or three-finger shortcut, adding a listener to the input path.", 1)
        d("secure", "accessibility_shortcut_on_lock_screen", "Shortcut on lock screen", "Offers the accessibility shortcut while locked.", 1)
        d("secure", "spell_checker_enabled", "Spell checker", "Binds a spell-checker service to text fields. Disabling it removes CPU work while typing but also removes red underlines.", 1, "0")
        d("secure", "show_ime_with_hard_keyboard", "IME with hardware keyboard", "Shows the soft keyboard even when a physical keyboard is attached. Disabling it avoids a redundant input method process.", 1, "0")
        d("secure", "long_press_timeout", "Long-press timeout", "Milliseconds before a long press fires. Lower values make selections and shortcuts feel faster; too low causes accidental triggers.", 1, "250")
        d("secure", "multi_press_timeout", "Multi-press timeout", "Milliseconds allowed between taps of a double-tap gesture. 250 is a common snappy value.", 1, "250")
        d("secure", "double_tap_to_wake", "Double tap to wake", "Wakes the display from a double tap on the panel. Disables a always-on touch sensor path.", 1)
        d("secure", "wake_gesture_enabled", "Lift to wake / wake gesture", "Uses the accelerometer or proximity sensor to wake the screen when lifted.", 1)
        d("secure", "camera_double_tap_power_gesture_disabled", "Camera power shortcut", "When 1, double-pressing power no longer launches the camera. Reduces accidental camera wakes in a pocket.", 1)
        d("secure", "camera_lift_trigger_enabled", "Camera lift trigger", "Pre-warms the camera when the phone is raised. Disabling it removes a sensor-driven camera service wake.", 1)
        d("secure", "camera_press_twice_trigger_enabled", "Camera double-press trigger", "Second camera shortcut path on some builds.", 1)
        d("secure", "aware_enabled", "Awareness service", "Context-awareness service that samples sensors for smart suggestions. Disabling it removes background sensor wakeups.", 1)
        d("secure", "aware_lock_enabled", "Awareness on lock screen", "Runs awareness sampling while the device is locked.", 1)
        d("secure", "night_display_activated", "Night Light active", "Current state of the blue-light filter. Disabling it removes a colour-matrix composition pass but changes screen warmth.", 1)
        d("secure", "night_display_auto_mode", "Night Light schedule", "Schedule for night display: 0 off, 1 sunset to sunrise, 2 custom.", 1)
        d("secure", "night_display_color_temperature", "Night Light temperature", "Colour temperature in Kelvin for the night filter. Lower values are warmer.", 1)
        d("secure", "doze_enabled", "Doze", "Enables Doze deep idle. Turning it off keeps background work running while the phone is still and increases standby drain.", 2, "1")
        d("secure", "doze_always_on", "Doze on the go", "Allows Doze to engage while the device is moving. Better standby, delayed notifications.", 2)
        d("secure", "doze_whitelist", "Doze exemption list", "Packages allowed to keep wake locks and jobs during Doze.", 2)
        d("secure", "immersive_mode_confirmations", "Immersive mode tutorial", "Shows the confirmation bubble the first time an app hides system bars. Not a functional immersive toggle.", 1)
        d("secure", "skip_first_use_hints", "Skip first-use hints", "Suppresses first-run coach marks and tutorials. Reduces overlay draws after a setup or app update.", 1, "1")
        d("secure", "heads_up_notifications_enabled", "Heads-up notifications", "Shows incoming notifications as floating banners. Disabling them removes a transient overlay but hides alerts while gaming.", 2)
        d("secure", "notification_badging", "Notification badges", "Shows dot badges on app icons. Purely visual.", 1)
        d("secure", "lock_screen_show_notifications", "Notifications on lock screen", "Controls whether notification content is drawn on the lock screen.", 2)
        d("secure", "lock_screen_allow_private_notifications", "Sensitive lock-screen content", "Allows notification content hidden behind a privacy mask to appear on the lock screen.", 3)
        d("secure", "usb_audio_automatic_routing_disabled", "USB audio auto-route", "When 1, plugging in USB audio no longer forces an audio-routing reconfiguration.", 1)
        d("secure", "ui_night_mode", "Dark theme mode", "System UI night mode: 0 no, 1 yes, 2 auto. Changing it re-themes every system window.", 1)
        d("secure", "dev_parental_controls_enabled", "Parental controls", "Master flag for restricted profiles. Do not change unless you manage the device.", 3)
        d("secure", "device_provisioned", "Setup complete", "Marks the device as provisioned. Changing it can trigger setup-wizard behaviour — leave it alone on a working phone.", 3)
        d("secure", "user_setup_complete", "User setup complete", "Marks the current user's setup as finished. Changing it can re-launch the setup wizard.", 3)

        // ── SYSTEM ───────────────────────────────────────────────────────
        d("system", "screen_brightness", "Screen brightness", "Brightness level on the legacy 0–255 scale. Modern Android uses screen_brightness_float; changing this directly can fight the auto-brightness controller.", 2)
        d("system", "screen_brightness_float", "Screen brightness (float)", "Brightness on the 0–1 linear scale used by recent Android versions.", 2)
        d("system", "screen_brightness_mode", "Auto brightness", "1 lets the ambient-light sensor control brightness, 0 fixes it manually. Disabling stops the sensor loop.", 1)
        d("system", "screen_off_timeout", "Screen timeout", "Milliseconds of inactivity before the display turns off. 60000 is one minute — the simplest battery win.", 1, "60000")
        d("system", "accelerometer_rotation", "Auto-rotate", "1 rotates the screen with the accelerometer, 0 locks the current orientation. Disabling stops sensor polling and layout reconfiguration.", 1)
        d("system", "user_rotation", "Current orientation", "The pinned orientation index: 0 portrait, 1 landscape, 2 reverse portrait, 3 reverse landscape.", 1)
        d("system", "font_scale", "Font size scale", "Multiplier for system font size. Changes every text measurement and can reflow apps.", 1)
        d("system", "display_density_forced", "Display density (system)", "Density override stored in the system table. wm density is the safer way to change it because it keeps a reversible original.", 2)
        d("system", "peak_refresh_rate", "Peak refresh rate", "Highest refresh rate the platform may request. Only meaningful on high-refresh panels; raising it costs display power.", 2)
        d("system", "min_refresh_rate", "Minimum refresh rate", "Lowest refresh rate the platform may select. Pinning it high prevents the panel downclocking for static content and is the largest display power cost.", 3)
        d("system", "show_touches", "Show touches", "Developer option that draws a circle at every touch point. Disable to remove a per-touch overlay draw.", 1, "0")
        d("system", "pointer_location", "Pointer location", "Developer option that draws a crosshair and coordinate readout. Disable to stop continuous pointer drawing.", 1, "0")
        d("system", "pointer_speed", "Pointer speed", "Mouse/pointer speed multiplier. Touch input is unaffected on most devices.", 1)
        d("system", "vibrate_when_ringing", "Vibrate on ring", "Drives the motor while an incoming call rings. Notification vibration is controlled separately.", 1)
        d("system", "ringtone", "Phone ringtone", "Content URI of the default ringtone. Changing it affects incoming calls only.", 1)
        d("system", "notification_sound", "Notification sound", "Content URI of the default notification sound.", 1)
        d("system", "alarm_alert", "Alarm sound", "Content URI of the default alarm sound.", 1)
        d("system", "dtmf_tone", "DTMF tones", "Plays touch tones during a call. Disabling stops tone generation on keypress.", 1)
        d("system", "sound_effects_enabled", "Sound effects", "System UI sound effects such as screen taps and charging feedback.", 1)
        d("system", "haptic_feedback_enabled", "System haptics (system)", "Haptic feedback path stored in the system table on some builds; the global key is canonical on others.", 1)
        d("system", "volume_music", "Media volume", "media stream volume index, not a percentage. Changing it is immediate and audible.", 1)
        d("system", "volume_ring", "Ringer volume", "ring stream volume index.", 1)
        d("system", "volume_notification", "Notification volume", "notification stream volume index.", 1)
        d("system", "volume_alarm", "Alarm volume", "alarm stream volume index.", 1)
        d("system", "volume_system", "System volume", "system stream volume index.", 1)
        d("system", "dim_screen", "Dim wallpaper when sleeping", "Dims the screen shortly before it turns off. Minor power and visual effect.", 1)
        d("system", "time_12_24", "Clock format", "12 or 24 hour clock format for system UI.", 1)
        d("system", "date_format", "Date format", "Date pattern used in system UI — for example MMM d, yyyy.", 1)
        d("system", "battery_light_enabled", "Battery notification light", "Animates the notification LED while charging, where a LED exists.", 1)
        d("system", "button_brightness", " capacitive key backlight", "Backlight level for capacitive navigation keys. 0 turns it off.", 1)
        d("system", "keyboard_brightness", "Keyboard backlight", "Backlight level for an attached physical keyboard.", 1)
        d("system", "lock_screen_lock_after_timeout", "Auto-lock delay", "Milliseconds after the screen turns off before the lock screen requires authentication. Shorter is more secure.", 2)
        d("system", "screen_battery_percentage", "Battery percentage", "Shows the numeric battery level in system UI where supported.", 1)
    }

    private val topics = linkedMapOf(
        "wifi" to "Wi-Fi connectivity", "bluetooth" to "Bluetooth", "bt_" to "Bluetooth",
        "network" to "network selection", "mobile" to "mobile data", "data" to "data usage",
        "dns" to "DNS resolution", "captive" to "captive-portal detection",
        "location" to "location providers", "gps" to "GPS", "nfc" to "NFC",
        "audio" to "audio routing", "sound" to "sound output", "ring" to "ringer",
        "volume" to "volume levels", "vibrate" to "vibration", "haptic" to "haptics",
        "display" to "display output", "screen" to "screen behaviour", "brightness" to "brightness",
        "refresh" to "refresh rate", "animation" to "animation speed", "anim" to "animation speed",
        "touch" to "touch input", "pointer" to "pointer input", "input" to "input handling",
        "keyboard" to "keyboard", "ime" to "input method", "spell" to "spell checking",
        "notification" to "notifications", "notif" to "notifications", "heads" to "notification banners",
        "lock" to "lock screen", "doze" to "Doze idle", "power" to "power management",
        "battery" to "battery management", "thermal" to "thermal management",
        "app" to "application management", "package" to "package management",
        "service" to "background services", "process" to "process management",
        "accessibility" to "accessibility", "a11y" to "accessibility",
        "camera" to "camera", "dream" to "screensaver", "ambient" to "ambient display",
        "aod" to "always-on display", "wallpaper" to "wallpaper", "theme" to "theming",
        "font" to "typography", "density" to "display density", "resolution" to "screen resolution",
        "autofill" to "autofill", "backup" to "backups", "sync" to "account sync",
        "carrier" to "carrier configuration", "sim" to "SIM configuration",
        "sms" to "messaging", "call" to "telephony", "voip" to "voice calls",
        "policy" to "device policy", "admin" to "device administration",
        "developer" to "developer options", "debug" to "debug logging",
        "log" to "logging", "trace" to "tracing", "gpu" to "GPU rendering",
        "render" to "rendering", "hotword" to "voice hotword", "assistant" to "assistant",
        "privacy" to "privacy controls", "security" to "security policy"
    )

    private val risky = listOf("password", "pin", "secret", "token", "key", "address", "id", "cert", "root", "secure")

    fun describe(ns: String, key: String, value: String): DbEntry {
        val id = "$ns/$key"
        val known = docs[id]
        if (known != null) {
            return DbEntry(ns, key, value, DbKind.CURATED, known.title, known.detail,
                known.risk, known.suggest, known.sensitive)
        }
        val lower = key.lowercase()
        val hits = topics.filter { lower.contains(it.key) }.map { it.value }.distinct().take(3)
        val words = lower.split('_').filter { it.length > 1 && it !in setOf("enabled", "disable", "enable", "mode", "value", "on", "off", "setting", "settings") }
        val readable = words.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
            .ifBlank { key.replace('_', ' ') }
        val risk = when {
            risky.any { lower.contains(it) } -> 3
            hits.isNotEmpty() -> 2
            else -> 1
        }
        if (hits.isEmpty()) {
            return DbEntry(
                ns, key, value, DbKind.UNKNOWN, readable,
                "No curated description is available for this key. It is stored in the $ns table with the raw value shown here. VANTA will not guess what it does: changing an undocumented key can have effects this app cannot predict. Snapshot the table first and change one key at a time.",
                risk
            )
        }
        return DbEntry(
            ns, key, value, DbKind.INFERRED, readable,
            "VANTA has no verified description for this exact key. Its name suggests a connection to ${hits.joinToString(", ")}. That is an inference from the key name only, not a documented behaviour. The value is shown verbatim; snapshot before editing and verify the result on your device.",
            risk
        )
    }
}

/** Reads and writes the three real Android settings tables through Shizuku/root. */
class SettingsDb(private val store: Store) {

    private val nsList = listOf("system", "secure", "global")

    suspend fun scan(): DbScan = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext DbScan(emptyList(), emptyMap(), "No privileged shell. Start Shizuku or grant root.")
        }
        val script = buildString {
            nsList.forEach { ns ->
                append("echo __VANTA_${ns.uppercase()}__\n")
                append("settings list $ns\n")
            }
        }
        val res = Shell.exec(script, 60_000)
        if (!res.ok && res.out.isBlank()) {
            return@withContext DbScan(emptyList(), emptyMap(), res.text.ifBlank { "settings list failed" })
        }
        val buckets = HashMap<String, MutableList<DbEntry>>()
        nsList.forEach { buckets[it] = mutableListOf() }
        var current: String? = null
        res.out.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            val marker = nsList.firstOrNull { line == "__VANTA_${it.uppercase()}__" }
            if (marker != null) {
                current = marker
                return@forEach
            }
            val ns = current ?: return@forEach
            val i = line.indexOf('=')
            if (i < 1 || line.startsWith("__VANTA_")) return@forEach
            val key = line.substring(0, i).trim()
            if (key.isEmpty() || key.any { it.isWhitespace() }) return@forEach
            val value = line.substring(i + 1)
            buckets[ns]!! += DbCatalog.describe(ns, key, value)
        }
        val entries = nsList.flatMap { buckets[it]!! }
        DbScan(entries, nsList.associateWith { buckets[it]!!.size }, null)
    }

    /** Write one value and read it back. If the ROM ignored the write, restore the old value. */
    suspend fun put(ns: String, key: String, value: String): DbChange = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) {
            return@withContext DbChange(ns, key, null, value, false)
        }
        val before = Shell.exec("settings get $ns $key", 10_000).text.trim()
            .takeIf { it.isNotEmpty() && it != "null" }
        val cmd = "settings put $ns $key ${Shell.q(value)}"
        val write = Shell.exec(cmd, 20_000)
        if (!write.ok) {
            val msg = write.text.ifBlank { "exit ${write.code}" }
            store.addLog("DB put $ns/$key rejected: $msg", false)
            return@withContext DbChange(ns, key, before, value, false)
        }
        delay(150)
        val after = Shell.exec("settings get $ns $key", 10_000).text.trim()
        val expected = normalize(value)
        val verified = normalize(after) == expected
        if (!verified) {
            restoreOne(ns, key, before)
            store.addLog("DB put $ns/$key not honoured; original restored", false)
        } else {
            store.addLog("DB put $ns/$key = $value (verified)", true)
        }
        DbChange(ns, key, before, after.takeIf { it.isNotEmpty() && it != "null" }, verified)
    }

    /** Delete a key, restoring it if the ROM refuses. */
    suspend fun delete(ns: String, key: String): DbChange = withContext(Dispatchers.IO) {
        if (Shell.refresh() == ShellMode.NONE) return@withContext DbChange(ns, key, null, null, false)
        val before = Shell.exec("settings get $ns $key", 10_000).text.trim()
            .takeIf { it.isNotEmpty() && it != "null" }
        val write = Shell.exec("settings delete $ns $key", 20_000)
        if (!write.ok) {
            store.addLog("DB delete $ns/$key rejected: ${write.text}", false)
            return@withContext DbChange(ns, key, before, null, false)
        }
        delay(150)
        val after = Shell.exec("settings get $ns $key", 10_000).text.trim()
        val verified = after.isEmpty() || after == "null"
        if (!verified) {
            restoreOne(ns, key, before)
            store.addLog("DB delete $ns/$key not honoured; original restored", false)
        } else {
            store.addLog("DB delete $ns/$key (verified)", true)
        }
        DbChange(ns, key, before, null, verified)
    }

    private suspend fun restoreOne(ns: String, key: String, before: String?) {
        val cmd = if (before == null) "settings delete $ns $key"
                  else "settings put $ns $key ${Shell.q(before)}"
        Shell.exec(cmd, 20_000)
    }

    fun saveSnapshot(label: String, entries: List<DbEntry>): DbSnapshotMeta {
        val id = "db_${System.currentTimeMillis()}"
        store.saveDbSnapshot(id, label, System.currentTimeMillis(), serialize(entries))
        return DbSnapshotMeta(id, label, System.currentTimeMillis(), entries.size)
    }

    fun snapshots(): List<DbSnapshotMeta> = store.dbSnapshots()

    fun snapshotEntries(id: String): List<DbEntry> =
        store.dbSnapshot(id)?.let { deserialize(it) } ?: emptyList()

    fun deleteSnapshot(id: String) = store.deleteDbSnapshot(id)

    /** Restore a full snapshot: re-put every old key, delete keys that were absent. */
    suspend fun restoreSnapshot(id: String): DbChange = withContext(Dispatchers.IO) {
        val old = snapshotEntries(id)
        if (old.isEmpty()) return@withContext DbChange("global", "", null, null, false)
        if (Shell.refresh() == ShellMode.NONE) return@withContext DbChange("global", "", null, null, false)
        val current = scan()
        val wanted = old.associateBy { it.id }
        val have = current.entries.associateBy { it.id }
        var failures = 0
        for (entry in old) {
            val now = have[entry.id]?.value
            if (now == entry.value) continue
            val res = put(entry.ns, entry.key, entry.value)
            if (!res.verified) failures++
        }
        for (entry in current.entries) {
            if (entry.id !in wanted) {
                val res = delete(entry.ns, entry.key)
                if (!res.verified) failures++
            }
        }
        store.addLog("DB snapshot restored: ${old.size} keys, $failures failures", failures == 0)
        DbChange("global", "snapshot", null, "${old.size} keys", failures == 0)
    }

    private fun serialize(entries: List<DbEntry>): String {
        val sb = StringBuilder()
        entries.forEach { e ->
            sb.append(e.ns).append('\u0001').append(e.key).append('\u0001')
                .append(e.value.replace("\n", "\\n")).append('\n')
        }
        return sb.toString()
    }

    private fun deserialize(text: String): List<DbEntry> = text.lineSequence().mapNotNull { line ->
        val p = line.split('\u0001', limit = 3)
        if (p.size != 3) return@mapNotNull null
        DbCatalog.describe(p[0], p[1], p[2].replace("\\n", "\n"))
    }.toList()

    private fun normalize(v: String): String = v.trim().trim('\'', '"').let {
        when (it.lowercase()) { "true" -> "1"; "false" -> "0"; "" -> "null"; else -> it }
    }

    companion object {
        @Volatile
        private var instance: SettingsDb? = null
        fun get(store: Store): SettingsDb = instance ?: synchronized(this) {
            instance ?: SettingsDb(store).also { instance = it }
        }
    }
}
