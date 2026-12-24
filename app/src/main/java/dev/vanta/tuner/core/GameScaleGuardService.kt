package dev.vanta.tuner.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import dev.vanta.tuner.MainActivity
import dev.vanta.tuner.R
import dev.vanta.tuner.VantaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Optional, visible enforcement for ROMs that overwrite GameManager's Custom Mode
 * intervention after a game session. It never claims the setting is immutable:
 * it reads the system value and reapplies the saved profile while Shizuku/root works.
 */
class GameScaleGuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null

    private val store get() = (application as VantaApp).store
    private val games get() = GameStore.get(store)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            store.gameGuardPackage = null
            monitorJob?.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val pkg = store.gameGuardPackage
        if (pkg.isNullOrBlank()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        startAsForeground("Starting scale guard for $pkg…")
        if (monitorJob?.isActive != true) {
            monitorJob = scope.launch { monitorLoop() }
        }
        return START_STICKY
    }

    private suspend fun monitorLoop() {
        while (currentCoroutineContext().isActive) {
            val pkg = store.gameGuardPackage
            if (pkg.isNullOrBlank()) break

            val cfg = store.gameConfig(pkg)
            if (cfg == null) {
                updateNotification("No saved game profile for $pkg")
                delay(CHECK_INTERVAL_MS)
                continue
            }

            if (Shell.refresh() == ShellMode.NONE) {
                updateNotification("Shizuku/root unavailable · waiting")
                delay(CHECK_INTERVAL_MS)
                continue
            }

            val read = Shell.exec(
                "cmd game list-configs $pkg 2>&1; echo __VANTA_MODE_SPLIT__; cmd game list-modes $pkg 2>&1",
                15_000
            )
            val split = read.out.indexOf(MODE_SPLIT)
            val configText = if (split >= 0) read.out.substring(0, split) else read.out
            val modeText = if (split >= 0) read.out.substring(split + MODE_SPLIT.length) else ""

            if (!read.ok || !modeText.contains("custom", ignoreCase = true)) {
                updateNotification("Custom Game Mode unavailable · waiting")
                delay(CHECK_INTERVAL_MS)
                continue
            }

            val currentScale = parseCustomModeScale(configText)
            val customSelected = modeText.contains("current mode: custom", ignoreCase = true)
            if (currentScale == cfg.downscale && customSelected) {
                updateNotification("Custom Mode · scale \${cfg.downscale} verified")
            } else {
                val target = cfg.copy(mode = 4)
                val applied = games.apply(target, CommandMode.DEFAULT)
                val after = applied.readback ?: games.read(pkg)
                val restoredScale = parseCustomModeScale(after.configs)
                val restoredMode = after.modes.contains("current mode: custom", ignoreCase = true)
                if (restoredScale == cfg.downscale && restoredMode) {
                    updateNotification("System reset detected · scale \${cfg.downscale} restored")
                } else {
                    updateNotification("System is overriding scale · retrying")
                }
            }
            delay(CHECK_INTERVAL_MS)
        }

        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startAsForeground(text: String) {
        val n = buildNotification(text)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIFICATION_ID,
                n,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun updateNotification(text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, GameScaleGuardService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icon = Icon.createWithResource(this, R.drawable.ic_stat_vanta)
        return Notification.Builder(this, VantaApp.CHANNEL_GAME_GUARD)
            .setSmallIcon(R.drawable.ic_stat_vanta)
            .setContentTitle("VANTA · GAME SCALE GUARD")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(Notification.Action.Builder(icon, "STOP", stop).build())
            .build()
    }

    override fun onDestroy() {
        monitorJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4120
        private const val CHECK_INTERVAL_MS = 12_000L
        private const val MODE_SPLIT = "__VANTA_MODE_SPLIT__"
        private const val ACTION_STOP = "dev.vanta.tuner.GAME_SCALE_GUARD_STOP"

        fun start(context: Context, pkg: String): Boolean {
            if (!pkg.matches(Regex("[A-Za-z0-9_.]+"))) return false
            val app = context.applicationContext as? VantaApp ?: return false
            app.store.gameGuardPackage = pkg
            return runCatching {
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, GameScaleGuardService::class.java)
                )
                true
            }.getOrElse {
                app.store.gameGuardPackage = null
                false
            }
        }

        fun stop(context: Context) {
            val app = context.applicationContext as? VantaApp
            app?.store?.gameGuardPackage = null
            runCatching { context.stopService(Intent(context, GameScaleGuardService::class.java)) }
        }
    }
}
