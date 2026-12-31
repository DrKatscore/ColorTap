package com.example.colortap

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback

class MainActivity : AppCompatActivity() {
    private lateinit var gameWebView: WebView
    private lateinit var adView: AdView
    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        MobileAds.initialize(this) {}
        gameWebView = findViewById(R.id.gameWebView)
        adView = findViewById(R.id.adView)
        gameWebView.settings.javaScriptEnabled = true
        gameWebView.settings.domStorageEnabled = true
        gameWebView.settings.allowFileAccess = true
        gameWebView.webChromeClient = WebChromeClient()
        gameWebView.addJavascriptInterface(GameAdBridge(), "Android")
        gameWebView.loadUrl("file:///android_asset/index.html")
        adView.loadAd(AdRequest.Builder().build())
        loadInterstitial()
        loadRewarded()
    }

    private fun loadInterstitial() {
        InterstitialAd.load(this, "ca-app-pub-3940256099942544/1033173712",
            AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) { interstitialAd = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { interstitialAd = null }
            })
    }

    private fun loadRewarded() {
        RewardedAd.load(this, "ca-app-pub-3940256099942544/5224354917",
            AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { rewardedAd = ad }
                override fun onAdFailedToLoad(error: LoadAdError) { rewardedAd = null }
            })
    }

    private inner class GameAdBridge {
        @JavascriptInterface fun showInterstitial() {
            runOnUiThread {
                interstitialAd?.let { ad ->
                    ad.fullScreenContentCallback = object : com.google.android.gms.ads.FullScreenContentCallback() {
                        override fun onAdDismissedFullScreenContent() { interstitialAd = null; loadInterstitial() }
                        override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) { interstitialAd = null; loadInterstitial() }
                    }
                    ad.show(this@MainActivity)
                }
            }
        }

        @JavascriptInterface fun showRewarded() {
            runOnUiThread {
                val ad = rewardedAd
                if (ad == null) {
                    gameWebView.evaluateJavascript("if(window.onRewardUnavailable)window.onRewardUnavailable();", null)
                    loadRewarded()
                    return@runOnUiThread
                }
                rewardedAd = null
                ad.fullScreenContentCallback = object : com.google.android.gms.ads.FullScreenContentCallback() {
                    override fun onAdDismissedFullScreenContent() { loadRewarded() }
                    override fun onAdFailedToShowFullScreenContent(error: com.google.android.gms.ads.AdError) { loadRewarded() }
                }
                ad.show(this@MainActivity) {
                    gameWebView.post { gameWebView.evaluateJavascript("if(window.onRewardEarned)window.onRewardEarned();", null) }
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