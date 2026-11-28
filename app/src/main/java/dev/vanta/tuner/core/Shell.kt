package dev.vanta.tuner.core

import android.content.pm.PackageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.lang.reflect.Method
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

enum class ShellMode(val label: String) {
    SHIZUKU("SHIZUKU"),
    ROOT("ROOT"),
    NONE("READ-ONLY")
}

data class ShellResult(val code: Int, val out: String, val err: String) {
    val ok: Boolean get() = code == 0
    val text: String get() = out.trim().ifEmpty { err.trim() }
}

/**
 * Every privileged command in VANTA goes through here. No command is ever
 * assembled from free-form user input except the terminal, which is clearly
 * marked and never used by tweak definitions.
 */
object Shell {
    @Volatile
    var mode: ShellMode = ShellMode.NONE
        private set

    @Volatile
    private var rootCache: Boolean? = null

    @Volatile
    private var newProcessMethod: Method? = null

    /**
     * Shizuku 13 hides [Shizuku.newProcess] from the public API surface but the
     * method still exists in the API jar. Reflection keeps VANTA compatible with
     * both the Play and standalone builds of Shizuku. A ProGuard keep rule
     * protects the method name in release builds.
     */
    private fun shizukuProcess(cmd: Array<String>): Process {
        val method = newProcessMethod ?: runCatching {
            Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }.getOrThrow().also { newProcessMethod = it }
        return method.invoke(null, cmd, null, null) as Process
    }

    fun shizukuAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun shizukuGranted(): Boolean = shizukuAlive() && runCatching {
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun requestShizuku(): Boolean = runCatching {
        if (!shizukuAlive()) return false
        Shizuku.requestPermission(1001)
        true
    }.getOrDefault(false)

    fun refresh(): ShellMode {
        mode = when {
            shizukuGranted() -> ShellMode.SHIZUKU
            rootCache == true -> ShellMode.ROOT
            else -> ShellMode.NONE
        }
        return mode
    }

    suspend fun detect(): ShellMode = withContext(Dispatchers.IO) {
        if (shizukuGranted()) {
            mode = ShellMode.SHIZUKU
            return@withContext mode
        }
        if (rootCache == null) rootCache = probeRoot()
        mode = if (rootCache == true) ShellMode.ROOT else ShellMode.NONE
        mode
    }

    private fun probeRoot(): Boolean = runCatching {
        val p = Runtime.getRuntime().exec(arrayOf("su", "-c", "id"))
        val done = p.waitFor(3500, TimeUnit.MILLISECONDS)
        if (!done) {
            p.destroy()
            return false
        }
        p.inputStream.bufferedReader().readText().contains("uid=0")
    }.getOrDefault(false)

    fun q(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    suspend fun exec(cmd: String, timeoutMs: Long = 25_000): ShellResult =
        withContext(Dispatchers.IO) { run(cmd, timeoutMs, null) }

    suspend fun execStream(
        cmd: String,
        timeoutMs: Long = 120_000,
        onLine: suspend (String) -> Unit
    ): ShellResult = withContext(Dispatchers.IO) { run(cmd, timeoutMs, onLine) }

    private suspend fun run(
        cmd: String,
        timeoutMs: Long,
        onLine: (suspend (String) -> Unit)?
    ): ShellResult {
        val active = refresh()
        if (active == ShellMode.NONE) {
            return ShellResult(-1, "", "No privileged shell. Start Shizuku or grant root.")
        }
        var process: Process? = null
        return try {
            val full = "$cmd 2>&1"
            val p = when (active) {
                ShellMode.SHIZUKU -> shizukuProcess(arrayOf("sh", "-c", full))
                ShellMode.ROOT -> Runtime.getRuntime().exec(arrayOf("su", "-c", full))
                ShellMode.NONE -> return ShellResult(-1, "", "No shell")
            }
            process = p
            val out = StringBuilder()
            val queue = LinkedBlockingQueue<String>()
            val readerDone = AtomicBoolean(false)
            val reader = thread(name = "vanta-shell-reader", isDaemon = true) {
                try {
                    p.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { queue.put(it) }
                    }
                } catch (_: Throwable) {
                    // The process may be destroyed on timeout; the queue simply ends.
                } finally {
                    readerDone.set(true)
                }
            }
            val deadline = System.currentTimeMillis() + timeoutMs
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) {
                    p.destroy()
                    reader.interrupt()
                    return ShellResult(124, out.toString(), "Timed out after ${timeoutMs / 1000}s")
                }
                val line = queue.poll(minOf(remaining, 200L), TimeUnit.MILLISECONDS)
                if (line == null) {
                    if (readerDone.get() && queue.isEmpty()) break
                    // A child process may keep the pipe open after the shell exits.
                    if (!p.isAlive && queue.isEmpty()) {
                        Thread.sleep(40)
                        if (queue.isEmpty()) break
                    }
                    continue
                }
                out.append(line).append('\n')
                if (out.length > 300_000) {
                    p.destroy()
                    reader.interrupt()
                    return ShellResult(124, out.toString(), "Output limit reached")
                }
                onLine?.invoke(line)
            }
            val finished = p.waitFor(1500, TimeUnit.MILLISECONDS)
            if (!finished) {
                p.destroy()
                ShellResult(124, out.toString(), "Timed out")
            } else {
                ShellResult(p.exitValue(), out.toString(), "")
            }
        } catch (t: Throwable) {
            runCatching { process?.destroy() }
            ShellResult(-1, "", t.message ?: t.javaClass.simpleName)
        }
    }

    fun logCommand(cmd: String): String =
        if (cmd.length > 160) cmd.take(157) + "..." else cmd
}
