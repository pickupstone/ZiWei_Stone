package com.pickupstone.ziweistone

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import java.util.Calendar

/**
 * 去廣告方案：Google Play「一次性消耗型商品」，一次購買、到期不自動扣款。
 * 購買後把到期日記在本機（zw_store，會隨 Google 備份還原），再把商品「消耗」掉，下次才能再買。
 * 到期前再買，天數往後接。優惠碼（例：免費一年）在 Play Console 對 zw.noads.12m 建立。
 */
class Billing(private val ctx: Context, private val onChange: (Long, Boolean) -> Unit) : PurchasesUpdatedListener {

    companion object {
        val MONTHS = mapOf("zw.noads.6m" to 6, "zw.noads.12m" to 12)
    }

    private val prefs = ctx.getSharedPreferences("zw_store", Context.MODE_PRIVATE)
    private var details: Map<String, ProductDetails> = emptyMap()
    var onMessage: (String) -> Unit = {}

    private val client: BillingClient = BillingClient.newBuilder(ctx)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    val premiumUntil: Long get() = prefs.getLong("premiumUntil", 0L)

    fun start() {
        if (client.isReady) { checkPurchases(); return }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(r: BillingResult) {
                android.util.Log.i("ZiWeiStone", "billing setup=${r.responseCode}")
                if (r.responseCode == BillingClient.BillingResponseCode.OK) checkPurchases()
            }
            override fun onBillingServiceDisconnected() {}
        })
    }

    /** 補處理：在 Play 商店兌換的優惠碼、上次沒處理完的購買 */
    fun checkPurchases() {
        if (!client.isReady) return
        val params = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(params) { r, list ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) list.forEach { handle(it, fromPurchase = true) }
        }
    }

    fun loadProducts(cb: (List<Pair<String, String>>) -> Unit) {
        if (!client.isReady) { start(); cb(emptyList()); return }
        val products = MONTHS.keys.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        client.queryProductDetailsAsync(params) { r, result ->
            if (r.responseCode == BillingClient.BillingResponseCode.OK) {
                details = result.productDetailsList.associateBy { it.productId }
            }
            cb(details.values.map { it.productId to (it.oneTimePurchaseOfferDetails?.formattedPrice ?: "") })
        }
    }

    fun buy(activity: Activity, id: String) {
        val pd = details[id]
        if (pd == null) {
            loadProducts { list ->
                if (details[id] != null) activity.runOnUiThread { buy(activity, id) }
                else onMessage("暫時連不上 Google Play，請稍後再試")
            }
            return
        }
        val flow = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd).build())
        ).build()
        val r = client.launchBillingFlow(activity, flow)
        if (r.responseCode != BillingClient.BillingResponseCode.OK) onMessage("購買沒有完成（${r.responseCode}）")
    }

    override fun onPurchasesUpdated(r: BillingResult, purchases: MutableList<Purchase>?) {
        when (r.responseCode) {
            BillingClient.BillingResponseCode.OK -> purchases?.forEach { handle(it, fromPurchase = true) }
            BillingClient.BillingResponseCode.USER_CANCELED -> onMessage("")
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> { checkPurchases(); onMessage("") }
            else -> onMessage("購買沒有完成（${r.responseCode}）")
        }
    }

    private fun handle(p: Purchase, fromPurchase: Boolean) {
        if (p.purchaseState == Purchase.PurchaseState.PENDING) { onMessage("付款處理中，完成後會自動生效"); return }
        if (p.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val months = p.products.sumOf { (MONTHS[it] ?: 0) } * p.quantity
        if (months <= 0) return
        synchronized(prefs) {
            val granted = prefs.getStringSet("tokens", emptySet())!!
            if (p.purchaseToken !in granted) {
                val cal = Calendar.getInstance()
                cal.timeInMillis = maxOf(premiumUntil, p.purchaseTime)
                cal.add(Calendar.MONTH, months)
                prefs.edit()
                    .putLong("premiumUntil", cal.timeInMillis)
                    .putStringSet("tokens", (granted + p.purchaseToken).toList().takeLast(200).toSet())
                    .apply()
                onChange(cal.timeInMillis, fromPurchase)
            }
        }
        // 消耗掉，之後才能再買（消耗同時也完成確認）
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { _, _ -> }
    }

    fun restore() {
        checkPurchases()
        onChange(premiumUntil, false)
        val until = premiumUntil
        onMessage(if (until > System.currentTimeMillis())
            "去廣告到 " + java.text.SimpleDateFormat("yyyy/M/d", java.util.Locale.TAIWAN).format(java.util.Date(until))
        else "沒有找到有效的去廣告方案（若剛換手機，請確認已還原 Google 備份）")
    }
}
