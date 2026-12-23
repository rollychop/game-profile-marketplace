package com.rollychop.profiles.android

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.*
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClient.ProductType
import com.rollychop.profiles.data.Bought
import com.rollychop.profiles.data.Store
import com.rollychop.profiles.data.StoreAnswer
import com.rollychop.profiles.model.PayAction
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class PlayStore(context: Context, private val activity: () -> Activity?) : Store {
    override var onChange: () -> Unit = {}
    /** The purchase sheet that is open now. Anything that arrives without one is a slow payment landing. */
    private var sheet: CompletableDeferred<Pair<BillingResult, List<Purchase>>>? = null
    private val one = Mutex()

    private val client = BillingClient.newBuilder(context)
        .setListener { result, purchases ->
            val open = sheet
            if (open == null || !open.complete(result to purchases.orEmpty())) onChange()
        }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private suspend fun ready(): Boolean {
        if (client.isReady) return true
        val done = CompletableDeferred<Boolean>()
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) { done.complete(result.responseCode == BillingResponseCode.OK) }
            override fun onBillingServiceDisconnected() { done.complete(false) }
        })
        return withTimeoutOrNull(10_000) { done.await() } ?: false
    }

    override suspend fun buy(p: PayAction.Play): StoreAnswer {
        // A sheet that never answered must not block the next one.
        sheet?.let { if (it.complete(BillingResult.newBuilder().setResponseCode(BillingResponseCode.USER_CANCELED).build() to emptyList())) onChange() }
        return one.withLock { withContext(Dispatchers.Main) { open(p) } }
    }

    private suspend fun open(p: PayAction.Play): StoreAnswer {
        if (!ready()) return StoreAnswer.Failed("Google Play is not answering. Check that you are signed in to it, then try again.")
        val product = product(p.productId) ?: return StoreAnswer.Failed("Google Play does not sell this price yet. You were not charged.")
        val offer = product.oneTimePurchaseOfferDetailsList?.firstOrNull() ?: product.oneTimePurchaseOfferDetails
        // Google holds its own price list. A mismatch means a mistake in it, or another country.
        if (offer == null || offer.priceCurrencyCode != "INR" || offer.priceAmountMicros != p.amount * 1_000_000L)
            return StoreAnswer.Failed("Google Play shows a different price than we do, so we stopped. You were not charged.")
        val screen = activity() ?: return StoreAnswer.Closed
        val item = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(product).apply { offer.offerToken?.let { setOfferToken(it) } }.build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(item)).setObfuscatedAccountId(p.accountId).setObfuscatedProfileId(p.profileId).build()
        val answer = CompletableDeferred<Pair<BillingResult, List<Purchase>>>()
        sheet = answer
        try {
            val opened = client.launchBillingFlow(screen, params)
            if (opened.responseCode != BillingResponseCode.OK) return failed(opened)
            val (result, purchases) = answer.await()
            if (result.responseCode != BillingResponseCode.OK) return failed(result)
            val all = purchases.mapNotNull { it.bought() }
            // Another order's payment can land while this sheet is open.
            if (all.any { it.orderId != p.profileId }) onChange()
            return all.find { it.orderId == p.profileId }?.let { StoreAnswer.Done(it) } ?: StoreAnswer.Failed("Google Play is still working on it. If you paid, it shows here soon. Don't pay again.")
        } finally {
            sheet = null
        }
    }

    private fun failed(r: BillingResult): StoreAnswer = when (r.responseCode) {
        BillingResponseCode.USER_CANCELED -> StoreAnswer.Closed
        BillingResponseCode.ITEM_ALREADY_OWNED -> { onChange(); StoreAnswer.Failed("Google Play is still finishing an earlier payment of this price. Try again in a few minutes.") }
        BillingResponseCode.NETWORK_ERROR, BillingResponseCode.SERVICE_DISCONNECTED, BillingResponseCode.SERVICE_UNAVAILABLE -> { onChange(); StoreAnswer.Failed("Google Play lost its connection. If you paid, it shows here soon.") }
        BillingResponseCode.BILLING_UNAVAILABLE -> StoreAnswer.Failed("Google Play can't take payments on this phone. Check that you are signed in to it.")
        else -> { onChange(); StoreAnswer.Failed("Google Play could not finish the payment.") }
    }

    private suspend fun product(id: String): ProductDetails? {
        val query = QueryProductDetailsParams.newBuilder().setProductList(listOf(QueryProductDetailsParams.Product.newBuilder().setProductId(id).setProductType(ProductType.INAPP).build())).build()
        val done = CompletableDeferred<ProductDetails?>()
        client.queryProductDetailsAsync(query) { _, found -> done.complete(found.productDetailsList.firstOrNull()) }
        return withTimeoutOrNull(15_000) { done.await() }
    }

    override suspend fun owned(): List<Bought>? = withContext(Dispatchers.Main) {
        if (!ready()) return@withContext null
        val done = CompletableDeferred<List<Bought>?>()
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(ProductType.INAPP).build()) { result, purchases ->
            done.complete(if (result.responseCode == BillingResponseCode.OK) purchases.mapNotNull { it.bought() } else null)
        }
        withTimeoutOrNull(15_000) { done.await() }
    }

    /** The order id was put on the purchase when the sheet opened. */
    private fun Purchase.bought() = accountIdentifiers?.obfuscatedProfileId?.let { Bought(it, purchaseToken) }
}
