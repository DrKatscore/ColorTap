package com.drkats.colortap

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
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
    private lateinit var rootLayout: LinearLayout
    private lateinit var gameWebView: WebView
    private var adView: AdView? = null
    private lateinit var consentInformation: ConsentInformation
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private val adsInitializationStarted = AtomicBoolean(false)
    @Volatile private var adsCanLoad = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            webChromeClient = WebChromeClient()
            addJavascriptInterface(GameAdBridge(), "Android")
        }
        rootLayout.addView(gameWebView)
        setContentView(rootLayout)
        gameWebView.loadUrl("file:///android_asset/index.html")
        // Ads are deliberately isolated from screen creation. An ad SDK failure
        // must never prevent the game WebView from launching.
        try {
            requestConsentAndInitializeAds()
        } catch (_: Exception) {
            adsCanLoad = false
        }
    }

    private fun requestConsentAndInitializeAds() {
        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val params = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this, params,
            {
                if (isFinishing || isDestroyed) return@requestConsentInfoUpdate
                try {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                        initializeAdsIfAllowed()
                    }
                } catch (_: Exception) {
                    initializeAdsIfAllowed()
                }
            },
            { initializeAdsIfAllowed() }
        )
        initializeAdsIfAllowed()
    }

    private fun initializeAdsIfAllowed() {
        if (!::consentInformation.isInitialized || !consentInformation.canRequestAds()) return
        if (!adsInitializationStarted.compareAndSet(false, true)) return
        adsCanLoad = true
        try {
            MobileAds.initialize(this) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    try {
                        attachBannerSafely()
                        loadInterstitial()
                        loadRewarded()
                    } catch (_: Exception) {
                        // Keep the game running if an ad view cannot be created.
                    }
                }
            }
        } catch (_: Exception) {
            adsCanLoad = false
        }
    }

    private fun attachBannerSafely() {
        if (adView != null || isFinishing || isDestroyed) return
        val banner = AdView(this)
        banner.setAdSize(AdSize.BANNER)
        banner.adUnitId = BuildConfig.BANNER_AD_UNIT
        banner.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        adView = banner
        rootLayout.addView(banner)
        banner.loadAd(AdRequest.Builder().build())
    }

    private fun loadInterstitial() {
        if (!adsCanLoad || isFinishing || isDestroyed) return
        InterstitialAd.load(this, BuildConfig.INTERSTITIAL_AD_UNIT, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitialAd = null }
            })
    }

    private fun loadRewarded() {
        if (!adsCanLoad || isFinishing || isDestroyed) return
        RewardedAd.load(this, BuildConfig.REWARDED_AD_UNIT, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { rewardedAd = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { rewardedAd = null }
            })
    }

    private inner class GameAdBridge {
        @JavascriptInterface fun showInterstitial() {
            runOnUiThread {
                val ad = interstitialAd ?: return@runOnUiThread
                interstitialAd = null
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() { loadInterstitial() }
                    override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                        loadInterstitial()
                    }
                }
                ad.show(this@MainActivity)
            }
        }

        @JavascriptInterface fun showRewarded() {
            runOnUiThread {
                val ad = rewardedAd
                if (ad == null) {
                    gameWebView.evaluateJavascript("window.onRewardUnavailable && window.onRewardUnavailable();", null)
                    loadRewarded()
                    return@runOnUiThread
                }
                rewardedAd = null
                ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() { loadRewarded() }
                    override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) {
                        gameWebView.evaluateJavascript("window.onRewardUnavailable && window.onRewardUnavailable();", null)
                        loadRewarded()
                    }
                }
                ad.show(this@MainActivity) {
                    gameWebView.post {
                        gameWebView.evaluateJavascript("window.onRewardEarned && window.onRewardEarned();", null)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        adView?.resume()
    }

    override fun onPause() {
        adView?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        adView?.destroy()
        adView = null
        if (::gameWebView.isInitialized) {
            gameWebView.removeJavascriptInterface("Android")
            gameWebView.stopLoading()
            gameWebView.destroy()
        }
        super.onDestroy()
    }
}
