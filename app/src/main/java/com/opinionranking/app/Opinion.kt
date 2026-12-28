package com.opinionranking.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 기사 한 건의 메타데이터. 본문은 담지 않는다. */
data class Opinion(
    val id: String,
    val source: String,
    val sourceName: String,
    val sourceShort: String,
    val category: String,      // politics / economy / society / culture / column
    val categoryName: String,  // 정치 / 경제 / 사회 / 문화예술 / 칼럼
    val rank: Int,             // (신문사 × 카테고리) 안에서의 순위
    val type: String,          // 칼럼 카테고리: "사설" / "칼럼", 그 외 "기사"
    val title: String,
    val url: String,
    val author: String,
    val rankType: String,      // "인기" / "주간" / "실시간" / "최신"
    val publishedDate: String, // YYYY-MM-DD
)

data class Outlet(
    val key: String,
    val name: String,
    val short: String,
    val count: Int,
    val counts: Map<String, Int>,
    val status: String,        // ok / partial / stale / error
)

data class Category(val key: String, val name: String)

data class OpinionData(
    val updatedAt: Long,       // epoch seconds
    val categories: List<Category>,
    val outlets: List<Outlet>,
    val items: List<Opinion>,
)

object OpinionParser {
    val DEFAULT_CATEGORIES = listOf(
        Category("politics", "정치"),
        Category("economy", "경제"),
        Category("society", "사회"),
        Category("culture", "문화예술"),
        Category("column", "칼럼"),
    )

    val OUTLET_ORDER = listOf("chosun", "joongang", "donga", "khan", "hani")

    /** 뉴스 및 잡지 정책(최근 3개월 이내 콘텐츠)에 맞춰 이 기간보다 오래된 기사는 목록에서 거른다. */
    const val MAX_AGE_DAYS = 90L

    /** 게재일이 90일 이내인지. 날짜가 비어 있거나 해석할 수 없으면 거르지 않는다. */
    fun isFresh(publishedDate: String, today: LocalDate = LocalDate.now()): Boolean {
        if (publishedDate.length < 10) return true
        return try {
            val d = LocalDate.parse(publishedDate.substring(0, 10))
            !d.isBefore(today.minusDays(MAX_AGE_DAYS))
        } catch (e: Exception) {
            true
        }
    }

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

        val cats = ArrayList<Category>()
        val catArr = root.optJSONArray("categories") ?: JSONArray()
        for (i in 0 until catArr.length()) {
            val o = catArr.optJSONObject(i) ?: continue
            val key = o.optString("key", "")
            val name = o.optString("name", "")
            if (key.isNotEmpty() && name.isNotEmpty()) cats.add(Category(key, name))
        }
        if (cats.isEmpty()) cats.addAll(DEFAULT_CATEGORIES)
        val catNames = cats.associate { it.key to it.name }

        val outlets = ArrayList<Outlet>()
        val outletArr = root.optJSONArray("outlets") ?: root.optJSONArray("sources") ?: JSONArray()
        for (i in 0 until outletArr.length()) {
            val o = outletArr.optJSONObject(i) ?: continue
            val key = o.optString("key", "")
            val fallback = OUTLET_NAMES[key]
            val counts = HashMap<String, Int>()
            o.optJSONObject("counts")?.let { c ->
                for (k in c.keys()) counts[k] = c.optInt(k, 0)
            }
            outlets.add(
                Outlet(
                    key = key,
                    name = o.optString("name", "").ifEmpty { fallback?.first ?: key },
                    short = o.optString("short", "").ifEmpty { fallback?.second ?: key },
                    count = o.optInt("count", 0),
                    counts = counts,
                    status = o.optString("status", "ok"),
                )
            )
        }

        val items = ArrayList<Opinion>()
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        // 1.0.0 에서 캐시된 구버전 JSON(category 없음)은 쓰지 않는다 — 새 형식을 받아오게 비워 둔다.
        val legacy = itemsArr.length() > 0 && itemsArr.optJSONObject(0)?.has("category") != true
        if (!legacy) {
            for (i in 0 until itemsArr.length()) {
                val o = itemsArr.optJSONObject(i) ?: continue
                val url = o.optString("url", "")
                val title = o.optString("title", "")
                if (!url.startsWith("http") || title.isEmpty()) continue
                val publishedDate = o.optString("published_date", "")
                if (!isFresh(publishedDate)) continue
                val source = o.optString("source", "")
                val fallback = OUTLET_NAMES[source]
                val sourceName = o.optString("source_name", "").ifEmpty { fallback?.first ?: source }
                val sourceShort = o.optString("source_short", "").ifEmpty { fallback?.second ?: sourceName }
                val category = o.optString("category", "column").ifEmpty { "column" }
                val rawType = o.optString("type", "")
                items.add(
                    Opinion(
                        id = o.optString("id", "").ifEmpty { "$source-$i" },
                        source = source,
                        sourceName = sourceName,
                        sourceShort = sourceShort,
                        category = category,
                        categoryName = catNames[category] ?: category,
                        rank = o.optInt("rank", i + 1),
                        type = when {
                            category == "column" -> if (rawType == "사설") "사설" else "칼럼"
                            else -> "기사"
                        },
                        title = title,
                        url = url,
                        author = o.optString("author", ""),
                        rankType = o.optString("rank_type", ""),
                        publishedDate = publishedDate,
                    )
                )
            }
        }

        return OpinionData(updatedAt = updatedAt, categories = cats, outlets = outlets, items = items)
    }
}
