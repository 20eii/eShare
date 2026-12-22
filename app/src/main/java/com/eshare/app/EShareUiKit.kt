package com.eshare.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

// Font aplikasi, di-cache sekali agar helper UI tidak bergantung ke MainActivity.
object EShareFonts {
    private var cachedPlusJakarta: Typeface? = null

    fun plusJakarta(context: Context): Typeface {
        cachedPlusJakarta?.let { return it }
        val typeface = Typeface.createFromAsset(context.assets, "fonts/PlusJakartaSans.ttf")
        cachedPlusJakarta = typeface
        return typeface
    }
}

fun Context.eshareDp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun Context.eshareRounded(color: Int, radiusDp: Int, strokeColor: Int? = null): GradientDrawable {
    return GradientDrawable().apply {
        setColor(color)
        cornerRadius = eshareDp(radiusDp).toFloat()
        if (strokeColor != null) setStroke(eshareDp(1), strokeColor)
    }
}

fun Context.eshareLabel(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
    return TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        if (bold) setLetterSpacing(0.01f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, 0, 0, eshareDp(10)) }
    }
}

fun Context.eshareActionButton(text: String, bg: Int, fg: Int, onClick: () -> Unit): Button {
    return Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 16f
        setTextColor(fg)
        background = eshareRounded(bg, 14)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, eshareDp(54)
        ).apply { setMargins(0, 0, 0, eshareDp(10)) }
        setOnClickListener { onClick() }
    }
}

fun Context.eshareInput(hint: String): EditText {
    return EditText(this).apply {
        this.hint = hint
        setHintTextColor(Color.parseColor("#71877B"))
        setTextColor(Color.WHITE)
        textSize = 15f
        setSingleLine(true)
        setPadding(eshareDp(14), 0, eshareDp(14), 0)
        background = eshareRounded(Color.parseColor("#0D1713"), 12, Color.parseColor("#263B32"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, eshareDp(52)
        ).apply { setMargins(0, 0, 0, eshareDp(10)) }
    }
}

fun Context.eshareUiLabel(text: String, size: Float, color: Int, bold: Boolean = false): TextView {
    val ctx = this
    return TextView(ctx).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        typeface = Typeface.create(EShareFonts.plusJakarta(ctx), if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = false
        layoutParams = LinearLayout.LayoutParams(-2, -2)
    }
}
