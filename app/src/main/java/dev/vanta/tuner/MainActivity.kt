package dev.vanta.tuner

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import dev.vanta.tuner.core.ShellMode
import dev.vanta.tuner.ui.BottomBar
import dev.vanta.tuner.ui.BrainScreen
import dev.vanta.tuner.ui.BusyBar
import dev.vanta.tuner.ui.ConfirmDialog
import dev.vanta.tuner.ui.ConsoleScreen
import dev.vanta.tuner.ui.DbScreen
import dev.vanta.tuner.ui.GamesScreen
import dev.vanta.tuner.ui.LocalV
import dev.vanta.tuner.ui.MonitorScreen
import dev.vanta.tuner.ui.Onboarding
import dev.vanta.tuner.ui.PendingBar
import dev.vanta.tuner.ui.SettingsScreen
import dev.vanta.tuner.ui.ShellScreen
import dev.vanta.tuner.ui.ToastBar
import dev.vanta.tuner.ui.TopBar
import dev.vanta.tuner.ui.TuneScreen
import dev.vanta.tuner.ui.UpdateDialog
import dev.vanta.tuner.ui.VantaSheets
import dev.vanta.tuner.ui.VantaTheme
import dev.vanta.tuner.ui.AppsScreen
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {

    private val vm: VantaViewModel by viewModels()

    private val permissionListener = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            if (requestCode == SHIZUKU_REQUEST) {
                vm.onShizukuResult(grantResult == PackageManager.PERMISSION_GRANTED)
            }
        }
    }

    private val binderReceived = object : Shizuku.OnBinderReceivedListener {
        override fun onBinderReceived() {
            vm.refreshShell()
        }
    }

    private val binderDead = object : Shizuku.OnBinderDeadListener {
        override fun onBinderDead() {
            vm.refreshShell()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        runCatching {
            Shizuku.addRequestPermissionResultListener(permissionListener)
            Shizuku.addBinderReceivedListener(binderReceived)
            Shizuku.addBinderDeadListener(binderDead)
        }
        setContent { VantaRoot(vm) }
    }

    override fun onDestroy() {
        runCatching {
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            Shizuku.removeBinderReceivedListener(binderReceived)
            Shizuku.removeBinderDeadListener(binderDead)
        }
        super.onDestroy()
    }

    companion object {
        const val SHIZUKU_REQUEST = 1001
    }
}

@Composable
fun VantaRoot(vm: VantaViewModel) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current

    SideEffect {
        val activity = ctx as? ComponentActivity ?: return@SideEffect
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = vm.paper
            isAppearanceLightNavigationBars = vm.paper
        }
    }

    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vm.onboarding, vm.pending) {
        if (VantaViewModel.previewMode) return@LaunchedEffect
        if (askedNotifications || Build.VERSION.SDK_INT < 33) return@LaunchedEffect
        if (vm.onboarding && vm.pending == null) return@LaunchedEffect
        askedNotifications = true
        val granted = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    var lastOverlayToken by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(vm.overlayToken) {
        if (vm.overlayToken <= lastOverlayToken) return@LaunchedEffect
        lastOverlayToken = vm.overlayToken
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${ctx.packageName}")
        )
        runCatching { ctx.startActivity(intent) }
            .onFailure { vm.flash("Open Settings › Apps › Special access › Display over other apps.") }
    }

    BackHandler(enabled = vm.settingsOpen) { vm.settingsOpen = false }
    BackHandler(enabled = !vm.settingsOpen && vm.tab != Tab.CONSOLE) { vm.goTo(Tab.CONSOLE) }

    VantaTheme(paper = vm.paper) {
        val c = LocalV.current
        Box(Modifier.fillMaxSize().background(c.bg)) {
            Column(Modifier.fillMaxSize().imePadding().animateContentSize()) {
                if (vm.settingsOpen) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        SettingsScreen(vm) { vm.settingsOpen = false }
                    }
                    Box(Modifier.navigationBarsPadding()) { StatusStack(vm) }
                } else {
                    TopBar(
                        status = when (vm.shellMode) {
                            ShellMode.SHIZUKU -> "SHIZUKU"
                            ShellMode.ROOT -> "ROOT"
                            ShellMode.NONE -> "CONNECT"
                        },
                        online = vm.shellMode != ShellMode.NONE,
                        onStatus = {
                            if (vm.shellMode == ShellMode.NONE) {
                                if (dev.vanta.tuner.core.Shell.shizukuAlive()) vm.requestShizukuPermission()
                                else vm.requestOpenShizuku()
                            } else {
                                vm.shellTest()
                            }
                        },
                        onSettings = { vm.settingsOpen = true }
                    )
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        Crossfade(targetState = vm.tab, label = "vanta-tab") { target ->
                            when (target) {
                                Tab.CONSOLE -> ConsoleScreen(vm)
                                Tab.TUNE -> TuneScreen(vm)
                                Tab.APPS -> AppsScreen(vm)
                                Tab.MONITOR -> MonitorScreen(vm)
                                Tab.SHELL -> ShellScreen(vm)
                                Tab.DB -> DbScreen(vm)
                                Tab.BRAIN -> BrainScreen(vm)
                                Tab.GAMES -> GamesScreen(vm)
                            }
                        }
                    }
                    StatusStack(vm)
                    BottomBar(vm.tab) { tab ->
                        if (vm.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        vm.goTo(tab)
                    }
                }
            }

            if (vm.onboarding) Onboarding(vm)
            VantaSheets(vm)
            ConfirmDialog(vm)
            UpdateDialog(vm)
        }
    }
}

@Composable
private fun StatusStack(vm: VantaViewModel) {
    Column(Modifier.fillMaxWidth()) {
        BusyBar(vm)
        if (vm.pending != null) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { PendingBar(vm) }
        }
        ToastBar(vm)
    }
}
