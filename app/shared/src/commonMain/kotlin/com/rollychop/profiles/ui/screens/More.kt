package com.rollychop.profiles.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.selection.toggleable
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

@Composable
fun SavedScreen(g: AppGraph, bottom: Dp, onBack: (() -> Unit)? = null) {
    LaunchedEffect(g.server, g.refreshed) { if (g.saved.isNotEmpty()) g.refreshSaved() }
    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar("Saved", onBack)
        if (g.saved.isEmpty()) Empty(Icons.save, "Nothing saved yet", "Tap the ribbon on a profile to keep it here. It works offline too.", "Browse profiles") { g.go(Tab.Browse) }
        else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Gutter, 4.dp, Gutter, bottom + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(g.saved, { it.card.id }) { s ->
                Column(Modifier.animateItem(fadeInSpec = null), Arrangement.spacedBy(6.dp)) {
                    if (s.card.forSale && s.card.price < s.savedPrice) Mark("Price dropped by ${rupees(s.savedPrice - s.card.price)}", Icons.check, Ink.checked)
                    RowCard(g, s.card, "saved", was = s.savedPrice)
                }
            }
        }
    }
}

@Composable
fun InboxScreen(g: AppGraph) {
    val l = g.inbox
    LaunchedEffect(Unit) { g.loadInbox().join(); delay(1500); g.markSeen() }
    Column(Modifier.fillMaxSize().background(Ink.bg).navigationBarsPadding()) {
        TopBar("Notifications", g::back)
        val data = l.data
        when {
            data == null && l.error != null -> Empty(Icons.alert, "Can't load notifications", l.error!!.message, "Try again") { g.loadInbox() }
            data == null -> Column(Modifier.padding(Gutter), Arrangement.spacedBy(12.dp)) { repeat(3) { Bone(Modifier.fillMaxWidth().height(72.dp)) } }
            data.items.isEmpty() -> Empty(Icons.bell, "Nothing yet", "Updates about your orders and tournaments land here.")
            else -> LazyColumn(contentPadding = PaddingValues(Gutter, 4.dp, Gutter, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (l.error != null) item("s-stale") { StaleNote("Offline. Saved ${ago(l.at)}.") { g.loadInbox() } }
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
    Column(Modifier.fillMaxSize().background(Ink.bg).imePadding().navigationBarsPadding()) {
        TopBar("Settings", g::back)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) {
            Panel {
                if (g.user != null) { FactRow("Signed in as", g.user!!); Btn("Sign out", Modifier.fillMaxWidth(), Look.Plain) { g.signOut(); overlay.say("Signed out") } }
                else { Text("Sign in to join tournaments and see your orders.", color = Ink.muted); Btn("Sign in", Modifier.fillMaxWidth()) { g.open(Route.SignIn()) } }
            }
            Panel(padding = PaddingValues(0.dp), gap = 0.dp) {
                // Always here, even when the server leaves them out of the bottom bar.
                if (Tab.Orders !in g.tabs) Go("Your orders") { g.open(Route.TabPage(Tab.Orders)) }
                if (Tab.Saved !in g.tabs) Go("Saved profiles") { g.open(Route.TabPage(Tab.Saved)) }
                if (!g.mustUpdate) g.update?.let { u -> Line("Update ready") { UpdateCard(g, u) } }
                Go("How worth is worked out") { g.open(Route.Page("about")) }
                if (g.anySale) Line("How buying works") { Para("Pick a profile and pay. We hold it for you while you pay.", "Once we see your payment, we prepare the login and send it to your order page.", "Sign in, change the password and the linked email, then tell us it works. If it does not, report it from the same page.") }
                Line("Stay safe") { Para("Pay only from the payment page in this app. We never ask for money in a chat.", "Never share your own OTP or password with anyone, including us.", "We sell only where the publisher allows it. An account can still be banned or claimed back.") }
                Line("About") { Para("Version ${g.platform.versionName}", "Not linked to, or approved by, any game publisher. All artwork is our own.", "Fonts: Big Shoulders and Manrope, both under the SIL Open Font License 1.1.") }
                if (g.ads.spec != null && g.ads.choices?.collectAsState()?.value == true) Go("Ad choices") { g.ads.openChoices() }
                if (g.config.supportUrl.isNotEmpty()) Go("Get help") { g.platform.open(g.config.supportUrl) }
            }
            g.demo?.let { DemoSwitches(g, it) }
            if (g.platform.apiUrl.isEmpty()) TestServer(g)
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Only in builds without a fixed server address. */
@Composable
private fun TestServer(g: AppGraph) {
    val overlay = LocalOverlay.current
    var url by rememberSaveable { mutableStateOf(g.server) }
    Panel {
        Mark(if (g.demo != null) "Test build on dummy data" else "Test build on your server", Icons.alert, Ink.pending)
        Text("Leave this empty for dummy data, or enter your backend's address on the same Wi-Fi.", type.small, Ink.muted)
        if (g.demo == null) AdNote(g)
        Field(url, { url = it }, "Server address", hint = "http://192.168.1.5:8080", options = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done))
        Btn("Use this server", Modifier.fillMaxWidth(), Look.Plain) {
            if (url.isBlank() || Regex("https?://[^\\s/]+/?").matches(url.trim())) { g.useServer(url); overlay.say(if (url.isBlank()) "Using dummy data" else "Using ${url.trim()}") } else overlay.say("Start the address with http:// or https://")
        }
    }
}

@Composable
private fun AdNote(g: AppGraph) {
    val last = g.ads.last?.collectAsState()?.value
    if (g.ads.spec != null && !last.isNullOrEmpty()) Text("Last ad: $last", type.small, Ink.muted)
}

/** Lets a tester see the experiments without a server. */
@Composable
private fun DemoSwitches(g: AppGraph, demo: DemoApi) = Panel(gap = 4.dp) {
    Text("Try things out", type.strong)
    Switch("Pretend to be offline", demo.down) { demo.down = it; g.refreshAll() }
    Switch("Profile pages drawn by the server", demo.layouts) { demo.layouts = it; g.refreshAll() }
    Switch("Show test ads", demo.ads) { demo.ads = it; g.refreshAll() }
    AdNote(g)
    Text("How new orders are paid", type.label, Ink.muted, Modifier.padding(top = 8.dp))
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { DemoApi.PAY.forEach { name -> Chip(name, demo.pay == name) { demo.pay = name } } }
    Text("App update", type.label, Ink.muted, Modifier.padding(top = 8.dp))
    FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { listOf("None", "Optional", "Required").forEachIndexed { i, name -> Chip(name, demo.update == i) { demo.update = i; g.refreshAll() } } }
    Text("Look", type.label, Ink.muted, Modifier.padding(top = 8.dp))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { listOf("Night", "Paper", "Harbour").forEach { name -> Chip(name, demo.look == name) { demo.look = name; g.refreshAll() } } }
}

@Composable
private fun Switch(text: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(text, modifier = Modifier.weight(1f))
        val x by animateFloatAsState(if (on) 1f else 0f, spring(0.7f, 700f))
        Box(Modifier.size(46.dp, 26.dp).background(if (on) Ink.accent else Ink.raised, ButtonCorner).border(1.dp, if (on) Ink.accent else Ink.outline, ButtonCorner).padding(4.dp)) { Box(Modifier.size(18.dp).graphicsLayer { translationX = x * 20.dp.toPx() }.background(if (on) Ink.onAccent else Ink.muted, ButtonCorner)) }
    }

@Composable
private fun Go(title: String, onClick: () -> Unit) = Row(Modifier.fillMaxWidth().tap(depth = 0.99f, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, type.strong, modifier = Modifier.weight(1f)); Icon(Icons.chevron, Ink.muted, 18.dp) }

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
