package com.opinionranking.app

import android.content.Context

/**
 * 광고 제거(remove_ads) 인앱 결제 상태를 기기에 캐시한다(v1.2.6).
 *
 * - Google Play Billing 으로 구매·복원이 확인되면 true 로 저장해, 오프라인에서도 광고를 숨긴다.
 * - Play 에 연결할 수 없거나 조회가 실패한 순간에는 마지막으로 확인된 값을 그대로 유지한다.
 * - 환불·취소로 Play 구매 내역이 사라진 것이 확인되면 false 로 되돌려 광고를 다시 보여 준다.
 */
object AdFreeStore {

    /** Google Play Console 에 등록하는 1회성(비소모성) 인앱 상품 ID. */
    const val PRODUCT_ID = "remove_ads"

    /** Play 에 연결하기 전·미연결 환경에서 보여 주는 기본 표시 가격. */
    const val DEFAULT_PRICE = "₩3,900"

    private const val PREFS = "billing_prefs"
    private const val KEY_AD_FREE = "ad_free"
    private const val KEY_PURCHASE_TOKEN = "ad_free_purchase_token"
    private const val KEY_UPDATED_AT = "ad_free_updated_at"

    fun isAdFree(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AD_FREE, false)

    fun setAdFree(context: Context, adFree: Boolean, purchaseToken: String? = null) {
        val editor = prefs(context).edit().putBoolean(KEY_AD_FREE, adFree)
        if (adFree) {
            if (!purchaseToken.isNullOrBlank()) editor.putString(KEY_PURCHASE_TOKEN, purchaseToken)
            editor.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        } else {
            editor.remove(KEY_PURCHASE_TOKEN)
            editor.putLong(KEY_UPDATED_AT, System.currentTimeMillis())
        }
        editor.apply()
    }

    fun purchaseToken(context: Context): String? =
        prefs(context).getString(KEY_PURCHASE_TOKEN, null)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
