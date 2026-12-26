package com.wawan.quickeditx

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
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
import androidx.compose.runtime.LaunchedEffect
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

class MainActivity : ComponentActivity() {
    private var shizukuConnected by mutableStateOf(false)
    private var shizukuGranted by mutableStateOf(false)
    private var userServiceReady by mutableStateOf(false)
    private var permissionMessage by mutableStateOf("Shizuku belum diperiksa.")
    private var remoteFileService: IRemoteFileService? = null
    private var userServiceBound = false
    private var pendingLaunchIntent by mutableStateOf<Intent?>(null)

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(ComponentName(this, QuickEditXUserService::class.java))
            .daemon(true)
            .processNameSuffix("quickeditx")
            .tag("QuickEditXFileService")
            // Recreate the service after this lifecycle change is installed.
            .version(3)
    }

    private val userServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            remoteFileService = IRemoteFileService.Stub.asInterface(service)
            runOnUiThread {
                userServiceReady = remoteFileService != null
                permissionMessage = if (userServiceReady) {
                    val uid = runCatching { remoteFileService?.getServiceUid() ?: -1 }.getOrDefault(-1)
                    "UserService connected (uid $uid). Android file permissions still apply."
                } else {
                    "UserService connected without a usable file interface."
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            remoteFileService = null
            runOnUiThread {
                userServiceReady = false
                permissionMessage = "Shizuku UserService disconnected."
            }
        }
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == SHIZUKU_REQUEST_CODE) {
            runOnUiThread {
                refreshShizuku()
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    permissionMessage = "Permission granted. Connecting UserService…"
                    bindFileService()
                } else {
                    permissionMessage = "Permission denied. Authorize QuickEditX in the Shizuku app."
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingLaunchIntent = intent
        Shizuku.addRequestPermissionResultListener(permissionListener)
        refreshShizuku()
        setContent { QuickEditXApp() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingLaunchIntent = intent
    }

    override fun onResume() {
        super.onResume()
        refreshShizuku()
        // Reattach to the persistent UserService whenever QuickEditX is reopened,
        // including launches from a file manager's Open with / Share action.
        if (shizukuConnected && shizukuGranted) {
            bindFileService()
        }
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(permissionListener)
        if (userServiceBound) {
            // Detach this Activity without killing the daemon UserService.
            // QuickEditX can attach to the same service when it is opened again.
            runCatching { Shizuku.unbindUserService(userServiceArgs, userServiceConnection, false) }
        }
        userServiceBound = false
        remoteFileService = null
        userServiceReady = false
        super.onDestroy()
    }

    private fun refreshShizuku() {
        shizukuConnected = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        shizukuGranted = shizukuConnected && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!shizukuConnected) {
            userServiceReady = false
            permissionMessage = "Shizuku service is not running."
        } else if (!shizukuGranted) {
            permissionMessage = "Shizuku is running; QuickEditX permission is required."
        } else if (userServiceReady) {
            permissionMessage = "Shizuku and QuickEditX UserService are connected."
        } else {
            permissionMessage = "Shizuku permission granted. Connect the file service."
        }
    }

    private fun connectShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                refreshShizuku()
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refreshShizuku()
                bindFileService()
            } else {
                Shizuku.requestPermission(SHIZUKU_REQUEST_CODE)
            }
        } catch (error: Throwable) {
            permissionMessage = "Shizuku error: " + (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun bindFileService() {
        if (!Shizuku.pingBinder() || Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            permissionMessage = "Shizuku permission is not available."
            return
        }
        if (userServiceBound) return
        userServiceBound = true
        try {
            Shizuku.bindUserService(userServiceArgs, userServiceConnection)
            permissionMessage = "Attaching to persistent QuickEditX UserService…"
        } catch (error: Throwable) {
            userServiceBound = false
            permissionMessage = "Could not start UserService: " + (error.message ?: error.javaClass.simpleName)
        }
    }

    private fun extractIncomingUri(source: Intent?): Uri? {
        if (source == null) return null
        source.data?.let { return it }
        if (source.action == Intent.ACTION_SEND || source.action == Intent.ACTION_SEND_MULTIPLE) {
            @Suppress("DEPRECATION")
            (source.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let { return it }
        }
        source.clipData?.let { clip ->
            if (clip.itemCount > 0) clip.getItemAt(0).uri?.let { return it }
        }
        return null
    }

    private fun saveSafDocument(uri: Uri, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        require(bytes.size <= 4 * 1024 * 1024) { "File exceeds the 4 MiB editor limit." }
        val original = contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Cannot read source URI before creating backup.")
        require(original.size <= 4 * 1024 * 1024) { "Original file exceeds the 4 MiB editor limit." }

        val backupDir = java.io.File(filesDir, "document-backups").apply { mkdirs() }
        val backup = java.io.File(backupDir, "backup-${System.currentTimeMillis()}.ini")
        backup.writeBytes(original)

        try {
            contentResolver.openOutputStream(uri, "wt")?.use { output ->
                output.write(bytes)
                output.flush()
            } ?: throw IllegalStateException("Document provider did not grant write access.")

            val verified = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: throw IllegalStateException("Cannot verify the saved document.")
            if (!bytes.contentEquals(verified)) {
                throw IllegalStateException("Read-back verification did not match the edited content.")
            }
        } catch (error: Throwable) {
            runCatching {
                contentResolver.openOutputStream(uri, "wt")?.use { output ->
                    output.write(original)
                    output.flush()
                }
            }
            throw error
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
        var status by remember { mutableStateOf("Open a text document or read a filesystem path through Shizuku.") }
        var showFindReplace by remember { mutableStateOf(false) }
        var showReplaceConfirm by remember { mutableStateOf(false) }
        var lastOriginalBackup by remember { mutableStateOf("") }
        var folderProbePassed by remember { mutableStateOf(false) }
        var findText by remember { mutableStateOf("") }
        var replaceText by remember { mutableStateOf("") }
        val undoStack = remember { mutableStateListOf<String>() }
        val redoStack = remember { mutableStateListOf<String>() }
        val incoming = pendingLaunchIntent
        val incomingUri = extractIncomingUri(incoming)

        // Handle both SAF content:// grants and legacy file:// intents from file managers.
        // file:// cannot be opened by ContentResolver; route it through the Shizuku UserService.
        LaunchedEffect(incoming) {
            val uri = extractIncomingUri(incoming) ?: return@LaunchedEffect
            val incomingAction = incoming?.action
            if (incomingAction == null || incomingAction !in setOf(Intent.ACTION_VIEW, Intent.ACTION_EDIT, Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) {
                return@LaunchedEffect
            }
            busy = true
            try {
                val grantedFlags = incoming?.flags ?: 0
                if (uri.scheme == "file") {
                    val filePath = uri.path ?: throw IllegalArgumentException("File URI has no filesystem path.")
                    path = filePath
                    // Give Shizuku time to attach after an Open with cold start.
                    var service: IRemoteFileService? = null
                    for (attempt in 0 until 30) {
                        service = remoteFileService
                        if (service != null) break
                        kotlinx.coroutines.delay(200)
                    }
                    val fileService = service ?: throw IllegalStateException(
                        "Shizuku UserService is not ready. Keep Shizuku running, then tap Read via Shizuku."
                    )
                    val loaded = withContext(Dispatchers.IO) { fileService.readText(filePath) }
                    activeDocumentUri = null
                    currentSource = OpenSource.SHIZUKU
                    content = loaded
                    dirty = false
                    undoStack.clear()
                    redoStack.clear()
                    status = "Opened file:// through Shizuku UserService. Save will write through the same service."
                } else {
                    if (grantedFlags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0) {
                        val persistFlags = grantedFlags and (
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                        )
                        if (persistFlags != 0) {
                            runCatching { contentResolver.takePersistableUriPermission(uri, persistFlags) }
                        }
                    }
                    val loaded = withContext(Dispatchers.IO) {
                        contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                            ?: throw IllegalStateException("Android did not grant read access to this document URI.")
                    }
                    activeDocumentUri = uri
                    currentSource = OpenSource.SAF
                    path = uri.toString()
                    content = loaded
                    dirty = false
                    undoStack.clear()
                    redoStack.clear()
                    val canWrite = grantedFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION != 0
                    status = if (canWrite) {
                        "Opened from file manager ($incomingAction). Read/write URI grant received."
                    } else {
                        "Opened read-only from file manager. Use Save copy / Export to create an editable copy."
                    }
                }
            } catch (error: Throwable) {
                status = "Open with failed: " + (error.message ?: error.javaClass.simpleName) +
                    ". For Android/data files, use Read via Shizuku if the shell UID can access the file; otherwise Android must provide a writable document URI."
            } finally {
                busy = false
                pendingLaunchIntent = null
            }
        }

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
                                ?: throw IllegalStateException("Document provider returned no input stream.")
                        }
                        activeDocumentUri = uri
                        currentSource = OpenSource.SAF
                        path = uri.toString()
                        content = loaded
                        dirty = false
                        undoStack.clear()
                        redoStack.clear()
                        status = "File opened through Android Storage Access Framework."
                        runCatching {
                            contentResolver.takePersistableUriPermission(
                                uri,
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                            )
                        }
                    } catch (error: Throwable) {
                        status = "Open failed: " + (error.message ?: error.javaClass.simpleName)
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
                                ?: throw IllegalStateException("Cannot open output stream.")
                            val verified = contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                ?: throw IllegalStateException("Cannot verify the exported copy.")
                            if (verified != content) throw IllegalStateException("Exported copy failed read-back verification.")
                        }
                        activeDocumentUri = uri
                        currentSource = OpenSource.SAF
                        path = uri.toString()
                        dirty = false
                        status = "Copy saved through Android Storage Access Framework."
                    } catch (error: Throwable) {
                        status = "Save failed: " + (error.message ?: error.javaClass.simpleName)
                    } finally {
                        busy = false
                    }
                }
            }
        }

        fun readWithShizuku() {
            val target = path.trim()
            if (target.isBlank() || target.startsWith("content://")) {
                status = "Enter a filesystem path, not a document URI."
                return
            }
            if (!shizukuConnected || !shizukuGranted || !userServiceReady) {
                connectShizuku()
                status = "Connect Shizuku and wait for UserService before reading."
                return
            }
            val service = remoteFileService ?: run {
                status = "UserService binder is not ready. Reconnect Shizuku."
                return
            }
            scope.launch {
                busy = true
                try {
                    val loaded = withContext(Dispatchers.IO) { service.readText(target) }
                    content = loaded
                    currentSource = OpenSource.SHIZUKU
                    activeDocumentUri = null
                    dirty = false
                    undoStack.clear()
                    redoStack.clear()
                    status = "File read through Shizuku UserService. Review before editing."
                } catch (error: Throwable) {
                    status = explainFileError("Read failed", error)
                } finally {
                    busy = false
                }
            }
        }

        fun probeConfigFolder() {
            val service = remoteFileService
            if (!userServiceReady || service == null) {
                status = "QuickEditX UserService is not connected."
                return
            }
            val target = path.trim()
            scope.launch {
                busy = true
                folderProbePassed = false
                try {
                    val report = withContext(Dispatchers.IO) { service.diagnoseParentWrite(target) }
                    folderProbePassed = report.contains("PASS:")
                    status = report
                } catch (error: Throwable) {
                    folderProbePassed = false
                    status = "Folder permission test failed: " + (error.message ?: error.javaClass.simpleName)
                } finally {
                    busy = false
                }
            }
        }

        fun installReplacement() {
            val service = remoteFileService
            if (!userServiceReady || service == null) {
                status = "QuickEditX UserService is not connected."
                return
            }
            if (content.isBlank()) {
                status = "Editor is empty. Paste or write the INI content before replacing the locked file."
                return
            }
            val target = path.trim()
            val newContent = content
            scope.launch {
                busy = true
                try {
                    val report = withContext(Dispatchers.IO) { service.replaceLockedFile(target, newContent) }
                    val marker = "Original preserved by rename at: "
                    lastOriginalBackup = if (report.contains(marker)) {
                        report.substringAfter(marker).substringBefore(". New file uid=")
                    } else ""
                    folderProbePassed = true
                    dirty = false
                    currentSource = OpenSource.SHIZUKU
                    status = report
                } catch (error: Throwable) {
                    status = "Locked-file replacement failed safely: " + (error.message ?: error.javaClass.simpleName)
                } finally {
                    busy = false
                    showReplaceConfirm = false
                }
            }
        }

        fun restoreOriginalConfig() {
            val service = remoteFileService
            if (!userServiceReady || service == null || lastOriginalBackup.isBlank()) {
                status = "No restorable original backup is registered in this session."
                return
            }
            val target = path.trim()
            val backup = lastOriginalBackup
            scope.launch {
                busy = true
                try {
                    status = withContext(Dispatchers.IO) { service.restoreOriginal(target, backup) }
                    lastOriginalBackup = ""
                    dirty = false
                    currentSource = OpenSource.NONE
                } catch (error: Throwable) {
                    status = "Restore failed: " + (error.message ?: error.javaClass.simpleName)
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
                        status = "Document URI is missing. Use Save As."
                        return
                    }
                    scope.launch {
                        busy = true
                        try {
                            withContext(Dispatchers.IO) { saveSafDocument(uri, content) }
                            dirty = false
                            status = "File saved and verified through document provider. A private safety backup was retained."
                        } catch (error: Throwable) {
                            status = "Save failed: " + (error.message ?: error.javaClass.simpleName)
                        } finally {
                            busy = false
                        }
                    }
                }
                OpenSource.SHIZUKU -> {
                    val service = remoteFileService
                    if (!shizukuConnected || !shizukuGranted || !userServiceReady || service == null) {
                        status = "Shizuku UserService is disconnected. Reconnect before saving."
                        return
                    }
                    val target = path.trim()
                    val textToSave = content
                    scope.launch {
                        busy = true
                        try {
                            val saved = withContext(Dispatchers.IO) { service.writeText(target, textToSave) }
                            if (saved) {
                                dirty = false
                                status = "Saved. First backup retained beside the file as .quickeditx.bak."
                            } else {
                                status = "The UserService did not confirm the save."
                            }
                        } catch (error: Throwable) {
                            status = explainFileError("Save failed", error)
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
                                            !userServiceReady -> "Starting UserService"
                                            else -> "Connected • permission granted"
                                        },
                                        color = if (userServiceReady) Success else Warning,
                                        fontSize = 11.sp
                                    )
                                }
                                Button(
                                    onClick = { connectShizuku() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background)
                                ) { Text(if (userServiceReady) "Reconnect" else "Connect") }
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
                            Text("Open via SAF", fontSize = 11.sp)
                        }
                        OutlinedButton(onClick = { readWithShizuku() }, modifier = Modifier.weight(1f)) {
                            Text("Read via Shizuku", fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { probeConfigFolder() },
                            enabled = !busy && userServiceReady && path == DEFAULT_PUBG_CONFIG,
                            modifier = Modifier.weight(1f)
                        ) { Text("Test folder", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { showReplaceConfirm = true },
                            enabled = !busy && userServiceReady && folderProbePassed && path == DEFAULT_PUBG_CONFIG && content.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) { Text("Replace locked file", fontSize = 11.sp) }
                    }
                    Text(
                        when {
                            !folderProbePassed -> "Run Test folder first. This checks directory-entry permissions, not the locked file contents."
                            content.isBlank() -> "Folder test passed, but the editor is empty. The original 0600 file cannot be read by shell; paste the complete INI text before enabling replacement."
                            else -> "Folder test passed and editor has content. Replacement will keep the original in a restorable backup."
                        },
                        color = if (folderProbePassed && content.isNotBlank()) Success else Warning,
                        fontSize = 9.sp,
                        modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp)
                    )
                    if (lastOriginalBackup.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = { restoreOriginalConfig() },
                            enabled = !busy && userServiceReady,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Restore original PUBG config", fontSize = 11.sp) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { saveCurrent() },
                            enabled = !busy && (dirty || currentSource == OpenSource.NONE),
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Background)
                        ) { Text("Save", fontSize = 11.sp) }
                        OutlinedButton(
                            onClick = { saveAsDocument.launch("QuickEditX-copy.ini") },
                            enabled = !busy && content.isNotEmpty(),
                            modifier = Modifier.weight(1f)
                        ) { Text("Save copy / Export", fontSize = 11.sp) }
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("EDITOR", color = Accent, fontSize = 11.sp)
                        Spacer(Modifier.weight(1f))
                        Text(content.lineSequence().count().toString() + " lines", color = TextMuted, fontSize = 10.sp)
                        Spacer(Modifier.width(6.dp))
                        TextButton(onClick = { showFindReplace = true }) { Text("Find", color = Accent, fontSize = 11.sp) }
                        TextButton(onClick = {
                            if (undoStack.isNotEmpty()) {
                                redoStack.add(content)
                                content = undoStack.removeAt(undoStack.lastIndex)
                                dirty = true
                            }
                        }, enabled = undoStack.isNotEmpty()) { Text("Undo", color = Accent, fontSize = 11.sp) }
                        TextButton(onClick = {
                            if (redoStack.isNotEmpty()) {
                                undoStack.add(content)
                                content = redoStack.removeAt(redoStack.lastIndex)
                                dirty = true
                            }
                        }, enabled = redoStack.isNotEmpty()) { Text("Redo", color = Accent, fontSize = 11.sp) }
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
                        color = if (status.contains("failed", ignoreCase = true) || status.contains("denied", ignoreCase = true)) Error else TextMuted,
                        fontSize = 10.sp
                    )
                    Text(
                        "Shizuku UserService runs as shell, not root. Android file ownership and SELinux still apply.",
                        color = TextMuted,
                        fontSize = 9.sp
                    )
                }
            }
        }

        if (showReplaceConfirm) {
            AlertDialog(
                onDismissRequest = { showReplaceConfirm = false },
                title = { Text("Replace locked PUBG config?") },
                text = {
                    Text(
                        "QuickEditX cannot read the existing 0600 file. This operation will first rename the untouched original to a hidden .quickeditx-original backup, then install the editor text as a new 0660 file in the same folder. Close PUBG before continuing. You can restore the original from the backup button afterward. Continue only if the editor contains the complete INI you want the game to use."
                    )
                },
                confirmButton = {
                    TextButton(onClick = { installReplacement() }) { Text("Back up and replace") }
                },
                dismissButton = {
                    TextButton(onClick = { showReplaceConfirm = false }) { Text("Cancel") }
                }
            )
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

private fun explainFileError(action: String, error: Throwable): String {
    val detail = generateSequence(error) { it.cause }
        .mapNotNull { it.message }
        .firstOrNull()
        .orEmpty()
    return when {
        error is SecurityException || detail.contains("Permission denied", ignoreCase = true) ->
            action + ": Android denied the operation. Shizuku shell cannot override file ownership or mode 0600."
        else -> action + ": " + detail.ifBlank { error.javaClass.simpleName }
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
