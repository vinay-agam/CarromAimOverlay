package com.tutorial.carromaim

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat

/**
 * MainActivity — Entry point for the BitAim Carrom Overlay.
 *
 * Permission flow:
 *   1. POST_NOTIFICATIONS (Android 13+)
 *   2. SYSTEM_ALERT_WINDOW  (draw over other apps)
 *   3. MediaProjection       (screen capture — user sees a system dialog)
 *
 * After all three are granted, OverlayService is started with the
 * MediaProjection result code + data so it can capture the screen.
 */
class MainActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }

    private lateinit var btnStartStop: Button
    private lateinit var tvStatus: TextView
    private lateinit var tvPermStatus: TextView
    private lateinit var tvMediaStatus: TextView

    private var isRunning = false

    private val projectionManager by lazy {
        getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
    }

    // ─── Permission Launchers ─────────────────────────────────────────────────

    private val overlayPermLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { updatePermissionUi() }

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { updatePermissionUi() }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            tvMediaStatus.text = "✅ Screen capture: GRANTED"
            tvMediaStatus.setTextColor(getColor(R.color.colorGranted))
            launchService(result.resultCode, result.data!!)
        } else {
            Toast.makeText(this, "❌ Screen capture denied — cannot detect coins", Toast.LENGTH_LONG).show()
        }
    }

    // ─── Lifecycle ────────────────────────────────────────────────────────────

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        btnStartStop  = findViewById(R.id.btnStartStop)
        tvStatus      = findViewById(R.id.tvStatus)
        tvPermStatus  = findViewById(R.id.tvPermStatus)
        tvMediaStatus = findViewById(R.id.tvMediaStatus)

        updatePermissionUi()

        btnStartStop.setOnClickListener {
            if (!isRunning) beginStartFlow() else stopOverlay()
        }

        findViewById<Button>(R.id.btnGrantPerm).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermLauncher.launch(intent)
        }

        findViewById<Button>(R.id.btnReset).setOnClickListener {
            startService(Intent(this, OverlayService::class.java).apply {
                action = OverlayService.ACTION_RESET_DETECTION
            })
            Toast.makeText(this, "🔄 Board detection reset", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUi()
    }

    // ─── Start Flow ───────────────────────────────────────────────────────────

    private fun beginStartFlow() {
        // Step 1 — notification permission (Android 13+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        // Step 2 — overlay permission
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant 'Draw over other apps' first", Toast.LENGTH_LONG).show()
            overlayPermLauncher.launch(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
            return
        }
        // Step 3 — show instructions BEFORE the system screen capture dialog
        AlertDialog.Builder(this)
            .setTitle("📱 Screen Capture Setup")
            .setMessage(
                "In the NEXT screen:\n\n" +
                "✅ Select \"ENTIRE SCREEN\" (not Single App)\n" +
                "✅ Tap \"Start now\" or \"Allow\"\n\n" +
                "After that, the app will automatically go back to your game " +
                "and aim lines will appear on top of Carrom Disc Pool.\n\n" +
                "⚠ Make sure Carrom Disc Pool is already open and a match is started."
            )
            .setPositiveButton("Got it — Continue") { _, _ ->
                screenCaptureLauncher.launch(projectionManager.createScreenCaptureIntent())
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun launchService(resultCode: Int, data: Intent) {
        val intent = Intent(this, OverlayService::class.java).apply {
            putExtra(EXTRA_RESULT_CODE, resultCode)
            putExtra(EXTRA_RESULT_DATA, data)
        }
        startForegroundService(intent)
        isRunning = true
        btnStartStop.text = "⏹ Stop Overlay"
        btnStartStop.setBackgroundColor(getColor(R.color.colorStop))
        tvStatus.text = "✅ Running — Aim lines active on Carrom"
        tvMediaStatus.text = "✅ Screen capture: ACTIVE"
        tvMediaStatus.setTextColor(getColor(R.color.colorGranted))

        // Show a brief toast then send app to background so user is back in Carrom
        Toast.makeText(this, "🎱 BitAim active! Going back to your game…", Toast.LENGTH_SHORT).show()
        Handler(Looper.getMainLooper()).postDelayed({
            moveTaskToBack(true)  // ← Auto-minimise: returns user to Carrom Disc Pool
        }, 800L)
    }

    private fun stopOverlay() {
        stopService(Intent(this, OverlayService::class.java))
        isRunning = false
        btnStartStop.text = "▶ Start Aim Overlay"
        btnStartStop.setBackgroundColor(getColor(R.color.colorStart))
        tvStatus.text = "⏸ Stopped"
        tvMediaStatus.text = "⬜ Screen capture: not active"
        tvMediaStatus.setTextColor(getColor(R.color.textSecondary))
    }

    // ─── UI ───────────────────────────────────────────────────────────────────

    private fun updatePermissionUi() {
        val hasOverlay = Settings.canDrawOverlays(this)
        tvPermStatus.text = if (hasOverlay)
            "✅ Draw over apps: GRANTED"
        else
            "❌ Draw over apps: NOT GRANTED — tap below"
        tvPermStatus.setTextColor(
            getColor(if (hasOverlay) R.color.colorGranted else R.color.colorDenied)
        )
        btnStartStop.isEnabled = hasOverlay
    }
}
