package com.maximasoft.ecoblast.ads

import com.maximasoft.ecoblast.kit.RemoveAds
import android.app.Activity
import android.app.Application
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.ads.AdError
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
import com.maximasoft.ecoblast.BuildConfig
import com.maximasoft.ecoblast.data.ProgressStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * AdMob (banner, interstitial, rewarded) with Google UMP consent first.
 * - Banner: anchored adaptive banner at the bottom of the menu and game screens.
 * - Interstitial: every 2nd level transition, only at that natural break.
 * - Rewarded: always the player's choice (+5 moves, free power-up).
 * - The one-time purchase switches all of it off; rewards then come without a video.
 */
class AdManager(private val app: Application, private val store: ProgressStore) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val consent: ConsentInformation = UserMessagingPlatform.getConsentInformation(app)
    private val initialized = AtomicBoolean(false)
    private val _canRequest = MutableStateFlow(false)
    val canRequestAds: StateFlow<Boolean> = _canRequest.asStateFlow()

    private val _rewardedReady = MutableStateFlow(false)
    val rewardedReady: StateFlow<Boolean> = _rewardedReady.asStateFlow()
    private val banners = ArrayList<Pair<FrameLayout, AdView>>()

    init { RemoveAds.addListener { owned -> if (owned) dropAds() else afterConsent() } }

    private fun dropAds() {
        interstitial = null
        rewarded = null
        for ((box, v) in banners) { box.removeView(v); box.minimumHeight = 0; v.destroy() }
        banners.clear()
    }

    private var interstitial: InterstitialAd? = null
    private var rewarded: RewardedAd? = null
    private var loadingInterstitial = false
    private var loadingRewarded = false

    val privacyOptionsRequired: Boolean
        get() = consent.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    /** Call from the launcher activity: shows the consent form if needed, then starts the SDK. */
    fun gatherConsent(activity: Activity) {
        if (RemoveAds.owned()) return // buyers are never asked about ads and the ads SDK is not started
        val params = ConsentRequestParameters.Builder().build()
        consent.requestConsentInfoUpdate(activity, params, {
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { afterConsent() }
        }, { afterConsent() })
        if (consent.canRequestAds()) afterConsent()
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { }
    }

    private fun afterConsent() {
        if (RemoveAds.owned() || !consent.canRequestAds()) return
        _canRequest.value = true
        if (initialized.getAndSet(true)) return
        scope.launch {
            withContext(Dispatchers.IO) { MobileAds.initialize(app) {} }
            loadInterstitial()
            loadRewarded()
        }
    }

    // ------------------------------------------------------------------ banner

    /** Reserves the banner's height right away (so the board doesn't jump) and loads it after consent. */
    fun bindBanner(activity: ComponentActivity, container: FrameLayout) {
        if (RemoveAds.owned()) return
        val dm = activity.resources.displayMetrics
        val widthDp = (dm.widthPixels / dm.density).toInt()
        val size = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(activity, widthDp)
        container.minimumHeight = size.getHeightInPixels(activity)
        activity.lifecycleScope.launch {
            canRequestAds.first { it }
            if (RemoveAds.owned()) { container.minimumHeight = 0; return@launch }
            val view = AdView(activity)
            view.adUnitId = BuildConfig.AD_BANNER
            view.setAdSize(size)
            container.removeAllViews()
            container.addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
            val entry = container to view
            banners.add(entry)
            view.loadAd(AdRequest.Builder().build())
            activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
                override fun onResume(owner: LifecycleOwner) = view.resume()
                override fun onPause(owner: LifecycleOwner) = view.pause()
                override fun onDestroy(owner: LifecycleOwner) { banners.remove(entry); view.destroy() }
            })
        }
    }

    // ------------------------------------------------------------------ interstitial

    private fun loadInterstitial() {
        if (RemoveAds.owned() || !_canRequest.value || interstitial != null || loadingInterstitial) return
        loadingInterstitial = true
        InterstitialAd.load(app, BuildConfig.AD_INTERSTITIAL, AdRequest.Builder().build(), object : InterstitialAdLoadCallback() {
            override fun onAdLoaded(ad: InterstitialAd) { interstitial = ad; loadingInterstitial = false }
            override fun onAdFailedToLoad(error: LoadAdError) { interstitial = null; loadingInterstitial = false }
        })
    }

    /**
     * Call when the player leaves a finished level (next level, retry or menu). Every 2nd transition
     * shows an interstitial if one is loaded; [then] always runs afterwards.
     */
    fun onLevelTransition(activity: Activity, then: () -> Unit) {
        if (RemoveAds.owned()) { then(); return }
        val n = store.nextTransition()
        val ad = interstitial
        if (n % 2 != 0 || ad == null || !_canRequest.value) {
            loadInterstitial()
            then()
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() { interstitial = null; loadInterstitial(); then() }
            override fun onAdFailedToShowFullScreenContent(error: AdError) { interstitial = null; loadInterstitial(); then() }
        }
        ad.show(activity)
    }

    // ------------------------------------------------------------------ rewarded

    private fun loadRewarded() {
        if (RemoveAds.owned() || !_canRequest.value || rewarded != null || loadingRewarded) return
        loadingRewarded = true
        RewardedAd.load(app, BuildConfig.AD_REWARDED, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) { rewarded = ad; loadingRewarded = false; _rewardedReady.value = true }
            override fun onAdFailedToLoad(error: LoadAdError) { rewarded = null; loadingRewarded = false; _rewardedReady.value = false }
        })
    }

    /** Player-initiated rewarded ad. [onReward] runs only if the reward was earned. */
    fun showRewarded(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit) {
        if (RemoveAds.owned()) { onReward(); return }
        val ad = rewarded
        if (ad == null) { onUnavailable(); loadRewarded(); return }
        var earned = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewarded = null; _rewardedReady.value = false; loadRewarded()
                if (earned) onReward()
            }
            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewarded = null; _rewardedReady.value = false; loadRewarded(); onUnavailable()
            }
        }
        ad.show(activity) { earned = true }
    }
}
