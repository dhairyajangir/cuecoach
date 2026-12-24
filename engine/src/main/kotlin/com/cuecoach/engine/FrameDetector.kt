package com.cuecoach.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Normalized (0..1) screen bounds of the detected playing surface (felt). */
data class TableBounds(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
) {
    val width get() = right - left
    val height get() = bottom - top

    /** Maps a table coordinate in millimetres back to normalized screen space (0..1). */
    fun toNormalized(tablePoint: Vec): Vec = Vec(
        left + (tablePoint.x / Table.WIDTH) * width,
        top + (tablePoint.y / Table.HEIGHT) * height,
    )

    /** Maps a normalized screen point (0..1) into table millimetres. */
    fun toTable(normPoint: Vec): Vec = Table.clamp(
        Vec(
            ((normPoint.x - left) / width) * Table.WIDTH,
            ((normPoint.y - top) / height) * Table.HEIGHT,
        ),
    )
}

/** Result of scanning a screenshot or live screen frame for an 8-ball pool table. */
data class DetectedTable(
    val bounds: TableBounds,
    val cue: Vec,
    val balls: List<Vec>,
    /** 0..1 confidence score based on table geometry and cue-ball match quality. */
    val confidence: Double,
)

/**
 * Pure-Kotlin, zero-dependency detector for 8-ball pool tables and balls.
 * Calibrated for solid/gradient felt themes (blue, red, green, teal) such as Miniclip 8 Ball Pool.
 */
object FrameDetector {
    private const val HUE_BINS = 36
    private const val FELT_HUE_TOLERANCE = 22.0
    private const val MIN_FELT_FRACTION = 0.35
    private const val MIN_TABLE_RATIO = 0.30
    private const val MIN_ASPECT = 1.45
    private const val MAX_ASPECT = 2.55
    private const val MAX_BALLS = 15

    private data class Hsv(val h: Double, val s: Double, val v: Double)

    private data class Blob(
        val cx: Double,
        val cy: Double,
        val area: Int,
        val width: Int,
        val height: Int,
        val meanS: Double,
        val meanV: Double,
        val whiteFraction: Double,
    ) {
        val whitenessScore: Double get() = whiteFraction * 2.0 + (1.0 - meanS) + meanV
    }

    /**
     * Detects the pool table, white cue ball, and object balls in an ARGB pixel buffer.
     * Returns null when no valid pool table is visible.
     */
    fun detect(argb: IntArray, width: Int, height: Int): DetectedTable? {
        if (width < 64 || height < 48 || argb.size < width * height) return null

        val felt = estimateFeltColor(argb, width, height) ?: return null
        val boundsPx = detectTableRect(argb, width, height, felt) ?: return null

        val left = boundsPx[0]
        val top = boundsPx[1]
        val right = boundsPx[2]
        val bottom = boundsPx[3]
        val tw = right - left
        val th = bottom - top

        val expectedDia = th * (2.0 * Table.BALL_RADIUS / Table.HEIGHT)
        if (expectedDia < 4.0) return null

        val blobs = detectBlobs(argb, width, height, left, top, right, bottom, felt, expectedDia)
        if (blobs.isEmpty()) return null

        val cueBlob = blobs
            .filter { it.whiteFraction >= 0.25 && it.meanV >= 0.65 }
            .maxByOrNull { it.whitenessScore }
            ?: return null

        val normBounds = TableBounds(
            left = left.toDouble() / width,
            top = top.toDouble() / height,
            right = right.toDouble() / width,
            bottom = bottom.toDouble() / height,
        )

        val cue = normBounds.toTable(Vec(cueBlob.cx / width, cueBlob.cy / height))
        val objectBalls = blobs
            .filter { it !== cueBlob }
            .sortedByDescending { it.area }
            .take(MAX_BALLS)
            .map { normBounds.toTable(Vec(it.cx / width, it.cy / height)) }

        val aspect = tw.toDouble() / th.toDouble()
        val aspectScore = 1.0 - min(1.0, abs(aspect - 2.0) / 0.6)
        val confidence = (0.45 * aspectScore + 0.35 * min(1.0, cueBlob.whiteFraction / 0.65) + 0.20)
            .coerceIn(0.0, 1.0)

        return DetectedTable(normBounds, cue, objectBalls, confidence)
    }

