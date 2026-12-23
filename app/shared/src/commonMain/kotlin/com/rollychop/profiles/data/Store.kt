package com.rollychop.profiles.data

import com.rollychop.profiles.model.PayAction

/** A purchase the app store holds for us. The order id travels with it, so it finds its way back after any crash. */
class Bought(val orderId: String, val token: String)

sealed interface StoreAnswer {
    class Done(val bought: Bought) : StoreAnswer
    /** The person closed the store's sheet. */
    data object Closed : StoreAnswer
    class Failed(val message: String) : StoreAnswer
}

/** Google Play Billing on Android copies that came from Google Play. Nothing it says counts until our server has checked it. */
interface Store {
    suspend fun buy(p: PayAction.Play): StoreAnswer
    /** Everything paid or pending that the server has not finished yet. Null when the store does not answer. */
    suspend fun owned(): List<Bought>?
    /** Called when a slow payment lands while the app is open. */
    var onChange: () -> Unit
}
