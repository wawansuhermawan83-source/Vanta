package com.wawan.quickeditx

import android.os.Process
import androidx.annotation.Keep
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Runs inside the Shizuku UserService process (normally UID 2000 when Shizuku
 * is started by Wireless debugging). File access is still subject to Android
 * DAC and SELinux; this service intentionally does not try to bypass them.
 */
@Keep
class QuickEditXUserService : IRemoteFileService.Stub() {

    override fun readText(path: String): String {
        val target = checkedTarget(path)
        if (!target.canRead()) {
            throw SecurityException("Shell UID cannot read this file. Check file owner and mode bits.")
        }
        if (target.length() > MAX_TEXT_BYTES) {
            throw IOException("File is larger than the editor limit of 4 MiB.")
        }
        return target.readText(StandardCharsets.UTF_8)
    }

    override fun writeText(path: String, content: String): Boolean {
        val target = checkedTarget(path)
        if (target.length() > MAX_TEXT_BYTES) {
            throw IOException("Target file is larger than the editor limit of 4 MiB.")
        }
        if (!target.canRead()) {
            throw SecurityException("Shell UID cannot create a backup because the original file is unreadable.")
        }
        if (!target.canWrite()) {
            throw SecurityException("Shell UID cannot write this file. Android file permissions are enforced.")
        }
        val newBytes = content.toByteArray(StandardCharsets.UTF_8)
        if (newBytes.size > MAX_TEXT_BYTES) {
            throw IOException("Text is larger than the editor limit of 4 MiB.")
        }

        val backup = File(target.parentFile, target.name + ".quickeditx.bak")
        val original = target.readBytes()
        if (!backup.exists()) {
            // writeBytes also creates a valid zero-byte backup for an empty original file.
            backup.writeBytes(original)
        }

        try {
            FileOutputStream(target, false).use { output ->
                output.write(newBytes)
                output.fd.sync()
            }
            return true
        } catch (error: Throwable) {
            runCatching {
                FileOutputStream(target, false).use { output ->
                    output.write(original)
                    output.fd.sync()
                }
            }
            throw IOException("Save failed. The original content was restored when possible.", error)
        }
    }

    override fun getServiceUid(): Int = Process.myUid()

    override fun destroy() {
        System.exit(0)
    }

    private fun checkedTarget(path: String): File {
        if (path.isBlank()) throw IllegalArgumentException("File path is empty.")
        if (path.startsWith("content://")) throw IllegalArgumentException("Use Android document picker for content URIs.")
        val target = File(path).canonicalFile
        if (!target.exists() || !target.isFile) throw IOException("File does not exist or is not a regular file.")
        return target
    }

    companion object {
        private const val MAX_TEXT_BYTES = 4 * 1024 * 1024L
    }
}
