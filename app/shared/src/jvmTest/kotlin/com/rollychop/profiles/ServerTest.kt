package com.rollychop.profiles

import com.rollychop.profiles.data.ApiException
import com.rollychop.profiles.data.HttpApi
import com.rollychop.profiles.model.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Talks to a real development backend with dummy data: -Pserver=http://localhost:8080. Skipped without it. */
class ServerTest {
    @Test fun wholeJourney() = runBlocking {
        val base = System.getProperty("server") ?: return@runBlocking
        var token: String? = null
        val api = HttpApi(base, "test-install", "direct/6", { token }, {})
        val c = api.config(); assertTrue(c.games.size >= 2); assertTrue(c.theme.colors.size == 12)
        assertTrue(api.home().sections.none { it is Section.Unknown })
        val squad = api.listings(Filters(game = "squad", fields = mapOf("rareItems" to "1"), hideSold = true, sort = "price_asc"), 0)
        assertTrue(squad.items.isNotEmpty())
        val show = api.listings(Filters(game = "island"), 0).items.first(); assertTrue(!show.forSale)
        assertNotNull(api.screen("about")); assertEquals(null, api.screen("nothing"))
        val who = "t${System.nanoTime()}@example.com"
        token = api.verify(who, api.requestCode(who).devCode!!).token
        val e = api.events().first { it.status == "open" }
        assertEquals("Kite", api.join(e.id, "Kite").player); assertEquals(null, api.leave(e.id).player)
        assertEquals("not_for_sale", runCatching { api.createOrder(show.id, show.price) }.exceptionOrNull().let { (it as ApiException).code })
        val card = squad.items.first { it.status == "available" }
        val o = api.createOrder(card.id, card.price); assertTrue(o.expiresIn!! > 60_000); assertTrue(o.payment !is PayAction.Unknown)
        assertEquals("cancelled", api.cancel(o.id).status)
        assertEquals(1, api.orders().size)
        api.inbox().items.firstOrNull()?.let { api.markRead(it.id) }
        assertEquals(0, api.inbox().unread)
        val shop = HttpApi(base, "test-install", "play/6", { token }, {})
        val p = shop.createOrder(card.id, card.price); val play = p.payment as PayAction.Play
        assertTrue(play.test); assertEquals(card.price, play.amount); assertEquals(p.id, play.profileId)
        val paid = shop.claim(p.id, "test:paid:${play.profileId}:${play.accountId}:${play.productId}:${System.nanoTime()}")!!
        assertTrue(paid.paying || paid.status in listOf("paid", "ready"), paid.status)
        api.signOut(token!!)
        assertEquals(401, runCatching { api.orders() }.exceptionOrNull().let { (it as ApiException).status })
    }
}
