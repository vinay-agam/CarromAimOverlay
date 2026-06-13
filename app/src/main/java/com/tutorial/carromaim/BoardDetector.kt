package com.tutorial.carromaim

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF

/**
 * BoardDetector — Finds the carrom board boundaries by locating the 4 dark corner pockets.
 * Works regardless of board skin/texture. Result is cached after first successful detection.
 */
class BoardDetector {

    data class BoardBounds(
        val rect: RectF,
        val pockets: List<PointF>,
        val coinRadius: Float,
        val strikerRadius: Float
    ) {
        val centerX get() = rect.centerX()
        val centerY get() = rect.centerY()
    }

    private var cachedBounds: BoardBounds? = null
    private var frameCount = 0

    /**
     * Detect or return cached board bounds from the given bitmap.
     * @param forceReset if true, clears cache and re-detects
     */
    fun detect(bitmap: Bitmap, forceReset: Boolean = false): BoardBounds? {
        if (forceReset) cachedBounds = null

        // Re-detect every 150 frames to handle any layout shifts
        frameCount++
        if (frameCount % 150 == 0) cachedBounds = null

        cachedBounds?.let { return it }

        // Downsample for speed
        val scale = 0.25f
        val w = (bitmap.width * scale).toInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).toInt().coerceAtLeast(1)
        val small = Bitmap.createScaledBitmap(bitmap, w, h, false)
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        small.recycle()

        // Search margin: top 20% for top pockets, bottom 20% for bottom pockets
        val marginX = (w * 0.22f).toInt()
        val marginY = (h * 0.22f).toInt()

        val tl = findDarkCluster(pixels, w, h, 0, 0, marginX, marginY)
        val tr = findDarkCluster(pixels, w, h, w - marginX, 0, w, marginY)
        val bl = findDarkCluster(pixels, w, h, 0, h - marginY, marginX, h)
        val br = findDarkCluster(pixels, w, h, w - marginX, h - marginY, w, h)

        if (tl == null || tr == null || bl == null || br == null) return null

        val inv = 1f / scale

        val pockets = listOf(
            PointF(tl.x * inv, tl.y * inv),
            PointF(tr.x * inv, tr.y * inv),
            PointF(bl.x * inv, bl.y * inv),
            PointF(br.x * inv, br.y * inv)
        )

        val left   = ((tl.x + bl.x) / 2f) * inv
        val right  = ((tr.x + br.x) / 2f) * inv
        val top    = ((tl.y + tr.y) / 2f) * inv
        val bottom = ((bl.y + br.y) / 2f) * inv

        if (right <= left || bottom <= top) return null

        val boardSize = ((right - left) + (bottom - top)) / 2f
        val coinRadius    = boardSize * 0.034f
        val strikerRadius = boardSize * 0.054f

        val bounds = BoardBounds(
            rect = RectF(left, top, right, bottom),
            pockets = pockets,
            coinRadius = coinRadius,
            strikerRadius = strikerRadius
        )
        cachedBounds = bounds
        return bounds
    }

    /** Find the centroid of all very-dark pixels within a sub-rectangle */
    private fun findDarkCluster(
        pixels: IntArray, w: Int, h: Int,
        x1: Int, y1: Int, x2: Int, y2: Int
    ): PointF? {
        var sumX = 0.0; var sumY = 0.0; var count = 0
        for (y in y1 until y2) {
            for (x in x1 until x2) {
                val p = pixels[y * w + x]
                val lum = ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3
                if (lum < 55) { sumX += x; sumY += y; count++ }
            }
        }
        return if (count >= 8) PointF((sumX / count).toFloat(), (sumY / count).toFloat()) else null
    }

    fun reset() {
        cachedBounds = null
        frameCount = 0
    }
}
