package com.opinionranking.app

import android.app.Application
import android.content.Context
import android.os.Process
import androidx.appcompat.app.AppCompatDelegate
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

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

/**
 * 최후 안전망: 처리되지 않은 예외가 나면 스택 트레이스를 기기에 남겨 두고,
 * 다음 실행 때 복사할 수 있는 다이얼로그로 보여 준다.
 * (기기의 기본 크래시 처리·신고는 그대로 유지한다.)
 */
object CrashLog {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_CHARS = 20000

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                save(appContext, error)
            } catch (_: Throwable) {
                // 기록 실패가 원래 예외 처리를 막지 않게 한다.
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }

    private fun save(context: Context, error: Throwable) {
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val text = "time=" + System.currentTimeMillis() + "\n" + sw.toString()
        File(context.filesDir, FILE_NAME).writeText(text.take(MAX_CHARS))
    }

    /** 기록이 있으면 읽고 지운다(한 번만 보여 준다). */
    fun take(context: Context): String? {
        return try {
            val f = File(context.filesDir, FILE_NAME)
            if (!f.isFile) return null
            val text = f.readText()
            f.delete()
            text.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }
}

class OpinionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        when (ThemePrefs.mode(this)) {
            "light" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
            "dark" -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
            else -> AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM)
        }
    }
}
