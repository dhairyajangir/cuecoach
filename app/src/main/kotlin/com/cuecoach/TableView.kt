package com.cuecoach

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.cuecoach.engine.Shot
import com.cuecoach.engine.ShotSolver
import com.cuecoach.engine.Table
import com.cuecoach.engine.Vec
import kotlin.math.min

/** The practice table: draws it, lets balls be dragged and shows the selected shot. */
class TableView(context: Context) : View(context) {
    /** Called with a description of the shot on screen whenever it changes. */
    var onShotChanged: (String) -> Unit = {}

    private var cue = Vec(0.0, 0.0)
    private val balls = linkedMapOf<Int, Vec>()
    private var shots: List<Shot> = emptyList()
    private var numbers: List<Int> = emptyList()
    private var selected = 0

    private var scale = 1f
    private var originX = 0f
    private var originY = 0f

    /** 0 is the cue ball, 1 to 15 an object ball, null nothing. */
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

    /** Ball positions as number, x, y triples; the cue ball is number 0. */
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
        onShotChanged(
            when {
                balls.isEmpty() -> context.getString(R.string.no_balls)
                shot == null -> context.getString(R.string.no_shot)
                else -> buildString {
                    append("${selected + 1}/${shots.size} · ball ${numbers[shot.ballIndex]}")
                    append(" to ${shot.pocket.name} · cut ${Math.round(shot.cutDegrees)}°")
                    if (shot.isBank) append(" · bank (estimate)")
                    if (shot.scratchRisk) append(" · scratch risk")
                }
            },
        )
    }

    private fun others(number: Int): List<Vec> =
        (listOf(0 to cue) + balls.toList()).filter { it.first != number }.map { it.second }

    /** Pushes [wanted] out of any ball it overlaps, or returns null if there is no room. */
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
                // Dropping an object ball beyond the rail takes it off the table.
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
        val shot = shots.getOrNull(selected)
        if (shot != null) drawShot(canvas, shot)
        drawBall(canvas, cue, 0)
        balls.forEach { (number, position) -> drawBall(canvas, position, number) }
    }

    private fun fill(color: Int) = paint.apply {
        style = Paint.Style.FILL
        this.color = color
        pathEffect = null
    }

    private fun stroke(color: Int, width: Float) = paint.apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = width * scale
        strokeCap = Paint.Cap.ROUND
        pathEffect = null
    }

    private fun drawTable(canvas: Canvas) {
        val rail = RAIL.toFloat() * scale
        canvas.drawRoundRect(
            sx(0.0) - rail, sy(0.0) - rail, sx(Table.WIDTH) + rail, sy(Table.HEIGHT) + rail,
            rail, rail, fill(Color.rgb(62, 39, 35)),
        )
        canvas.drawRect(
            sx(0.0), sy(0.0), sx(Table.WIDTH), sy(Table.HEIGHT), fill(Color.rgb(27, 110, 83)),
        )
        for (pocket in Table.pockets) {
            canvas.drawCircle(
                sx(pocket.target.x), sy(pocket.target.y),
                Table.CAPTURE_RADIUS.toFloat() * scale, fill(Color.rgb(12, 12, 12)),
            )
        }
    }

    private fun line(canvas: Canvas, from: Vec, to: Vec) =
        canvas.drawLine(sx(from.x), sy(from.y), sx(to.x), sy(to.y), paint)

    private fun drawShot(canvas: Canvas, shot: Shot) {
        val radius = Table.BALL_RADIUS.toFloat() * scale
        val aim = (shot.ghost - cue).unit()

        stroke(Color.rgb(214, 160, 92), 18f)
        line(canvas, cue - aim * 60.0, cue - aim * 520.0)

        stroke(Color.WHITE, 8f)
        line(canvas, cue, shot.ghost)
        canvas.drawCircle(sx(shot.ghost.x), sy(shot.ghost.y), radius, paint)

        stroke(Color.rgb(255, 214, 64), 8f)
        path.rewind()
        shot.objectPath.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p.x), sy(p.y)) else path.lineTo(sx(p.x), sy(p.y))
        }
        canvas.drawPath(path, paint)
        canvas.drawCircle(
            sx(shot.pocket.target.x), sy(shot.pocket.target.y),
            Table.CAPTURE_RADIUS.toFloat() * scale, paint,
        )

        val after = if (shot.scratchRisk) Color.rgb(255, 82, 82) else Color.rgb(144, 202, 249)
        stroke(after, 8f).pathEffect = DashPathEffect(floatArrayOf(30f * scale, 30f * scale), 0f)
        line(canvas, shot.cuePathAfter.first(), shot.cuePathAfter.last())
    }

    private fun drawBall(canvas: Canvas, position: Vec, number: Int) {
        val x = sx(position.x)
        val y = sy(position.y)
        val radius = Table.BALL_RADIUS.toFloat() * scale
        if (number == 0) {
            canvas.drawCircle(x, y, radius, fill(Color.WHITE))
            return
        }
        val color = BALL_COLORS[(number - 1) % 8]
        val striped = number > 8
        canvas.drawCircle(x, y, radius, fill(if (striped) Color.WHITE else color))
        if (striped) {
            canvas.save()
            canvas.clipRect(x - radius, y - radius * 0.6f, x + radius, y + radius * 0.6f)
            canvas.drawCircle(x, y, radius, fill(color))
            canvas.restore()
        }
        canvas.drawCircle(x, y, radius * 0.66f, fill(Color.WHITE))
        fill(Color.BLACK).textAlign = Paint.Align.CENTER
        paint.textSize = radius
        canvas.drawText(number.toString(), x, y + radius * 0.35f, paint)
    }

    private companion object {
        const val RAIL = 110.0

        /** Wider than a ball so that a finger can pick one up. */
        const val GRAB_RADIUS = 90.0

        val BALL_COLORS = intArrayOf(
            Color.rgb(245, 190, 0),
            Color.rgb(25, 80, 190),
            Color.rgb(200, 35, 35),
            Color.rgb(110, 40, 140),
            Color.rgb(235, 110, 20),
            Color.rgb(20, 120, 50),
            Color.rgb(125, 30, 40),
            Color.rgb(20, 20, 20),
        )
    }
}
