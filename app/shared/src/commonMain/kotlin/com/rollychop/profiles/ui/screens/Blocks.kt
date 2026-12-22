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

/**
 * Draws a server-driven block. [part] draws one of the app's own parts by name.
 * A block this version does not know is skipped, so the server can add new ones safely.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Block(g: AppGraph, n: Node, modifier: Modifier = Modifier, part: @Composable (String) -> Unit = {}) {
    when (n.type) {
        "column" -> Column(modifier.fillMaxWidth().box(g, n), Arrangement.spacedBy(room(n.gap)), when (n.align) { "center" -> Alignment.CenterHorizontally; "end" -> Alignment.End; else -> Alignment.Start }) { n.children.forEach { Block(g, it, part = part) } }
        "row" -> {
            // These two scroll sideways themselves and cannot be measured inside a row.
            val outer = part
            val part: @Composable (String) -> Unit = { if (it != "gallery" && it != "similar") outer(it) }
            val side: Arrangement.Horizontal = when (n.align) { "between" -> Arrangement.SpaceBetween; "center" -> Arrangement.spacedBy(room(n.gap), Alignment.CenterHorizontally); "end" -> Arrangement.spacedBy(room(n.gap), Alignment.End); else -> Arrangement.spacedBy(room(n.gap)) }
            when {
                n.scroll -> Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).box(g, n), Arrangement.spacedBy(room(n.gap)), Alignment.CenterVertically) { n.children.forEach { Slim(it) { Block(g, it, part = part) } } }
                n.wrap -> FlowRow(modifier.fillMaxWidth().box(g, n), side, Arrangement.spacedBy(room(n.gap))) { n.children.forEach { Slim(it) { Block(g, it, part = part) } } }
                // With large text, side-by-side parts stack so nothing is cut.
                roomy -> Column(modifier.fillMaxWidth().box(g, n), Arrangement.spacedBy(room(n.gap))) { n.children.forEach { Block(g, it, part = part) } }
                else -> Row(modifier.fillMaxWidth().box(g, n), side, Alignment.CenterVertically) { n.children.forEach { c -> val w = if (c.weight > 0f) c.weight else if (c.type in STRETCHY) 1f else 0f; if (w > 0f) Box(Modifier.weight(w)) { Block(g, c, part = part) } else Slim(c) { Block(g, c, part = part) } } }
            }
        }
        "text" -> Text(n.text, style(n.style), ink(n.color, Ink.text), modifier.then(if (n.style == "hero" || n.style == "title") Modifier.semantics { heading() } else Modifier), n.lines.coerceAtLeast(1), when (n.align) { "center" -> TextAlign.Center; "end" -> TextAlign.End; else -> null })
        "image" -> Photo(n.url, n.label, modifier.fillMaxWidth().aspectRatio(n.ratio.coerceIn(0.3f, 4f)).clip(Corner), if (n.fit) ContentScale.Fit else ContentScale.Crop)
        "button" -> n.action?.let { a -> Btn(n.text, modifier.fillMaxWidth(), when (n.look) { "plain" -> Look.Plain; "quiet" -> Look.Quiet; else -> Look.Main }) { g.openLink(a) } }
        "mark" -> Mark(n.text, icon(n.icon), ink(n.color, Ink.text), modifier)
        "chip" -> if (n.action != null) Chip(n.text, modifier = modifier, trailing = Icons.chevron) { g.openLink(n.action) } else Text(n.text, type.small, modifier = modifier.background(Ink.raised, ButtonCorner).padding(horizontal = 10.dp, vertical = 6.dp))
        "meter" -> Meter(n.value, n.max, ink(n.color, Ink.accent), modifier)
        "divider" -> Box(modifier.fillMaxWidth().height(1.dp).background(Ink.line))
        "space" -> Spacer(modifier.height(room(n.size.coerceIn(0, 96))))
        "native" -> part(n.name)
    }
}

/** Lets full-width blocks take only the room they need inside a row. */
@Composable private fun Slim(n: Node, content: @Composable () -> Unit) = Box(if (n.type in STRETCHY) Modifier.width(140.dp) else Modifier.width(IntrinsicSize.Max)) { content() }
/** Blocks with no width of their own. */
private val STRETCHY = setOf("image", "meter", "divider")

private fun Modifier.box(g: AppGraph, n: Node): Modifier {
    var m = this
    if (n.action != null) m = m.tap { g.openLink(n.action) }
    val fill = n.bg?.let { ink(it, Ink.surface) }
    if (fill != null || n.border) m = m.sheet(Corner, fill ?: Color.Transparent, if (n.border) Ink.line else Color.Transparent)
    return m.padding(room(n.pad.coerceIn(0, 48)))
}
@Composable
private fun style(name: String) = when (name) { "hero" -> type.hero; "title" -> type.title; "price" -> type.price; "stat" -> type.stat; "strong" -> type.strong; "small" -> type.small; "label" -> type.label; else -> type.body }
private fun ink(name: String?, other: Color) = when (name) {
    "bg" -> Ink.bg; "surface" -> Ink.surface; "raised" -> Ink.raised; "line" -> Ink.line; "text" -> Ink.text; "muted" -> Ink.muted; "accent" -> Ink.accent
    "onAccent" -> Ink.onAccent; "checked" -> Ink.checked; "pending" -> Ink.pending; "danger" -> Ink.danger; else -> other
}
private fun icon(name: String?) = when (name) { "close" -> Icons.close; "clock" -> Icons.clock; "alert" -> Icons.alert; "help" -> Icons.help; "lock" -> Icons.lock; "medal" -> Icons.medal; "star" -> Icons.star; else -> Icons.check }

/** A page that exists only on the server, such as "about". */
@Composable
fun PageScreen(g: AppGraph, name: String) {
    var page by remember(name) { mutableStateOf(g.savedScreen(name)) }
    var tries by remember { mutableStateOf(0) }
    var done by remember(name) { mutableStateOf(false) }
    LaunchedEffect(name, tries, g.refreshed) { done = false; page = g.screen(name); done = true }
    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar(page?.title.orEmpty(), g::back)
        val p = page
        when {
            p != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = WindowInsets.navigationBars.asPaddingValues()) { item { Block(g, p.root) } }
            done && g.offline -> Empty(Icons.alert, "You are offline", "This page is not saved on your phone yet.", "Try again") { tries++ }
            done -> Empty(Icons.help, "This page is gone", "It may have been moved or switched off.", "Go back", onAction = g::back)
            else -> Bone(Modifier.padding(Gutter).fillMaxWidth().height(220.dp))
        }
    }
}
