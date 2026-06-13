package com.tutorial.carromaim

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/**
 * OverlayView — Custom View that draws the aim assist overlay on the screen.
 *
 * Features:
 * - Draggable striker position (yellow circle)
 * - Aim line with touch-drag to rotate
 * - Coin trajectory with wall reflections
 * - Ghost landing marker
 * - Angle indicator (degrees)
 * - Color themes
 */
class OverlayView(context: Context) : View(context) {

    // ─── State ────────────────────────────────────────────────────────────────

    // Striker position (draggable) — default center bottom
    private var strikerX = 0f
    private var strikerY = 0f

    // Aim direction endpoint (drag to rotate aim)
    private var aimX = 0f
    private var aimY = 0f

    // Board boundaries (auto set from screen, adjustable)
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardRight = 0f
    private var boardBottom = 0f

    // Touch tracking
    private var isDraggingStriker = false
    private var isDraggingAim = false
    private var lastTouchX = 0f
    private var lastTouchY = 0f

    // Settings
    var isLocked = false
    var showBankShots = true
    var showGhost = true
    var showAngle = true
    var maxBounces = 3

    // Theme color
    var lineColor = Color.parseColor("#00E5FF")      // Cyan
    var bankColor = Color.parseColor("#FF6D00")       // Orange
    var ghostColor = Color.parseColor("#69FF47")      // Green
    var strikerColor = Color.parseColor("#FFD600")    // Yellow

    // ─── Paints ───────────────────────────────────────────────────────────────

