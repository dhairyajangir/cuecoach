package com.cuecoach

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable

/** Reusable 2027 frosted-glass styling helpers using pure Android SDK drawables. */
object GlassUi {
    val BG_TOP = Color.rgb(6, 10, 22)
    val BG_MID = Color.rgb(11, 19, 39)
    val BG_BOTTOM = Color.rgb(6, 20, 32)

    val ACCENT_CYAN = Color.rgb(56, 232, 255)
    val ACCENT_EMERALD = Color.rgb(52, 211, 153)
    val ACCENT_GOLD = Color.rgb(255, 214, 70)
    val ACCENT_CORAL = Color.rgb(255, 92, 112)
    val TEXT_PRIMARY = Color.rgb(241, 246, 255)
    val TEXT_MUTED = Color.argb(185, 206, 222, 248)

    fun dp(context: Context, value: Float): Float = value * context.resources.displayMetrics.density

    fun ambientBackground(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(BG_TOP, BG_MID, BG_BOTTOM),
    )

    /** Frosted translucent glass card with hairline specular border. */
    fun glassCard(context: Context, radiusDp: Float = 18f, fillAlpha: Int = 52): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(
                Color.argb(fillAlpha + 22, 255, 255, 255),
                Color.argb(fillAlpha, 140, 185, 255),
            ),
        ).apply {
            cornerRadius = dp(context, radiusDp)
            setStroke(dp(context, 1f).toInt().coerceAtLeast(1), Color.argb(66, 255, 255, 255))
        }

    /** Sleek frosted pill button with luminous hover/press feedback. */
    fun glassPill(
        context: Context,
        accentColor: Int? = null,
        radiusDp: Float = 999f,
    ): StateListDrawable {
        val r = dp(context, radiusDp)
        val strokeW = dp(context, 1f).toInt().coerceAtLeast(1)

        val normal = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            if (accentColor != null) {
                intArrayOf(
                    Color.argb(190, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(135, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                )
            } else {
                intArrayOf(Color.argb(56, 255, 255, 255), Color.argb(26, 170, 205, 255))
            },
        ).apply {
            cornerRadius = r
            setStroke(
                strokeW,
                accentColor?.let { Color.argb(210, 255, 255, 255) } ?: Color.argb(72, 255, 255, 255),
            )
        }

        val pressed = GradientDrawable().apply {
            cornerRadius = r
            setColor(
                accentColor?.let {
                    Color.argb(230, Color.red(it), Color.green(it), Color.blue(it))
                } ?: Color.argb(95, 255, 255, 255),
            )
            setStroke(strokeW, Color.argb(160, 255, 255, 255))
        }

        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressed)
            addState(intArrayOf(), normal)
        }
    }

    /** Tier badge pill matching shot difficulty. */
    fun tierBadge(context: Context, tier: String): Pair<GradientDrawable, Int> {
        val base = when (tier) {
            "EASY" -> ACCENT_EMERALD
            "CLEAN" -> ACCENT_CYAN
            "BANK" -> ACCENT_GOLD
            "RISKY" -> ACCENT_CORAL
            else -> Color.rgb(180, 150, 255)
        }
        val bg = GradientDrawable().apply {
            cornerRadius = dp(context, 999f)
            setColor(Color.argb(58, Color.red(base), Color.green(base), Color.blue(base)))
            setStroke(dp(context, 1f).toInt().coerceAtLeast(1), Color.argb(190, Color.red(base), Color.green(base), Color.blue(base)))
        }
        return bg to base
    }

    /** Floating dark frosted pill used by the overlay bubble. */
    fun floatingBubble(context: Context): LayerDrawable {
        val outer = GradientDrawable().apply {
            cornerRadius = dp(context, 999f)
            setColor(Color.argb(185, 8, 14, 28))
            setStroke(dp(context, 1.2f).toInt().coerceAtLeast(1), Color.argb(115, 56, 232, 255))
        }
        return LayerDrawable(arrayOf(outer))
    }
}
