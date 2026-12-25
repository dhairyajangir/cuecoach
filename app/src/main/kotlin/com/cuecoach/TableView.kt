package com.cuecoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import com.cuecoach.engine.Shot
import com.cuecoach.engine.ShotSolver
import com.cuecoach.engine.Table
import com.cuecoach.engine.Vec
import kotlin.math.min

/** Plain-language HUD summary emitted whenever the recommended shot changes. */
data class ShotStatus(
    val headline: String,
    val detail: String = "",
)

/**
 * Refined billiard practice table grounded in real materials:
 * matte walnut-slate rails, tournament emerald cloth, crisp chalk-white aim line,
 * warm brass target path, and quiet dashed runner-up preview.
 */
class TableView(context: Context) : View(context) {
    var onShotUpdated: (ShotStatus) -> Unit = {}

    private var cue = Vec(0.0, 0.0)
    private val balls = linkedMapOf<Int, Vec>()
    private var shots: List<Shot> = emptyList()
    private var numbers: List<Int> = emptyList()
    private var selected = 0

    private var scale = 1f
    private var originX = 0f
    private var originY = 0f

    private var dragging: Int? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        reset()
    }

    fun reset() {
        cue = Vec(650.0, 800.0)
        balls.clear()
        balls[1] = Vec(1800.0, 420.0)
        balls[2] = Vec(1450.0, 900.0)
        balls[3] = Vec(2150.0, 850.0)
        solve()
    }

    fun addBall() {
        val number = (1..15).firstOrNull { it !in balls } ?: return
        balls[number] = freeSpot() ?: return
        solve()
    }

    fun nextShot() {
        if (shots.isEmpty()) return
        selected = (selected + 1) % shots.size
        report()
        invalidate()
    }

    fun saveLayout(): FloatArray =
        (listOf(0 to cue) + balls.toList())
            .flatMap { (n, p) -> listOf(n.toFloat(), p.x.toFloat(), p.y.toFloat()) }
            .toFloatArray()

    fun restoreLayout(layout: FloatArray) {
        balls.clear()
        for (i in layout.indices step 3) {
            val position = Vec(layout[i + 1].toDouble(), layout[i + 2].toDouble())
            val number = layout[i].toInt()
            if (number == 0) cue = position else balls[number] = position
        }
        solve()
    }

    private fun solve() {
        numbers = balls.keys.toList()
        shots = ShotSolver.solve(cue, balls.values.toList())
        selected = 0
        report()
        invalidate()
    }

    private fun report() {
        val shot = shots.getOrNull(selected)
        onShotUpdated(
            when {
                balls.isEmpty() -> ShotStatus(context.getString(R.string.no_balls))
                shot == null -> ShotStatus(context.getString(R.string.no_shot))
                else -> {
                    val headline = "Ball ${numbers[shot.ballIndex]} to ${shot.pocket.name}"
                    val detail = "${shot.advice} · ${shot.confidence}% likely"
                    ShotStatus(headline, detail)
                }
            },
        )
    }

    private fun others(number: Int): List<Vec> =
        (listOf(0 to cue) + balls.toList()).filter { it.first != number }.map { it.second }

    private fun separate(wanted: Vec, others: List<Vec>): Vec? {
        val diameter = 2 * Table.BALL_RADIUS
        var p = Table.clamp(wanted)
        repeat(8) {
            val hit = others.firstOrNull { it.distanceTo(p) < diameter - 0.01 } ?: return p
            val away = (p - hit).unit().let { if (it.length == 0.0) Vec(1.0, 0.0) else it }
            p = Table.clamp(hit + away * diameter)
        }
        return null
    }

    private fun freeSpot(): Vec? {
        val taken = others(-1)
        for (row in 0..4) {
            for (column in 0..20) {
                val p = Vec(Table.WIDTH / 2 + (column - 10) * 100.0, Table.HEIGHT / 2 + (row - 2) * 100.0)
                if (taken.none { it.distanceTo(p) < 3 * Table.BALL_RADIUS }) return p
            }
        }
        return null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val outerWidth = Table.WIDTH + 2 * RAIL
        val outerHeight = Table.HEIGHT + 2 * RAIL
        scale = min(w / outerWidth, h / outerHeight).toFloat()
        originX = (w - Table.WIDTH.toFloat() * scale) / 2
        originY = (h - Table.HEIGHT.toFloat() * scale) / 2
    }

    private fun sx(x: Double) = originX + x.toFloat() * scale
    private fun sy(y: Double) = originY + y.toFloat() * scale
    private fun toTable(x: Float, y: Float) =
        Vec(((x - originX) / scale).toDouble(), ((y - originY) / scale).toDouble())

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val at = toTable(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragging = (listOf(0 to cue) + balls.toList())
                    .filter { it.second.distanceTo(at) < GRAB_RADIUS }
                    .minByOrNull { it.second.distanceTo(at) }
                    ?.first
                return dragging != null
            }
            MotionEvent.ACTION_MOVE -> {
                val number = dragging ?: return false
                val p = separate(at, others(number)) ?: return true
                if (number == 0) cue = p else balls[number] = p
                solve()
            }
            MotionEvent.ACTION_UP -> {
                val number = dragging ?: return false
                if (number != 0 && at.distanceTo(Table.clamp(at)) > RAIL) {
                    balls.remove(number)
                    solve()
                }
                dragging = null
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> dragging = null
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onDraw(canvas: Canvas) {
        drawTable(canvas)
        if (shots.size > 1) {
            drawRunnerUp(canvas, shots[if (selected == 0) 1 else 0])
        }
        shots.getOrNull(selected)?.let { drawShot(canvas, it) }
        drawBall(canvas, cue, 0)
        balls.forEach { (number, position) -> drawBall(canvas, position, number) }
    }

    private fun fill(color: Int) = paint.apply {
        style = Paint.Style.FILL
        shader = null
        this.color = color
        pathEffect = null
    }

    private fun stroke(color: Int, width: Float) = paint.apply {
        style = Paint.Style.STROKE
        shader = null
        this.color = color
        strokeWidth = width * scale
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        pathEffect = null
    }

    private fun drawTable(canvas: Canvas) {
        val rail = RAIL.toFloat() * scale
        val l = sx(0.0)
        val t = sy(0.0)
        val r = sx(Table.WIDTH)
        val b = sy(Table.HEIGHT)

        // Subtle table drop shadow.
        canvas.drawRoundRect(
            l - rail, t - rail + rail * 0.14f, r + rail, b + rail + rail * 0.14f,
            rail * 0.85f, rail * 0.85f, fill(Color.argb(110, 0, 0, 0)),
        )

        // Matte walnut-slate rail frame.
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        paint.shader = LinearGradient(
            l - rail, t - rail, r + rail, b + rail,
            Color.rgb(42, 35, 31), Color.rgb(24, 20, 18), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(l - rail, t - rail, r + rail, b + rail, rail * 0.85f, rail * 0.85f, paint)
        paint.shader = null

        stroke(Color.argb(38, 255, 255, 255), 3.5f)
        canvas.drawRoundRect(l - rail, t - rail, r + rail, b + rail, rail * 0.85f, rail * 0.85f, paint)

        // Tournament emerald cloth with natural overhead falloff.
        paint.style = Paint.Style.FILL
        paint.alpha = 255
        paint.shader = RadialGradient(
            (l + r) / 2f, (t + b) / 2f, (r - l) * 0.62f,
            Color.rgb(24, 110, 86), Color.rgb(15, 76, 62), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(l, t, r, b, paint)
        paint.shader = null

        stroke(Color.argb(46, 0, 0, 0), 6f)
        canvas.drawRect(l, t, r, b, paint)

        // Quiet headstring line.
        stroke(Color.argb(32, 255, 255, 255), 2.5f)
        val headX = sx(Table.WIDTH * 0.25)
        canvas.drawLine(headX, t, headX, b, paint)

        // Recessed pockets.
        for (pocket in Table.pockets) {
            val px = sx(pocket.target.x)
            val py = sy(pocket.target.y)
            val pr = Table.CAPTURE_RADIUS.toFloat() * scale
            canvas.drawCircle(px, py, pr, fill(Color.rgb(9, 10, 12)))
            stroke(Color.argb(40, 255, 255, 255), 2.5f)
            canvas.drawCircle(px, py, pr, paint)
        }
    }

    private fun line(canvas: Canvas, from: Vec, to: Vec) =
        canvas.drawLine(sx(from.x), sy(from.y), sx(to.x), sy(to.y), paint)

    private fun drawRunnerUp(canvas: Canvas, shot: Shot) {
        stroke(Color.argb(52, 255, 255, 255), 4f).pathEffect =
            DashPathEffect(floatArrayOf(16f * scale, 22f * scale), 0f)
        line(canvas, cue, shot.ghost)
        path.rewind()
        shot.objectPath.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p.x), sy(p.y)) else path.lineTo(sx(p.x), sy(p.y))
        }
        canvas.drawPath(path, paint)
    }

    private fun drawShot(canvas: Canvas, shot: Shot) {
        val radius = Table.BALL_RADIUS.toFloat() * scale
        val aim = (shot.ghost - cue).unit()

        // Natural maple cue stick silhouette.
        stroke(Color.rgb(198, 154, 98), 16f)
        line(canvas, cue - aim * 60.0, cue - aim * 540.0)

        // Crisp chalk-white aim line & ghost-ball ring.
        stroke(Color.rgb(245, 247, 250), 6.5f)
        line(canvas, cue, shot.ghost)
        val gx = sx(shot.ghost.x)
        val gy = sy(shot.ghost.y)
        stroke(Color.argb(225, 245, 247, 250), 5.5f)
        canvas.drawCircle(gx, gy, radius, paint)
        canvas.drawCircle(gx, gy, radius * 0.14f, fill(Color.argb(220, 245, 247, 250)))

        // Warm brass object-ball path & pocket ring.
        val pathColor = if (shot.scratchRisk) GlassUi.ACCENT_DANGER else GlassUi.ACCENT_BRASS
        path.rewind()
        shot.objectPath.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p.x), sy(p.y)) else path.lineTo(sx(p.x), sy(p.y))
        }
        stroke(pathColor, 6.5f)
        canvas.drawPath(path, paint)

        val px = sx(shot.pocket.target.x)
        val py = sy(shot.pocket.target.y)
        val pr = Table.CAPTURE_RADIUS.toFloat() * scale
        stroke(pathColor, 6f)
        canvas.drawCircle(px, py, pr * 1.06f, paint)

        // Quiet dashed cue leave path.
        val after = if (shot.scratchRisk) GlassUi.ACCENT_DANGER else Color.argb(170, 225, 232, 242)
        stroke(after, 5f).pathEffect = DashPathEffect(floatArrayOf(24f * scale, 24f * scale), 0f)
        line(canvas, shot.cuePathAfter.first(), shot.cuePathAfter.last())
    }

    private fun drawBall(canvas: Canvas, position: Vec, number: Int) {
        val x = sx(position.x)
        val y = sy(position.y)
        val radius = Table.BALL_RADIUS.toFloat() * scale

        canvas.drawCircle(x + radius * 0.12f, y + radius * 0.16f, radius * 1.01f, fill(Color.argb(105, 0, 0, 0)))

        if (number == 0) {
            canvas.drawCircle(x, y, radius, fill(Color.rgb(248, 248, 244)))
            canvas.drawCircle(x - radius * 0.28f, y - radius * 0.28f, radius * 0.24f, fill(Color.argb(180, 255, 255, 255)))
            return
        }
        val color = BALL_COLORS[(number - 1) % 8]
        val striped = number > 8
        canvas.drawCircle(x, y, radius, fill(if (striped) Color.rgb(248, 248, 244) else color))
        if (striped) {
            canvas.save()
            canvas.clipRect(x - radius, y - radius * 0.6f, x + radius, y + radius * 0.6f)
            canvas.drawCircle(x, y, radius, fill(color))
            canvas.restore()
        }
        canvas.drawCircle(x, y, radius * 0.64f, fill(Color.rgb(248, 248, 244)))
        fill(Color.rgb(20, 22, 26)).textAlign = Paint.Align.CENTER
        paint.textSize = radius * 0.94f
        canvas.drawText(number.toString(), x, y + radius * 0.34f, paint)
        canvas.drawCircle(x - radius * 0.28f, y - radius * 0.32f, radius * 0.18f, fill(Color.argb(120, 255, 255, 255)))
    }

    private companion object {
        const val RAIL = 112.0
        const val GRAB_RADIUS = 92.0

        val BALL_COLORS = intArrayOf(
            Color.rgb(232, 184, 34),
            Color.rgb(34, 88, 178),
            Color.rgb(198, 52, 54),
            Color.rgb(106, 56, 148),
            Color.rgb(224, 114, 42),
            Color.rgb(28, 122, 68),
            Color.rgb(128, 42, 52),
            Color.rgb(22, 24, 28),
        )
    }
}
