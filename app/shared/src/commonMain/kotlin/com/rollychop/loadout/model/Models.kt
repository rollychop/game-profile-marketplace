package com.rollychop.loadout.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

@Serializable data class GameInfo(val id: String, val name: String, val ranks: List<String> = emptyList())

@Serializable
data class AppConfig(
    val games: List<GameInfo> = emptyList(),
    val loginTypes: List<String> = emptyList(),
    val supportUrl: String = "",
    val handoverHours: Int = 12,
    val minAppVersion: Int = 1,
    val adsEnabled: Boolean = false,
)

@Serializable data class Stat(val label: String, val value: String)
@Serializable data class Picture(val url: String, val w: Int, val h: Int)

@Serializable
data class Card(
    val id: Int,
    val code: String,
    val game: String,
    val gameName: String,
    val title: String,
    val price: Int,
    val mrp: Int? = null,
    val status: String = "available",
    val stats: List<Stat> = emptyList(),
    val chips: List<String> = emptyList(),
    val loginTypes: List<String> = emptyList(),
    val thumb: String? = null,
    val image: Picture? = null,
    val checkedAt: Long? = null,
    val createdAt: Long = 0,
) {
    val sold get() = status == "sold"
    val reserved get() = status == "reserved"
}

@Serializable data class Group(val title: String, val items: List<String>)
@Serializable data class Ownership(val label: String, val answer: String)

@Serializable
data class Detail(
    val id: Int,
    val code: String,
    val game: String,
    val gameName: String,
    val title: String,
    val price: Int,
    val mrp: Int? = null,
    val status: String = "available",
    val stats: List<Stat> = emptyList(),
    val chips: List<String> = emptyList(),
    val loginTypes: List<String> = emptyList(),
    val thumb: String? = null,
    val image: Picture? = null,
    val checkedAt: Long? = null,
    val createdAt: Long = 0,
    val description: String = "",
    val images: List<Picture> = emptyList(),
    val facts: List<Stat> = emptyList(),
    val groups: List<Group> = emptyList(),
    val ownership: List<Ownership> = emptyList(),
    val similar: List<Card> = emptyList(),
) {
    fun card() = Card(id, code, game, gameName, title, price, mrp, status, stats, chips, loginTypes, thumb, image, checkedAt, createdAt)
}

@Serializable data class Page(val items: List<Card>, val total: Int, val nextOffset: Int? = null)

/** Where a server-driven element leads. Unknown types do nothing, so an old app never crashes on a new link. */
@Serializable
data class Link(
    val type: String = "",
    val game: String? = null,
    val minPrice: Int? = null,
    val maxPrice: Int? = null,
    val sort: String? = null,
    val id: Int? = null,
    val url: String? = null,
)

@Serializable data class BudgetChip(val label: String, val link: Link)
@Serializable data class GameCount(val id: String, val name: String, val count: Int)

/** One block of the home page. New `type` values reach old apps as [Unknown] and are skipped. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface Section {
    val id: String

    @Serializable @SerialName("hero")
    data class Hero(override val id: String, val title: String, val body: String, val cta: String, val image: String = "", val link: Link) : Section
    @Serializable @SerialName("game_switch")
    data class Games(override val id: String, val games: List<GameCount>) : Section
    @Serializable @SerialName("budget_chips")
    data class Budget(override val id: String, val title: String, val chips: List<BudgetChip>) : Section
    @Serializable @SerialName("listing_rail")
    data class Rail(override val id: String, val title: String, val items: List<Card>, val query: Link = Link()) : Section
    @Serializable @SerialName("listing_list")
    data class Listings(override val id: String, val title: String, val items: List<Card>, val query: Link = Link()) : Section
    @Serializable @SerialName("notice")
    data class Notice(override val id: String, val title: String, val body: String, val tone: String = "info") : Section
    @Serializable @SerialName("ad_slot")
    data class Ad(override val id: String, val placement: String) : Section
    @Serializable
    data class Unknown(override val id: String = "") : Section
}

@Serializable data class Home(val sections: List<Section>)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface PayAction {
    /** Any hosted gateway: Razorpay, PhonePe or the test one. */
    @Serializable @SerialName("open_url") data class OpenUrl(val url: String) : PayAction
    @Serializable @SerialName("upi_qr")
    data class Upi(val payeeName: String, val vpa: String, val amount: Int, val note: String, val uri: String, val qr: List<String>, val reviewHours: Int) : PayAction
    @Serializable data class Unknown(val none: String = "") : PayAction
}

@Serializable data class OrderEvent(val status: String, val note: String = "", val at: Long)

@Serializable
data class Order(
    val id: String,
    val code: String,
    val amount: Int,
    val status: String,
    val note: String = "",
    val createdAt: Long,
    val expiresAt: Long? = null,
    val listing: Card,
    val payment: PayAction? = null,
    val canSubmitUtr: Boolean = false,
    val utrLast4: String? = null,
    val handoverHours: Int = 12,
    val hasLogin: Boolean = false,
    val events: List<OrderEvent> = emptyList(),
) {
    val active get() = status in setOf("reserved", "submitted", "paid", "ready", "disputed", "refund_due")
}

@Serializable data class Orders(val items: List<Order>)
@Serializable data class Credentials(val loginType: String, val username: String, val password: String, val notes: String = "")
@Serializable data class Note(val id: Int, val type: String, val title: String, val body: String, val link: String? = null, val readAt: Long? = null, val createdAt: Long)
@Serializable data class Inbox(val items: List<Note>, val unread: Int)
@Serializable data class CodeSent(val identifier: String, val resendIn: Int = 30, val devCode: String? = null)
@Serializable data class User(val id: String, val identifier: String)
@Serializable data class Session(val token: String, val user: User)

@Serializable
data class Filters(
    val game: String? = null,
    val minPrice: Int? = null,
    val maxPrice: Int? = null,
    val minLevel: Int? = null,
    val ranks: Set<String> = emptySet(),
    val logins: Set<String> = emptySet(),
    val hideSold: Boolean = false,
    val q: String = "",
    val sort: String = "newest",
) {
    /** How many filters the sheet controls are active. Game and search have their own controls. */
    val count get() = listOf(minPrice != null || maxPrice != null, minLevel != null, ranks.isNotEmpty(), logins.isNotEmpty(), hideSold).count { it }
}
val SORTS = listOf("newest" to "Newest", "price_asc" to "Price: low to high", "price_desc" to "Price: high to low", "level_desc" to "Highest level")
