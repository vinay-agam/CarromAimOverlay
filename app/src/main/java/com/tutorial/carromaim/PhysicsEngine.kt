package com.tutorial.carromaim

import android.graphics.PointF
import android.graphics.RectF
import kotlin.math.*

/**
 * PhysicsEngine — Calculates all possible aim paths:
 *  - Direct shots (striker → ghost ball → coin → pocket)
 *  - 1-wall bank shots (striker bounces off wall, then hits coin)
 *  - Coin-to-coin (striker hits A, A deflects B into pocket)
 */
class PhysicsEngine {

    enum class ShotType { DIRECT, BANK, COIN_TO_COIN }

    data class AimPath(
        val strikerPos: PointF,
        val ghostBallPos: PointF?,
        val targetCoin: CoinDetector.CoinInfo?,
        val path: List<PointF>,
        val coinExitPath: List<PointF>?,
        val pocketTarget: PointF?,
        val shotType: ShotType,
        val priority: Float
    )

    fun calculate(
        striker: CoinDetector.CoinInfo?,
        coins: List<CoinDetector.CoinInfo>,
        board: BoardDetector.BoardBounds
    ): List<AimPath> {
        striker ?: return emptyList()
        val results = mutableListOf<AimPath>()
        val pockets = board.pockets

        for (coin in coins) {
            if (coin.type == CoinDetector.CoinType.STRIKER) continue
            for (pocket in pockets) {
                // Direct shot
                directShot(striker, coin, pocket)?.let { results += it }
                // Bank shot
                results += bankShots(striker, coin, pocket, board.rect)
            }
        }

        // Coin-to-coin
        for (a in coins) {
            if (a.type == CoinDetector.CoinType.STRIKER) continue
            for (b in coins) {
                if (b === a || b.type == CoinDetector.CoinType.STRIKER) continue
                for (pocket in pockets) {
                    coinToCoin(striker, a, b, pocket)?.let { results += it }
                }
            }
        }

        return results.sortedByDescending { it.priority }.take(15)
    }

    // ── Direct Shot ──────────────────────────────────────────────────────────

    private fun directShot(
        striker: CoinDetector.CoinInfo,
        coin: CoinDetector.CoinInfo,
        pocket: PointF
    ): AimPath? {
        val ghost = ghostBall(coin.position, pocket, striker.radius, coin.radius) ?: return null
        val priority = distancePriority(striker.position, ghost) *
                       (if (coin.type == CoinDetector.CoinType.QUEEN) 1.5f else 1.0f)
        return AimPath(
            strikerPos   = striker.position,
            ghostBallPos = ghost,
            targetCoin   = coin,
            path         = listOf(striker.position, ghost, coin.position, pocket),
            coinExitPath = listOf(coin.position, pocket),
            pocketTarget = pocket,
            shotType     = ShotType.DIRECT,
            priority     = priority
        )
    }

    // ── Bank Shot ────────────────────────────────────────────────────────────

    private fun bankShots(
        striker: CoinDetector.CoinInfo,
        coin: CoinDetector.CoinInfo,
        pocket: PointF,
        board: RectF
    ): List<AimPath> {
        val ghost = ghostBall(coin.position, pocket, striker.radius, coin.radius)
            ?: return emptyList()
        val results = mutableListOf<AimPath>()

        // Mirror ghost position across each wall to find bank entry point
        val mirrors = listOf(
            PointF(2 * board.left  - ghost.x, ghost.y),   // left wall
            PointF(2 * board.right - ghost.x, ghost.y),   // right wall
            PointF(ghost.x, 2 * board.top    - ghost.y),  // top wall
            PointF(ghost.x, 2 * board.bottom - ghost.y)   // bottom wall
        )
        val wallNormals = listOf(
            floatArrayOf(board.left,  0f, board.left,  board.bottom - board.top),   // left
            floatArrayOf(board.right, 0f, board.right, board.bottom - board.top),   // right
            floatArrayOf(0f, board.top,    board.right - board.left, board.top),    // top
            floatArrayOf(0f, board.bottom, board.right - board.left, board.bottom)  // bottom
        )

        mirrors.forEachIndexed { i, mirror ->
            // Bounce = intersection of (striker → mirror) with the wall
            val wallStart: PointF
            val wallEnd: PointF
            when (i) {
                0 -> { wallStart = PointF(board.left,  board.top); wallEnd = PointF(board.left,  board.bottom) }
                1 -> { wallStart = PointF(board.right, board.top); wallEnd = PointF(board.right, board.bottom) }
                2 -> { wallStart = PointF(board.left,  board.top); wallEnd = PointF(board.right, board.top)    }
                else -> { wallStart = PointF(board.left, board.bottom); wallEnd = PointF(board.right, board.bottom) }
            }

            val bounce = lineSegmentIntersect(striker.position, mirror, wallStart, wallEnd)
                ?: return@forEachIndexed

            val path = listOf(striker.position, bounce, ghost, coin.position, pocket)
            results += AimPath(
                strikerPos   = striker.position,
                ghostBallPos = ghost,
                targetCoin   = coin,
                path         = path,
                coinExitPath = listOf(coin.position, pocket),
                pocketTarget = pocket,
                shotType     = ShotType.BANK,
                priority     = distancePriority(striker.position, ghost) * 0.6f
            )
        }
        return results
    }

