package com.cuecoach.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShotSolverTest {
    private val r = Table.BALL_RADIUS
    private val topRight = Table.pockets.first { it.name == "top right" }

    /** A point [back] millimetres behind [ball] on the line from the top right pocket. */
    private fun behind(ball: Vec, back: Double) = ball - (topRight.target - ball).unit() * back

    private fun directTo(pocket: Pocket, shots: List<Shot>) =
        shots.firstOrNull { !it.isBank && it.pocket == pocket }

    @Test
    fun ghostBallSitsOneDiameterBehindTheBall() {
        val ghost = Geometry.ghostBall(Vec(500.0, 500.0), Vec(900.0, 500.0))
        assertEquals(500.0 - 2 * r, ghost.x, 1e-9)
        assertEquals(500.0, ghost.y, 1e-9)
    }

    @Test
    fun straightShotHasNoCutAndCueStops() {
        val ball = Vec(2000.0, 500.0)
        val shot = directTo(topRight, ShotSolver.solve(behind(ball, 600.0), listOf(ball)))
        assertNotNull(shot)
        assertEquals(0.0, shot!!.cutDegrees, 0.01)
        assertEquals(shot.ghost.x, shot.cuePathAfter.last().x, 1e-6)
        assertFalse(shot.scratchRisk)
    }

    @Test
    fun ballInTheWayOfThePocketBlocksTheShot() {
        val ball = Vec(2000.0, 500.0)
        val blocker = ball + (topRight.target - ball) * 0.5
        val shots = ShotSolver.solve(behind(ball, 600.0), listOf(ball, blocker))
        assertTrue(shots.none { it.ballIndex == 0 && !it.isBank && it.pocket == topRight })
    }

    @Test
    fun ballInTheWayOfTheCueBlocksTheShot() {
        val ball = Vec(2000.0, 500.0)
        val cue = behind(ball, 600.0)
        val blocker = behind(ball, 300.0)
        val shots = ShotSolver.solve(cue, listOf(ball, blocker))
        assertTrue(shots.none { it.ballIndex == 0 && it.pocket == topRight && !it.isBank })
    }

    @Test
    fun tooThinACutIsRejected() {
        val ball = Vec(2000.0, 500.0)
        // Cue ball past the object ball, on the pocket side: the cut would be over 90 degrees.
        val cue = ball + (topRight.target - ball).unit() * 200.0
        assertTrue(ShotSolver.solve(cue, listOf(ball)).none { it.pocket == topRight && !it.isBank })
    }

    @Test
    fun bankBouncesAtMirrorAngles() {
        val shots = ShotSolver.solve(Vec(900.0, 900.0), listOf(Vec(1100.0, 600.0)))
        val banks = shots.filter { it.isBank }
        assertTrue(banks.isNotEmpty())
        for (shot in banks) {
            val (ball, bounce, target) = shot.objectPath
            val incoming = (bounce - ball).unit()
            val outgoing = (target - bounce).unit()
            val onSideRail = bounce.x == r || bounce.x == Table.WIDTH - r
            val kept = if (onSideRail) incoming.y to outgoing.y else incoming.x to outgoing.x
            val flipped = if (onSideRail) incoming.x to outgoing.x else incoming.y to outgoing.y
            assertEquals(kept.first, kept.second, 1e-6)
            assertEquals(flipped.first, -flipped.second, 1e-6)
        }
    }

    @Test
    fun bankThatComesBackIntoTheCueBallIsRejected() {
        val bottomLeft = Table.pockets.first { it.name == "bottom left" }
        val rightRail = Table.WIDTH - r
        val ball = Vec(2300.0, 1050.0)
        val mirrored = Vec(2 * rightRail - bottomLeft.target.x, bottomLeft.target.y)
        val cue = Geometry.ghostBall(ball, mirrored) - (mirrored - ball).unit() * 500.0
        val shots = ShotSolver.solve(cue, listOf(ball))
        assertTrue(shots.none { it.isBank && it.pocket == bottomLeft && it.objectPath[1].x == rightRail })
    }

    @Test
    fun cuePathIntoAPocketIsFlaggedAsScratchRisk() {
        // A 40 degree cut just below the top middle pocket: the tangent line runs into it.
        val ball = Vec(1370.0, 250.0)
        val line = (topRight.target - ball).unit()
        val across = Vec(line.y, -line.x)
        val ghost = Geometry.ghostBall(ball, topRight.target)
        val cut = Math.toRadians(40.0)
        val cue = ghost - (line * kotlin.math.cos(cut) + across * kotlin.math.sin(cut)) * 400.0
        val shot = directTo(topRight, ShotSolver.solve(cue, listOf(ball)))
        assertNotNull(shot)
        assertTrue(shot!!.scratchRisk)
    }

    @Test
    fun shotsAreOrderedEasiestFirst() {
        val shots = ShotSolver.solve(Vec(700.0, 700.0), listOf(Vec(1900.0, 400.0), Vec(500.0, 300.0)))
        assertTrue(shots.size > 1)
        assertEquals(shots.map { it.difficulty }.sorted(), shots.map { it.difficulty })
    }
}
