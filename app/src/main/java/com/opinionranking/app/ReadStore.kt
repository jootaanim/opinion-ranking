package com.opinionranking.app

import android.content.Context

/** 읽음 표시를 기기 SharedPreferences에 저장한다. */
class ReadStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val ids: MutableSet<String> =
        (prefs.getStringSet(KEY_IDS, emptySet()) ?: emptySet()).toMutableSet()

    fun isRead(id: String): Boolean = ids.contains(id)

    fun setRead(id: String, read: Boolean) {
        if (read) ids.add(id) else ids.remove(id)
        prefs.edit().putStringSet(KEY_IDS, HashSet(ids)).apply()
    }

    fun clear() {
        ids.clear()
        prefs.edit().remove(KEY_IDS).apply()
    }

    companion object {
        private const val PREFS = "read_state"
        private const val KEY_IDS = "read_ids"
    }
}
