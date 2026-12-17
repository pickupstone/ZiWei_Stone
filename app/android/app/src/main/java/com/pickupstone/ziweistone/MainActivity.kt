package com.pickupstone.ziweistone

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.view.WindowInsets
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast

/** 以 WebView 載入 APK 內附的 index.html；命理計算完全離線，網路只給廣告與 Google Play 結帳用。 */
class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var billing: Billing
    private lateinit var ads: AdsManager

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val bg = if (night) Color.parseColor("#16151A") else Color.parseColor("#FAF8F4")

        val root = FrameLayout(this)
        root.setBackgroundColor(bg)
        web = WebView(this)
        web.setBackgroundColor(bg)
        root.addView(web, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(root)

        // 新版 Android 預設內容延伸到狀態列底下，這裡把系統列的空間留出來
        root.setOnApplyWindowInsetsListener { v, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val s = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(s.left, s.top, s.right, s.bottom)
            } else {
                @Suppress("DEPRECATION")
                v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
            }
            insets
        }

        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            setSupportZoom(false)
            builtInZoomControls = false
            mediaPlaybackRequiresUserGesture = true
        }
        web.addJavascriptInterface(Bridge(), "AndroidBridge")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                return when (uri.scheme?.lowercase()) {
                    "file" -> !(uri.toString().startsWith("file:///android_asset/"))
                    "http", "https", "mailto" -> {
                        try { startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) {}
                        true
                    }
                    else -> true
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                // 給自動測試用：確認網頁腳本已執行、首頁功能按鈕已畫出
                view.evaluateJavascript("document.querySelectorAll('.home-go').length+','+document.querySelectorAll('.zw-open-plans').length") {
                    Log.i("ZiWeiStone", "page ready, home buttons=$it")
                }
                // 自動測試用（只在 debug 版）：啟動後直接播一支測試廣告
                val debuggable = (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
                if (debuggable && intent.getStringExtra("zwtest") == "ad") {
                    view.postDelayed({
                        ads.show { r -> Log.i("ZiWeiStone", "ad result=$r"); js("onAdResult", org.json.JSONObject.quote(r)) }
                    }, 3000)
                }
                // 網頁的「下載圖片」連結（data URL）改交給原生端存進相簿
                view.evaluateJavascript(
                    """
                    (function(){
                      if (window.__zwBridge) return; window.__zwBridge = 1;
                      document.addEventListener('click', function (e) {
                        var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
                        if (!a) return;
                        var href = a.getAttribute('href') || '';
                        if (href.indexOf('data:') !== 0) return;
                        e.preventDefault();
                        AndroidBridge.saveFile(a.getAttribute('download') || 'image.png', href);
                      }, true);
                    })();
                    """.trimIndent(), null)
            }
        }

        billing = Billing(this) { until, fromPurchase ->
            js("onState", org.json.JSONObject().put("premiumUntil", until).put("fromPurchase", fromPurchase).toString())
        }
        billing.onMessage = { msg -> js("onMsg", org.json.JSONObject.quote(msg)) }
        billing.start()
        ads = AdsManager(this)
        ads.start()

        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        // 在 Play 商店兌換優惠碼後回到 App，這裡會收到
        if (::billing.isInitialized) billing.checkPurchases()
    }

    /** 呼叫網頁 gate.js 的 ZW_PAY.<fn>(<json>) */
    private fun js(fn: String, json: String) = runOnUiThread {
        web.evaluateJavascript("window.ZW_PAY&&ZW_PAY.$fn($json)", null)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    inner class Bridge {
        /** 網頁送來的只有 {t, id}：不含生辰或任何輸入內容 */
        @JavascriptInterface
        fun zw(json: String) {
            val o = try { org.json.JSONObject(json) } catch (_: Exception) { return }
            when (o.optString("t")) {
                "state" -> js("onState", org.json.JSONObject().put("premiumUntil", billing.premiumUntil).put("fromPurchase", false).toString())
                "products" -> billing.loadProducts { list ->
                    val arr = org.json.JSONArray()
                    list.forEach { (id, price) -> arr.put(org.json.JSONObject().put("id", id).put("price", price)) }
                    js("onProducts", arr.toString())
                }
                "buy" -> runOnUiThread { billing.buy(this@MainActivity, o.optString("id")) }
                "restore" -> billing.restore()
                "redeem" -> runOnUiThread {
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/redeem"))) } catch (_: Exception) {}
                }
                "ad" -> ads.show { r -> js("onAdResult", org.json.JSONObject.quote(r)) }
            }
        }

        @JavascriptInterface
        fun saveFile(name: String, dataUrl: String) {
            try {
                val comma = dataUrl.indexOf(',')
                if (comma < 0 || dataUrl.length > 30_000_000) return
                val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
                val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "image.png" }
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, safe)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/紫微石")
                }
                val uri: Uri? = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "已存到相簿（圖片／紫微石）", Toast.LENGTH_SHORT).show()
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        startActivity(Intent.createChooser(share, "分享圖卡"))
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "儲存失敗", Toast.LENGTH_SHORT).show() }
            }
        }
    }
}
