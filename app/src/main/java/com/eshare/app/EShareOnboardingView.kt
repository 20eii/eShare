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
            animator?.duration = if (value == "SECURE") 4200L else 2600L
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            if (animator?.isRunning == true) return
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = if (scene == "SECURE") 4200L else 2600L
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

        // Halaman 01: konsep baru "pairing bridge" — dua perangkat terhubung,
        // bukan ilustrasi radar lama.
        private fun drawRadar(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val phoneW = r * .58f
            val phoneH = r * 1.42f
            val gap = r * .54f
            val left = RectF(cx - gap - phoneW, cy - phoneH / 2f, cx - gap, cy + phoneH / 2f)
            val right = RectF(cx + gap, cy - phoneH / 2f, cx + gap + phoneW, cy + phoneH / 2f)

            val deviceFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 39, 29) }
            val deviceStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(80, 226, 169)
                style = Paint.Style.STROKE
                strokeWidth = 2.1f * density
            }
            listOf(left, right).forEach { bounds ->
                canvas.drawRoundRect(bounds, 10f * density, 10f * density, deviceFill)
                canvas.drawRoundRect(bounds, 10f * density, 10f * density, deviceStroke)
                val screen = RectF(bounds.left + 5f * density, bounds.top + 12f * density,
                    bounds.right - 5f * density, bounds.bottom - 13f * density)
                val screenPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(10, 25, 18) }
                canvas.drawRoundRect(screen, 5f * density, 5f * density, screenPaint)
                fill.color = Color.rgb(110, 231, 183)
                canvas.drawCircle(bounds.centerX(), bounds.top + 6f * density, 1.5f * density, fill)
            }

            // Layar kiri: file yang siap dibagikan.
            fill.color = Color.rgb(16, 217, 138)
            val file = RectF(left.centerX() - 9f * density, cy - 13f * density,
                left.centerX() + 9f * density, cy + 13f * density)
            canvas.drawRoundRect(file, 3f * density, 3f * density, fill)
            val fileLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 40, 25)
                strokeWidth = 1.6f * density
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(file.left + 4f * density, cy - 5f * density,
                file.right - 4f * density, cy - 5f * density, fileLine)
            canvas.drawLine(file.left + 4f * density, cy + 1f * density,
                file.right - 4f * density, cy + 1f * density, fileLine)

            // Layar kanan: berkas diterima.
            stroke.color = Color.rgb(110, 231, 183)
            stroke.strokeWidth = 2f * density
            val check = Path().apply {
                moveTo(right.centerX() - 10f * density, cy)
                lineTo(right.centerX() - 2f * density, cy + 8f * density)
                lineTo(right.centerX() + 12f * density, cy - 9f * density)
            }
            canvas.drawPath(check, stroke)

            // Jembatan koneksi berupa gelombang dua arah di ruang tengah.
            val bridge = Path().apply {
                moveTo(left.right + 3f * density, cy - 10f * density)
                cubicTo(cx - r * .35f, cy - r * .58f, cx + r * .35f, cy - r * .58f,
                    right.left - 3f * density, cy - 10f * density)
                moveTo(left.right + 3f * density, cy + 10f * density)
                cubicTo(cx - r * .35f, cy + r * .58f, cx + r * .35f, cy + r * .58f,
                    right.left - 3f * density, cy + 10f * density)
            }
            stroke.color = Color.rgb(67, 224, 163)
            stroke.strokeWidth = 2f * density
            canvas.drawPath(bridge, stroke)
            val pulseX = cx + kotlin.math.sin(phase * Math.PI * 2).toFloat() * r * .25f
            fill.color = Color.rgb(167, 243, 208)
            canvas.drawCircle(pulseX, cy, (3f + 1.5f * kotlin.math.sin(phase * Math.PI * 2).toFloat()) * density, fill)
            canvas.drawText("PAIR DEVICES", cx, cy + r + 32f * density, textPaint)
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

        // Halaman 04: alur transfer berbasis file tray dan progress lane.
        // Komposisi ini sengaja berbeda dari ilustrasi pairing pada halaman 01.
        private fun drawTransfer(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val panelH = r * 1.16f
            val left = RectF(cx - r * 1.48f, cy - panelH / 2f,
                cx - r * .60f, cy + panelH / 2f)
            val right = RectF(cx + r * .60f, cy - panelH / 2f,
                cx + r * 1.48f, cy + panelH / 2f)
            val tray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(17, 39, 29) }
            val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(67, 224, 163)
                style = Paint.Style.STROKE
                strokeWidth = 2f * density
            }
            listOf(left, right).forEach {
                canvas.drawRoundRect(it, 13f * density, 13f * density, tray)
                canvas.drawRoundRect(it, 13f * density, 13f * density, outline)
            }

            // Sumber: folder terbuka.
            val folder = Path().apply {
                moveTo(left.left + 12f * density, cy - 7f * density)
                lineTo(left.left + 27f * density, cy - 7f * density)
                lineTo(left.left + 33f * density, cy - 14f * density)
                lineTo(left.right - 11f * density, cy - 14f * density)
                lineTo(left.right - 7f * density, cy + 16f * density)
                lineTo(left.left + 10f * density, cy + 16f * density)
                close()
            }
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawPath(folder, fill)
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawRoundRect(RectF(left.centerX() - 10f * density, cy - 2f * density,
                left.centerX() + 10f * density, cy + 11f * density), 2f * density, 2f * density, fill)

            // Tujuan: baki unduhan dengan panah masuk.
            val trayPath = Path().apply {
                moveTo(right.left + 12f * density, cy + 5f * density)
                lineTo(right.left + 18f * density, cy + 15f * density)
                lineTo(right.right - 18f * density, cy + 15f * density)
                lineTo(right.right - 12f * density, cy + 5f * density)
                moveTo(right.centerX(), cy - 18f * density)
                lineTo(right.centerX(), cy + 5f * density)
                moveTo(right.centerX() - 8f * density, cy - 3f * density)
                lineTo(right.centerX(), cy + 5f * density)
                lineTo(right.centerX() + 8f * density, cy - 3f * density)
            }
            outline.strokeWidth = 3f * density
            outline.strokeCap = Paint.Cap.ROUND
            outline.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(trayPath, outline)

            // Jalur pengiriman dan titik tahap yang menyala berurutan.
            val lane = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(52, 83, 66)
                strokeWidth = 2f * density
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f * density, 5f * density), 0f)
            }
            canvas.drawLine(left.right + 5f * density, cy, right.left - 5f * density, cy, lane)
            val movingX = cx + (phase - .5f) * r * 1.05f
            val doc = RectF(movingX - r * .19f, cy - r * .25f,
                movingX + r * .19f, cy + r * .25f)
            val docFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(16, 217, 138) }
            canvas.drawRoundRect(doc, 5f * density, 5f * density, docFill)
            val fold = Path().apply {
                moveTo(doc.right - 8f * density, doc.top)
                lineTo(doc.right, doc.top + 8f * density)
                lineTo(doc.right - 8f * density, doc.top + 8f * density)
                close()
            }
            fill.color = Color.rgb(4, 40, 25)
            canvas.drawPath(fold, fill)
            val docLines = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 40, 25)
                strokeWidth = 1.6f * density
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(doc.left + 5f * density, cy - 2f * density,
                doc.right - 6f * density, cy - 2f * density, docLines)
            canvas.drawLine(doc.left + 5f * density, cy + 5f * density,
                doc.right - 6f * density, cy + 5f * density, docLines)

            val bar = RectF(cx - r * .85f, cy + r * .83f,
                cx + r * .85f, cy + r * .83f + 6f * density)
            fill.color = Color.rgb(43, 65, 54)
            canvas.drawRoundRect(bar, 5f * density, 5f * density, fill)
            val progressBar = RectF(bar.left, bar.top, bar.left + bar.width() * phase, bar.bottom)
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawRoundRect(progressBar, 5f * density, 5f * density, fill)
            canvas.drawText("SENDING FILES", cx, bar.bottom + 27f * density, textPaint)
        }

        // Visual keamanan baru: orbit enkripsi + kunci digital. Tidak memakai
        // siluet perisai/checklist lama agar halaman terakhir onboarding benar-benar berbeda.
        // Halaman 05: orbit keamanan dibuat simetris dan lebih tenang agar
        // gerak satelit tidak tampak terlalu lebar dibanding ikon kunci.
        private fun drawSecureOrbit(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(57, 190, 137)
                style = Paint.Style.STROKE
                strokeWidth = 1.8f * density
            }
            val medallion = r * .66f
            val breathe = .96f + .035f * kotlin.math.sin(phase * Math.PI * 2).toFloat()
            fill.color = Color.argb((22 + 12 * (1f + kotlin.math.sin(phase * Math.PI * 2).toFloat())).toInt(),
                16, 217, 138)
            canvas.drawCircle(cx, cy, r * 1.12f * breathe, fill)
            canvas.drawCircle(cx, cy, r * 1.08f, outer)

            // Tiga node pada orbit melingkar; rotasi konsisten dengan lintasannya.
            canvas.save()
            canvas.rotate(phase * 360f, cx, cy)
            fill.color = Color.rgb(167, 243, 208)
            canvas.drawCircle(cx + r * 1.08f, cy, 4.2f * density, fill)
            canvas.drawCircle(cx - r * 1.08f, cy, 2.2f * density, fill)
            canvas.drawCircle(cx, cy - r * 1.08f, 2.2f * density, fill)
            canvas.restore()

            fill.color = Color.rgb(16, 217, 138)
            canvas.drawCircle(cx, cy, medallion, fill)
            outer.color = Color.argb(180, 190, 255, 220)
            outer.strokeWidth = 1.5f * density
            canvas.drawCircle(cx, cy, medallion, outer)

            val lockStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 30, 20)
                style = Paint.Style.STROKE
                strokeWidth = 5f * density
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val lockW = r * .42f
            val lockTop = cy - r * .36f
            val shackle = Path().apply {
                moveTo(cx - lockW / 2f, cy - r * .04f)
                lineTo(cx - lockW / 2f, lockTop + r * .10f)
                quadTo(cx - lockW / 2f, lockTop - r * .16f, cx, lockTop - r * .16f)
                quadTo(cx + lockW / 2f, lockTop - r * .16f, cx + lockW / 2f, lockTop + r * .10f)
                lineTo(cx + lockW / 2f, cy - r * .04f)
            }
            canvas.drawPath(shackle, lockStroke)
            fill.color = Color.rgb(4, 30, 20)
            canvas.drawRoundRect(
                RectF(cx - r * .34f, cy - r * .08f, cx + r * .34f, cy + r * .39f),
                8f * density, 8f * density, fill
            )
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawCircle(cx, cy + r * .08f, r * .055f, fill)
            canvas.drawRoundRect(
                RectF(cx - r * .025f, cy + r * .13f, cx + r * .025f, cy + r * .25f),
                2f * density, 2f * density, fill
            )
            canvas.drawText("PRIVATE CONNECTION", cx, cy + r + 30f * density, textPaint)
        }
    }
}
