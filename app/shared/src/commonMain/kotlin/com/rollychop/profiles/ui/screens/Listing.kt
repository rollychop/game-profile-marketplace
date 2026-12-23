package com.rollychop.profiles.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import com.rollychop.profiles.*
import com.rollychop.profiles.data.*
import com.rollychop.profiles.model.*
import com.rollychop.profiles.ui.kit.*
import com.rollychop.profiles.ui.kit.Icon
import com.rollychop.profiles.ui.kit.Text
import com.rollychop.profiles.util.*
import kotlinx.coroutines.*

@Composable
fun ListingScreen(g: AppGraph, r: Route.Listing) {
    val load = remember(r.id) { g.primed<Detail>("listing-${r.id}") }
    fun refresh() = g.loadListing(load, r.id)
    // The server may draw this page. Its last version is used at once, and the native page steps in if nothing comes.
    val served = "listing" in g.config.screens
    var tree by remember(r.id) { mutableStateOf(if (served) g.savedScreen("listing", r.id)?.root else null) }
    // Kept while another page is on top. Waiting again would shorten this page and lose the reader's place.
    var waiting by rememberSaveable(r.id) { mutableStateOf(served && tree == null) }
    LaunchedEffect(r.id, g.refreshed) {
        refresh()
        if (served) { val fresh = withTimeoutOrNull(4000) { Result.success(g.screen("listing", r.id)) }; if (fresh != null) tree = fresh.getOrNull()?.root; waiting = false }
    }
    val d = load.data
    // The card we came from fills the first frame, so the picture has somewhere to land.
    val card = d?.card() ?: remember(r.id) { known(g, r.id) }
    var zoom by rememberSaveable { mutableStateOf(-1) }

    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        if (card == null) {
            Column { TopBar("", g::back); if (load.error != null) Empty(Icons.alert, "Can't open this profile", load.error!!.message, "Try again") { refresh() } else Bone(Modifier.fillMaxWidth().aspectRatio(20f / 9f)) }
            return@Box
        }
        val pages = d?.images ?: listOfNotNull(card.image)
        val pager = rememberPagerState { pages.size.coerceAtLeast(1) }
        val side = Modifier.padding(horizontal = Gutter)
        val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val list = rememberLazyListState()
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(bottom = (if (roomy) 200.dp else 110.dp) + inset), verticalArrangement = Arrangement.spacedBy(room(16))) {
            val root = tree
            val stale = load.error?.takeIf { d != null }
            if (root != null && d != null) {
                val part: @Composable (String) -> Unit = { name ->
                    when (name) {
                        "gallery" -> Gallery(g, r, card, pages, pager) { zoom = it }
                        "stats" -> StatStrip(card.stats)
                        "ownership" -> if (d.ownership.isNotEmpty()) OwnershipPanel(d)
                        "groups" -> if (d.groups.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(room(16))) { d.groups.forEach { GroupPanel(it) } }
                        "facts" -> if (d.facts.isNotEmpty()) FactsPanel(d)
                        "awards" -> if (d.awards.isNotEmpty()) AwardsPanel(d)
                        "risk" -> RiskNote()
                        "similar" -> Similar(g, d, r.id)
                    }
                }
                if (root.has("gallery") && root.children.firstOrNull()?.has("gallery") != true) item("s-back") { Box(Modifier.statusBarsPadding().padding(6.dp)) { IconBtn(Icons.back, "Back", onClick = g::back) } }
                if (!root.has("gallery")) item("s-gallery") { Gallery(g, r, card, pages, pager) { zoom = it } }
                val parts = if (root.type == "column" && root.bg == null && root.action == null) root.children else listOf(root)
                itemsIndexed(parts) { i, n ->
                    Block(g, n, part = part)
                    if (i == 0 && stale != null) StaleNote("Offline. Saved ${ago(load.at)}.", side.padding(top = room(12))) { refresh() }
                }
                // The risk notice and the buy bar are the app's own on every sale, whatever the layout says.
                if (card.forSale && !root.has("risk")) item("s-risk") { RiskNote(side) }
                return@LazyColumn
            }
            item { Gallery(g, r, card, pages, pager) { zoom = it } }
            item {
                Column(side, Arrangement.spacedBy(room(8))) {
                    // Not an item of its own: it arrives late, and would push the reader one part further down.
                    if (stale != null) StaleNote("Offline. Saved ${ago(load.at)}.", Modifier.padding(bottom = room(8))) { refresh() }
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("${card.code}  ${card.gameName}", type.label, Ink.muted); if (!roomy) Status(card) }
                    if (roomy) Status(card)
                    Title(card.title)
                    Text("Added ${ago(card.createdAt)}", type.small, Ink.muted)
                }
            }
            item { Panel(side) { StatStrip(card.stats) } }
            if (d == null || waiting) {
                item { if (load.error != null) StaleNote(load.error!!.message, side) { refresh() } else Bone(side.fillMaxWidth().height(180.dp)) }
            } else {
                if (d.awards.isNotEmpty()) item { AwardsPanel(d, side) }
                if (d.ownership.isNotEmpty()) item { OwnershipPanel(d, side) }
                items(d.groups) { GroupPanel(it, side) }
                if (d.facts.isNotEmpty()) item { FactsPanel(d, side) }
                if (d.description.isNotBlank()) item { Text(d.description, modifier = side, color = Ink.muted) }
                if (card.forSale) item { RiskNote(side) } else item { ShowcaseNote(g, side) }
                item { Similar(g, d, r.id) }
            }
        }
        PinnedBar(g, card.title, list)
        BuyBar(g, card, Modifier.align(Alignment.BottomCenter))
        AnimatedVisibility(zoom >= 0, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) { if (pages.isNotEmpty()) Zoom(g, pages, zoom.coerceIn(0, pages.lastIndex)) { zoom = -1 } }
    }
}

