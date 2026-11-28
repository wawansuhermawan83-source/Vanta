package dev.vanta.tuner.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.vanta.tuner.VantaViewModel
import dev.vanta.tuner.core.ShellMode

@Composable
fun ShellScreen(vm: VantaViewModel) {
    val c = LocalV.current
    val ctx = LocalContext.current
    val listState = rememberLazyListState()
    val scriptPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (text.isNullOrBlank()) vm.flash("Could not read that script.")
            else vm.runScript(text)
        }
    }

    LaunchedEffect(vm.shellLines.size) {
        if (vm.shellLines.isNotEmpty()) listState.animateScrollToItem(vm.shellLines.lastIndex)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ScreenHeader(
            "05", "SHELL", "Direct, auditable commands.",
            right = { StatusPill(vm.shellMode.label, vm.shellMode != ShellMode.NONE) }
        )
        Mono(
            "Commands run with ${if (vm.shellMode == ShellMode.NONE) "no privileges" else vm.shellMode.label.lowercase()} access. VANTA does not filter this terminal; you are responsible for what you run.",
            color = c.faint, size = 8.sp, lineHeight = 12.sp, maxLines = 3
        )
        Spacer(Modifier.height(10.dp))

        if (vm.shellMode == ShellMode.NONE) {
            Panel {
                Mono("PRIVILEGED SHELL OFFLINE", color = c.fg, size = 9.sp, weight = androidx.compose.ui.text.font.FontWeight.Medium, tracking = 1.2.sp)
                Spacer(Modifier.height(5.dp))
                Text(
                    "Start Shizuku (Wireless debugging on Android 11+) or grant root. Read-only screens still work without it.",
                    color = c.dim, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VantaButton("OPEN SHIZUKU", { vm.requestOpenShizuku() }, Modifier.weight(1f), compact = true)
                    VantaButton("GRANT", { vm.requestShizukuPermission() }, Modifier.weight(1f), filled = false, compact = true)
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(c.panel)
                .border(1.dp, c.line, VantaShape)
        ) {
            if (vm.shellLines.isEmpty()) {
                Column(Modifier.padding(12.dp)) {
                    Mono("VANTA SHELL", color = c.faint, size = 8.sp, tracking = 1.4.sp)
                    Spacer(Modifier.height(6.dp))
                    Mono("Ready. Try a preset below or type a command.", color = c.dim, size = 9.sp, maxLines = 2)
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)
                ) {
                    itemsIndexed(vm.shellLines) { _, line ->
                        Text(
                            line,
                            color = when {
                                line.startsWith("vanta@") -> c.fg
                                line.startsWith("—") -> c.faint
                                else -> c.dim
                            },
                            style = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 9.sp,
                                lineHeight = 14.sp
                            )
                        )
                    }
                }
            }
            if (vm.busy != null) {
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().background(c.fg).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Mono(vm.busy ?: "", color = c.inverseFg, size = 8.sp, tracking = 0.6.sp)
                    Spacer(Modifier.weight(1f))
                    if (vm.progress != null) Mono(vm.progress ?: "", color = c.inverseFg, size = 7.sp, maxLines = 1)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "getprop ro.product.model",
                "dumpsys battery",
                "wm size",
                "wm density",
                "dumpsys thermalservice",
                "top -n 1 -b -o %CPU | head -20",
                "pm list packages -3",
                "settings get global window_animation_scale"
            ).forEach { cmd ->
                VantaChip(cmd.take(22), false, onClick = { vm.shellInput = cmd })
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).border(1.dp, c.line, VantaShape).padding(horizontal = 10.dp, vertical = 8.dp)) {
                if (vm.shellInput.isEmpty()) {
                    Mono("shell command…", color = c.faint, size = 9.sp)
                }
                BasicTextField(
                    value = vm.shellInput,
                    onValueChange = { vm.shellInput = it },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = c.fg),
                    cursorBrush = SolidColor(c.fg),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { vm.runShell() }),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            VantaButton("RUN", { vm.runShell() }, Modifier.width(68.dp), compact = true)
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            VantaButton("COPY", {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("VANTA shell", vm.shellText()))
                vm.flash("Output copied.")
            }, Modifier.weight(1f), filled = false, compact = true)
            VantaButton("CLEAR", { vm.clearShell() }, Modifier.weight(1f), filled = false, compact = true)
            VantaButton("RUN .SH", { scriptPicker.launch(arrayOf("text/*", "application/x-sh", "application/octet-stream")) }, Modifier.weight(1f), compact = true)
        }
    }
}
