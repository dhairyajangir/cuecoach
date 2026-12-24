package com.cuecoach.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameDetectorTest {
    private fun renderTable(
        width: Int = 400,
        height: Int = 200,
        bgColor: Int = 0xFF182034.toInt(),
        feltColor: Int,
        cueNorm: Vec,
        ballsNorm: List<Pair<Vec, Int>>,
    ): IntArray {
        val pixels = IntArray(width * height) { bgColor }
        val left = (width * 0.16).toInt()
        val right = (width * 0.84).toInt()
        val top = (height * 0.16).toInt()
        val bottom = (height * 0.84).toInt()

        for (y in top..bottom) {
            for (x in left..right) {
                pixels[y * width + x] = feltColor
            }
        }

        val radius = ((bottom - top) * (Table.BALL_RADIUS / Table.HEIGHT)).coerceAtLeast(3.0)
        fun drawBall(norm: Vec, color: Int) {
            val cx = left + norm.x * (right - left)
            val cy = top + norm.y * (bottom - top)
            val r2 = radius * radius
            for (y in (cy - radius).toInt()..(cy + radius).toInt()) {
                if (y !in 0 until height) continue
                for (x in (cx - radius).toInt()..(cx + radius).toInt()) {
                    if (x !in 0 until width) continue
                    val dx = x - cx
                    val dy = y - cy
                    if (dx * dx + dy * dy <= r2) pixels[y * width + x] = color
                }
            }
        }

        drawBall(cueNorm, 0xFFFFFFFF.toInt())
        ballsNorm.forEach { (pos, color) -> drawBall(pos, color) }
        return pixels
    }

    @Test
    fun detectsBlueFeltTableAndBalls() {
        val pixels = renderTable(
            feltColor = 0xFF2B8FC0.toInt(),
            cueNorm = Vec(0.35, 0.50),
            ballsNorm = listOf(
                Vec(0.70, 0.35) to 0xFFF5BE00.toInt(),
                Vec(0.78, 0.65) to 0xFFC82323.toInt(),
            ),
        )
        val result = FrameDetector.detect(pixels, 400, 200)
        assertNotNull(result)
        result!!
        assertEquals(2, result.balls.size)
        assertTrue(result.bounds.left in 0.14..0.18)
        assertTrue(result.bounds.right in 0.82..0.86)
        assertTrue(result.cue.x in 750.0..1050.0)
        assertTrue(result.confidence > 0.7)
    }

    @Test
    fun detectsRedFeltTableAndFindsShot() {
        val pixels = renderTable(
            feltColor = 0xFF9E1A16.toInt(),
            cueNorm = Vec(0.28, 0.52),
            ballsNorm = listOf(
                Vec(0.65, 0.48) to 0xFFF5BE00.toInt(),
            ),
        )
        val result = FrameDetector.detect(pixels, 400, 200)
        assertNotNull(result)
        result!!
        assertEquals(1, result.balls.size)
        val shots = ShotSolver.solve(result.cue, result.balls)
        assertTrue(shots.isNotEmpty())
    }

    @Test
    fun detectsGreenFeltTable() {
        val pixels = renderTable(
            feltColor = 0xFF1B6E53.toInt(),
            cueNorm = Vec(0.30, 0.60),
            ballsNorm = listOf(
                Vec(0.75, 0.30) to 0xFF1950BE.toInt(),
            ),
        )
        val result = FrameDetector.detect(pixels, 400, 200)
        assertNotNull(result)
        assertEquals(1, result!!.balls.size)
    }

    @Test
    fun rejectsNonTableScreen() {
        val pixels = IntArray(400 * 200) { 0xFF182034.toInt() }
        assertNull(FrameDetector.detect(pixels, 400, 200))
    }
}
