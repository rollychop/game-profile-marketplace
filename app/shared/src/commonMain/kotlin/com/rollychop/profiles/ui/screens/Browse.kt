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
import androidx.compose.ui.input.nestedscroll.nestedScroll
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

private val BAR = 56.dp

@Composable
fun BrowseScreen(g: AppGraph, bottom: Dp) {
    val overlay = LocalOverlay.current
    val b = g.browse
    val f = g.filters
    val list = rememberLazyListState()
    remember { g.ads.again() }
    var barShown by remember { mutableStateOf(true) }
    val hide = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): Offset {
                if (available.y < -6f) barShown = false else if (available.y > 6f) barShown = true
                return Offset.Zero
            }
        }
    }
    LaunchedEffect(g.server, g.refreshed) { if ((b.data == null || b.error != null) && !b.busy) g.reloadBrowse() }
    // Back from a profile, the list stays where it was. Only a new search starts at the top.
    var shownFor by rememberSaveable { mutableStateOf(f.toString()) }
    LaunchedEffect(f) { if (shownFor != f.toString()) { shownFor = f.toString(); list.scrollToItem(0); barShown = true } }
    LaunchedEffect(list) { snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= list.layoutInfo.totalItemsCount - 5 }.collect { if (it) g.loadMore() } }

    // Nothing may cover an ad, or a tap meant for Filter could land on it.
    val under = with(LocalDensity.current) { (bottom + BAR + 24.dp).roundToPx() }
    val adBelow by remember(under) { derivedStateOf { list.layoutInfo.run { visibleItemsInfo.any { it.contentType == "ad" && it.offset + it.size > viewportEndOffset - under } } } }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            val focus = LocalFocusManager.current
            Field(f.q, { g.setFilters(f.copy(q = it), 300) }, "Search", Modifier.padding(start = Gutter, end = Gutter, top = 8.dp), "Search a name, item or ID", leading = Icons.search, showLabel = false,
                options = KeyboardOptions(imeAction = ImeAction.Search), onDone = { focus.clearFocus() },
                trailing = if (f.q.isEmpty()) null else { { IconBtn(Icons.close, "Clear search") { g.setFilters(f.copy(q = "")) } } })
            GameTabs(g)
            Applied(g)
            Box(Modifier.weight(1f).nestedScroll(hide)) {
                Pull({ g.ads.again(); g.reloadBrowse() }, Modifier.fillMaxSize().clipToBounds()) {
                    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(Gutter, 4.dp, Gutter, bottom + BAR + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val data = b.data
                        when {
                            data != null && data.items.isEmpty() -> item { Empty(Icons.search, "Nothing matches", if (g.browseLocal) "You are offline, and no saved profile fits." else if (f.count > 0 && f.q.isNotBlank()) "No profile fits both your search and your filters." else if (f.count > 0) "Your filters are hiding everything. Clear them to see more." else "Try a shorter search.", "Clear all") { g.setFilters(Filters(game = f.game)) } }
                            data != null -> {
                                if (b.error != null) item("stale") { StaleNote(if (g.browseLocal) "Offline. Showing profiles saved on this phone." else "Offline. Saved ${ago(b.at)}.") { g.reloadBrowse() } }
                                item("count") { Text("${data.total} ${if (data.total == 1) "profile" else "profiles"}", type.small, Ink.muted) }
                                val rule = g.ads.spec?.browse
                                data.items.forEachIndexed { i, c ->
                                    item(c.id, "row") { RowCard(g, c, "browse", Modifier.animateItem(fadeInSpec = null)) }
                                    adAfter(i + 1, data.items.size, rule)?.let { "ad-browse-$it" }?.takeIf(g.ads::shows)?.let { key -> item(key, "ad") { AdCard(g, key) } }
                                }
                                if (data.nextOffset != null) item("more") { if (g.moreError) Btn("Could not load more. Try again", Modifier.fillMaxWidth(), Look.Plain) { g.loadMore() } else Bone(Modifier.fillMaxWidth().height(156.dp)) }
                            }
                            b.error != null -> item { Empty(Icons.alert, "Can't load profiles", b.error!!.message, "Try again") { g.reloadBrowse() } }
                            else -> items(4) { Bone(Modifier.fillMaxWidth().height(156.dp)) }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(barShown && !adBelow, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom), enter = slideInVertically(spring(0.9f, 700f)) { it } + fadeIn(), exit = slideOutVertically(tween(160)) { it } + fadeOut()) {
            Row(Modifier.padding(bottom = 10.dp).background(Ink.raised, Corner).border(1.dp, Ink.outline, Corner).height(IntrinsicSize.Min)) {
                BarButton(Icons.filter, if (f.count > 0) "Filter (${f.count})" else "Filter") { overlay.show("Filter") { FilterSheet(g, overlay) } }
                Box(Modifier.width(1.dp).fillMaxHeight().background(Ink.outline))
                BarButton(Icons.sort, (SORTS.find { it.first == f.sort } ?: SORTS[0]).second) { overlay.show("Sort by") { SortSheet(g, overlay) } }
            }
        }
    }
}

@Composable
private fun BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) =
    Row(Modifier.tap(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Icon(icon, size = 18.dp); Text(text, type.strong, lines = 1) }

/** The underline slides between games. */
@Composable
private fun GameTabs(g: AppGraph) {
    val games = listOf<Pair<String?, String>>(null to "All") + g.config.games.map { it.id to it.name }
    val at = games.indexOfFirst { it.first == g.filters.game }.coerceAtLeast(0)
    // More games than fit: the row scrolls instead of cutting names.
    if (games.size > 3 || roomy || games.sumOf { it.second.length } * LocalDensity.current.fontScale > 30) {
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter)) {
            itemsIndexed(games) { i, (id, name) ->
                Box(Modifier.heightIn(min = 48.dp).tap(role = Role.Tab) { g.setFilters(g.filters.copy(game = id, ranks = emptySet(), fields = emptyMap())) }.semantics { selected = i == at }.drawBehind { if (i == at) drawRect(Ink.accent, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) }.padding(horizontal = 14.dp), Alignment.Center) { Text(name, type.strong, if (i == at) Ink.text else Ink.muted, lines = 1) }
            }
        }
        return
    }
    // Longer names get more room, so two long ones never touch.
    val parts = games.map { it.second.length + 5f }
    val sum = parts.sum()
    val x by animateFloatAsState(parts.take(at).sum() / sum, spring(0.8f, 500f))
    val wide by animateFloatAsState(parts[at] / sum, spring(0.8f, 500f))
    Row(Modifier.padding(horizontal = Gutter).fillMaxWidth().drawBehind {
        drawRect(Ink.line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        drawRect(Ink.accent, Offset(size.width * x, size.height - 3.dp.toPx()), Size(size.width * wide, 3.dp.toPx()))
    }) {
        games.forEachIndexed { i, (id, name) ->
            Box(Modifier.weight(parts[i]).heightIn(min = 48.dp).tap(role = Role.Tab) { g.setFilters(g.filters.copy(game = id, ranks = emptySet(), fields = emptyMap())) }.semantics { selected = i == at }, Alignment.Center) { Text(name, type.strong, if (i == at) Ink.text else Ink.muted, lines = 1) }
        }
    }
}

