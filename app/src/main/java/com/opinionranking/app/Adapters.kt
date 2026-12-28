package com.opinionranking.app

import android.content.Context
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

// ---------------------------------------------------------------------------
// 인기 탭 (히어로 1 + 카드 2~20 + 안내/푸터)
// ---------------------------------------------------------------------------

sealed class PopularRow {
    data class Hero(val item: Opinion) : PopularRow()
    data class Card(val item: Opinion, val displayRank: Int) : PopularRow()
    data class Notice(val text: String) : PopularRow()
    object Footer : PopularRow()
}

class PopularAdapter(
    private val readStore: ReadStore,
    private val bookmarkStore: BookmarkStore,
    private val onOpen: (Opinion) -> Unit,
    private val onBookmark: (Opinion) -> Unit,
    private val onLongPress: (Opinion, View) -> Unit,
    private val onInfo: () -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var rows: List<PopularRow> = emptyList()

    fun submit(newRows: List<PopularRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int = when (rows[position]) {
        is PopularRow.Hero -> TYPE_HERO
        is PopularRow.Card -> TYPE_CARD
        is PopularRow.Notice -> TYPE_NOTICE
        PopularRow.Footer -> TYPE_FOOTER
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        return when (viewType) {
            TYPE_HERO -> HeroHolder(HeroCardView(ctx))
            TYPE_CARD -> CardHolder(CompactCardView(ctx))
            TYPE_FOOTER -> StaticHolder(buildFooter(ctx, onInfo))
            else -> StaticHolder(buildNotice(ctx))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is PopularRow.Hero -> (holder as HeroHolder).view.bind(
                item = row.item,
                showCategory = true,
                read = readStore.isRead(row.item.id),
                saved = bookmarkStore.isSaved(row.item.id),
                highlight = "",
                onOpen = onOpen,
                onBookmark = onBookmark,
                onLongPress = onLongPress,
            )
            is PopularRow.Card -> (holder as CardHolder).view.bind(
                item = row.item,
                displayRank = row.displayRank,
                showCategory = true,
                read = readStore.isRead(row.item.id),
                saved = bookmarkStore.isSaved(row.item.id),
                highlight = "",
                onOpen = onOpen,
                onBookmark = onBookmark,
                onLongPress = onLongPress,
            )
            is PopularRow.Notice -> (holder as StaticHolder).view.text = row.text
            PopularRow.Footer -> Unit
        }
    }

    class HeroHolder(val view: HeroCardView) : RecyclerView.ViewHolder(view)
    class CardHolder(val view: CompactCardView) : RecyclerView.ViewHolder(view)
    class StaticHolder(val view: TextView) : RecyclerView.ViewHolder(view)

    companion object {
        private const val TYPE_HERO = 0
        private const val TYPE_CARD = 1
        private const val TYPE_FOOTER = 2
        private const val TYPE_NOTICE = 3
    }
}

// ---------------------------------------------------------------------------
// 평면 목록 (검색 결과 · 저장 · 읽은 글)
// ---------------------------------------------------------------------------

class FlatAdapter(
    private val readStore: ReadStore,
    private val bookmarkStore: BookmarkStore,
    private val onOpen: (Opinion) -> Unit,
    private val onBookmark: (Opinion) -> Unit,
    private val onLongPress: (Opinion, View) -> Unit,
) : RecyclerView.Adapter<FlatAdapter.Holder>() {

    private var items: List<Opinion> = emptyList()
    private var highlight: String = ""
    private var showCategory: Boolean = true

    fun submit(newItems: List<Opinion>, highlight: String = "", showCategory: Boolean = true) {
        items = newItems
        this.highlight = highlight
        this.showCategory = showCategory
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(CompactCardView(parent.context))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val item = items[position]
        holder.view.bind(
            item = item,
            displayRank = item.rank,
            showCategory = showCategory,
            read = readStore.isRead(item.id),
            saved = bookmarkStore.isSaved(item.id),
            highlight = highlight,
            onOpen = onOpen,
            onBookmark = onBookmark,
            onLongPress = onLongPress,
        )
    }

    class Holder(val view: CompactCardView) : RecyclerView.ViewHolder(view)
}

// ---------------------------------------------------------------------------
// 언론사 탭 — 신문사 카드 5개
// ---------------------------------------------------------------------------

class OutletAdapter(
    private val categories: List<Category>,
    private val onPick: (Outlet) -> Unit,
) : RecyclerView.Adapter<OutletAdapter.Holder>() {

    private var outlets: List<Outlet> = emptyList()

    fun submit(newOutlets: List<Outlet>) {
        outlets = newOutlets
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = outlets.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(OutletCardView(parent.context))

    override fun onBindViewHolder(holder: Holder, position: Int) {
        val o = outlets[position]
        holder.view.bind(o, categories, onPick)
    }

    class Holder(val view: OutletCardView) : RecyclerView.ViewHolder(view)
}

class OutletCardView(context: Context) : LinearLayout(context) {
    private val dot = View(context)
    private val nameView = TextView(context)
    private val countView = TextView(context)
    private val chevron = TextView(context)
    private val countsView = TextView(context)
    private val warnView = TextView(context)

    init {
        orientation = VERTICAL
        setPadding(context.dp(16f), context.dp(15f), context.dp(14f), context.dp(15f))
        layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = context.dp(8f)
        }
        isClickable = true
        background = context.rippleBg(context.col(R.color.card), 20f, context.col(R.color.ripple))

        val top = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        addView(top)

        dot.apply { layoutParams = LinearLayout.LayoutParams(context.dp(8f), context.dp(8f)).apply { marginEnd = context.dp(8f) } }
        top.addView(dot)

        nameView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = context.boldTypeface()
            setTextColor(context.col(R.color.text_primary))
            letterSpacing = -0.03f
            includeFontPadding = false
        }
        top.addView(nameView)

        top.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))

        countView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(context.col(R.color.text_muted))
            includeFontPadding = false
        }
        top.addView(countView)

        chevron.apply {
            text = "›"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(context.col(R.color.text_faint))
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(context.dp(18f), LinearLayout.LayoutParams.WRAP_CONTENT)
        }
        top.addView(chevron)

        countsView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(context.col(R.color.text_secondary))
            includeFontPadding = false
            letterSpacing = -0.01f
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(9f)
            }
        }
        addView(countsView)

        warnView.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(context.col(R.color.amber))
            includeFontPadding = false
            visibility = GONE
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = context.dp(5f)
            }
        }
        addView(warnView)
    }

    fun bind(outlet: Outlet, categories: List<Category>, onPick: (Outlet) -> Unit) {
        val c = context
        dot.background = c.circle(c.col(outletColorRes(outlet.key)))
        nameView.text = outlet.name
        countView.text = "${outlet.count}건"
        val parts = categories.mapNotNull { cat ->
            val n = outlet.counts[cat.key] ?: return@mapNotNull null
            "${cat.name} $n"
        }
        countsView.text = if (parts.isEmpty()) "수집된 기사 없음" else parts.joinToString(" · ")
        if (outlet.status != "ok") {
            warnView.visibility = VISIBLE
            warnView.text = if (outlet.status == "partial") "일부 분야 수집 지연 — 직전 데이터 표시 중"
            else "수집 지연 — 직전 데이터 표시 중"
        } else {
            warnView.visibility = GONE
        }
        setOnClickListener { onPick(outlet) }
    }
}

