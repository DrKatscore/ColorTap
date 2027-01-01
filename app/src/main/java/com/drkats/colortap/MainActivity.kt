package com.drkats.colortap

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.LinearLayout
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : Activity() {
    companion object { private const val TAG = "ColorTap" }

    private lateinit var rootLayout: LinearLayout
    private lateinit var gameWebView: WebView
    private var adView: AdView? = null
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private val adsInitializationStarted = AtomicBoolean(false)
    @Volatile private var adsCanLoad = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            rootLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(android.graphics.Color.rgb(8, 9, 13))
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
            gameWebView = WebView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = true
                settings.allowContentAccess = false
                webViewClient = WebViewClient()
                webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                        Log.d(TAG, "WebView ${message.messageLevel()}: ${message.message()} at ${message.sourceId()}:${message.lineNumber()}")
                        return true
                    }
                }
                addJavascriptInterface(GameAdBridge(), "Android")
            }
            rootLayout.addView(gameWebView)
            setContentView(rootLayout)

            // Load the local game before initializing or requesting any ads.
            gameWebView.loadUrl("file:///android_asset/index.html")
            Log.i(TAG, "Loading game from app/src/main/assets/index.html")

            // Advertising is optional and must never gate the game UI.
            gameWebView.post {
                if (!isFinishing && !isDestroyed) requestConsentSafely()
            }
        } catch (error: Throwable) {
            Log.e(TAG, "Fatal game startup error", error)
            throw error
        }
    }

    private fun requestConsentSafely() {
        try {
            val consent = UserMessagingPlatform.getConsentInformation(this)
            val params = ConsentRequestParameters.Builder().build()
            consent.requestConsentInfoUpdate(
                this,
                params,
                {
                    if (isFinishing || isDestroyed) return@requestConsentInfoUpdate
                    try {
                        UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                            initializeAdsIfAllowed(consent)
                        }
                    } catch (error: Throwable) {
                        Log.e(TAG, "Consent form failed; keeping game active", error)
                        initializeAdsIfAllowed(consent)
                    }
                },
                { error ->
                    Log.e(TAG, "Consent update failed; keeping game active: $error")
                    initializeAdsIfAllowed(consent)
                }
            )
            // Existing valid consent may allow ads immediately.
            initializeAdsIfAllowed(consent)
        } catch (error: Throwable) {
            Log.e(TAG, "Consent setup failed; keeping game active", error)
        }
    }

    private fun initializeAdsIfAllowed(consent: ConsentInformation) {
        try {
            if (isFinishing || isDestroyed || !consent.canRequestAds()) return
            if (!adsInitializationStarted.compareAndSet(false, true)) return
            adsCanLoad = true
            MobileAds.initialize(this) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    try {
                        attachBannerSafely()
                        loadInterstitialSafely()
                        loadRewardedSafely()
                    } catch (error: Throwable) {
                        Log.e(TAG, "Ad initialization callback failed; game remains active", error)
                    }
                }
            }
        } catch (error: Throwable) {
            adsCanLoad = false
            Log.e(TAG, "MobileAds initialization failed; game remains active", error)
        }
    }

    private fun attachBannerSafely() {
        try {
            if (adView != null || isFinishing || isDestroyed) return
            val banner = AdView(this).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BuildConfig.BANNER_AD_UNIT
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            adView = banner
            rootLayout.addView(banner)
            banner.loadAd(AdRequest.Builder().build())
        } catch (error: Throwable) {
            Log.e(TAG, "Banner failed to attach/load", error)
            try { adView?.destroy() } catch (_: Throwable) {}
            adView = null
        }
    }

    private fun loadInterstitialSafely() {
        if (!adsCanLoad || isFinishing || isDestroyed) return
        try {
            InterstitialAd.load(this, BuildConfig.INTERSTITIAL_AD_UNIT, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        Log.w(TAG, "Interstitial unavailable: $error")
                    }
                })
        } catch (error: Throwable) {
            interstitialAd = null
            Log.e(TAG, "Interstitial load failed", error)
        }
    }

    private fun loadRewardedSafely() {
        if (!adsCanLoad || isFinishing || isDestroyed) return
        try {
            RewardedAd.load(this, BuildConfig.REWARDED_AD_UNIT, AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) { rewardedAd = ad }
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        Log.w(TAG, "Rewarded unavailable: $error")
                    }
                })
        } catch (error: Throwable) {
            rewardedAd = null
            Log.e(TAG, "Rewarded load failed", error)
        }
    }

    private inner class GameAdBridge {
        @JavascriptInterface fun showInterstitial() {
            runOnUiThread {
                try {
                    val ad = interstitialAd ?: return@runOnUiThread
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    interstitialAd = null
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() { loadInterstitialSafely() }
                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                            Log.w(TAG, "Interstitial show failed: $error")
                            loadInterstitialSafely()
                        }
                    }
                    ad.show(this@MainActivity)
                } catch (error: Throwable) {
                    interstitialAd = null
                    Log.e(TAG, "Interstitial show failed safely", error)
                }
            }
        }

        @JavascriptInterface fun showRewarded() {
            runOnUiThread {
                try {
                    val ad = rewardedAd
                    if (ad == null || isFinishing || isDestroyed) {
                        if (::gameWebView.isInitialized && !isDestroyed) {
                            gameWebView.evaluateJavascript("window.onRewardUnavailable && window.onRewardUnavailable();", null)
                        }
                        loadRewardedSafely()
                        return@runOnUiThread
                    }
                    rewardedAd = null
                    ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() { loadRewardedSafely() }
                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                            Log.w(TAG, "Rewarded show failed: $error")
                            gameWebView.evaluateJavascript("window.onRewardUnavailable && window.onRewardUnavailable();", null)
                            loadRewardedSafely()
                        }
                    }
                    ad.show(this@MainActivity) {
                        if (::gameWebView.isInitialized && !isDestroyed) {
                            gameWebView.post {
                                gameWebView.evaluateJavascript("window.onRewardEarned && window.onRewardEarned();", null)
                            }
                        }
                    }
                } catch (error: Throwable) {
                    rewardedAd = null
                    Log.e(TAG, "Rewarded show failed safely", error)
                    if (::gameWebView.isInitialized && !isDestroyed) {
                        gameWebView.evaluateJavascript("window.onRewardUnavailable && window.onRewardUnavailable();", null)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        try { adView?.resume() } catch (error: Throwable) { Log.w(TAG, "Banner resume failed", error) }
    }

    override fun onPause() {
        try { adView?.pause() } catch (error: Throwable) { Log.w(TAG, "Banner pause failed", error) }
        super.onPause()
    }

    override fun onDestroy() {
        try { adView?.destroy() } catch (error: Throwable) { Log.w(TAG, "Banner destroy failed", error) }
        adView = null
        if (::gameWebView.isInitialized) {
            try {
                gameWebView.removeJavascriptInterface("Android")
                gameWebView.stopLoading()
                gameWebView.destroy()
            } catch (error: Throwable) {
                Log.w(TAG, "WebView cleanup failed", error)
            }
        }
        super.onDestroy()
    }
}
