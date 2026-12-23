package com.rollychop.profiles

import com.rollychop.profiles.data.*
import com.rollychop.profiles.model.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val OFFLINE get() = ApiException("offline", "No internet")

/** A server under our control. Anything not replaced here goes to the demo. */
private class Fake(private val demo: DemoApi = DemoApi(0)) : Api by demo {
    var down = false
    val calls = mutableListOf<String>()
    /** Runs instead of the real answer, once per queued item. */
    val next = ArrayDeque<suspend () -> Unit>()
    private suspend fun gate(name: String) { calls += name; if (down) throw OFFLINE; next.removeFirstOrNull()?.invoke() }
    var ended = false
    var cup = Event(1, "Cup", startsAt = 1, slots = 8, joined = 2)
    var order = Order("o1", "OR-1", 100, "reserved", createdAt = 1, listing = Card(1, "SQ-1", "squad", "Squad", "T", 100), payment = PayAction.OpenUrl("https://pay.example"))
    override suspend fun home(): Home { if (down) throw OFFLINE; return demo.home() }
    override suspend fun listing(id: Int): Detail { if (down) throw OFFLINE; return demo.listing(id) }
    override suspend fun config(): AppConfig { if (down) throw OFFLINE; return config ?: demo.config() }
    override suspend fun events(): List<Event> { if (down) throw OFFLINE; return listOf(cup) }
    override suspend fun join(id: Int, player: String): Event { gate("join"); cup = cup.copy(player = player, joined = 3); return cup }
    override suspend fun leave(id: Int): Event { gate("leave"); cup = cup.copy(player = null, joined = 2); return cup }
    override suspend fun orders(): List<Order> { if (down) throw OFFLINE; return listOf(order) }
    override suspend fun submitUtr(id: String, utr: String): Order { gate("utr"); order = order.copy(status = if (ended) "cancelled" else "submitted", utrLast4 = utr.takeLast(4)); return order }
    val claimed = mutableListOf<String>()
    override suspend fun claim(id: String, token: String): Order? { gate("claim"); claimed += "$id $token"; order = order.copy(status = "paid"); return order }
    var config: AppConfig? = null
    override suspend fun inbox(): Inbox { if (down) throw OFFLINE; return Inbox(emptyList(), 0) }
}

/** The store on the phone. It keeps a purchase until our server is done with it. */
private class Shelf(var bought: List<Bought>? = emptyList()) : Store {
    override var onChange: () -> Unit = {}
    override suspend fun buy(p: PayAction.Play): StoreAnswer = StoreAnswer.Closed
    override suspend fun owned() = bought
}

class OfflineTest {
    private class World(val phone: TestPlatform = TestPlatform(), val api: Fake = Fake()) {
        fun CoroutineScope.app() = AppGraph(phone, api, CoroutineScope(coroutineContext + Job()), Dispatchers.Unconfined)
    }
    private fun world(phone: TestPlatform = TestPlatform(), api: Fake = Fake(), test: suspend CoroutineScope.(AppGraph, Fake, TestPlatform) -> Unit) = runBlocking {
        withTimeout(15_000) { with(World(phone, api)) { val g = app(); test(g, api, phone); g.scope.coroutineContext[Job]!!.cancel() } }
    }
    private suspend fun until(done: () -> Boolean) { while (!done()) delay(5) }
    private suspend fun settle() = delay(80)
    private val me = Session("t1", User("u1", "a@example.com"))

    @Test fun joinShowsAtOnceAndIsSentLater() = world { g, api, _ ->
        g.signedIn(me); until { g.events.data != null }
        api.down = true
        g.join(api.cup, "Kite")
        val (seen, waiting) = g.seen(api.cup)
        assertEquals("Kite" to 3, seen.player to seen.joined); assertTrue(waiting)
        settle(); assertNull(api.cup.player)
        api.down = false; g.flush(); until { api.cup.player == "Kite" && g.outbox.items.isEmpty() }
        assertFalse(g.seen(g.events.data!!.first()).second)
    }

    @Test fun aPaidPurchaseReachesTheServerAfterACrash() {
        val phone = TestPlatform().apply { store = Shelf(listOf(Bought("o1", "token-1"))) }
        world(phone) { g, api, _ ->
            settle(); assertTrue(api.claimed.isEmpty(), "nobody is signed in")
            g.signedIn(me); until { api.claimed.isNotEmpty() }
            assertEquals("o1 token-1", api.claimed.first())
            until { g.orders.data?.single()?.status == "paid" && g.claims.isEmpty() }
        }
    }

