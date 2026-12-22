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
fun SavedScreen(g: AppGraph, bottom: Dp) {
    LaunchedEffect(g.server) { if (g.saved.isNotEmpty()) g.refreshSaved() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Saved")
        if (g.saved.isEmpty()) Empty(Icons.save, "Nothing saved yet", "Tap the ribbon on a profile to keep it here. We show you when its price drops.", "Browse profiles") { g.go(Tab.Browse) }
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Gutter, 4.dp, Gutter, bottom + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(g.saved, { it.card.id }) { s ->
                Column(Modifier.animateItem(), Arrangement.spacedBy(6.dp)) {
                    if (s.card.price < s.savedPrice) Mark("Price dropped by ${rupees(s.savedPrice - s.card.price)}", Icons.check, Ink.checked)
                    RowCard(g, s.card, "saved", was = s.savedPrice)
                }
            }
        }
    }
}

@Composable
fun InboxScreen(g: AppGraph) {
    val l = g.inbox
    LaunchedEffect(Unit) { g.loadInbox().join(); if ((l.data?.unread ?: 0) > 0) { delay(1500); runCatching { g.api.markRead() }; g.loadInbox() } }
    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar("Notifications", g::back)
        val data = l.data
        when {
            data == null && l.error != null -> Empty(Icons.alert, "Can't load notifications", l.error!!.message, "Try again") { g.loadInbox() }
            data == null -> Column(Modifier.padding(Gutter), Arrangement.spacedBy(12.dp)) { repeat(3) { Bone(Modifier.fillMaxWidth().height(72.dp)) } }
            data.items.isEmpty() -> Empty(Icons.bell, "Nothing yet", "Order updates and new drops land here.")
            else -> LazyColumn(contentPadding = PaddingValues(Gutter, 4.dp, Gutter, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val today = day(now())
                val (new, old) = data.items.partition { day(it.createdAt) == today }
                fun group(name: String, items: List<Note>) { if (items.isNotEmpty()) { item(name) { Text(name, type.label, Ink.muted) }; items(items, { it.id }) { NoteRow(g, it) } } }
                group("Today", new); group("Earlier", old)
            }
        }
    }
}

@Composable
private fun NoteRow(g: AppGraph, n: Note) =
    Row(Modifier.fillMaxWidth().tap(enabled = n.link != null) { n.link?.let(g::openPath) }.background(Ink.surface, Corner).border(1.dp, if (n.readAt == null) Ink.outline else Ink.line, Corner).padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(if (n.readAt == null) Ink.accent else Color.Transparent))
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(n.title, type.strong); Text(n.body, type.small, Ink.muted); Text(ago(n.createdAt), type.label, Ink.muted) }
    }

@Composable
fun SettingsScreen(g: AppGraph) {
    val overlay = LocalOverlay.current
    Column(Modifier.fillMaxSize().background(Ink.bg).imePadding()) {
        TopBar("Settings", g::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) {
            Panel {
                if (g.user != null) { FactRow("Signed in as", g.user!!); Btn("Sign out", Modifier.fillMaxWidth(), Look.Plain) { g.signOut(); overlay.say("Signed out") } }
                else { Text("Sign in to buy and to see your orders.", color = Ink.muted); Btn("Sign in", Modifier.fillMaxWidth()) { g.open(Route.SignIn()) } }
            }
            Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
                Line("How buying works") { Para("Pick a profile and pay. We hold it for you while you pay.", "Once we see your payment, we prepare the login and send it to your order page.", "Sign in, change the password and the linked email, then tell us it works. If it does not, report it from the same page.") }
                Line("Stay safe") { Para("Pay only from the payment page in this app. We never ask for money in a chat.", "Never share your own OTP or password with anyone, including us.", "Publishers do not allow account sales. An account can be banned or claimed back.") }
                Line("About") { Para("Loadout ${g.platform.versionName}", "Not linked to, or approved by, Krafton, Garena or any game publisher. Game names belong to their owners.", "Fonts: Big Shoulders and Manrope, both under the SIL Open Font License 1.1.") }
                if (g.config.supportUrl.isNotEmpty()) Row(Modifier.fillMaxWidth().tap { g.platform.open(g.config.supportUrl) }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text("Get help", type.strong, modifier = Modifier.weight(1f)); Icon(Icons.chevron, Ink.muted, 18.dp) }
            }
            if (g.platform.apiUrl.isEmpty()) TestServer(g)
            Spacer(Modifier.navigationBarsPadding().height(12.dp))
        }
    }
}

/** Only in builds without a fixed server address. */
@Composable
private fun TestServer(g: AppGraph) {
    val overlay = LocalOverlay.current
    var url by rememberSaveable { mutableStateOf(g.server) }
    Panel {
        Mark(if (g.demo) "Test build on dummy data" else "Test build on your server", Icons.alert, Ink.pending)
        Text("Leave this empty for dummy data, or enter your backend's address on the same Wi-Fi.", type.small, Ink.muted)
        Field(url, { url = it }, "Server address", hint = "http://192.168.1.5:8080", options = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
        Btn("Use this server", Modifier.fillMaxWidth(), Look.Plain) {
            if (url.isBlank() || Regex("https?://[^\\s/]+/?").matches(url.trim())) { g.useServer(url); overlay.say(if (url.isBlank()) "Using dummy data" else "Using ${url.trim()}") } else overlay.say("Start the address with http:// or https://")
        }
    }
}

@Composable
private fun Line(title: String, body: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, spring(0.7f, 500f))
    Column(Modifier.animateContentSize(spring(0.9f, 600f))) {
        Row(Modifier.fillMaxWidth().tap(depth = 0.99f) { open = !open }.semantics { stateDescription = if (open) "Open" else "Closed" }.heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, type.strong, modifier = Modifier.weight(1f)); Icon(Icons.chevron, Ink.muted, 18.dp, modifier = Modifier.graphicsLayer { rotationZ = turn })
        }
        if (open) body()
    }
}

@Composable private fun Para(vararg p: String) = Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), Arrangement.spacedBy(8.dp)) { p.forEach { Text(it, type.small, Ink.muted) } }
