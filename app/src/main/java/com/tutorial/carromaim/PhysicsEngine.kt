package com.tutorial.carromaim

import kotlin.math.*

/**
 * PhysicsEngine — Calculates carrom coin trajectories and wall reflections.
 *
 * Uses vector math to simulate:
 * - Straight-line shot trajectory
 * - Angle of incidence = angle of reflection for wall bounces
 * - Up to 3 bank shots
 */
object PhysicsEngine {

    data class Vector2(val x: Float, val y: Float) {
        operator fun plus(other: Vector2) = Vector2(x + other.x, y + other.y)
        operator fun minus(other: Vector2) = Vector2(x - other.x, y - other.y)
        operator fun times(scalar: Float) = Vector2(x * scalar, y * scalar)
        fun length() = sqrt(x * x + y * y)
        fun normalized(): Vector2 {
            val len = length()
            return if (len > 0) Vector2(x / len, y / len) else Vector2(0f, 0f)
        }
        fun dot(other: Vector2) = x * other.x + y * other.y
    }

    data class TrajectorySegment(
        val start: Vector2,
        val end: Vector2,
        val isBankShot: Boolean = false
    )

    /**
     * Calculate the full trajectory from a starting point in a given direction.
     *
     * @param startX         Starting X (striker position)
     * @param startY         Starting Y (striker position)
     * @param angleDegrees   Aim angle in degrees (0 = right, 90 = down)
     * @param boardLeft      Left boundary of carrom board
     * @param boardTop       Top boundary of carrom board
     * @param boardRight     Right boundary of carrom board
     * @param boardBottom    Bottom boundary of carrom board
     * @param maxBounces     Maximum number of wall reflections (default 3)
     * @param maxLength      Maximum total line length to draw
     *
     * @return List of trajectory segments
     */
    fun calculateTrajectory(
        startX: Float,
        startY: Float,
        angleDegrees: Float,
        boardLeft: Float,
        boardTop: Float,
        boardRight: Float,
        boardBottom: Float,
        maxBounces: Int = 3,
        maxLength: Float = 3000f
    ): List<TrajectorySegment> {

        val segments = mutableListOf<TrajectorySegment>()
        val angleRad = Math.toRadians(angleDegrees.toDouble()).toFloat()

        var currentPos = Vector2(startX, startY)
        var direction = Vector2(cos(angleRad), sin(angleRad)).normalized()
        var remainingLength = maxLength
        var bounces = 0

        while (remainingLength > 0 && bounces <= maxBounces) {
            // Find the next wall collision
            val collision = findWallCollision(
                currentPos, direction,
                boardLeft, boardTop, boardRight, boardBottom
            )

            val segmentLength = minOf((collision.second - currentPos).length(), remainingLength)
            val endPos = currentPos + direction * segmentLength

            segments.add(
                TrajectorySegment(
                    start = currentPos,
                    end = endPos,
                    isBankShot = bounces > 0
                )
            )

            remainingLength -= segmentLength

            if ((collision.second - currentPos).length() > segmentLength) {
                // Didn't reach the wall
                break
            }

            // Reflect direction off the wall
            direction = reflectDirection(direction, collision.first)
            currentPos = collision.second
            bounces++
        }

        return segments
    }

    /**
     * Find the first wall the ray hits.
     * Returns (wallNormal, hitPoint)
     */
    private fun findWallCollision(
        pos: Vector2,
        dir: Vector2,
        left: Float, top: Float, right: Float, bottom: Float
    ): Pair<Vector2, Vector2> {

        var minT = Float.MAX_VALUE
        var hitNormal = Vector2(0f, -1f)

        // Check each wall: left, right, top, bottom
        val walls = listOf(
            Triple(left, Vector2(1f, 0f), true),   // Left wall, normal points right
            Triple(right, Vector2(-1f, 0f), true),  // Right wall, normal points left
            Triple(top, Vector2(0f, 1f), false),    // Top wall, normal points down
            Triple(bottom, Vector2(0f, -1f), false) // Bottom wall, normal points up
        )

        for ((wallVal, normal, isVertical) in walls) {
            val t: Float
            if (isVertical) {
                if (abs(dir.x) < 0.0001f) continue
                t = (wallVal - pos.x) / dir.x
            } else {
                if (abs(dir.y) < 0.0001f) continue
                t = (wallVal - pos.y) / dir.y
            }

            if (t > 0.001f && t < minT) {
                minT = t
                hitNormal = normal
            }
        }

        val hitPoint = if (minT == Float.MAX_VALUE) {
            pos + dir * 2000f
        } else {
            pos + dir * minT
        }

        return Pair(hitNormal, hitPoint)
    }

    /**
     * Reflect a direction vector off a wall with the given normal.
     * Formula: r = d - 2*(d·n)*n
     */
    private fun reflectDirection(direction: Vector2, normal: Vector2): Vector2 {
        val dot = direction.dot(normal)
        return Vector2(
            direction.x - 2 * dot * normal.x,
            direction.y - 2 * dot * normal.y
        ).normalized()
    }

    /**
     * Calculate the angle (in degrees) between two points.
     * Used to show the current aim angle indicator.
     */
    fun angleBetweenPoints(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val angle = Math.toDegrees(atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
        return (angle + 360) % 360
    }

    /**
     * Calculate where a coin will land after being struck from strikerPos
     * in the direction of targetPos.
     *
     * Returns the predicted landing position for ghost overlay.
     */
    fun predictCoinLanding(
        strikerX: Float,
        strikerY: Float,
        targetX: Float,
        targetY: Float,
        boardLeft: Float,
        boardTop: Float,
        boardRight: Float,
        boardBottom: Float
    ): Vector2 {
        val angle = angleBetweenPoints(strikerX, strikerY, targetX, targetY)
        val segments = calculateTrajectory(
            targetX, targetY, angle,
            boardLeft, boardTop, boardRight, boardBottom,
            maxBounces = 1,
            maxLength = 800f
        )
        return segments.lastOrNull()?.end ?: Vector2(targetX, targetY)
    }
}
