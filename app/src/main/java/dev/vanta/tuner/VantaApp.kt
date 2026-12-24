package dev.vanta.tuner

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import dev.vanta.tuner.core.DeviceReader
import dev.vanta.tuner.core.Store
import dev.vanta.tuner.core.TweakEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class VantaApp : Application() {
    lateinit var store: Store
        private set
    lateinit var device: DeviceReader
        private set
    lateinit var engine: TweakEngine
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        store = Store.get(this)
        device = DeviceReader(this)
        engine = TweakEngine(this, store, device)
        createChannels()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_GUARD, "Safety guard", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Countdown and revert notifications for risky changes"
                setShowBadge(false)
                enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_HUD, "Live HUD", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Keeps the floating hardware monitor running"
                setShowBadge(false)
                enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_GAME_GUARD, "Game scale guard", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows when VANTA is watching and restoring a game's Custom Mode resolution scale"
                setShowBadge(false)
                enableVibration(false)
            }
        )
    }

    companion object {
        const val CHANNEL_GUARD = "guard"
        const val CHANNEL_HUD = "hud"
        const val CHANNEL_GAME_GUARD = "game_scale_guard"
    }
}
