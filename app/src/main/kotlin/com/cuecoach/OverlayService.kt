package com.cuecoach

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.cuecoach.engine.DetectedTable
import com.cuecoach.engine.FrameDetector
import com.cuecoach.engine.Shot
import com.cuecoach.engine.ShotSolver
import com.cuecoach.engine.Table
import com.cuecoach.engine.Vec
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min

/**
 * Foreground service that captures frames via MediaProjection, detects the 8-ball pool table,
 * and renders a transparent, non-touchable (pass-through) aiming guide overlay on top of the game.
 */
class OverlayService : Service() {
    private lateinit var windowManager: WindowManager
    private lateinit var prefs: OverlayPrefs
    private lateinit var overlayView: OverlayCanvasView
    private var bubbleView: View? = null

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private val processing = AtomicBoolean(false)

    private var screenW = 1280
    private var screenH = 720
    private var screenDpi = 320

    private var lastDetected: DetectedTable? = null
    private var lastShots: List<Shot> = emptyList()
    private var selectedShot = 0
    private var lastGameCheckMs = 0L
    private var gameActive = true
    private var lastFrameMs = 0L

    override fun onCreate() {
        super.onCreate()
        prefs = OverlayPrefs(this)
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        overlayView = OverlayCanvasView(this)
        isRunning = true
        updateScreenMetrics()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TOGGLE -> {
                prefs.enabled = !prefs.enabled
                refreshVisibility()
                return START_STICKY
            }
            ACTION_NEXT_SHOT -> {
                if (lastShots.isNotEmpty()) {
                    selectedShot = (selectedShot + 1) % lastShots.size
                    pushShotToOverlay()
                }
                return START_STICKY
            }
            ACTION_REFRESH -> {
                refreshVisibility()
                updateBubble()
                pushShotToOverlay()
                return START_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        attachOverlayWindow()
        updateBubble()

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        @Suppress("DEPRECATION")
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode == Activity.RESULT_OK && resultData != null) {
            startProjection(resultCode, resultData)
        }

        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        stopProjection()
        detachOverlayWindow()
        detachBubble()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun updateScreenMetrics() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        screenW = max(metrics.widthPixels, metrics.heightPixels)
        screenH = min(metrics.widthPixels, metrics.heightPixels)
        screenDpi = metrics.densityDpi
    }

