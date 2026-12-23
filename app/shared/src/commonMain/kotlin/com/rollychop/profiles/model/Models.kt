package com.rollychop.profiles.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator

/** A profile field people can filter by. [kind] is number, choice or yesno. */
@Serializable data class FieldFilter(val key: String, val label: String, val kind: String = "", val options: List<String> = emptyList())
@Serializable data class GameInfo(val id: String, val name: String, val ranks: List<String> = emptyList(), val mode: String = "showcase", val filters: List<FieldFilter> = emptyList())

/** The app's look, set in the CMS. A missing or broken value falls back to the built-in look. */
@Serializable
data class ThemeSpec(
    val colors: Map<String, String> = emptyMap(),
    val corner: Int = 4,
    val buttonCorner: Int = 4,
    val textScale: Float = 1f,
    val spacing: Float = 1f,
    val ticket: Boolean = true,
)

@Serializable
data class AppConfig(
    val appName: String = "Game Profiles",
    val tabs: List<String> = listOf("home", "browse", "events", "saved", "orders"),
    val theme: ThemeSpec = ThemeSpec(),
    /** Screens this phone should ask the server for. Everything else is native. */
    val screens: List<String> = emptyList(),
    val games: List<GameInfo> = emptyList(),
    val loginTypes: List<String> = emptyList(),
    val supportUrl: String = "",
    val handoverHours: Int = 12,
    val minAppVersion: Int = 1,
    /** The newest version for this copy of the app, or null when nothing is published. */
    val update: AppUpdate? = null,
    /** Null means no ads. */
    val ads: AdSpec? = null,
)

/** How this copy of the app shows ads. [test] asks for the network's own sample ads. */
@Serializable
data class AdSpec(val network: String = "", val test: Boolean = true, val unit: String = "", val personalised: Boolean = false, val browse: Browse? = null) {
    @Serializable data class Browse(val first: Int = 4, val every: Int = 8, val max: Int = 3)
}

/** [url], [size] and [sha256] are only there for copies that install from a file. */
@Serializable data class AppUpdate(val version: Int, val name: String = "", val notes: String = "", val url: String = "", val size: Long = 0, val sha256: String = "")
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
    val forSale: Boolean = false,
    val status: String = "available",
    val stats: List<Stat> = emptyList(),
    val chips: List<String> = emptyList(),
    val awards: List<String> = emptyList(),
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
    val forSale: Boolean = false,
    val status: String = "available",
    val stats: List<Stat> = emptyList(),
    val chips: List<String> = emptyList(),
    val awards: List<String> = emptyList(),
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
    fun card() = Card(id, code, game, gameName, title, price, mrp, forSale, status, stats, chips, awards, loginTypes, thumb, image, checkedAt, createdAt)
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
    val page: String? = null,
)

@Serializable data class BudgetChip(val label: String, val link: Link)
@Serializable data class GameCount(val id: String, val name: String, val count: Int, val mode: String = "showcase")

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
    @Serializable @SerialName("ranking")
    data class Ranking(override val id: String, val title: String, val items: List<Card>, val query: Link = Link()) : Section
    @Serializable @SerialName("events")
    data class Events(override val id: String, val title: String, val items: List<Event>) : Section
    @Serializable @SerialName("blocks")
    data class Blocks(override val id: String, val root: Node) : Section
    @Serializable @SerialName("notice")
    data class Notice(override val id: String, val title: String, val body: String, val tone: String = "info") : Section
    @Serializable @SerialName("ad_slot")
    data class Ad(override val id: String, val placement: String) : Section
    @Serializable
    data class Unknown(override val id: String = "") : Section
}

/**
 * One block of a server-driven screen. All parts are optional, so a new or odd block can never stop the page from loading.
 * docs/SCREENS.md explains each one.
 */
@Serializable
data class Node(
    val type: String = "",
    val children: List<Node> = emptyList(),
    val pad: Int = 0,
    val gap: Int = 0,
    val bg: String? = null,
    val border: Boolean = false,
    val weight: Float = 0f,
    val align: String? = null,
    val scroll: Boolean = false,
    val wrap: Boolean = false,
    val action: Link? = null,
    val text: String = "",
    val style: String = "body",
    val color: String? = null,
    val lines: Int = Int.MAX_VALUE,
    val url: String = "",
    val ratio: Float = 16 / 9f,
    val fit: Boolean = false,
    val label: String? = null,
    val look: String = "main",
    val icon: String? = null,
    val value: Float = 0f,
    val max: Float = 0f,
    val size: Int = 0,
    val name: String = "",
) {
    /** Rows do not count: a part can be squeezed out of sight there. */
    fun has(native: String): Boolean = (type == "native" && name == native) || (type != "row" && children.any { it.has(native) })
}
@Serializable data class ScreenPage(val title: String = "", val root: Node)

@Serializable data class Placing(val player: String, val score: String = "")
/** A free tournament. [player] is the name this person joined with. */
@Serializable
data class Event(
    val id: Int,
    val title: String,
    val game: String = "",
    val gameName: String = "",
    val startsAt: Long,
    val slots: Int,
    val joined: Int,
    val format: String = "",
    val prize: String = "",
    val status: String = "open",
    val image: String? = null,
    val rules: String = "",
    val results: List<Placing> = emptyList(),
    val player: String? = null,
)
@Serializable data class Events(val items: List<Event>)

@Serializable data class Home(val sections: List<Section>)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface PayAction {
    /** Any hosted gateway, or the test one. */
    @Serializable @SerialName("open_url") data class OpenUrl(val url: String) : PayAction
    @Serializable @SerialName("upi_qr")
    data class Upi(val payeeName: String, val vpa: String, val amount: Int, val note: String, val uri: String, val qr: List<String>, val reviewHours: Int) : PayAction
    /** Google Play. [test] means the server pretends to be the store, so no Play account is needed. */
    @Serializable @SerialName("play") data class Play(val productId: String, val accountId: String, val profileId: String, val amount: Int, val test: Boolean = false) : PayAction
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
    /** Milliseconds left when the server answered, so a wrong clock on the phone does not matter. */
    val expiresIn: Long? = null,
    val listing: Card,
    val payment: PayAction? = null,
    /** The app store has a payment that is not decided yet. */
    val paying: Boolean = false,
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
    /** Game fields by key: a lowest number, an option, or true. */
    val fields: Map<String, String> = emptyMap(),
    val q: String = "",
    val sort: String = "newest",
) {
    /** How many filters the sheet controls are active. Game and search have their own controls. */
    val count get() = listOf(minPrice != null || maxPrice != null, minLevel != null, ranks.isNotEmpty(), logins.isNotEmpty(), hideSold).count { it } + fields.size
}
/** Orders by price for games on sale and by worth for the rest. */
val SORTS = listOf("newest" to "Newest", "price_asc" to "Lowest first", "price_desc" to "Highest first", "level_desc" to "Highest level")
