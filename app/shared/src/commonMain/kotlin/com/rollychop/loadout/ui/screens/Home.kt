package com.rollychop.loadout.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
fun HomeScreen(g: AppGraph, bottom: Dp) {
    val home = g.home
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 60.dp).padding(start = Gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("LOADOUT", type.title, modifier = Modifier.weight(1f))
            Box {
                IconBtn(Icons.bell, if ((g.inbox.data?.unread ?: 0) > 0) "Notifications, ${g.inbox.data?.unread} new" else "Notifications") { g.open(if (g.user == null) Route.SignIn(Route.Inbox) else Route.Inbox) }
                if (g.user != null && (g.inbox.data?.unread ?: 0) > 0) Box(Modifier.align(Alignment.TopEnd).padding(top = 11.dp, end = 11.dp).size(9.dp).background(Ink.accent))
            }
            IconBtn(Icons.gear, "Settings") { g.open(Route.Settings) }
        }
        Pull(home.busy, { g.refreshAll() }, Modifier.fillMaxSize().clipToBounds()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottom + 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                item("search") { SearchDoor { g.go(Tab.Browse) } }
                if (home.error != null && home.data != null) item("stale") { StaleNote("Offline. Showing what we had ${ago(home.at)}.") { g.refreshAll() } }
                val data = home.data
                when {
                    data != null -> data.sections.forEach { section(g, it) }
                    home.error != null -> item("error") { Empty(Icons.alert, "Can't load the shop", home.error!!.message, "Try again") { g.refreshAll() } }
                    else -> item("bones") { Column(Modifier.padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) { Bone(Modifier.fillMaxWidth().height(170.dp)); Bone(Modifier.fillMaxWidth().height(52.dp)); repeat(2) { Bone(Modifier.fillMaxWidth().height(156.dp)) } } }
                }
            }
        }
    }
}

@Composable
private fun SearchDoor(onClick: () -> Unit) =
    Row(Modifier.padding(horizontal = Gutter).fillMaxWidth().tap(onClick = onClick).background(Ink.surface, Corner).border(1.dp, Ink.outline, Corner).heightIn(min = 52.dp).padding(horizontal = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Icons.search, Ink.muted, 20.dp); Text("Search a gun, outfit or ID", color = Ink.muted, lines = 1)
    }

@Composable
fun StaleNote(text: String, onRetry: () -> Unit) =
    Row(Modifier.padding(horizontal = Gutter).fillMaxWidth().tap("Try again", onClick = onRetry).background(Ink.raised, Corner).padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Icon(Icons.clock, Ink.pending, 18.dp); Text(text, type.small, modifier = Modifier.weight(1f)); Text("Retry", type.label, Ink.accent)
    }

/** The server decides which of these appear and in what order. */
private fun LazyListScope.section(g: AppGraph, s: Section) {
    when (s) {
        is Section.Hero -> item(s.id, "hero") { Hero(g, s) }
        is Section.Games -> item(s.id, "games") {
            Row(Modifier.padding(horizontal = Gutter), Arrangement.spacedBy(10.dp)) {
                s.games.forEach { game ->
                    Row(Modifier.weight(1f).tap { g.openLink(Link("browse", game = game.id)) }.background(Ink.surface, Corner).border(1.dp, Ink.line, Corner).heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(game.name, type.strong, modifier = Modifier.weight(1f), lines = 1); Text("${game.count}", type.stat, Ink.accent)
                    }
                }
            }
        }
        is Section.Budget -> item(s.id, "budget") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Title(s.title, Modifier.padding(horizontal = Gutter))
                LazyRow(contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(s.chips) { c -> Chip(c.label) { g.openLink(c.link) } } }
            }
        }
        is Section.Rail -> item(s.id, "rail") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Head(s.title) { g.openLink(s.query.copy(type = "browse")) }
                val row = rememberLazyListState()
                LazyRow(state = row, flingBehavior = rememberSnapFlingBehavior(row), contentPadding = PaddingValues(horizontal = Gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(s.items, { it.id }) { BigCard(g, it, s.id) }
                }
            }
        }
        is Section.Listings -> {
            item(s.id, "head") { Head(s.title) { g.openLink(s.query.copy(type = "browse")) } }
            items(s.items, { "${s.id}-${it.id}" }, { "row" }) { RowCard(g, it, s.id, Modifier.padding(horizontal = Gutter)) }
        }
        is Section.Notice -> item(s.id, "notice") {
            Panel(Modifier.padding(horizontal = Gutter)) {
                Mark(s.title, if (s.tone == "warning") Icons.alert else Icons.help, if (s.tone == "warning") Ink.pending else Ink.text)
                Text(s.body, type.small, Ink.muted)
            }
        }
        is Section.Ad -> item(s.id, "ad") { AdSpace(s.placement) }
        is Section.Unknown -> Unit
    }
}

@Composable
private fun Head(title: String, onAll: () -> Unit) =
    Row(Modifier.fillMaxWidth().padding(start = Gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Title(title, Modifier.weight(1f))
        Box(Modifier.heightIn(min = 48.dp).tap("See all, $title", onClick = onAll).padding(horizontal = 12.dp), Alignment.Center) { Text("See all", type.label, Ink.accent) }
    }

@Composable
private fun Hero(g: AppGraph, s: Section.Hero) {
    val shape = remember { TicketShape(56.dp) }
    Column(Modifier.padding(horizontal = Gutter).fillMaxWidth().tap(s.cta) { g.openLink(s.link) }.background(Ink.accent, shape).clip(shape)) {
        if (s.image.isNotEmpty()) Photo(s.image, null, Modifier.fillMaxWidth().aspectRatio(20f / 9f))
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(6.dp)) {
            Text(s.title, type.hero, Ink.onAccent)
            Text(s.body, type.body, Ink.onAccent)
        }
        Row(Modifier.fillMaxWidth().drawBehind {
            drawLine(Ink.onAccent, Offset(12.dp.toPx(), 0f), Offset(size.width - 12.dp.toPx(), 0f), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
        }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(s.cta, type.strong, Ink.onAccent, Modifier.weight(1f)); Icon(Icons.chevron, Ink.onAccent)
        }
    }
}

/** Fixed height, so nothing jumps when an ad loads. The ad network's view goes inside later. */
@Composable
fun AdSpace(placement: String) =
    Box(Modifier.padding(horizontal = Gutter).fillMaxWidth().height(60.dp).background(Ink.surface, Corner).semantics { contentDescription = "Advertisement, $placement" }, Alignment.TopStart) {
        Text("Ad", type.label, Ink.muted, Modifier.padding(6.dp))
    }