/** Once the picture has scrolled away, this keeps the way back in reach and the text out from under the clock. */
@Composable
private fun PinnedBar(g: AppGraph, title: String, list: LazyListState) {
    val gone = with(LocalDensity.current) { 140.dp.toPx() }
    val shown by remember(list, gone) { derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > gone } }
    AnimatedVisibility(shown, enter = fadeIn(tween(120)), exit = fadeOut(tween(120))) {
        // The empty pointerInput keeps taps from reaching what has scrolled underneath.
        Row(Modifier.fillMaxWidth().pointerInput(Unit) {}.background(Ink.bg).drawBehind { drawRect(Ink.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }.statusBarsPadding().heightIn(min = 56.dp).padding(horizontal = 6.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            IconBtn(Icons.back, "Back", onClick = g::back)
            Text(title, type.strong, modifier = Modifier.weight(1f).padding(end = 10.dp), lines = 1)
        }
    }
}

@Composable
private fun Gallery(g: AppGraph, r: Route.Listing, card: Card, pages: List<Picture>, pager: PagerState, onZoom: (Int) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(room(12))) {
    Box(Modifier.fillMaxWidth().background(Ink.surface).statusBarsPadding()) {
        val ratio = card.image?.let { it.w.toFloat() / it.h }?.coerceIn(1.3f, 2.3f) ?: 1.78f
        HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(ratio)) { i ->
            Photo(pages.getOrNull(i)?.url ?: card.thumb, "Picture ${i + 1} of ${pages.size}", (if (i == 0) Modifier.shared("${r.from}-${r.id}") else Modifier).fillMaxSize().tap("Zoom", Role.Image, depth = 1f) { onZoom(i) }, ContentScale.Fit, until = card.thumb.takeIf { i == 0 })
        }
        Text("${pager.currentPage + 1}/${pages.size.coerceAtLeast(1)}", type.label, Ink.onScrim, Modifier.align(Alignment.BottomEnd).padding(10.dp).background(Ink.scrim, Corner).padding(horizontal = 8.dp, vertical = 4.dp))
        Box(Modifier.padding(6.dp).background(Ink.scrim, Corner)) { IconBtn(Icons.back, "Back", tint = Ink.onScrim, onClick = g::back) }
    }
    if (pages.size > 1) Thumbs(pages, pager)
}