private fun priceLabel(min: Int?, max: Int?) = when { min == null -> "Up to ${rupees(max!!)}"; max == null -> "${rupees(min)} and up"; else -> "${rupees(min)} to ${rupees(max)}" }

@Composable
private fun Applied(g: AppGraph) {
    val f = g.filters
    AnimatedVisibility(f.count > 0, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            fun chip(key: String, text: String, without: Filters) = item(key) { Chip(text, true, Modifier.animateItem(), Icons.close, "Remove filter $text") { g.setFilters(without) } }
            if (f.minPrice != null || f.maxPrice != null) chip("price", priceLabel(f.minPrice, f.maxPrice), f.copy(minPrice = null, maxPrice = null))
            f.minLevel?.let { chip("level", "Level $it+", f.copy(minLevel = null)) }
            f.ranks.forEach { chip("r-$it", it, f.copy(ranks = f.ranks - it)) }
            f.logins.forEach { chip("l-$it", it, f.copy(logins = f.logins - it)) }
            g.config.games.find { it.id == f.game }?.filters?.forEach { x -> f.fields[x.key]?.let { v -> chip("f-${x.key}", when (x.kind) { "number" -> "${x.label} $v+"; "yesno" -> x.label; else -> v }, f.copy(fields = f.fields - x.key)) } }
            if (f.hideSold) chip("sold", "Sold hidden", f.copy(hideSold = false))
        }
    }
}

