package com.opinionranking.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.opinionranking.app.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var repo: OpinionRepository
    private lateinit var readStore: ReadStore
    private lateinit var adapter: OpinionAdapter

    private var data: OpinionData? = null
    private var sourceFilter = "all"
    private var typeFilter = "all"
    private var query = ""
    private var loading = false
    private var refreshing = false
    private var fetching = false
    private var offline = false

    private data class ChipOption(val key: String, val label: String, val dotColorRes: Int?)

    private val sourceOptions = listOf(
        ChipOption("all", "전체", null),
        ChipOption("chosun", "조선", R.color.outlet_chosun),
        ChipOption("joongang", "중앙", R.color.outlet_joongang),
        ChipOption("donga", "동아", R.color.outlet_donga),
        ChipOption("khan", "경향", R.color.outlet_khan),
        ChipOption("hani", "한겨레", R.color.outlet_hani),
    )
    private val typeOptions = listOf(
        ChipOption("all", "전체", null),
        ChipOption("사설", "사설", null),
        ChipOption("칼럼", "칼럼", null),
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)

        // 에지 투 에지: 상태 표시줄·내비게이션 바·키보드 인셋만큼 안쪽 여백을 준다.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = maxOf(bars.bottom, ime.bottom),
            )
            insets
        }
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        repo = OpinionRepository(this)
        readStore = ReadStore(this)
        adapter = OpinionAdapter(
            readStore = readStore,
            onOpen = { item, pos -> onCardTap(item, pos) },
            onToggleRead = { item, pos -> onReadToggle(item, pos) },
            onMenu = { item, anchor -> showLinkMenu(item, anchor) },
        )

        binding.recycler.layoutManager = LinearLayoutManager(this)
        binding.recycler.adapter = adapter
        binding.recycler.itemAnimator = null

        binding.swipeRefresh.setColorSchemeColors(ContextCompat.getColor(this, R.color.key))
        binding.swipeRefresh.setProgressBackgroundColorSchemeColor(ContextCompat.getColor(this, R.color.card))
        binding.swipeRefresh.setOnRefreshListener { fetchData(manual = true) }

        binding.refreshButton.setOnClickListener {
            if (!fetching) fetchData(manual = true)
        }
        binding.infoButton.setOnClickListener { showInfo() }
        binding.searchInput.doAfterTextChanged { text ->
            query = text?.toString() ?: ""
            renderList()
        }
        binding.searchInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                hideKeyboard()
                true
            } else {
                false
            }
        }

        renderChips()
        renderStamp()
        loadInitial()
    }

    // ---------------------------------------------------------------------
    // 데이터 불러오기
    // ---------------------------------------------------------------------

    private fun loadInitial() {
        val cached = repo.loadCached()
        if (cached != null) {
            data = cached
            renderList()
        }
        loading = data == null
        renderStamp()
        renderList()
        fetchData(manual = false)
    }

    private fun fetchData(manual: Boolean) {
        if (fetching) return
        fetching = true
        if (manual) refreshing = true else loading = data == null
        binding.refreshButton.alpha = 0.45f
        renderStamp()

        lifecycleScope.launch {
            val fresh = withContext(Dispatchers.IO) {
                try {
                    repo.fetch()
                } catch (e: Exception) {
                    null
                }
            }
            fetching = false
            refreshing = false
            loading = false
            binding.refreshButton.alpha = 1f
            binding.swipeRefresh.isRefreshing = false

            if (fresh != null) {
                offline = false
                data = fresh
                renderStamp()
                renderList()
            } else {
                if (data == null) {
                    val cached = repo.loadCached()
                    if (cached != null) data = cached
                }
                offline = true
                renderStamp()
                renderList()
                if (manual) {
                    Toast.makeText(this@MainActivity, R.string.refresh_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // ---------------------------------------------------------------------
    // 필터 칩
    // ---------------------------------------------------------------------

    private fun renderChips() {
        binding.sourceChips.removeAllViews()
        sourceOptions.forEach { opt ->
            binding.sourceChips.addView(
                makeChip(opt, sourceFilter == opt.key) {
                    sourceFilter = opt.key
                    renderChips()
                    renderList()
                }
            )
        }
        binding.typeChips.removeAllViews()
        typeOptions.forEach { opt ->
            binding.typeChips.addView(
                makeChip(opt, typeFilter == opt.key) {
                    typeFilter = opt.key
                    renderChips()
                    renderList()
                }
            )
        }
    }

    private fun makeChip(option: ChipOption, selected: Boolean, onClick: () -> Unit): LinearLayout {
        val chip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            minimumHeight = dp(44)
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)
            ).apply { marginEnd = dp(8) }
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(22).toFloat()
                setColor(
                    ContextCompat.getColor(
                        this@MainActivity,
                        if (selected) R.color.key else R.color.fill,
                    )
                )
            }
            contentDescription = option.label
            setOnClickListener { onClick() }
        }
        if (option.dotColorRes != null) {
            val size = dp(8)
            val dot = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(7) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ContextCompat.getColor(this@MainActivity, option.dotColorRes))
                }
            }
            chip.addView(dot)
        }
        val label = TextView(this).apply {
            text = option.label
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (selected) R.color.on_key else R.color.text_primary,
                )
            )
            includeFontPadding = false
        }
        chip.addView(label)
        return chip
    }

    // ---------------------------------------------------------------------
    // 목록 그리기
    // ---------------------------------------------------------------------

    private val itemOrder = Comparator<Opinion> { a, b ->
        val da = a.publishedDate
        val db = b.publishedDate
        val dateCmp = when {
            da == db -> 0
            da.isEmpty() -> 1
            db.isEmpty() -> -1
            else -> db.compareTo(da) // 최신 날짜 우선
        }
        if (dateCmp != 0) dateCmp else a.rank.compareTo(b.rank)
    }

    private fun visibleItems(): List<Opinion> {
        val d = data ?: return emptyList()
        val q = query.trim().lowercase(Locale.ROOT)
        return d.items
            .asSequence()
            .filter { it.title.isNotEmpty() && it.url.startsWith("http") }
            .filter { sourceFilter == "all" || it.source == sourceFilter }
            .filter { typeFilter == "all" || it.type == typeFilter }
            .filter { q.isEmpty() || matches(it, q) }
            .sortedWith(itemOrder)
            .toList()
    }

    private fun matches(it: Opinion, q: String): Boolean {
        return it.title.lowercase(Locale.ROOT).contains(q) ||
            it.author.lowercase(Locale.ROOT).contains(q) ||
            it.sourceName.lowercase(Locale.ROOT).contains(q) ||
            it.sourceShort.lowercase(Locale.ROOT).contains(q)
    }

    private fun renderList() {
        val items = visibleItems()
        adapter.submit(items)
        binding.emptyView.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        binding.emptyView.text = when {
            data == null && (loading || fetching) -> getString(R.string.empty_loading)
            data == null -> getString(R.string.empty_no_data)
            else -> getString(R.string.empty_no_match)
        }
    }

    private fun renderStamp() {
        val d = data
        var warn = false
        val text = when {
            loading -> getString(R.string.stamp_loading)
            refreshing -> getString(R.string.stamp_refreshing)
            d == null -> getString(R.string.stamp_unknown)
            else -> {
                var t = formatStamp(d.updatedAt)
                if (d.outlets.any { it.status == "stale" || it.status == "error" }) {
                    warn = true
                    t += getString(R.string.stale_suffix)
                }
                if (offline) {
                    warn = true
                    t += getString(R.string.offline_suffix)
                }
                t
            }
        }
        binding.stamp.text = text
        binding.stamp.setTextColor(
            ContextCompat.getColor(this, if (warn) R.color.amber else R.color.text_quiet)
        )
    }

    private fun formatStamp(epochSec: Long): String {
        if (epochSec <= 0L) return getString(R.string.stamp_unknown)
        val dt = Instant.ofEpochSecond(epochSec).atZone(ZoneId.of("Asia/Seoul"))
        return String.format(
            Locale.KOREA, "%d월 %d일 %02d:%02d 기준", dt.monthValue, dt.dayOfMonth, dt.hour, dt.minute
        )
    }

    // ---------------------------------------------------------------------
    // 카드 동작
    // ---------------------------------------------------------------------

    private fun onCardTap(item: Opinion, position: Int) {
        if (!readStore.isRead(item.id)) {
            readStore.setRead(item.id, true)
            adapter.notifyItemChanged(position)
        }
        openExternal(item.url, customTab = true)
    }

    private fun onReadToggle(item: Opinion, position: Int) {
        readStore.setRead(item.id, !readStore.isRead(item.id))
        adapter.notifyItemChanged(position)
    }

    private fun showLinkMenu(item: Opinion, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, MENU_COPY, 0, R.string.menu_copy)
        popup.menu.add(0, MENU_SHARE, 1, R.string.menu_share)
        popup.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                MENU_COPY -> {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("원문 링크", item.url))
                    Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
                }
                MENU_SHARE -> {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, item.title)
                        putExtra(Intent.EXTRA_TEXT, item.url)
                    }
                    try {
                        startActivity(Intent.createChooser(send, getString(R.string.share_chooser_title)))
                    } catch (e: Exception) {
                        Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            true
        }
        popup.show()
    }

    /** Chrome Custom Tabs(인앱 브라우저)로 공식 원문 페이지를 연다. */
    private fun openExternal(url: String, customTab: Boolean) {
        val uri = Uri.parse(url)
        if (customTab) {
            try {
                CustomTabsIntent.Builder()
                    .setShowTitle(true)
                    .build()
                    .launchUrl(this, uri)
                return
            } catch (e: Exception) {
                // Chrome 계열 브라우저가 없으면 기본 브라우저로 연다.
            }
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showInfo() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.info_title)
            .setMessage(R.string.info_message)
            .setPositiveButton(R.string.privacy_policy) { _, _ ->
                openExternal(OpinionRepository.PRIVACY_URL, customTab = true)
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.searchInput.windowToken, 0)
        binding.searchInput.clearFocus()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object {
        private const val MENU_COPY = 1
        private const val MENU_SHARE = 2
    }
}