@Composable
private fun AwardsPanel(d: Detail, modifier: Modifier = Modifier) = Panel(modifier, gap = room(10)) { Text("Awards", type.strong); Awards(d.awards) }

@Composable
private fun FactsPanel(d: Detail, modifier: Modifier = Modifier) = Panel(modifier, gap = room(10)) { d.facts.forEach { FactRow(it.label, it.value) } }

@Composable
private fun ShowcaseNote(g: AppGraph, modifier: Modifier) = Panel(modifier.tap("How worth is worked out") { g.open(Route.Page("about")) }, gap = 6.dp) {
    Mark("Just for show", Icons.star, Ink.accent)
    Text("This profile is not for sale. Its worth is our own estimate, for fun and comparison.", type.small, Ink.muted)
}

@Composable
private fun Similar(g: AppGraph, d: Detail, id: Int) {
    if (d.similar.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(room(10))) {
        Title(if (d.forSale) "Similar price" else "Similar worth", Modifier.padding(horizontal = Gutter))
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(d.similar, { it.id }) { BigCard(g, it, "similar$id") } }
    }
}

private fun known(g: AppGraph, id: Int): Card? =
    g.browse.data?.items?.find { it.id == id } ?: g.saved.find { it.card.id == id }?.card ?: g.orders.data?.find { it.listing.id == id }?.listing
        ?: g.home.data?.sections?.firstNotNullOfOrNull { s -> when (s) { is Section.Rail -> s.items; is Section.Listings -> s.items; is Section.Ranking -> s.items; else -> emptyList() }.find { it.id == id } }
        // Opened from "Similar" on another profile.
        ?: g.stack.filterIsInstance<Route.Listing>().filter { it.id != id }.firstNotNullOfOrNull { r -> g.cache.get<Detail>("listing-${r.id}")?.value?.similar?.find { it.id == id } }

@Composable
private fun Thumbs(pages: List<Picture>, pager: PagerState) {
    val scope = rememberCoroutineScope()
    LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(pages) { i, p ->
            val on = pager.currentPage == i
            Photo(p.url, "Go to picture ${i + 1}", Modifier.tap { scope.launch { pager.animateScrollToPage(i) } }.size(84.dp, 48.dp).clip(Corner).border(if (on) 2.dp else 1.dp, if (on) Ink.accent else Ink.line, Corner))
        }
    }
}

@Composable
private fun OwnershipPanel(d: Detail, modifier: Modifier = Modifier) = Panel(modifier, gap = 10.dp) {
    Text("Login and ownership", type.strong)
    FactRow("Login", d.loginTypes.joinToString(", ").ifEmpty { "Ask us" })
    d.ownership.forEach {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(it.label, color = Ink.muted, modifier = Modifier.weight(1f))
            when (it.answer) { "yes" -> Mark("Yes", Icons.check, Ink.checked); "no" -> Mark("No", Icons.close, Ink.danger); else -> Mark("Not known", Icons.help, Ink.pending) }
        }
    }
}

@Composable
fun FactRow(label: String, value: String) = if (roomy) Column(Modifier.fillMaxWidth()) { Text(label, color = Ink.muted); Text(value, type.strong) } else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) { Text(label, color = Ink.muted, modifier = Modifier.weight(1f)); Text(value, type.strong, align = TextAlign.End, modifier = Modifier.weight(1f)) }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupPanel(group: Group, modifier: Modifier = Modifier) {
    var all by rememberSaveable(group.title) { mutableStateOf(false) }
    Panel(modifier.animateContentSize(spring(0.9f, 600f)), gap = 10.dp) {
        Row(Modifier.fillMaxWidth()) { Text(group.title, type.strong, modifier = Modifier.weight(1f)); Text("${group.items.size}", type.stat, Ink.accent) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            (if (all) group.items else group.items.take(6)).forEach { Text(it, type.small, modifier = Modifier.background(Ink.raised, Corner).padding(horizontal = 10.dp, vertical = 6.dp)) }
        }
        if (group.items.size > 6) Box(Modifier.heightIn(min = 48.dp).tap { all = !all }, Alignment.CenterStart) { Text(if (all) "Show less" else "Show all ${group.items.size}", type.label, Ink.accent) }
    }
}

