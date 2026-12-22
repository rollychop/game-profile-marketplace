package com.rollychop.loadout.ui.screens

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
import com.rollychop.loadout.*
import com.rollychop.loadout.data.*
import com.rollychop.loadout.model.*
import com.rollychop.loadout.ui.kit.*
import com.rollychop.loadout.ui.kit.Icon
import com.rollychop.loadout.ui.kit.Text
import com.rollychop.loadout.util.*
import kotlinx.coroutines.*

@Composable
fun ListingScreen(g: AppGraph, r: Route.Listing) {
    val load = remember(r.id) { Load<Detail>() }
    val refresh = { g.load(load) { g.api.listing(r.id).also { g.details[r.id] = it } } }
    LaunchedEffect(r.id) { load.data = g.details[r.id]; refresh() }
    val d = load.data ?: g.details[r.id]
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
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 110.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                Box(Modifier.fillMaxWidth().background(Ink.surface).statusBarsPadding()) {
                    val ratio = card.image?.let { it.w.toFloat() / it.h }?.coerceIn(1.3f, 2.3f) ?: 1.78f
                    HorizontalPager(pager, Modifier.fillMaxWidth().aspectRatio(ratio)) { i ->
                        Photo(pages.getOrNull(i)?.url ?: card.thumb, "Screenshot ${i + 1} of ${pages.size}", (if (i == 0) Modifier.shared("${r.from}-${r.id}") else Modifier).fillMaxSize().tap("Zoom", Role.Image, depth = 1f) { zoom = i }, ContentScale.Fit)
                    }
                    Text("${pager.currentPage + 1}/${pages.size.coerceAtLeast(1)}", type.label, modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp).background(Ink.scrim, Corner).padding(horizontal = 8.dp, vertical = 4.dp))
                    Box(Modifier.padding(6.dp).background(Ink.scrim, Corner)) { IconBtn(Icons.back, "Back", onClick = g::back) }
                }
            }
            if (pages.size > 1) item { Thumbs(pages, pager) }
            item {
                Column(Modifier.padding(horizontal = Gutter), Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text("${card.code}  ${card.gameName}", type.label, Ink.muted); if (!roomy) Status(card) }
                    if (roomy) Status(card)
                    Title(card.title)
                    Text("Added ${ago(card.createdAt)}", type.small, Ink.muted)
                }
            }
            item { Panel(Modifier.padding(horizontal = Gutter)) { StatStrip(card.stats) } }
            if (d == null) {
                item { if (load.error != null) StaleNote(load.error!!.message) { refresh() } else Bone(Modifier.padding(horizontal = Gutter).fillMaxWidth().height(180.dp)) }
            } else {
                item { OwnershipPanel(d) }
                items(d.groups, { it.title }) { GroupPanel(it) }
                if (d.facts.isNotEmpty()) item { Panel(Modifier.padding(horizontal = Gutter), gap = 10.dp) { d.facts.forEach { FactRow(it.label, it.value) } } }
                if (d.description.isNotBlank()) item { Text(d.description, modifier = Modifier.padding(horizontal = Gutter), color = Ink.muted) }
                item { RiskNote(Modifier.padding(horizontal = Gutter)) }
                if (d.similar.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Title("Similar price", Modifier.padding(horizontal = Gutter))
                        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) { items(d.similar, { it.id }) { BigCard(g, it, "similar${r.id}") } }
                    }
                }
            }
        }
        BuyBar(g, card, Modifier.align(Alignment.BottomCenter))
        AnimatedVisibility(zoom >= 0, enter = fadeIn(tween(150)), exit = fadeOut(tween(150))) { if (pages.isNotEmpty()) Zoom(g, pages, zoom.coerceIn(0, pages.lastIndex)) { zoom = -1 } }
    }
}

private fun known(g: AppGraph, id: Int): Card? =
    g.browse.data?.items?.find { it.id == id } ?: g.saved.find { it.card.id == id }?.card ?: g.orders.data?.find { it.listing.id == id }?.listing
        ?: g.home.data?.sections?.firstNotNullOfOrNull { s -> when (s) { is Section.Rail -> s.items; is Section.Listings -> s.items; else -> emptyList() }.find { it.id == id } }

@Composable
private fun Thumbs(pages: List<Picture>, pager: PagerState) {
    val scope = rememberCoroutineScope()
    LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(pages) { i, p ->
            val on = pager.currentPage == i
            Photo(p.url, "Go to screenshot ${i + 1}", Modifier.tap { scope.launch { pager.animateScrollToPage(i) } }.size(84.dp, 48.dp).clip(Corner).border(if (on) 2.dp else 1.dp, if (on) Ink.accent else Ink.line, Corner))
        }
    }
}

@Composable
private fun OwnershipPanel(d: Detail) = Panel(Modifier.padding(horizontal = Gutter), gap = 10.dp) {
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
private fun GroupPanel(group: Group) {
    var all by rememberSaveable(group.title) { mutableStateOf(false) }
    Panel(Modifier.padding(horizontal = Gutter).animateContentSize(spring(0.9f, 600f)), gap = 10.dp) {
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
    Text("Game publishers do not allow account sales. This account can be banned, or claimed back by an earlier owner.", type.small, Ink.muted)
}

@Composable
private fun BuyBar(g: AppGraph, c: Card, modifier: Modifier) =
    Row(modifier.fillMaxWidth().background(Ink.surface).perforation().navigationBarsPadding().padding(start = Gutter, end = 12.dp, top = 12.dp, bottom = 12.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(rupees(c.price), type.title, if (c.sold) Ink.muted else Ink.accent, lines = 1); c.mrp?.let { Text(rupees(it), type.small, Ink.muted, strike = true) } }
        SaveBtn(g, c)
        when {
            c.sold -> Btn("See others", look = Look.Plain) { g.openLink(Link("browse", game = c.game)) }
            c.reserved -> Btn("On hold", enabled = false) {}
            else -> Btn("Buy") { g.open(if (g.user == null) Route.SignIn(Route.Checkout(c.id)) else Route.Checkout(c.id)) }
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
            Photo(pages[i].url, "Screenshot ${i + 1} of ${pages.size}", Modifier.fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { val to = if (scale.value > 1f) 1f else 2.5f; move = Offset.Zero; zoomed = to > 1f; scope.launch { scale.animateTo(to, spring(0.85f, 400f)) } }) }
                .transformable(state, canPan = { zoomed })
                .graphicsLayer {
                    scaleX = scale.value; scaleY = scale.value
                    val mx = size.width * (scale.value - 1) / 2; val my = size.height * (scale.value - 1) / 2
                    translationX = move.x.coerceIn(-mx, mx); translationY = move.y.coerceIn(-my, my)
                }, ContentScale.Fit)
        }
        Box(Modifier.statusBarsPadding().padding(6.dp).background(Ink.scrim, Corner)) { IconBtn(Icons.close, "Close", onClick = onClose) }
        Text("${pager.currentPage + 1} of ${pages.size}", type.label, modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(20.dp))
    }
}
