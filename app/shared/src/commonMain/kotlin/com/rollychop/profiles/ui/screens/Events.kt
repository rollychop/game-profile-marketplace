package com.rollychop.profiles.ui.screens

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
import com.rollychop.profiles.*
import com.rollychop.profiles.data.*
import com.rollychop.profiles.model.*
import com.rollychop.profiles.ui.kit.*
import com.rollychop.profiles.ui.kit.Icon
import com.rollychop.profiles.ui.kit.Text
import com.rollychop.profiles.util.*
import kotlinx.coroutines.*

private fun state(e: Event): Triple<String, androidx.compose.ui.graphics.vector.ImageVector, Color> = when (e.status) {
    "live" -> Triple("Live now", Icons.star, Ink.checked)
    "done" -> Triple("Finished", Icons.check, Ink.muted)
    "cancelled" -> Triple("Cancelled", Icons.close, Ink.danger)
    else -> if (e.joined >= e.slots && e.player == null) Triple("Full", Icons.close, Ink.muted) else Triple("Free to join", Icons.cup, Ink.accent)
}
private fun starts(e: Event) = "${day(e.startsAt)}, ${clock(e.startsAt)}"

@Composable
fun EventsScreen(g: AppGraph, bottom: Dp, onBack: (() -> Unit)? = null) {
    val l = g.events
    LaunchedEffect(g.server, g.user, g.refreshed) { g.loadEvents() }
    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar("Tournaments", onBack)
        Pull({ g.loadEvents() }, Modifier.fillMaxSize().clipToBounds()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Gutter, 4.dp, Gutter, bottom + 24.dp), verticalArrangement = Arrangement.spacedBy(room(12))) {
                val data = l.data
                when {
                    data == null && l.error != null -> item { Empty(Icons.alert, "Can't load tournaments", l.error!!.message, "Try again") { g.loadEvents() } }
                    data == null -> items(3) { Bone(Modifier.fillMaxWidth().height(130.dp)) }
                    data.isEmpty() -> item { Empty(Icons.cup, "No tournaments yet", "New ones show up here. Joining is always free.") }
                    else -> {
                        if (l.error != null) item("s-stale") { StaleNote("Offline. Saved ${ago(l.at)}.") { g.loadEvents() } }
                        items(data, { it.id }) { EventCard(g, it, Modifier.animateItem(fadeInSpec = null)) }
                    }
                }
            }
        }
    }
}

@Composable
fun EventCard(g: AppGraph, event: Event, modifier: Modifier = Modifier) {
    val (e, _) = g.seen(event)
    Panel(modifier.tap(role = null) { g.open(Route.EventPage(e.id)) }, gap = room(8)) {
        val (word, icon, color) = state(e)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Mark(word, icon, color); if (e.player != null) Mark("You're in", Icons.check, Ink.checked) }
        Text(e.title, type.title)
        Text(listOf(starts(e), e.gameName, e.format).filter { it.isNotBlank() }.joinToString(", "), type.small, Ink.muted)
        if (e.status == "open") Places(e)
    }
}

@Composable
private fun Places(e: Event) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Meter(e.joined.toFloat(), e.slots.toFloat()); Text("${e.joined} of ${e.slots} places taken", type.small, Ink.muted) }

@Composable
fun EventScreen(g: AppGraph, id: Int) {
    val overlay = LocalOverlay.current
    val load = remember(id) { Load<Event>().apply { data = g.events.data?.find { it.id == id } } }
    fun refresh() = g.load(load, "me-event-$id") { g.api.event(id) }
    LaunchedEffect(id, g.eventChanged, g.user, g.refreshed) { refresh() }
    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar("Tournament", g::back)
        val from = load.data
        if (from == null) { if (load.error != null) Empty(Icons.alert, "Can't open this tournament", load.error!!.message, "Try again") { refresh() } else Bone(Modifier.padding(Gutter).fillMaxWidth().height(240.dp)); return@Column }
        val (e, waiting) = g.seen(from)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(Gutter, 4.dp, Gutter, 24.dp), verticalArrangement = Arrangement.spacedBy(room(16))) {
            if (load.error != null) item { StaleNote("Offline. This may have changed.") { refresh() } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(room(8))) {
                    val (word, icon, color) = state(e)
                    Mark(word, icon, color)
                    Text(e.title, type.hero, modifier = Modifier.semantics { heading() })
                    Text(e.gameName, color = Ink.muted)
                }
            }
            if (e.results.isNotEmpty()) item {
                Panel(gap = room(10)) {
                    Text("Results", type.strong)
                    e.results.forEachIndexed { i, r -> Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text("${i + 1}", type.stat, if (i < 3) Ink.accent else Ink.muted, Modifier.widthIn(min = 24.dp)); Text(r.player, type.strong, modifier = Modifier.weight(1f)); Text(r.score, type.stat) } }
                }
            }
            item {
                Panel(gap = room(10)) {
                    FactRow("Starts", starts(e))
                    if (e.format.isNotBlank()) FactRow("Format", e.format)
                    if (e.prize.isNotBlank()) FactRow("Prize", e.prize)
                    FactRow("Entry", "Free")
                    if (e.status == "open") Places(e)
                }
            }
            if (e.rules.isNotBlank()) item { Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { Text("Rules", type.strong); Text(e.rules, color = Ink.muted) } }
        }
        if (e.status == "open" || e.player != null) Column(Modifier.fillMaxWidth().background(Ink.surface).perforation().navigationBarsPadding().padding(Gutter, 12.dp), Arrangement.spacedBy(10.dp)) {
            when {
                e.player != null -> {
                    Mark(if (waiting && g.offline) "Joining as ${e.player} when you are online" else "You're in as ${e.player}", if (waiting && g.offline) Icons.clock else Icons.check, if (waiting && g.offline) Ink.pending else Ink.checked)
                    if (e.status == "open") Btn("Leave", Modifier.fillMaxWidth(), Look.Plain) { g.leave(from) }
                }
                e.joined >= e.slots -> Btn("Every place is taken", Modifier.fillMaxWidth(), enabled = false) {}
                else -> Btn("Join for free", Modifier.fillMaxWidth()) {
                    if (g.user == null) g.open(Route.SignIn()) else overlay.show("Join ${e.title}") {
                        var name by remember { mutableStateOf("") }
                        val ok = name.trim().length >= 2
                        val send = { if (ok) { overlay.close(); g.join(from, name.trim()) } }
                        Column(Modifier.padding(Gutter), Arrangement.spacedBy(12.dp)) {
                            Field(name, { name = it.take(30) }, "Player name", hint = "Shown in the results", options = KeyboardOptions(imeAction = ImeAction.Done), onDone = send)
                            Btn("Join", Modifier.fillMaxWidth(), enabled = ok, onClick = send)
                        }
                    }
                }
            }
        } else Spacer(Modifier.navigationBarsPadding())
    }
}