// ---------------------------------------------------------------------------
// 언론사 상세 — 5개 분야 섹션 헤더 + 카드
// ---------------------------------------------------------------------------

sealed class DetailRow {
    data class Header(val categoryName: String, val sub: String) : DetailRow()
    data class Card(val item: Opinion) : DetailRow()
}

class OutletDetailAdapter(
    private val readStore: ReadStore,
    private val bookmarkStore: BookmarkStore,
    private val onOpen: (Opinion) -> Unit,
    private val onBookmark: (Opinion) -> Unit,
    private val onLongPress: (Opinion, View) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private var rows: List<DetailRow> = emptyList()

    fun submit(newRows: List<DetailRow>) {
        rows = newRows
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = rows.size

    override fun getItemViewType(position: Int): Int =
        if (rows[position] is DetailRow.Header) TYPE_HEADER else TYPE_CARD

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val ctx = parent.context
        return if (viewType == TYPE_HEADER) {
            HeaderHolder(TextView(ctx))
        } else {
            CardHolder(CompactCardView(ctx))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = rows[position]) {
            is DetailRow.Header -> {
                val tv = (holder as HeaderHolder).view
                val ctx = tv.context
                tv.text = SpannableStringBuilder().apply {
                    append(row.categoryName)
                    setSpan(ForegroundColorSpan(ctx.col(R.color.blue)), 0, row.categoryName.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    append(" · ")
                    append(row.sub)
                }
                tv.setTextColor(ctx.col(R.color.text_primary))
                tv.setTypeface(ctx.boldTypeface())
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                tv.letterSpacing = -0.04f
                tv.includeFontPadding = false
                tv.setPadding(ctx.dp(4f), ctx.dp(16f), ctx.dp(4f), ctx.dp(8f))
                tv.layoutParams = RecyclerView.LayoutParams(
                    RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
                )
            }
            is DetailRow.Card -> (holder as CardHolder).view.bind(
                item = row.item,
                displayRank = row.item.rank,
                showCategory = false,
                read = readStore.isRead(row.item.id),
                saved = bookmarkStore.isSaved(row.item.id),
                highlight = "",
                onOpen = onOpen,
                onBookmark = onBookmark,
                onLongPress = onLongPress,
            )
        }
    }

    class HeaderHolder(val view: TextView) : RecyclerView.ViewHolder(view)
    class CardHolder(val view: CompactCardView) : RecyclerView.ViewHolder(view)

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CARD = 1
    }
}

