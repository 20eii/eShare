package com.eshare.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.animation.LinearInterpolator
import kotlin.math.min

/**
 * Glowing orbit for the compact File Manager operation card and its cancel button.
 * reverseTravel reverses traversal without changing the rendered path geometry.
 */
class ManagerOperationBorderOrbitDrawable(
    context: Context,
    private val accentColor: Int = Color.parseColor("#1ED39A"),
    private val reverseTravel: Boolean = false
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val orbitPath = Path()
    private val trailPath = Path()
    private val pathMeasure = PathMeasure()
    private val position = FloatArray(2)
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2600L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            invalidateSelf()
        }
    }
    private var phase = 0f

    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 2.1f * density
        color = if (Color.red(accentColor) > 200 && Color.green(accentColor) < 130)
            Color.parseColor("#FFFFC4C9") else Color.parseColor("#55F5C1")
        setShadowLayer(7f * density, 0f, 0f, accentColor)
    }
    private val dotGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = accentColor
        setShadowLayer(9f * density, 0f, 0f, accentColor)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = if (Color.red(accentColor) > 200 && Color.green(accentColor) < 130)
            Color.parseColor("#FFFFE8EA") else Color.parseColor("#D9FFF2")
    }

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.width() <= 0 || bounds.height() <= 0) return

        val inset = 1.6f * density
        val rect = RectF(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        val radius = min(18f * density, rect.height() / 2f)
        orbitPath.reset()
        // Keep one canonical path direction; reverse the measured distance
        // explicitly so the card and cancel button can travel independently.
        orbitPath.addRoundRect(rect, radius, radius, Path.Direction.CCW)
        pathMeasure.setPath(orbitPath, true)
        val length = pathMeasure.length
        if (length <= 0f) return

        val travelPhase = if (reverseTravel) 1f - phase else phase
        val distance = travelPhase * length
        // Keep the dot at the front of travel; the luminous line follows it.
        val trailLength = length * 0.075f
        trailPath.reset()
        if (reverseTravel) {
            // Travel is toward decreasing path distance, so the trailing line
            // sits at increasing distance behind the dot.
            val end = distance + trailLength
            if (end > length) {
                pathMeasure.getSegment(distance, length, trailPath, true)
                pathMeasure.getSegment(0f, end - length, trailPath, true)
            } else {
                pathMeasure.getSegment(distance, end, trailPath, true)
            }
        } else {
            // Travel is toward increasing path distance, so the trailing line
            // sits at decreasing distance behind the dot.
            val start = distance - trailLength
            if (start < 0f) {
                pathMeasure.getSegment(length + start, length, trailPath, true)
                pathMeasure.getSegment(0f, distance, trailPath, true)
            } else {
                pathMeasure.getSegment(start, distance, trailPath, true)
            }
        }
        canvas.drawPath(trailPath, trailPaint)

        if (pathMeasure.getPosTan(distance, position, null)) {
            canvas.drawCircle(position[0], position[1], 4.2f * density, dotGlowPaint)
            canvas.drawCircle(position[0], position[1], 2.1f * density, dotPaint)
        }
    }

    fun start() {
        if (!animator.isStarted) animator.start()
    }

    fun stop() {
        if (animator.isStarted) animator.cancel()
    }

    override fun setAlpha(alpha: Int) {
        trailPaint.alpha = alpha
        dotGlowPaint.alpha = alpha
        dotPaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        trailPaint.colorFilter = colorFilter
        dotGlowPaint.colorFilter = colorFilter
        dotPaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