    private fun startForegroundNotification() {
        val channelId = "cuecoach_overlay"
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(channelId, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW),
        )

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val toggleIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = Notification.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_tile)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(openIntent)
            .addAction(Notification.Action.Builder(null, getString(R.string.overlay_toggle), toggleIntent).build())
            .addAction(Notification.Action.Builder(null, getString(R.string.overlay_stop), stopIntent).build())
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun attachOverlayWindow() {
        if (overlayView.windowToken != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        windowManager.addView(overlayView, params)
        refreshVisibility()
    }

    private fun detachOverlayWindow() {
        if (overlayView.windowToken != null) {
            windowManager.removeView(overlayView)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun updateBubble() {
        if (!prefs.showMiniBubble) {
            detachBubble()
            return
        }
        if (bubbleView != null) return

        val toggleBtn = TextView(this).apply {
            text = if (prefs.enabled) "ON" else "OFF"
            setTextColor(Color.WHITE)
            textSize = 12f
            setPadding(24, 14, 18, 14)
        }
        val nextBtn = TextView(this).apply {
            text = "NEXT"
            setTextColor(Color.rgb(255, 214, 64))
            textSize = 12f
            setPadding(12, 14, 24, 14)
            setOnClickListener {
                if (lastShots.isNotEmpty()) {
                    selectedShot = (selectedShot + 1) % lastShots.size
                    pushShotToOverlay()
                }
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GlassUi.floatingBubble(this@OverlayService)
            addView(toggleBtn)
            addView(nextBtn)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 140
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        toggleBtn.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (kotlin.math.abs(dx) > 8 || kotlin.math.abs(dy) > 8) moved = true
                    params.x = startX + dx
                    params.y = startY + dy
                    windowManager.updateViewLayout(container, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        prefs.enabled = !prefs.enabled
                        toggleBtn.text = if (prefs.enabled) "ON" else "OFF"
                        refreshVisibility()
                    }
                    true
                }
                else -> false
            }
        }

        bubbleView = container
        windowManager.addView(container, params)
    }

    private fun detachBubble() {
        bubbleView?.let {
            if (it.windowToken != null) windowManager.removeView(it)
        }
        bubbleView = null
    }

    private fun refreshVisibility() {
        overlayView.visibility = if (prefs.enabled && gameActive) View.VISIBLE else View.GONE
        overlayView.overlayOpacity = prefs.opacity
        overlayView.invalidate()
    }

    private fun startProjection(resultCode: Int, resultData: Intent) {
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, resultData) ?: return
        mediaProjection = projection

        val thread = HandlerThread("CueCoachCapture").apply { start() }
        captureThread = thread
        val handler = Handler(thread.looper)
        captureHandler = handler

        val captureW = 480
        val captureH = max(240, (captureW * screenH) / max(1, screenW))
        val reader = ImageReader.newInstance(captureW, captureH, PixelFormat.RGBA_8888, 2)
        imageReader = reader

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                mainHandler.post { stopSelf() }
            }
        }, handler)

        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastGameCheckMs > 1500L) {
                    lastGameCheckMs = now
                    val active = !prefs.autoPauseOutsideGame ||
                        GameDetector.isTargetGameForeground(this, prefs.targetPackage)
                    if (active != gameActive) {
                        gameActive = active
                        mainHandler.post { refreshVisibility() }
                    }
                }
                if (!prefs.enabled || !gameActive) return@setOnImageAvailableListener
                if (now - lastFrameMs < FRAME_INTERVAL_MS) return@setOnImageAvailableListener
                if (!processing.compareAndSet(false, true)) return@setOnImageAvailableListener
                lastFrameMs = now

                val plane = image.planes[0]
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val w = image.width
                val h = image.height
                val argb = IntArray(w * h)
                var outIdx = 0
                for (y in 0 until h) {
                    val rowOffset = y * rowStride
                    for (x in 0 until w) {
                        val idx = rowOffset + x * pixelStride
                        val red = buffer.get(idx).toInt() and 0xFF
                        val green = buffer.get(idx + 1).toInt() and 0xFF
                        val blue = buffer.get(idx + 2).toInt() and 0xFF
                        argb[outIdx++] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                    }
                }

                val detected = FrameDetector.detect(argb, w, h)
                val shots = if (detected != null) ShotSolver.solve(detected.cue, detected.balls) else emptyList()
                mainHandler.post {
                    val prevBest = lastShots.getOrNull(selectedShot)
                    lastDetected = detected
                    lastShots = shots
                    selectedShot = if (shots.isEmpty()) {
                        0
                    } else if (prevBest != null && selectedShot == 0) {
                        // Mild hysteresis: keep current auto-best unless a clearly better shot appears.
                        val matchIdx = shots.indexOfFirst {
                            it.pocket.name == prevBest.pocket.name &&
                                it.ghost.distanceTo(prevBest.ghost) < Table.BALL_RADIUS * 2.5
                        }
                        if (matchIdx > 0 && shots[matchIdx].difficulty <= shots[0].difficulty + 4.0) {
                            matchIdx
                        } else {
                            0
                        }
                    } else {
                        selectedShot.coerceIn(0, shots.size - 1)
                    }
                    pushShotToOverlay()
                }
            } finally {
                image.close()
                processing.set(false)
            }
        }, handler)

        virtualDisplay = projection.createVirtualDisplay(
            "CueCoachCapture",
            captureW,
            captureH,
            screenDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler,
        )
    }

    private fun stopProjection() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        mediaProjection?.stop()
        mediaProjection = null
        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    private fun pushShotToOverlay() {
        overlayView.overlayOpacity = prefs.opacity
        overlayView.detected = lastDetected
        overlayView.shot = lastShots.getOrNull(selectedShot)
        overlayView.runnerUp = if (lastShots.size > 1) lastShots[if (selectedShot == 0) 1 else 0] else null
        overlayView.invalidate()
    }

    companion object {
        const val ACTION_STOP = "com.cuecoach.overlay.STOP"
        const val ACTION_TOGGLE = "com.cuecoach.overlay.TOGGLE"
        const val ACTION_NEXT_SHOT = "com.cuecoach.overlay.NEXT_SHOT"
        const val ACTION_REFRESH = "com.cuecoach.overlay.REFRESH"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val NOTIFICATION_ID = 8008
        private const val FRAME_INTERVAL_MS = 140L

        @Volatile
        var isRunning: Boolean = false
            private set
    }
}

