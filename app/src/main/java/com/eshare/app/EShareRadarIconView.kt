package com.eshare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SweepGradient
import android.view.View
import android.view.animation.LinearInterpolator

/** Animated radar-plus glyph used by the Create Area action. */
class EShareRadarIconView(context: Context, private val tint: Int) : View(context) {
    private val density = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 1.45f * density
    }
    private val plus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 2.1f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var rotation = 0f
    private var animator: ValueAnimator? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val radius = side * 0.40f
        canvas.drawCircle(cx, cy, radius, ring)
        canvas.drawCircle(cx, cy, radius * 0.58f, ring)

        sweep.shader = SweepGradient(cx, cy,
            intArrayOf(Color.TRANSPARENT, Color.argb(95, Color.red(tint), Color.green(tint), Color.blue(tint)), Color.TRANSPARENT),
            floatArrayOf(0f, 0.14f, 0.32f))
        canvas.save()
        canvas.rotate(rotation, cx, cy)
        val sector = Path().apply {
            moveTo(cx, cy)
            lineTo(cx + radius, cy)
            lineTo(cx + radius * 0.78f, cy - radius * 0.62f)
            close()
        }
        canvas.drawPath(sector, sweep)
        canvas.restore()
        sweep.shader = null

        val arm = side * 0.17f
        canvas.drawLine(cx - arm, cy, cx + arm, cy, plus)
        canvas.drawLine(cx, cy - arm, cx, cy + arm, plus)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        animator = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 2400L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                rotation = it.animatedValue as Float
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
