package com.opinionranking.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.widget.AppCompatTextView
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var repo: OpinionRepository
    private lateinit var readStore: ReadStore
    private lateinit var bookmarkStore: BookmarkStore

    // 상태
    private var data: OpinionData? = null
    private var tab = TAB_POPULAR
    private var category = "politics"
    private var sourceFilter = "all"
    private var typeFilter = "all"
    private var query = ""
    private var outletDetail: String? = null
    private var savedMode = SAVED_BOOKMARKS
    private var loading = false
    private var refreshing = false
    private var fetching = false
    private var offline = false
    private var infoOverlay: View? = null

    // 글씨 크기 조절 (헤더 버튼 · 저장 탭 선택 줄 · 바텀시트)
    private lateinit var fontScalePills: LinearLayout
    private var fontScaleCurrent: TextView? = null
    private var textScaleOverlay: View? = null
    private val textScaleOptionViews = ArrayList<Pair<TextScale.Level, TextView>>()

    // 공통 뷰
    private lateinit var root: FrameLayout
    private lateinit var headerSubDot: View
    private lateinit var headerSub: TextView
    private lateinit var themeButton: ImageButton
    private lateinit var tabBar: LinearLayout
    private val tabIcons = ArrayList<ImageView>()
    private val tabLabels = ArrayList<TextView>()

    // 하단 배너 광고 (하단 탭 바로 위)
    private lateinit var bottomArea: LinearLayout
    private lateinit var bannerSlot: FrameLayout
    private lateinit var bannerAdContainer: FrameLayout
    private var bannerAdView: AdView? = null
    private var adExtraBottomPx = 0

    // 인앱 결제: 광고 제거 (remove_ads, 1회성 영구 · v1.2.6)
    private lateinit var billing: BillingManager
    private var adsRemoved = false
    private var removeAdsCard: LinearLayout? = null
    private var removeAdsBadge: TextView? = null
    private var removeAdsSub: TextView? = null
    private var removeAdsPriceBtn: TextView? = null
    private var removeAdsRestoreBtn: TextView? = null
    private var removeAdsPlayNote: TextView? = null
    private var removeAdsStatus: TextView? = null

    // 인기 탭
    private lateinit var popularContainer: LinearLayout
    private val catTabText = HashMap<String, TextView>()
    private val catTabIndicator = HashMap<String, View>()
    private lateinit var chipsRow: LinearLayout
    private lateinit var miniFilterRow: LinearLayout
    private lateinit var sectionTitle: TextView
    private lateinit var sectionSub: TextView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var popularRecycler: RecyclerView
    private lateinit var popularAdapter: PopularAdapter

    // 언론사 탭
    private lateinit var outletContainer: FrameLayout
    private lateinit var outletListPane: LinearLayout
    private lateinit var outletDetailPane: LinearLayout
    private lateinit var outletRecycler: RecyclerView
    private lateinit var outletAdapter: OutletAdapter
    private lateinit var outletDetailTitle: TextView
    private lateinit var outletDetailSub: TextView
    private lateinit var outletDetailRecycler: RecyclerView
    private lateinit var outletDetailAdapter: OutletDetailAdapter

    // 검색 탭
    private lateinit var searchContainer: LinearLayout
    private lateinit var searchInput: EditText
    private lateinit var searchCount: TextView
    private lateinit var searchRecycler: RecyclerView
    private lateinit var searchAdapter: FlatAdapter
    private lateinit var searchEmpty: TextView

    // 저장 탭
    private lateinit var savedContainer: LinearLayout
    private lateinit var savedSegmentRow: LinearLayout
    private lateinit var savedResetBtn: TextView
    private lateinit var savedRecycler: RecyclerView
    private lateinit var savedAdapter: FlatAdapter
    private lateinit var savedEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        repo = OpinionRepository(this)
        readStore = ReadStore(this)
        bookmarkStore = BookmarkStore(this)
        adsRemoved = AdFreeStore.isAdFree(this)
        billing = BillingManager(this, object : BillingManager.Listener {
            override fun onBillingStateChanged(state: BillingManager.State) {
                this@MainActivity.onBillingStateChanged(state)
            }
        })

        root = FrameLayout(this).apply { setBackgroundColor(col(R.color.ground)) }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))

        buildHeader(content)

        val tabsContainer = FrameLayout(this)
        content.addView(tabsContainer, LinearLayout.LayoutParams(MATCH, 0, 1f))
        buildPopularContainer(tabsContainer)
        buildOutletContainer(tabsContainer)
        buildSearchContainer(tabsContainer)
        buildSavedContainer(tabsContainer)
        buildBottomBar(root)

        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    textScaleOverlay != null -> closeTextScaleSheet()
                    infoOverlay != null -> closeInfo()
                    else -> {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            }
        })

        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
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
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNight()
            isAppearanceLightNavigationBars = !isNight()
        }

        savedInstanceState?.let { st ->
            tab = st.getInt("tab", TAB_POPULAR)
            category = st.getString("category", "politics") ?: "politics"
            sourceFilter = st.getString("source", "all") ?: "all"
            typeFilter = st.getString("type", "all") ?: "all"
            query = st.getString("query", "") ?: ""
            outletDetail = st.getString("outletDetail")
            savedMode = st.getString("savedMode", SAVED_BOOKMARKS) ?: SAVED_BOOKMARKS
            if (query.isNotEmpty()) searchInput.setText(query)
        }

        applyTabVisibility()
        updateTabBar()
        loadInitial()
        showCrashLogIfAny()
        setupBanner()
        if (billingEnabled()) billing.start()
    }

    /** 스토어용 빌드는 true, 광고 없는 개인용 빌드는 false로 두어 결제 UI를 분리한다. */
    private fun billingEnabled(): Boolean = resources.getBoolean(R.bool.billing_enabled)

    /** 최후 안전망: 지난 실행에서 처리되지 않은 예외가 있었다면 복사 가능한 기록으로 보여 준다. */
    private fun showCrashLogIfAny() {
        try {
            val log = CrashLog.take(this) ?: return
            val summary = log.lineSequence().take(16).joinToString("\n").take(1200)
            MaterialAlertDialogBuilder(this)
                .setTitle("지난 실행 오류 기록")
                .setMessage("앱이 지난번에 예기치 않게 종료됐어요.\n아래 내용을 복사해 보내 주시면 원인을 빨리 찾을 수 있어요.\n\n$summary")
                .setPositiveButton("오류 기록 복사") { _, _ ->
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("오류 기록", log))
                    Toast.makeText(this, "오류 기록을 복사했어요", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(R.string.close, null)
                .show()
        } catch (_: Throwable) {
            // 안전망 자체가 앱 시작을 막지 않게 한다.
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("tab", tab)
        outState.putString("category", category)
        outState.putString("source", sourceFilter)
        outState.putString("type", typeFilter)
        outState.putString("query", query)
        outState.putString("outletDetail", outletDetail)
        outState.putString("savedMode", savedMode)
    }

    // ---------------------------------------------------------------------
    // 하단 배너 광고 (Google AdMob)
    // ---------------------------------------------------------------------

    /**
     * 하단 탭 바로 위 슬롯에 AdMob 배너를 로드한다.
     * - 디버그 빌드: Google 공식 테스트 앱 ID(AndroidManifest) + 테스트 배너 단위 ID(debug 리소스).
     * - 릴리스 빌드: AdMob에서 발급받은 신문 집합소 앱 ID + banner_main 배너 단위 ID.
     * - Robolectric 테스트 환경에서는 광고 SDK를 부르지 않고, 초기화가 실패해도 앱 화면은 그대로 뜬다.
     */
    private fun setupBanner() {
        // 광고 제거를 구매했으면(오프라인 캐시 포함) 배너를 새로 불러오지 않는다.
        if (adsRemoved || AdFreeStore.isAdFree(this)) {
            adsRemoved = true
            bannerSlot.visibility = View.GONE
            applyAdBottomInset(0)
            return
        }
        if (isTestEnvironment()) return
        try {
            MobileAds.initialize(this) {}
            val widthDp = resources.configuration.screenWidthDp
            val adView = AdView(this).apply {
                adUnitId = getString(R.string.admob_banner_unit_id)
                setAdSize(
                    if (widthDp > 0) AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this@MainActivity, widthDp)
                    else AdSize.BANNER
                )
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        // 로드가 끝나는 사이에 광고 제거를 구매했을 수 있다 — 다시 보이지 않게 차단한다.
                        if (adsRemoved || AdFreeStore.isAdFree(this@MainActivity)) {
                            bannerSlot.visibility = View.GONE
                            applyAdBottomInset(0)
                            return
                        }
                        bannerSlot.visibility = View.VISIBLE
                        // 레이아웃이 끝난 뒤 실제 배너 높이만큼 목록 하단 여백을 늘린다.
                        bannerSlot.post { applyAdBottomInset(bannerSlot.height) }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        bannerSlot.visibility = View.GONE
                        applyAdBottomInset(0)
                    }
                }
            }
            bannerAdContainer.addView(
                adView,
                FrameLayout.LayoutParams(WRAP, WRAP).apply { gravity = Gravity.CENTER }
            )
            bannerAdView = adView
            adView.loadAd(AdRequest.Builder().build())
        } catch (_: Throwable) {
            // 광고 SDK 초기화 실패가 앱 화면을 막지 않게 한다.
            bannerSlot.visibility = View.GONE
        }
    }

    /** Robolectric 같은 테스트 환경인지 — 테스트에서는 광고 SDK를 초기화하지 않는다. */
    private fun isTestEnvironment(): Boolean =
        Build.FINGERPRINT.contains("robolectric", ignoreCase = true) ||
            Build.MODEL.contains("robolectric", ignoreCase = true)

    /**
     * 배너가 보이는 동안 그 높이만큼 각 목록의 하단 여백을 늘려, 마지막 카드가 배너·하단 탭에
     * 가리지 않게 한다. 배너가 숨겨지면(로드 실패) 늘린 만큼 정확히 되돌린다.
     */
    private fun applyAdBottomInset(extraPx: Int) {
        val delta = extraPx - adExtraBottomPx
        if (delta == 0) return
        adExtraBottomPx = extraPx
        val lists = listOf(popularRecycler, outletRecycler, outletDetailRecycler, searchRecycler, savedRecycler)
        for (rv in lists) {
            rv.setPadding(rv.paddingLeft, rv.paddingTop, rv.paddingRight, rv.paddingBottom + delta)
        }
        savedContainer.setPadding(
            savedContainer.paddingLeft,
            savedContainer.paddingTop,
            savedContainer.paddingRight,
            savedContainer.paddingBottom + delta
        )
    }

    override fun onResume() {
        super.onResume()
        bannerAdView?.resume()
        // 앱으로 돌아올 때마다 Play 구매 내역을 다시 확인해 기기 변경·재설치 구매를 자동 복원한다.
        if (::billing.isInitialized && billingEnabled()) billing.onResume()
    }

    override fun onPause() {
        bannerAdView?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        bannerAdView?.destroy()
        bannerAdView = null
        if (::billing.isInitialized) billing.destroy()
        super.onDestroy()
    }

    // ---------------------------------------------------------------------
    // 인앱 결제: 광고 제거 (remove_ads)
    // ---------------------------------------------------------------------

    /** BillingManager 상태가 바뀔 때마다 호출 — 구매 즉시 배너를 숨기고 정보 화면의 결제 카드를 갱신한다. */
    private fun onBillingStateChanged(state: BillingManager.State) {
        if (state.adFree && !adsRemoved) {
            hideBannerForAdFree()
        } else if (!state.adFree && adsRemoved) {
            // 환불·취소로 Play 구매 내역이 사라진 것이 확인된 경우 — 광고를 다시 불러온다.
            adsRemoved = false
            if (bannerAdView == null) setupBanner()
        }
        renderRemoveAdsCard()
        if (state.status == BillingManager.Status.PURCHASED) {
            Toast.makeText(this, R.string.remove_ads_status_purchased, Toast.LENGTH_SHORT).show()
        }
    }

    /** 광고 제거 구매가 확인되면 배너 영역을 즉시 숨기고 다시 로드되지 않게 막는다. */
    private fun hideBannerForAdFree() {
        adsRemoved = true
        bannerSlot.visibility = View.GONE
        applyAdBottomInset(0)
        val ad = bannerAdView
        if (ad != null) {
            try {
                bannerAdContainer.removeView(ad)
                ad.destroy()
            } catch (_: Throwable) {
                // 이미 해제된 AdView 정리는 실패해도 화면을 막지 않는다.
            }
        }
        bannerAdView = null
    }

    /** 정보 화면의 '광고 제거' 카드 — 구매 전에는 가격 버튼+구매 복원, 구매 후에는 완료 배지. */
    private fun buildRemoveAdsCard(parent: LinearLayout) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.card), 22f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        }
        parent.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply { bottomMargin = dp(12f) })
        removeAdsCard = card

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        card.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP))
        titleRow.addView(
            styledText(getString(R.string.remove_ads_title), 19f, col(R.color.text_primary), true).apply {
                letterSpacing = -0.04f
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            }
        )
        val badge = styledText(getString(R.string.remove_ads_done_badge), 12.5f, col(R.color.blue), true, scale = false).apply {
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
            background = rounded(col(R.color.blue_soft), 14f)
            visibility = View.GONE
        }
        titleRow.addView(badge)
        removeAdsBadge = badge

        val sub = styledText("", 13f, col(R.color.text_secondary), false).apply {
            setPadding(0, dp(6f), 0, dp(14f))
            setLineSpacing(dp(2f).toFloat(), 1f)
        }
        card.addView(sub)
        removeAdsSub = sub

        val priceBtn = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(col(R.color.on_key))
            typeface = boldTypeface()
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(50f))
            background = rippleBg(col(R.color.blue), 16f, col(R.color.ripple))
            isClickable = true
            setOnClickListener {
                if (::billing.isInitialized) billing.buy(this@MainActivity)
            }
        }
        card.addView(priceBtn)
        removeAdsPriceBtn = priceBtn

        val restoreBtn = TextView(this).apply {
            text = getString(R.string.remove_ads_restore)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(col(R.color.text_primary))
            typeface = boldTypeface()
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(44f)).apply { topMargin = dp(8f) }
            background = rippleBg(col(R.color.fill), 14f, col(R.color.ripple))
            isClickable = true
            setOnClickListener {
                if (::billing.isInitialized) billing.restore()
            }
        }
        card.addView(restoreBtn)
        removeAdsRestoreBtn = restoreBtn

        val note = styledText(getString(R.string.remove_ads_play_note), 11.5f, col(R.color.text_muted), false).apply {
            setPadding(0, dp(10f), 0, 0)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(note)
        removeAdsPlayNote = note

        val status = styledText("", 12.5f, col(R.color.blue), true).apply {
            setPadding(0, dp(8f), 0, 0)
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
        }
        card.addView(status)
        removeAdsStatus = status

        renderRemoveAdsCard()
    }

    private fun renderRemoveAdsCard() {
        val card = removeAdsCard ?: return
        if (!billingEnabled() || !::billing.isInitialized) {
            card.visibility = View.GONE
            return
        }
        val st = billing.state
        val price = st.priceText.ifBlank { AdFreeStore.DEFAULT_PRICE }
        removeAdsBadge?.visibility = if (st.adFree) View.VISIBLE else View.GONE
        removeAdsSub?.text = getString(if (st.adFree) R.string.remove_ads_done_sub else R.string.remove_ads_sub)
        removeAdsPriceBtn?.apply {
            visibility = if (st.adFree) View.GONE else View.VISIBLE
            text = getString(R.string.remove_ads_button, price)
            val enabled = st.status != BillingManager.Status.PURCHASING
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.6f
        }
        removeAdsRestoreBtn?.apply {
            val enabled = st.status != BillingManager.Status.PURCHASING && st.status != BillingManager.Status.CONNECTING
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.6f
        }
        val msg = removeAdsStatusMessage(st)
        removeAdsStatus?.apply {
            visibility = if (msg == null) View.GONE else View.VISIBLE
            text = msg ?: ""
            setTextColor(col(when (st.status) {
                BillingManager.Status.PURCHASED,
                BillingManager.Status.RESTORED,
                BillingManager.Status.CONNECTED -> R.color.blue
                BillingManager.Status.CANCELED,
                BillingManager.Status.RESTORE_EMPTY -> R.color.text_secondary
                else -> R.color.amber
            }))
        }
    }

    private fun removeAdsStatusMessage(st: BillingManager.State): String? = when (st.status) {
        BillingManager.Status.IDLE -> null
        BillingManager.Status.CONNECTING -> getString(R.string.remove_ads_status_connecting)
        BillingManager.Status.CONNECTED -> getString(R.string.remove_ads_status_connected)
        BillingManager.Status.UNAVAILABLE -> getString(R.string.remove_ads_status_unavailable)
        BillingManager.Status.PRODUCT_UNAVAILABLE -> getString(R.string.remove_ads_status_product_unavailable)
        BillingManager.Status.PURCHASING -> getString(R.string.remove_ads_status_purchasing)
        BillingManager.Status.PENDING -> getString(R.string.remove_ads_status_pending)
        BillingManager.Status.PURCHASED -> getString(R.string.remove_ads_status_purchased)
        BillingManager.Status.RESTORED -> getString(R.string.remove_ads_status_restored)
        BillingManager.Status.RESTORE_EMPTY -> getString(R.string.remove_ads_status_restore_empty)
        BillingManager.Status.CANCELED -> getString(R.string.remove_ads_status_canceled)
        BillingManager.Status.FAILED -> getString(R.string.remove_ads_status_failed)
        BillingManager.Status.ALREADY_OWNED -> getString(R.string.remove_ads_status_already_owned)
    }

    // ---------------------------------------------------------------------
    // UI 구성 (밝고 둥근 카드 스타일)
    // ---------------------------------------------------------------------

    private fun buildHeader(parent: LinearLayout) {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(4f), dp(20f), 0)
        }
        parent.addView(header, LinearLayout.LayoutParams(MATCH, WRAP))

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(titleRow)

        val title = styledText("신문 집합소", 23f, col(R.color.text_primary), true, scale = false).apply {
            letterSpacing = -0.045f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        titleRow.addView(title)

        // 글씨 크기 조절 버튼 — '가+' (v1.2.5부터). 탭하면 5단계 프리셋 바텀시트가 열린다.
        // 내용 너비만큼 늘어나되 최소 40dp 터치 영역을 지키고, 옆 아이콘과 겹치지 않게 한 줄로 둔다.
        val textSizeBtn = TextView(this).apply {
            text = "가+"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = boldTypeface()
            setTextColor(col(R.color.text_secondary))
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = 0f
            maxLines = 1
            setPadding(dp(6f), 0, dp(6f), 0)
            minWidth = dp(40f)
            background = rippleBg(0x00000000, 20f, col(R.color.ripple))
            contentDescription = getString(R.string.text_size_open)
            layoutParams = LinearLayout.LayoutParams(WRAP, dp(40f))
            setOnClickListener { showTextScaleSheet() }
        }
        titleRow.addView(textSizeBtn)

        val searchBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_search_outline)
            setColorFilter(col(R.color.text_secondary))
            background = rippleBg(0x00000000, 20f, col(R.color.ripple))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.open_search)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
            setOnClickListener { selectTab(TAB_SEARCH) }
        }
        titleRow.addView(searchBtn)

        val infoBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_info)
            setColorFilter(col(R.color.text_secondary))
            background = rippleBg(0x00000000, 20f, col(R.color.ripple))
            setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.contact_open)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
            setOnClickListener { showInfo() }
        }
        titleRow.addView(infoBtn)

        themeButton = ImageButton(this).apply {
            setColorFilter(col(R.color.text_secondary))
            background = rippleBg(0x00000000, 20f, col(R.color.ripple))
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = getString(R.string.theme_toggle)
            layoutParams = LinearLayout.LayoutParams(dp(40f), dp(40f))
            setOnClickListener { toggleTheme() }
        }
        titleRow.addView(themeButton)

        val subRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(2f) }
        }
        headerSubDot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(5f), dp(5f)).apply { marginEnd = dp(6f) }
        }
        subRow.addView(headerSubDot)
        headerSub = styledText("", 12f, col(R.color.text_secondary), false).apply {
            letterSpacing = -0.01f
        }
        subRow.addView(headerSub)
        header.addView(subRow)
    }

    private fun buildPopularContainer(parent: FrameLayout) {
        popularContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        parent.addView(popularContainer, FrameLayout.LayoutParams(MATCH, MATCH))

        val tabsWrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(6f), dp(20f), 0)
        }
        popularContainer.addView(tabsWrap, LinearLayout.LayoutParams(MATCH, WRAP))

        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(42f))
        }
        tabsWrap.addView(catRow)

        for (cat in OpinionParser.DEFAULT_CATEGORIES) {
            val tabView = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
            }
            // 카테고리 탭 글씨 — 배율을 곱하되 탭 너비를 넘으면 자동으로 줄여 잘림을 막는다.
            val tv = AppCompatTextView(this).apply {
                text = cat.name
                setTextColor(col(R.color.text_muted))
                typeface = mediumTypeface()
                gravity = Gravity.CENTER
                maxLines = 1
                letterSpacing = -0.03f
                layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
            }
            val indicator = View(this).apply {
                layoutParams = LinearLayout.LayoutParams(MATCH, dp(3f)).apply {
                    marginStart = dp(4f)
                    marginEnd = dp(4f)
                }
                background = rounded(col(R.color.blue), 3f)
                visibility = View.INVISIBLE
            }
            tabView.addView(tv)
            tabView.addView(indicator)
            tabView.setOnClickListener {
                if (category != cat.key) {
                    category = cat.key
                    typeFilter = "all"
                    renderPopular()
                }
            }
            catRow.addView(tabView)
            catTabText[cat.key] = tv
            catTabIndicator[cat.key] = indicator
        }
        updateCatTabSizes()

        val divider = View(this).apply { setBackgroundColor(col(R.color.divider)) }
        tabsWrap.addView(divider, LinearLayout.LayoutParams(MATCH, dp(1f)))

        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(dp(20f), dp(10f), dp(20f), 0)
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
        }
        chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chipScroll.addView(chipsRow, FrameLayout.LayoutParams(WRAP, WRAP))
        popularContainer.addView(chipScroll)

        miniFilterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(8f), dp(20f), 0)
            visibility = View.GONE
        }
        popularContainer.addView(miniFilterRow, LinearLayout.LayoutParams(MATCH, WRAP))

        val secRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), 0)
        }
        popularContainer.addView(secRow)

        sectionTitle = styledText("", 16f, col(R.color.text_primary), true).apply {
            letterSpacing = -0.04f
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        secRow.addView(sectionTitle)
        sectionSub = styledText("", 11.5f, col(R.color.text_muted), false).apply { letterSpacing = -0.01f }
        secRow.addView(sectionSub)

        swipeRefresh = SwipeRefreshLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
            setColorSchemeColors(col(R.color.blue))
            setProgressBackgroundColorSchemeColor(col(R.color.card))
            setOnRefreshListener { fetchData(manual = true) }
        }
        popularRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            setPadding(dp(16f), dp(6f), dp(16f), dp(110f))
        }
        swipeRefresh.addView(popularRecycler, FrameLayout.LayoutParams(MATCH, MATCH))
        popularContainer.addView(swipeRefresh)

        popularAdapter = PopularAdapter(
            readStore = readStore,
            bookmarkStore = bookmarkStore,
            onOpen = { onOpenItem(it) },
            onBookmark = { onToggleBookmark(it) },
            onLongPress = { item, anchor -> showLinkMenu(item, anchor) },
            onInfo = { showInfo() },
        )
        popularRecycler.adapter = popularAdapter
    }

    private fun buildOutletContainer(parent: FrameLayout) {
        outletContainer = FrameLayout(this)
        parent.addView(outletContainer, FrameLayout.LayoutParams(MATCH, MATCH))

        outletListPane = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outletContainer.addView(outletListPane, FrameLayout.LayoutParams(MATCH, MATCH))

        val head = styledText("언론사별 5대 분야", 19f, col(R.color.text_primary), true).apply {
            letterSpacing = -0.04f
            setPadding(dp(20f), dp(14f), dp(20f), 0)
        }
        outletListPane.addView(head)
        val headSub = styledText(
            "신문사를 누르면 정치·경제·사회·문화예술·칼럼 상위 20을 모아 봅니다",
            12.5f, col(R.color.text_secondary), false,
        ).apply { setPadding(dp(20f), dp(4f), dp(20f), dp(10f)) }
        outletListPane.addView(headSub)

        outletRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(16f), dp(4f), dp(16f), dp(110f))
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        }
        outletListPane.addView(outletRecycler)
        outletAdapter = OutletAdapter(OpinionParser.DEFAULT_CATEGORIES) { outlet ->
            outletDetail = outlet.key
            renderOutlet()
        }
        outletRecycler.adapter = outletAdapter

        outletDetailPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        outletContainer.addView(outletDetailPane, FrameLayout.LayoutParams(MATCH, MATCH))

        val detailHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(8f), dp(20f), dp(4f))
        }
        outletDetailPane.addView(detailHead)

        val back = TextView(this).apply {
            text = "‹"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            setTextColor(col(R.color.text_primary))
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
            isClickable = true
            background = rippleBg(0x00000000, 22f, col(R.color.ripple))
            contentDescription = "뒤로"
            setOnClickListener {
                outletDetail = null
                renderOutlet()
            }
        }
        detailHead.addView(back)

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        outletDetailTitle = styledText("", 20f, col(R.color.text_primary), true).apply { letterSpacing = -0.04f }
        outletDetailSub = styledText("", 12f, col(R.color.text_muted), false)
        titleCol.addView(outletDetailTitle)
        titleCol.addView(outletDetailSub)
        detailHead.addView(titleCol)

        outletDetailRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(16f), dp(0f), dp(16f), dp(110f))
            layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f)
        }
        outletDetailPane.addView(outletDetailRecycler)
        outletDetailAdapter = OutletDetailAdapter(
            readStore = readStore,
            bookmarkStore = bookmarkStore,
            onOpen = { onOpenItem(it) },
            onBookmark = { onToggleBookmark(it) },
            onLongPress = { item, anchor -> showLinkMenu(item, anchor) },
        )
        outletDetailRecycler.adapter = outletDetailAdapter
    }

    private fun buildSearchContainer(parent: FrameLayout) {
        searchContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        parent.addView(searchContainer, FrameLayout.LayoutParams(MATCH, MATCH))

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(col(R.color.card), 16f)
            setPadding(dp(14f), 0, dp(14f), 0)
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(48f)).apply {
                setMargins(dp(20f), dp(8f), dp(20f), 0)
            }
        }
        searchContainer.addView(box)

        val sIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_search_outline)
            setColorFilter(col(R.color.text_muted))
            layoutParams = LinearLayout.LayoutParams(dp(20f), dp(20f))
        }
        box.addView(sIcon)

        searchInput = EditText(this).apply {
            hint = getString(R.string.search_hint)
            setHintTextColor(col(R.color.text_faint))
            setTextColor(col(R.color.text_primary))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = null
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            inputType = InputType.TYPE_CLASS_TEXT
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            includeFontPadding = false
            setPadding(dp(8f), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    hideKeyboard()
                    true
                } else false
            }
            doAfterTextChanged { text ->
                query = text?.toString() ?: ""
                if (tab == TAB_SEARCH) renderSearch()
            }
        }
        box.addView(searchInput)

        searchCount = styledText("", 12f, col(R.color.text_secondary), false).apply {
            setPadding(dp(20f), dp(10f), dp(20f), dp(4f))
        }
        searchContainer.addView(searchCount)

        val frame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f) }
        searchContainer.addView(frame)

        searchRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(16f), dp(4f), dp(16f), dp(110f))
        }
        frame.addView(searchRecycler, FrameLayout.LayoutParams(MATCH, MATCH))

        searchEmpty = styledText("", 14f, col(R.color.text_muted), false).apply {
            gravity = Gravity.CENTER
            setPadding(dp(24f), dp(30f), dp(24f), dp(30f))
        }
        frame.addView(searchEmpty, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.CENTER })

        searchAdapter = FlatAdapter(
            readStore = readStore,
            bookmarkStore = bookmarkStore,
            onOpen = { onOpenItem(it) },
            onBookmark = { onToggleBookmark(it) },
            onLongPress = { item, anchor -> showLinkMenu(item, anchor) },
        )
        searchRecycler.adapter = searchAdapter
    }

    private fun buildSavedContainer(parent: FrameLayout) {
        savedContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(0, 0, 0, dp(74f))
        }
        parent.addView(savedContainer, FrameLayout.LayoutParams(MATCH, MATCH))

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20f), dp(12f), dp(20f), dp(4f))
        }
        savedContainer.addView(topRow)

        // 글씨가 커져도 잘리지 않게 가로 스크롤 안에 둔다.
        val segScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        savedSegmentRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        segScroll.addView(savedSegmentRow, FrameLayout.LayoutParams(WRAP, WRAP))
        topRow.addView(segScroll)

        savedResetBtn = styledText("읽음 기록 지우기", 12.5f, col(R.color.blue), true).apply {
            setPadding(dp(10f), dp(8f), dp(4f), dp(8f))
            isClickable = true
            setOnClickListener { confirmClearRead() }
        }
        topRow.addView(savedResetBtn)

        val frame = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(MATCH, 0, 1f) }
        savedContainer.addView(frame)

        savedRecycler = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            itemAnimator = null
            clipToPadding = false
            setPadding(dp(16f), dp(4f), dp(16f), dp(8f))
        }
        frame.addView(savedRecycler, FrameLayout.LayoutParams(MATCH, MATCH))

        savedEmpty = styledText("", 14f, col(R.color.text_muted), false).apply {
            gravity = Gravity.CENTER
            setPadding(dp(28f), dp(30f), dp(28f), dp(30f))
        }
        frame.addView(savedEmpty, FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.CENTER })

        savedAdapter = FlatAdapter(
            readStore = readStore,
            bookmarkStore = bookmarkStore,
            onOpen = { onOpenItem(it) },
            onBookmark = { onToggleBookmark(it) },
            onLongPress = { item, anchor -> showLinkMenu(item, anchor) },
        )
        savedRecycler.adapter = savedAdapter

        // --- 글씨 크기 선택 줄 (저장 탭 하단) ---
        val fontCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.card), 18f)
            setPadding(dp(14f), dp(8f), dp(14f), dp(10f))
        }
        savedContainer.addView(fontCard, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(dp(16f), dp(4f), dp(16f), dp(4f))
        })
        val fontHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            background = rippleBg(0x00000000, 12f, col(R.color.ripple))
            setOnClickListener { showTextScaleSheet() }
        }
        fontCard.addView(fontHead, LinearLayout.LayoutParams(MATCH, WRAP))
        fontHead.addView(
            styledText(getString(R.string.text_size), 12.5f, col(R.color.text_primary), true).apply {
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            }
        )
        fontScaleCurrent = styledText("", 12f, col(R.color.blue), true).apply {
            setPadding(dp(8f), dp(6f), dp(2f), dp(6f))
        }
        fontHead.addView(fontScaleCurrent)

        val fontScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6f) }
        }
        fontCard.addView(fontScroll)
        fontScalePills = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fontScroll.addView(fontScalePills, FrameLayout.LayoutParams(WRAP, WRAP))
        // 저장 탭이 처음 배치되거나 칩 너비가 바뀔 때 지금 고른 칩이 보이도록 다시 맞춘다.
        val resyncPills = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scrollSelectedFontPillIntoView() }
        fontScroll.addOnLayoutChangeListener(resyncPills)
        fontScalePills.addOnLayoutChangeListener(resyncPills)
        updateFontScaleRow()

        val infoFoot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20f), dp(4f), dp(20f), dp(4f))
        }
        savedContainer.addView(infoFoot)
        val notice = styledText(getString(R.string.footer_notice), 11f, col(R.color.text_muted), false).apply {
            gravity = Gravity.CENTER
            setLineSpacing(dp(2f).toFloat(), 1f)
        }
        infoFoot.addView(notice)
        val infoLink = styledText(getString(R.string.contact_footer_link), 12.5f, col(R.color.blue), true).apply {
            setPadding(dp(8f), dp(8f), dp(8f), dp(2f))
            isClickable = true
            setOnClickListener { showInfo() }
        }
        infoFoot.addView(infoLink)
    }

    /**
     * 하단 고정 영역: [배너 광고 슬롯] + [하단 탭]. 배너는 하단 탭 바로 위에 놓인다.
     * 광고를 받아 오기 전이나 실패하면 슬롯을 GONE으로 둬서 기존 화면 배치(떠 있는 하단 탭)가 그대로 유지된다.
     */
    private fun buildBottomBar(parent: FrameLayout) {
        bottomArea = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        parent.addView(
            bottomArea,
            FrameLayout.LayoutParams(MATCH, WRAP).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
        )

        bannerSlot = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(col(R.color.card))
        }
        bottomArea.addView(bannerSlot, LinearLayout.LayoutParams(MATCH, WRAP))

        // 얇은 상단 구분선 — 배너와 기사 목록을 시각적으로 분리한다.
        val topLine = View(this).apply { setBackgroundColor(col(R.color.divider)) }
        bannerSlot.addView(topLine, FrameLayout.LayoutParams(MATCH, dp(1f)))

        // AdView가 들어갈 자리. 미세한 상·하 여백만 두고 가운데 정렬한다.
        bannerAdContainer = FrameLayout(this).apply {
            setPadding(0, dp(4f), 0, dp(2f))
        }
        bannerSlot.addView(
            bannerAdContainer,
            FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(1f) }
        )

        buildTabBar(bottomArea)
    }

    private fun buildTabBar(parent: LinearLayout) {
        tabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(col(R.color.card), 21f)
            elevation = dp(10f).toFloat()
            clipToOutline = true
            setPadding(dp(6f), 0, dp(6f), 0)
        }
        val lp = LinearLayout.LayoutParams(MATCH, dp(60f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            // 위 6dp: 배너가 보일 때 배너와 떠 있는 탭 사이 간격. 아래 12dp: 기존과 같은 위치.
            setMargins(dp(16f), dp(6f), dp(16f), dp(12f))
        }
        parent.addView(tabBar, lp)

        val defs = listOf(
            R.drawable.ic_trend to R.string.tab_popular,
            R.drawable.ic_bank to R.string.tab_outlet,
            R.drawable.ic_search_outline to R.string.tab_search,
            R.drawable.ic_bookmark to R.string.tab_saved,
        )
        for ((i, def) in defs.withIndex()) {
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                isClickable = true
                layoutParams = LinearLayout.LayoutParams(0, MATCH, 1f)
                background = rippleBg(0x00000000, 21f, col(R.color.ripple))
                setOnClickListener { selectTab(i) }
            }
            val icon = ImageView(this).apply {
                setImageResource(def.first)
                layoutParams = LinearLayout.LayoutParams(dp(23f), dp(23f))
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            val label = styledText(getString(def.second), 10.5f, col(R.color.text_muted), true).apply {
                letterSpacing = -0.02f
                layoutParams = LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = dp(2f) }
            }
            item.addView(icon)
            item.addView(label)
            tabBar.addView(item)
            tabIcons.add(icon)
            tabLabels.add(label)
        }
    }

    // ---------------------------------------------------------------------
    // 탭·헤더 상태
    // ---------------------------------------------------------------------

    private fun selectTab(t: Int) {
        tab = t
        if (t != TAB_SEARCH) hideKeyboard()
        applyTabVisibility()
        updateTabBar()
        when (t) {
            TAB_POPULAR -> renderPopular()
            TAB_OUTLET -> renderOutlet()
            TAB_SEARCH -> {
                renderSearch()
                searchInput.post {
                    searchInput.requestFocus()
                    showKeyboard()
                }
            }
            TAB_SAVED -> renderSaved()
        }
    }

    private fun applyTabVisibility() {
        popularContainer.visibility = if (tab == TAB_POPULAR) View.VISIBLE else View.GONE
        outletContainer.visibility = if (tab == TAB_OUTLET) View.VISIBLE else View.GONE
        searchContainer.visibility = if (tab == TAB_SEARCH) View.VISIBLE else View.GONE
        savedContainer.visibility = if (tab == TAB_SAVED) View.VISIBLE else View.GONE
    }

    private fun updateTabBar() {
        for (i in tabIcons.indices) {
            val selected = i == tab
            val color = col(if (selected) R.color.blue else R.color.text_muted)
            tabIcons[i].setColorFilter(color)
            tabLabels[i].setTextColor(color)
            if (i == TAB_SAVED) {
                tabIcons[i].setImageResource(if (selected) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark)
            }
        }
    }

    private fun renderHeader() {
        val d = data
        var warn = false
        val text: String = when {
            loading -> getString(R.string.stamp_loading)
            refreshing -> getString(R.string.stamp_refreshing)
            d == null -> getString(R.string.stamp_unknown)
            else -> {
                var t = formatHourMin(d.updatedAt) + " 업데이트 · ${d.items.size}건"
                if (d.outlets.any { it.status != "ok" }) {
                    warn = true
                    t += " · 일부 지연"
                }
                if (offline) {
                    warn = true
                    t += " · 오프라인"
                }
                t
            }
        }
        headerSub.text = text
        headerSub.setTextColor(col(if (warn) R.color.amber else R.color.text_secondary))
        headerSubDot.background = circle(col(if (warn) R.color.amber else R.color.blue))
        updateThemeIcon()
    }

    private fun updateThemeIcon() {
        themeButton.setImageResource(if (isNight()) R.drawable.ic_sun else R.drawable.ic_moon)
        themeButton.setColorFilter(col(R.color.text_secondary))
    }

    private fun formatHourMin(epochSec: Long): String {
        if (epochSec <= 0L) return "--:--"
        val dt = Instant.ofEpochSecond(epochSec).atZone(ZoneId.of("Asia/Seoul"))
        return String.format(Locale.KOREA, "%02d:%02d", dt.hour, dt.minute)
    }

    private fun isNight(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun toggleTheme() {
        if (isNight()) {
            ThemePrefs.setMode(this, "light")
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        } else {
            ThemePrefs.setMode(this, "dark")
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES)
        }
    }

    // ---------------------------------------------------------------------
    // 데이터 불러오기
    // ---------------------------------------------------------------------

    private fun loadInitial() {
        val cached = repo.loadCached()
        if (cached != null) data = cached
        loading = data == null
        renderHeader()
        refreshCurrentTab()
        fetchData(manual = false)
    }

    private fun fetchData(manual: Boolean) {
        if (fetching) return
        fetching = true
        if (manual) refreshing = true else loading = data == null
        renderHeader()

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
            swipeRefresh.isRefreshing = false

            if (fresh != null) {
                offline = false
                data = fresh
            } else {
                if (data == null) {
                    val cached = repo.loadCached()
                    if (cached != null) data = cached
                }
                offline = true
                if (manual) {
                    Toast.makeText(this@MainActivity, R.string.refresh_failed, Toast.LENGTH_SHORT).show()
                }
            }
            renderHeader()
            refreshCurrentTab()
        }
    }

    private fun refreshCurrentTab() {
        when (tab) {
            TAB_POPULAR -> renderPopular()
            TAB_OUTLET -> renderOutlet()
            TAB_SEARCH -> renderSearch()
            TAB_SAVED -> renderSaved()
        }
    }

    // ---------------------------------------------------------------------
    // 인기 탭
    // ---------------------------------------------------------------------

    private fun categoryName(key: String): String =
        (data?.categories ?: OpinionParser.DEFAULT_CATEGORIES).firstOrNull { it.key == key }?.name ?: key

    private fun outletFullName(key: String): String =
        data?.outlets?.firstOrNull { it.key == key }?.name ?: when (key) {
            "chosun" -> "조선일보"
            "joongang" -> "중앙일보"
            "donga" -> "동아일보"
            "khan" -> "경향신문"
            "hani" -> "한겨레"
            else -> key
        }

    private fun outletShortName(key: String): String =
        data?.outlets?.firstOrNull { it.key == key }?.short ?: when (key) {
            "chosun" -> "조선"
            "joongang" -> "중앙"
            "donga" -> "동아"
            "khan" -> "경향"
            "hani" -> "한겨레"
            else -> key
        }

    private fun makePill(
        text: String,
        selected: Boolean,
        sizeSp: Float,
        heightDp: Int,
        onClick: () -> Unit,
    ): TextView {
        val bg = col(if (selected) R.color.chip_selected_bg else R.color.chip_bg)
        return TextView(this).apply {
            this.text = text
            scaledSp(sizeSp)
            setTextColor(col(if (selected) R.color.chip_selected_text else R.color.chip_text))
            typeface = if (selected) boldTypeface() else mediumTypeface()
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = -0.03f
            setPadding(dp(14f), 0, dp(14f), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP, dp(heightDp.toFloat())).apply {
                marginEnd = dp(6f)
            }
            background = rippleBg(bg, heightDp / 2f, col(R.color.ripple))
            isClickable = true
            setOnClickListener { onClick() }
        }
    }

    private fun renderPopular() {
        for (cat in OpinionParser.DEFAULT_CATEGORIES) {
            val selected = cat.key == category
            catTabText[cat.key]?.apply {
                setTextColor(col(if (selected) R.color.text_primary else R.color.text_muted))
                typeface = if (selected) boldTypeface() else mediumTypeface()
            }
            catTabIndicator[cat.key]?.visibility = if (selected) View.VISIBLE else View.INVISIBLE
        }

        // 신문사 필터 칩
        chipsRow.removeAllViews()
        val opts = ArrayList<Pair<String, String>>()
        opts.add("all" to "전체")
        for (k in OpinionParser.OUTLET_ORDER) {
            if (data?.outlets?.any { it.key == k } == false) continue
            opts.add(k to outletShortName(k))
        }
        for ((key, label) in opts) {
            chipsRow.addView(makePill(label, sourceFilter == key, 12.5f, 34) {
                sourceFilter = key
                renderPopular()
            })
        }

        // 칼럼 탭 보조 필터 (전체/사설/칼럼)
        miniFilterRow.removeAllViews()
        if (category == "column") {
            miniFilterRow.visibility = View.VISIBLE
            miniFilterRow.addView(
                styledText("구분", 12f, col(R.color.text_muted), false).apply {
                    setPadding(0, 0, dp(8f), 0)
                }
            )
            for ((key, label) in listOf("all" to "전체", "사설" to "사설", "칼럼" to "칼럼")) {
                miniFilterRow.addView(makePill(label, typeFilter == key, 11.5f, 30) {
                    typeFilter = key
                    renderPopular()
                })
            }
        } else {
            miniFilterRow.visibility = View.GONE
        }

        // 섹션 헤더
        val catName = categoryName(category)
        sectionTitle.text = SpannableStringBuilder().apply {
            append(catName)
            setSpan(
                ForegroundColorSpan(col(R.color.blue)),
                0, catName.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            append(" · 조회 상위 20")
        }
        sectionSub.text = if (sourceFilter == "all") "5개 신문사 인기순" else "${outletFullName(sourceFilter)} 인기순"

        val items = popularItems()
        val rows = ArrayList<PopularRow>()
        if (items.isEmpty()) {
            val msg = when {
                data == null && (loading || fetching) -> getString(R.string.empty_loading)
                data == null -> getString(R.string.empty_no_data)
                sourceFilter != "all" -> "이 신문사의 ${catName} 기사가 없어요."
                else -> getString(R.string.empty_no_match)
            }
            rows.add(PopularRow.Notice(msg))
        } else {
            rows.add(PopularRow.Hero(items[0]))
            for (i in 1 until items.size) rows.add(PopularRow.Card(items[i], i + 1))
        }
        rows.add(PopularRow.Footer)
        popularAdapter.submit(rows)
    }

    private fun popularItems(): List<Opinion> {
        val d = data ?: return emptyList()
        val pool = d.items.asSequence()
            .filter { it.category == category }
            .filter { sourceFilter == "all" || it.source == sourceFilter }
            .filter { category != "column" || typeFilter == "all" || it.type == typeFilter }
            .toList()
        if (sourceFilter != "all") return pool.sortedBy { it.rank }.take(TOP_N)

        // 전체: 1위 5곳 → 2위 5곳 … 라운드로빈으로 고르게 섞는다.
        val bySource = pool.groupBy { it.source }
        val out = ArrayList<Opinion>()
        for (r in 1..TOP_N) {
            for (s in OpinionParser.OUTLET_ORDER) {
                val item = bySource[s]?.firstOrNull { it.rank == r }
                if (item != null) out.add(item)
                if (out.size >= TOP_N) return out
            }
        }
        return out
    }

    // ---------------------------------------------------------------------
    // 언론사 탭
    // ---------------------------------------------------------------------

    private fun renderOutlet() {
        val d = data
        if (d == null) {
            outletListPane.visibility = View.VISIBLE
            outletDetailPane.visibility = View.GONE
            outletAdapter.submit(emptyList())
            return
        }
        val ordered = OpinionParser.OUTLET_ORDER.mapNotNull { k -> d.outlets.firstOrNull { it.key == k } } +
            d.outlets.filter { it.key !in OpinionParser.OUTLET_ORDER }
        val key = outletDetail
        if (key == null) {
            outletListPane.visibility = View.VISIBLE
            outletDetailPane.visibility = View.GONE
            outletAdapter.submit(ordered)
        } else {
            outletListPane.visibility = View.GONE
            outletDetailPane.visibility = View.VISIBLE
            val sourceItems = d.items.filter { it.source == key }
            outletDetailTitle.text = outletFullName(key)
            outletDetailSub.text = "5개 분야 · ${sourceItems.size}건"
            val rows = ArrayList<DetailRow>()
            for (cat in d.categories) {
                val items = sourceItems.filter { it.category == cat.key }.sortedBy { it.rank }
                if (items.isEmpty()) continue
                rows.add(DetailRow.Header(cat.name, "상위 ${items.size}"))
                for (it in items) rows.add(DetailRow.Card(it))
            }
            outletDetailAdapter.submit(rows)
        }
    }

    // ---------------------------------------------------------------------
    // 검색 탭
    // ---------------------------------------------------------------------

    private fun renderSearch() {
        val d = data
        val q = query.trim()
        val all = d?.items ?: emptyList()
        val results = if (q.isEmpty()) {
            all.sortedWith(defaultOrder())
        } else {
            all.filter { matches(it, q) }.sortedWith(defaultOrder())
        }
        searchCount.text = when {
            d == null -> getString(R.string.stamp_loading)
            q.isEmpty() -> "전체 기사 ${results.size}건 · 검색어를 입력해 보세요"
            else -> "‘$q’ 검색 결과 ${results.size}건"
        }
        searchAdapter.submit(results, highlight = if (q.isEmpty()) "" else q, showCategory = true)
        val showEmpty = results.isEmpty() && d != null
        searchEmpty.visibility = if (showEmpty) View.VISIBLE else View.GONE
        searchEmpty.text = if (q.isEmpty()) getString(R.string.empty_no_data) else getString(R.string.empty_no_match)
    }

    private fun matches(it: Opinion, q: String): Boolean {
        val qq = q.lowercase(Locale.ROOT)
        return it.title.lowercase(Locale.ROOT).contains(qq) ||
            it.author.lowercase(Locale.ROOT).contains(qq) ||
            it.sourceName.lowercase(Locale.ROOT).contains(qq) ||
            it.sourceShort.lowercase(Locale.ROOT).contains(qq) ||
            it.categoryName.lowercase(Locale.ROOT).contains(qq)
    }

    private fun defaultOrder(): Comparator<Opinion> {
        val outletIdx = OpinionParser.OUTLET_ORDER.withIndex().associate { it.value to it.index }
        val cats = data?.categories ?: OpinionParser.DEFAULT_CATEGORIES
        val catIdx = cats.withIndex().associate { it.value.key to it.index }
        return Comparator { a, b ->
            val s = (outletIdx[a.source] ?: 99).compareTo(outletIdx[b.source] ?: 99)
            if (s != 0) s else {
                val c = (catIdx[a.category] ?: 99).compareTo(catIdx[b.category] ?: 99)
                if (c != 0) c else a.rank.compareTo(b.rank)
            }
        }
    }

    // ---------------------------------------------------------------------
    // 저장 탭
    // ---------------------------------------------------------------------

    private fun renderSaved() {
        val d = data
        val all = d?.items ?: emptyList()
        val bookmarked = all.filter { bookmarkStore.isSaved(it.id) }.sortedWith(defaultOrder())
        val read = all.filter { readStore.isRead(it.id) }.sortedWith(defaultOrder())

        savedSegmentRow.removeAllViews()
        savedSegmentRow.addView(makePill("저장한 글 ${bookmarked.size}", savedMode == SAVED_BOOKMARKS, 13f, 36) {
            savedMode = SAVED_BOOKMARKS
            renderSaved()
        })
        savedSegmentRow.addView(makePill("읽은 글 ${read.size}", savedMode == SAVED_READ, 13f, 36) {
            savedMode = SAVED_READ
            renderSaved()
        })
        savedResetBtn.visibility = if (savedMode == SAVED_READ && read.isNotEmpty()) View.VISIBLE else View.GONE

        val list = if (savedMode == SAVED_BOOKMARKS) bookmarked else read
        savedAdapter.submit(list, highlight = "", showCategory = true)
        savedEmpty.visibility = if (list.isEmpty() && d != null) View.VISIBLE else View.GONE
        savedEmpty.text = when {
            d == null -> getString(R.string.stamp_loading)
            savedMode == SAVED_BOOKMARKS -> "저장한 기사가 없어요.\n카드의 북마크 아이콘을 눌러 저장해 보세요."
            else -> "읽은 기사가 없어요.\n기사를 열면 여기에 모입니다."
        }
    }

    private fun confirmClearRead() {
        MaterialAlertDialogBuilder(this)
            .setTitle("읽음 기록 지우기")
            .setMessage("모든 기사의 읽음 표시를 지울까요? 저장한 북마크는 그대로 남습니다.")
            .setPositiveButton("지우기") { _, _ ->
                readStore.clear()
                renderSaved()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    // ---------------------------------------------------------------------
    // 카드 동작
    // ---------------------------------------------------------------------

    private fun onOpenItem(item: Opinion) {
        if (!readStore.isRead(item.id)) {
            readStore.setRead(item.id, true)
            refreshCurrentTab()
        }
        openExternal(item.url)
    }

    private fun onToggleBookmark(item: Opinion) {
        val now = !bookmarkStore.isSaved(item.id)
        bookmarkStore.setSaved(item.id, now)
        Toast.makeText(this, if (now) R.string.saved_on else R.string.saved_off, Toast.LENGTH_SHORT).show()
        refreshCurrentTab()
    }

    private fun showLinkMenu(item: Opinion, anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add(0, MENU_OPEN, 0, "원문 열기")
        popup.menu.add(0, MENU_COPY, 1, R.string.menu_copy)
        popup.menu.add(0, MENU_SHARE, 2, R.string.menu_share)
        val saved = bookmarkStore.isSaved(item.id)
        popup.menu.add(0, MENU_BOOKMARK, 3, if (saved) R.string.menu_bookmark_off else R.string.menu_bookmark_on)
        val read = readStore.isRead(item.id)
        popup.menu.add(0, MENU_READ, 4, if (read) R.string.menu_read_off else R.string.menu_read_on)
        popup.setOnMenuItemClickListener { mi ->
            when (mi.itemId) {
                MENU_OPEN -> onOpenItem(item)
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
                MENU_BOOKMARK -> onToggleBookmark(item)
                MENU_READ -> {
                    readStore.setRead(item.id, !read)
                    refreshCurrentTab()
                }
            }
            true
        }
        popup.show()
    }

    /** Chrome Custom Tabs(인앱 브라우저)로 공식 원문 페이지를 연다. */
    private fun openExternal(url: String) {
        val uri = Uri.parse(url)
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build()
                .launchUrl(this, uri)
            return
        } catch (e: Exception) {
            // Chrome 계열 브라우저가 없으면 기본 브라우저로 연다.
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * 어느 탭에서나 헤더의 ⓘ 아이콘(또는 저장 탭 하단 링크)으로 여는 '문의하기 · 앱 정보' 전용 화면.
     * 운영자·이메일(탭하면 메일 앱, 복사 버튼)·전용 문의 페이지·웹사이트·개인정보처리방침·출처 안내를 한 화면에 모은다.
     */
    private fun showInfo() {
        if (infoOverlay != null) return
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(col(R.color.ground))
            isClickable = true
        }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        overlay.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(6f), dp(20f), dp(6f))
        }
        column.addView(topBar, LinearLayout.LayoutParams(MATCH, WRAP))
        val back = TextView(this).apply {
            text = "‹"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            setTextColor(col(R.color.text_primary))
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(dp(44f), dp(44f))
            isClickable = true
            background = rippleBg(0x00000000, 22f, col(R.color.ripple))
            contentDescription = getString(R.string.contact_close)
            setOnClickListener { closeInfo() }
        }
        topBar.addView(back)
        val title = styledText(getString(R.string.contact_title), 20f, col(R.color.text_primary), true).apply {
            letterSpacing = -0.04f
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        topBar.addView(title)

        val scroll = ScrollView(this).apply { isFillViewport = true }
        column.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(2f), dp(16f), dp(28f))
        }
        scroll.addView(content, FrameLayout.LayoutParams(MATCH, WRAP))

        // --- 광고 제거(인앱 결제) 카드 — 개인용 빌드(billing_enabled=false)에는 나오지 않는다 ---
        if (billingEnabled()) buildRemoveAdsCard(content)

        // --- 문의하기 카드 ---
        val contactCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.card), 22f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        }
        content.addView(contactCard, LinearLayout.LayoutParams(MATCH, WRAP))

        contactCard.addView(
            styledText(getString(R.string.contact_heading), 19f, col(R.color.text_primary), true).apply {
                letterSpacing = -0.04f
            }
        )
        contactCard.addView(
            styledText(getString(R.string.contact_sub), 13f, col(R.color.text_secondary), false).apply {
                setPadding(0, dp(4f), 0, dp(14f))
            }
        )

        contactCard.addView(infoLabel(getString(R.string.contact_operator_label)))
        contactCard.addView(infoValue(getString(R.string.contact_operator_value)).apply {
            setPadding(0, dp(3f), 0, dp(12f))
        })

        // 이메일 — 탭하면 메일 앱, '복사' 버튼으로 주소 복사
        val emailRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12f), 0, dp(4f))
        }
        contactCard.addView(emailRow, LinearLayout.LayoutParams(MATCH, WRAP))
        val emailCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            background = rippleBg(0x00000000, 12f, col(R.color.ripple))
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            setOnClickListener { openEmail() }
        }
        emailCol.addView(infoLabel(getString(R.string.contact_email_label)))
        emailCol.addView(
            styledText(OpinionRepository.CONTACT_EMAIL, 18f, col(R.color.blue), true, scale = false).apply {
                setPadding(0, dp(3f), 0, 0)
                letterSpacing = 0f
            }
        )
        emailCol.addView(
            styledText(getString(R.string.contact_email_hint), 11.5f, col(R.color.text_muted), false).apply {
                setPadding(0, dp(3f), 0, dp(12f))
            }
        )
        emailRow.addView(emailCol)

        val copyBtn = TextView(this).apply {
            text = getString(R.string.contact_copy)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(col(R.color.blue))
            typeface = boldTypeface()
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(14f), 0, dp(14f), 0)
            layoutParams = LinearLayout.LayoutParams(WRAP, dp(36f)).apply { marginStart = dp(8f) }
            background = rippleBg(col(R.color.blue_soft), 18f, col(R.color.ripple))
            isClickable = true
            setOnClickListener {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("이메일", OpinionRepository.CONTACT_EMAIL))
                Toast.makeText(this@MainActivity, R.string.contact_copied, Toast.LENGTH_SHORT).show()
            }
        }
        emailRow.addView(copyBtn)

        contactCard.addView(infoDivider().apply { setPadding(0, dp(2f), 0, dp(2f)) })
        contactCard.addView(
            infoLabel(getString(R.string.contact_links_heading)).apply {
                setPadding(0, dp(8f), 0, dp(2f))
            }
        )
        contactCard.addView(infoLinkRow(getString(R.string.contact_page_label), OpinionRepository.CONTACT_URL))
        contactCard.addView(infoLinkRow(getString(R.string.contact_website_label), OpinionRepository.WEBSITE_URL))
        contactCard.addView(infoLinkRow(getString(R.string.contact_privacy_label), OpinionRepository.PRIVACY_URL))

        // --- 앱 소개·출처 안내 카드 ---
        val aboutCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.card), 22f)
            setPadding(dp(20f), dp(18f), dp(20f), dp(18f))
        }
        content.addView(aboutCard, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(12f) })
        aboutCard.addView(styledText(getString(R.string.contact_about_heading), 17f, col(R.color.text_primary), true))
        aboutCard.addView(
            styledText(getString(R.string.contact_about_body), 13.5f, col(R.color.text_secondary), false).apply {
                setPadding(0, dp(8f), 0, dp(14f))
                setLineSpacing(dp(3f).toFloat(), 1f)
            }
        )
        aboutCard.addView(styledText(getString(R.string.contact_source_heading), 15f, col(R.color.text_primary), true))
        aboutCard.addView(
            styledText(getString(R.string.contact_source_body), 13.5f, col(R.color.text_secondary), false).apply {
                setPadding(0, dp(6f), 0, dp(14f))
                setLineSpacing(dp(3f).toFloat(), 1f)
            }
        )
        aboutCard.addView(styledText(getString(R.string.contact_version), 12f, col(R.color.text_muted), false))

        val closeBtn = TextView(this).apply {
            text = getString(R.string.contact_close)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(col(R.color.blue))
            typeface = boldTypeface()
            gravity = Gravity.CENTER
            includeFontPadding = false
            layoutParams = LinearLayout.LayoutParams(MATCH, dp(50f)).apply { topMargin = dp(14f) }
            background = rippleBg(col(R.color.card), 18f, col(R.color.ripple))
            isClickable = true
            setOnClickListener { closeInfo() }
        }
        content.addView(closeBtn)

        infoOverlay = overlay
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        root.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun closeInfo() {
        val o = infoOverlay ?: return
        root.removeView(o)
        infoOverlay = null
        removeAdsCard = null
        removeAdsBadge = null
        removeAdsSub = null
        removeAdsPriceBtn = null
        removeAdsRestoreBtn = null
        removeAdsPlayNote = null
        removeAdsStatus = null
        if (textScaleOverlay == null) {
            root.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    // ---------------------------------------------------------------------
    // 글씨 크기 조절 (5단계 프리셋 1.00×~1.60×, 기본 '보통' 1.15×)
    // ---------------------------------------------------------------------

    /** 카테고리 탭 글씨 — 배율을 곱하되 탭 너비를 넘지 않도록 최대 크기를 맞춘다(자동 축소). */
    private fun updateCatTabSizes() {
        val factor = TextScale.factor(this)
        val maxSp = kotlin.math.ceil(15f * factor).toInt().coerceIn(12, 24)
        for ((_, tv) in catTabText) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f * factor)
            if (tv is AppCompatTextView) {
                tv.setAutoSizeTextTypeUniformWithConfiguration(10, maxSp, 1, TypedValue.COMPLEX_UNIT_SP)
            }
        }
    }

    /** 저장 탭의 '글씨 크기' 선택 줄을 현재 설정에 맞게 다시 그린다. */
    private fun updateFontScaleRow() {
        if (!::fontScalePills.isInitialized) return
        val cur = TextScale.current(this)
        fontScalePills.removeAllViews()
        for (level in TextScale.Level.entries) {
            fontScalePills.addView(
                makePill(level.label, level == cur, 12f, 32) {
                    selectTextScale(level)
                }
            )
        }
        fontScaleCurrent?.text = cur.label + " ›"
        // 가장 크게처럼 칩 줄이 화면보다 길어지면, 지금 고른 칩이 보이도록 가로 스크롤을 맞춘다.
        fontScalePills.post { scrollSelectedFontPillIntoView() }
    }

    /** 저장 탭 '글씨 크기' 칩 줄을 지금 고른 칩이 화면 안에 오도록 가로 스크롤한다. */
    private fun scrollSelectedFontPillIntoView() {
        if (!::fontScalePills.isInitialized) return
        val scroll = fontScalePills.parent as? HorizontalScrollView ?: return
        val viewport = scroll.width
        val selectedView = fontScalePills.getChildAt(TextScale.current(this).ordinal) ?: return
        if (viewport <= 0 || selectedView.width <= 0) return
        val target = (selectedView.left - (viewport - selectedView.width) / 2).coerceAtLeast(0)
        scroll.scrollTo(target, 0)
    }

    /** 헤더 '가+' 버튼 또는 저장 탭 선택 줄에서 글씨 크기를 바꾼다 — 현재 화면에 즉시 반영된다. */
    private fun selectTextScale(level: TextScale.Level) {
        val changed = TextScale.current(this) != level
        if (changed) {
            TextScale.set(this, level)
            applyTextScaleEverywhere()
        }
        styleTextScaleOptions()
    }

    /** 등록된 모든 TextView 크기를 새 배율로 즉시 다시 적용하고 현재 탭을 다시 그린다. */
    private fun applyTextScaleEverywhere() {
        applyTextScale(root)
        popularAdapter.notifyDataSetChanged()
        outletAdapter.notifyDataSetChanged()
        outletDetailAdapter.notifyDataSetChanged()
        searchAdapter.notifyDataSetChanged()
        savedAdapter.notifyDataSetChanged()
        refreshCurrentTab()
        updateCatTabSizes()
        updateFontScaleRow()
    }

    /** 헤더의 '가+' 버튼으로 여는 작은 바텀시트 — 5단계 즉시 전환과 미리보기 문구. */
    private fun showTextScaleSheet() {
        if (textScaleOverlay != null) return
        if (infoOverlay != null) closeInfo()
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(0x66000000)
            isClickable = true
            setOnClickListener { closeTextScaleSheet() }
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.card), 24f)
            setPadding(dp(20f), dp(12f), dp(20f), dp(18f))
            isClickable = true
        }
        overlay.addView(
            sheet,
            FrameLayout.LayoutParams(MATCH, WRAP).apply { gravity = Gravity.BOTTOM }
        )

        val handle = View(this).apply { background = rounded(col(R.color.divider), 2f) }
        sheet.addView(handle, LinearLayout.LayoutParams(dp(40f), dp(4f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10f)
        })

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sheet.addView(titleRow, LinearLayout.LayoutParams(MATCH, WRAP))
        titleRow.addView(
            styledText(getString(R.string.text_size_sheet_title), 18f, col(R.color.text_primary), true).apply {
                letterSpacing = -0.04f
                layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
            }
        )
        val close = styledText(getString(R.string.text_size_done), 13f, col(R.color.blue), true, scale = false).apply {
            setPadding(dp(12f), dp(8f), dp(2f), dp(8f))
            isClickable = true
            setOnClickListener { closeTextScaleSheet() }
        }
        titleRow.addView(close)
        sheet.addView(
            styledText(getString(R.string.text_size_sheet_sub), 12.5f, col(R.color.text_secondary), false).apply {
                setPadding(0, dp(2f), 0, dp(12f))
            }
        )

        // 5단계 프리셋 — 2 + 2 + 1 배치(1행 작게·보통, 2행 크게·아주 크게, 3행 가장 크게 전체 폭).
        // 탭하면 즉시 적용된다. 5단계가 360dp 화면에서도 잘리지 않게 3행으로 나눈다.
        textScaleOptionViews.clear()
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sheet.addView(grid, LinearLayout.LayoutParams(MATCH, WRAP))
        val levels = TextScale.Level.entries
        var levelIdx = 0
        for (rowIdx in 0 until 3) {
            val cols = if (rowIdx < 2) 2 else 1
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            grid.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply {
                if (rowIdx > 0) topMargin = dp(8f)
            })
            for (colIdx in 0 until cols) {
                val level = levels[levelIdx++]
                val cell = styledText(level.label, 14f, col(R.color.text_secondary), true).apply {
                    gravity = Gravity.CENTER
                    setPadding(dp(8f), dp(11f), dp(8f), dp(11f))
                    layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f).apply {
                        if (colIdx > 0) marginStart = dp(8f)
                    }
                    isClickable = true
                    setOnClickListener { selectTextScale(level) }
                }
                row.addView(cell)
                textScaleOptionViews.add(level to cell)
            }
        }

        // 미리보기 — 현재 배율이 즉시 반영된다.
        val preview = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(col(R.color.fill), 16f)
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
        }
        sheet.addView(preview, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(14f) })
        preview.addView(
            styledText(getString(R.string.text_size_preview_label), 11f, col(R.color.text_muted), true).apply {
                letterSpacing = 0.02f
            }
        )
        preview.addView(
            styledText(getString(R.string.text_size_preview_title), 15f, col(R.color.text_primary), true).apply {
                setPadding(0, dp(4f), 0, dp(4f))
                setLineSpacing(dp(2f).toFloat(), 1.1f)
            }
        )
        preview.addView(
            styledText(getString(R.string.text_size_preview_meta), 11.5f, col(R.color.text_muted), false)
        )

        textScaleOverlay = overlay
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))
        root.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        styleTextScaleOptions()
        applyTextScale(overlay)
    }

    private fun styleTextScaleOptions() {
        val cur = TextScale.current(this)
        for ((level, tv) in textScaleOptionViews) {
            val selected = level == cur
            tv.background = rippleBg(col(if (selected) R.color.blue else R.color.fill), 14f, col(R.color.ripple))
            tv.setTextColor(col(if (selected) R.color.on_key else R.color.text_secondary))
            tv.typeface = if (selected) boldTypeface() else mediumTypeface()
        }
    }

    private fun closeTextScaleSheet() {
        val o = textScaleOverlay ?: return
        root.removeView(o)
        textScaleOverlay = null
        textScaleOptionViews.clear()
        if (infoOverlay == null) {
            root.getChildAt(0)?.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        }
    }

    private fun infoLabel(text: String): TextView =
        styledText(text, 12f, col(R.color.text_muted), true)

    private fun infoValue(text: String): TextView =
        styledText(text, 14.5f, col(R.color.text_primary), false).apply {
            setLineSpacing(dp(2f).toFloat(), 1f)
        }

    private fun infoDivider(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(MATCH, dp(1f))
        setBackgroundColor(col(R.color.divider))
    }

    private fun infoLinkRow(label: String, url: String): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            background = rippleBg(0x00000000, 14f, col(R.color.ripple))
            setPadding(dp(2f), dp(10f), dp(2f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(MATCH, WRAP)
            setOnClickListener { openExternal(url) }
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, WRAP, 1f)
        }
        textCol.addView(styledText(label, 14f, col(R.color.text_primary), true))
        textCol.addView(
            styledText(url, 12f, col(R.color.blue), false).apply {
                setPadding(0, dp(2f), 0, 0)
                letterSpacing = 0f
            }
        )
        row.addView(textCol)
        row.addView(
            styledText("›", 20f, col(R.color.text_muted), false).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
            }
        )
        return row
    }

    /** 문의 이메일 주소로 메일 앱을 연다. */
    private fun openEmail() {
        val intent = Intent(
            Intent.ACTION_SENDTO,
            Uri.parse("mailto:" + OpinionRepository.CONTACT_EMAIL)
        ).apply {
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.contact_email_subject))
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, R.string.contact_no_email_app, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(searchInput.windowToken, 0)
        searchInput.clearFocus()
    }

    private fun mediumTypeface() = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)

    companion object {
        private val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
        private val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

        private const val TAB_POPULAR = 0
        private const val TAB_OUTLET = 1
        private const val TAB_SEARCH = 2
        private const val TAB_SAVED = 3

        /** 인기 탭·신문사 필터가 보여 주는 최대 건수 — 수집기 PER_BUCKET(20)과 같은 값. */
        private const val TOP_N = 20

        private const val SAVED_BOOKMARKS = "bookmarks"
        private const val SAVED_READ = "read"

        private const val MENU_OPEN = 1
        private const val MENU_COPY = 2
        private const val MENU_SHARE = 3
        private const val MENU_BOOKMARK = 4
        private const val MENU_READ = 5
    }
}