/** Transparent, touch-pass-through 2027 HUD canvas drawn directly over the 8-ball pool table. */
private class OverlayCanvasView(context: Context) : View(context) {
    var detected: DetectedTable? = null
    var shot: Shot? = null
    var runnerUp: Shot? = null
    var overlayOpacity: Float = 0.78f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val d = detected ?: return
        val s = shot ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val alpha = (overlayOpacity.coerceIn(0.1f, 1.0f) * 255f).toInt()
        val bounds = d.bounds
        val ballRadiusPx = (bounds.height * (Table.BALL_RADIUS / Table.HEIGHT) * h).toFloat()
        val lineW = max(3f, ballRadiusPx * 0.24f)

        fun sx(tablePoint: Vec): Float = (bounds.toNormalized(tablePoint).x * w).toFloat()
        fun sy(tablePoint: Vec): Float = (bounds.toNormalized(tablePoint).y * h).toFloat()

        // Subtle luminous cyan table alignment frame.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(2f, lineW * 0.5f)
        paint.pathEffect = null
        paint.color = Color.argb((alpha * 0.42f).toInt(), 56, 232, 255)
        canvas.drawRect(
            (bounds.left * w).toFloat(),
            (bounds.top * h).toFloat(),
            (bounds.right * w).toFloat(),
            (bounds.bottom * h).toFloat(),
            paint,
        )

        // Subtle runner-up preview (2nd-best option).
        runnerUp?.let { r ->
            paint.color = Color.argb((alpha * 0.25f).toInt(), 255, 255, 255)
            paint.strokeWidth = lineW * 0.7f
            paint.pathEffect = DashPathEffect(floatArrayOf(ballRadiusPx * 0.8f, ballRadiusPx * 0.9f), 0f)
            canvas.drawLine(sx(d.cue), sy(d.cue), sx(r.ghost), sy(r.ghost), paint)
            paint.pathEffect = null
        }

        // Cue stick alignment glow + core.
        val aim = (s.ghost - d.cue).unit()
        val stickStart = d.cue - aim * 60.0
        val stickEnd = d.cue - aim * 540.0
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = lineW * 2.9f
        paint.color = Color.argb((alpha * 0.30f).toInt(), 255, 198, 120)
        canvas.drawLine(sx(stickStart), sy(stickStart), sx(stickEnd), sy(stickEnd), paint)
        paint.strokeWidth = lineW * 1.8f
        paint.color = Color.argb(alpha, 225, 178, 114)
        canvas.drawLine(sx(stickStart), sy(stickStart), sx(stickEnd), sy(stickEnd), paint)

        // Glowing aim line + ghost-ball crosshair reticle.
        paint.strokeWidth = lineW * 2.4f
        paint.color = Color.argb((alpha * 0.32f).toInt(), 56, 232, 255)
        canvas.drawLine(sx(d.cue), sy(d.cue), sx(s.ghost), sy(s.ghost), paint)
        paint.strokeWidth = lineW
        paint.color = Color.argb(alpha, 255, 255, 255)
        canvas.drawLine(sx(d.cue), sy(d.cue), sx(s.ghost), sy(s.ghost), paint)

