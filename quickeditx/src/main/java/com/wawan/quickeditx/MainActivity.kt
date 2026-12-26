package com.wawan.quickeditx

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

private const val SHIZUKU_REQUEST_CODE = 4821
private const val DEFAULT_PUBG_CONFIG =
    "/storage/emulated/0/Android/data/com.tencent.igfit/files/UE4Game/ShadowTrackerExtra/ShadowTrackerExtra/Saved/Config/Android/UserCustom.ini"

private val Background = Color(0xFF09111D)
private val Panel = Color(0xFF121F31)
private val PanelRaised = Color(0xFF192A40)
private val Accent = Color(0xFF72D7F2)
private val TextMain = Color(0xFFE8F0F8)
private val TextMuted = Color(0xFF9BAEC2)
private val Success = Color(0xFF81D6AD)
private val Warning = Color(0xFFFFC778)
private val Error = Color(0xFFFF8B8B)
private val AppColors = darkColorScheme(
    primary = Accent,
    onPrimary = Background,
    background = Background,
    surface = Panel,
    onSurface = TextMain,
    secondary = Color(0xFF9ABCE0)
)

private enum class OpenSource { NONE, SAF, SHIZUKU }
private data class ShellResult(val exitCode: Int, val stdout: String, val stderr: String)

class MainActivity : ComponentActivity() {
    private var shizukuConnected by mutableStateOf(false)
    private var shizukuGranted by mutableStateOf(false)
    private var permissionMessage by mutableStateOf("Shizuku belum diperiksa.")

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            runOnUiThread {
                refreshShizuku()
                permissionMessage = if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    "Izin Shizuku diberikan."
                } else {
                    "Izin Shizuku ditolak. Izinkan QuickEditX di aplikasi Shizuku."
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refreshShizuku()
        setContent { QuickEditXApp() }
    }

    override fun onResume() {
        super.onResume()
        refreshShizuku()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        super.onDestroy()
    }