// ---------------------------------------------------------------------------
// 공통: 푸터·빈 안내
// ---------------------------------------------------------------------------

fun buildFooter(context: Context, onInfo: () -> Unit): TextView {
    val notice = TextView(context).apply {
        text = context.getString(R.string.footer_notice)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
        setTextColor(context.col(R.color.text_muted))
        gravity = Gravity.CENTER
        includeFontPadding = false
        setLineSpacing(context.dp(3f).toFloat(), 1f)
        letterSpacing = -0.01f
    }
    return notice.apply {
        // "앱 정보 · 개인정보처리방침" 링크를 한 줄 더 붙인다.
        val full = SpannableStringBuilder(notice.text)
        full.append("\n\n")
        val link = context.getString(R.string.contact_footer_link)
        val start = full.length
        full.append(link)
        full.setSpan(ForegroundColorSpan(context.col(R.color.blue)), start, full.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        text = full
        setPadding(context.dp(24f), context.dp(18f), context.dp(24f), context.dp(40f))
        layoutParams = RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT
        )
        setOnClickListener { onInfo() }
    }
}

fun buildNotice(context: Context): TextView = TextView(context).apply {
    text = context.getString(R.string.notice_empty)
    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
    setTextColor(context.col(R.color.text_muted))
    gravity = Gravity.CENTER
    setLineSpacing(context.dp(4f).toFloat(), 1f)
    setPadding(context.dp(24f), context.dp(48f), context.dp(24f), context.dp(48f))
    layoutParams = RecyclerView.LayoutParams(
        RecyclerView.LayoutParams.MATCH_PARENT,
        RecyclerView.LayoutParams.WRAP_CONTENT,
    )
}
