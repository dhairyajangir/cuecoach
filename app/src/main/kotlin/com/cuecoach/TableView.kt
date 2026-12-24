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

/** Structured HUD state emitted whenever the auto-selected shot changes. */
data class ShotStatus(
    val message: String,
    val tier: String? = null,
    val confidence: Int = 0,
)

/**
 * 2027-styled interactive practice table:
 * deep obsidian rails, glowing hairline trim, luminous auto-best shot trajectory,
 * ghost-ball crosshair reticle, and subtle 2nd-best preview.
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
        selected = 0 // Always auto-picks the highest-scoring best shot.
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
                    val autoTag = if (selected == 0) "AUTO" else "${selected + 1}/${shots.size}"
                    val msg = "$autoTag · Ball ${numbers[shot.ballIndex]} → ${shot.pocket.name} · ${shot.advice}"
                    ShotStatus(msg, shot.tier, shot.confidence)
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

        // Subtle runner-up preview so the user sees why the auto-picked shot wins.
        if (shots.size > 1) {
            val runnerUpIndex = if (selected == 0) 1 else 0
            drawRunnerUp(canvas, shots[runnerUpIndex])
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

        // Outer glass-carbon rail frame.
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            l - rail, t - rail, r + rail, b + rail,
            Color.rgb(24, 34, 54), Color.rgb(11, 16, 28), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(l - rail, t - rail, r + rail, b + rail, rail * 0.9f, rail * 0.9f, paint)
        paint.shader = null

        // Luminous outer hairline border.
        stroke(Color.argb(90, 56, 232, 255), 5f)
        canvas.drawRoundRect(l - rail, t - rail, r + rail, b + rail, rail * 0.9f, rail * 0.9f, paint)

        // Ambient emerald-teal felt with soft overhead light falloff.
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            (l + r) / 2f, (t + b) / 2f, (r - l) * 0.62f,
            Color.rgb(20, 122, 98), Color.rgb(10, 62, 56), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(l, t, r, b, paint)
        paint.shader = null

        // Inner cushion hairline glow.
        stroke(Color.argb(75, 255, 255, 255), 4f)
        canvas.drawRect(l, t, r, b, paint)

        // Subtle headstring line for spatial reference.
        stroke(Color.argb(38, 255, 255, 255), 3f)
        val headX = sx(Table.WIDTH * 0.25)
        canvas.drawLine(headX, t, headX, b, paint)

        // Pockets with subtle glowing rims.
        for (pocket in Table.pockets) {
            val px = sx(pocket.target.x)
            val py = sy(pocket.target.y)
            val pr = Table.CAPTURE_RADIUS.toFloat() * scale
            canvas.drawCircle(px, py, pr * 1.12f, fill(Color.argb(85, 0, 0, 0)))
            canvas.drawCircle(px, py, pr, fill(Color.rgb(7, 10, 16)))
            stroke(Color.argb(70, 56, 232, 255), 3.5f)
            canvas.drawCircle(px, py, pr, paint)
        }
    }

    private fun line(canvas: Canvas, from: Vec, to: Vec) =
        canvas.drawLine(sx(from.x), sy(from.y), sx(to.x), sy(to.y), paint)

    private fun drawRunnerUp(canvas: Canvas, shot: Shot) {
        stroke(Color.argb(58, 255, 255, 255), 5f).pathEffect =
            DashPathEffect(floatArrayOf(18f * scale, 22f * scale), 0f)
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

        // Cue stick guide behind white ball (glow + core).
        stroke(Color.argb(70, 255, 198, 120), 34f)
        line(canvas, cue - aim * 60.0, cue - aim * 540.0)
        stroke(Color.rgb(225, 178, 114), 16f)
        line(canvas, cue - aim * 60.0, cue - aim * 540.0)

        // Glowing aim line from white ball to ghost-ball contact reticle.
        stroke(Color.argb(75, 56, 232, 255), 22f)
        line(canvas, cue, shot.ghost)
        stroke(Color.WHITE, 7.5f)
        line(canvas, cue, shot.ghost)

        // Ghost-ball ring + subtle crosshair.
        val gx = sx(shot.ghost.x)
        val gy = sy(shot.ghost.y)
        stroke(Color.argb(95, 56, 232, 255), 16f)
        canvas.drawCircle(gx, gy, radius, paint)
        stroke(Color.WHITE, 6.5f)
        canvas.drawCircle(gx, gy, radius, paint)
        stroke(Color.argb(180, 56, 232, 255), 4f)
        canvas.drawLine(gx - radius * 0.45f, gy, gx + radius * 0.45f, gy, paint)
        canvas.drawLine(gx, gy - radius * 0.45f, gx, gy + radius * 0.45f, paint)

        // Object ball path to pocket (glow + crisp gold core).
        path.rewind()
        shot.objectPath.forEachIndexed { i, p ->
            if (i == 0) path.moveTo(sx(p.x), sy(p.y)) else path.lineTo(sx(p.x), sy(p.y))
        }
        val mainColor = if (shot.scratchRisk) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_GOLD
        stroke(Color.argb(80, Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor)), 22f)
        canvas.drawPath(path, paint)
        stroke(mainColor, 7.5f)
        canvas.drawPath(path, paint)

        // Target pocket lock ring.
        val px = sx(shot.pocket.target.x)
        val py = sy(shot.pocket.target.y)
        val pr = Table.CAPTURE_RADIUS.toFloat() * scale
        stroke(Color.argb(90, Color.red(mainColor), Color.green(mainColor), Color.blue(mainColor)), 18f)
        canvas.drawCircle(px, py, pr * 1.15f, paint)
        stroke(mainColor, 7f)
        canvas.drawCircle(px, py, pr * 1.05f, paint)

        // Dashed cue path after contact.
        val after = if (shot.scratchRisk) GlassUi.ACCENT_CORAL else GlassUi.ACCENT_CYAN
        stroke(after, 6.5f).pathEffect = DashPathEffect(floatArrayOf(28f * scale, 26f * scale), 0f)
        line(canvas, shot.cuePathAfter.first(), shot.cuePathAfter.last())
    }

    private fun drawBall(canvas: Canvas, position: Vec, number: Int) {
        val x = sx(position.x)
        val y = sy(position.y)
        val radius = Table.BALL_RADIUS.toFloat() * scale

        // Soft contact shadow.
        canvas.drawCircle(x + radius * 0.14f, y + radius * 0.18f, radius * 1.02f, fill(Color.argb(115, 0, 0, 0)))

        if (number == 0) {
            canvas.drawCircle(x, y, radius, fill(Color.WHITE))
            canvas.drawCircle(x - radius * 0.28f, y - radius * 0.28f, radius * 0.26f, fill(Color.argb(190, 255, 255, 255)))
            stroke(Color.argb(90, 56, 232, 255), 3f)
            canvas.drawCircle(x, y, radius, paint)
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
        canvas.drawCircle(x, y, radius * 0.64f, fill(Color.WHITE))
        fill(Color.rgb(16, 20, 28)).textAlign = Paint.Align.CENTER
        paint.textSize = radius * 0.96f
        canvas.drawText(number.toString(), x, y + radius * 0.34f, paint)
        canvas.drawCircle(x - radius * 0.28f, y - radius * 0.32f, radius * 0.20f, fill(Color.argb(135, 255, 255, 255)))
    }

    private companion object {
        const val RAIL = 112.0
        const val GRAB_RADIUS = 92.0

        val BALL_COLORS = intArrayOf(
            Color.rgb(250, 198, 22),
            Color.rgb(32, 102, 228),
            Color.rgb(222, 48, 56),
            Color.rgb(132, 58, 192),
            Color.rgb(245, 124, 32),
            Color.rgb(24, 152, 74),
            Color.rgb(154, 42, 58),
            Color.rgb(22, 24, 30),
        )
    }
}
