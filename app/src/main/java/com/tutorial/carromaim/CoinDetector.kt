package com.tutorial.carromaim

import android.graphics.Bitmap
import android.graphics.PointF
import kotlin.math.*

/**
 * CoinDetector — Detects the striker and all coins using a simplified Hough Circle Transform.
 * Detection is fully SKIN-AGNOSTIC: works on shape + size only, never on color.
 * This means any coin skin, striker skin, or board theme will be handled correctly.
 */
class CoinDetector {

    enum class CoinType { STRIKER, COIN, QUEEN }

    data class CoinInfo(
        val position: PointF,
        val radius: Float,
        val type: CoinType
    )

    companion object {
        private const val EDGE_THRESHOLD  = 55
        private const val MIN_VOTES       = 12
        private const val PROCESS_SCALE   = 0.33f
        private const val ANGLE_STEPS     = 32   // 360/32 ≈ 11° per step
    }

    // Pre-computed trig tables
    private val cosTable = DoubleArray(ANGLE_STEPS) { cos(it * 2 * PI / ANGLE_STEPS) }
    private val sinTable = DoubleArray(ANGLE_STEPS) { sin(it * 2 * PI / ANGLE_STEPS) }

    fun detect(bitmap: Bitmap, board: BoardDetector.BoardBounds): List<CoinInfo> {
        val bx = board.rect.left.toInt().coerceIn(0, bitmap.width - 1)
        val by = board.rect.top.toInt().coerceIn(0, bitmap.height - 1)
        val bw = board.rect.width().toInt().coerceIn(1, bitmap.width - bx)
        val bh = board.rect.height().toInt().coerceIn(1, bitmap.height - by)

        val crop = Bitmap.createBitmap(bitmap, bx, by, bw, bh)
        val sw   = (bw * PROCESS_SCALE).toInt().coerceAtLeast(1)
        val sh   = (bh * PROCESS_SCALE).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(crop, sw, sh, true)
        crop.recycle()

        val pixels = IntArray(sw * sh)
        small.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        small.recycle()

        val gray  = toGrayscale(pixels)
        val edges = sobelEdges(gray, sw, sh)

        val minR = (board.coinRadius    * PROCESS_SCALE * 0.55f).toInt().coerceAtLeast(2)
        val maxR = (board.strikerRadius * PROCESS_SCALE * 1.55f).toInt()

        val raw = houghCircles(edges, sw, sh, minR, maxR)

        val inv = 1f / PROCESS_SCALE
        return raw.map { (cx, cy, r) ->
            val wx = board.rect.left + cx * inv
            val wy = board.rect.top  + cy * inv
            val wr = r * inv
            CoinInfo(PointF(wx, wy), wr, classify(wx, wy, wr, board))
        }
    }

    // ── Classification by size + position ────────────────────────────────────

    private fun classify(x: Float, y: Float, r: Float, board: BoardDetector.BoardBounds): CoinType {
        if (r >= board.strikerRadius * 1.15f) return CoinType.STRIKER
        val dx = x - board.centerX; val dy = y - board.centerY
        val distCenter = sqrt(dx * dx + dy * dy)
        if (distCenter < board.rect.width() * 0.10f) return CoinType.QUEEN
        return CoinType.COIN
    }

    // ── Image Processing ──────────────────────────────────────────────────────

    private fun toGrayscale(pixels: IntArray): IntArray =
        IntArray(pixels.size) { i ->
            val p = pixels[i]
            ((p shr 16 and 0xFF) * 299 + (p shr 8 and 0xFF) * 587 + (p and 0xFF) * 114) / 1000
        }

    private fun sobelEdges(gray: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(w * h)
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -gray[(y-1)*w+x-1] + gray[(y-1)*w+x+1] +
                         -2*gray[y*w+x-1]   + 2*gray[y*w+x+1] +
                         -gray[(y+1)*w+x-1] + gray[(y+1)*w+x+1]
                val gy = -gray[(y-1)*w+x-1] - 2*gray[(y-1)*w+x] - gray[(y-1)*w+x+1] +
                          gray[(y+1)*w+x-1] + 2*gray[(y+1)*w+x] + gray[(y+1)*w+x+1]
                out[y*w+x] = sqrt((gx*gx + gy*gy).toDouble()).toInt().coerceIn(0, 255)
            }
        }
        return out
    }

    // ── Hough Circle Transform ────────────────────────────────────────────────

    private data class RawCircle(val x: Float, val y: Float, val r: Float)

    private fun houghCircles(edges: IntArray, w: Int, h: Int, minR: Int, maxR: Int): List<RawCircle> {
        // Flat accumulator [y * w + x] for speed
        val accum = IntArray(w * h)

        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                if (edges[y * w + x] < EDGE_THRESHOLD) continue
                for (r in minR..maxR step 2) {
                    for (s in 0 until ANGLE_STEPS) {
                        val cx = (x - r * cosTable[s]).toInt()
                        val cy = (y - r * sinTable[s]).toInt()
                        if (cx in 0 until w && cy in 0 until h) {
                            accum[cy * w + cx]++
                        }
                    }
                }
            }
        }

        val results   = mutableListOf<RawCircle>()
        val minDistSq = (minR * 2) * (minR * 2)

        for (y in 2 until h - 2) {
            for (x in 2 until w - 2) {
                val v = accum[y * w + x]
                if (v < MIN_VOTES) continue

                // Local maximum check in 5×5 neighbourhood
                var isMax = true
                outer@ for (ny in y-2..y+2) {
                    for (nx in x-2..x+2) {
                        if (nx == x && ny == y) continue
                        if (accum[ny * w + nx] > v) { isMax = false; break@outer }
                    }
                }
                if (!isMax) continue

                // Minimum distance from existing detections
                if (results.any { c ->
                    val dx = c.x - x; val dy = c.y - y
                    dx*dx + dy*dy < minDistSq
                }) continue

                val bestR = estimateBestR(edges, w, h, x, y, minR, maxR)
                results += RawCircle(x.toFloat(), y.toFloat(), bestR.toFloat())
            }
        }

        return results
    }

    private fun estimateBestR(edges: IntArray, w: Int, h: Int, cx: Int, cy: Int, minR: Int, maxR: Int): Int {
        var bestR = (minR + maxR) / 2; var bestV = 0
        val steps = 24
        for (r in minR..maxR step 2) {
            var v = 0
            for (s in 0 until steps) {
                val a = s * 2 * PI / steps
                val ex = (cx + r * cos(a)).toInt()
                val ey = (cy + r * sin(a)).toInt()
                if (ex in 0 until w && ey in 0 until h && edges[ey*w+ex] >= EDGE_THRESHOLD) v++
            }
            if (v > bestV) { bestV = v; bestR = r }
        }
        return bestR
    }
}
