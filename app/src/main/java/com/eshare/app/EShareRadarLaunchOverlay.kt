package com.eshare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SweepGradient
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import kotlin.math.hypot

/** Full-screen radar wave shown only when the user starts creating a Sharing Area. */
class EShareRadarLaunchOverlay(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private var progress = 0f
    private var rotation = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1080L
        interpolator = LinearInterpolator()
        addUpdateListener {
            progress = it.animatedValue as Float
            rotation = progress * 360f
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxRadius = hypot(width.toDouble(), height.toDouble()).toFloat() * 0.58f
        val alpha = ((1f - progress) * 150f).toInt().coerceIn(0, 150)

        // A subtle radar wash keeps the sweep visible without obscuring the app.
        fill.color = Color.argb((alpha * 0.12f).toInt(), 16, 217, 138)
        canvas.drawCircle(cx, cy, maxRadius * progress, fill)

        for (offset in floatArrayOf(0f, 0.34f, 0.68f)) {
            val phase = (progress + offset) % 1f
            val radius = maxRadius * phase
            val ringAlpha = ((1f - phase) * 190f).toInt().coerceIn(0, 190)
            stroke.color = Color.argb(ringAlpha, 94, 234, 212)
            stroke.strokeWidth = (1.2f + (1f - phase) * 2.2f) * density
            canvas.drawCircle(cx, cy, radius, stroke)
        }

        val sweepRadius = maxRadius * progress
        val bounds = RectF(cx - sweepRadius, cy - sweepRadius, cx + sweepRadius, cy + sweepRadius)
        sweepPaint.shader = SweepGradient(
            cx, cy,
            intArrayOf(Color.TRANSPARENT, Color.argb(alpha, 16, 217, 138), Color.TRANSPARENT),
            floatArrayOf(0f, 0.12f, 0.28f)
        )
        canvas.save()
        canvas.rotate(rotation, cx, cy)
        val wedge = Path().apply {
            moveTo(cx, cy)
            arcTo(bounds, -12f, 54f)
            close()
        }
        canvas.drawPath(wedge, sweepPaint)
        canvas.restore()
        sweepPaint.shader = null
    }

    fun start(onFinished: () -> Unit) {
        animator.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: android.animation.Animator) {
                onFinished()
            }
        })
        animator.start()
    }

    companion object {
        fun play(root: ViewGroup, onFinished: () -> Unit) {
            val overlay = EShareRadarLaunchOverlay(root.context)
            overlay.isClickable = false
            overlay.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            root.addView(overlay, ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
            overlay.start {
                root.removeView(overlay)
                onFinished()
            }
        }
    }
}
