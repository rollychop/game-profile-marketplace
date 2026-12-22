package com.rollychop.loadout

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.rollychop.loadout.data.DemoApi
import com.rollychop.loadout.model.Filters
import com.rollychop.loadout.model.Link
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import java.io.File
import javax.swing.SwingUtilities
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class TestPlatform : Platform {
    private val map = mutableMapOf<String, String>()
    override val versionCode = 1
    override val versionName = "test"
    override val apiUrl = ""
    override fun read(key: String) = map[key]
    override fun write(key: String, value: String?) { if (value == null) map.remove(key) else map[key] = value }
    override fun open(url: String) = true
    override fun secure(on: Boolean) = Unit
    @Composable override fun Back(enabled: Boolean, onBack: () -> Unit) = Unit
}

/** Draws real screens on dummy data. With -Pshots=folder it also saves them. */
class ScreensTest {
    private class Stage(val w: Int, val h: Int, val font: Float) {
        val api = DemoApi(0, 60_000)
        val g = AppGraph(TestPlatform(), api, CoroutineScope(Dispatchers.Swing))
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
        fun until(what: String, done: () -> Boolean) { repeat(60) { if (done()) return; play(200) }; error("Timed out waiting for $what") }
        fun ui(block: () -> Unit) = SwingUtilities.invokeAndWait(block)
        fun shot(name: String, ms: Int = 1200) {
            val data = play(ms).encodeToData()!!.bytes
            assertTrue(data.size > 8_000, "$name looks blank")
            System.getProperty("shots")?.let { File(it).mkdirs(); File(it, "$name.png").writeBytes(data) }
        }
    }

    private fun tour(tag: String, w: Int, h: Int, font: Float) {
        val s = Stage(w, h, font)
        val g = s.g
        s.shot("$tag-01-home", 2400)
        s.ui { g.openLink(Link("browse", game = "bgmi")) }; s.shot("$tag-02-browse")
        s.tap(w / 2 - 60, h - 95); s.shot("$tag-17-filter"); s.tap(w / 2, 8); s.play(600)
        s.ui { g.setFilters(Filters(minPrice = 1000, maxPrice = 15000, ranks = setOf("Ace", "Crown"))) }; s.shot("$tag-03-filtered")
        s.ui { g.setFilters(Filters(q = "zzzz")) }; s.shot("$tag-04-empty")
        val card = runBlocking { api(s).listings(Filters(game = "bgmi", sort = "price_desc"), 0, 5).items.first { it.status == "available" } }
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
        val other = runBlocking { api(s).listings(Filters(game = "freefire"), 0, 5).items.first { it.status == "available" } }
        Thread.sleep(400)
        val second = runBlocking { api(s).order(first.id); api(s).createOrder(other.id, other.price) }
        s.ui { g.stack.clear(); g.open(Route.Pay(second.id)) }; s.shot("$tag-10-pay-hosted")
        s.ui { s.api.payDemo(second.id, true) }; s.until("payment to arrive") { (g.stack.last() as? Route.OrderPage)?.justPaid == true }; s.shot("$tag-11-paid")
        Thread.sleep(2700); s.shot("$tag-12-ready")
        s.ui { g.go(Tab.Orders) }; s.shot("$tag-13-orders")
        s.ui { g.go(Tab.Saved) }; s.shot("$tag-14-saved")
        s.ui { g.open(Route.Inbox) }; s.shot("$tag-15-inbox")
        s.ui { g.replace(Route.Settings) }; s.shot("$tag-16-settings")
        s.ui { s.scene.close() }
    }
    private fun api(s: Stage) = s.api

    @Test fun phone() = tour("phone", 412, 915, 1f)
    @Test fun small() = tour("small", 360, 640, 1f)
    @Test fun bigText() = tour("big", 360, 720, 2f)
}
