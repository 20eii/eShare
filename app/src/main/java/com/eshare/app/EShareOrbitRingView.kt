package com.eshare.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View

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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val stroke = context.eshareDp(5).toFloat()
        val inset = stroke / 2f + context.eshareDp(2)
        val rect = android.graphics.RectF(inset, inset, width - inset, height - inset)
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            strokeCap = Paint.Cap.ROUND
            color = Color.parseColor("#22332B")
        }
        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (progressValue > 0) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = stroke
                strokeCap = Paint.Cap.ROUND
                color = ringColor
            }
            canvas.drawArc(rect, -90f, 360f * progressValue / 100f, false, ringPaint)
        }
    }
}
