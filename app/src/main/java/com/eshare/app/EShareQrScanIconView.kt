package com.eshare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.LinearInterpolator

/** Compact QR scan glyph with a moving scan beam; animation stays inside the icon. */
class EShareQrScanIconView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(110, 231, 183)
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val blocks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(110, 231, 183)
        style = Paint.Style.FILL
    }
    private val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(16, 217, 138)
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
    }
    private var scanY = 0.2f
    private var animator: ValueAnimator? = null

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val side = minOf(width, height).toFloat()
        val left = (width - side) / 2f + side * 0.12f
        val top = (height - side) / 2f + side * 0.12f
        val right = left + side * 0.76f
        val bottom = top + side * 0.76f
        val corner = side * 0.20f

        // Four scan-frame corners.
        val p = Path().apply {
            moveTo(left + corner, top); lineTo(left, top); lineTo(left, top + corner)
            moveTo(right - corner, top); lineTo(right, top); lineTo(right, top + corner)
            moveTo(left, bottom - corner); lineTo(left, bottom); lineTo(left + corner, bottom)
            moveTo(right - corner, bottom); lineTo(right, bottom); lineTo(right, bottom - corner)
        }
        canvas.drawPath(p, ink)

        val unit = side * 0.075f
        fun finder(x: Float, y: Float) {
            canvas.drawRect(x, y, x + unit * 2.2f, y + unit * 2.2f, ink)
            canvas.drawRect(x + unit * 0.55f, y + unit * 0.55f,
                x + unit * 1.65f, y + unit * 1.65f, blocks)
        }
        finder(left + unit * 0.25f, top + unit * 0.25f)
        finder(right - unit * 2.45f, top + unit * 0.25f)
        finder(left + unit * 0.25f, bottom - unit * 2.45f)
        canvas.drawRect(right - unit * 1.0f, bottom - unit * 1.0f,
            right - unit * 0.35f, bottom - unit * 0.35f, blocks)
        canvas.drawRect(right - unit * 2.1f, bottom - unit * 0.8f,
            right - unit * 1.55f, bottom - unit * 0.25f, blocks)

        val y = top + (bottom - top) * scanY
        beam.alpha = 220
        canvas.drawLine(left + unit * 0.1f, y, right - unit * 0.1f, y, beam)
        beam.alpha = 65
        canvas.drawCircle(right - unit * 0.1f, y, 2.2f * density, beam)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animator?.isRunning == true) return
        animator = ValueAnimator.ofFloat(0.12f, 0.88f).apply {
            duration = 1500L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = LinearInterpolator()
            addUpdateListener {
                scanY = it.animatedValue as Float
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