@Composable
private fun ColumnScope.SortSheet(g: AppGraph, o: Overlay) {
    SORTS.forEach { (id, name) ->
        val on = g.filters.sort == id
        Row(Modifier.fillMaxWidth().tap(role = Role.RadioButton) { g.setFilters(g.filters.copy(sort = id)); o.close() }.semantics { selected = on }.heightIn(min = 56.dp).padding(horizontal = Gutter), verticalAlignment = Alignment.CenterVertically) {
            Text(name, type.strong, modifier = Modifier.weight(1f)); if (on) Icon(Icons.check, Ink.accent)
        }
    }
    Spacer(Modifier.height(8.dp))
}

private val STEPS = listOf(0, 500, 1000, 2000, 3000, 5000, 7500, 10_000, 15_000, 20_000, 30_000, 50_000, null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.FilterSheet(g: AppGraph, o: Overlay) {
    var f by remember { mutableStateOf(g.filters) }
    var count by remember { mutableStateOf(g.browse.data?.total) }
    LaunchedEffect(f) { if (f != g.filters) { delay(250); count = g.count(f) } }
    val game = g.config.games.find { it.id == f.game }
    val sale = game?.let { it.mode == "sale" } ?: g.anySale
    val ranks = g.config.games.filter { f.game == null || it.id == f.game }.flatMap { it.ranks }.distinct()
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(20.dp)) {
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(if (sale) "Price" else "Worth", type.strong); Text(if (f.minPrice == null && f.maxPrice == null) "Any" else priceLabel(f.minPrice, f.maxPrice), type.stat, Ink.accent) }
            val lo = STEPS.indexOfLast { it != null && it <= (f.minPrice ?: 0) }.coerceAtLeast(0)
            val hi = f.maxPrice?.let { m -> STEPS.indexOfFirst { it == null || it >= m } } ?: STEPS.lastIndex
            RangeBar(STEPS.lastIndex, lo, hi, { i -> STEPS[i]?.let(::rupees) ?: "no limit" }) { a, b -> f = f.copy(minPrice = STEPS[a]?.takeIf { it > 0 }, maxPrice = STEPS[b]) }
        }
        Picks("Level", listOf(30, 40, 50, 60, 70).map { "$it+" }, setOfNotNull(f.minLevel?.let { "$it+" })) { s -> val n = s.dropLast(1).toInt(); f = f.copy(minLevel = if (f.minLevel == n) null else n) }
        Picks("Rank", ranks, f.ranks) { f = f.copy(ranks = if (it in f.ranks) f.ranks - it else f.ranks + it) }
        game?.filters?.forEach { x ->
            fun set(v: String) { f = f.copy(fields = if (f.fields[x.key] == v) f.fields - x.key else f.fields + (x.key to v)) }
            when (x.kind) {
                "number" -> Picks(x.label, listOf(10, 50, 100).map { "$it+" }, setOfNotNull(f.fields[x.key]?.let { "$it+" })) { set(it.dropLast(1)) }
                "choice" -> Picks(x.label, x.options, setOfNotNull(f.fields[x.key])) { set(it) }
                "yesno" -> Picks(x.label, listOf("Yes"), if (x.key in f.fields) setOf("Yes") else emptySet()) { set("true") }
            }
        }
        if (sale) Picks("Login type", g.config.loginTypes, f.logins) { f = f.copy(logins = if (it in f.logins) f.logins - it else f.logins + it) }
        if (sale) Picks("Sold profiles", listOf("Hide sold"), if (f.hideSold) setOf("Hide sold") else emptySet()) { f = f.copy(hideSold = !f.hideSold) }
        Spacer(Modifier.height(4.dp))
    }
    Row(Modifier.fillMaxWidth().padding(Gutter, 12.dp), Arrangement.spacedBy(10.dp)) {
        Btn("Clear", look = Look.Plain) { f = Filters(game = f.game, q = f.q, sort = f.sort) }
        Btn(when (count) { null -> "Show results"; 0 -> "Nothing matches"; 1 -> "Show 1 profile"; else -> "Show $count profiles" }, Modifier.weight(1f), enabled = count != 0) { g.setFilters(f); o.close() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Picks(title: String, all: List<String>, on: Set<String>, onPick: (String) -> Unit) = Column {
    Text(title, type.strong)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { Chip(it, it in on) { onPick(it) } } }
}

/** Two handles that snap to steps. Each handle can also be moved by a screen reader. */
@Composable
private fun RangeBar(last: Int, lo: Int, hi: Int, name: (Int) -> String, onChange: (Int, Int) -> Unit) {
    val low by rememberUpdatedState(lo)
    val high by rememberUpdatedState(hi)
    val change by rememberUpdatedState(onChange)
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(Modifier.fillMaxWidth().height(52.dp)) {
        val density = LocalDensity.current
        val pad = 14.dp
        val span = with(density) { (maxWidth - pad * 2).toPx() }
        fun at(x: Float) = ((x - with(density) { pad.toPx() }) / span * last).let { kotlin.math.round(it).toInt() }.coerceIn(0, last)
        val a by animateFloatAsState(lo.toFloat() / last, spring(0.8f, 900f))
        val b by animateFloatAsState(hi.toFloat() / last, spring(0.8f, 900f))
        var moving by remember { mutableStateOf(0) }
        fun move(x: Float) {
            val s = at(x)
            if (moving == 1 && s < high && s != low) { change(s, high); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
            if (moving == 2 && s > low && s != high) { change(low, s); haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
        }
        fun pick(x: Float) { val s = (x - with(density) { pad.toPx() }) / span * last; moving = if (kotlin.math.abs(s - low) < kotlin.math.abs(s - high) || (low == high && s < low)) 1 else 2 }
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxSize()
                .slide({ pick(it); move(it) }, { move(it) }),
        ) {
            val y = size.height / 2
            val x0 = pad.toPx()
            drawLine(Ink.line, Offset(x0, y), Offset(x0 + span, y), 4.dp.toPx())
            drawLine(Ink.accent, Offset(x0 + span * a, y), Offset(x0 + span * b, y), 4.dp.toPx())
            for (p in listOf(a, b)) drawRect(Ink.text, Offset(x0 + span * p - 7.dp.toPx(), y - 13.dp.toPx()), Size(14.dp.toPx(), 26.dp.toPx()))
        }
        @Composable fun Handle(label: String, v: Int, range: IntRange, set: (Int) -> Unit) = Box(Modifier.offset(x = (maxWidth - pad * 2) * (v.toFloat() / last) - 10.dp).size(48.dp).semantics {
            contentDescription = label; stateDescription = name(v)
            progressBarRangeInfo = ProgressBarRangeInfo(v.toFloat(), 0f..last.toFloat(), last - 1)
            setProgress { t -> val s = kotlin.math.round(t).toInt(); if (s in range) { set(s); true } else false }
        })
        Handle("Lowest price", lo, 0 until hi) { change(it, high) }
        Handle("Highest price", hi, lo + 1..last) { change(low, it) }
    }
}

@Composable
private fun Modifier.slide(down: (Float) -> Unit, drag: (Float) -> Unit): Modifier {
    val onDown by rememberUpdatedState(down)
    val onDrag by rememberUpdatedState(drag)
    return pointerInput(Unit) {
        awaitEachGesture {
            val first = awaitFirstDown()
            first.consume()
            onDown(first.position.x)
            horizontalDrag(first.id) { it.consume(); onDrag(it.position.x) }
        }
    }
}
