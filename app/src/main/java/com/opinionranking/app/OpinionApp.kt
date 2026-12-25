package com.opinionranking.app

import android.app.Application
import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/** 저장된 테마 설정(라이트/다크/시스템)을 앱 시작 시 적용한다. */
object ThemePrefs {
    private const val PREFS = "ui_prefs"
    private const val KEY_MODE = "theme_mode"

    fun mode(context: Context): String =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, "system") ?: "system"

    fun setMode(context: Context, mode: String) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_MODE, mode).apply()
    }
}

class OpinionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        when (ThemePrefs.mode(this)) {
            "light" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "dark" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }
}