    @Test fun aPurchaseIsShownAsWaitingUntilTheServerAnswers() = world { g, api, _ ->
        g.signedIn(me); until { g.orders.data != null }; settle()
        val answer = CompletableDeferred<Unit>()
        api.next += { answer.await() }
        g.scope.launch { g.claim(Bought("o1", "token-2")) }
        until { "o1" in g.claims }
        answer.complete(Unit); until { g.claims.isEmpty() }
        api.next += { throw ApiException("bad_purchase", "This payment is for something else.", status = 409) }
        g.claim(Bought("o1", "token-3"))
        assertTrue(g.claims.isEmpty()); assertEquals("This payment is for something else.", g.say)
    }

    @Test fun signingOutForgetsAWaitingPurchase() = world { g, api, _ ->
        g.signedIn(me); settle()
        val answer = CompletableDeferred<Unit>()
        api.next += { answer.await() }
        g.scope.launch { g.claim(Bought("o1", "token-4")) }
        until { "o1" in g.claims }
        g.signOut(); assertTrue(g.claims.isEmpty())
        answer.complete(Unit); settle()
        assertNull(g.orders.data)
    }

    @Test fun updatesAreOfferedOnlyWhenThisPhoneCanGetThem() {
        val phone = TestPlatform()
        val new = AppUpdate(2, "2.0", url = "https://files.example/2.apk", size = 10, sha256 = "x")
        val api = Fake().apply { config = AppConfig(update = new) }
        world(phone, api) { g, _, _ -> g.refreshAll(); until { g.config.update != null }; assertNull(g.update, "no way to install") }
        phone.updater = object : Updater { override val step = MutableStateFlow<UpdateStep>(UpdateStep.Idle); override fun start(u: AppUpdate, required: Boolean) = Unit; override fun install() = Unit }
        world(phone, api) { g, _, _ ->
            g.refreshAll(); until { g.updateCard != null }; assertNull(g.updateGate)
            g.notNow(new); assertNull(g.updateCard); assertNotNull(g.update)
            // "Later" is for this version only, and a required one can't be put off.
            api.config = AppConfig(update = new.copy(version = 3)); g.refreshAll(); until { g.updateCard?.version == 3 }
            api.config = AppConfig(update = new, minAppVersion = 2); g.refreshAll(); until { g.updateGate != null }; assertNull(g.updateCard)
            api.config = AppConfig(update = new.copy(url = "")); g.refreshAll(); until { g.config.update?.url == "" }; assertNull(g.update)
            phone.channel = "play"; assertNotNull(g.update)
        }
    }

    @Test fun refusedJoinRollsBackAndSaysWhy() = world { g, api, _ ->
        g.signedIn(me); until { g.events.data != null }
        api.next += { throw ApiException("full", "Every place is taken.", status = 409) }
        g.join(api.cup, "Kite"); until { g.say != null }
        assertEquals("Every place is taken.", g.say); assertTrue(g.outbox.items.isEmpty()); assertNull(g.seen(api.cup).first.player)
    }

    @Test fun oppositesCancelOnlyIfNeverSent() = world { g, api, _ ->
        g.signedIn(me); settle(); api.calls.clear()
        g.outbox.add("u1", "join", "1", "Kite"); g.outbox.add("u1", "leave", "1")
        assertTrue(g.outbox.items.isEmpty())
        // The server took the join but the reply was lost.
        api.next += { api.cup = api.cup.copy(player = "Kite"); throw OFFLINE }
        g.join(api.cup, "Kite"); until { "join" in api.calls }; settle()
        g.leave(api.cup); until { "leave" in api.calls }
        settle(); assertNull(api.cup.player)
    }

    @Test fun utrSurvivesRestartAndSignOutAndWaitsForItsOwner() = world { g, api, phone ->
        g.signedIn(me); settle(); api.down = true
        g.sendUtr("o1", "123456789012"); settle()
        g.signOut()
        assertEquals("123456789012", g.outbox.items.single().value)
        val again = with(World(phone.again(), api)) { app() }
        api.down = false
        again.signedIn(Session("t2", User("u2", "b@example.com"))); settle()
        assertFalse(api.order.status == "submitted"); assertNull(again.outbox.find("u2", "o1", "utr"))
        again.signOut(); again.signedIn(me); until { api.order.status == "submitted" }
        until { again.outbox.items.isEmpty() }
        again.scope.coroutineContext[Job]!!.cancel()
    }

