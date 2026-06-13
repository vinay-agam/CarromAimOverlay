package com.tutorial.carromaim

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * EdgePanelView — Samsung Edge Panel-style pull tab + sliding control panel.
 *
 * Behaviour:
 *  - A small glowing pull-tab is always visible on the right edge of the screen.
 *  - Tapping or swiping left on the tab slides the control panel in from the right.
 *  - Tapping the tab again, or tapping outside the panel, slides it back out.
 *  - The panel has toggles for: Bank Shots, Coin-to-Coin, Aim Lines, Reset, Stop.
 */
class EdgePanelView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    // ─── Callbacks (set by OverlayService) ────────────────────────────────────
    var onStop: (() -> Unit)? = null
    var onResetBoard: (() -> Unit)? = null
    var onToggleBankShots: ((Boolean) -> Unit)? = null
    var onToggleCoinToCoin: ((Boolean) -> Unit)? = null
    var onToggleAimLines: ((Boolean) -> Unit)? = null

    // ─── State ────────────────────────────────────────────────────────────────
    private var isPanelOpen = false
    private var showBankShots  = true
    private var showCoinToCoin = true
    private var showAimLines   = true

    // ─── Views ────────────────────────────────────────────────────────────────
    private val pullTab: LinearLayout
    private val sidePanel: LinearLayout
    private val tvBankState: TextView
    private val tvCoinState: TextView
    private val tvAimState: TextView

    private var slideAnimator: ValueAnimator? = null
    private val panelWidthPx: Int get() = sidePanel.width.takeIf { it > 0 } ?: dpToPx(200)

    init {
        LayoutInflater.from(context).inflate(R.layout.edge_panel, this, true)

        pullTab     = findViewById(R.id.pullTab)
        sidePanel   = findViewById(R.id.sidePanel)
        tvBankState = findViewById(R.id.tvBankState)
        tvCoinState = findViewById(R.id.tvCoinState)
        tvAimState  = findViewById(R.id.tvAimState)

        // Start with panel hidden (translated fully to the right / off screen)
        sidePanel.visibility = View.INVISIBLE
        sidePanel.translationX = dpToPx(220).toFloat()

        // Pull tab touch — tap to toggle panel
        pullTab.setOnClickListener { togglePanel() }

        // Swipe detection on tab
        var swipeStartX = 0f
        pullTab.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> { swipeStartX = event.rawX; false }
                MotionEvent.ACTION_UP   -> {
                    val dx = swipeStartX - event.rawX   // positive = swiped left (open)
                    if (dx > dpToPx(20)) {
                        if (!isPanelOpen) openPanel()
                    } else if (dx < -dpToPx(10)) {
                        if (isPanelOpen) closePanel()
                    } else {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }

        // Row toggles
        findViewById<LinearLayout>(R.id.rowBankShot).setOnClickListener {
            showBankShots = !showBankShots
            tvBankState.text = if (showBankShots) "ON" else "OFF"
            tvBankState.setTextColor(stateColor(showBankShots))
            onToggleBankShots?.invoke(showBankShots)
        }

        findViewById<LinearLayout>(R.id.rowCoinToCoin).setOnClickListener {
            showCoinToCoin = !showCoinToCoin
            tvCoinState.text = if (showCoinToCoin) "ON" else "OFF"
            tvCoinState.setTextColor(stateColor(showCoinToCoin))
            onToggleCoinToCoin?.invoke(showCoinToCoin)
        }

        findViewById<LinearLayout>(R.id.rowAimLines).setOnClickListener {
            showAimLines = !showAimLines
            tvAimState.text = if (showAimLines) "ON" else "OFF"
            tvAimState.setTextColor(stateColor(showAimLines))
            onToggleAimLines?.invoke(showAimLines)
        }

        // Action buttons
        findViewById<TextView>(R.id.btnPanelReset).setOnClickListener {
            onResetBoard?.invoke()
            closePanel()
        }

        findViewById<TextView>(R.id.btnPanelStop).setOnClickListener {
            onStop?.invoke()
        }
    }

    // ─── Panel Animation ──────────────────────────────────────────────────────

    private fun togglePanel() {
        if (isPanelOpen) closePanel() else openPanel()
    }

    private fun openPanel() {
        isPanelOpen = true
        sidePanel.visibility = View.VISIBLE

        animatePanel(from = sidePanel.translationX, to = 0f) {
            // nothing on end
        }
    }

    private fun closePanel() {
        isPanelOpen = false

        animatePanel(from = sidePanel.translationX, to = panelWidthPx.toFloat() + dpToPx(22).toFloat()) {
            sidePanel.visibility = View.INVISIBLE
        }
    }

    private fun animatePanel(from: Float, to: Float, onEnd: () -> Unit) {
        slideAnimator?.cancel()
        slideAnimator = ValueAnimator.ofFloat(from, to).apply {
            duration = 280L
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener { sidePanel.translationX = it.animatedValue as Float }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = onEnd()
            })
            start()
        }
    }

    // ─── Helpers ──────────────────────────────────────────────────────────────

    private fun stateColor(on: Boolean) =
        if (on) 0xFF00E5FF.toInt() else 0xFF666666.toInt()

    private fun dpToPx(dp: Int): Int =
        (dp * context.resources.displayMetrics.density + 0.5f).toInt()
}
