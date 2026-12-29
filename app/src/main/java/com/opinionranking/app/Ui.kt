package com.opinionranking.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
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

fun Context.styledText(
    text: String,
    sizeSp: Float,
    color: Int,
    bold: Boolean = false,
    scale: Boolean = true,
): TextView =
    TextView(this).apply {
        this.text = text
        if (scale) scaledSp(sizeSp) else setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = if (bold) boldTypeface() else regularTypeface()
        includeFontPadding = false
        letterSpacing = -0.02f
    }

/**
 * 글씨 크기 조절 대상 TextView 등록 — 기준 sp 값을 태그에 저장하고 현재 배율을 곱해 적용한다.
 * TextScale.Level 이 바뀌면 applyTextScale(화면 루트)가 등록된 모든 TextView를 즉시 다시 계산한다.
 */
fun TextView.scaledSp(baseSp: Float) {
    setTag(R.id.tag_text_base_sp, baseSp)
    applyScaledSize()
}

/** 태그에 저장된 기준 sp × 현재 글씨 크기 배율로 다시 적용한다. 등록되지 않은 TextView는 그대로 둔다. */
fun TextView.applyScaledSize() {
    val base = (getTag(R.id.tag_text_base_sp) as? Float) ?: return
    setTextSize(TypedValue.COMPLEX_UNIT_SP, base * TextScale.factor(context))
}

/** 화면 트리 전체에서 scaledSp로 등록된 TextView의 글씨 크기를 현재 배율로 즉시 다시 적용한다. */
fun applyTextScale(view: View) {
    if (view is TextView) view.applyScaledSize()
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) applyTextScale(view.getChildAt(i))
    }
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