    @Test fun refusedUtrIsKeptForThePerson() = world { g, api, _ ->
        g.signedIn(me); settle()
        api.next += { throw ApiException("too_late", "Please contact support.", status = 409) }
        g.sendUtr("o1", "123456789012"); until { g.outbox.items.singleOrNull()?.refused != null }
        g.join(api.cup, "Kite"); until { api.cup.player == "Kite" }
        assertEquals("Please contact support.", g.outbox.find("u1", "o1", "utr")!!.refused)
    }

    @Test fun nothingPrivateOrPayableStaysOnDisk() = world { g, _, phone ->
        g.signedIn(me); until { g.orders.data != null }; settle()
        assertNotNull(g.orders.data!!.single().payment)
        val saved = phone.disk.files.getValue("me-orders")
        assertFalse("pay.example" in saved)
        g.signOut(); settle()
        assertTrue(phone.disk.files.keys.none { it.startsWith("me-") })
    }

    @Test fun lateAnswersFromAnotherSessionAreDropped() = world { g, _, _ ->
        g.signedIn(me); settle()
        val slow = CompletableDeferred<List<Order>>()
        g.load(g.orders, "me-orders") { slow.await() }; settle()
        g.signOut()
        slow.complete(listOf(Fake().order)); settle()
        assertNull(g.orders.data)
    }

    @Test fun opensOfflineWithWhatWasSaved() = world { g, api, phone ->
        g.refreshAll().join(); val one = g.browse.also { g.reloadBrowse().join() }.data!!.items.first().id
        g.loadListing(Load(), one).join(); settle()
        api.down = true
        val again = with(World(phone.again(), api)) { app() }
        assertNotNull(again.home.data); assertTrue(again.config.games.isNotEmpty())
        val page = Load<Detail>(); again.loadListing(page, one).join()
        assertEquals(one, page.data?.id); assertTrue(page.error!!.offline); assertTrue(again.offline)
        again.scope.coroutineContext[Job]!!.cancel()
    }

    @Test fun cacheDropsBrokenFilesAndStaysSmall() = world { g, _, phone ->
        phone.disk.files["home"] = "1 5\n{\"sections\":[{"
        phone.disk.files["config"] = "0 5\n{}"
        assertNull(g.cache.get<Home>("home")); assertNull(g.cache.get<AppConfig>("config"))
        repeat(60) { g.cache.put("browse-$it", Page(emptyList(), it)) }; settle()
        assertTrue(phone.disk.files.keys.count { it.startsWith("browse-") } <= 32)
        assertNotNull(g.cache.get<Page>("browse-59"))
    }

    @Test fun placeComesBackWithoutPrivatePages() = world { g, api, phone ->
        g.signedIn(me); g.open(Route.Listing(3, "x")); g.open(Route.Inbox); g.keepPlace(); g.signOut()
        val again = with(World(phone.again(), api)) { app() }
        again.restorePlace()
        assertEquals(listOf<Route>(Route.Listing(3, "x")), again.stack.toList())
        again.scope.coroutineContext[Job]!!.cancel()
    }

    @Test fun answerThisVersionCannotReadIsNotANo() = world { g, api, _ ->
        g.signedIn(me); settle()
        api.next += { throw ApiException("update", "Please update.") }
        g.sendUtr("o1", "123456789012"); until { "utr" in api.calls }; settle()
        assertTrue(g.outbox.items.isEmpty()); assertNull(g.say)
    }

    @Test fun repeatedUtrOnAnEndedOrderIsExplained() = world { g, api, _ ->
        g.signedIn(me); settle()
        api.next += { api.ended = true }
        g.sendUtr("o1", "123456789012"); until { g.outbox.items.singleOrNull()?.refused != null }
    }

    @Test fun hiddenGameCannotBeBought() = world { g, _, _ ->
        g.refreshAll().join(); until { g.config.games.isNotEmpty() }
        val c = Card(1, "X-1", "gone", "Gone", "T", 100, forSale = true)
        assertFalse(g.sells(c)); assertTrue(g.sells(c.copy(game = "squad"))); assertFalse(g.sells(c.copy(game = "island")))
    }

    @Test fun missingTabsStillOpen() = world { g, _, _ ->
        g.refreshAll().join(); until { g.config.games.isNotEmpty() }
        val all = g.tabs; assertEquals(Tab.entries.toList(), all)
        g.go(Tab.Saved); assertEquals(Tab.Saved, g.tab)
    }

    @Test fun comesBackByItselfAfterOneTimeout() = world { g, api, _ ->
        g.refreshAll().join(); val before = g.refreshed
        g.load(Load<Detail>()) { throw OFFLINE }.join(); assertTrue(g.offline)
        until { !g.offline && g.refreshed > before }
    }
}
