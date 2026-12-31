package com.drkats.colortap

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.Toast
import com.google.android.gms.ads.AdRequest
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
    private lateinit var gameWebView: WebView
    private lateinit var adView: AdView
    private lateinit var consentInformation: ConsentInformation
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private val adsInitializationStarted = AtomicBoolean(false)
    private var adsCanLoad = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        gameWebView = findViewById(R.id.gameWebView)
        adView = findViewById(R.id.adView)
        gameWebView.settings.javaScriptEnabled = true
        gameWebView.settings.domStorageEnabled = true
        gameWebView.settings.allowFileAccess = true
        gameWebView.settings.allowContentAccess = false
        gameWebView.webChromeClient = WebChromeClient()
        gameWebView.addJavascriptInterface(GameAdBridge(), "Android")
        gameWebView.loadUrl("file:///android_asset/index.html")
        requestConsentAndInitializeAds()
    }

    private fun requestConsentAndInitializeAds() {
        consentInformation = UserMessagingPlatform.getConsentInformation(this)
        val params = ConsentRequestParameters.Builder().build()
        consentInformation.requestConsentInfoUpdate(
            this,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(this) {
                    initializeAdsIfAllowed()
                }
            },
            {
                // Respect the SDK's current consent state even if the update request fails.
                initializeAdsIfAllowed()
            }
        )
        // The SDK may already have a valid consent state from an earlier session.
        initializeAdsIfAllowed()
    }

    private fun initializeAdsIfAllowed() {
        if (!::consentInformation.isInitialized || !consentInformation.canRequestAds()) return
        if (!adsInitializationStarted.compareAndSet(false, true)) return
        adsCanLoad = true
        MobileAds.initialize(this) {
            runOnUiThread {
                adView.adUnitId = BuildConfig.BANNER_AD_UNIT
                adView.loadAd(AdRequest.Builder().build())
                loadInterstitial()
                loadRewarded()
            }
        }
    }

    private fun loadInterstitial() {
        if (!adsCanLoad) return
        InterstitialAd.load(this, BuildConfig.INTERSTITIAL_AD_UNIT, AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitialAd = null }
            })
    }

    private fun loadRewarded() {
        if (!adsCanLoad) return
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

    override fun onResume() { super.onResume(); if (::adView.isInitialized) adView.resume() }
    override fun onPause() { if (::adView.isInitialized) adView.pause(); super.onPause() }
    override fun onDestroy() {
        if (::adView.isInitialized) adView.destroy()
        if (::gameWebView.isInitialized) gameWebView.destroy()
        super.onDestroy()
    }
}
