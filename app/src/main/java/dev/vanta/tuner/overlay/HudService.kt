package dev.vanta.tuner.overlay

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import dev.vanta.tuner.MainActivity
import dev.vanta.tuner.R
import dev.vanta.tuner.VantaApp
import dev.vanta.tuner.core.Stats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class HudService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var ticker: Job? = null
    private lateinit var wm: WindowManager
    private lateinit var hud: HudView
    private lateinit var params: WindowManager.LayoutParams
    private val prefs by lazy { getSharedPreferences("vanta_store", MODE_PRIVATE) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundSafe()
        if (!addOverlay()) {
            stopSelf()
            return START_NOT_STICKY
        }
        ticker?.cancel()
        ticker = scope.launch {
            val app = application as VantaApp
            while (isActive) {
                val s = withContext(Dispatchers.IO) { runCatching { app.device.stats() }.getOrDefault(Stats()) }
                hud.update(s, app.device)
                delay(1000)
            }
        }
        return START_STICKY
    }

    private fun startForegroundSafe() {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 3, Intent(this, HudService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = Notification.Builder(this, VantaApp.CHANNEL_HUD)
            .setSmallIcon(R.drawable.ic_stat_vanta)
            .setContentTitle("VANTA · LIVE HUD")
            .setContentText("Drag to move · long-press to close")
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat_vanta), "STOP", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(ID, notification)
        }
    }

    private fun addOverlay(): Boolean {
        if (!android.provider.Settings.canDrawOverlays(this)) return false
        if (this::hud.isInitialized) return true
        hud = HudView(this)
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("hud_x", 24)
            y = prefs.getInt("hud_y", 160)
        }
        return runCatching {
            wm.addView(hud, params)
            attachDrag()
            true
        }.getOrElse { false }
    }

    private fun attachDrag() {
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val handler = Handler(Looper.getMainLooper())
        val close = Runnable { stopSelf() }
        hud.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    handler.postDelayed(close, 900)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (kotlin.math.abs(dx) > 12 || kotlin.math.abs(dy) > 12) {
                        moved = true
                        handler.removeCallbacks(close)
                    }
                    params.x = (startX + dx).toInt()
                    params.y = (startY + dy).toInt()
                    runCatching { wm.updateViewLayout(hud, params) }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(close)
                    if (moved) {
                        prefs.edit().putInt("hud_x", params.x).putInt("hud_y", params.y).apply()
                    }
                    true
                }
                else -> false
            }
        }
    }

    override fun onDestroy() {
        ticker?.cancel()
        if (this::hud.isInitialized) runCatching { wm.removeView(hud) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ID = 4111
        private const val ACTION_STOP = "dev.vanta.tuner.HUD_STOP"

        fun start(context: Context): Boolean = runCatching {
            context.startForegroundService(Intent(context, HudService::class.java))
            true
        }.getOrDefault(false)

        fun stop(context: Context) {
            context.stopService(Intent(context, HudService::class.java))
        }
    }
}

private class HudView(context: Context) : View(context) {
    private val mono = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    private val bold = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dp = resources.displayMetrics.density
    private var stats: Stats = Stats()
    private var down = "0 B/s"
    private var up = "0 B/s"
    private var thermal = "NONE"

    init {
        setBackgroundColor(Color.TRANSPARENT)
    }

