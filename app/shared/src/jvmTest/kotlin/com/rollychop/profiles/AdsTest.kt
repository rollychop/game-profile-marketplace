package com.rollychop.profiles

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.rollychop.profiles.data.AdAnswer
import com.rollychop.profiles.data.AdBoard
import com.rollychop.profiles.data.AdSource
import com.rollychop.profiles.data.LoadedAd
import com.rollychop.profiles.data.adAfter
import com.rollychop.profiles.model.AdSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AdsTest {
    private class FakeAd : LoadedAd { var closed = false; @Composable override fun Draw(modifier: Modifier) = Unit; override fun close() { closed = true } }
    private class FakeSource : AdSource {
        override val network = "admob"
        override val choices = MutableStateFlow(false)
        override fun openChoices() = Unit
        override val last = MutableStateFlow("")
        val asks = mutableListOf<(AdAnswer) -> Unit>()
        var count = 0
        override fun load(spec: AdSpec, calm: () -> Boolean, done: (AdAnswer) -> Unit) { count++; asks += done }
        fun answer(ad: LoadedAd? = FakeAd()) = ad.also { asks.removeAt(0)(if (it == null) AdAnswer.None else AdAnswer.Ready(it)) }
    }
    private val source = FakeSource()
    private var time = 1_000L
    private var offline = false
    private val board = AdBoard(source, { offline }, { true }, { time }).apply { use(AdSpec("admob")); settle() }

    @Test fun `browse ads follow the rule and never end the list`() {
        val rule = AdSpec.Browse(4, 8, 2)
        assertEquals(mapOf(4 to 1, 12 to 2), (1..60).mapNotNull { n -> adAfter(n, 60, rule)?.let { n to it } }.toMap())
        assertNull(adAfter(4, 4, rule)); assertNull(adAfter(4, 9, null)); assertNull(adAfter(4, 9, AdSpec.Browse(4, 0, 3)))
    }
    @Test fun `keeps one ready and asks for one at a time`() {
        board.prime(); board.prime()
        assertEquals(1, source.count)
        val first = source.answer()
        val a = board.slot("a")!!
        board.enter(a)
        assertEquals(first, a.ad); assertEquals(2, source.count)
        val b = board.slot("b")!!; board.enter(b)
        assertEquals(2, source.count); assertTrue(board.shows("b"))
        val second = source.answer()
        assertEquals(second, b.ad); assertEquals(3, source.count)
        board.leave(a); board.enter(a)
        assertEquals(first, a.ad)
    }
    @Test fun `an empty place leaves only when nobody sees it`() {
        val a = board.slot("a")!!; board.slot("later")
        board.enter(a); source.answer(null)
        assertTrue(board.shows("a")); assertFalse(board.shows("later"))
        board.leave(a)
        assertFalse(board.shows("a"))
        board.again(); assertFalse(board.shows("a"), "still resting")
        time += 31_000; board.again()
        assertTrue(board.shows("a")); board.enter(a)
        assertEquals(2, source.count); source.answer(null); board.leave(a)
        time += 31_000; board.again(); assertFalse(board.shows("a"), "the second rest is longer")
    }
    @Test fun `offline takes no room, and an old ad is replaced`() {
        offline = true
        assertFalse(board.shows("a")); board.prime(); assertEquals(0, source.count)
        offline = false; board.again(); assertTrue(board.shows("a"))
        val a = board.slot("a")!!
        board.enter(a); val old = source.answer() as FakeAd; val spare = source.answer() as FakeAd
        board.leave(a); time += 51 * 60_000; board.enter(a)
        assertTrue(spare.closed); assertEquals(old, a.ad)
        val new = source.answer(); assertEquals(new, a.ad); assertTrue(old.closed)
    }
    @Test fun `turning ads off closes everything, even a late answer`() {
        val a = board.slot("a")!!; board.enter(a)
        val ad = source.answer() as FakeAd
        board.use(null)
        assertTrue(ad.closed); assertNull(board.slot("a")); assertFalse(board.shows("a"))
        val late = source.answer() as FakeAd; assertTrue(late.closed)
        board.leave(a)
        board.use(AdSpec("other")); assertNull(board.spec)
        board.use(AdSpec("admob", test = false, unit = "x")); assertNotNull(board.slot("a"))
    }
    @Test fun `waits for the first page, and a failed place in view tries again on a refresh`() {
        val b = AdBoard(source, { offline }, { true }, { time }).apply { use(AdSpec("admob")) }
        val a = b.slot("a")!!
        b.prime(); b.enter(a); assertEquals(0, source.count)
        b.settle(); assertEquals(1, source.count)
        source.answer(null); assertTrue(b.shows("a"))
        time += 31_000; b.again(); assertEquals(2, source.count)
        val ad = source.answer(); assertEquals(ad, a.ad); b.leave(a); assertTrue(b.shows("a"))
    }
    @Test fun `not now and no network are not failures`() {
        val a = board.slot("a")!!; board.enter(a)
        source.asks.removeAt(0)(AdAnswer.NotNow)
        board.again(); assertEquals(2, source.count, "no rest after it")
        source.answer(null); offline = true; offline = false
        board.online(); board.again(); assertEquals(3, source.count)
    }
    @Test fun `ads turned on under an open page wait for the next one`() {
        val b = AdBoard(source, { offline }, { true }, { time }).apply { settle(); use(AdSpec("admob"), open = true) }
        assertFalse(b.shows("a")); b.again(); assertTrue(b.shows("a"))
        b.use(AdSpec("admob", personalised = true), open = true); assertTrue(b.shows("a"), "a change of rules moves nothing")
    }
}
