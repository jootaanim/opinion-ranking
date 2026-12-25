package com.opinionranking.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.widget.TextView
import androidx.core.content.ContextCompat

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()

fun Context.col(res: Int): Int = ContextCompat.getColor(this, res)

fun Context.rounded(fill: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.RECTANGLE
    cornerRadius = dp(radiusDp).toFloat()
    setColor(fill)
}

fun Context.circle(fill: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
}

fun Context.rippleBg(fill: Int, radiusDp: Float, rippleColor: Int): RippleDrawable {
    val mask = rounded(0xFFFFFFFF.toInt(), radiusDp)
    return RippleDrawable(ColorStateList.valueOf(rippleColor), rounded(fill, radiusDp), mask)
}

fun Context.boldTypeface(): Typeface = Typeface.create("sans-serif", Typeface.BOLD)

fun Context.regularTypeface(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

fun Context.styledText(text: String, sizeSp: Float, color: Int, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = if (bold) boldTypeface() else regularTypeface()
        includeFontPadding = false
        letterSpacing = -0.02f
    }

fun outletColorRes(source: String): Int = when (source) {
    "chosun" -> R.color.outlet_chosun
    "joongang" -> R.color.outlet_joongang
    "donga" -> R.color.outlet_donga
    "khan" -> R.color.outlet_khan
    "hani" -> R.color.outlet_hani
    else -> R.color.outlet_other
}

fun formatShortDate(date: String): String {
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) return ""
    return date.substring(5, 7) + "." + date.substring(8, 10)
}
