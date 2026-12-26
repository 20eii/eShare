package com.eshare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator

/**
 * New animated Create Area mark: a location beacon with a creation glyph.
 * Replaces the previous radar-ring-plus artwork completely.
 */
class EShareRadarIconView(context: Context, private val tint: Int) : View(context) {
    private val density = resources.displayMetrics.density
    private val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val solid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private var phase = 0f
    private var animator: ValueAnimator? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        if (side <= 0f) return
        val cx = width / 2f
        val cy = height / 2f
        val pulse = .94f + .06f * phase
        val pinScale = .96f + .04f * kotlin.math.sin(phase * Math.PI).toFloat()
        val half = side * .31f * pinScale
        val top = cy - side * .34f * pinScale
        val bottom = cy + side * .40f * pinScale

        // Expanding beacon halo, deliberately open at the sides.
        outline.alpha = (65f + 90f * (1f - phase)).toInt().coerceIn(0, 255)
        val halo = RectF(cx - side * .47f * pulse, cy - side * .47f * pulse,
            cx + side * .47f * pulse, cy + side * .47f * pulse)
        canvas.drawArc(halo, 205f, 130f, false, outline)
        canvas.drawArc(halo, 25f, 130f, false, outline)

        // Distinct pin silhouette instead of the old circular radar.
        outline.alpha = 255
        val pin = Path().apply {
            moveTo(cx, bottom)
            cubicTo(cx - half * .42f, cy + half * .35f, cx - half, cy - half * .20f, cx - half, cy - half * .68f)
            cubicTo(cx - half, top, cx - half * .48f, top - side * .05f, cx, top - side * .05f)
            cubicTo(cx + half * .48f, top - side * .05f, cx + half, top, cx + half, cy - half * .68f)
            cubicTo(cx + half, cy - half * .20f, cx + half * .42f, cy + half * .35f, cx, bottom)
            close()
        }
        canvas.drawPath(pin, outline)

        // Plus is the visual action: create a new Sharing Area here.
        val plusY = cy - side * .12f
        val arm = side * .13f
        outline.strokeWidth = 2.2f * density
        canvas.drawLine(cx - arm, plusY, cx + arm, plusY, outline)
        canvas.drawLine(cx, plusY - arm, cx, plusY + arm, outline)
        outline.strokeWidth = 1.8f * density

        // A small travelling beacon spark adds motion without overwhelming the glyph.
        val sparkAngle = (phase * 250f - 125f) * Math.PI / 180.0
        val sparkX = cx + kotlin.math.cos(sparkAngle).toFloat() * side * .43f
        val sparkY = cy + kotlin.math.sin(sparkAngle).toFloat() * side * .43f
        solid.alpha = 150 + (105f * phase).toInt()
        canvas.drawCircle(sparkX, sparkY, side * .055f, solid)
        solid.alpha = 255
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1900L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