    // ── Coin-to-Coin ─────────────────────────────────────────────────────────

    private fun coinToCoin(
        striker: CoinDetector.CoinInfo,
        coinA: CoinDetector.CoinInfo,
        coinB: CoinDetector.CoinInfo,
        pocket: PointF
    ): AimPath? {
        // For coinA to send coinB toward pocket, compute ghost on coinA
        val ghostA = ghostBall(coinA.position, coinB.position, striker.radius, coinA.radius)
            ?: return null

        // Check that the striker→ghostA direction roughly matches coinA→coinB
        val aimDirX = coinA.position.x - ghostA.x
        val aimDirY = coinA.position.y - ghostA.y
        val aimLen  = sqrt(aimDirX * aimDirX + aimDirY * aimDirY)

        val wantDirX = coinB.position.x - coinA.position.x
        val wantDirY = coinB.position.y - coinA.position.y
        val wantLen  = sqrt(wantDirX * wantDirX + wantDirY * wantDirY)

        if (aimLen < 0.001f || wantLen < 0.001f) return null
        val dot = (aimDirX / aimLen) * (wantDirX / wantLen) + (aimDirY / aimLen) * (wantDirY / wantLen)
        if (dot < 0.65f) return null  // directions don't match

        val path = listOf(striker.position, ghostA, coinA.position, coinB.position, pocket)
        return AimPath(
            strikerPos   = striker.position,
            ghostBallPos = ghostA,
            targetCoin   = coinA,
            path         = path,
            coinExitPath = listOf(coinA.position, coinB.position, pocket),
            pocketTarget = pocket,
            shotType     = ShotType.COIN_TO_COIN,
            priority     = distancePriority(striker.position, ghostA) * 0.45f
        )
    }

    // ── Geometry Helpers ─────────────────────────────────────────────────────

    /**
     * Ghost ball: where striker center must be to push [coin] toward [pocket].
     * Offset = strikerRadius + coinRadius along the coin→pocket direction (reversed).
     */
    private fun ghostBall(coinPos: PointF, pocket: PointF, strikerR: Float, coinR: Float): PointF? {
        val dx = pocket.x - coinPos.x
        val dy = pocket.y - coinPos.y
        val d  = sqrt(dx * dx + dy * dy)
        if (d < 0.001f) return null
        val off = strikerR + coinR
        return PointF(coinPos.x - dx / d * off, coinPos.y - dy / d * off)
    }

    /** Score: shorter distance to ghost ball = higher priority */
    private fun distancePriority(from: PointF, to: PointF): Float {
        val dx = to.x - from.x; val dy = to.y - from.y
        val d  = sqrt(dx * dx + dy * dy)
        return 1f / (1f + d / 200f)
    }

    /**
     * Intersection of line segment (p1→p2) with segment (p3→p4).
     * Returns the intersection point if within both segments, else null.
     */
    private fun lineSegmentIntersect(p1: PointF, p2: PointF, p3: PointF, p4: PointF): PointF? {
        val d1x = p2.x - p1.x; val d1y = p2.y - p1.y
        val d2x = p4.x - p3.x; val d2y = p4.y - p3.y
        val denom = d1x * d2y - d1y * d2x
        if (abs(denom) < 0.001f) return null
        val t = ((p3.x - p1.x) * d2y - (p3.y - p1.y) * d2x) / denom
        val u = ((p3.x - p1.x) * d1y - (p3.y - p1.y) * d1x) / denom
        if (t < 0f || t > 1f || u < 0f || u > 1f) return null
        return PointF(p1.x + t * d1x, p1.y + t * d1y)
    }
}
