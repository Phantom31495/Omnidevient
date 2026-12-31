package com.zachery.omnidevient.face

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Spinner
import android.widget.Switch
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * GLASS — the One UI 9 liquid-glass renderer (v2.8.0, Zachary's
 * feedback round: "way more liquid glass one ui 9").
 *
 * Framework drawables only (project law — no Compose). A glass
 * surface is four layers over the aurora backdrop:
 *   1. a soft shadow band peeking below the sheet (depth),
 *   2. a translucent vertical gradient fill — lighter at the top,
 *      as if lit from above (the palette surface at a token alpha),
 *   3. a specular sheen — white fading down from the top edge,
 *   4. a hairline rim in the palette's rim colour (the bright
 *      edge real glass catches light on).
 * The backdrop itself is a deep vertical gradient lit by two
 * radial glows, so the translucent sheets have something to
 * refract — over a flat colour, glass reads as grey plastic.
 *
 * Every value comes from the Palette tokens (Themes.kt) and the
 * radius scale below. Screens consume; they never invent.
 */
object Glass {

    // The radius scale (dp) — One UI's big, soft, continuous corners.
    const val RADIUS_PANEL = 28f
    const val RADIUS_CARD = 24f
    const val RADIUS_CONTROL = 22f
    const val RADIUS_FIELD = 18f

    fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    fun lighten(color: Int, f: Float): Int = Color.rgb(
        (Color.red(color) + (255 - Color.red(color)) * f).roundToInt(),
        (Color.green(color) + (255 - Color.green(color)) * f).roundToInt(),
        (Color.blue(color) + (255 - Color.blue(color)) * f).roundToInt()
    )

    fun darken(color: Int, f: Float): Int = Color.rgb(
        (Color.red(color) * (1f - f)).roundToInt(),
        (Color.green(color) * (1f - f)).roundToInt(),
        (Color.blue(color) * (1f - f)).roundToInt()
    )

    /** Readable text colour on an accent-filled surface, by luminance. */
    fun onAccent(accent: Int): Int {
        val lum = 0.299 * Color.red(accent) + 0.587 * Color.green(accent) + 0.114 * Color.blue(accent)
        return if (lum > 150) Color.rgb(16, 18, 28) else Color.rgb(245, 247, 255)
    }

    private fun dp(ctx: Context, v: Float): Float = v * ctx.resources.displayMetrics.density

    /** The aurora backdrop: deep gradient + two radial glows. */
    fun backdrop(p: Palette): Drawable = BackdropDrawable(p)

