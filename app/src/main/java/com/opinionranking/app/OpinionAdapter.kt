package com.opinionranking.app

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.opinionranking.app.databinding.ItemFooterBinding
import com.opinionranking.app.databinding.ItemOpinionBinding

class OpinionAdapter(
    private val readStore: ReadStore,
    private val onOpen: (Opinion, Int) -> Unit,
    private val onToggleRead: (Opinion, Int) -> Unit,
    private val onMenu: (Opinion, View) -> Unit,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val items = ArrayList<Opinion>()
    private var showFooter = true

    fun submit(newItems: List<Opinion>) {
        items.clear()
        items.addAll(newItems)
        showFooter = newItems.isNotEmpty()
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = items.size + if (showFooter) 1 else 0

    override fun getItemViewType(position: Int): Int =
        if (position >= items.size) TYPE_FOOTER else TYPE_ITEM

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_FOOTER) {
            FooterHolder(ItemFooterBinding.inflate(inflater, parent, false))
        } else {
            ItemHolder(ItemOpinionBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is ItemHolder) {
            val item = items[position]
            holder.bind(item, readStore.isRead(item.id))
        }
        // FooterHolder 는 정적 문구만 보여 준다.
    }

    inner class ItemHolder(private val b: ItemOpinionBinding) : RecyclerView.ViewHolder(b.root) {
        fun bind(item: Opinion, read: Boolean) {
            val ctx = b.root.context

            b.sourceBadge.text = item.sourceName.ifEmpty { item.sourceShort }
            b.sourceBadge.background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 6f)
                setColor(ContextCompat.getColor(ctx, outletColor(item.source)))
            }

            val isSubBadge = item.rankType == "주요 오피니언"
            b.rankBadge.text = if (isSubBadge) "주요 오피니언" else "인기 ${item.rank}위"
            b.rankBadge.background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 999f)
                setColor(ContextCompat.getColor(ctx, if (isSubBadge) R.color.fill else R.color.key))
            }
            b.rankBadge.setTextColor(
                ContextCompat.getColor(ctx, if (isSubBadge) R.color.text_quiet else R.color.on_key)
            )

            b.typeTag.text = item.type
            b.title.text = item.title

            val dateLabel = formatShortDate(item.publishedDate)
            b.meta.text = listOfNotNull(
                item.author.takeIf { it.isNotBlank() },
                dateLabel.takeIf { it.isNotBlank() },
                item.rankType.takeIf { it == "실시간 인기" },
            ).joinToString(" · ")

            b.root.alpha = if (read) 0.5f else 1f
            b.title.setTextColor(
                ContextCompat.getColor(ctx, if (read) R.color.text_quiet else R.color.text_primary)
            )
            b.readToggle.setImageResource(if (read) R.drawable.ic_read_on else R.drawable.ic_read_off)
            b.readToggle.contentDescription =
                if (read) "읽지 않음으로 표시: ${item.title}" else "읽음 표시: ${item.title}"

            b.root.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < items.size) onOpen(items[pos], pos)
            }
            b.readToggle.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION && pos < items.size) onToggleRead(items[pos], pos)
            }
            b.shareButton.setOnClickListener { v -> onMenu(item, v) }
        }
    }

    class FooterHolder(binding: ItemFooterBinding) : RecyclerView.ViewHolder(binding.root)

    companion object {
        private const val TYPE_ITEM = 0
        private const val TYPE_FOOTER = 1

        private fun dp(ctx: Context, value: Float): Float =
            value * ctx.resources.displayMetrics.density

        fun outletColor(source: String): Int = when (source) {
            "chosun" -> R.color.outlet_chosun
            "joongang" -> R.color.outlet_joongang
            "donga" -> R.color.outlet_donga
            "khan" -> R.color.outlet_khan
            "hani" -> R.color.outlet_hani
            else -> R.color.outlet_other
        }

        private fun formatShortDate(date: String): String {
            if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(date)) return ""
            return date.substring(5, 7) + "." + date.substring(8, 10)
        }
    }
}
