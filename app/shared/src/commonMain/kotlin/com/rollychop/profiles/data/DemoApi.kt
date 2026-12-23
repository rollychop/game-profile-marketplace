package com.rollychop.profiles.data

import com.rollychop.profiles.model.*
import com.rollychop.profiles.shared.Res
import com.rollychop.profiles.util.now
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
    @Serializable data class Bundle(val config: AppConfig, val home: Home, val listings: List<Detail>, val events: List<Event>, val screens: Map<String, ScreenPage?>)

    /** Switches in Settings, so a tester can see these without a server. */
    var down by mutableStateOf(false)
    var layouts by mutableStateOf(false)
    var look by mutableStateOf("Night")
    var ads by mutableStateOf(true)
    /** Which way to pay a new order gets, as the CMS would decide. */
    var pay by mutableStateOf(PAY[0])
    /** 0 no update, 1 optional, 2 required. */
    var update by mutableStateOf(0)
    private suspend fun net(wait: Long = latency) { if (down) throw ApiException("offline", "Can't reach the server. Check your internet and try again."); delay(wait) }

    private var data: Bundle? = null
    private var events = listOf<Event>()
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
                        is Section.Ranking -> it.copy(items = it.items.map { c -> c.fresh() })
                        else -> it
                    }
                }),
            )
        }.also { b ->
            data = b
            val first = b.events.filter { it.status == "open" }.minOf { it.startsAt }
            events = b.events.map { it.copy(startsAt = it.startsAt + ((now() - first) / 86_400_000 + 2) * 86_400_000, joined = it.joined + it.id * 11) }
        }
    }

    private fun state(id: Int, base: String) = when {
        orders.any { it.listing.id == id && it.status in setOf("paid", "ready", "completed", "disputed") } -> "sold"
        orders.any { it.listing.id == id && it.status in setOf("reserved", "submitted") } -> "reserved"
        else -> base
    }
    private fun Card.live() = copy(status = state(id, status))
    private suspend fun cards() = load().listings.map { it.card().live() }

    override suspend fun config(): AppConfig { net(0); return load().config.let { it.copy(theme = LOOKS[look] ?: it.theme, screens = if (layouts) listOf("listing", "about") else listOf("about"),
        minAppVersion = if (update == 2) NEXT.version else 1, update = NEXT.takeIf { update > 0 }, ads = AdSpec("admob", browse = AdSpec.Browse()).takeIf { ads }) } }
    override suspend fun home(): Home {
        net()
        val all = load().home.sections
        val list = all.indexOfLast { it is Section.Listings }.takeIf { it >= 0 } ?: all.size
        return Home((all.take(list) + Section.Ad("ad1", "home_mid") + all.drop(list)).map {
            when (it) {
                is Section.Rail -> it.copy(items = it.items.map { c -> c.live() })
                is Section.Listings -> it.copy(items = it.items.map { c -> c.live() })
                is Section.Ranking -> it.copy(items = it.items.map { c -> c.live() })
                is Section.Events -> it.copy(items = events.filter { e -> e.status == "open" })
                else -> it
            }
        })
    }

    override suspend fun listings(f: Filters, offset: Int, limit: Int): Page {
        net()
        val hit = searchLocal(load().listings.map { it.copy(status = state(it.id, it.status)) }, f, load().config.games)
        val items = hit.drop(offset).take(limit)
        return Page(items, hit.size, (offset + items.size).takeIf { it < hit.size })
    }

    override suspend fun byIds(ids: List<Int>): List<Card> { net(0); return cards().filter { it.id in ids } }
    override suspend fun listing(id: Int): Detail {
        net()
        val d = load().listings.find { it.id == id } ?: throw ApiException("not_found", "This profile is no longer listed.", status = 409)
        return d.copy(status = state(id, d.status), similar = d.similar.map { it.live() })
    }

    override suspend fun requestCode(identifier: String): CodeSent {
        net()
        val s = identifier.trim()
        if (!s.contains('@') && s.count { it.isDigit() } < 10) throw ApiException("bad_identifier", "Enter an email or a 10-digit Indian mobile number.", status = 409)
        return CodeSent(s, 30, "123456")
    }
    override suspend fun verify(identifier: String, code: String): Session {
        net()
        if (code != "123456") throw ApiException("code_wrong", "That code is not right.", status = 409)
        return Session("demo", User("demo", identifier))
    }
    override suspend fun signOut(token: String) = Unit

    private fun put(o: Order) = o.also { n -> orders.indexOfFirst { it.id == n.id }.let { if (it < 0) orders.add(0, n) else orders[it] = n } }
    private fun find(id: String) = orders.find { it.id == id } ?: throw ApiException("not_found", "Order not found.", status = 409)
    private fun Order.to(status: String, note: String = "") =
        put(copy(status = status, note = note, payment = payment.takeIf { status == "reserved" }, canSubmitUtr = canSubmitUtr && status == "reserved", paying = false, events = events + OrderEvent(status, note, now())))
    private fun tell(o: Order, title: String, body: String) { notes.add(0, Note(notes.size + 1, "order", title, body, "order/${o.id}", null, now())) }

    override suspend fun createOrder(listingId: Int, price: Int): Order {
        net()
        tick()
        orders.find { it.status == "reserved" || it.status == "submitted" }?.let {
            if (it.listing.id == listingId) return it
            throw ApiException("open_order", "You already have an unpaid order. Pay for it or cancel it first.", it.id, status = 409)
        }
        val card = cards().first { it.id == listingId }
        if (!card.forSale) throw ApiException("not_for_sale", "This profile is only here to look at. It is not for sale.", status = 409)
        if (card.sold) throw ApiException("sold", "Someone else bought this one. You were not charged.", status = 409)
        val id = "demo-${Random.nextInt(100_000, 999_999)}"
        val code = "OR-${Random.nextInt(0x10000, 0xFFFFF).toString(16).uppercase()}"
        val way = if (pay == PAY[0]) PAY[1 + orders.size % 3] else pay
        val upi = way == PAY[1]
        val action = if (way == PAY[3]) PayAction.Play("profile_${card.price}", "demo", id, card.price, true) else if (upi) PayAction.Upi("Test Payee", "test@example", card.price, code, "upi://pay?pa=test@example&pn=Test%20Payee&am=${card.price}.00&cu=INR", QR, 2) else PayAction.OpenUrl("demo:$id")
        return put(Order(id, code, card.price, "reserved", createdAt = now(), expiresAt = now() + (if (upi) 15 else 10) * 60_000L, listing = card, payment = action, canSubmitUtr = upi, events = listOf(OrderEvent("reserved", "", now()))))
    }

    /** Plays the admin's part: approves a UTR after 6 seconds and hands over a login 6 seconds later. */
    private fun tick() {
        for (o in orders.toList()) {
            val since = now() - o.events.last().at
            when {
                o.paying && since > step -> { o.to("paid"); tell(o, "Payment received", "Order ${o.code}: we are preparing your login.") }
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

    override suspend fun orders(): List<Order> { net(); tick(); return orders.toList() }
    override suspend fun order(id: String): Order { net(0); tick(); return find(id).let { o -> o.copy(expiresIn = o.expiresAt?.minus(now())) } }
    override suspend fun submitUtr(id: String, utr: String): Order {
        net()
        if (utr.length != 12) throw ApiException("utr_format", "A UTR is 12 digits.", status = 409)
        if (utr == "000000000000") throw ApiException("utr_used", "This UTR is already on another order. Check it or contact support.", status = 409)
        // A repeat after a lost reply changes nothing.
        find(id).let { if (it.utrLast4 == utr.takeLast(4)) return it }
        return put(find(id).to("submitted").copy(utrLast4 = utr.takeLast(4)))
    }
    override suspend fun claim(id: String, token: String): Order? {
        net()
        val o = find(id)
        if (o.status != "reserved" || o.paying) return o
        when (token.split(':').getOrNull(1)) {
            "paid" -> payDemo(id, true)
            "later" -> put(o.copy(paying = true, events = o.events.dropLast(1) + o.events.last().copy(at = now())))
            else -> payDemo(id, false)
        }
        return find(id)
    }
    override suspend fun cancel(id: String): Order { net(); return find(id).to("cancelled", "You cancelled this order.") }
    override suspend fun reveal(id: String): Credentials { net(); find(id); return Credentials("Email", "demo.player@example.com", "Demo-Pass-42", "1. Sign in with the login type above.\n2. Change the password.\n3. Add your own recovery phone.") }
    override suspend fun finish(id: String, works: Boolean, problem: String): Order { net(); return put(find(id).to(if (works) "completed" else "disputed", problem).copy(hasLogin = true)) }
    override suspend fun inbox(): Inbox { net(); tick(); return Inbox(notes.toList(), notes.count { it.readAt == null }) }
    override suspend fun markRead(upTo: Int) { net(); for (i in notes.indices) if (notes[i].id <= upTo) notes[i] = notes[i].copy(readAt = notes[i].readAt ?: now()) }

    override suspend fun events(): List<Event> { net(); load(); return events }
    override suspend fun event(id: Int): Event { net(); load(); return events.find { it.id == id } ?: throw ApiException("not_found", "This tournament is gone.", status = 404) }
    private fun put(e: Event) = e.also { n -> events = events.map { if (it.id == n.id) n else it } }
    override suspend fun join(id: Int, player: String): Event {
        val e = event(id)
        if (e.player != null) return e
        if (e.joined >= e.slots) throw ApiException("full", "Every place is taken.", status = 409)
        notes.add(0, Note(notes.size + 1, "event_joined", "You are in", "${e.title}: we will remind you here when it starts.", "event/$id", null, now()))
        return put(e.copy(player = player, joined = e.joined + 1))
    }
    override suspend fun leave(id: Int): Event { val e = event(id); return if (e.player == null) e else put(e.copy(player = null, joined = e.joined - 1)) }
    override suspend fun screen(name: String, listing: Int?): ScreenPage? { net(); return load().screens[if (listing != null) "$name:$listing" else name] }

    companion object {
        val PAY = listOf("Mix", "UPI", "Gateway", "Google Play")

        val NEXT = AppUpdate(999, "1.0", "Pay with Google Play.\nUpdates inside the app.", size = 6_400_000)
        /** The other looks from the backend's theme.ts. */
        val LOOKS = mapOf(
            "Paper" to ThemeSpec(look("F1EFE6 FFFFFF E6E3D6 D3CFBF 7C7A6D 1B1D1A 57594F B23A12 FFFFFF 0B6B4F 7A5200 B3261E"), 2, 2),
            "Harbour" to ThemeSpec(look("0F1720 182430 243443 33475A 8095A8 EEF3F7 A6B5C3 7FD6E8 06212A 8BE0A4 FFD27A FF8F85"), 14, 26, 1f, 1.1f, false),
        )
        fun look(hex: String) = "bg surface raised line outline text muted accent onAccent checked pending danger".split(' ').zip(hex.split(' ').map { "#$it" }).toMap()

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
