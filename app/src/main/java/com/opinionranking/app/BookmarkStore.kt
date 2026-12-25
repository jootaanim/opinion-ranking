package com.opinionranking.app

import android.content.Context

/** 북마크(저장)한 기사 id를 기기 SharedPreferences에 저장한다. */
class BookmarkStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val ids: MutableSet<String> =
        (prefs.getStringSet(KEY_IDS, emptySet()) ?: emptySet()).toMutableSet()

    fun isSaved(id: String): Boolean = ids.contains(id)

    fun setSaved(id: String, saved: Boolean) {
        if (saved) ids.add(id) else ids.remove(id)
        prefs.edit().putStringSet(KEY_IDS, HashSet(ids)).apply()
    }

    companion object {
        private const val PREFS = "bookmark_state"
        private const val KEY_IDS = "saved_ids"
    }
}
