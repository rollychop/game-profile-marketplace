package com.rollychop.profiles

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.rollychop.profiles.data.DemoApi
import com.rollychop.profiles.model.Filters
import com.rollychop.profiles.model.Link
import com.rollychop.profiles.model.Node
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Draws real screens on dummy data. With -Pshots=folder it also saves them. The classes below run side by side. */
abstract class Screens {
    protected class Stage(val w: Int, val h: Int, val font: Float) {
        val api = DemoApi(0, 60_000)
        val g = AppGraph(TestPlatform(), api, CoroutineScope(Dispatchers.Swing), Dispatchers.Swing)
        val density = 2f
        val scene = ImageComposeScene((w * density).toInt(), (h * density).toInt(), Density(density, font), Dispatchers.Swing) {
            CompositionLocalProvider(LocalDensity provides Density(density, font)) { App(g) }
        }
        var t = 0L
        /** Runs the app for a while of its own time, then returns the last frame. */
        fun play(ms: Int): org.jetbrains.skia.Image {
            var img: org.jetbrains.skia.Image? = null
            repeat(ms / 40) { Thread.sleep(12); SwingUtilities.invokeAndWait { t += 40_000_000; img = scene.render(t) } }
            return img!!
        }
        fun tap(x: Int, y: Int) = ui {
            val at = androidx.compose.ui.geometry.Offset(x * density, y * density)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at, type = androidx.compose.ui.input.pointer.PointerType.Touch)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at, type = androidx.compose.ui.input.pointer.PointerType.Touch)
        }
        fun drag(x: Int, from: Int, to: Int) {
            fun send(kind: androidx.compose.ui.input.pointer.PointerEventType, y: Int) = ui { scene.sendPointerEvent(kind, androidx.compose.ui.geometry.Offset(x * density, y * density), type = androidx.compose.ui.input.pointer.PointerType.Touch) }
            send(androidx.compose.ui.input.pointer.PointerEventType.Press, from)
            for (i in 1..6) { send(androidx.compose.ui.input.pointer.PointerEventType.Move, from + (to - from) * i / 6); play(40) }
            send(androidx.compose.ui.input.pointer.PointerEventType.Release, to); play(80)
        }
        fun until(what: String, done: () -> Boolean) { repeat(60) { if (done()) return; play(200) }; error("Timed out waiting for $what") }
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun shot(name: String, ms: Int = 1200) {
            val data = play(ms).encodeToData()!!.bytes
            assertTrue(data.size > 8_000, "$name looks blank")
            System.getProperty("shots")?.let { File(it).mkdirs(); File(it, "$name.png").writeBytes(data) }
        }
    }

    protected fun tour(tag: String, w: Int, h: Int, font: Float) {
        val s = Stage(w, h, font)
        val g = s.g
        s.shot("$tag-01-home", 2400)
        s.ui { g.openLink(Link("browse", game = "squad")) }; s.shot("$tag-02-browse")
        s.tap(w / 2 - 60, h - 95); s.shot("$tag-17-filter"); s.tap(w / 2, 8); s.play(600)
        s.ui { g.setFilters(Filters(minPrice = 1000, maxPrice = 15000, ranks = setOf("Opal", "Topaz", "Comet"))) }; s.shot("$tag-03-filtered")
        s.ui { g.setFilters(Filters(q = "zzzz")) }; s.shot("$tag-04-empty")
        val card = runBlocking { api(s).listings(Filters(game = "squad", sort = "price_desc"), 0, 5).items.first { it.status == "available" } }
        s.ui { g.open(Route.Listing(card.id, "browse")) }; s.shot("$tag-05-listing")
        s.ui { g.toggleSaved(card); g.open(Route.SignIn(Route.Checkout(card.id))) }; s.shot("$tag-06-signin")
        val session = runBlocking { api(s).verify("you@example.com", "123456") }
        s.ui { g.signedIn(session); g.replace(Route.Checkout(card.id)) }; s.shot("$tag-07-checkout")
        val first = runBlocking { api(s).createOrder(card.id, card.price) }
        s.ui { g.replace(Route.Pay(first.id)) }; s.shot("$tag-08-pay-upi")
        runBlocking { withContext(Dispatchers.Swing) { api(s).submitUtr(first.id, "123456789012") } }
        s.until("the pay page to notice the UTR") { g.stack.last() is Route.OrderPage }
        s.shot("$tag-09-checking")
        assertEquals(Route.OrderPage(first.id), g.stack.last())
        s.api.step = 300
        val other = runBlocking { api(s).listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        Thread.sleep(400)
        val second = runBlocking { api(s).order(first.id); api(s).createOrder(other.id, other.price) }
        s.ui { g.stack.clear(); g.open(Route.Pay(second.id)) }; s.shot("$tag-10-pay-hosted")
        s.ui { s.api.payDemo(second.id, true) }; s.until("payment to arrive") { (g.stack.last() as? Route.OrderPage)?.justPaid == true }; s.shot("$tag-11-paid")
        Thread.sleep(2700); s.shot("$tag-12-ready")
        s.ui { g.go(Tab.Orders) }; s.shot("$tag-13-orders")
        s.ui { g.go(Tab.Saved) }; s.shot("$tag-14-saved")
        s.ui { g.open(Route.Inbox) }; s.shot("$tag-15-inbox")
        s.ui { g.replace(Route.Settings) }; s.shot("$tag-16-settings")
        val show = runBlocking { api(s).listings(Filters(game = "island", sort = "price_desc"), 0, 5).items.first() }
        s.ui { g.stack.clear(); g.open(Route.Listing(show.id, "browse")) }; s.shot("$tag-20-showcase")
        s.ui { g.go(Tab.Events) }; s.shot("$tag-21-events")
        val cup = runBlocking { api(s).events() }
        s.ui { g.open(Route.EventPage(cup.first { it.status == "open" }.id)) }; s.shot("$tag-22-event")
        s.ui { g.replace(Route.EventPage(cup.first { it.status == "done" }.id)) }; s.shot("$tag-23-results")
        s.ui { g.replace(Route.Page("about")) }; s.shot("$tag-24-page")
        s.ui { s.api.layouts = true; g.stack.clear(); g.refreshAll() }; s.until("the server layouts") { "listing" in g.config.screens }
        s.ui { g.open(Route.Listing(card.id, "browse")) }; s.shot("$tag-25-served-sale")
        s.ui { g.replace(Route.Listing(show.id, "browse")) }; s.shot("$tag-26-served-show")
        // Offline: what was opened before still works, and nothing can be bought.
        s.ui { s.api.down = true; g.go(Tab.Home); g.refreshAll() }; s.until("offline") { g.offline }; s.shot("$tag-30-offline-home")
        s.ui { g.openLink(Link("browse", maxPrice = 99_999)) }; s.until("saved profiles") { g.browseLocal }; s.shot("$tag-31-offline-browse")
        assertTrue(g.browse.data!!.items.any { it.id == show.id })
        s.ui { g.open(Route.Listing(card.id, "browse")) }; s.shot("$tag-32-offline-listing")
        s.ui { g.go(Tab.Orders) }; s.shot("$tag-33-offline-orders")
        assertTrue(g.orders.data!!.all { it.payment == null } || g.orders.at > 0)
        s.ui { s.scene.close() }
    }
    /** Google Play's way to pay and both kinds of update, in a light look. */
    protected fun store(tag: String, w: Int, h: Int, font: Float) {
        val s = Stage(w, h, font); val g = s.g
        s.ui { s.api.look = "Harbour"; s.api.pay = "Google Play"; s.api.update = 1; g.refreshAll() }
        s.until("the update card") { g.updateCard != null }; s.shot("$tag-1-update-card", 2000)
        s.ui { g.updater!!.start(g.update!!, false) }; s.shot("$tag-2-update-loading", 1000)
        s.until("the download") { g.updater!!.step.value == com.rollychop.profiles.data.UpdateStep.Ready }; s.shot("$tag-3-update-ready", 600)
        s.ui { g.notNow(g.update!!) }
        val session = runBlocking { s.api.verify("you@example.com", "123456") }
        val card = runBlocking { s.api.listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        val o = runBlocking { s.api.createOrder(card.id, card.price) }
        s.ui { g.signedIn(session); g.open(Route.Pay(o.id)) }; s.shot("$tag-4-pay")
        val p = o.payment as com.rollychop.profiles.model.PayAction.Play
        s.ui { g.scope.launch { g.claim(com.rollychop.profiles.data.Bought(o.id, "test:later:${o.id}:${p.accountId}:${p.productId}:1")) } }
        s.until("the slow payment") { runBlocking { s.api.order(o.id) }.paying }; s.shot("$tag-5-waiting")
        s.ui { g.stack.clear(); g.open(Route.OrderPage(o.id)) }; s.shot("$tag-6-order-waiting")
        s.ui { g.replace(Route.Listing(card.id, "browse")) }; s.shot("$tag-6b-listing-waiting")
        s.api.step = 300; s.until("the money") { runBlocking { s.api.order(o.id) }.status != "reserved" }
        val next = runBlocking { s.api.listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        val bad = runBlocking { s.api.createOrder(next.id, next.price) }
        s.ui { g.replace(Route.Pay(bad.id)) }; s.play(800)
        s.ui { g.scope.launch { g.claim(com.rollychop.profiles.data.Bought(bad.id, "test:fail:${bad.id}:a:b:2")) } }; s.shot("$tag-6c-failed")
        s.ui { g.replace(Route.Settings) }; s.shot("$tag-7-settings")
        s.ui { s.api.update = 2; g.stack.clear(); g.refreshAll() }; s.until("the update page") { g.updateGate != null }; s.shot("$tag-8-update-needed")
        s.ui { s.scene.close() }
    }
    /** Every look has to hold up on the busiest screens. */
    protected fun looks(name: String) {
        val s = Stage(412, 915, 1f); val g = s.g
        s.ui { s.api.look = name; g.refreshAll() }; s.shot("look-$name-1-home", 2400)
        s.ui { g.openLink(Link("browse", game = "squad")) }; s.shot("look-$name-2-browse")
        s.ui { g.open(Route.Listing(g.browse.data!!.items.first { !it.sold }.id, "browse")) }; s.shot("look-$name-3-listing")
        s.ui { g.replace(Route.Settings) }; s.shot("look-$name-4-settings")
        s.ui { s.scene.close() }
    }
    private fun api(s: Stage) = s.api
}

class StoreScreensTest : Screens() {
    @Test fun phone() = store("store", 412, 915, 1f)
    @Test fun smallWithBigText() = store("storebig", 360, 640, 1.6f)
}

/** A layout made to break things must still draw. */
class OddLayoutTest : Screens() {
    @Test fun odd() {
        val s = Stage(360, 640, 1f)
        fun n(type: String, vararg c: Node) = Node(type, c.toList(), pad = 99, gap = 99, text = "Text", value = 5f, max = 0f, size = 999, url = "x")
        val native = listOf("gallery", "stats", "ownership", "groups", "facts", "awards", "risk", "similar", "none").map { Node("native", name = it) }
        val leaves = listOf("text", "image", "button", "mark", "chip", "meter", "divider", "space", "hologram").map { n(it).copy(action = Link("browse")) } + native
        val row = Node("row", leaves)
        val tree = Node("column", listOf(row, row.copy(scroll = true), row.copy(wrap = true), Node("row", listOf(Node("column", leaves), Node("row", leaves, scroll = true)), align = "between")) + leaves)
        val real = s.api
        val card = runBlocking { real.listings(Filters(game = "squad"), 0, 1).items.first() }
        s.ui { s.g.cache.put("screen-listing-${card.id}", com.rollychop.profiles.model.ScreenPage("", tree)); real.layouts = true; s.g.refreshAll() }
        s.until("layouts") { "listing" in s.g.config.screens }
        s.ui { real.down = true; s.g.open(Route.Listing(card.id, "x")) }
        s.ui { s.g.cache.put("listing-${card.id}", runBlocking { real.down = false; real.listing(card.id).also { real.down = true } }.let { it.copy(groups = it.groups + it.groups) }) }
        s.ui { s.g.stack.clear() }; s.play(400); s.ui { s.g.open(Route.Listing(card.id, "x")) }
        s.shot("odd-1", 1600)
        repeat(14) { s.drag(180, 500, 120) }; s.shot("odd-2")
        s.ui { s.scene.close() }
    }
}

class PhoneTest : Screens() { @Test fun phone() = tour("phone", 412, 915, 1f) }
class SmallTest : Screens() { @Test fun small() = tour("small", 360, 640, 1f) }
class BigTextTest : Screens() { @Test fun bigText() = tour("big", 360, 720, 2f) }
class LooksTest : Screens() {
    @Test fun paper() = looks("Paper")
    @Test fun harbour() = looks("Harbour")
}

class PlaceTest : Screens() {
    /** Reading a profile, going to sign in and coming back must not lose the place. */
    @Test fun comesBackToTheSameSpot() {
        for (served in listOf(false, true)) {
            val s = Stage(360, 720, 1f)
            s.play(1200)
            if (served) s.ui { s.api.layouts = true }
            val card = runBlocking { s.api.listings(Filters(game = "squad", sort = "price_desc"), 0, 5).items.first { it.status == "available" } }
            s.ui { s.g.refreshAll() }; s.play(400)
            s.ui { s.g.open(Route.Listing(card.id, "browse")) }; s.play(1600)
            val top = pixels(s.play(400))
            s.drag(180, 560, 120); s.play(1500)
            val before = pixels(s.play(400))
            s.shot(if (served) "place-served" else "place", 400)
            s.ui { s.g.open(Route.SignIn()) }; s.play(1200)
            s.ui { s.g.back() }; s.play(1600)
            val after = pixels(s.play(400))
            assertTrue(differ(top, before) > 0.05, "The page did not scroll")
            assertTrue(differ(before, after) < 0.01, "The page moved (served=$served): ${differ(before, after)}")
        }
    }
    private fun pixels(i: org.jetbrains.skia.Image) = org.jetbrains.skia.Bitmap.makeFromImage(i).readPixels()!!
    private fun differ(a: ByteArray, b: ByteArray) = a.indices.count { kotlin.math.abs(a[it] - b[it]) > 8 }.toDouble() / a.size
}

class PayTest : Screens() {
    /** Someone who has paid must see that their UTR is safe, and never be asked to pay again. */
    @Test fun utrIsNeverHidden() {
        val s = Stage(360, 720, 1f); val g = s.g
        s.play(1200)
        val session = runBlocking { s.api.verify("you@example.com", "123456") }
        s.ui { g.signedIn(session) }
        val card = runBlocking { s.api.listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        val order = runBlocking { s.api.createOrder(card.id, card.price) }
        if (!order.canSubmitUtr) error("The first demo order should use a UTR")
        s.ui { g.loadOrders() }; s.until("the order list") { g.orders.data?.any { it.id == order.id } == true }
        s.ui { s.api.down = true; g.open(Route.Pay(order.id)) }; s.until("offline") { g.offline }
        s.shot("pay-1-offline-form")
        s.ui { g.sendUtr(order.id, "123456789012") }; s.shot("pay-2-offline-waiting")
        s.ui { g.stack.clear() }; s.play(600)
        s.ui { s.api.down = false; g.open(Route.Pay(order.id)); s.api.down = true }; s.shot("pay-3-reopened")
        s.ui { s.api.down = false; g.refreshAll(); g.flush() }
        s.until("the order page") { (g.stack.lastOrNull() as? Route.OrderPage)?.id == order.id }
        assertTrue(g.outbox.items.isEmpty())
        s.shot("pay-4-sent")
        s.ui { s.scene.close() }
    }
    /** The network drops while the payment page is open. */
    @Test fun waitingHidesTheWaysToPay() {
        val s = Stage(360, 720, 1f); val g = s.g
        s.play(1200)
        val session = runBlocking { s.api.verify("you@example.com", "123456") }
        s.ui { g.signedIn(session) }
        val card = runBlocking { s.api.listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        val order = runBlocking { s.api.createOrder(card.id, card.price) }
        s.ui { g.loadOrders(); g.open(Route.Pay(order.id)) }; s.shot("pay-5-open", 1600)
        s.ui { s.api.down = true }; s.until("offline") { g.offline || run { s.play(3000); g.offline } }
        s.ui { g.sendUtr(order.id, "123456789012") }; s.shot("pay-6-waiting")
        s.ui { s.scene.close() }
    }
    /** The list still says the payment is being checked, but the server gave the order another chance. */
    @Test fun rejectedUtrCanBeEnteredAgain() {
        val s = Stage(360, 720, 1f); val g = s.g
        s.play(1200)
        val session = runBlocking { s.api.verify("you@example.com", "123456") }
        s.ui { g.signedIn(session) }
        val card = runBlocking { s.api.listings(Filters(game = "squad"), 0, 9).items.first { it.status == "available" } }
        val order = runBlocking { s.api.createOrder(card.id, card.price) }
        s.ui { g.loadOrders() }; s.until("the order list") { g.orders.data?.any { it.id == order.id } == true }
        s.ui { s.api.down = true; g.orders.changed(g.orders.data!!.map { it.copy(status = "submitted") }); g.keep(order); g.open(Route.Pay(order.id)) }
        s.play(1500)
        assertEquals(Route.Pay(order.id), g.stack.last())
        s.ui { s.scene.close() }
    }
}
