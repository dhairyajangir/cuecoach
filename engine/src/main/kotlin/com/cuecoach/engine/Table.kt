package com.cuecoach.engine

import kotlin.math.hypot

/** A point or direction on the table. Units are millimetres, origin top left. */
data class Vec(val x: Double, val y: Double) {
    operator fun plus(o: Vec) = Vec(x + o.x, y + o.y)
    operator fun minus(o: Vec) = Vec(x - o.x, y - o.y)
    operator fun times(k: Double) = Vec(x * k, y * k)

    fun dot(o: Vec) = x * o.x + y * o.y
    val length get() = hypot(x, y)
    fun unit(): Vec = length.let { if (it == 0.0) Vec(0.0, 0.0) else Vec(x / it, y / it) }
    fun distanceTo(o: Vec) = (this - o).length
}

/**
 * A pocket. [target] is where a potted ball's centre is aimed, [axis] is the direction
 * of travel straight into the pocket, and [maxEntryDegrees] is how far off that axis
 * a ball can still drop.
 */
data class Pocket(val name: String, val target: Vec, val axis: Vec, val maxEntryDegrees: Double)

object Table {
    const val WIDTH = 2540.0
    const val HEIGHT = 1270.0
    const val BALL_RADIUS = 28.6

    /** A ball centre this close to a pocket target drops. */
    const val CAPTURE_RADIUS = 55.0

    private const val INSET = 15.0

    val pockets: List<Pocket> = listOf(
        corner("top left", INSET, INSET, -1.0, -1.0),
        side("top middle", 0.0, -1.0),
        corner("top right", WIDTH - INSET, INSET, 1.0, -1.0),
        corner("bottom left", INSET, HEIGHT - INSET, -1.0, 1.0),
        side("bottom middle", HEIGHT, 1.0),
        corner("bottom right", WIDTH - INSET, HEIGHT - INSET, 1.0, 1.0),
    )

    private fun corner(name: String, x: Double, y: Double, ax: Double, ay: Double) =
        Pocket(name, Vec(x, y), Vec(ax, ay).unit(), 50.0)

    private fun side(name: String, y: Double, ay: Double) =
        Pocket(name, Vec(WIDTH / 2, y), Vec(0.0, ay), 60.0)

    /** Keeps a ball centre on the playing surface. */
    fun clamp(p: Vec) = Vec(
        p.x.coerceIn(BALL_RADIUS, WIDTH - BALL_RADIUS),
        p.y.coerceIn(BALL_RADIUS, HEIGHT - BALL_RADIUS),
    )

    fun contains(p: Vec) = p.distanceTo(clamp(p)) < 1e-6
}
