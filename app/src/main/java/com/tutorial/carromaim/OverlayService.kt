package com.tutorial.carromaim

import android.app.*
import android.content.Intent
import android.graphics.PixelFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.view.Gravity
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.ImageButton
import androidx.core.app.NotificationCompat

/**
 * OverlayService — Foreground service that:
 *  1. Creates the transparent OverlayView on WindowManager
 *  2. Starts ScreenCaptureManager (MediaProjection) to get live frames
 *  3. Feeds frames through BoardDetector → CoinDetector → PhysicsEngine
 *  4. Pushes results to OverlayView for real-time drawing
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_STOP             = "ACTION_STOP_OVERLAY"
        const val ACTION_RESET_DETECTION  = "ACTION_RESET_DETECTION"
        const val NOTIFICATION_ID         = 101
        const val CHANNEL_ID              = "carrom_bitaim_ch"
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: OverlayView? = null
    private var controlPanelView: android.view.View? = null

    private var mediaProjection: MediaProjection? = null
    private var screenCapture: ScreenCaptureManager? = null

    private val boardDetector  = BoardDetector()
    private val coinDetector   = CoinDetector()
    private val physicsEngine  = PhysicsEngine()

    // Processing thread (keeps heavy work off the UI thread)
    private val processThread  = HandlerThread("BitAimProcess")
    private lateinit var processHandler: Handler

    private var showBankShots  = true
    private var showCoinToCoin = true

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    override fun onCreate() {
        super.onCreate()
        processThread.start()
        processHandler = Handler(processThread.looper)

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()

            ACTION_RESET_DETECTION -> {
                boardDetector.reset()
                overlayView?.post {
                    overlayView?.updateData(null, emptyList(), emptyList())
                }
            }

            else -> handleStart(intent)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?) = null

    override fun onDestroy() {
        super.onDestroy()
        screenCapture?.stop()
        mediaProjection?.stop()
        processThread.quitSafely()
        overlayView?.let   { runCatching { windowManager.removeView(it) } }
        controlPanelView?.let { runCatching { windowManager.removeView(it) } }
        overlayView      = null
        controlPanelView = null
    }

    // ─── Setup ────────────────────────────────────────────────────────────────

    private fun handleStart(intent: Intent?) {
        val resultCode = intent?.getIntExtra(MainActivity.EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(MainActivity.EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(MainActivity.EXTRA_RESULT_DATA)
        }

        addOverlayView()
        addControlPanel()

        if (resultCode != Activity.RESULT_CANCELED && resultData != null) {
            val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjection = mgr.getMediaProjection(resultCode, resultData)
            mediaProjection?.let { startCapture(it) }
        }
    }

    private fun startCapture(projection: MediaProjection) {
        screenCapture = ScreenCaptureManager(this, projection) { bitmap ->
            // Called on capture thread at ~12 FPS
            processHandler.post { processFrame(bitmap) }
        }
        screenCapture?.start()
    }

    // ─── Frame Processing Pipeline ────────────────────────────────────────────

    private fun processFrame(bitmap: android.graphics.Bitmap) {
        try {
            val board = boardDetector.detect(bitmap)
            if (board != null) {
                val allCoins = coinDetector.detect(bitmap, board)
                val striker  = allCoins.find { it.type == CoinDetector.CoinType.STRIKER }
                val targets  = allCoins.filter { it.type != CoinDetector.CoinType.STRIKER }
                val paths    = physicsEngine.calculate(striker, targets, board)

                overlayView?.post {
                    overlayView?.updateData(board, allCoins, paths)
                }
            } else {
                overlayView?.post {
                    overlayView?.isDetecting = true
                    overlayView?.postInvalidate()
                }
            }
        } finally {
            bitmap.recycle()
        }
    }

    // ─── Overlay Views ────────────────────────────────────────────────────────

    private fun addOverlayView() {
        if (overlayView != null) return
        val view = OverlayView(this)
        overlayView = view

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        windowManager.addView(view, params)
    }

    private fun addControlPanel() {
        if (controlPanelView != null) return
        val panel = LayoutInflater.from(this).inflate(R.layout.overlay_controls, null)
        controlPanelView = panel

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.END
        params.x = 16; params.y = 120
        windowManager.addView(panel, params)

        // Close
        panel.findViewById<ImageButton>(R.id.btnClose)?.setOnClickListener { stopSelf() }

        // Bank shots toggle
        panel.findViewById<ImageButton>(R.id.btnBankShot)?.setOnClickListener {
            showBankShots = !showBankShots
            overlayView?.showBankShots = showBankShots
            overlayView?.postInvalidate()
        }

        // Coin-to-coin toggle
        panel.findViewById<ImageButton>(R.id.btnGhost)?.setOnClickListener {
            showCoinToCoin = !showCoinToCoin
            overlayView?.showCoinToCoin = showCoinToCoin
            overlayView?.postInvalidate()
        }

        // Reset board detection
        panel.findViewById<ImageButton>(R.id.btnReset)?.setOnClickListener {
            boardDetector.reset()
            overlayView?.post { overlayView?.updateData(null, emptyList(), emptyList()) }
        }
    }

    // ─── Notification ─────────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        val ch = NotificationChannel(CHANNEL_ID, "BitAim Carrom Overlay", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Auto aim lines for Carrom Disc Pool" }
        getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun buildNotification(): Notification {
        val stopPi = PendingIntent.getService(
            this, 0,
            Intent(this, OverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("🎱 BitAim — Carrom Aim Assist")
            .setContentText("Detecting board & coins automatically…")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_delete, "Stop", stopPi)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
