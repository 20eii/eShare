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
        Page("eShare, satu orbit\nuntuk berbagi.", "Hubungkan perangkat secara langsung. Kirim dan terima file dalam satu ruang lokal, tanpa bergantung pada internet.", "WELCOME"),
        Page("Buat Sharing Area", "Aktifkan perangkat sebagai host. Orbit koneksi eShare menyiapkan jaringan lokal agar perangkat lain bisa bergabung.", "CREATE"),
        Page("Undang dengan QR", "Tampilkan kartu QR undangan. Perangkat lain cukup memindainya untuk masuk ke Sharing Area yang sama.", "INVITE"),
        Page("Kirim dan terima file", "Pilih file, tentukan perangkat tujuan, lalu ikuti pergerakan data dan progres transfer secara langsung.", "TRANSFER"),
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
                "WELCOME" -> drawWelcomeOrbit(canvas, cx, cy, radius)
                "CREATE" -> drawCreateArea(canvas, cx, cy, radius)
                "INVITE" -> drawInviteOrbit(canvas, cx, cy, radius)
                "TRANSFER" -> drawTransferOrbit(canvas, cx, cy, radius)
                "SECURE" -> drawSecureOrbit(canvas, cx, cy, radius)
            }
        }

        // Semua adegan 01–04 memakai bahasa visual OrbitRig Sharing Area:
        // ring konsentris, node perangkat, jalur data, dan paket file bergerak.
        private fun drawWelcomeOrbit(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(57, 132, 103)
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * density
            }
            canvas.save()
            canvas.rotate(-24f, cx, cy)
            canvas.drawOval(RectF(cx - r * 1.65f, cy - r * .72f, cx + r * 1.65f, cy + r * .72f), orbit)
            canvas.drawOval(RectF(cx - r * 1.34f, cy - r * .55f, cx + r * 1.34f, cy + r * .55f), orbit)
            canvas.restore()

            fill.color = Color.rgb(13, 54, 39)
            canvas.drawCircle(cx, cy, r * .63f, fill)
            stroke.color = Color.rgb(110, 231, 183)
            stroke.strokeWidth = 2f * density
            canvas.drawCircle(cx, cy, r * .63f, stroke)
            textPaint.textSize = 31f * density
            canvas.drawText("e", cx, cy + 11f * density, textPaint)
            textPaint.textSize = 11f * density

            val angle = phase * (Math.PI * 2.0)
            val node1x = cx + kotlin.math.cos(angle).toFloat() * r * 1.48f
            val node1y = cy + kotlin.math.sin(angle).toFloat() * r * .62f
            val node2x = cx - kotlin.math.cos(angle).toFloat() * r * 1.48f
            val node2y = cy - kotlin.math.sin(angle).toFloat() * r * .62f
            drawOrbitDevice(canvas, node1x, node1y, r * .27f)
            drawOrbitDevice(canvas, node2x, node2y, r * .27f)

            val packetX = cx + (phase - .5f) * r * 2.2f
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawRoundRect(
                RectF(packetX - 7f * density, cy - 7f * density, packetX + 7f * density, cy + 7f * density),
                3f * density, 3f * density, fill
            )
            canvas.drawText("DEVICE TO DEVICE", cx, cy + r * 1.52f, textPaint)
        }

        private fun drawCreateArea(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(49, 111, 85)
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * density
            }
            for (i in 1..3) {
                val pulse = (phase + i * .22f) % 1f
                val radius = r * (.62f + pulse * .92f)
                ringPaint.alpha = (170f * (1f - pulse)).toInt().coerceIn(20, 170)
                canvas.drawCircle(cx, cy, radius, ringPaint)
            }

            val phone = RectF(cx - r * .49f, cy - r * .92f, cx + r * .49f, cy + r * .92f)
            fill.color = Color.rgb(13, 35, 27)
            canvas.drawRoundRect(phone, 17f * density, 17f * density, fill)
            stroke.color = Color.rgb(110, 231, 183)
            stroke.strokeWidth = 2.4f * density
            canvas.drawRoundRect(phone, 17f * density, 17f * density, stroke)
            val screen = RectF(phone.left + 8f * density, phone.top + 18f * density,
                phone.right - 8f * density, phone.bottom - 20f * density)
            fill.color = Color.rgb(8, 23, 17)
            canvas.drawRoundRect(screen, 10f * density, 10f * density, fill)

            fill.color = Color.rgb(16, 217, 138)
            canvas.drawCircle(cx, cy - r * .12f, r * .27f, fill)
            stroke.color = Color.rgb(4, 39, 26)
            stroke.strokeWidth = 3f * density
            canvas.drawLine(cx - r * .12f, cy - r * .12f, cx + r * .12f, cy - r * .12f, stroke)
            canvas.drawLine(cx, cy - r * .24f, cx, cy, stroke)

            val beacon = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(110, 231, 183)
                style = Paint.Style.STROKE
                strokeWidth = 2f * density
            }
            canvas.drawArc(RectF(cx - r * .82f, cy - r * 1.25f, cx + r * .82f, cy + r * .38f),
                218f, 104f, false, beacon)
            canvas.drawArc(RectF(cx - r * 1.12f, cy - r * 1.52f, cx + r * 1.12f, cy + r * .65f),
                218f, 104f, false, beacon)
            canvas.drawText("HOST • LOCAL AREA", cx, cy + r * 1.48f, textPaint)
        }

        private fun drawInviteOrbit(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(56, 132, 101)
                style = Paint.Style.STROKE
                strokeWidth = 1.6f * density
            }
            canvas.drawCircle(cx, cy, r * 1.38f, orbit)
            canvas.save()
            canvas.rotate(phase * 360f, cx, cy)
            fill.color = Color.rgb(110, 231, 183)
            canvas.drawCircle(cx + r * 1.38f, cy, 5f * density, fill)
            canvas.drawCircle(cx - r * 1.38f, cy, 3f * density, fill)
            canvas.restore()

            val size = r * 1.42f
            val left = cx - size / 2f
            val top = cy - size / 2f
            val cell = size / 15f
            val qr = arrayOf(
                "111111100101111", "100000101001001", "101110101111101",
                "101110100100101", "101110101011101", "100000101010001",
                "111111101010111", "000000001101000", "110101110011101",
                "001011001110010", "111010111001101", "100101001011010",
                "101111101101111", "100000100010001", "111111101110111"
            )
            val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
            canvas.drawRoundRect(RectF(left - 8f * density, top - 8f * density,
                left + size + 8f * density, top + size + 8f * density),
                12f * density, 12f * density, white)
            val module = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(4, 31, 22) }
            qr.forEachIndexed { row, bits ->
                bits.forEachIndexed { col, bit ->
                    if (bit == '1') {
                        val inset = 0.7f * density
                        canvas.drawRect(left + col * cell + inset, top + row * cell + inset,
                            left + (col + 1) * cell - inset, top + (row + 1) * cell - inset, module)
                    }
                }
            }
            val beamY = top + size * (.16f + .68f * phase)
            val beam = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(16, 217, 138)
                strokeWidth = 2.5f * density
                setShadowLayer(7f * density, 0f, 0f, color)
            }
            canvas.drawLine(left - 5f * density, beamY, left + size + 5f * density, beamY, beam)
            beam.clearShadowLayer()
            canvas.drawText("SCAN TO JOIN", cx, cy + r * 1.72f, textPaint)
        }

        private fun drawTransferOrbit(canvas: Canvas, cx: Float, cy: Float, r: Float) {
            val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(49, 111, 85)
                style = Paint.Style.STROKE
                strokeWidth = 1.7f * density
            }
            canvas.drawOval(RectF(cx - r * 1.68f, cy - r * .76f, cx + r * 1.68f, cy + r * .76f), orbit)
            drawOrbitDevice(canvas, cx - r * 1.27f, cy, r * .42f)
            drawOrbitDevice(canvas, cx + r * 1.27f, cy, r * .42f)

            val forwardX = cx + (phase - .5f) * r * 1.55f
            val reverseX = cx - (phase - .5f) * r * 1.55f
            drawFilePacket(canvas, forwardX, cy - r * .34f, r * .20f)
            drawFilePacket(canvas, reverseX, cy + r * .34f, r * .16f)

            val lane = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(73, 126, 101)
                strokeWidth = 1.7f * density
                pathEffect = android.graphics.DashPathEffect(floatArrayOf(4f * density, 5f * density), 0f)
            }
            canvas.drawLine(cx - r * .78f, cy - r * .34f, cx + r * .78f, cy - r * .34f, lane)
            canvas.drawLine(cx + r * .78f, cy + r * .34f, cx - r * .78f, cy + r * .34f, lane)

            val track = RectF(cx - r * 1.05f, cy + r * 1.08f, cx + r * 1.05f, cy + r * 1.08f + 5f * density)
            fill.color = Color.rgb(35, 62, 49)
            canvas.drawRoundRect(track, 4f * density, 4f * density, fill)
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawRoundRect(RectF(track.left, track.top, track.left + track.width() * phase, track.bottom),
                4f * density, 4f * density, fill)
            canvas.drawText("SEND  /  RECEIVE", cx, cy + r * 1.52f, textPaint)
        }

        private fun drawOrbitDevice(canvas: Canvas, x: Float, y: Float, scale: Float) {
            val bounds = RectF(x - scale * .48f, y - scale * .78f, x + scale * .48f, y + scale * .78f)
            fill.color = Color.rgb(13, 39, 29)
            canvas.drawRoundRect(bounds, 7f * density, 7f * density, fill)
            stroke.color = Color.rgb(110, 231, 183)
            stroke.strokeWidth = 1.8f * density
            canvas.drawRoundRect(bounds, 7f * density, 7f * density, stroke)
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawCircle(x, y, scale * .13f, fill)
        }

        private fun drawFilePacket(canvas: Canvas, x: Float, y: Float, scale: Float) {
            val packet = RectF(x - scale, y - scale * 1.15f, x + scale, y + scale * 1.15f)
            fill.color = Color.rgb(16, 217, 138)
            canvas.drawRoundRect(packet, 4f * density, 4f * density, fill)
            val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(4, 40, 25)
                strokeWidth = 1.5f * density
                strokeCap = Paint.Cap.ROUND
            }
            canvas.drawLine(packet.left + 4f * density, y - 2f * density,
                packet.right - 4f * density, y - 2f * density, detail)
            canvas.drawLine(packet.left + 4f * density, y + 4f * density,
                packet.right - 4f * density, y + 4f * density, detail)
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
