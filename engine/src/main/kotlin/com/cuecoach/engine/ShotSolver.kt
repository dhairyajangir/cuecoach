package com.cuecoach.engine

import kotlin.math.abs
import kotlin.math.sin

data class Shot(
    val ballIndex: Int,
    val pocket: Pocket,
    /** Cue ball centre at the moment of contact. */
    val ghost: Vec,
    val cutDegrees: Double,
    /** Object ball, then the cushion bounce for a bank, then the pocket. */
    val objectPath: List<Vec>,
    /** Rough cue ball path after contact, assuming a stun shot. */
    val cuePathAfter: List<Vec>,
    val scratchRisk: Boolean,
    /** Lower is easier. */
    val difficulty: Double,
    /** Estimated make confidence (1..99). */
    val confidence: Int = 50,
    /** Short human-readable cue badge ("EASY", "CLEAN", "TRICKY", "BANK", "RISKY"). */
    val tier: String = "CLEAN",
    /** Concise auto-coaching instruction for where/how to hit. */
    val advice: String = "",
) {
    val isBank get() = objectPath.size > 2
}

object ShotSolver {
    private const val MAX_CUT_DEGREES = 75.0
    private const val R = Table.BALL_RADIUS

    /** Keeps bank bounces away from the pocket mouths, where there is no cushion. */
    private const val POCKET_MOUTH = 100.0
    private const val AFTER_CONTACT_REACH = 1200.0
    private const val STEP = 5.0

    private data class Cushion(val vertical: Boolean, val at: Double) {
        fun coordinate(p: Vec) = if (vertical) p.x else p.y
        fun mirror(p: Vec) =
            if (vertical) Vec(2 * at - p.x, p.y) else Vec(p.x, 2 * at - p.y)
    }

    private val cushions = listOf(
        Cushion(true, R),
        Cushion(true, Table.WIDTH - R),
        Cushion(false, R),
        Cushion(false, Table.HEIGHT - R),
    )

    /** Every makeable shot, easiest first. */
    fun solve(cue: Vec, balls: List<Vec>): List<Shot> {
        val shots = mutableListOf<Shot>()
        balls.forEachIndexed { index, ball ->
            val others = balls.filterIndexed { i, _ -> i != index }
            for (pocket in Table.pockets) {
                direct(cue, index, ball, others, pocket)?.let { shots += it }
                for (cushion in cushions) {
                    bank(cue, index, ball, others, pocket, cushion)?.let { shots += it }
                }
            }
        }
        return shots.sortedBy { it.difficulty }
    }

    private fun direct(cue: Vec, index: Int, ball: Vec, others: List<Vec>, pocket: Pocket): Shot? {
        if (!entersPocket(ball, pocket)) return null
        if (!Geometry.pathClear(ball, pocket.target, others)) return null
        return shot(cue, index, others, pocket, listOf(ball, pocket.target))
    }

    private fun bank(
        cue: Vec,
        index: Int,
        ball: Vec,
        others: List<Vec>,
        pocket: Pocket,
        cushion: Cushion,
    ): Shot? {
        // A pocket sitting on this cushion cannot be banked into off it.
        if (abs(cushion.coordinate(pocket.target) - cushion.at) < 2 * R) return null

        val mirrored = cushion.mirror(pocket.target)
        val travel = cushion.coordinate(mirrored) - cushion.coordinate(ball)
        if (travel == 0.0) return null
        val t = (cushion.at - cushion.coordinate(ball)) / travel
        if (t <= 0.0 || t >= 1.0) return null

        val bounce = ball + (mirrored - ball) * t
        if (!Table.contains(bounce)) return null
        if (Table.pockets.any { it.target.distanceTo(bounce) < POCKET_MOUTH }) return null
        if (!entersPocket(bounce, pocket)) return null
        if (!Geometry.pathClear(ball, bounce, others)) return null
        if (!Geometry.pathClear(bounce, pocket.target, others)) return null
        // The cue ball is still close to the contact point when the ball comes back.
        val ghost = Geometry.ghostBall(ball, bounce)
        if (!Geometry.pathClear(bounce, pocket.target, listOf(ghost))) return null
        return shot(cue, index, others, pocket, listOf(ball, bounce, pocket.target))
    }

    private fun entersPocket(from: Vec, pocket: Pocket) =
        Geometry.angleDegrees(pocket.target - from, pocket.axis) <= pocket.maxEntryDegrees

    private fun shot(
        cue: Vec,
        index: Int,
        others: List<Vec>,
        pocket: Pocket,
        path: List<Vec>,
    ): Shot? {
        val ball = path[0]
        val ghost = Geometry.ghostBall(ball, path[1])
        if (!Table.contains(ghost)) return null

        val aim = ghost - cue
        val line = (path[1] - ball).unit()
        val cut = Geometry.angleDegrees(aim, line)
        if (cut > MAX_CUT_DEGREES) return null
        if (!Geometry.pathClear(cue, ghost, others)) return null

        // A stun shot leaves along the tangent line, faster the thinner the cut.
        val direction = aim.unit()
        val tangent = (direction - line * direction.dot(line)).unit()
        val reach = AFTER_CONTACT_REACH * sin(Math.toRadians(cut))
        val (end, scratch) = roll(ghost, tangent, reach, others)

        val length = aim.length + path.zipWithNext { a, b -> a.distanceTo(b) }.sum()
        // Mild position awareness: prefer leaves away from rails so next shot stays open.
        val railClearance = minOf(
            end.x - R,
            Table.WIDTH - R - end.x,
            end.y - R,
            Table.HEIGHT - R - end.y,
        ).coerceAtLeast(0.0)
        val railPenalty = if (railClearance < 90.0) 6.0 else 0.0

        val isBankShot = path.size > 2
        val difficulty = cut / MAX_CUT_DEGREES * 50 +
            length / Table.WIDTH * 20 +
            (if (isBankShot) 30 else 0) +
            (if (scratch) 40 else 0) +
            railPenalty

        val confidence = (98.0 - difficulty * 0.92).toInt().coerceIn(8, 99)
        val tier = when {
            scratch -> "RISKY"
            isBankShot -> "BANK"
            cut <= 18.0 && length < Table.WIDTH * 0.85 -> "EASY"
            cut <= 40.0 -> "CLEAN"
            else -> "TRICKY"
        }

        // Cross-product sign tells which side of the object ball the cue hits.
        val cross = direction.x * line.y - direction.y * line.x
        val sideHint = when {
            cut < 7.0 -> "Hit center"
            cross > 0.0 -> "Aim slightly left"
            else -> "Aim slightly right"
        }
        val leaveHint = when {
            scratch -> " · watch scratch"
            isBankShot -> " · cushion estimate"
            railClearance < 90.0 -> " · tight leave"
            else -> " · safe leave"
        }
        val advice = "$sideHint · ${Math.round(cut)}° cut$leaveHint"

        return Shot(index, pocket, ghost, cut, path, listOf(ghost, end), scratch, difficulty, confidence, tier, advice)
    }

    /** Rolls until [reach] runs out or a cushion, ball or pocket is met. */
    private fun roll(from: Vec, direction: Vec, reach: Double, others: List<Vec>): Pair<Vec, Boolean> {
        var at = from
        var travelled = 0.0
        while (travelled + STEP <= reach) {
            val next = at + direction * STEP
            if (Table.pockets.any { it.target.distanceTo(next) < Table.CAPTURE_RADIUS }) {
                return next to true
            }
            if (!Table.contains(next) || others.any { it.distanceTo(next) < 2 * R }) break
            at = next
            travelled += STEP
        }
        return at to false
    }
}
