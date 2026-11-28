package dev.vanta.tuner.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.vanta.tuner.VantaApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * If a guarded change was still pending when the phone rebooted, try to undo it
 * once Shizuku/root is reachable again. Failure keeps the pending record so the
 * next app launch can finish the job.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED
        ) return
        val pendingResult = goAsync()
        val app = context.applicationContext as VantaApp
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val p = app.store.pending()
                if (p != null && p.deadline <= System.currentTimeMillis()) {
                    app.engine.revertPending()
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
