package com.opinionranking.app

import android.content.Context
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** GitHub Pages의 정적 JSON을 받아오고, 마지막으로 받은 목록을 기기에 캐시한다. */
class OpinionRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loadCached(): OpinionData? {
        val raw = prefs.getString(KEY_JSON, null) ?: return null
        return try {
            OpinionParser.parse(raw).takeIf { it.items.isNotEmpty() }
        } catch (e: Exception) {
            null
        }
    }

    @Throws(IOException::class)
    fun fetch(): OpinionData {
        val conn = (URL(DATA_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 15000
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "OpinionRanking-Android/1.2.8")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("HTTP $code")
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val data = OpinionParser.parse(text)
            if (data.items.isEmpty()) throw IOException("목록이 비어 있습니다")
            prefs.edit()
                .putString(KEY_JSON, text)
                .putLong(KEY_FETCHED_AT, System.currentTimeMillis())
                .apply()
            return data
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException(e.message ?: "응답을 읽지 못했습니다", e)
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val DATA_URL = "https://jootaanim.github.io/opinion-ranking/data/opinions.json"
        const val PRIVACY_URL = "https://jootaanim.github.io/opinion-ranking/privacy-policy.html"
        const val CONTACT_URL = "https://jootaanim.github.io/opinion-ranking/contact.html"
        const val WEBSITE_URL = "https://jootaanim.github.io/opinion-ranking/"
        const val CONTACT_EMAIL = "psdus0331@gmail.com"
        // 앱 공유하기 — Google Play 스토어 앱 페이지
        const val PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=com.opinionranking.app"
        // 개발자의 다른 앱 보기 — 개발자 GitHub Pages
        const val DEVELOPER_URL = "https://jootaanim.github.io/"

        private const val PREFS = "opinion_cache"
        private const val KEY_JSON = "json"
        private const val KEY_FETCHED_AT = "fetched_at"
    }
}