    private fun refreshShizuku() {
        shizukuConnected = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        shizukuGranted = shizukuConnected && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!shizukuConnected) permissionMessage = "Shizuku tidak berjalan."
        else if (!shizukuGranted) permissionMessage = "Shizuku berjalan; izin QuickEditX belum diberikan."
        else permissionMessage = "Shizuku terhubung dan izin QuickEditX diberikan."
    }

    private fun requestShizukuPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                permissionMessage = "Jalankan layanan Shizuku melalui Wireless debugging terlebih dahulu."
                refreshShizuku()
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshShizuku()
                permissionMessage = "Izin Shizuku sudah aktif."
            } else {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            }
        } catch (error: Throwable) {
            permissionMessage = "Tidak dapat meminta izin Shizuku: " + (error.message ?: "kesalahan tidak diketahui")
        }
    }

    @Composable
    private fun QuickEditXApp() {
        val scope = rememberCoroutineScope()
        var path by remember { mutableStateOf(DEFAULT_PUBG_CONFIG) }
        var content by remember { mutableStateOf("") }
        var currentSource by remember { mutableStateOf(OpenSource.NONE) }
        var activeDocumentUri by remember { mutableStateOf<Uri?>(null) }
        var dirty by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("Buka file melalui SAF atau masukkan path untuk membaca melalui Shizuku.") }
        var showFindReplace by remember { mutableStateOf(false) }
        var findText by remember { mutableStateOf("") }
        var replaceText by remember { mutableStateOf("") }
        val undoStack = remember { mutableStateListOf<String>() }
        val redoStack = remember { mutableStateListOf<String>() }

        fun updateContent(next: String) {
            if (next != content) {
                undoStack.add(content)
                if (undoStack.size > 80) undoStack.removeAt(0)
                redoStack.clear()
                content = next
                dirty = true
            }
        }

        val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                scope.launch {
                    busy = true
                    try {
                        val loaded = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: throw IllegalStateException("Penyedia dokumen tidak mengembalikan stream.")
                        }
                        activeDocumentUri = uri
                        currentSource = OpenSource.SAF
                        path = uri.toString()
                        content = loaded
                        dirty = false
                        undoStack.clear()
                        redoStack.clear()
                        status = "File dibuka melalui Android Storage Access Framework."
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        }
                    } catch (error: Throwable) {
                        status = "Gagal membuka dokumen: " + (error.message ?: error.javaClass.simpleName)
                    } finally {
                        busy = false
                    }
                }
            }
        }

        val saveAsDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            if (uri != null) {
                scope.launch {
                    busy = true
                    try {
                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                                ?: throw IllegalStateException("Tidak dapat membuka stream keluaran.")
                        }
                        activeDocumentUri = uri
                        currentSource = OpenSource.SAF
                        path = uri.toString()
                        dirty = false
                        status = "Salinan disimpan melalui Android Storage Access Framework."
                    } catch (error: Throwable) {
                        status = "Gagal menyimpan: " + (error.message ?: error.javaClass.simpleName)
                    } finally {
                        busy = false
                    }
                }
            }
        }

        fun readWithShizuku() {
            val target = path.trim()
            if (target.isBlank() || target.startsWith("content://")) {
                status = "Masukkan path filesystem, bukan URI dokumen."
                return
            }
            if (!shizukuConnected || !shizukuGranted) {
                status = "Hubungkan Shizuku dan berikan izin QuickEditX terlebih dahulu."
                return
            }
            scope.launch {
                busy = true
                try {
                    val result = withContext(Dispatchers.IO) { readTextViaShizuku(target) }
                    if (result.exitCode == 0) {
                        content = String(Base64.decode(result.stdout.trim(), Base64.DEFAULT), Charsets.UTF_8)
                        currentSource = OpenSource.SHIZUKU
                        activeDocumentUri = null
                        dirty = false
                        undoStack.clear()
                        redoStack.clear()
                        status = "Berhasil membaca file melalui Shizuku. Periksa path dan isi sebelum menyimpan."
                    } else {
                        status = explainShellError("Baca file gagal", result)
                    }
                } catch (error: Throwable) {
                    status = "Baca file gagal: " + (error.message ?: error.javaClass.simpleName)
                } finally {
                    busy = false
                }
            }
        }

        fun saveCurrent() {
            when (currentSource) {
                OpenSource.SAF -> {
                    val uri = activeDocumentUri
                    if (uri == null) {
                        status = "URI dokumen tidak tersedia. Gunakan Simpan Sebagai."
                        return
                    }
                    scope.launch {
                        busy = true
                        try {
                            withContext(Dispatchers.IO) {
                                contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use { it.write(content) }
                                    ?: throw IllegalStateException("Penyedia dokumen menolak penulisan.")
                            }
                            dirty = false
                            status = "File berhasil disimpan melalui penyedia dokumen."
                        } catch (error: Throwable) {
                            status = "Simpan gagal: " + (error.message ?: error.javaClass.simpleName)
                        } finally {
                            busy = false
                        }
                    }
                }
                OpenSource.SHIZUKU -> {
                    if (!shizukuConnected || !shizukuGranted) {
                        status = "Shizuku tidak aktif atau izin QuickEditX belum diberikan."
                        return
                    }
                    val target = path.trim()
                    val textToSave = content
                    scope.launch {
                        busy = true
                        try {
                            val result = withContext(Dispatchers.IO) { writeTextViaShizuku(target, textToSave) }
                            if (result.exitCode == 0) {
                                dirty = false
                                status = "Berhasil menyimpan melalui Shizuku. Cadangan pertama disimpan sebagai .quickeditx.bak."
                            } else {
                                status = explainShellError("Simpan gagal", result)
                            }
                        } catch (error: Throwable) {
                            status = "Simpan gagal: " + (error.message ?: error.javaClass.simpleName)
                        } finally {
                            busy = false
                        }
                    }
                }
                OpenSource.NONE -> saveAsDocument.launch("QuickEditX.ini")
            }
        }

        MaterialTheme(colorScheme = AppColors) {
            Surface(modifier = Modifier.fillMaxSize(), color = Background) {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier.size(42.dp).background(PanelRaised, MaterialTheme.shapes.medium),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("QX", color = Accent, fontSize = 18.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("QuickEditX", color = TextMain, fontSize = 22.sp)
                            Text("Professional INI / TXT editor", color = TextMuted, fontSize = 11.sp)
                        }
                        Text(if (dirty) "MODIFIED" else "READY", color = if (dirty) Warning else Success, fontSize = 10.sp)
                    }

                    Spacer(Modifier.height(12.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("SHIZUKU ACCESS", color = TextMain, fontSize = 12.sp)
                                    Text(
                                        when {
                                            !shizukuConnected -> "Service not running"
                                            !shizukuGranted -> "Permission required"
                                            else -> "Connected • permission granted"
                                        },
                                        color = if (shizukuGranted) Success else Warning,
                                        fontSize = 11.sp
                                    )
                                }
                                Button(
                                    onClick = { requestShizukuPermission() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background)
                                ) { Text(if (shizukuGranted) "Check" else "Connect") }
                            }
                            Text(permissionMessage, color = TextMuted, fontSize = 10.sp)
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = path,
                        onValueChange = { path = it; currentSource = OpenSource.NONE; activeDocumentUri = null },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("File path / document URI") },
                        minLines = 2,
                        maxLines = 3,
                        textStyle = TextStyle(color = TextMain, fontSize = 10.sp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Accent,
                            unfocusedBorderColor = Color(0xFF40536A),
                            focusedLabelColor = Accent,
                            unfocusedLabelColor = TextMuted,
                            cursorColor = Accent
                        )
                    )

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { openDocument.launch(arrayOf("text/*", "application/octet-stream", "*/*")) }, modifier = Modifier.weight(1f)) {
                            Text("Open file", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { readWithShizuku() }, modifier = Modifier.weight(1f)) {
                            Text("Read via Shizuku", fontSize = 11.sp)
                        }
                        Button(
                            onClick = { saveCurrent() },
                            enabled = !busy && (dirty || currentSource == OpenSource.NONE),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background)
                        ) { Text("Save", fontSize = 11.sp) }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("EDITOR", color = Accent, fontSize = 11.sp)
                        Spacer(Modifier.weight(1f))
                        Text(content.lineSequence().count().toString() + " lines", color = TextMuted, fontSize = 10.sp)
                        Spacer(Modifier.width(10.dp))
                        TextButton(onClick = { showFindReplace = true }) { Text("Find / Replace", color = Accent, fontSize = 11.sp) }
                        TextButton(
                            onClick = {
                                if (undoStack.isNotEmpty()) {
                                    redoStack.add(content)
                                    content = undoStack.removeAt(undoStack.lastIndex)
                                    dirty = true
                                }
                            },
                            enabled = undoStack.isNotEmpty()
                        ) { Text("Undo", color = Accent, fontSize = 11.sp) }
                        TextButton(
                            onClick = {
                                if (redoStack.isNotEmpty()) {
                                    undoStack.add(content)
                                    content = redoStack.removeAt(redoStack.lastIndex)
                                    dirty = true
                                }
                            },
                            enabled = redoStack.isNotEmpty()
                        ) { Text("Redo", color = Accent, fontSize = 11.sp) }
                    }

                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth()
                            .background(Color(0xFF060C14), MaterialTheme.shapes.medium)
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = content,
                            onValueChange = { updateContent(it) },
                            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                            textStyle = TextStyle(
                                color = TextMain,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            cursorBrush = SolidColor(Accent),
                            visualTransformation = IniSyntaxTransformation,
                            decorationBox = { inner ->
                                if (content.isEmpty()) {
                                    Text(
                                        "Open an INI/TXT file or paste configuration text here…",
                                        color = TextMuted,
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp
                                    )
                                }
                                inner()
                            }
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (busy) "Working…" else status,
                        color = if (status.contains("gagal", ignoreCase = true) || status.contains("denied", ignoreCase = true)) Error else TextMuted,
                        fontSize = 10.sp
                    )
                    Text(
                        "Shizuku does not bypass Android file ownership. Some app-private files may remain unreadable.",
                        color = TextMuted,
                        fontSize = 9.sp
                    )
                }
            }
        }

        if (showFindReplace) {
            AlertDialog(
                onDismissRequest = { showFindReplace = false },
                title = { Text("Find and replace") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = findText, onValueChange = { findText = it }, label = { Text("Find") }, singleLine = true)
                        OutlinedTextField(value = replaceText, onValueChange = { replaceText = it }, label = { Text("Replace with") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (findText.isNotEmpty()) updateContent(content.replace(findText, replaceText))
                        showFindReplace = false
                    }) { Text("Replace all") }
                },
                dismissButton = {
                    TextButton(onClick = { showFindReplace = false }) { Text("Cancel") }
                }
            )
        }
    }
}

