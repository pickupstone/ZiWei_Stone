package com.pickupstone.ziweistone

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.ads.mediation.admob.AdMobAdapter
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

/**
 * 獎勵廣告：使用者自己按「看廣告解鎖」才播；只請求非個人化廣告（npa=1）。
 * 不傳任何命盤或生辰資料給廣告 SDK。
 */
class AdsManager(private val activity: Activity) {

    companion object {
        /** 獎勵廣告單元 ID：目前是 Google 官方測試 ID，上架前換成你自己的（見 README） */
        const val REWARDED_UNIT_ID = "ca-app-pub-3940256099942544/5224354917"
    }

    private val main = Handler(Looper.getMainLooper())
    private var ad: RewardedAd? = null
    private var loading = false
    private val waiters = mutableListOf<() -> Unit>()
    private var showing = false

    fun start() {
        Thread { MobileAds.initialize(activity) {} }.start()
        main.post { load() }
    }

    private fun request(): AdRequest {
        val extras = Bundle().apply { putString("npa", "1") }
        return AdRequest.Builder().addNetworkExtrasBundle(AdMobAdapter::class.java, extras).build()
    }

    private fun load() {
        if (ad != null || loading) return
        loading = true
        RewardedAd.load(activity, REWARDED_UNIT_ID, request(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(loaded: RewardedAd) { Log.i("ZiWeiStone", "ad loaded"); loading = false; ad = loaded; flush() }
            override fun onAdFailedToLoad(error: LoadAdError) { Log.i("ZiWeiStone", "ad load failed: ${error.code}"); loading = false; ad = null; flush() }
        })
    }

    private fun flush() { val w = waiters.toList(); waiters.clear(); w.forEach { it() } }

    /** 結果：reward（看完）、closed（沒看完）、unavailable（離線或沒有廣告，網頁端會直接放行） */
    fun show(result: (String) -> Unit) = main.post {
        if (showing) return@post
        ad?.let { present(it, result); return@post }
        var done = false
        waiters.add {
            if (!done) { done = true; ad?.let { present(it, result) } ?: result("unavailable") }
        }
        load()
        main.postDelayed({ if (!done) { done = true; result("unavailable") } }, 8000)
    }

    private fun present(a: RewardedAd, result: (String) -> Unit) {
        showing = true
        var earned = false
        a.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { finish(if (earned) "reward" else "closed", result) }
            override fun onAdFailedToShowFullScreenContent(e: AdError) { finish("unavailable", result) }
        }
        a.show(activity) { earned = true }
    }

    private fun finish(r: String, result: (String) -> Unit) {
        showing = false
        ad = null
        result(r)
        load()
    }
}
