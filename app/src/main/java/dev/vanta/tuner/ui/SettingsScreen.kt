package dev.vanta.tuner.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.vanta.tuner.BuildConfig
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.ShellMode
import dev.vanta.tuner.core.Tweaks
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(vm: VantaViewModel, onBack: () -> Unit) {
    val c = LocalV.current
    val ctx = LocalContext.current
    var importOpen by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.border(1.dp, c.line, VantaShape).clickable(onClick = onBack).padding(horizontal = 10.dp, vertical = 7.dp)
            ) { Mono("← BACK", color = c.fg, size = 8.sp, tracking = 1.sp) }
            Spacer(Modifier.width(12.dp))
            Mono("SETTINGS", color = c.fg, size = 10.sp, weight = FontWeight.Medium, tracking = 1.8.sp)
            Spacer(Modifier.weight(1f))
            Mono("v${BuildConfig.VERSION_NAME}", color = c.faint, size = 8.sp)
        }
        Hairline()

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)
        ) {
            SectionHeader("01", "APPEARANCE", if (vm.paper) "PAPER" else "PURE BLACK")
            ToggleRow("Paper theme", "Warm white surfaces, black ink. Pure black remains the default.", vm.paper) {
                vm.choosePaper(it)
            }
            ToggleRow("Haptic feedback", "Subtle tick on primary actions where supported.", vm.haptics) {
                vm.chooseHaptics(it)
            }
            ToggleRow("Show raw commands", "Reveal exact settings and shell commands in detail sheets.", vm.showTechnical) {
                vm.setTechnical(it)
            }

            SectionHeader("02", "SAFETY", "GUARD")
            Text(
                "Display, density and refresh-rate changes start a countdown. If you do not keep them, VANTA restores the previous state — even after backgrounding. Pending changes are recovered on next launch and after reboot.",
                color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(10, 15, 30, 60).forEach { s ->
                    VantaChip("${s}s", vm.guardSeconds == s, onClick = { vm.chooseGuardSeconds(s) })
                }
            }
            Spacer(Modifier.height(12.dp))
            Panel {
                KV("ACTIVE TWEAKS", vm.totalActive().toString())
                KV("PENDING", vm.pending?.label ?: "NONE")
                KV("SHELL", vm.shellMode.label)
                Spacer(Modifier.height(8.dp))
                VantaButton("RESTORE EVERYTHING", { vm.requestRevertAll() }, Modifier.fillMaxWidth(), filled = false, compact = true)
            }

            SectionHeader("03", "PRIVILEGED SHELL", "SHIZUKU / ROOT")
            Text(
                "VANTA uses Shizuku so ADB-level settings can be changed on-device without a PC. Root is optional. No privileged command is hidden: every tweak lists its commands.",
                color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VantaButton("OPEN SHIZUKU", { vm.requestOpenShizuku() }, Modifier.weight(1f), filled = false, compact = true)
                VantaButton("GRANT", { vm.requestShizukuPermission() }, Modifier.weight(1f), compact = true)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VantaButton("TEST SHELL", { vm.shellTest() }, Modifier.weight(1f), filled = false, compact = true)
                VantaButton("SHIZUKU GUIDE", {
                    openUrl(ctx, "https://shizuku.rikka.app/guide/setup/")
                }, Modifier.weight(1f), filled = false, compact = true)
            }
            Spacer(Modifier.height(6.dp))
            Mono(
                when (vm.shellMode) {
                    ShellMode.SHIZUKU -> "CONNECTED · ${ShellMode.SHIZUKU.label} · API V23"
                    ShellMode.ROOT -> "CONNECTED · ROOT UID 0"
                    ShellMode.NONE -> "OFFLINE · READ-ONLY MODE"
                },
                color = if (vm.shellMode == ShellMode.NONE) c.faint else c.fg,
                size = 8.sp, tracking = 0.8.sp
            )

            SectionHeader("04", "DATA", "LOCAL")
            ActionRow("EXPORT PROFILE", "Share tweak states and captured originals as JSON.") {
                val json = vm.exportJson()
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, "VANTA profile")
                    putExtra(Intent.EXTRA_TEXT, json)
                }
                runCatching { ctx.startActivity(Intent.createChooser(intent, "Export VANTA profile")) }
                    .onFailure { vm.flash("No app available to share the profile.") }
            }
            ActionRow("IMPORT PROFILE", "Match a previously exported set of states.") { importOpen = true }
            ActionRow(
                "CHECK FOR UPDATE",
                "Reads the latest GitHub Release. Downloading and installing the signed APK is opt-in; the file is deleted afterwards."
            ) { vm.checkUpdate(true) }
            ActionRow("CLEAR ACTIVITY LOG", "Delete the local history. Snapshots are not affected.") {
                vm.clearLogs()
                vm.flash("Activity log cleared.")
            }

            SectionHeader("05", "ABOUT", "FREE · NO TELEMETRY")
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VantaMark(Modifier.size(58.dp), c.fg)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Mono("VANTA / TUNING CONSOLE", color = c.fg, size = 8.sp, weight = FontWeight.Medium, tracking = 1.4.sp)
                        Spacer(Modifier.height(6.dp))
                        CalibrationStrip(Modifier.fillMaxWidth().height(16.dp), c.fg)
                        Spacer(Modifier.height(6.dp))
                        Mono("LOCAL · SNAPSHOT-BACKED · FREE", color = c.faint, size = 7.sp, tracking = 1.sp)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            KV("APP", "VANTA ${BuildConfig.VERSION_NAME}")
            KV("BUILD", if (BuildConfig.DEBUG) "DEBUG" else "RELEASE · R8 · SIGNED")
            KV("PACKAGE", "dev.vanta.tuner")
            KV("SIGNER", signatureFingerprint(ctx))
            KV("PERMISSIONS", "Shizuku · overlay · notifications · boot · app list")
            KV("NETWORK", "No INTERNET permission. Links open in your browser.")
            Spacer(Modifier.height(10.dp))
            Text(
                "VANTA is a free, local-first Android tuning console. It applies documented platform settings through Shizuku or root, snapshots originals, verifies writes and reverts risky display changes on a timer. No ads, billing, accounts or paid tiers.",
                color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp)
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "CREDITS",
                color = c.faint, style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 8.sp, letterSpacing = 1.2.sp)
            )
            Spacer(Modifier.height(4.dp))
            Mono("Benimaru Tool (MIT) · adb-turbo (Apache-2.0) · Per-app Downscale reference · Shizuku API", color = c.dim, size = 8.sp, lineHeight = 13.sp, maxLines = 3)
            Spacer(Modifier.height(10.dp))
            Text(
                "Use at your own risk. Forcing unsupported display modes or disabling thermal protections can cause instability or heat. VANTA blocks unsafe ranges, but every device is different. Restore Everything is always available.",
                color = c.faint, style = TextStyle(fontSize = 11.sp, lineHeight = 16.sp)
            )
            Spacer(Modifier.height(10.dp))
            Mono("LICENSED FOR PERSONAL USE · NO WARRANTY", color = c.faint, size = 8.sp, tracking = 0.8.sp)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (importOpen) {
        Dialog(onDismissRequest = { importOpen = false }) {
            Column(
                Modifier.fillMaxWidth().background(c.bg).border(1.dp, c.lineStrong, VantaShape).padding(16.dp)
            ) {
                Mono("IMPORT PROFILE", color = c.fg, size = 10.sp, weight = FontWeight.Medium, tracking = 1.4.sp)
                Spacer(Modifier.height(6.dp))
                Text("Paste a VANTA JSON export. States are matched; current values are snapshotted first.", color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp))
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(160.dp).border(1.dp, c.line, VantaShape).padding(8.dp)) {
                    BasicTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 9.sp, color = c.fg, lineHeight = 13.sp),
                        cursorBrush = SolidColor(c.fg),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VantaButton("PASTE", {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        importText = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                    }, Modifier.weight(1f), filled = false, compact = true)
                    VantaButton("CANCEL", { importOpen = false }, Modifier.weight(1f), filled = false, compact = true)
                    VantaButton("IMPORT", {
                        importOpen = false
                        vm.importConfig(importText)
                    }, Modifier.weight(1f), compact = true)
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(title: String, blurb: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalV.current
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = c.fg, style = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Medium))
            Spacer(Modifier.height(2.dp))
            Text(blurb, color = c.dim, style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp))
        }
        Spacer(Modifier.width(12.dp))
        VantaToggle(checked, onChange)
    }
    Hairline()
}

@Composable
private fun ActionRow(title: String, blurb: String, onClick: () -> Unit) {
    val c = LocalV.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Mono(title, color = c.fg, size = 9.sp, weight = FontWeight.Medium, tracking = 1.1.sp)
            Spacer(Modifier.height(3.dp))
            Text(blurb, color = c.dim, style = TextStyle(fontSize = 11.sp, lineHeight = 15.sp))
        }
        Mono("→", color = c.faint, size = 12.sp)
    }
    Hairline()
}

private fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

private fun signatureFingerprint(ctx: Context): String {
    return runCatching {
        val pm = ctx.packageManager
        val info = pm.getPackageInfo(ctx.packageName, android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES)
        val sig = info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray() ?: return "UNAVAILABLE"
        val digest = MessageDigest.getInstance("SHA-256").digest(sig)
        digest.take(12).joinToString(":") { "%02X".format(it) }
    }.getOrDefault("UNAVAILABLE")
}