@Composable
fun RiskNote(modifier: Modifier = Modifier) = Panel(modifier, gap = 6.dp) {
    Mark("Know the risk", Icons.alert, Ink.pending)
    Text("We list profiles for sale only where the game's publisher allows it. An account can still be banned, or claimed back by an earlier owner.", type.small, Ink.muted)
}

@Composable
private fun BuyBar(g: AppGraph, c: Card, modifier: Modifier) {
    val sale = g.sells(c)
    val mine = g.orders.data?.find { it.status == "reserved" && it.listing.id == c.id }
    val price: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            if (!sale) Text("Worth", type.small, Ink.muted)
            Text(rupees(c.price), type.title, if (c.sold) Ink.muted else Ink.accent, lines = 1)
            c.mrp?.takeIf { sale }?.let { Text(rupees(it), type.small, Ink.muted, strike = true) }
        }
    }
    val button: @Composable (Modifier) -> Unit = { m ->
        when {
            !sale -> Btn("Compare", m, Look.Plain) { g.openLink(Link("browse", game = c.game, sort = "price_desc")) }
            mine != null -> Btn(if (mine.paying || mine.id in g.claims) "See payment" else "Continue payment", m) { g.open(Route.Pay(mine.id)) }
            c.sold -> Btn("See others", m, Look.Plain) { g.openLink(Link("browse", game = c.game)) }
            c.reserved -> Btn("On hold", m, enabled = false) {}
            g.offline -> Btn("Needs internet", m, enabled = false) {}
            g.mustUpdate -> Btn("Update to buy", m, enabled = false) {}
            else -> Btn("Buy", m) { g.open(if (g.user == null) Route.SignIn(Route.Checkout(c.id)) else Route.Checkout(c.id)) }
        }
    }
    Column(modifier.fillMaxWidth().pointerInput(Unit) {}.background(Ink.surface).perforation().navigationBarsPadding().padding(start = Gutter, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) { price(Modifier.weight(1f)); SaveBtn(g, c); if (!roomy) button(Modifier) }
        // Large text: the button gets its own line, so the price is never cut.
        if (roomy) button(Modifier.fillMaxWidth())
    }
}

/** Pinch, drag and double tap. At normal size a swipe changes the picture. */
@Composable
private fun Zoom(g: AppGraph, pages: List<Picture>, start: Int, onClose: () -> Unit) {
    g.platform.Back(true, onClose)
    val pager = rememberPagerState(start) { pages.size }
    var zoomed by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().background(Ink.bg)) {
        HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed) { i ->
            val scope = rememberCoroutineScope()
            val scale = remember { Animatable(1f) }
            var move by remember { mutableStateOf(Offset.Zero) }
            LaunchedEffect(pager.currentPage) { if (pager.currentPage != i) { scale.snapTo(1f); move = Offset.Zero } }
            val state = rememberTransformableState { z, pan, _ ->
                scope.launch { scale.snapTo((scale.value * z).coerceIn(1f, 5f)) }
                move = if (scale.value > 1f) move + pan else Offset.Zero
                zoomed = scale.value > 1.02f
            }
            Photo(pages[i].url, "Picture ${i + 1} of ${pages.size}", Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { val to = if (scale.value > 1f) 1f else 2.5f; move = Offset.Zero; zoomed = to > 1f; scope.launch { scale.animateTo(to, spring(0.85f, 400f)) } }) }
                .transformable(state, canPan = { zoomed })
                .graphicsLayer {
                    scaleX = scale.value; scaleY = scale.value
                    // The spring can dip below 1 for a moment.
                    val over = (scale.value - 1f).coerceAtLeast(0f)
                    val mx = size.width * over / 2; val my = size.height * over / 2
                    translationX = move.x.coerceIn(-mx, mx); translationY = move.y.coerceIn(-my, my)
                }, ContentScale.Fit)
        }
        Box(Modifier.statusBarsPadding().padding(6.dp).background(Ink.scrim, Corner)) { IconBtn(Icons.close, "Close", tint = Ink.onScrim, onClick = onClose) }
        Text("${pager.currentPage + 1} of ${pages.size}", type.label, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp))
    }
}
