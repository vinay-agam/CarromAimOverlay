package com.tutorial.carromaim

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

/**
 * MainActivity — The launcher activity for the Carrom Aim Overlay app.
 *
 * Handles:
 * - Requesting SYSTEM_ALERT_WINDOW (Draw over other apps) permission
 * - Requesting POST_NOTIFICATIONS permission (Android 13+)
 * - Starting/stopping the OverlayService
 * - Showing status and instructions
 */
class MainActivity : AppCompatActivity() {

    private lateinit var btnStartStop: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvPermStatus: TextView

    private var isOverlayRunning = false

    // Permission request launcher for notification permission (Android 13+)
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            checkAndRequestOverlayPermission()
        } else {
            Toast.makeText(this, "Notification permission needed for foreground service.", Toast.LENGTH_LONG).show()
            checkAndRequestOverlayPermission()
        }
    }

    // Activity result launcher for overlay permission settings page
    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            updateUI(permissionGranted = true)
            Toast.makeText(this, "✅ Permission granted! Tap Start Overlay.", Toast.LENGTH_SHORT).show()
        } else {
            updateUI(permissionGranted = false)
            Toast.makeText(this, "❌ Permission not granted.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnStartStop = findViewById(R.id.btnStartStop)
        tvStatus = findViewById(R.id.tvStatus)
        tvPermStatus = findViewById(R.id.tvPermStatus)

        // Initial UI state
        updateUI(permissionGranted = Settings.canDrawOverlays(this))

        btnStartStop.setOnClickListener {
            if (!isOverlayRunning) {
                // Check permissions before starting
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    // Android 13+: need notification permission first
                    if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                        notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        checkAndRequestOverlayPermission()
                    }
                } else {
                    checkAndRequestOverlayPermission()
                }
            } else {
                stopOverlay()
            }
        }

        // Grant permission button
        findViewById<Button>(R.id.btnGrantPerm)?.setOnClickListener {
            openOverlayPermissionSettings()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUI(permissionGranted = Settings.canDrawOverlays(this))
    }

    // ─── Permission Handling ──────────────────────────────────────────────────

    private fun checkAndRequestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            startOverlay()
        } else {
            Toast.makeText(
                this,
                "Please grant 'Draw over other apps' permission.",
                Toast.LENGTH_LONG
            ).show()
            openOverlayPermissionSettings()
        }
    }

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        overlayPermissionLauncher.launch(intent)
    }

    // ─── Service Control ──────────────────────────────────────────────────────

    private fun startOverlay() {
        val intent = Intent(this, OverlayService::class.java)
        startForegroundService(intent)
        isOverlayRunning = true
        btnStartStop.text = "⏹ Stop Overlay"
        btnStartStop.setBackgroundColor(getColor(R.color.colorStop))
        tvStatus.text = "✅ Overlay is RUNNING\nOpen Carrom Disc Pool to see aim lines"
        Toast.makeText(this, "🎱 Overlay started! Open your game now.", Toast.LENGTH_SHORT).show()
    }

    private fun stopOverlay() {
        val intent = Intent(this, OverlayService::class.java)
        stopService(intent)
        isOverlayRunning = false
        btnStartStop.text = "▶ Start Overlay"
        btnStartStop.setBackgroundColor(getColor(R.color.colorStart))
        tvStatus.text = "⏸ Overlay is STOPPED"
    }

    // ─── UI Updates ───────────────────────────────────────────────────────────

    private fun updateUI(permissionGranted: Boolean) {
        if (permissionGranted) {
            tvPermStatus.text = "✅ 'Draw over apps' permission: GRANTED"
            tvPermStatus.setTextColor(getColor(R.color.colorGranted))
            btnStartStop.isEnabled = true
        } else {
            tvPermStatus.text = "❌ 'Draw over apps' permission: NOT GRANTED\nTap below to grant it."
            tvPermStatus.setTextColor(getColor(R.color.colorDenied))
            btnStartStop.isEnabled = false
        }
    }
}