    private fun estimateFeltColor(argb: IntArray, width: Int, height: Int): Hsv? {
        val bins = IntArray(HUE_BINS)
        val sumS = DoubleArray(HUE_BINS)
        val sumV = DoubleArray(HUE_BINS)

        val x0 = (width * 0.22).toInt()
        val x1 = (width * 0.78).toInt()
        val y0 = (height * 0.22).toInt()
        val y1 = (height * 0.78).toInt()
        val step = max(1, min(width, height) / 96)

        var total = 0
        for (y in y0 until y1 step step) {
            val row = y * width
            for (x in x0 until x1 step step) {
                val hsv = rgbToHsv(argb[row + x])
                if (hsv.s >= 0.25 && hsv.v >= 0.20) {
                    val bin = ((hsv.h / 360.0) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
                    bins[bin]++
                    sumS[bin] += hsv.s
                    sumV[bin] += hsv.v
                    total++
                }
            }
        }
        if (total < 20) return null

        var bestBin = 0
        for (i in 1 until HUE_BINS) {
            if (bins[i] > bins[bestBin]) bestBin = i
        }
        val count = bins[bestBin]
        if (count < total * 0.25) return null

        val hue = (bestBin + 0.5) * (360.0 / HUE_BINS)
        return Hsv(hue, sumS[bestBin] / count, sumV[bestBin] / count)
    }

    private fun isFelt(pixel: Int, felt: Hsv): Boolean {
        val hsv = rgbToHsv(pixel)
        if (hsv.s < 0.20 || hsv.v < 0.16) return false
        val dh = hueDiff(hsv.h, felt.h)
        if (dh > FELT_HUE_TOLERANCE) return false
        if (abs(hsv.v - felt.v) > 0.42) return false
        return true
    }

    private fun detectTableRect(argb: IntArray, width: Int, height: Int, felt: Hsv): IntArray? {
        val rowCounts = IntArray(height)
        for (y in 0 until height) {
            val row = y * width
            var c = 0
            for (x in 0 until width) {
                if (isFelt(argb[row + x], felt)) c++
            }
            rowCounts[y] = c
        }

        val (top, bottom) = longestRun(rowCounts, (width * MIN_FELT_FRACTION).toInt()) ?: return null
        val th = bottom - top + 1
        if (th < height * MIN_TABLE_RATIO) return null

        val colCounts = IntArray(width)
        for (y in top..bottom) {
            val row = y * width
            for (x in 0 until width) {
                if (isFelt(argb[row + x], felt)) colCounts[x]++
            }
        }

        val (left, right) = longestRun(colCounts, (th * MIN_FELT_FRACTION).toInt()) ?: return null
        val tw = right - left + 1
        if (tw < width * MIN_TABLE_RATIO) return null

        val aspect = tw.toDouble() / th.toDouble()
        if (aspect < MIN_ASPECT || aspect > MAX_ASPECT) return null

        return intArrayOf(left, top, right, bottom)
    }

    private fun longestRun(counts: IntArray, threshold: Int): Pair<Int, Int>? {
        var bestStart = -1
        var bestEnd = -1
        var start = -1
        for (i in counts.indices) {
            if (counts[i] >= threshold) {
                if (start == -1) start = i
                if (i - start > bestEnd - bestStart) {
                    bestStart = start
                    bestEnd = i
                }
            } else {
                start = -1
            }
        }
        return if (bestStart >= 0 && bestEnd > bestStart) bestStart to bestEnd else null
    }

    private fun detectBlobs(
        argb: IntArray,
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        felt: Hsv,
        expectedDia: Double,
    ): List<Blob> {
        val inset = max(2, (expectedDia * 0.55).toInt())
        val x0 = (left + inset).coerceIn(0, width - 1)
        val x1 = (right - inset).coerceIn(x0, width - 1)
        val y0 = (top + inset).coerceIn(0, height - 1)
        val y1 = (bottom - inset).coerceIn(y0, height - 1)

        val maskW = x1 - x0 + 1
        val maskH = y1 - y0 + 1
        val candidate = BooleanArray(maskW * maskH)
        val visited = BooleanArray(maskW * maskH)

        val feltRgb = hsvToRgb(felt)
        val fr = (feltRgb shr 16) and 0xFF
        val fg = (feltRgb shr 8) and 0xFF
        val fb = feltRgb and 0xFF

        for (y in y0..y1) {
            val row = y * width
            val mRow = (y - y0) * maskW
            for (x in x0..x1) {
                val p = argb[row + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val dist = sqrt(((r - fr) * (r - fr) + (g - fg) * (g - fg) + (b - fb) * (b - fb)).toDouble())
                if (dist > 82.0 && !isFelt(p, felt)) {
                    candidate[mRow + (x - x0)] = true
                }
            }
        }

        val expectedArea = Math.PI * (expectedDia / 2.0) * (expectedDia / 2.0)
        val minArea = max(6.0, expectedArea * 0.25).toInt()
        val maxArea = max(40.0, expectedArea * 2.6).toInt()
        val maxDim = (expectedDia * 2.2).toInt().coerceAtLeast(10)

        val queue = IntArray(maskW * maskH)
        val blobs = mutableListOf<Blob>()

        for (idx in candidate.indices) {
            if (!candidate[idx] || visited[idx]) continue
            var head = 0
            var tail = 0
            queue[tail++] = idx
            visited[idx] = true

            var area = 0
            var sumX = 0.0
            var sumY = 0.0
            var minX = Int.MAX_VALUE
            var maxX = Int.MIN_VALUE
            var minY = Int.MAX_VALUE
            var maxY = Int.MIN_VALUE
            var sumS = 0.0
            var sumV = 0.0
            var whites = 0

            while (head < tail) {
                val cur = queue[head++]
                val mx = cur % maskW
                val my = cur / maskW
                val px = x0 + mx
                val py = y0 + my

                area++
                sumX += px
                sumY += py
                if (px < minX) minX = px
                if (px > maxX) maxX = px
                if (py < minY) minY = py
                if (py > maxY) maxY = py

                val hsv = rgbToHsv(argb[py * width + px])
                sumS += hsv.s
                sumV += hsv.v
                if (hsv.s < 0.25 && hsv.v > 0.72) whites++

                if (mx > 0 && candidate[cur - 1] && !visited[cur - 1]) {
                    visited[cur - 1] = true
                    queue[tail++] = cur - 1
                }
                if (mx + 1 < maskW && candidate[cur + 1] && !visited[cur + 1]) {
                    visited[cur + 1] = true
                    queue[tail++] = cur + 1
                }
                if (my > 0 && candidate[cur - maskW] && !visited[cur - maskW]) {
                    visited[cur - maskW] = true
                    queue[tail++] = cur - maskW
                }
                if (my + 1 < maskH && candidate[cur + maskW] && !visited[cur + maskW]) {
                    visited[cur + maskW] = true
                    queue[tail++] = cur + maskW
                }
            }

            if (area < minArea || area > maxArea) continue
            val bw = maxX - minX + 1
            val bh = maxY - minY + 1
            if (bw > maxDim || bh > maxDim) continue
            val boxRatio = bw.toDouble() / bh.toDouble()
            if (boxRatio < 0.45 || boxRatio > 2.2) continue
            val fillRatio = area.toDouble() / (bw * bh).toDouble()
            if (fillRatio < 0.32) continue

            blobs += Blob(
                cx = sumX / area,
                cy = sumY / area,
                area = area,
                width = bw,
                height = bh,
                meanS = sumS / area,
                meanV = sumV / area,
                whiteFraction = whites.toDouble() / area,
            )
        }
        return blobs
    }

    private fun hueDiff(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return if (d > 180.0) 360.0 - d else d
    }

    private fun rgbToHsv(argb: Int): Hsv {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val h = when {
            delta < 1e-6 -> 0.0
            maxC == r -> 60.0 * (((g - b) / delta) % 6.0)
            maxC == g -> 60.0 * (((b - r) / delta) + 2.0)
            else -> 60.0 * (((r - g) / delta) + 4.0)
        }.let { if (it < 0.0) it + 360.0 else it }

        val s = if (maxC < 1e-6) 0.0 else delta / maxC
        return Hsv(h, s, maxC)
    }

    private fun hsvToRgb(hsv: Hsv): Int {
        val c = hsv.v * hsv.s
        val x = c * (1.0 - abs(((hsv.h / 60.0) % 2.0) - 1.0))
        val m = hsv.v - c
        val (r1, g1, b1) = when ((hsv.h / 60.0).toInt()) {
            0 -> Triple(c, x, 0.0)
            1 -> Triple(x, c, 0.0)
            2 -> Triple(0.0, c, x)
            3 -> Triple(0.0, x, c)
            4 -> Triple(x, 0.0, c)
            else -> Triple(c, 0.0, x)
        }
        val r = ((r1 + m) * 255.0).toInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255.0).toInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255.0).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
