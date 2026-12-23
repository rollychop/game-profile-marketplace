package com.rollychop.profiles.android

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.libraries.ads.mobile.sdk.MobileAds
import com.google.android.libraries.ads.mobile.sdk.common.LoadAdError
import com.google.android.libraries.ads.mobile.sdk.common.RequestConfiguration
import com.google.android.libraries.ads.mobile.sdk.initialization.InitializationConfig
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAd
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoader
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdLoaderCallback
import com.google.android.libraries.ads.mobile.sdk.nativead.NativeAdRequest
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentInformation.PrivacyOptionsRequirementStatus
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.rollychop.profiles.data.AdAnswer
import com.rollychop.profiles.data.AdSource
import com.rollychop.profiles.model.AdSpec
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** AdMob runs the auction. Meta and other networks bid in it once they are added in the AdMob account; the app needs only their library. */
class AdMobAds(private val context: Context, private val activity: () -> Activity?) : AdSource {
    override val network = "admob"
    override val choices = MutableStateFlow(false)
    override val last = MutableStateFlow("")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val consent by lazy { UserMessagingPlatform.getConsentInformation(context) }
    private var asked = false
    private var started = false
    /** One at a time, so a change of settings cannot open a second question or start the library twice. */
    private val turn = Mutex()

    override fun load(spec: AdSpec, calm: () -> Boolean, done: (AdAnswer) -> Unit) {
        scope.launch {
            val unit = if (spec.test || BuildConfig.SAMPLE_ADS) TEST_UNIT else spec.unit
            // An ad library that breaks must never take the app down with it.
            last.value = "loading"
            val answer = runCatching {
                val may = turn.withLock { allowed(calm).also { if (it) start(spec) } }
                if (!may) { last.value = "waiting for the consent question or the network"; AdAnswer.NotNow } else fetch(unit)?.let { AdAnswer.Ready(AdMobAd(it)) } ?: AdAnswer.None
            }.getOrElse { last.value = "error, ${it.message}"; AdAnswer.None }
            done(answer)
        }
    }

    /** Where the law asks for it, Google's form collects a yes or no first. Nothing is loaded before that. */
    private suspend fun allowed(calm: () -> Boolean): Boolean {
        if (!asked) {
            val on = activity() ?: return false
            val known = withTimeoutOrNull(20_000) { answer<Boolean> { reply -> consent.requestConsentInfoUpdate(on, ConsentRequestParameters.Builder().build(), { reply(true) }, { reply(false) }) } } == true
            if (known && consent.consentStatus == ConsentInformation.ConsentStatus.REQUIRED) {
                // The form is fetched first, because the person may have moved on to a payment by the time it is here.
                val form = withTimeoutOrNull(20_000) { answer<ConsentForm?> { reply -> UserMessagingPlatform.loadConsentForm(context, { reply(it) }, { reply(null) }) } } ?: return false
                val now = activity()
                if (now == null || !calm()) return false
                answer<Unit> { reply -> form.show(now) { reply(Unit) } }
            }
            asked = known
            choices.value = consent.privacyOptionsRequirementStatus == PrivacyOptionsRequirementStatus.REQUIRED
        }
        // The sample account has no form of its own, so its answer says nothing.
        return BuildConfig.SAMPLE_ADS || consent.canRequestAds()
    }

    /** Waits for a callback. A second call of it is ignored instead of crashing. */
    private suspend fun <T> answer(start: ((T) -> Unit) -> Unit): T = CompletableDeferred<T>().let { d -> start { d.complete(it) }; d.await() }

    private suspend fun start(spec: AdSpec) {
        val rules = RequestConfiguration.Builder()
            .setMaxAdContentRating(RequestConfiguration.MaxAdContentRating.MAX_AD_CONTENT_RATING_T)
            .setPublisherPrivacyPersonalizationState(if (spec.personalised) RequestConfiguration.PublisherPrivacyPersonalizationState.DEFAULT else RequestConfiguration.PublisherPrivacyPersonalizationState.DISABLED)
            .build()
        if (started) { MobileAds.setRequestConfiguration(rules); return }
        val ready = CompletableDeferred<Unit>()
        withContext(Dispatchers.IO) {
            MobileAds.initialize(context, InitializationConfig.Builder(BuildConfig.ADMOB_APP_ID).setRequestConfiguration(rules).build()) { ready.complete(Unit) }
        }
        started = true
        // Bidders join the auction only after they have started. A slow one must not hold up everyone else.
        withTimeoutOrNull(8_000) { ready.await() }
    }

    private suspend fun fetch(unit: String): NativeAd? {
        val result = CompletableDeferred<NativeAd?>()
        val request = NativeAdRequest.Builder(unit, listOf(NativeAd.NativeAdType.NATIVE)).build()
        NativeAdLoader.load(request, object : NativeAdLoaderCallback {
            // Too late or twice: nobody will show it, so it is let go.
            override fun onNativeAdLoaded(nativeAd: NativeAd) { if (result.complete(nativeAd)) last.value = "loaded" else nativeAd.destroy() }
            override fun onAdFailedToLoad(adError: LoadAdError) { Log.i("Ads", "No ad: $adError"); last.value = "none, ${adError.code}: ${adError.message}"; result.complete(null) }
        })
        return withTimeoutOrNull(60_000) { result.await() } ?: null.also { if (result.complete(null)) last.value = "none, no answer in a minute" }
    }

    override fun openChoices() { activity()?.let { UserMessagingPlatform.showPrivacyOptionsForm(it) { } } }

    private companion object {
        /** Google's public sample for native ads. */
        const val TEST_UNIT = "ca-app-pub-3940256099942544/2247696110"
    }
}
