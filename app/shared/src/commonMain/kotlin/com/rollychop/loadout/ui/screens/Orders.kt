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

private data class Look3(val word: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val color: Color, val line: String)

private fun look(o: Order) = when (o.status) {
    "reserved" -> Look3("Waiting for payment", Icons.clock, Ink.pending, "Pay before the hold runs out.")
    "submitted" -> Look3("Checking your payment", Icons.clock, Ink.pending, "We are matching UTR ending ${o.utrLast4 ?: ""} with our bank.")
    "paid" -> Look3("Preparing your login", Icons.clock, Ink.pending, "You will have it within ${o.handoverHours} hours. Never share your own OTP with anyone.")
    "ready" -> Look3("Your login is ready", Icons.check, Ink.checked, "Sign in, change the password, then tell us it works.")
    "completed" -> Look3("Complete", Icons.check, Ink.checked, "Enjoy your new profile.")
    "disputed" -> Look3("We are looking into it", Icons.help, Ink.pending, o.note.ifEmpty { "We will reply soon." })
    "refund_due" -> Look3("Refund on its way", Icons.refund, Ink.pending, o.note)
    "refunded" -> Look3("Refunded", Icons.refund, Ink.checked, "The money has been sent back.")
    "expired" -> Look3("Hold ran out", Icons.close, Ink.muted, "You were not charged by us.")
    "cancelled" -> Look3("Cancelled", Icons.close, Ink.muted, o.note)
    else -> Look3(o.status.replace('_', ' '), Icons.help, Ink.muted, o.note)
}

