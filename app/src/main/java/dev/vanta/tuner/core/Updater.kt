package dev.vanta.tuner.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class UpdateInfo(
    val tag: String,
    val version: String,
    val assetName: String,
    val url: String,
    val body: String,
    val size: Long,
    val sha256: String?
) {
    val displayVersion: String get() = version.ifBlank { tag.removePrefix("v") }
}

/**
 * Opt-in GitHub Releases updater. It does two network operations: read the
 * latest release JSON and download the signed APK. No device data is sent.
 */
object Updater {
    private const val API = "https://api.github.com/repos/fleurdeur/Vanta/releases/latest"

    suspend fun check(current: String): UpdateInfo? = withContext(Dispatchers.IO) {
        val conn = URL(API).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 12_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "VANTA-UPDATER")
        val text = conn.inputStream.bufferedReader().use { it.readText() }
        val json = JSONObject(text)
        val tag = json.optString("tag_name", "")
        val latest = tag.removePrefix("v")
        if (!newer(latest, current)) return@withContext null
        val assets = json.optJSONArray("assets")
        var assetName = ""
        var url = ""
        var size = 0L
        if (assets != null) for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name", "")
            if (name.endsWith(".apk", true)) {
                assetName = name
                url = a.optString("browser_download_url", "")
                size = a.optLong("size", 0L)
                break
            }
        }
        if (url.isBlank()) return@withContext null
        val body = json.optString("body", "")
        val sha = Regex("(?i)SHA-256\\s*:?\\s*\\n?\\s*([a-fA-F0-9]{64})")
            .find(body)?.groupValues?.get(1)?.lowercase()
        UpdateInfo(tag, latest, assetName, url, body, size, sha)
    }

    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "updates").apply { mkdirs() }
        val target = File(dir, info.assetName.ifBlank { "VANTA-${info.tag}.apk" })
        if (target.exists()) target.delete()
        val conn = URL(info.url).openConnection() as HttpURLConnection
        conn.requestMethod = "GET"
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "VANTA-UPDATER")
        conn.inputStream.use { input ->
            FileOutputStream(target).use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                    val known = if (info.size > 0) info.size else total + 1
                    onProgress((total.toFloat() / known).coerceIn(0f, 1f))
                }
                out.flush()
            }
        }
        if (info.sha256 != null) {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(target.readBytes()).joinToString("") { "%02x".format(it) }
            if (hash != info.sha256) {
                target.delete()
                throw IllegalStateException("Downloaded APK failed the published SHA-256 check.")
            }
        }
        target
    }

    fun installIntent(context: Context, file: File): Intent? {
        if (!file.exists()) return null
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
        }
    }

    /** Removes stale downloads. Called on launch and after the installer is opened. */
    fun purge(context: Context) {
        runCatching {
            val dir = File(context.filesDir, "updates")
            val cutoff = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
            dir.listFiles()?.forEach { f ->
                if (f.isFile && (f.lastModified() < cutoff || f.name.endsWith(".apk"))) f.delete()
            }
        }
    }

    /** Semantic version comparison; returns true when [candidate] is newer than [current]. */
    fun newer(candidate: String, current: String): Boolean {
        fun parse(v: String) = Regex("\\d+").findAll(v).map { it.value.toIntOrNull() ?: 0 }.toList()
        val a = parse(candidate)
        val b = parse(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }
}
