package dev.vanta.tuner.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Pending(
    val kind: String,
    val ids: List<String>,
    val deadline: Long,
    val label: String
) {
    fun secondsLeft(): Long = ((deadline - System.currentTimeMillis()) / 1000L).coerceAtLeast(0)
}

data class LogEntry(val time: Long, val text: String, val ok: Boolean)

class Store private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("vanta_store", Context.MODE_PRIVATE)

    var guardSeconds: Int
        get() = prefs.getInt("guard_seconds", 15).coerceIn(5, 120)
        set(v) = prefs.edit().putInt("guard_seconds", v.coerceIn(5, 120)).apply()

    var paper: Boolean
        get() = prefs.getBoolean("paper", false)
        set(v) = prefs.edit().putBoolean("paper", v).apply()

    var haptics: Boolean
        get() = prefs.getBoolean("haptics", true)
        set(v) = prefs.edit().putBoolean("haptics", v).apply()

    var showTechnical: Boolean
        get() = prefs.getBoolean("technical", false)
        set(v) = prefs.edit().putBoolean("technical", v).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_update_check", 0L)
        set(v) = prefs.edit().putLong("last_update_check", v).apply()

    var updateDismissedTag: String?
        get() = prefs.getString("update_dismissed_tag", null)
        set(v) = prefs.edit().putString("update_dismissed_tag", v).apply()

    var onboarded: Boolean
        get() = prefs.getBoolean("onboarded", false)
        set(v) = prefs.edit().putBoolean("onboarded", v).apply()

    var hudEnabled: Boolean
        get() = prefs.getBoolean("hud_enabled", false)
        set(v) = prefs.edit().putBoolean("hud_enabled", v).apply()

    fun tweakState(id: String): String? = prefs.getString("state_$id", null)
    fun setTweakState(id: String, state: String) = prefs.edit().putString("state_$id", state).apply()

    fun saveOriginals(id: String, values: Map<String, String?>) {
        val o = JSONObject()
        values.forEach { (k, v) -> o.put(k, v ?: JSONObject.NULL) }
        prefs.edit().putString("orig_$id", o.toString()).apply()
    }

    fun originals(id: String): Map<String, String?> {
        val raw = prefs.getString("orig_$id", null) ?: return emptyMap()
        return runCatching {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { key ->
                if (o.isNull(key)) null else o.optString(key)
            }
        }.getOrDefault(emptyMap())
    }

    fun clearOriginals(id: String) = prefs.edit().remove("orig_$id").apply()

    fun activeIds(): Set<String> =
        prefs.all.entries.filter { it.key.startsWith("state_") && it.value == "ON" }
            .map { it.key.removePrefix("state_") }.toSet()

    fun allStates(): Map<String, String> =
        prefs.all.entries.filter { it.key.startsWith("state_") }
            .associate { it.key.removePrefix("state_") to (it.value as? String ?: "OFF") }

    fun setPending(p: Pending) {
        val o = JSONObject()
            .put("kind", p.kind)
            .put("ids", JSONArray(p.ids))
            .put("deadline", p.deadline)
            .put("label", p.label)
        prefs.edit().putString("pending", o.toString()).apply()
    }

    fun pending(): Pending? {
        val raw = prefs.getString("pending", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val arr = o.optJSONArray("ids") ?: JSONArray()
            val ids = (0 until arr.length()).map { arr.getString(it) }
            Pending(
                kind = o.optString("kind", "tweaks"),
                ids = ids,
                deadline = o.optLong("deadline", 0L),
                label = o.optString("label", "Pending change")
            )
        }.getOrNull()
    }

    fun clearPending() = prefs.edit().remove("pending").apply()

    fun addLog(text: String, ok: Boolean) {
        val arr = runCatching { JSONArray(prefs.getString("log", "[]")) }.getOrElse { JSONArray() }
        val entry = JSONObject()
            .put("t", System.currentTimeMillis())
            .put("x", text.take(500))
            .put("ok", ok)
        val next = JSONArray()
        next.put(entry)
        for (i in 0 until minOf(arr.length(), 120)) next.put(arr.get(i))
        prefs.edit().putString("log", next.toString()).apply()
    }

    fun logs(): List<LogEntry> {
        val arr = runCatching { JSONArray(prefs.getString("log", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            LogEntry(o.optLong("t"), o.optString("x"), o.optBoolean("ok", true))
        }
    }

    fun clearLogs() = prefs.edit().remove("log").apply()

    var lastRefreshPeak: String?
        get() = prefs.getString("refresh_peak", null)
        set(v) = prefs.edit().putString("refresh_peak", v).apply()

    var lastRefreshMin: String?
        get() = prefs.getString("refresh_min", null)
        set(v) = prefs.edit().putString("refresh_min", v).apply()

    var lastRefreshMode: Int
        get() = prefs.getInt("refresh_mode", -1)
        set(v) = prefs.edit().putInt("refresh_mode", v).apply()

    fun hasDisplaySnapshot(): Boolean = prefs.getBoolean("display_snapshot", false)

    fun saveDisplaySnapshot(size: String?, density: Int?) {
        prefs.edit()
            .putBoolean("display_snapshot", true)
            .putString("display_prev_size", size)
            .putInt("display_prev_density", density ?: -1)
            .apply()
    }

    fun displaySnapshot(): Pair<String?, Int?>? {
        if (!prefs.getBoolean("display_snapshot", false)) return null
        val density = prefs.getInt("display_prev_density", -1)
        return prefs.getString("display_prev_size", null) to density.takeIf { it > 0 }
    }

    fun clearDisplaySnapshot() {
        prefs.edit()
            .remove("display_snapshot")
            .remove("display_prev_size")
            .remove("display_prev_density")
            .apply()
    }

    // ---------- per-app game configs ----------

    fun gameConfig(pkg: String): AppGameConfig? {
        val raw = prefs.getString("game_cfg_$pkg", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val ex = JSONObject(o.optString("extras", "{}"))
            AppGameConfig(
                pkg = o.optString("pkg", pkg),
                label = o.optString("label", pkg),
                downscale = o.optDouble("downscale", 1.0).toFloat(),
                fps = o.optInt("fps", 0),
                mode = o.optInt("mode", 0),
                backend = o.optString("backend", "native"),
                angle = o.optBoolean("angle", false),
                extras = ex.keys().asSequence().associateWith { ex.optString(it) }
            )
        }.getOrNull()
    }

    fun saveGameConfig(cfg: AppGameConfig) {
        val o = JSONObject()
            .put("pkg", cfg.pkg)
            .put("label", cfg.label)
            .put("downscale", cfg.downscale.toDouble())
            .put("fps", cfg.fps)
            .put("mode", cfg.mode)
            .put("backend", cfg.backend)
            .put("angle", cfg.angle)
            .put("extras", JSONObject(cfg.extras))
        prefs.edit().putString("game_cfg_${cfg.pkg}", o.toString()).apply()
    }

    fun gameConfigs(): List<AppGameConfig> =
        prefs.all.entries.filter { it.key.startsWith("game_cfg_") && it.value is String }
            .mapNotNull { gameConfig(it.key.removePrefix("game_cfg_")) }

    fun deleteGameConfig(pkg: String) = prefs.edit().remove("game_cfg_$pkg").apply()

    fun commandMode(): String = prefs.getString("game_cmd_mode", "DEFAULT") ?: "DEFAULT"
    fun commandMode(mode: String) = prefs.edit().putString("game_cmd_mode", mode).apply()

    /** Package whose Custom Mode downscale should be automatically restored while the guard runs. */
    var gameGuardPackage: String?
        get() = prefs.getString("game_scale_guard_package", null)
        set(value) {
            val edit = prefs.edit()
            if (value.isNullOrBlank()) edit.remove("game_scale_guard_package")
            else edit.putString("game_scale_guard_package", value)
            edit.apply()
        }

    // ---------- settings database snapshots ----------

    fun saveDbSnapshot(id: String, label: String, time: Long, data: String) {
        val arr = runCatching { JSONArray(prefs.getString("db_snapshots", "[]")) }.getOrElse { JSONArray() }
        val next = JSONArray()
        next.put(JSONObject().put("id", id).put("label", label).put("time", time).put("data", data))
        for (i in 0 until minOf(arr.length(), 3)) next.put(arr.get(i))
        prefs.edit().putString("db_snapshots", next.toString()).apply()
    }

    fun dbSnapshots(): List<DbSnapshotMeta> {
        val arr = runCatching { JSONArray(prefs.getString("db_snapshots", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            DbSnapshotMeta(
                id = o.optString("id"),
                label = o.optString("label"),
                time = o.optLong("time"),
                count = o.optString("data").lineSequence().count()
            )
        }
    }

    fun dbSnapshot(id: String): String? {
        val arr = runCatching { JSONArray(prefs.getString("db_snapshots", "[]")) }.getOrElse { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) return o.optString("data")
        }
        return null
    }

    fun deleteDbSnapshot(id: String) {
        val arr = runCatching { JSONArray(prefs.getString("db_snapshots", "[]")) }.getOrElse { JSONArray() }
        val next = JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") != id) next.put(o)
        }
        prefs.edit().putString("db_snapshots", next.toString()).apply()
    }

    fun export(): String {
        val o = JSONObject()
        o.put("schema", 1)
        o.put("app", "VANTA")
        o.put("exported", System.currentTimeMillis())
        o.put("states", JSONObject(allStates()))
        val orig = JSONObject()
        prefs.all.forEach { (k, v) ->
            if (k.startsWith("orig_") && v is String) runCatching { orig.put(k.removePrefix("orig_"), JSONObject(v)) }
        }
        o.put("originals", orig)
        return o.toString(2)
    }

    companion object {
        @Volatile
        private var instance: Store? = null

        fun get(context: Context): Store =
            instance ?: synchronized(this) {
                instance ?: Store(context).also { instance = it }
            }
    }
}
