package com.cuecoach.engine

import kotlin.math.acos

object Geometry {
    private const val DIAMETER = 2 * Table.BALL_RADIUS

    /** Where the cue ball's centre must be on contact to send [ball] towards [aim]. */
    fun ghostBall(ball: Vec, aim: Vec): Vec = ball - (aim - ball).unit() * DIAMETER

    fun angleDegrees(a: Vec, b: Vec): Double =
        Math.toDegrees(acos(a.unit().dot(b.unit()).coerceIn(-1.0, 1.0)))

    private fun distanceToSegment(p: Vec, from: Vec, to: Vec): Double {
        val d = to - from
        val lengthSquared = d.dot(d)
        if (lengthSquared == 0.0) return p.distanceTo(from)
        val t = ((p - from).dot(d) / lengthSquared).coerceIn(0.0, 1.0)
        return p.distanceTo(from + d * t)
    }

    /** True if a ball can roll from [from] to [to] without touching any of [others]. */
    fun pathClear(from: Vec, to: Vec, others: List<Vec>): Boolean =
        others.none { distanceToSegment(it, from, to) < DIAMETER - 0.01 }
}
