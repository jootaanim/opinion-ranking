package com.opinionranking.app

import android.content.Context

/**
 * 글씨 크기 5단계 프리셋 (v1.2.5 — 1.00× ~ 1.60×).
 * 기본값은 '보통'(1.15×)이며, 설정은 SharedPreferences("ui_prefs")에 저장돼 앱을 껐다 켜도 유지된다.
 * 저장 키(small/normal/large/xlarge/xxlarge)는 그대로 두고 배율만 한 단계씩 키워
 * '작게'를 없애고 가장 큰 '가장 크게'(1.60×)를 새로 더했다.
 * 이미 사용자가 다른 단계를 저장해 두었다면 그 값을 그대로 존중한다.
 * 실제 적용은 TextView.scaledSp(...)로 등록한 TextView에만 배율이 곱해진다.
 */
object TextScale {

    enum class Level(val storage: String, val label: String, val factor: Float) {
        SMALL("small", "작게", 1.00f),
        NORMAL("normal", "보통", 1.15f),
        LARGE("large", "크게", 1.30f),
        XLARGE("xlarge", "아주 크게", 1.45f),
        XXLARGE("xxlarge", "가장 크게", 1.60f);

        companion object {
            fun from(value: String?): Level = entries.firstOrNull { it.storage == value } ?: DEFAULT
        }
    }

    /** 저장된 값이 없을 때 열리는 기본 단계 — '보통'(1.15×). */
    val DEFAULT = Level.NORMAL

    private const val PREFS = "ui_prefs"
    private const val KEY = "text_scale"

    fun current(context: Context): Level =
        Level.from(
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY, DEFAULT.storage)
        )

    fun factor(context: Context): Float = current(context).factor

    fun set(context: Context, level: Level) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, level.storage).apply()
    }
}