    fun update(s: Stats, reader: dev.vanta.tuner.core.DeviceReader) {
        stats = s
        down = reader.fmtSpeed(s.netDown)
        up = reader.fmtSpeed(s.netUp)
        thermal = reader.thermalLabel(s.thermal)
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Wide enough for a value column that never collides with its label.
        setMeasuredDimension((238 * dp).roundToInt(), (184 * dp).roundToInt())
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(238, 0, 0, 0)
        canvas.drawRect(0f, 0f, w, h, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f * dp
        paint.color = Color.argb(150, 245, 245, 245)
        canvas.drawRect(0.5f * dp, 0.5f * dp, w - 0.5f * dp, h - 0.5f * dp, paint)

        // Instrument-panel spine.
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, 2f * dp, h, paint)

        val pad = 12f * dp
        val right = w - pad

        // Header: mark, title, live refresh.
        paint.style = Paint.Style.FILL
        paint.typeface = bold
        paint.textSize = 10f * dp
        paint.letterSpacing = 0.16f
        paint.color = Color.WHITE
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("VANTA", pad, 18f * dp, paint)

        paint.typeface = mono
        paint.textSize = 7f * dp
        paint.letterSpacing = 0.12f
        paint.color = Color.argb(170, 255, 255, 255)
        canvas.drawText("LIVE", pad + 46f * dp, 18f * dp, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.textSize = 8f * dp
        paint.color = Color.argb(200, 255, 255, 255)
        canvas.drawText("${stats.refresh.roundToInt()} HZ", right, 18f * dp, paint)
        paint.textAlign = Paint.Align.LEFT

        paint.strokeWidth = 1f * dp
        paint.color = Color.argb(70, 255, 255, 255)
        canvas.drawLine(pad, 25f * dp, right, 25f * dp, paint)

        // Four telemetry rows with a dedicated value column and a rule beneath.
        row(canvas, pad, right, 44f * dp, "CPU", "${stats.cpu}%", stats.cpu / 100f)
        row(
            canvas, pad, right, 68f * dp, "RAM",
            "${gb(stats.ramUsed)}/${gb(stats.ramTotal)} GB",
            if (stats.ramTotal > 0) stats.ramUsed.toFloat() / stats.ramTotal else 0f
        )
        row(
            canvas, pad, right, 92f * dp, "BAT",
            "${stats.battery}%  ${"%.1f".format(stats.tempC)}C",
            stats.battery / 100f
        )
        row(canvas, pad, right, 116f * dp, "NET", "↓$down  ↑$up", -1f)

        // Footer: thermal state and the close gesture.
        paint.typeface = mono
        paint.textSize = 6.8f * dp
        paint.letterSpacing = 0.08f
        paint.color = Color.argb(160, 255, 255, 255)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText("THERMAL $thermal · ${stats.cores.size} CORES", pad, h - 10f * dp, paint)
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText("HOLD TO CLOSE", right, h - 10f * dp, paint)
        paint.textAlign = Paint.Align.LEFT
    }

    private fun row(
        canvas: Canvas,
        x: Float,
        right: Float,
        y: Float,
        label: String,
        value: String,
        bar: Float
    ) {
        paint.typeface = bold
        paint.textSize = 7.5f * dp
        paint.letterSpacing = 0.12f
        paint.color = Color.argb(155, 255, 255, 255)
        paint.textAlign = Paint.Align.LEFT
        canvas.drawText(label, x, y, paint)

        // Right-aligned value, auto-fitted so long network/RAM strings stay inside.
        paint.typeface = mono
        paint.letterSpacing = 0f
        paint.color = Color.WHITE
        val available = right - (x + 38f * dp)
        var size = 10.5f * dp
        paint.textSize = size
        while (size > 7f * dp && paint.measureText(value) > available) {
            size -= 0.25f * dp
            paint.textSize = size
        }
        paint.textAlign = Paint.Align.RIGHT
        canvas.drawText(value, right, y, paint)
        paint.textAlign = Paint.Align.LEFT

        // Rule and fill bar sit below the row, so they never overlap the text.
        val lineY = y + 6f * dp
        paint.strokeWidth = 1.4f * dp
        paint.color = Color.argb(45, 255, 255, 255)
        canvas.drawLine(x, lineY, right, lineY, paint)
        if (bar >= 0f) {
            paint.color = Color.argb(225, 255, 255, 255)
            canvas.drawLine(x, lineY, x + (right - x) * bar.coerceIn(0f, 1f), lineY, paint)
        }
    }

    private fun gb(bytes: Long): String = "%.1f".format(bytes / 1024.0 / 1024.0 / 1024.0)
}
