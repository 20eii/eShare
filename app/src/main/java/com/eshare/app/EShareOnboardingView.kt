package com.eshare.app

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/** First-run interactive guide using eShare's dark / emerald visual language. */
class EShareOnboardingView(
    private val activity: Activity,
    private val onFinish: () -> Unit
) : LinearLayout(activity) {
    private val pages = listOf(
        Page("Berbagi file,\nlebih simpel.", "Selamat datang di eShare. Hubungkan dua perangkat dan kirim file secara langsung, tanpa perlu internet.", "RADAR"),
        Page("Buat Sharing Area", "Jadikan perangkat ini sebagai host. eShare menyiapkan koneksi lokal dan kode QR untuk mengundang perangkat lain.", "CREATE"),
        Page("Gabung lewat QR", "Pindai QR dari perangkat host. Setelah terhubung, kedua perangkat bisa saling mengirim dan menerima file.", "SCAN"),
        Page("Kirim tanpa ribet", "Pilih satu atau banyak file, tentukan perangkat tujuan, lalu pantau progres transfer secara langsung.", "TRANSFER"),
        Page("Privat dan terkendali", "Setelah panduan, tinjau izin Wi-Fi, Bluetooth, notifikasi, dan akses file. Izin instalasi APK diminta hanya saat diperlukan.", "SECURE")
    )
    private var pageIndex = 0
    private val visual = OnboardingVisual(context)
    private val title = label("", 25f, Color.WHITE, true)
    private val description = label("", 13f, Color.rgb(155, 177, 166), false)
    private val progress = LinearLayout(context)
    private val stepCounter = label("01 / 05", 10f, Color.rgb(126, 157, 141), true)
    private val action = button("MULAI GUNAKAN", true)
    private var downX = 0f
    private var downY = 0f

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(dp(24), dp(20), dp(24), dp(18))
        setBackgroundColor(Color.rgb(8, 17, 13))
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            view.setPadding(dp(24), dp(20) + top, dp(24), dp(24) + bottom)
            insets
        }
        clipChildren = false
        clipToPadding = false

        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label("eShare", 18f, Color.rgb(110, 231, 183), true), LayoutParams(0, dp(32), 1f))
            addView(stepCounter, LayoutParams(-2, dp(32)))
        }
        addView(top, LayoutParams(-1, dp(38)))

        val stepLabel = label("PANDUAN INTERAKTIF", 10f, Color.rgb(110, 231, 183), true).apply {
            letterSpacing = .16f
            gravity = Gravity.CENTER
        }
        addView(stepLabel, LayoutParams(-1, dp(28)).apply { topMargin = dp(12) })

        addView(visual, LayoutParams(-1, 0, 1f).apply {
            topMargin = dp(8)
            bottomMargin = dp(8)
        })

        title.gravity = Gravity.CENTER
        title.textAlignment = TEXT_ALIGNMENT_CENTER
        title.setLineSpacing(dp(3).toFloat(), 1f)
        addView(title, LayoutParams(-1, -2).apply { topMargin = dp(4) })

        description.gravity = Gravity.CENTER
        description.textAlignment = TEXT_ALIGNMENT_CENTER
        description.setLineSpacing(dp(4).toFloat(), 1f)
        addView(description, LayoutParams(-1, -2).apply {
            topMargin = dp(10)
            bottomMargin = dp(18)
        })

        progress.orientation = HORIZONTAL
        progress.gravity = Gravity.CENTER
        addView(progress, LayoutParams(-1, dp(18)).apply { bottomMargin = dp(18) })

        action.text = "MULAI GUNAKAN"
        action.setOnClickListener { if (pageIndex == pages.lastIndex) finishGuide() }
        addView(action, LayoutParams(-1, dp(54)))
        visual.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; true }
                MotionEvent.ACTION_UP -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (abs(dx) > dp(44) && abs(dx) > abs(dy) * 1.2f) {
                        goTo((pageIndex + if (dx < 0) 1 else -1).coerceIn(0, pages.lastIndex))
                    }
                    true
                }
                else -> true
            }
        }
        goTo(0)
    }

    private fun goTo(index: Int) {
        pageIndex = index.coerceIn(0, pages.lastIndex)
        val page = pages[pageIndex]
        title.animate().cancel()
        description.animate().cancel()
        visual.animate().cancel()
        title.text = page.title
        description.text = page.description
        stepCounter.text = "%02d / %02d".format(pageIndex + 1, pages.size)
        action.visibility = if (pageIndex == pages.lastIndex) VISIBLE else INVISIBLE
        visual.alpha = 0f
        visual.scaleX = .96f
        visual.scaleY = .96f
        visual.setScene(page.scene)
        visual.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(320L)
            .setInterpolator(DecelerateInterpolator()).start()
        description.alpha = 0f
        description.translationY = dp(8).toFloat()
        description.animate().alpha(1f).translationY(0f).setDuration(260L)
            .setInterpolator(DecelerateInterpolator()).start()
        progress.removeAllViews()
        pages.indices.forEach { i ->
            val dot = View(context).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (i == pageIndex) Color.rgb(16, 217, 138) else Color.rgb(49, 68, 58))
                }
            }
            progress.addView(dot, LayoutParams(if (i == pageIndex) dp(25) else dp(7), dp(6)).apply {
                marginStart = dp(4); marginEnd = dp(4)
            })
        }
        val enter = ValueAnimator.ofFloat(18f, 0f).apply {
            duration = 230L
            interpolator = DecelerateInterpolator()
            addUpdateListener { title.translationY = it.animatedValue as Float }
        }
        title.alpha = 0f
        title.animate().alpha(1f).setDuration(220L).start()
        enter.start()
    }

    private fun finishStored() {
        activity.getSharedPreferences("eshare_onboarding", Context.MODE_PRIVATE)
            .edit().putBoolean("completed", true).apply()
    }

    private fun finishGuide() {
        finishStored()
        onFinish()
    }

    private fun button(textValue: String, primary: Boolean) = TextView(context).apply {
        text = textValue
        textSize = 11f
        gravity = Gravity.CENTER
        letterSpacing = .07f
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        setTextColor(if (primary) Color.rgb(3, 26, 17) else Color.rgb(205, 225, 215))
        background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(if (primary) Color.rgb(16, 217, 138) else Color.rgb(20, 34, 27))
            if (!primary) setStroke(dp(1), Color.rgb(45, 67, 55))
        }
        isClickable = true
        isFocusable = true
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean) = TextView(context).apply {
        text = value
        textSize = size
        setTextColor(color)
        typeface = android.graphics.Typeface.create("sans-serif", if (bold) android.graphics.Typeface.BOLD else android.graphics.Typeface.NORMAL)
        includeFontPadding = false
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private data class Page(val title: String, val description: String, val scene: String)

    private class OnboardingVisual(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.7f * density
            color = Color.rgb(65, 226, 163)
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(172, 255, 218)
            textAlign = Paint.Align.CENTER
            textSize = 11f * density
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        }
        private var scene = "RADAR"
        private var phase = 0f
        private var scan = .2f
        private var animator: ValueAnimator? = null
        private var touchX = 0f
        private var touchY = 0f

        fun setScene(value: String) {
            scene = value
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (animator?.isRunning == true) return
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2600L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    phase = it.animatedValue as Float
                    scan = .18f + .64f * phase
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

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val unit = minOf(width, height).toFloat()
            val radius = unit * .29f
            fill.color = Color.argb(16, 16, 217, 138)
            canvas.drawCircle(cx, cy, radius * 1.55f, fill)
            when (scene) {
                "RADAR", "CREATE" -> drawRadar(canvas, cx, cy, radius)
                "SCAN" -> drawQr(canvas, cx, cy, radius)
                "TRANSFER" -> drawTransfer(canvas, cx, cy, radius)
                "SECURE" -> drawSecureOrbit(canvas, cx, cy, radius)
            }
        }

        private fun drawRadar(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            stroke.color = Color.rgb(45, 209, 145)
            canvas.drawCircle(cx, cy, r, stroke)
            canvas.drawCircle(cx, cy, r * .63f, stroke)
            canvas.drawCircle(cx, cy, r * .27f, stroke)
            val sweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = android.graphics.SweepGradient(cx, cy,
                    intArrayOf(Color.TRANSPARENT, Color.argb(115, 16, 217, 138), Color.TRANSPARENT),
                    floatArrayOf(0f, .12f, .34f))
            }
            canvas.save()
            canvas.rotate(phase * 360f, cx, cy)
            val wedge = Path().apply {
                moveTo(cx, cy); lineTo(cx + r, cy); lineTo(cx + r * .72f, cy - r * .72f); close()
            }
            canvas.drawPath(wedge, sweep)
            canvas.restore()
            sweep.shader = null
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawCircle(cx, cy, r * .07f, fill)
            val pulse = r * (.82f + .18f * kotlin.math.sin(phase * Math.PI).toFloat())
            stroke.color = Color.argb(110, 110, 231, 183)
            canvas.drawCircle(cx, cy, pulse, stroke)
            canvas.drawText("AREA READY", cx, cy + r + 28f * density, textPaint)
        }

        private fun drawQr(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val size = r * 1.48f
            val left = cx - size / 2f
            val top = cy - size / 2f
            val right = cx + size / 2f
            val bottom = cy + size / 2f
            stroke.color = Color.rgb(110, 231, 183)
            stroke.strokeWidth = 3f * density
            val corner = size * .22f
            val path = Path().apply {
                moveTo(left + corner, top); lineTo(left, top); lineTo(left, top + corner)
                moveTo(right - corner, top); lineTo(right, top); lineTo(right, top + corner)
                moveTo(left, bottom - corner); lineTo(left, bottom); lineTo(left + corner, bottom)
                moveTo(right - corner, bottom); lineTo(right, bottom); lineTo(right, bottom - corner)
            }
            canvas.drawPath(path, stroke)
            val box = size * .22f
            fun finder(x: Float, y: Float) {
                canvas.drawRect(x, y, x + box, y + box, stroke)
                fill.color = Color.rgb(110, 231, 183)
                canvas.drawRect(x + box * .3f, y + box * .3f, x + box * .7f, y + box * .7f, fill)
            }
            finder(left + size * .08f, top + size * .08f)
            finder(right - size * .30f, top + size * .08f)
            finder(left + size * .08f, bottom - size * .30f)
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawRect(cx + size * .08f, cy + size * .06f, cx + size * .20f, cy + size * .18f, fill)
            val y = top + size * scan
            val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 217, 138)
                strokeWidth = 2.2f * density
                setShadowLayer(8f * density, 0f, 0f, color)
            }
            canvas.drawLine(left, y, right, y, beam)
            beam.clearShadowLayer()
            stroke.strokeWidth = 1.7f * density
            canvas.drawText("SCAN TO CONNECT", cx, bottom + 34f * density, textPaint)
        }

        private fun drawTransfer(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val cardW = r * 1.05f
            val cardH = r * 1.28f
            val left = cx - cardW * 1.08f
            val right = cx + cardW * 1.08f
            val rectPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(20, 39, 30)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(left, cy - cardH / 2, left + cardW, cy + cardH / 2), 12f * density, 12f * density, rectPaint)
            canvas.drawRoundRect(RectF(right - cardW, cy - cardH / 2, right, cy + cardH / 2), 12f * density, 12f * density, rectPaint)
            stroke.color = Color.rgb(67, 224, 163)
            canvas.drawRoundRect(RectF(left, cy - cardH / 2, left + cardW, cy + cardH / 2), 12f * density, 12f * density, stroke)
            canvas.drawRoundRect(RectF(right - cardW, cy - cardH / 2, right, cy + cardH / 2), 12f * density, 12f * density, stroke)
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawCircle(left + cardW / 2, cy - cardH * .17f, 8f * density, fill)
            canvas.drawCircle(right - cardW / 2, cy - cardH * .17f, 8f * density, fill)
            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 217, 138)
                strokeWidth = 3f * density
                strokeCap = Paint.Cap.ROUND
                style = Paint.Style.STROKE
            }
            val y = cy + kotlin.math.sin(phase * Math.PI * 2).toFloat() * 8f * density
            canvas.drawLine(left + cardW * .78f, y, right - cardW * .78f, y, arrow)
            val head = Path().apply {
                moveTo(right - cardW * .92f, y - 7f * density)
                lineTo(right - cardW * .78f, y)
                lineTo(right - cardW * .92f, y + 7f * density)
            }
            canvas.drawPath(head, arrow)
            val bar = RectF(cx - r * .7f, cy + cardH * .72f, cx + r * .7f, cy + cardH * .72f + 6f * density)
            fill.color = Color.rgb(43, 65, 54)
            canvas.drawRoundRect(bar, 5f, 5f, fill)
            bar.right = bar.left + bar.width() * phase
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawRoundRect(bar, 5f, 5f, fill)
            canvas.drawText("TRANSFER", cx, cy + cardH * .72f + 28f * density, textPaint)
        }

        // Visual keamanan baru: orbit enkripsi + kunci digital. Tidak memakai
        // siluet perisai/checklist lama agar halaman terakhir onboarding benar-benar berbeda.
        private fun drawSecureOrbit(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(67, 224, 163)
                style = Paint.Style.STROKE
                strokeWidth = 2.2f * density
            }
            val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((28 + 30 * phase).toInt(), 16, 217, 138)
                style = Paint.Style.FILL
            }
            canvas.drawCircle(cx, cy, r * 1.22f, glow)
            canvas.save()
            canvas.rotate(phase * 360f, cx, cy)
            val orbitBounds = RectF(cx - r * 1.05f, cy - r * .48f, cx + r * 1.05f, cy + r * .48f)
            canvas.drawOval(orbitBounds, orbit)
            canvas.drawCircle(cx + r * 1.05f, cy, r * .075f, fill.apply { color = Color.rgb(110, 231, 183) })
            canvas.restore()

            orbit.color = Color.argb(170, 67, 224, 163)
            canvas.drawCircle(cx, cy, r * .78f, orbit)
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawCircle(cx, cy, r * .57f, fill)

            val lock = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 30, 20)
                style = Paint.Style.STROKE
                strokeWidth = 5f * density
                strokeCap = Paint.Cap.ROUND
            }
            val shackle = Path().apply {
                moveTo(cx - r * .22f, cy - r * .04f)
                lineTo(cx - r * .22f, cy - r * .25f)
                quadTo(cx - r * .22f, cy - r * .48f, cx, cy - r * .48f)
                quadTo(cx + r * .22f, cy - r * .48f, cx + r * .22f, cy - r * .25f)
                lineTo(cx + r * .22f, cy - r * .04f)
            }
            canvas.drawPath(shackle, lock)
            val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(4, 30, 20) }
            canvas.drawRoundRect(
                RectF(cx - r * .34f, cy - r * .10f, cx + r * .34f, cy + r * .37f),
                9f * density, 9f * density, body
            )
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawCircle(cx, cy + r * .08f, r * .055f, fill)
            canvas.drawRoundRect(
                RectF(cx - r * .025f, cy + r * .10f, cx + r * .025f, cy + r * .24f),
                2f * density, 2f * density, fill
            )

            val satellite = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(167, 243, 208) }
            val angle = phase * Math.PI * 2.0
            canvas.drawCircle(
                cx + kotlin.math.cos(angle).toFloat() * r * 1.08f,
                cy + kotlin.math.sin(angle).toFloat() * r * .50f,
                4f * density, satellite
            )
            canvas.drawText("PRIVATE CONNECTION", cx, cy + r + 30f * density, textPaint)
        }
    }
}