@Composable
fun OrdersScreen(g: AppGraph, bottom: Dp) {
    val l = g.orders
    LaunchedEffect(g.user, g.server) { if (g.user != null) g.loadOrders() }
    Column(Modifier.fillMaxSize()) {
        TopBar("Orders")
        if (g.user == null) { Empty(Icons.orders, "Sign in to see orders", "Your payments and logins are kept here.", "Sign in") { g.open(Route.SignIn()) }; return@Column }
        Pull(l.busy && l.data != null, { g.loadOrders() }, Modifier.fillMaxSize().clipToBounds()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(Gutter, 4.dp, Gutter, bottom + 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val data = l.data
                when {
                    data == null && l.error != null -> item { Empty(Icons.alert, "Can't load orders", l.error!!.message, "Try again") { g.loadOrders() } }
                    data == null -> items(3) { Bone(Modifier.fillMaxWidth().height(150.dp)) }
                    data.isEmpty() -> item { Empty(Icons.orders, "No orders yet", "When you buy a profile, it shows up here.", "Browse profiles") { g.go(Tab.Browse) } }
                    else -> {
                        if (l.error != null) item { StaleNote("Offline. Showing older orders.") { g.loadOrders() } }
                        val (active, past) = data.partition { it.active }
                        if (active.isNotEmpty()) item("a") { Text("Active", type.strong, Ink.muted) }
                        items(active, { it.id }) { OrderCard(g, it) }
                        if (past.isNotEmpty()) item("p") { Text("Past", type.strong, Ink.muted, Modifier.padding(top = 8.dp)) }
                        items(past, { it.id }) { OrderCard(g, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun OrderCard(g: AppGraph, o: Order) {
    val look = look(o)
    Column(Modifier.fillMaxWidth().tap(role = null) { g.open(if (o.status == "reserved") Route.Pay(o.id) else Route.OrderPage(o.id)) }.background(Ink.surface, Corner).border(1.dp, Ink.line, Corner).padding(12.dp), Arrangement.spacedBy(10.dp)) {
        Mark(look.word, look.icon, look.color)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Photo(o.listing.thumb, null, Modifier.size(80.dp, 60.dp).clip(Corner))
            Column(Modifier.weight(1f)) { Text(o.listing.title, type.strong, lines = if (roomy) 4 else 2); Text("${o.code}, ${day(o.createdAt)}", type.small, Ink.muted); if (roomy) Text(rupees(o.amount), type.stat, Ink.accent) }
            if (!roomy) Text(rupees(o.amount), type.stat, Ink.accent)
        }
    }
}

@Composable
fun OrderScreen(g: AppGraph, r: Route.OrderPage) {
    val overlay = LocalOverlay.current
    val load = remember { Load<Order>() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(r.id) {
        load.data = g.orders.data?.find { it.id == r.id }
        while (true) { g.load(load) { g.api.order(r.id) }.join(); if (load.data?.active == false) break; delay(if (g.demo) 2500 else 10_000) }
    }
    val o = load.data
    var busy by remember { mutableStateOf(false) }
    fun act(block: suspend () -> Unit) { if (busy) return; busy = true; scope.launch { try { block(); g.loadOrders() } catch (e: ApiException) { overlay.say(e.message) } finally { busy = false } } }

    Column(Modifier.fillMaxSize().background(Ink.bg).imePadding()) {
        TopBar("Order", g::back)
        if (o == null) { if (load.error != null) Empty(Icons.alert, "Can't load this order", load.error!!.message) else Bone(Modifier.padding(Gutter).fillMaxWidth().height(300.dp)); return@Column }
        val look = look(o)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) {
            Receipt(o.listing, o.amount, o.code, r.justPaid) { g.open(Route.Listing(o.listing.id, "order")) }
            AnimatedContent(look, transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(100)) }) { s ->
                Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(6.dp)) {
                    Row(Modifier, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(s.icon, s.color, 26.dp); Text(s.word, type.title) }
                    if (s.line.isNotBlank()) Text(s.line, color = Ink.muted)
                }
            }
            if (o.status == "reserved") Btn("Pay ${rupees(o.amount)}", Modifier.fillMaxWidth()) { g.replace(Route.Pay(o.id)) }
            if (o.canSubmitUtr && o.status != "reserved") Panel(gap = 14.dp) {
                Text("Already sent the money?", type.strong)
                UtrForm(2, busy) { utr, fail -> if (!busy) { busy = true; scope.launch { try { load.data = g.api.submitUtr(o.id, utr); g.loadOrders() } catch (e: ApiException) { fail(e.message) } finally { busy = false } } } }
            }
            if (o.hasLogin) Login(g, o)
            if (o.status == "ready") {
                Btn("It works", Modifier.fillMaxWidth(), Look.Plain, busy = busy) {
                    overlay.show("Does everything work?") {
                        Column(Modifier.padding(Gutter), Arrangement.spacedBy(10.dp)) {
                            Text("Confirm only after you have signed in and changed the password and linked email.", color = Ink.muted)
                            Btn("Yes, it works", Modifier.fillMaxWidth()) { overlay.close(); act { load.data = g.api.finish(o.id, true, "") } }
                            Btn("Not yet", Modifier.fillMaxWidth(), Look.Plain) { overlay.close() }
                        }
                    }
                }
                Btn("Report a problem", Modifier.fillMaxWidth(), Look.Quiet) { overlay.show("What went wrong?") { ReportForm { text -> overlay.close(); act { load.data = g.api.finish(o.id, false, text) } } } }
            }
            Timeline(o)
            if (g.config.supportUrl.isNotEmpty()) Btn("Get help", Modifier.fillMaxWidth(), Look.Quiet, Icons.help) { g.platform.open(g.config.supportUrl) }
            Spacer(Modifier.navigationBarsPadding().height(12.dp))
        }
    }
}

@Composable
private fun ColumnScope.ReportForm(send: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Column(Modifier.padding(Gutter), Arrangement.spacedBy(12.dp)) {
        Field(text, { text = it.take(500) }, "Tell us what you see", lines = 3, hint = "For example: the password is wrong")
        Btn("Send report", Modifier.fillMaxWidth(), enabled = text.trim().length >= 5) { send(text.trim()) }
    }
}

@Composable
private fun Login(g: AppGraph, o: Order) {
    val overlay = LocalOverlay.current
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var c by remember { mutableStateOf<Credentials?>(null) }
    var busy by remember { mutableStateOf(false) }
    DisposableEffect(c != null) { g.platform.secure(c != null); onDispose { g.platform.secure(false) } }
    Panel(Modifier.animateContentSize(spring(0.9f, 500f)), gap = 12.dp) {
        val login = c
        if (login == null) {
            Mark("Only you can open this", Icons.lock, Ink.checked)
            Btn("Show login", Modifier.fillMaxWidth(), if (o.status == "ready") Look.Main else Look.Plain, busy = busy) { busy = true; scope.launch { try { c = g.api.reveal(o.id) } catch (e: ApiException) { overlay.say(e.message) } finally { busy = false } } }
        } else {
            FactRow("Login type", login.loginType)
            for ((k, v) in listOf("Username" to login.username, "Password" to login.password)) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(k, type.label, Ink.muted); Text(v, type.strong) }
                IconBtn(Icons.copy, "Copy ${k.lowercase()}") { clip.setText(androidx.compose.ui.text.AnnotatedString(v)); overlay.say("$k copied") }
            }
            if (login.notes.isNotBlank()) Text(login.notes, type.small, Ink.muted)
            Btn("Hide", Modifier.fillMaxWidth(), Look.Plain) { c = null }
        }
    }
}

@Composable
private fun Timeline(o: Order) {
    val words = mapOf("reserved" to "Held for you", "submitted" to "UTR sent", "paid" to "Payment confirmed", "ready" to "Login sent", "completed" to "You confirmed it works", "disputed" to "Problem reported", "refund_due" to "Refund started", "refunded" to "Refund sent", "expired" to "Hold ran out", "cancelled" to "Cancelled", "payment_failed" to "Payment failed")
    Panel(gap = 0.dp) {
        Text("History", type.strong, modifier = Modifier.padding(bottom = 10.dp))
        o.events.forEachIndexed { i, e ->
            val last = i == o.events.lastIndex
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(12.dp).fillMaxHeight().drawBehind {
                    val s = 10.dp.toPx(); val y = 5.dp.toPx()
                    if (!last) drawLine(Ink.outline, Offset(size.width / 2, y + s), Offset(size.width / 2, size.height + y), 1.dp.toPx())
                    drawRect(if (last) Ink.accent else Ink.outline, Offset((size.width - s) / 2, y), Size(s, s))
                })
                Column(Modifier.weight(1f).padding(bottom = if (last) 0.dp else 14.dp)) { Text(words[e.status] ?: e.status, type.strong); if (e.note.isNotBlank()) Text(e.note, type.small, Ink.muted); if (roomy) Text("${day(e.at)}, ${clock(e.at)}", type.small, Ink.muted) }
                if (!roomy) Text("${day(e.at)}, ${clock(e.at)}", type.small, Ink.muted)
            }
        }
    }
}