        val gx = sx(s.ghost)
        val gy = sy(s.ghost)
        paint.strokeWidth = lineW * 2.1f
        paint.color = Color.argb((alpha * 0.38f).toInt(), 56, 232, 255)
        canvas.drawCircle(gx, gy, ballRadiusPx, paint)
        paint.strokeWidth = lineW
        paint.color = Color.argb(alpha, 255, 255, 255)
        canvas.drawCircle(gx, gy, ballRadiusPx, paint)
        paint.strokeWidth = max(2f, lineW * 0.55f)
        paint.color = Color.argb((alpha * 0.85f).toInt(), 56, 232, 255)
        canvas.drawLine(gx - ballRadiusPx * 0.45f, gy, gx + ballRadiusPx * 0.45f, gy, paint)
        canvas.drawLine(gx, gy - ballRadiusPx * 0.45f, gx, gy + ballRadiusPx * 0.45f, paint)

        // Object ball path to pocket (glow + crisp gold/coral core).
        val mainColor = if (s.scratchRisk) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_GOLD
        path.rewind()
        s.objectPath.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p), sy(p)) else path.lineTo(sx(p), sy(p))
        }
        paint.strokeWidth = lineW * 2.4f
        paint.color = Color.argb((alpha * 0.32f).toInt(), Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor))
        canvas.drawPath(path, paint)
        paint.strokeWidth = lineW
        paint.color = Color.argb(alpha, Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor))
        canvas.drawPath(path, paint)

        val px = sx(s.pocket.target)
        val py = sy(s.pocket.target)
        val pr = (bounds.height * (Table.CAPTURE_RADIUS / Table.HEIGHT) * h).toFloat()
        paint.strokeWidth = lineW * 2.0f
        paint.color = Color.argb((alpha * 0.35f).toInt(), Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor))
        canvas.drawCircle(px, py, pr * 1.12f, paint)
        paint.strokeWidth = lineW
        paint.color = Color.argb(alpha, Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor))
        canvas.drawCircle(px, py, pr * 1.05f, paint)

        // Dashed cue-ball path after contact (coral = scratch risk, cyan = safe).
        val afterColor = if (s.scratchRisk) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_CYAN
        paint.color = Color.argb(alpha, Color.red(afterColor), Color.green(afterColor), Color.blue(afterColor))
        paint.pathEffect = DashPathEffect(floatArrayOf(ballRadiusPx * 1.1f, ballRadiusPx * 0.9f), 0f)
        val afterStart = s.cuePathAfter.first()
        val afterEnd = s.cuePathAfter.last()
        canvas.drawLine(sx(afterStart), sy(afterStart), sx(afterEnd), sy(afterEnd), paint)
        paint.pathEffect = null

        // Compact frosted-glass auto-coaching pill at the top-center of the detected table.
        val label = "${s.tier} · ${s.confidence}% · ${s.advice}"
        paint.style = Paint.Style.FILL
        paint.textSize = max(22f, ballRadiusPx * 1.05f)
        paint.textAlign = Paint.Align.CENTER
        val textW = paint.measureText(label)
        val pillPadX = ballRadiusPx * 1.1f
        val pillH = paint.textSize * 1.65f
        val pillCx = ((bounds.left + bounds.right) * 0.5 * w).toFloat()
        val pillTop = max(12f, (bounds.top * h).toFloat() - pillH - 8f)
        paint.color = Color.argb((alpha * 0.72f).toInt(), 8, 14, 28)
        canvas.drawRoundRect(
            pillCx - textW / 2f - pillPadX,
            pillTop,
            pillCx + textW / 2f + pillPadX,
            pillTop + pillH,
            pillH / 2f,
            pillH / 2f,
            paint,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.argb((alpha * 0.60f).toInt(), 56, 232, 255)
        canvas.drawRoundRect(
            pillCx - textW / 2f - pillPadX,
            pillTop,
            pillCx + textW / 2f + pillPadX,
            pillTop + pillH,
            pillH / 2f,
            pillH / 2f,
            paint,
        )
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(alpha, 241, 246, 255)
        canvas.drawText(label, pillCx, pillTop + pillH * 0.68f, paint)
    }
}
