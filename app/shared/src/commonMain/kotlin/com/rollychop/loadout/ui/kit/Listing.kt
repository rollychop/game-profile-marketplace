package com.rollychop.loadout.ui.kit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.rollychop.loadout.AppGraph
import com.rollychop.loadout.Route
import com.rollychop.loadout.model.Card
import com.rollychop.loadout.model.Stat
import com.rollychop.loadout.util.day
import com.rollychop.loadout.util.rupees
import kotlinx.coroutines.launch

@Composable
fun Photo(url: String?, description: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) =
    Box(modifier.background(Ink.raised)) { if (url != null) AsyncImage(url, description, Modifier.fillMaxSize(), contentScale = scale) }

/** Fixed columns, so the eye can run down a list and compare. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatStrip(stats: List<Stat>, modifier: Modifier = Modifier) =
    FlowRow(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(4.dp)) {
        stats.forEachIndexed { i, it -> Column(Modifier.widthIn(min = if (i == 1) 76.dp else 40.dp)) { Text(it.label, type.label.copy(fontSize = type.label.fontSize * 0.92f), Ink.muted, lines = 1); Text(it.value, type.stat, lines = 1) } }
    }

@Composable
fun Status(c: Card, modifier: Modifier = Modifier) = when {
    c.sold -> Mark("Sold", Icons.close, Ink.danger, modifier, 1)
    c.reserved -> Mark("On hold", Icons.clock, Ink.pending, modifier, 1)
    c.checkedAt != null -> Mark("Checked ${day(c.checkedAt)}", Icons.check, Ink.checked, modifier, 1)
    else -> Mark("Not checked yet", Icons.clock, Ink.muted, modifier, 1)
}

@Composable
fun SaveBtn(g: AppGraph, c: Card, modifier: Modifier = Modifier) {
    val on = g.isSaved(c.id)
    val pop = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    IconBtn(if (on) Icons.saved else Icons.save, if (on) "Remove ${c.title} from saved" else "Save ${c.title}", modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, if (on) Ink.accent else Ink.text) {
        g.toggleSaved(c)
        if (!on) scope.launch { pop.animateTo(1.25f, spring(0.4f, 900f)); pop.animateTo(1f, spring(0.4f, 500f)) }
    }
}

@Composable
private fun Stub(g: AppGraph, c: Card, was: Int? = null) =
    Row(Modifier.fillMaxWidth().perforation().heightIn(min = 48.dp).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text(rupees(c.price), type.price, if (c.sold) Ink.muted else Ink.accent, lines = 1)
            (was?.takeIf { it > c.price } ?: c.mrp)?.let { Text(rupees(it), type.small, Ink.muted, lines = 1, strike = true) }
        }
        if (!roomy) Status(c)
        SaveBtn(g, c)
    }

private fun Card.spoken() = "$title, $gameName, ${rupees(price)}, ${stats.joinToString { "${it.label.lowercase()} ${it.value}" }}"

/** Compact ticket for lists. About three fit on a small phone. */
@Composable
fun RowCard(g: AppGraph, c: Card, from: String, modifier: Modifier = Modifier, was: Int? = null) {
    val shape = remember { TicketShape(48.dp) }
    Column(modifier.fillMaxWidth().tap(role = null) { g.open(Route.Listing(c.id, from)) }.background(Ink.surface, shape).border(1.dp, Ink.line, shape).semantics(mergeDescendants = false) { contentDescription = c.spoken() }) {
        Row(Modifier.padding(10.dp), Arrangement.spacedBy(12.dp)) {
            Photo(c.thumb, null, Modifier.shared("$from-${c.id}").size(100.dp, 80.dp).clip(Corner).graphicsLayer { alpha = if (c.sold) 0.5f else 1f })
            Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                Text("${c.code}  ${c.loginTypes.joinToString("/")}", type.label, Ink.muted, lines = 1)
                Text(c.title, type.strong, lines = if (roomy) 4 else 2)
                if (!roomy) StatStrip(c.stats)
            }
        }
        if (roomy) Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) { StatStrip(c.stats); Status(c) }
        Stub(g, c, was)
    }
}

/** Large ticket for sideways rows. */
@Composable
fun BigCard(g: AppGraph, c: Card, from: String, modifier: Modifier = Modifier) {
    val shape = remember { TicketShape(48.dp) }
    Column(modifier.width(280.dp).tap(role = null) { g.open(Route.Listing(c.id, from)) }.background(Ink.surface, shape).border(1.dp, Ink.line, shape).clip(shape).semantics(mergeDescendants = false) { contentDescription = c.spoken() }) {
        Photo(c.image?.url ?: c.thumb, null, Modifier.shared("$from-${c.id}").fillMaxWidth().aspectRatio(20f / 9f))
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
            Text(c.title, type.strong, lines = 1)
            StatStrip(c.stats)
            Text(c.chips.joinToString(", ").ifEmpty { c.gameName }, type.small, Ink.muted, lines = 1)
            if (roomy) Status(c)
        }
        Stub(g, c)
    }
}
