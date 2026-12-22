package com.eshare.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathEffect
import android.graphics.DashPathEffect
import android.graphics.RectF
import android.view.View
import kotlin.math.min

/**
 * Reusable progress ring used by Sharing Area and File Manager operations.
 */
class EShareOrbitRingView(context: Context) : View(context) {
    var progressValue: Int = 0
        set(value) {
            field = value.coerceIn(0, 100)
            invalidate()
        }
    var ringColor: Int = Color.parseColor("#1ED39A")
        set(value) {
            field = value
            invalidate()
        }
    var trackColor: Int = Color.parseColor("#FFFFFF").let { Color.argb(24, Color.red(it), Color.green(it), Color.blue(it)) }
        set(value) {
            field = value
            invalidate()
        }
    var strokeWidthDp: Float = 5f
        set(value) {
            field = value.coerceIn(2f, 10f)
            invalidate()
        }
    var glowEnabled: Boolean = true

    init {
        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
        contentDescription = "Progres"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = context.eshareDp(strokeWidthDp.toInt()).toFloat()
        val inset = stroke / 2f + context.eshareDp(2)
        val side = min(width.toFloat(), height.toFloat())
        val left = (width - side) / 2f + inset
        val top = (height - side) / 2f + inset
        val rect = RectF(left, top, left + side - inset * 2f, top + side - inset * 2f)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = trackColor
        }
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (progressValue > 0) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                color = ringColor
                if (glowEnabled) setShadowLayer(context.eshareDp(5).toFloat(), 0f, 0f, ringColor)
            }
            canvas.drawArc(rect, -90f, 360f * progressValue / 100f, false, ringPaint)
        }
    }
}

/** Decorative orbit field behind the device nodes and progress ring. */
class EShareOrbitHeroBackdropView(context: Context) : View(context) {
    var beamProgress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    private val orbitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.eshareDp(1).toFloat()
        color = Color.argb(18, 255, 255, 255)
    }
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.eshareDp(1).toFloat()
        color = Color.argb(42, 255, 255, 255)
        pathEffect = DashPathEffect(floatArrayOf(context.eshareDp(4).toFloat(), context.eshareDp(4).toFloat()), 0f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#38BDF8")
        setShadowLayer(context.eshareDp(7).toFloat(), 0f, 0f, color)
    }

    init { setLayerType(View.LAYER_TYPE_SOFTWARE, null) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height * .52f
        val orbitPaintLocal = orbitPaint
        canvas.drawCircle(cx, cy, context.eshareDp(95).toFloat(), orbitPaintLocal)
        canvas.drawCircle(cx, cy, context.eshareDp(64).toFloat(), orbitPaintLocal)
        val start = width * .19f
        val end = width * .81f
        val beam = Path().apply { moveTo(start, cy); lineTo(end, cy) }
        canvas.drawPath(beam, beamPaint)
        val dotX = start + (end - start) * beamProgress
        canvas.drawCircle(dotX, cy, context.eshareDp(3).toFloat(), dotPaint)
    }
}
