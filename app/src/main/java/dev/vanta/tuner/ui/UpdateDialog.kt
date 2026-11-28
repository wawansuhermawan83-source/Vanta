package dev.vanta.tuner.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.vanta.tuner.BuildConfig
import dev.vanta.tuner.VantaViewModel

@Composable
fun UpdateDialog(vm: VantaViewModel) {
    val info = vm.updateInfo ?: return
    val c = LocalV.current
    Dialog(onDismissRequest = { vm.dismissUpdate() }) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(c.panel, VantaShape)
                .border(1.dp, c.fg, VantaShape)
                .padding(18.dp)
        ) {
            Mono("UPDATE AVAILABLE", color = c.fg, size = 9.sp, weight = FontWeight.Medium, tracking = 1.6.sp)
            Spacer(Modifier.height(10.dp))
            Text(
                "VANTA ${info.displayVersion}",
                color = c.fg,
                style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 23.sp, lineHeight = 27.sp)
            )
            Spacer(Modifier.height(8.dp))
            Mono(
                "Installed ${BuildConfig.VERSION_NAME} → published ${info.displayVersion}",
                color = c.dim, size = 9.sp
            )
            Spacer(Modifier.height(6.dp))
            Mono(
                if (info.size > 0) "APK ${info.size / 1024 / 1024} MB · ${info.assetName}"
                else "APK ${info.assetName}",
                color = c.faint, size = 8.sp, maxLines = 2
            )
            Spacer(Modifier.height(12.dp))
            Mono(
                "Downloaded inside the app from GitHub Releases. The SHA-256 printed in the release notes is verified before install, and the file is deleted automatically afterwards. No account, no ads, no analytics.",
                color = c.dim, size = 8.sp, maxLines = 6, lineHeight = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            vm.updateProgress?.let { progress ->
                ProgressLine(progress, Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Mono("${(progress * 100).toInt()}%", color = c.fg, size = 8.sp)
                Spacer(Modifier.height(8.dp))
            }
            Row(Modifier.fillMaxWidth()) {
                VantaButton("DOWNLOAD & INSTALL", { vm.downloadUpdate() }, Modifier.weight(1f), compact = true)
                Spacer(Modifier.width(8.dp))
                VantaButton("LATER", { vm.dismissUpdate() }, Modifier.weight(1f), compact = true, filled = false)
            }
        }
    }
}
