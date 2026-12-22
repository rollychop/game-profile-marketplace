package com.rollychop.loadout.data

import com.rollychop.loadout.model.*
import com.rollychop.loadout.shared.Res
import com.rollychop.loadout.util.now
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlin.random.Random

/**
 * Runs the whole app on the phone with dummy data, for test builds that have no server.
 * It follows the backend's rules closely enough to try every screen. No real money or account is involved.
 */
class DemoApi(private val latency: Long = 350, internal var step: Long = 6_000) : Api {
    @Serializable data class Bundle(val config: AppConfig, val home: Home, val listings: List<Detail>)

    private var data: Bundle? = null
    private val lock = Mutex()
    private val orders = mutableListOf<Order>()
    private val notes = mutableListOf<Note>()
    private val readyAt = mutableMapOf<String, Long>()

    private suspend fun load(): Bundle = lock.withLock {
        data ?: AppJson.decodeFromString<Bundle>(
            Regex("\"demo:([a-z0-9-]+\\.webp)\"").replace(Res.readBytes("files/demo/demo.json").decodeToString()) { "\"${Res.getUri("files/demo/${it.groupValues[1]}")}\"" },
        ).let { b ->
            // Shift dates so the dummy data always looks recent.
            val shift = now() - b.listings.maxOf { it.createdAt } - 3_600_000
            fun Card.fresh() = copy(createdAt = createdAt + shift, checkedAt = checkedAt?.plus(shift))
            b.copy(
                listings = b.listings.map { it.copy(createdAt = it.createdAt + shift, checkedAt = it.checkedAt?.plus(shift), similar = it.similar.map { c -> c.fresh() }) },
                home = Home(b.home.sections.map {
                    when (it) {
                        is Section.Rail -> it.copy(items = it.items.map { c -> c.fresh() })
                        is Section.Listings -> it.copy(items = it.items.map { c -> c.fresh() })
                        else -> it
                    }
                }),
            )
        }.also { data = it }
    }

    private fun state(id: Int, base: String) = when {
        orders.any { it.listing.id == id && it.status in setOf("paid", "ready", "completed", "disputed") } -> "sold"
        orders.any { it.listing.id == id && it.status in setOf("reserved", "submitted") } -> "reserved"
        else -> base
    }
    private fun Card.live() = copy(status = state(id, status))
    private suspend fun cards() = load().listings.map { it.card().live() }

    override suspend fun config(): AppConfig = load().config
    override suspend fun home(): Home {
        delay(latency)
        return Home(load().home.sections.map {
            when (it) {
                is Section.Rail -> it.copy(items = it.items.map { c -> c.live() })
                is Section.Listings -> it.copy(items = it.items.map { c -> c.live() })
                else -> it
            }
        })
    }

    override suspend fun listings(f: Filters, offset: Int, limit: Int): Page {
        delay(latency)
        val words = f.q.lowercase().split(' ').filter { it.isNotBlank() }
        val details = load().listings.associateBy { it.id }
        val hit = cards().filter { c ->
            val level = c.stats.first().value.toIntOrNull() ?: 0
            val text = (listOf(c.code, c.title, c.gameName, c.stats[1].value) + details.getValue(c.id).groups.flatMap { it.items }).joinToString(" ").lowercase()
            (f.game == null || c.game == f.game) && c.price >= (f.minPrice ?: 0) && c.price <= (f.maxPrice ?: Int.MAX_VALUE) && level >= (f.minLevel ?: 0) &&
                (f.ranks.isEmpty() || c.stats[1].value in f.ranks) && (f.logins.isEmpty() || c.loginTypes.any { it in f.logins }) && !(f.hideSold && c.sold) && words.all { it in text }
        }.let { l ->
            when (f.sort) {
                "price_asc" -> l.sortedBy { it.price }
                "price_desc" -> l.sortedByDescending { it.price }
                "level_desc" -> l.sortedByDescending { it.stats.first().value.toIntOrNull() ?: 0 }
                else -> l.sortedByDescending { it.createdAt }
            }
        }.sortedBy { it.sold }
        val items = hit.drop(offset).take(limit)
        return Page(items, hit.size, (offset + items.size).takeIf { it < hit.size })
    }

    override suspend fun byIds(ids: List<Int>) = cards().filter { it.id in ids }
    override suspend fun listing(id: Int): Detail {
        delay(latency)
        val d = load().listings.find { it.id == id } ?: throw ApiException("not_found", "This profile is no longer listed.")
        return d.copy(status = state(id, d.status), similar = d.similar.map { it.live() })
    }

    override suspend fun requestCode(identifier: String): CodeSent {
        delay(latency)
        val s = identifier.trim()
        if (!s.contains('@') && s.count { it.isDigit() } < 10) throw ApiException("bad_identifier", "Enter an email or a 10-digit Indian mobile number.")
        return CodeSent(s, 30, "123456")
    }
    override suspend fun verify(identifier: String, code: String): Session {
        delay(latency)
        if (code != "123456") throw ApiException("code_wrong", "That code is not right.")
        return Session("demo", User("demo", identifier))
    }
    override suspend fun signOut() = Unit