    class BackdropDrawable(private val p: Palette) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            paint.shader = LinearGradient(
                0f, 0f, 0f, h,
                intArrayOf(lighten(p.bg, 0.05f), p.bg, p.bgDeep),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawRect(b, paint)
            paint.shader = RadialGradient(
                w * 0.86f, h * 0.06f, w * 0.78f,
                withAlpha(p.glowA, 165), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRect(b, paint)
            paint.shader = RadialGradient(
                w * 0.08f, h * 0.94f, w * 0.72f,
                withAlpha(p.glowB, 150), Color.TRANSPARENT, Shader.TileMode.CLAMP
            )
            canvas.drawRect(b, paint)
            paint.shader = null
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter = colorFilter }
        @Deprecated("Drawable opacity contract")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** One glass sheet: shadow band, gradient fill, sheen, rim. */
    fun panel(ctx: Context, p: Palette, radiusDp: Float,
              alpha: Int = p.panelAlpha, base: Int = p.surface): Drawable {
        val r = dp(ctx, radiusDp)
        val shadow = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(Color.argb(64, 0, 0, 0))
        }
        val fill = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(lighten(base, 0.17f), min(255, alpha + 26)),
                withAlpha(base, alpha),
                withAlpha(darken(base, 0.10f), alpha)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
        }
        val sheen = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(withAlpha(Color.WHITE, p.sheenAlpha), Color.argb(0, 255, 255, 255))
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
        }
        val rim = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(Color.TRANSPARENT)
            setStroke(dp(ctx, 1.1f).roundToInt().coerceAtLeast(1), withAlpha(p.rim, p.rimAlpha))
        }
        val layers = LayerDrawable(arrayOf(shadow, fill, sheen, rim))
        val peek = dp(ctx, 5f).roundToInt()
        layers.setLayerInset(1, 0, 0, 0, peek)
        layers.setLayerInset(2, 0, 0, 0, peek)
        layers.setLayerInset(3, 0, 0, 0, peek)
        return layers
    }

    /** A floating glass control (button): pill, state-aware. */
    fun control(ctx: Context, p: Palette, primary: Boolean = false, danger: Boolean = false): Drawable {
        fun one(pressed: Boolean, disabled: Boolean): Drawable {
            // Danger is QUIET (visual bundle 2026-12-13): surface
            // glass, danger rim + danger text, never a danger fill.
            // The old filled red pill was the loudest element on
            // the face; red is rationed to the rim and the words.
            val base = when {
                primary -> p.accent
                else -> p.surface
            }
            val a = when {
                disabled -> 64
                primary -> if (pressed) 255 else 240
                pressed -> min(255, p.controlAlpha + 58)
                else -> p.controlAlpha
            }
            val rimA = when {
                primary -> 150
                danger -> 150
                else -> p.rimAlpha
            }
            return GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    withAlpha(lighten(base, if (primary) 0.10f else 0.20f), a),
                    withAlpha(base, a),
                    withAlpha(darken(base, 0.08f), a)
                )
            ).apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(ctx, 100f)
                setStroke(dp(ctx, 1.1f).roundToInt().coerceAtLeast(1),
                    withAlpha(if (danger) p.danger else p.rim, rimA))
            }
        }
        return StateListDrawable().apply {
            addState(intArrayOf(-android.R.attr.state_enabled), one(pressed = false, disabled = true))
            addState(intArrayOf(android.R.attr.state_pressed), one(pressed = true, disabled = false))
            addState(intArrayOf(), one(pressed = false, disabled = false))
        }
    }

    /** A glass input field: quiet fill, the rim lights on focus. */
    fun field(ctx: Context, p: Palette): Drawable {
        fun one(focused: Boolean): Drawable = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                withAlpha(lighten(p.surface, 0.12f), p.fieldAlpha),
                withAlpha(p.surface, p.fieldAlpha)
            )
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(ctx, RADIUS_FIELD)
            if (focused) setStroke(dp(ctx, 2f).roundToInt(), withAlpha(p.accent, 210))
            else setStroke(dp(ctx, 1.1f).roundToInt().coerceAtLeast(1), withAlpha(p.rim, p.rimAlpha - 30))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), one(true))
            addState(intArrayOf(), one(false))
        }
    }

    /**
     * Style a whole view tree as glass — the uniform pass every
     * surface takes after building. Buttons become floating glass
     * pills in sentence case (One UI manner); a button tagged
     * "glass-primary" fills with the accent, "glass-danger" rims
     * in danger, "glass-custom" is left alone (the door strip
     * styles itself). Fields get the glass field; switches and
     * checkboxes take the accent as their tint.
     */
    fun glassify(root: View, p: Palette) {
        val ctx = root.context
        fun walk(v: View) {
            when (v) {
                // CheckBox extends Button — it must match FIRST, or
                // every checkbox would be dressed as a pill button.
                is CheckBox -> {
                    v.buttonTintList = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(p.accent, p.muted)
                    )
                    v.setTextColor(p.text)
                }
                is Button -> {
                    val tag = v.tag as? String
                    if (tag != "glass-custom") {
                        v.background = control(ctx, p,
                            primary = tag == "glass-primary", danger = tag == "glass-danger")
                        v.setTextColor(when (tag) {
                            "glass-primary" -> onAccent(p.accent)
                            "glass-danger" -> p.danger
                            else -> p.text
                        })
                        v.isAllCaps = false
                    }
                }
                is EditText -> {
                    v.background = field(ctx, p)
                    if (v.paddingLeft == 0 && v.paddingTop == 0) {
                        val h = dp(ctx, 14f).roundToInt()
                        val t = dp(ctx, 10f).roundToInt()
                        v.setPadding(h, t, h, t)
                    }
                }
                is Switch -> {
                    v.thumbTintList = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(p.accent, lighten(p.surface, 0.35f))
                    )
                    v.trackTintList = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(withAlpha(p.accent, 120), withAlpha(p.surface, 160))
                    )
                    v.setTextColor(p.text)
                }
                is Spinner -> v.background = field(ctx, p)
                is android.widget.SeekBar -> {
                    v.thumbTintList = ColorStateList.valueOf(p.accent)
                    v.progressTintList = ColorStateList.valueOf(p.accent)
                    v.progressBackgroundTintList = ColorStateList.valueOf(withAlpha(p.surface, 170))
                }
            }
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
        }
        walk(root)
    }
}
