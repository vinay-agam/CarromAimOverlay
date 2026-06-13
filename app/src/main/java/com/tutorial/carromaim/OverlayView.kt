package com.tutorial.carromaim

import android.content.Context
import android.graphics.*
import android.view.View
import kotlin.math.*

/**
 * OverlayView — Transparent full-screen view drawn over the game.
 * Renders board outline, detected coins, ghost balls, and all aim paths.
 */
class OverlayView(context: Context) : View(context) {

    // ── State ─────────────────────────────────────────────────────────────────
    var boardBounds: BoardDetector.BoardBounds? = null
    var detectedCoins: List<CoinDetector.CoinInfo> = emptyList()
    var aimPaths: List<PhysicsEngine.AimPath> = emptyList()
    var isDetecting: Boolean = false
    var showBankShots: Boolean = true
    var showCoinToCoin: Boolean = true

    // ── Animation ─────────────────────────────────────────────────────────────
    private var animPhase = 0f
    private val animRunnable = object : Runnable {
        override fun run() {
            animPhase = (animPhase + 0.04f) % 1f
            invalidate()
            postDelayed(this, 50L)
        }
    }

    // ── Paints ────────────────────────────────────────────────────────────────
    private val directPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    private val bankPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6D00")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        pathEffect = DashPathEffect(floatArrayOf(18f, 9f), 0f)
    }
    private val coinToCoinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#69FF47")
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(10f, 6f), 0f)
    }
    private val ghostStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        alpha = 200
    }
    private val ghostFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
        alpha = 35
    }
    private val strikerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD600")
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }
    private val coinRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        alpha = 160
    }
    private val queenRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF1744")
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
    }
    private val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD600")
        style = Paint.Style.FILL
        alpha = 200
    }
    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 1f
        alpha = 50
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
    }
    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FF6D00")
        textSize = 40f
        typeface = Typeface.DEFAULT_BOLD
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 24f
        typeface = Typeface.DEFAULT_BOLD
        alpha = 180
    }

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        post(animRunnable)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val board = boardBounds
        if (board == null) {
            if (isDetecting) {
                canvas.drawText("🔍 Scanning board...", 60f, 120f, scanPaint)
            }
            return
        }

        // Board outline
        canvas.drawRect(board.rect, boardPaint)

        // Pockets
        board.pockets.forEach { p ->
            canvas.drawCircle(p.x, p.y, 10f, pocketPaint)
        }

        // Aim paths (back-to-front: bank, coin-to-coin, then direct on top)
        val topPaths = aimPaths.take(8)
        topPaths.filter { it.shotType == PhysicsEngine.ShotType.BANK && showBankShots }
            .forEach { drawBankPath(canvas, it) }
        topPaths.filter { it.shotType == PhysicsEngine.ShotType.COIN_TO_COIN && showCoinToCoin }
            .forEach { drawCoinToCoinPath(canvas, it) }
        topPaths.filter { it.shotType == PhysicsEngine.ShotType.DIRECT }
            .take(3).forEach { drawDirectPath(canvas, it) }

        // Coins
        for (coin in detectedCoins) {
            val paint = when (coin.type) {
                CoinDetector.CoinType.STRIKER -> strikerRingPaint
                CoinDetector.CoinType.QUEEN   -> queenRingPaint
                CoinDetector.CoinType.COIN    -> coinRingPaint
            }
            canvas.drawCircle(coin.position.x, coin.position.y, coin.radius, paint)
            val label = when (coin.type) {
                CoinDetector.CoinType.STRIKER -> "S"
                CoinDetector.CoinType.QUEEN   -> "Q"
                else -> ""
            }
            if (label.isNotEmpty()) {
                canvas.drawText(label, coin.position.x - 8f, coin.position.y + 8f, labelPaint)
            }
        }
    }

    // ── Path Rendering ────────────────────────────────────────────────────────

    private fun drawDirectPath(canvas: Canvas, p: PhysicsEngine.AimPath) {
        if (p.path.size < 4) return

        // Ghost ball
        p.ghostBallPos?.let { g ->
            val r = detectedCoins.find { it.type == CoinDetector.CoinType.STRIKER }?.radius ?: 28f
            canvas.drawCircle(g.x, g.y, r, ghostFillPaint)
            canvas.drawCircle(g.x, g.y, r, ghostStrokePaint)
        }

        // Striker → ghost ball
        canvas.drawLine(p.path[0].x, p.path[0].y, p.path[1].x, p.path[1].y, directPaint)
        // Coin → pocket
        canvas.drawLine(p.path[2].x, p.path[2].y, p.path[3].x, p.path[3].y, directPaint)

        // Animated travelling dot on the striker→ghost segment
        val t = animPhase
        val dx = p.path[1].x - p.path[0].x
        val dy = p.path[1].y - p.path[0].y
        dotPaint.alpha = (sin(t * PI).toFloat() * 220f).toInt().coerceIn(30, 255)
        canvas.drawCircle(p.path[0].x + dx * t, p.path[0].y + dy * t, 7f, dotPaint)
    }

    private fun drawBankPath(canvas: Canvas, p: PhysicsEngine.AimPath) {
        for (i in 0 until p.path.size - 1) {
            canvas.drawLine(
                p.path[i].x, p.path[i].y,
                p.path[i+1].x, p.path[i+1].y,
                bankPaint
            )
        }
    }

    private fun drawCoinToCoinPath(canvas: Canvas, p: PhysicsEngine.AimPath) {
        // Striker approach line
        if (p.path.size >= 2) {
            canvas.drawLine(p.path[0].x, p.path[0].y, p.path[1].x, p.path[1].y, directPaint)
        }
        // Coin chain
        p.coinExitPath?.let { cp ->
            for (i in 0 until cp.size - 1) {
                canvas.drawLine(cp[i].x, cp[i].y, cp[i+1].x, cp[i+1].y, coinToCoinPaint)
            }
        }
    }

    // ── Public API ────────────────────────────────────────────────────────────

    fun updateData(
        board: BoardDetector.BoardBounds?,
        coins: List<CoinDetector.CoinInfo>,
        paths: List<PhysicsEngine.AimPath>
    ) {
        boardBounds    = board
        detectedCoins  = coins
        aimPaths       = paths
        isDetecting    = (board == null)
        postInvalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(animRunnable)
    }
}
