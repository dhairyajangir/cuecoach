package com.cuecoach

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable

/** Material-grounded frosted glass palette and drawables (no neon, calm hierarchy). */
object GlassUi {
    val BG_TOP = Color.rgb(14, 17, 22)
    val BG_BOTTOM = Color.rgb(20, 24, 32)

    val ACCENT_BRASS = Color.rgb(226, 185, 111)
    val ACCENT_DANGER = Color.rgb(224, 108, 117)
    val TEXT_PRIMARY = Color.rgb(245, 247, 250)
    val TEXT_MUTED = Color.argb(175, 200, 208, 220)

    fun dp(context: Context, value: Float): Float = value * context.resources.displayMetrics.density

    fun ambientBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(BG_TOP, BG_BOTTOM),
    )

    /** Calm frosted glass surface with subtle 1px hairline border. */
    fun glassCard(context: Context, radiusDp: Float = 16f, fillAlpha: Int = 18): GradientDrawable =
        GradientDrawable().apply {
            cornerRadius = dp(context, radiusDp)
            setColor(Color.argb(fillAlpha, 255, 255, 255))
            setStroke(dp(context, 1f).toInt().coerceAtLeast(1), Color.argb(28, 255, 255, 255))
        }

    /** Primary warm brass pill or quiet translucent ghost control. */
    fun glassPill(
        context: Context,
        primary: Boolean = false,
        danger: Boolean = false,
        radiusDp: Float = 999f,
    ): StateListDrawable {
        val r = dp(context, radiusDp)
        val strokeW = dp(context, 1f).toInt().coerceAtLeast(1)

        val normal = GradientDrawable().apply {
            cornerRadius = r
            when {
                danger -> {
                    setColor(Color.argb(225, 224, 108, 117))
                    setStroke(strokeW, Color.argb(60, 255, 255, 255))
                }
                primary -> {
                    setColor(ACCENT_BRASS)
                    setStroke(strokeW, Color.argb(55, 255, 255, 255))
                }
                else -> {
                    setColor(Color.argb(16, 255, 255, 255))
                    setStroke(strokeW, Color.argb(30, 255, 255, 255))
                }
            }
        }

        val pressed = GradientDrawable().apply {
            cornerRadius = r
            when {
                danger -> setColor(Color.rgb(205, 88, 98))
                primary -> setColor(Color.rgb(210, 168, 96))
                else -> setColor(Color.argb(36, 255, 255, 255))
            }
            setStroke(strokeW, Color.argb(64, 255, 255, 255))
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    /** Quiet frosted floating pill used by the Android overlay toggle bubble. */
    fun floatingBubble(context: Context): LayerDrawable {
        val outer = GradientDrawable().apply {
            cornerRadius = dp(context, 999f)
            setColor(Color.argb(205, 16, 19, 24))
            setStroke(dp(context, 1f).toInt().coerceAtLeast(1), Color.argb(48, 255, 255, 255))
        }
        return LayerDrawable(arrayOf(outer))
    }
}