    private fun put(o: Order) = o.also { n -> orders.indexOfFirst { it.id == n.id }.let { if (it < 0) orders.add(0, n) else orders[it] = n } }
    private fun find(id: String) = orders.find { it.id == id } ?: throw ApiException("not_found", "Order not found.")
    private fun Order.to(status: String, note: String = "") =
        put(copy(status = status, note = note, payment = payment.takeIf { status == "reserved" }, canSubmitUtr = canSubmitUtr && status == "reserved", events = events + OrderEvent(status, note, now())))
    private fun tell(o: Order, title: String, body: String) { notes.add(0, Note(notes.size + 1, "order", title, body, "order/${o.id}", null, now())) }

    override suspend fun createOrder(listingId: Int, price: Int): Order {
        delay(latency)
        tick()
        orders.find { it.status == "reserved" || it.status == "submitted" }?.let {
            if (it.listing.id == listingId) return it
            throw ApiException("open_order", "You already have an unpaid order. Pay for it or cancel it first.", it.id)
        }
        val card = cards().first { it.id == listingId }
        if (card.sold) throw ApiException("sold", "Someone else bought this one. You were not charged.")
        val id = "demo-${Random.nextInt(100_000, 999_999)}"
        val code = "LD-${Random.nextInt(0x10000, 0xFFFFF).toString(16).uppercase()}"
        // Alternates, so a tester sees both checkouts.
        val upi = orders.size % 2 == 0
        val action = if (upi) PayAction.Upi("Loadout Test", "test@example", card.price, code, "upi://pay?pa=test@example&pn=Loadout%20Test&am=${card.price}.00&cu=INR", QR, 2) else PayAction.OpenUrl("demo:$id")
        return put(Order(id, code, card.price, "reserved", createdAt = now(), expiresAt = now() + (if (upi) 15 else 10) * 60_000L, listing = card, payment = action, canSubmitUtr = upi, events = listOf(OrderEvent("reserved", "", now()))))
    }

    /** Plays the admin's part: approves a UTR after 6 seconds and hands over a login 6 seconds later. */
    private fun tick() {
        for (o in orders.toList()) {
            val since = now() - o.events.last().at
            when {
                o.status == "reserved" && now() > (o.expiresAt ?: Long.MAX_VALUE) -> o.to("expired", "The hold ran out before payment.")
                o.status == "submitted" && since > step -> { o.to("paid"); tell(o, "Payment received", "Order ${o.code}: we are preparing your login.") }
                o.status == "paid" && since > step -> { put(o.to("ready").copy(hasLogin = true)); tell(o, "Your login is ready", "Open order ${o.code} to see it.") }
            }
        }
    }

    fun payDemo(id: String, ok: Boolean) {
        val o = find(id)
        if (ok) { o.to("paid"); tell(o, "Payment received", "Order ${o.code}: we are preparing your login.") }
        else put(o.copy(events = o.events + OrderEvent("payment_failed", "The payment did not go through. You can try again.", now())))
    }

    override suspend fun orders(): List<Order> { delay(latency); tick(); return orders.toList() }
    override suspend fun order(id: String): Order { tick(); return find(id) }
    override suspend fun submitUtr(id: String, utr: String): Order {
        delay(latency)
        if (utr.length != 12) throw ApiException("utr_format", "A UTR is 12 digits.")
        if (utr == "000000000000") throw ApiException("utr_used", "This UTR is already on another order. Check it or contact support.")
        return put(find(id).to("submitted").copy(utrLast4 = utr.takeLast(4)))
    }
    override suspend fun cancel(id: String): Order { delay(latency); return find(id).to("cancelled", "You cancelled this order.") }
    override suspend fun reveal(id: String): Credentials { delay(latency); find(id); return Credentials("Google", "demo.player@example.com", "Demo-Pass-42", "1. Sign in with the login type above.\n2. Change the password.\n3. Add your own recovery phone.") }
    override suspend fun finish(id: String, works: Boolean, problem: String): Order { delay(latency); return put(find(id).to(if (works) "completed" else "disputed", problem).copy(hasLogin = true)) }
    override suspend fun inbox(): Inbox { delay(latency); tick(); return Inbox(notes.toList(), notes.count { it.readAt == null }) }
    override suspend fun markRead() { for (i in notes.indices) notes[i] = notes[i].copy(readAt = notes[i].readAt ?: now()) }

    private companion object {
        /** A QR-like pattern. It is not a real code, so nobody can pay it by accident. */
        val QR: List<String> = List(29) { y ->
            buildString {
                for (x in 0 until 29) {
                    val fx = if (x > 21) x - 22 else x
                    val fy = if (y > 21) y - 22 else y
                    val finder = (x < 7 || x > 21) && (y < 7 || y > 21) && !(x > 21 && y > 21)
                    append(if (finder) { if (fx == 0 || fx == 6 || fy == 0 || fy == 6 || (fx in 2..4 && fy in 2..4)) '1' else '0' } else if ((x * 7 + y * 13 + x * y) % 5 < 2) '1' else '0')
                }
            }
        }
    }
}
