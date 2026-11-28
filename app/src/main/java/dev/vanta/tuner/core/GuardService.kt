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
import dev.vanta.tuner.MainActivity
import dev.vanta.tuner.VantaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground countdown that reverts risky display changes if the user does not
 * explicitly keep them. It survives the activity being backgrounded or killed.
 */
class GuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    private val store get() = (application as VantaApp).store
    private val engine get() = (application as VantaApp).engine

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_KEEP -> {
                store.clearPending()
                store.clearDisplaySnapshot()
                notifyFinal("Changes kept.")
                stopSoon()
                return START_NOT_STICKY
            }
            ACTION_REVERT -> {
                job?.cancel()
                scope.launch {
                    val out = withContext(Dispatchers.IO) { engine.revertPending() }
                    notifyFinal(out.message)
                    stopSoon()
                }
                return START_NOT_STICKY
            }
            else -> {
                val kind = intent?.getStringExtra(EXTRA_KIND) ?: "tweaks"
                val label = intent?.getStringExtra(EXTRA_LABEL) ?: "Change"
                val ids = intent?.getStringArrayListExtra(EXTRA_IDS) ?: arrayListOf()
                val seconds = intent?.getIntExtra(EXTRA_SECONDS, 15) ?: 15
                val existing = store.pending()
                if (existing == null || existing.label != label) {
                    store.setPending(
                        Pending(kind, ids, System.currentTimeMillis() + seconds * 1000L, label)
                    )
                }
                startGuard()
                countdown()
            }
        }
        return START_NOT_STICKY
    }

    private fun startGuard() {
        val notification = buildNotification("Preparing guard…", null)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, notification)
        }
    }

    private fun countdown() {
        job?.cancel()
        job = scope.launch {
            while (true) {
                val pending = store.pending() ?: run {
                    stopSoon()
                    return@launch
                }
                val left = pending.secondsLeft()
                if (left <= 0) {
                    val out = withContext(Dispatchers.IO) { engine.revertPending() }
                    notifyFinal(out.message)
                    stopSoon()
                    return@launch
                }
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(ID, buildNotification("Auto-revert in ${left}s · ${pending.label}", pending))
                delay(1000)
            }
        }
    }

    private fun buildNotification(text: String, pending: Pending?): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val keep = PendingIntent.getService(
            this, 1,
            Intent(this, GuardService::class.java).setAction(ACTION_KEEP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val revert = PendingIntent.getService(
            this, 2,
            Intent(this, GuardService::class.java).setAction(ACTION_REVERT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(this, VantaApp.CHANNEL_GUARD)
            .setSmallIcon(dev.vanta.tuner.R.drawable.ic_stat_vanta)
            .setContentTitle("VANTA · SAFETY GUARD")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
        if (pending != null) {
            val icon = Icon.createWithResource(this, dev.vanta.tuner.R.drawable.ic_stat_vanta)
            builder.addAction(Notification.Action.Builder(icon, "KEEP", keep).build())
            builder.addAction(Notification.Action.Builder(icon, "REVERT NOW", revert).build())
        }
        return builder.build()
    }

    private fun notifyFinal(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        val n = Notification.Builder(this, VantaApp.CHANNEL_GUARD)
            .setSmallIcon(dev.vanta.tuner.R.drawable.ic_stat_vanta)
            .setContentTitle("VANTA · SAFETY GUARD")
            .setContentText(text)
            .setOngoing(false)
            .setAutoCancel(true)
            .build()
        nm.notify(ID + 1, n)
    }

    private fun stopSoon() {
        scope.launch {
            delay(1200)
            if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        job?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID = 4110
        private const val ACTION_KEEP = "dev.vanta.tuner.KEEP"
        private const val ACTION_REVERT = "dev.vanta.tuner.REVERT"
        private const val EXTRA_KIND = "kind"
        private const val EXTRA_IDS = "ids"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_SECONDS = "seconds"

        fun start(context: Context, kind: String, ids: List<String>, label: String, seconds: Int) {
            val intent = Intent(context, GuardService::class.java).apply {
                putExtra(EXTRA_KIND, kind)
                putStringArrayListExtra(EXTRA_IDS, ArrayList(ids))
                putExtra(EXTRA_LABEL, label)
                putExtra(EXTRA_SECONDS, seconds)
            }
            runCatching { context.startForegroundService(intent) }
        }

        fun keep(context: Context) {
            val intent = Intent(context, GuardService::class.java).setAction(ACTION_KEEP)
            runCatching { context.startService(intent) }
        }

        fun revertNow(context: Context) {
            val intent = Intent(context, GuardService::class.java).setAction(ACTION_REVERT)
            runCatching { context.startService(intent) }
        }

        fun cancel(context: Context) {
            context.stopService(Intent(context, GuardService::class.java))
        }
    }
}
