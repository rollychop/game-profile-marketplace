package com.rollychop.profiles.data

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.rollychop.profiles.model.AdSpec
import com.rollychop.profiles.util.now
import kotlinx.coroutines.flow.StateFlow

/** One ad that is ready to be drawn. */
interface LoadedAd {
    @Composable fun Draw(modifier: Modifier)
    fun close()
}

sealed interface AdAnswer {
    class Ready(val ad: LoadedAd) : AdAnswer
    /** The networks had nothing for us. */
    data object None : AdAnswer
    /** It could not be tried, for example because the consent question has to wait. Not a failure. */
    data object NotNow : AdAnswer
}

/** An ad platform. It runs the auction between networks. To change platform, write another one of these. */
interface AdSource {
    /** The [AdSpec.network] this understands. */
    val network: String
    /**
     * Answers once, on the main thread. [calm] says whether a consent question may cover the screen right now;
     * it is asked again just before one opens.
     */
    fun load(spec: AdSpec, calm: () -> Boolean, done: (AdAnswer) -> Unit)
    /** True where the law gives people a way to change their ad choices later. */
    val choices: StateFlow<Boolean>
    fun openChoices()
    /** What happened to the last request, in words for a tester. Shown only in test builds. */
    val last: StateFlow<String>
}

/** The number of the ad that follows profile [n] (from 1) of [total] in the browse list, or null. Never after the last one. */
fun adAfter(n: Int, total: Int, rule: AdSpec.Browse?): Int? {
    if (rule == null || rule.every < 1 || n < rule.first || n >= total || (n - rule.first) % rule.every != 0) return null
    return ((n - rule.first) / rule.every + 1).takeIf { it <= rule.max }
}

/**
 * Decides which ad goes where, so that ads never make a page jump:
 * - A place keeps its full height while its ad loads, and keeps its ad when it scrolls away and back.
 * - A place without an ad goes away only while nobody can see it, and comes back only when a page opens or the person refreshes it.
 * - Nothing starts before [settle], so ads never slow down the start of the app.
 * - One ad at a time is asked for, and one is kept ready. After a failure it waits longer and longer.
 */
class AdBoard(private val source: AdSource?, private val offline: () -> Boolean, private val calm: () -> Boolean = { true }, private val clock: () -> Long = ::now) {
    class Slot internal constructor(gone: Boolean) {
        var ad by mutableStateOf<LoadedAd?>(null)
            internal set
        internal var at = 0L
        internal var gone by mutableStateOf(gone)
        internal var failed = false
        internal var seen = 0
    }

    var spec by mutableStateOf<AdSpec?>(null)
        private set
    /** Plain on purpose: a list may make a slot while it is being put together. [spec] tells it when to look again. */
    private val slots = mutableMapOf<String, Slot>()
    private val waiting = linkedSetOf<Slot>()
    private var spare: Pair<LoadedAd, Long>? = null
    private var asking = false
    private var settled = false
    private var wanted = false
    /** Ads were turned on while a page was open. Its places wait, or they would push its rows apart. */
    private var quiet = false
    /** Answers to questions from before the last change of [spec] are thrown away. */
    private var turn = 0
    private var fails = 0
    private var pauseUntil = 0L
    private val resting get() = clock() < pauseUntil

    val choices: StateFlow<Boolean>? get() = source?.choices
    val last: StateFlow<String>? get() = source?.last
    fun openChoices() { source?.openChoices() }

    /** [open] is true when a page is already on screen. */
    fun use(next: AdSpec?, open: Boolean = false) {
        val s = next?.takeIf { it.network == source?.network }
        if (s == spec) return
        val old = slots.values.mapNotNull { it.ad } + listOfNotNull(spare?.first)
        val hidden = slots.filterValues { it.ad == null && it.gone }.keys.toSet()
        turn++; asking = false; fails = 0; pauseUntil = 0
        quiet = open && (spec == null || quiet)
        slots.clear(); waiting.clear(); spare = null
        if (s != null) for (key in hidden) slots[key] = Slot(gone = true)
        spec = s
        old.forEach { it.close() }
    }

    fun slot(key: String): Slot? = if (spec == null) null else slots.getOrPut(key) { Slot(gone = quiet || offline() || resting) }
    /** Whether a page should leave room for this ad. */
    fun shows(key: String): Boolean = slot(key)?.let { it.ad != null || !it.gone } == true

    /** Gets one ad ready before the first place scrolls into view. */
    fun prime() { wanted = true; ask() }
    /** The first page has been on screen for a moment. */
    fun settle() { settled = true; ask() }
    /** The network is back, so earlier failures say nothing any more. */
    fun online() { fails = 0; pauseUntil = 0; ask() }

    fun enter(slot: Slot) {
        slot.seen++
        if (slot.ad != null && clock() - slot.at < OLD) return
        val ready = fresh()
        if (ready != null) { spare = null; put(slot, ready.first, ready.second) } else waiting += slot
        ask()
    }
    fun leave(slot: Slot) {
        slot.seen--
        waiting -= slot
        if (slot.seen == 0 && slot.failed) { slot.failed = false; slot.gone = true }
    }
    /** A page opens or the person asked for a fresh one, so places that had no ad may try again. */
    fun again() {
        quiet = false
        if (offline() || resting) return
        slots.values.forEach { it.gone = false; it.failed = false; if (it.seen > 0 && it.ad == null) waiting += it }
        if (waiting.isNotEmpty()) ask()
    }

    private fun fresh() = spare?.let { s -> s.takeIf { clock() - it.second < EXPIRES } ?: run { spare = null; s.first.close(); null } }
    private fun put(slot: Slot, ad: LoadedAd, at: Long) {
        val old = slot.ad
        slot.ad = ad; slot.at = at; slot.failed = false; slot.gone = false
        old?.close()
    }
    private fun ask() {
        val s = spec ?: return
        val from = source ?: return
        if (!settled || asking || (waiting.isEmpty() && (!wanted || fresh() != null))) return
        if (resting || offline()) { none(); return }
        asking = true
        val mine = turn
        from.load(s, calm) { answer ->
            if (mine != turn) { (answer as? AdAnswer.Ready)?.ad?.close(); return@load }
            asking = false
            when (answer) {
                AdAnswer.NotNow -> none()
                AdAnswer.None -> {
                    pauseUntil = clock() + PAUSES[fails.coerceAtMost(PAUSES.lastIndex)]
                    fails++
                    none()
                }
                is AdAnswer.Ready -> {
                    fails = 0; pauseUntil = 0
                    val next = waiting.firstOrNull()
                    if (next == null) spare = answer.ad to clock() else { waiting -= next; put(next, answer.ad, clock()); wanted = true; ask() }
                }
            }
        }
    }
    private fun none() {
        for (slot in waiting) if (slot.ad == null) slot.failed = true
        waiting.clear()
        slots.values.forEach { if (it.ad == null && it.seen == 0) it.gone = true }
    }

    private companion object {
        /** Networks stop counting an ad about an hour after it was loaded. */
        const val EXPIRES = 50 * 60_000L
        /** Someone who comes back to a place after this long sees a new ad. */
        const val OLD = 20 * 60_000L
        val PAUSES = listOf(30_000L, 120_000L, 600_000L)
    }
}
