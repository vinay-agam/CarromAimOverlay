package com.tutorial.carromaim

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.core.app.NotificationCompat

/**
 * OverlayService — Foreground service that manages the overlay window.
 *
 * Responsibilities:
 * - Starts as a foreground service with a notification
 * - Adds OverlayView (aim lines) to WindowManager
 * - Adds floating control panel to WindowManager
 * - Handles stop/settings commands from notification or control panel
 */
class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "ACTION_STOP_OVERLAY"
        const val ACTION_TOGGLE_LOCK = "ACTION_TOGGLE_LOCK"
        const val NOTIFICATION_ID = 101
        const val CHANNEL_ID = "carrom_overlay_channel"
    }

    private lateinit var windowManager: WindowManager
    private var overlayView: OverlayView? = null
    private var controlPanelView: android.view.View? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
        addOverlayView()
        addControlPanel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopSelf()
            ACTION_TOGGLE_LOCK -> overlayView?.toggleLock()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        overlayView?.let { windowManager.removeView(it) }
        controlPanelView?.let { windowManager.removeView(it) }
        overlayView = null
        controlPanelView = null
    }

    // ─── Overlay Setup ────────────────────────────────────────────────────────

    private fun addOverlayView() {
        val view = OverlayView(this)
        overlayView = view

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // FLAG_NOT_FOCUSABLE: passes touch through when not interacting
            // FLAG_LAYOUT_IN_SCREEN: full screen including status bar
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START

        windowManager.addView(view, params)
    }

    private fun addControlPanel() {
        val inflater = LayoutInflater.from(this)
        val controlView = inflater.inflate(R.layout.overlay_controls, null)
        controlPanelView = controlView

        // Control panel params — small floating panel top right
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.END
        params.x = 16
        params.y = 120

        windowManager.addView(controlView, params)

        // Wire up control buttons
        controlView.findViewById<ImageButton>(R.id.btnLock)?.setOnClickListener {
            overlayView?.toggleLock()
        }

        controlView.findViewById<ImageButton>(R.id.btnClose)?.setOnClickListener {
            stopSelf()
        }

        controlView.findViewById<ImageButton>(R.id.btnThemeCyan)?.setOnClickListener {
            overlayView?.setTheme(OverlayView.OverlayTheme.CYAN)
        }

        controlView.findViewById<ImageButton>(R.id.btnThemeRed)?.setOnClickListener {
            overlayView?.setTheme(OverlayView.OverlayTheme.RED)
        }

        controlView.findViewById<ImageButton>(R.id.btnThemeGreen)?.setOnClickListener {
            overlayView?.setTheme(OverlayView.OverlayTheme.GREEN)
        }

        controlView.findViewById<ImageButton>(R.id.btnBankShot)?.setOnClickListener {
            overlayView?.let { v ->
                v.showBankShots = !v.showBankShots
                v.invalidate()
            }
        }

        controlView.findViewById<ImageButton>(R.id.btnGhost)?.setOnClickListener {
            overlayView?.let { v ->
                v.showGhost = !v.showGhost
                v.invalidate()
            }
        }
    }

    // ─── Notification ─────────────────────────────────────────────────────────

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Carrom Aim Overlay",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Tutorial aim assist overlay is running"
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val stopIntent = Intent(this, OverlayService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this, 0, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val openIntent = Intent(this, MainActivity::class.java)
        val openPending = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("🎱 Carrom Aim Overlay Active")
            .setContentText("Tutorial aim assist is running. Tap to open settings.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentIntent(openPending)
            .addAction(android.R.drawable.ic_delete, "Stop", stopPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }
}
