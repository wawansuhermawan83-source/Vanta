package com.wawan.quickeditx

import android.os.Process
import android.system.Os
import androidx.annotation.Keep
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Runs as Shizuku's shell UserService (UID 2000 on Wireless debugging).
 * It never escalates UID or bypasses SELinux. The PUBG replacement feature
 * relies only on permissions actually granted on the target directory.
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
            throw SecurityException("Shell UID cannot create a content backup because the original file is unreadable.")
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
        if (!backup.exists()) backup.writeBytes(original)

        try {
            FileOutputStream(target, false).use { output ->
                output.write(newBytes)
                output.fd.sync()
            }
            return target.readBytes().contentEquals(newBytes)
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

    /**
     * Tests the exact parent directory without reading or modifying UserCustom.ini.
     * The temporary probe is created, written, renamed, read back, and deleted.
     */
    override fun diagnoseParentWrite(path: String): String {
        val target = checkedPubgTarget(path)
        val parent = target.parentFile ?: throw IOException("Target parent directory is missing.")
        val dirStat = Os.stat(parent.absolutePath)
        val processGroups = runCatching {
            File("/proc/self/status").useLines { lines ->
                lines.firstOrNull { it.startsWith("Groups:") }?.substringAfter("Groups:")?.trim()
                    ?: "unavailable"
            }
        }.getOrDefault("unavailable")
        val mode = String.format("%04o", dirStat.st_mode and 0x1FF)
        val prefix = "Shell uid=${Os.getuid()}, gid=${Os.getgid()}, groups=[${processGroups}]; " +
            "directory uid=${dirStat.st_uid}, gid=${dirStat.st_gid}, mode=$mode. "

        val probe = File(parent, ".quickeditx-probe-${Process.myPid()}-${System.nanoTime()}")
        val renamed = File(parent, probe.name + ".renamed")
        try {
            FileOutputStream(probe, false).use { output ->
                output.write(PROBE_CONTENT)
                output.fd.sync()
            }
            val probeStat = Os.stat(probe.absolutePath)
            val probeMode = String.format("%04o", probeStat.st_mode and 0x1FF)
            if (probeStat.st_uid != dirStat.st_uid) {
                throw IOException(
                    "A new file is owned by uid ${probeStat.st_uid}, not PUBG directory uid ${dirStat.st_uid}; replacement is not safe."
                )
            }
            if (probeStat.st_gid != dirStat.st_gid) {
                throw IOException(
                    "A new file uses gid ${probeStat.st_gid}, not PUBG directory gid ${dirStat.st_gid}; replacement is not safe."
                )
            }
            Os.rename(probe.absolutePath, renamed.absolutePath)
            Os.rename(renamed.absolutePath, probe.absolutePath)
            val verified = probe.readBytes().contentEquals(PROBE_CONTENT)
            if (!verified) throw IOException("Temporary probe read-back verification failed.")
            if (!probe.delete()) throw IOException("Probe succeeded but the temporary file could not be deleted.")
            return prefix +
                "Probe file uid=${probeStat.st_uid}, gid=${probeStat.st_gid}, mode=$probeMode. " +
                "PASS: directory create/write/rename/delete and PUBG owner/group inheritance are allowed."
        } catch (error: Throwable) {
            runCatching { probe.delete() }
            runCatching { renamed.delete() }
            throw IOException(prefix + "FAIL: directory operation was denied: " +
                (error.message ?: error.javaClass.simpleName), error)
        }
    }

    /**
     * Replaces only the known PUBG UserCustom.ini path. It does not read the locked
     * original: it renames it intact to a timestamped backup, then installs new
     * editor content as a group-readable/writable file. If any step fails, it
     * attempts to put the original name back.
     */
    override fun replaceLockedFile(path: String, content: String): String {
        val target = checkedPubgTarget(path)
        val parent = target.parentFile ?: throw IOException("Target parent directory is missing.")
        if (content.isEmpty()) throw IllegalArgumentException("Editor content is empty. Paste or write the INI content first.")
        val newBytes = content.toByteArray(StandardCharsets.UTF_8)
        if (newBytes.size > MAX_TEXT_BYTES) throw IOException("Text exceeds the 4 MiB editor limit.")

        // Repeat the non-destructive directory test immediately before mutation.
        diagnoseParentWrite(path)

        val stamp = System.currentTimeMillis()
        val backup = File(parent, ".${target.name}.quickeditx-original-$stamp.bak")
        val temp = File(parent, ".${target.name}.quickeditx-new-$stamp.tmp")
        if (backup.exists() || temp.exists()) throw IOException("A temporary or backup name already exists; retry.")

        var originalMoved = false
        try {
            FileOutputStream(temp, false).use { output ->
                output.write(newBytes)
                output.fd.sync()
            }

            // The setgid directory should assign the directory's group to the new file.
            val parentStat = Os.stat(parent.absolutePath)
            val tempStatBeforeMode = Os.stat(temp.absolutePath)
            if (tempStatBeforeMode.st_uid != parentStat.st_uid) {
                throw IOException(
                    "New file uid ${tempStatBeforeMode.st_uid} does not match PUBG directory uid ${parentStat.st_uid}; refusing replacement."
                )
            }
            if (tempStatBeforeMode.st_gid != parentStat.st_gid) {
                throw IOException(
                    "New file gid ${tempStatBeforeMode.st_gid} does not match PUBG directory gid ${parentStat.st_gid}; refusing replacement."
                )
            }

            // 0660: the package-specific directory owner and ext_data_rw group can read/write.
            // The file remains limited by Android's per-app storage and SELinux checks.
            Os.chmod(temp.absolutePath, 0x1B0)
            val tempStat = Os.stat(temp.absolutePath)
            if ((tempStat.st_mode and 0x1FF) != 0x1B0) {
                throw IOException("Could not set the replacement file mode to 0660.")
            }

            Os.rename(target.absolutePath, backup.absolutePath)
            originalMoved = true

            try {
                Os.rename(temp.absolutePath, target.absolutePath)
            } catch (installError: Throwable) {
                Os.rename(backup.absolutePath, target.absolutePath)
                originalMoved = false
                throw installError
            }

            val installedBytes = target.readBytes()
            if (!installedBytes.contentEquals(newBytes)) {
                target.delete()
                Os.rename(backup.absolutePath, target.absolutePath)
                originalMoved = false
                throw IOException("Replacement verification failed. Original file was restored.")
            }

            val finalStat = Os.stat(target.absolutePath)
            if (finalStat.st_uid != parentStat.st_uid || finalStat.st_gid != parentStat.st_gid) {
                target.delete()
                Os.rename(backup.absolutePath, target.absolutePath)
                originalMoved = false
                throw IOException("Installed file owner/group does not match the PUBG folder. Original file was restored.")
            }
            return "SUCCESS: new UserCustom.ini installed and verified. " +
                "Original preserved by rename at: ${backup.absolutePath}. " +
                "New file uid=${finalStat.st_uid}, gid=${finalStat.st_gid}, mode=" +
                String.format("%04o", finalStat.st_mode and 0x1FF) +
                ". Use Restore original to return the exact previous file."
        } catch (error: Throwable) {
            runCatching { temp.delete() }
            if (originalMoved && !target.exists() && backup.exists()) {
                runCatching { Os.rename(backup.absolutePath, target.absolutePath) }
            }
            throw IOException("Locked-file replacement did not complete: " +
                (error.message ?: error.javaClass.simpleName), error)
        }
    }

    /** Restores the original locked file by renaming it back; no file contents are opened. */
    override fun restoreOriginal(path: String, backupPath: String): String {
        val target = checkedPubgTarget(path)
        val parent = target.parentFile ?: throw IOException("Target parent directory is missing.")
        val backup = File(backupPath).canonicalFile
        if (backup.parentFile?.canonicalPath != parent.canonicalPath ||
            !backup.name.startsWith(".${target.name}.quickeditx-original-") ||
            !backup.name.endsWith(".bak") || !backup.isFile
        ) {
            throw SecurityException("Backup path is not a QuickEditX original backup in the PUBG config folder.")
        }

        val current = File(parent, ".${target.name}.quickeditx-replaced-${System.currentTimeMillis()}.bak")
        Os.rename(target.absolutePath, current.absolutePath)
        try {
            Os.rename(backup.absolutePath, target.absolutePath)
        } catch (error: Throwable) {
            runCatching { Os.rename(current.absolutePath, target.absolutePath) }
            throw IOException("Restore failed; current replacement was put back when possible.", error)
        }
        return "Original restored. The replacement remains recoverable at: ${current.absolutePath}"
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

    private fun checkedPubgTarget(path: String): File {
        val target = checkedTarget(path)
        val expected = File(PUBG_CONFIG_PATH).canonicalFile
        if (target.canonicalPath != expected.canonicalPath) {
            throw SecurityException("Directory-entry replacement is restricted to PUBG UserCustom.ini only.")
        }
        return target
    }

    companion object {
        private const val MAX_TEXT_BYTES = 4 * 1024 * 1024L
        private const val PUBG_CONFIG_PATH =
            "/storage/emulated/0/Android/data/com.tencent.igfit/files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved/Config/Android/UserCustom.ini"
        private val PROBE_CONTENT = "QuickEditX directory permission probe".toByteArray(StandardCharsets.UTF_8)
    }
}