    private val aimLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        strokeWidth = 4f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(20f, 10f), 0f)
    }

    private val bankLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bankColor
        strokeWidth = 3f
        style = Paint.Style.STROKE
        pathEffect = DashPathEffect(floatArrayOf(15f, 8f), 0f)
    }

    private val strikerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = strikerColor
        style = Paint.Style.FILL
    }

    private val strikerBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f
    }

    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ghostColor
        style = Paint.Style.STROKE
        strokeWidth = 3f
        alpha = 180
    }

    private val ghostFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ghostColor
        style = Paint.Style.FILL
        alpha = 50
    }

    private val anglePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 42f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(4f, 2f, 2f, Color.BLACK)
    }

    private val angleBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#AA000000")
        style = Paint.Style.FILL
    }

    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        style = Paint.Style.FILL
    }

    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = lineColor
        style = Paint.Style.FILL
    }

    // ─── Initialization ───────────────────────────────────────────────────────

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)

        // Set board boundaries (assuming game takes full screen)
        boardLeft = 40f
        boardTop = 80f
        boardRight = w.toFloat() - 40f
        boardBottom = h.toFloat() - 80f

        // Default striker position: lower center
        strikerX = w / 2f
        strikerY = h * 0.75f

        // Default aim: straight up
        aimX = w / 2f
        aimY = h * 0.25f
    }

    // ─── Drawing ──────────────────────────────────────────────────────────────

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Update paint colors from current settings
        aimLinePaint.color = lineColor
        bankLinePaint.color = bankColor
        arrowPaint.color = lineColor
        dotPaint.color = lineColor

        val angle = PhysicsEngine.angleBetweenPoints(strikerX, strikerY, aimX, aimY)

        // Calculate all trajectory segments
        val segments = PhysicsEngine.calculateTrajectory(
            startX = strikerX,
            startY = strikerY,
            angleDegrees = angle,
            boardLeft = boardLeft,
            boardTop = boardTop,
            boardRight = boardRight,
            boardBottom = boardBottom,
            maxBounces = if (showBankShots) maxBounces else 0
        )

        // Draw trajectory segments
        segments.forEachIndexed { index, segment ->
            val paint = if (segment.isBankShot) bankLinePaint else aimLinePaint
            canvas.drawLine(segment.start.x, segment.start.y, segment.end.x, segment.end.y, paint)

            // Draw arrowhead on each segment
            drawArrowHead(canvas, segment.start, segment.end, if (segment.isBankShot) bankColor else lineColor)

            // Draw dot at each bounce point (except the start)
            if (index > 0) {
                canvas.drawCircle(segment.start.x, segment.start.y, 8f, dotPaint)
            }
        }

        // Draw ghost landing marker
        if (showGhost && segments.isNotEmpty()) {
            val landing = segments.last().end
            canvas.drawCircle(landing.x, landing.y, 30f, ghostFillPaint)
            canvas.drawCircle(landing.x, landing.y, 30f, ghostPaint)
            // Cross-hair
            canvas.drawLine(landing.x - 40f, landing.y, landing.x + 40f, landing.y, ghostPaint)
            canvas.drawLine(landing.x, landing.y - 40f, landing.x, landing.y + 40f, ghostPaint)
        }

        // Draw striker circle
        canvas.drawCircle(strikerX, strikerY, 36f, strikerPaint)
        canvas.drawCircle(strikerX, strikerY, 36f, strikerBorderPaint)
        // Striker inner ring
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 2f
            alpha = 120
        }
        canvas.drawCircle(strikerX, strikerY, 22f, innerPaint)

        // Draw aim handle dot
        val aimHandlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            style = Paint.Style.FILL
        }
        canvas.drawCircle(aimX, aimY, 20f, aimHandlePaint)
        canvas.drawCircle(aimX, aimY, 20f, strikerBorderPaint)

        // Draw angle indicator
        if (showAngle) {
            val displayAngle = angle.toInt()
            val angleText = "$displayAngle°"
            val textWidth = anglePaint.measureText(angleText)
            val padding = 16f
            val rectLeft = strikerX - textWidth / 2f - padding
            val rectTop = strikerY + 50f
            val rectRight = strikerX + textWidth / 2f + padding
            val rectBottom = strikerY + 50f + 52f
            canvas.drawRoundRect(rectLeft, rectTop, rectRight, rectBottom, 12f, 12f, angleBgPaint)
            canvas.drawText(angleText, strikerX - textWidth / 2f, strikerY + 92f, anglePaint)
        }
    }

    /**
     * Draw an arrowhead at the end of a line segment.
     */
    private fun drawArrowHead(canvas: Canvas, from: PhysicsEngine.Vector2, to: PhysicsEngine.Vector2, color: Int) {
        val dx = to.x - from.x
        val dy = to.y - from.y
        val length = sqrt(dx * dx + dy * dy)
        if (length < 30f) return

        val unitX = dx / length
        val unitY = dy / length
        val arrowSize = 22f
        val arrowAngle = 0.5f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }

        val path = Path()
        path.moveTo(to.x, to.y)
        path.lineTo(
            to.x - arrowSize * (unitX * cos(arrowAngle) - unitY * sin(arrowAngle)),
            to.y - arrowSize * (unitY * cos(arrowAngle) + unitX * sin(arrowAngle))
        )
        path.lineTo(
            to.x - arrowSize * (unitX * cos(-arrowAngle) - unitY * sin(-arrowAngle)),
            to.y - arrowSize * (unitY * cos(-arrowAngle) + unitX * sin(-arrowAngle))
        )
        path.close()
        canvas.drawPath(path, paint)
    }

    // ─── Touch Handling ───────────────────────────────────────────────────────

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isLocked) return false

        val x = event.x
        val y = event.y

        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // Check if touching striker (within 60px)
                val dStriker = sqrt((x - strikerX).pow(2) + (y - strikerY).pow(2))
                val dAim = sqrt((x - aimX).pow(2) + (y - aimY).pow(2))

                when {
                    dStriker < 80f -> isDraggingStriker = true
                    dAim < 80f -> isDraggingAim = true
                }
                lastTouchX = x
                lastTouchY = y
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = x - lastTouchX
                val dy = y - lastTouchY

                when {
                    isDraggingStriker -> {
                        strikerX = (strikerX + dx).coerceIn(boardLeft, boardRight)
                        strikerY = (strikerY + dy).coerceIn(boardTop, boardBottom)
                    }
                    isDraggingAim -> {
                        aimX = x
                        aimY = y
                    }
                }
                lastTouchX = x
                lastTouchY = y
                invalidate()
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDraggingStriker = false
                isDraggingAim = false
            }
        }
        return true
    }

    // ─── Public Controls ──────────────────────────────────────────────────────

    fun toggleLock() {
        isLocked = !isLocked
    }

    fun setTheme(theme: OverlayTheme) {
        when (theme) {
            OverlayTheme.CYAN -> {
                lineColor = Color.parseColor("#00E5FF")
                bankColor = Color.parseColor("#FF6D00")
                ghostColor = Color.parseColor("#69FF47")
            }
            OverlayTheme.RED -> {
                lineColor = Color.parseColor("#FF1744")
                bankColor = Color.parseColor("#FF6D00")
                ghostColor = Color.parseColor("#FFEA00")
            }
            OverlayTheme.GREEN -> {
                lineColor = Color.parseColor("#00E676")
                bankColor = Color.parseColor("#18FFFF")
                ghostColor = Color.parseColor("#FFEA00")
            }
            OverlayTheme.WHITE -> {
                lineColor = Color.parseColor("#FFFFFF")
                bankColor = Color.parseColor("#BDBDBD")
                ghostColor = Color.parseColor("#80DEEA")
            }
        }
        invalidate()
    }

    enum class OverlayTheme { CYAN, RED, GREEN, WHITE }
}