private fun shellQuote(value: String): String =
    "'" + value.replace("'", "'\\''") + "'"

private fun runShizukuShell(command: String): ShellResult {
    if (!Shizuku.pingBinder()) return ShellResult(1, "", "Shizuku service is not running.")
    if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
        return ShellResult(1, "", "QuickEditX has not been granted Shizuku permission.")
    }
    val process = Shizuku.newProcess(arrayOf("sh", "-c", command), null, null)
    val stdout = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
    val stderr = BufferedReader(InputStreamReader(process.errorStream)).use { it.readText() }
    val exitCode = process.waitFor()
    return ShellResult(exitCode, stdout, stderr)
}

private fun readTextViaShizuku(path: String): ShellResult {
    val quoted = shellQuote(path)
    val command = "if [ ! -f " + quoted + " ]; then echo 'File not found or not a regular file' >&2; exit 2; fi; " +
        "if [ ! -r " + quoted + " ]; then echo 'Permission denied: shell UID cannot read this file' >&2; exit 13; fi; " +
        "base64 " + quoted + " | tr -d '\\r\\n'"
    return runShizukuShell(command)
}

private fun writeTextViaShizuku(path: String, content: String): ShellResult {
    val target = shellQuote(path)
    val encoded = Base64.encodeToString(content.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    val backup = shellQuote(path + ".quickeditx.bak")
    val temp = shellQuote(path + ".quickeditx.tmp")
    val command = "set -e; target=" + target + "; backup=" + backup + "; temp=" + temp + "; " +
        "[ -f \"\$target\" ] || { echo 'Target file does not exist' >&2; exit 2; }; " +
        "if [ ! -e \"\$backup\" ]; then cp \"\$target\" \"\$backup\"; fi; " +
        "printf '%s' '" + encoded + "' | base64 -d > \"\$temp\"; " +
        "if ! cat \"\$temp\" > \"\$target\"; then rm -f \"\$temp\"; exit 5; fi; " +
        "rm -f \"\$temp\""
    return runShizukuShell(command)
}

private fun explainShellError(action: String, result: ShellResult): String {
    val detail = result.stderr.ifBlank { result.stdout }.trim().take(260)
    return if (result.exitCode == 13 || detail.contains("Permission denied", ignoreCase = true)) {
        action + ": Permission denied. Shizuku runs commands as Android shell (uid 2000); it cannot override a file owned by another app with mode 0600."
    } else {
        action + ": " + (detail.ifBlank { "process exited with code " + result.exitCode })
    }
}

private val IniSyntaxTransformation = VisualTransformation { input ->
    val builder = AnnotatedString.Builder(input.text)
    var offset = 0
    input.text.split('\n').forEach { line ->
        val end = offset + line.length
        val trimmed = line.trim()
        if (line.isNotEmpty()) {
            when {
                trimmed.startsWith(";") || trimmed.startsWith("#") ->
                    builder.addStyle(SpanStyle(color = Color(0xFF7890A8)), offset, end)
                trimmed.startsWith("[") && trimmed.endsWith("]") ->
                    builder.addStyle(SpanStyle(color = Color(0xFF7DD3A8)), offset, end)
                line.contains("=") -> {
                    val leading = line.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
                    val equals = line.indexOf('=')
                    if (equals > leading) {
                        builder.addStyle(SpanStyle(color = Color(0xFF8FCBFA)), offset + leading, offset + equals)
                        builder.addStyle(SpanStyle(color = Color(0xFFFFD28A)), offset + equals, end)
                    }
                }
            }
        }
        offset = end + 1
    }
    TransformedText(builder.toAnnotatedString(), OffsetMapping.Identity)
}
