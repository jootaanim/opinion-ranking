package com.opinionranking.app

import org.json.JSONArray
import org.json.JSONObject

/** 기사 한 건의 메타데이터. 본문은 담지 않는다. */
data class Opinion(
    val id: String,
    val source: String,
    val sourceName: String,
    val sourceShort: String,
    val rank: Int,
    val type: String,          // "사설" / "칼럼"
    val title: String,
    val url: String,
    val author: String,
    val rankType: String,      // "실시간 인기" / "주요 오피니언" / ""
    val publishedDate: String, // YYYY-MM-DD
)

data class Outlet(
    val key: String,
    val name: String,
    val short: String,
    val count: Int,
    val status: String,        // ok / stale / error
)

data class OpinionData(
    val updatedAt: Long,       // epoch seconds
    val outlets: List<Outlet>,
    val items: List<Opinion>,
)

object OpinionParser {
    private val OUTLET_NAMES = mapOf(
        "chosun" to ("조선일보" to "조선"),
        "joongang" to ("중앙일보" to "중앙"),
        "donga" to ("동아일보" to "동아"),
        "khan" to ("경향신문" to "경향"),
        "hani" to ("한겨레" to "한겨레"),
    )

    fun parse(text: String): OpinionData {
        val root = JSONObject(text)
        val updatedAt = root.optLong("updated_at", 0L)

        val items = ArrayList<Opinion>()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        for (i in 0 until itemsArr.length()) {
            val o = itemsArr.optJSONObject(i) ?: continue
            val url = o.optString("url", "")
            val title = o.optString("title", "")
            if (!url.startsWith("http") || title.isEmpty()) continue
            val source = o.optString("source", "")
            val fallback = OUTLET_NAMES[source]
            val sourceName = o.optString("source_name", "").ifEmpty { fallback?.first ?: source }
            val sourceShort = o.optString("source_short", "").ifEmpty { fallback?.second ?: sourceName }
            items.add(
                Opinion(
                    id = o.optString("id", "").ifEmpty { "$source-$i" },
                    source = source,
                    sourceName = sourceName,
                    sourceShort = sourceShort,
                    rank = o.optInt("rank", i + 1),
                    type = if (o.optString("type", "") == "사설") "사설" else "칼럼",
                    title = title,
                    url = url,
                    author = o.optString("author", ""),
                    rankType = o.optString("rank_type", ""),
                    publishedDate = o.optString("published_date", ""),
                )
            )
        }

        val outlets = ArrayList<Outlet>()
        val outletArr = root.optJSONArray("outlets") ?: root.optJSONArray("sources") ?: JSONArray()
        for (i in 0 until outletArr.length()) {
            val o = outletArr.optJSONObject(i) ?: continue
            val key = o.optString("key", "")
            val fallback = OUTLET_NAMES[key]
            outlets.add(
                Outlet(
                    key = key,
                    name = o.optString("name", "").ifEmpty { fallback?.first ?: key },
                    short = o.optString("short", "").ifEmpty { fallback?.second ?: key },
                    count = o.optInt("count", 0),
                    status = o.optString("status", "ok"),
                )
            )
        }

        return OpinionData(updatedAt = updatedAt, outlets = outlets, items = items)
    }
}
