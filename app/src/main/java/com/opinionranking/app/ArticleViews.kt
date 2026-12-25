package com.opinionranking.app

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** 검색어를 제목 안에서 강조한다. */
fun highlightText(text: String, query: String): CharSequence {
    val q = query.trim()
    if (q.isEmpty()) return text
    val lower = text.lowercase()
    val qLower = q.lowercase()
    var idx = lower.indexOf(qLower)
    if (idx < 0) return text
    val sp = SpannableString(text)
    while (idx >= 0) {
        sp.setSpan(ForegroundColorSpan(0xFF3182F6.toInt()), idx, idx + q.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(BackgroundColorSpan(0x333182F6), idx, idx + q.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        idx = lower.indexOf(qLower, idx + q.length)
    }
    return sp
}

/**
 * 순위 카드(2~10위). 왼쪽 순위 숫자 + 메타(신문사·유형·날짜·배지) + 제목 + 북마크 + ›.
 * 토스 스타일: 흰 카드(20dp), 읽은 카드는 #F7F8FA 에 회색 텍스트 + ✓ 읽음 칩.
 */
class CompactCardView(context: Context) : LinearLayout(context) {

    private val rankView = TextView(context)
    private val dot = View(context)
    private val sourceView = TextView(context)
    private val metaView = TextView(context)
    private val rankTypeBadge = TextView(context)
    private val readBadge = TextView(context)
    private val titleView = TextView(context)
    private val bookmarkBtn = ImageButton(context)
    private val chevron = TextView(context)

    private var itemRef: Opinion? = null
    private var onOpenRef: ((Opinion) -> Unit)? = null
    private var onBookmarkRef: ((Opinion) -> Unit)? = null
    private var onLongPressRef: ((Opinion, View) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(context.dp(4f), context.dp(11f), context.dp(8f), context.dp(11f))
        layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = context.dp(6f)
        }
        isClickable = true
        isLongClickable = true

        rankView.apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(36f), LinearLayout.LayoutParams.WRAP_CONTENT)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
            typeface = context.boldTypeface()
            letterSpacing = -0.04f
            includeFontPadding = false
        }
        addView(rankView)

        val body = LinearLayout(context).apply {
            orientation = VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = context.dp(2f)
                marginEnd = context.dp(4f)
            }
        }
        addView(body)

        val metaRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        body.addView(metaRow)

        dot.apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(5f), context.dp(5f)).apply { marginEnd = context.dp(4f) }
        }
        metaRow.addView(dot)

        sourceView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            maxLines = 1
        }
        metaRow.addView(sourceView)

        metaView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            includeFontPadding = false
            maxLines = 1
            letterSpacing = -0.01f
            setPadding(context.dp(4f), 0, 0, 0)
        }
        metaRow.addView(metaView)

        rankTypeBadge.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            setPadding(context.dp(5f), context.dp(1f), context.dp(5f), context.dp(1f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(4f)
            }
        }
        metaRow.addView(rankTypeBadge)

        readBadge.apply {
            text = "✓ 읽음"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            setPadding(context.dp(5f), context.dp(2f), context.dp(5f), context.dp(2f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(4f)
            }
        }
        metaRow.addView(readBadge)

        titleView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = context.boldTypeface()
            letterSpacing = -0.03f
            setLineSpacing(0f, 1.18f)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(4f)
            }
        }
        body.addView(titleView)

        bookmarkBtn.apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(36f), context.dp(36f)).apply { marginStart = context.dp(2f) }
            setPadding(context.dp(7f), context.dp(7f), context.dp(7f), context.dp(7f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = context.rippleBg(0x00000000, 18f, context.col(R.color.ripple))
            setOnClickListener { itemRef?.let { onBookmarkRef?.invoke(it) } }
        }
        addView(bookmarkBtn)

        chevron.apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(context.dp(14f), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        addView(chevron)

        setOnClickListener { itemRef?.let { onOpenRef?.invoke(it) } }
        setOnLongClickListener { v ->
            val it = itemRef
            if (it != null) {
                onLongPressRef?.invoke(it, v)
                true
            } else false
        }
    }

    fun bind(
        item: Opinion,
        displayRank: Int,
        showCategory: Boolean,
        read: Boolean,
        saved: Boolean,
        highlight: String,
        onOpen: (Opinion) -> Unit,
        onBookmark: (Opinion) -> Unit,
        onLongPress: (Opinion, View) -> Unit,
    ) {
        itemRef = item
        onOpenRef = onOpen
        onBookmarkRef = onBookmark
        onLongPressRef = onLongPress

        val c = context
        background = c.rippleBg(c.col(if (read) R.color.card_read else R.color.card), 20f, c.col(R.color.ripple))

        val outletColor = c.col(outletColorRes(item.source))
        rankView.text = displayRank.toString()
        rankView.setTextColor(c.col(if (read) R.color.text_faint else R.color.blue))

        dot.background = c.circle(if (read) c.col(R.color.text_faint) else outletColor)
        sourceView.text = item.sourceName.ifEmpty { item.sourceShort }
        sourceView.setTextColor(if (read) c.col(R.color.text_muted) else outletColor)

        val parts = ArrayList<String>()
        if (showCategory) parts.add(item.categoryName)
        if (item.category == "column" && (item.type == "사설" || item.type == "칼럼")) parts.add(item.type)
        val date = formatShortDate(item.publishedDate)
        if (date.isNotEmpty()) parts.add(date)
        metaView.text = if (parts.isEmpty()) "" else "· " + parts.joinToString(" · ")
        metaView.setTextColor(c.col(if (read) R.color.text_faint else R.color.text_muted))

        val rt = item.rankType
        if (rt.isNotEmpty() && rt != "인기") {
            rankTypeBadge.visibility = VISIBLE
            rankTypeBadge.text = rt
            rankTypeBadge.setTextColor(c.col(if (read) R.color.text_faint else R.color.text_secondary))
            rankTypeBadge.background = c.rounded(c.col(R.color.fill), 5f)
        } else {
            rankTypeBadge.visibility = GONE
        }

        readBadge.visibility = if (read) VISIBLE else GONE
        readBadge.setTextColor(c.col(R.color.blue))
        readBadge.background = c.rounded(c.col(R.color.blue_soft), 5f)

        titleView.text = highlightText(item.title, highlight)
        titleView.setTextColor(c.col(if (read) R.color.text_read else R.color.text_primary))
        titleView.typeface = if (read) c.regularTypeface() else c.boldTypeface()

        bookmarkBtn.setImageResource(if (saved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark)
        bookmarkBtn.setColorFilter(c.col(if (saved) R.color.blue else R.color.text_faint))
        bookmarkBtn.contentDescription = if (saved) "북마크 해제: ${item.title}" else "북마크 저장: ${item.title}"

        chevron.setTextColor(c.col(if (read) R.color.text_faint else R.color.text_muted))
    }
}

/** 1위 히어로 카드. 🔥 배지 + 원형 1 + 큰 제목 + 메타 + 원형 → 버튼. */
class HeroCardView(context: Context) : LinearLayout(context) {

    private val badge = TextView(context)
    private val rankBall = TextView(context)
    private val titleView = TextView(context)
    private val dot = View(context)
    private val sourceView = TextView(context)
    private val metaView = TextView(context)
    private val rankTypeBadge = TextView(context)
    private val readBadge = TextView(context)
    private val bookmarkBtn = ImageButton(context)
    private val arrow = TextView(context)

    private var itemRef: Opinion? = null
    private var onOpenRef: ((Opinion) -> Unit)? = null
    private var onBookmarkRef: ((Opinion) -> Unit)? = null
    private var onLongPressRef: ((Opinion, View) -> Unit)? = null

    init {
        orientation = VERTICAL
        setPadding(context.dp(16f), context.dp(14f), context.dp(16f), context.dp(12f))
        layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = context.dp(6f)
        }
        isClickable = true
        isLongClickable = true

        val topRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(topRow)

        badge.apply {
            text = "🔥 지금 가장 많이 읽히는 글"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = context.boldTypeface()
            setTextColor(0xFFFFFFFF.toInt())
            includeFontPadding = false
            letterSpacing = -0.015f
            setPadding(context.dp(10f), context.dp(5f), context.dp(10f), context.dp(5f))
            background = context.rounded(context.col(R.color.blue), 9f)
        }
        topRow.addView(badge)

        val spacer = View(context)
        topRow.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))

        rankBall.apply {
            text = "1"
            layoutParams = LinearLayout.LayoutParams(context.dp(30f), context.dp(30f))
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = context.boldTypeface()
            setTextColor(context.col(R.color.blue))
            includeFontPadding = false
            background = context.circle(context.col(R.color.blue_soft))
        }
        topRow.addView(rankBall)

        titleView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            typeface = context.boldTypeface()
            letterSpacing = -0.035f
            setLineSpacing(0f, 1.32f)
            maxLines = 3
            ellipsize = TextUtils.TruncateAt.END
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(8f)
            }
        }
        addView(titleView)

        val metaRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(10f)
            }
        }
        addView(metaRow)

        dot.apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(5f), context.dp(5f)).apply { marginEnd = context.dp(5f) }
        }
        metaRow.addView(dot)

        sourceView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            maxLines = 1
        }
        metaRow.addView(sourceView)

        metaView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            includeFontPadding = false
            maxLines = 1
            setPadding(context.dp(4f), 0, 0, 0)
        }
        metaRow.addView(metaView)

        rankTypeBadge.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            setPadding(context.dp(5f), context.dp(1f), context.dp(5f), context.dp(1f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(4f)
            }
        }
        metaRow.addView(rankTypeBadge)

        readBadge.apply {
            text = "✓ 읽음"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            setPadding(context.dp(5f), context.dp(2f), context.dp(5f), context.dp(2f))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginStart = context.dp(4f)
            }
        }
        metaRow.addView(readBadge)

        metaRow.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        bookmarkBtn.apply {
            layoutParams = LinearLayout.LayoutParams(context.dp(32f), context.dp(32f)).apply { marginEnd = context.dp(4f) }
            setPadding(context.dp(6f), context.dp(6f), context.dp(6f), context.dp(6f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = context.rippleBg(0x00000000, 16f, context.col(R.color.ripple))
            setOnClickListener { itemRef?.let { onBookmarkRef?.invoke(it) } }
        }
        metaRow.addView(bookmarkBtn)

        arrow.apply {
            text = "→"
            layoutParams = LinearLayout.LayoutParams(context.dp(28f), context.dp(28f))
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = context.boldTypeface()
            includeFontPadding = false
            setTextColor(context.col(R.color.blue))
            background = context.circle(context.col(R.color.blue_soft))
        }
        metaRow.addView(arrow)

        setOnClickListener { itemRef?.let { onOpenRef?.invoke(it) } }
        setOnLongClickListener { v ->
            val it = itemRef
            if (it != null) {
                onLongPressRef?.invoke(it, v)
                true
            } else false
        }
    }

    fun bind(
        item: Opinion,
        showCategory: Boolean,
        read: Boolean,
        saved: Boolean,
        highlight: String,
        onOpen: (Opinion) -> Unit,
        onBookmark: (Opinion) -> Unit,
        onLongPress: (Opinion, View) -> Unit,
    ) {
        itemRef = item
        onOpenRef = onOpen
        onBookmarkRef = onBookmark
        onLongPressRef = onLongPress

        val c = context
        background = c.rippleBg(c.col(if (read) R.color.card_read else R.color.card), 22f, c.col(R.color.ripple))

        val outletColor = c.col(outletColorRes(item.source))
        dot.background = c.circle(if (read) c.col(R.color.text_faint) else outletColor)
        sourceView.text = item.sourceName.ifEmpty { item.sourceShort }
        sourceView.setTextColor(if (read) c.col(R.color.text_muted) else outletColor)

        val parts = ArrayList<String>()
        if (showCategory) parts.add(item.categoryName)
        if (item.category == "column" && (item.type == "사설" || item.type == "칼럼")) parts.add(item.type)
        val date = formatShortDate(item.publishedDate)
        if (date.isNotEmpty()) parts.add(date)
        metaView.text = if (parts.isEmpty()) "" else "· " + parts.joinToString(" · ")
        metaView.setTextColor(c.col(if (read) R.color.text_faint else R.color.text_secondary))

        val rt = item.rankType
        if (rt.isNotEmpty() && rt != "인기") {
            rankTypeBadge.visibility = VISIBLE
            rankTypeBadge.text = rt
            rankTypeBadge.setTextColor(c.col(if (read) R.color.text_faint else R.color.text_secondary))
            rankTypeBadge.background = c.rounded(c.col(R.color.fill), 5f)
        } else {
            rankTypeBadge.visibility = GONE
        }

        readBadge.visibility = if (read) VISIBLE else GONE
        readBadge.setTextColor(c.col(R.color.blue))
        readBadge.background = c.rounded(c.col(R.color.blue_soft), 5f)

        titleView.text = highlightText(item.title, highlight)
        titleView.setTextColor(c.col(if (read) R.color.text_read else R.color.text_primary))

        bookmarkBtn.setImageResource(if (saved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark)
        bookmarkBtn.setColorFilter(c.col(if (saved) R.color.blue else c.col(R.color.text_muted)))
        bookmarkBtn.contentDescription = if (saved) "북마크 해제: ${item.title}" else "북마크 저장: ${item.title}"

        arrow.setTextColor(c.col(R.color.blue))
        arrow.background = c.circle(c.col(R.color.blue_soft))
    }
}
