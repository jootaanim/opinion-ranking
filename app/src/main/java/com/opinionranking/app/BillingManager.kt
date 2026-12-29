package com.opinionranking.app

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Google Play Billing Client 8.3.0 — 1회성 비소모성 인앱 상품 `remove_ads`(광고 제거)를 처리한다(v1.2.6, 8.3.0 API v1.2.7).
 *
 * - 앱 시작·복귀(onResume) 때 `queryPurchasesAsync(INAPP)`로 기존 구매를 자동 복원하고,
 *   승인되지 않은 구매는 `acknowledgePurchase`로 즉시 승인한다.
 * - 구매가 확인되면 [AdFreeStore](SharedPreferences)에 캐시해 오프라인에서도 광고를 숨긴다.
 * - Play 스토어가 없는 에뮬레이터·Robolectric·미연결 환경에서는 예외를 모두 삼키고
 *   [Status.UNAVAILABLE] 같은 친절한 상태만 남긴다(크래시 0건).
 */
class BillingManager(
    context: Context,
    private val listener: Listener,
) {

    interface Listener {
        fun onBillingStateChanged(state: State)
    }

    enum class Status {
        IDLE,
        CONNECTING,
        CONNECTED,
        UNAVAILABLE,
        PRODUCT_UNAVAILABLE,
        PURCHASING,
        PENDING,
        PURCHASED,
        RESTORED,
        RESTORE_EMPTY,
        CANCELED,
        FAILED,
        ALREADY_OWNED,
    }

    data class State(
        val adFree: Boolean,
        val priceText: String,
        val connected: Boolean = false,
        val productReady: Boolean = false,
        val status: Status = Status.IDLE,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var client: BillingClient? = null
    private var productDetails: ProductDetails? = null
    private var starting = false
    private var manualRestore = false
    private var destroyed = false

    var state: State = State(
        adFree = AdFreeStore.isAdFree(appContext),
        priceText = AdFreeStore.DEFAULT_PRICE,
    )
        private set

    private val purchasesUpdatedListener = PurchasesUpdatedListener { result, purchases ->
        onPurchasesUpdated(result, purchases)
    }

    /** 앱 시작 시 한 번 호출 — Play 연결 후 상품 가격 조회와 구매 자동 복원을 시작한다. */
    fun start() {
        if (destroyed) return
        if (isTestEnvironment()) {
            update(state.copy(connected = false, productReady = false, status = Status.UNAVAILABLE))
            return
        }
        if (client != null) return
        try {
            val c = BillingClient.newBuilder(appContext)
                .setListener(purchasesUpdatedListener)
                .enablePendingPurchases(
                    PendingPurchasesParams.newBuilder().enableOneTimeProducts().build()
                )
                // 8.x: Play 서비스와 연결이 끊겨도 다음 요청 때 자동으로 다시 연결한다.
                .enableAutoServiceReconnection()
                .build()
            client = c
            connect(c)
        } catch (_: Throwable) {
            client = null
            update(state.copy(connected = false, productReady = false, status = Status.UNAVAILABLE))
        }
    }

    /** 앱으로 복귀할 때마다 구매 내역을 다시 확인한다(재설치·기기 변경 자동 복원). */
    fun onResume() {
        if (destroyed || isTestEnvironment()) return
        val c = client
        when {
            c == null -> start()
            state.connected -> queryPurchases(c, manual = false)
            !starting -> connect(c)
        }
    }

    /** '광고 제거' 버튼 — Play 결제 화면을 연다. */
    fun buy(activity: Activity) {
        if (destroyed) return
        if (isTestEnvironment()) {
            update(state.copy(status = Status.UNAVAILABLE))
            return
        }
        val c = client
        if (c == null) {
            start()
            return
        }
        if (!state.connected) {
            connect(c)
            return
        }
        val details = productDetails
        if (details == null) {
            update(state.copy(status = Status.PRODUCT_UNAVAILABLE))
            queryProductDetails(c)
            return
        }
        try {
            // 8.x: 1회성 상품도 offerToken 이 있어야 결제 화면을 연다(비어 있으면 생략).
            val offerToken = details.oneTimePurchaseOfferDetailsList?.firstOrNull()?.offerToken
                ?: details.oneTimePurchaseOfferDetails?.offerToken
            val productParamsBuilder = BillingFlowParams.ProductDetailsParams.newBuilder()
                .setProductDetails(details)
            if (!offerToken.isNullOrBlank()) productParamsBuilder.setOfferToken(offerToken)
            val productParams = productParamsBuilder.build()
            val flowParams = BillingFlowParams.newBuilder()
                .setProductDetailsParamsList(listOf(productParams))
                .build()
            update(state.copy(status = Status.PURCHASING))
            val result = c.launchBillingFlow(activity, flowParams)
            if (result.responseCode != BillingClient.BillingResponseCode.OK) {
                if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) {
                    update(state.copy(status = Status.ALREADY_OWNED))
                    queryPurchases(c, manual = true)
                } else {
                    update(state.copy(status = Status.FAILED))
                }
            }
        } catch (_: Throwable) {
            update(state.copy(status = Status.FAILED))
        }
    }

    /** '구매 복원' 버튼 — Play 구매 내역을 수동으로 다시 조회한다. */
    fun restore() {
        if (destroyed) return
        if (isTestEnvironment()) {
            val cached = AdFreeStore.isAdFree(appContext)
            update(state.copy(adFree = cached, status = if (cached) Status.RESTORED else Status.UNAVAILABLE))
            return
        }
        val c = client
        when {
            c != null && state.connected -> queryPurchases(c, manual = true)
            c != null -> {
                manualRestore = true
                connect(c)
            }
            else -> {
                manualRestore = true
                start()
            }
        }
    }

    /** 액티비티가 사라질 때 연결을 닫는다. */
    fun destroy() {
        destroyed = true
        try {
            client?.endConnection()
        } catch (_: Throwable) {
            // 정리 실패는 무시한다.
        }
        client = null
        productDetails = null
    }

    // ---------------------------------------------------------------------
    // 내부 흐름
    // ---------------------------------------------------------------------

    private fun connect(c: BillingClient) {
        if (starting || destroyed) return
        starting = true
        update(state.copy(status = Status.CONNECTING))
        try {
            c.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    post {
                        starting = false
                        if (destroyed) return@post
                        if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                            update(state.copy(connected = true, status = Status.CONNECTED))
                            queryProductDetails(c)
                            queryPurchases(c, manual = manualRestore)
                            manualRestore = false
                        } else {
                            update(state.copy(connected = false, productReady = false, status = Status.UNAVAILABLE))
                        }
                    }
                }

                override fun onBillingServiceDisconnected() {
                    post {
                        starting = false
                        if (destroyed) return@post
                        update(state.copy(connected = false, productReady = false))
                    }
                }
            })
        } catch (_: Throwable) {
            starting = false
            update(state.copy(connected = false, productReady = false, status = Status.UNAVAILABLE))
        }
    }

    /** 상품 `remove_ads` 의 실시간 가격(formattedPrice)을 읽는다. 실패하면 기본 표시가(₩3,900)를 유지한다. */
    private fun queryProductDetails(c: BillingClient) {
        try {
            val product = QueryProductDetailsParams.Product.newBuilder()
                .setProductId(AdFreeStore.PRODUCT_ID)
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            val params = QueryProductDetailsParams.newBuilder()
                .setProductList(listOf(product))
                .build()
            c.queryProductDetailsAsync(params) { result, queryResult ->
                post {
                    if (destroyed) return@post
                    // 8.x: 콜백 두 번째 인자가 List<ProductDetails> 가 아니라 QueryProductDetailsResult 다.
                    val detail = queryResult.productDetailsList
                        .firstOrNull { it.productId == AdFreeStore.PRODUCT_ID }
                    if (result.responseCode == BillingClient.BillingResponseCode.OK && detail != null) {
                        productDetails = detail
                        // 8.x: oneTimePurchaseOfferDetailsList 우선, 구형 단일 필드는 fallback.
                        val offer = detail.oneTimePurchaseOfferDetailsList?.firstOrNull()
                            ?: detail.oneTimePurchaseOfferDetails
                        val price = offer?.formattedPrice
                            ?.takeIf { it.isNotBlank() } ?: AdFreeStore.DEFAULT_PRICE
                        val nextStatus = if (state.status == Status.PRODUCT_UNAVAILABLE) Status.CONNECTED else state.status
                        update(state.copy(productReady = true, priceText = price, status = nextStatus))
                    } else {
                        productDetails = null
                        update(state.copy(
                            productReady = false,
                            status = if (!state.adFree) Status.PRODUCT_UNAVAILABLE else state.status,
                        ))
                    }
                }
            }
        } catch (_: Throwable) {
            productDetails = null
            update(state.copy(
                productReady = false,
                status = if (!state.adFree) Status.PRODUCT_UNAVAILABLE else state.status,
            ))
        }
    }

    /**
     * 구매 내역을 조회한다(INAPP).
     * - 구매가 있으면 캐시를 true 로 저장하고, 승인되지 않은 구매는 즉시 승인한다.
     * - 성공 응답에 구매가 없으면(환불·취소) 캐시를 false 로 되돌린다.
     * - 조회 실패(오프라인 등)면 캐시를 그대로 두어 광고 숨김을 유지한다.
     */
    private fun queryPurchases(c: BillingClient, manual: Boolean) {
        try {
            val params = QueryPurchasesParams.newBuilder()
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
            c.queryPurchasesAsync(params) { result, purchases ->
                post {
                    if (destroyed) return@post
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        val mine = purchases.orEmpty().filter { it.products.contains(AdFreeStore.PRODUCT_ID) }
                        val owned = mine.filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                        val pending = mine.any { it.purchaseState == Purchase.PurchaseState.PENDING }
                        for (p in owned) acknowledgeIfNeeded(c, p)
                        if (owned.isNotEmpty()) {
                            val wasAdFree = state.adFree
                            AdFreeStore.setAdFree(appContext, true, owned.first().purchaseToken)
                            val nextStatus = when {
                                manual || !wasAdFree -> Status.RESTORED
                                state.status == Status.CONNECTING || state.status == Status.IDLE -> Status.CONNECTED
                                else -> state.status
                            }
                            update(state.copy(adFree = true, status = nextStatus))
                        } else if (pending) {
                            update(state.copy(status = Status.PENDING))
                        } else {
                            if (state.adFree) AdFreeStore.setAdFree(appContext, false)
                            update(state.copy(
                                adFree = false,
                                status = if (manual) Status.RESTORE_EMPTY else state.status,
                            ))
                        }
                    } else if (manual) {
                        update(state.copy(status = Status.UNAVAILABLE))
                    }
                }
            }
        } catch (_: Throwable) {
            if (manual) update(state.copy(status = Status.UNAVAILABLE))
        }
    }

    /** 비소모성 구매는 3일 안에 승인해야 한다 — 승인 전이면 즉시 승인을 요청한다. */
    private fun acknowledgeIfNeeded(c: BillingClient?, purchase: Purchase) {
        if (purchase.isAcknowledged) return
        if (c == null) return // 테스트 환경: 실제 결제 승인 호출은 하지 않는다
        try {
            val params = AcknowledgePurchaseParams.newBuilder()
                .setPurchaseToken(purchase.purchaseToken)
                .build()
            c.acknowledgePurchase(params) { _ ->
                // 실패하면 다음 queryPurchases(앱 복귀·재시작)에서 다시 시도한다.
            }
        } catch (_: Throwable) {
            // 승인 요청 실패가 앱 화면을 막지 않는다.
        }
    }

    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        post {
            if (destroyed) return@post
            when (result.responseCode) {
                BillingClient.BillingResponseCode.OK -> {
                    val mine = purchases.orEmpty().filter { it.products.contains(AdFreeStore.PRODUCT_ID) }
                    val bought = mine.firstOrNull { it.purchaseState == Purchase.PurchaseState.PURCHASED }
                    val pending = mine.firstOrNull { it.purchaseState == Purchase.PurchaseState.PENDING }
                    when {
                        bought != null -> {
                            acknowledgeIfNeeded(client, bought)
                            AdFreeStore.setAdFree(appContext, true, bought.purchaseToken)
                            update(state.copy(adFree = true, status = Status.PURCHASED))
                        }
                        pending != null -> update(state.copy(status = Status.PENDING))
                        else -> update(state.copy(status = Status.FAILED))
                    }
                }
                BillingClient.BillingResponseCode.USER_CANCELED ->
                    update(state.copy(status = Status.CANCELED))
                BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                    update(state.copy(status = Status.ALREADY_OWNED))
                    client?.let { c -> queryPurchases(c, manual = true) }
                }
                else -> update(state.copy(status = Status.FAILED))
            }
        }
    }

    private fun update(next: State) {
        if (state == next) return
        state = next
        try {
            listener.onBillingStateChanged(next)
        } catch (_: Throwable) {
            // 화면 갱신 실패가 결제 흐름을 막지 않는다.
        }
    }

    private fun post(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun isTestEnvironment(): Boolean =
        Build.FINGERPRINT.orEmpty().contains("robolectric", ignoreCase = true) ||
            Build.MODEL.orEmpty().contains("robolectric", ignoreCase = true)

    // ---------------------------------------------------------------------
    // Robolectric 테스트용 진입점 — 실제 BillingClient 를 부르지 않는다.
    // ---------------------------------------------------------------------

    internal fun simulatePurchasesUpdatedForTest(result: BillingResult, purchases: List<Purchase>) {
        onPurchasesUpdated(result, purchases)
    }

    internal fun simulateProductPriceForTest(formattedPrice: String) {
        update(state.copy(productReady = true, priceText = formattedPrice))
    }
}
