package com.rollychop.profiles.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.relocation.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.onFocusChanged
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
import kotlinx.coroutines.flow.collectLatest

@Composable
fun CheckoutScreen(g: AppGraph, id: Int) {
    val load = remember { g.primed<Detail>("listing-$id") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<ApiException?>(null) }
    LaunchedEffect(id, g.refreshed) { g.loadListing(load, id) }
    val d = load.data

    Column(Modifier.fillMaxSize().background(Ink.bg)) {
        TopBar("Check your order", g::back)
        if (d == null) { if (load.error != null) Empty(Icons.alert, "Can't load this order", load.error!!.message, "Go back", onAction = g::back) else Bone(Modifier.padding(Gutter).fillMaxWidth().height(200.dp)); return@Column }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(Gutter), Arrangement.spacedBy(16.dp)) {
            Receipt(d.card(), d.price, null)
            Panel(gap = 10.dp) {
                Mark("Login within ${g.config.handoverHours} hours of payment", Icons.clock, Ink.text)
                Mark("Refund if it sells before your payment lands", Icons.refund, Ink.text)
                Mark("Report a problem before you confirm it works", Icons.help, Ink.text)
            }
            Row(Modifier.fillMaxWidth().toggleable(agreed, role = Role.Checkbox) { agreed = it }.background(Ink.surface, Corner).border(1.dp, if (agreed) Ink.accent else Ink.outline, Corner).padding(14.dp), Arrangement.spacedBy(12.dp)) {
                val fill by animateFloatAsState(if (agreed) 1f else 0f, spring(0.6f, 800f))
                Box(Modifier.size(24.dp).border(2.dp, if (agreed) Ink.accent else Ink.outline, Corner), Alignment.Center) { Box(Modifier.size(24.dp).graphicsLayer { scaleX = fill; scaleY = fill; alpha = fill }.background(Ink.accent, Corner), Alignment.Center) { Icon(Icons.check, Ink.onAccent, 18.dp) } }
                Text("I understand that this account can still be banned or taken back, and that this shop is not linked to the game's publisher.", type.small, modifier = Modifier.weight(1f))
            }
            problem?.let { p ->
                Panel(gap = 10.dp) {
                    Mark(when (p.code) { "sold" -> "Just sold"; "reserved" -> "On hold"; "price_changed" -> "Price changed"; "open_order" -> "Unpaid order"; "not_for_sale" -> "Not for sale"; "no_method" -> "Can't pay here yet"; "store_busy" -> "One moment"; "update" -> "Update needed"; else -> "That did not work" }, Icons.alert, Ink.danger)
                    Text(p.message, type.small)
                    when (p.code) {
                        "open_order" -> p.orderId?.let { o -> Btn("Open that order", look = Look.Plain) { g.replace(Route.OrderPage(o)) } }
                        "sold" -> Btn("See others", look = Look.Plain) { g.openLink(Link("browse", game = d.game)) }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().background(Ink.surface).perforation().navigationBarsPadding().padding(Gutter, 12.dp)) {
            val open = d.status != "sold" && g.sells(d.card()) && !g.mustUpdate && !g.offline
            Btn(when { d.status == "sold" -> "Sold"; !g.sells(d.card()) -> "Not for sale"; g.mustUpdate -> "Update the app to buy"; g.offline -> "Needs internet"; else -> "Pay ${rupees(d.price)}" }, Modifier.fillMaxWidth(), enabled = agreed && open, busy = busy) {
                busy = true; problem = null
                g.buy(id, d.price) { e ->
                    busy = false; problem = e
                    if (e != null && e.code in setOf("price_changed", "sold", "not_for_sale")) g.loadListing(load, id)
                }
            }
        }
    }
}

/** Ticket turned receipt. When [torn] is set the stub drops away once. */
@Composable
fun Receipt(c: Card, amount: Int, code: String?, torn: Boolean = false, onClick: (() -> Unit)? = null) {
    val body = ticket(0.dp)
    val stub = ticket(0.dp, true)
    val fall = remember { Animatable(0f) }
    LaunchedEffect(torn) { if (torn) { delay(250); fall.animateTo(1f, spring(0.45f, 220f)) } }
    Column(if (onClick != null) Modifier.tap("Open profile", onClick = onClick) else Modifier) {
        Row(Modifier.fillMaxWidth().background(Ink.surface, body).padding(12.dp), Arrangement.spacedBy(12.dp)) {
            Photo(c.thumb, null, Modifier.size(96.dp, 72.dp).clip(Corner))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text("${c.code}  ${c.gameName}", type.label, Ink.muted, lines = 1); Text(c.title, type.strong, lines = 2); Text(c.stats.joinToString(", ") { "${it.label.lowercase().replaceFirstChar(Char::uppercase)} ${it.value}" }, type.small, Ink.muted, lines = 1) }
        }
        Row(Modifier.fillMaxWidth().graphicsLayer { translationY = fall.value * 10.dp.toPx(); rotationZ = fall.value * -1.2f }.background(if (torn) Ink.checked else Ink.surface, stub).then(if (torn) Modifier else Modifier.perforation()).heightIn(min = 56.dp).padding(horizontal = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val on = if (torn) Ink.onAccent else Ink.text
            Text(if (torn) "Paid" else code ?: "Total", type.strong, on, Modifier.weight(1f)); Text(rupees(amount), type.price, if (torn) on else Ink.accent)
        }
        if (torn) Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun PayScreen(g: AppGraph, id: String) {
    val overlay = LocalOverlay.current
    val load = remember { Load<Order>() }
    val scope = rememberCoroutineScope()
    val time by ticker(1000)
    var opened by rememberSaveable { mutableStateOf(0L) }
    // Only the server knows when money arrived, so keep asking while this page is open.
    // It starts empty on purpose: an old payment code must never be shown.
    LaunchedEffect(id) { g.poll({ if (load.error == null) 3000 else 6000 }) { g.load(load, private = true) { g.api.order(id) }.join(); true } }
    // Held until the page has it, which also drops a poll that was asked before the payment.
    var seen by remember { mutableStateOf(g.claimed) }
    val answer = g.claimed?.takeIf { it.id == id && it !== seen }
    LaunchedEffect(g.claimed) { answer?.let { load.changed(it); seen = it } }
    val o = load.data
    // The order list hears first when a waiting UTR has been accepted, and it is on the phone when there is no internet.
    val listed = g.orders.data?.find { it.id == id }
    val status = listed?.status?.takeIf { it != "reserved" } ?: o?.status
    val waiting = g.outbox.find(g.userId, id, "utr")
    val utr = utrDraft(g, id)
    LaunchedEffect(status) {
        when (status) {
            null, "reserved" -> Unit
            "paid", "ready" -> { g.replace(Route.OrderPage(id, true)); g.loadOrders() }
            else -> { g.replace(Route.OrderPage(id)); g.loadOrders() }
        }
    }
    var busy by remember { mutableStateOf(false) }
    fun act(block: suspend () -> Unit) { if (busy) return; busy = true; scope.launch { try { block() } catch (e: ApiException) { overlay.say(e.message) } finally { busy = false } } }

    Column(Modifier.fillMaxSize().background(Ink.bg).imePadding().navigationBarsPadding()) {
        // Up here it takes no room from the page, so nothing moves under a finger when the network drops.
        TopBar("Payment", g::back) { if (load.error != null) Mark("Offline".takeIf { load.error!!.offline } ?: "Trying again", Icons.alert, Ink.pending, Modifier.padding(end = 12.dp)) }
        if (o == null) {
            if (load.error == null && waiting == null) { Bone(Modifier.padding(Gutter).fillMaxWidth().height(300.dp)); return@Column }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) {
                if (waiting != null) UtrWaiting(g, waiting)
                if (listed?.paying == true || id in g.claims) StoreWaiting()
                if (listed != null) Receipt(listed.listing, listed.amount, listed.code)
                if (load.error != null && (waiting == null || !load.error!!.offline)) Panel { Mark("Can't load the payment", Icons.alert, Ink.pending); Text(load.error!!.message, type.small, Ink.muted) }
                if (waiting == null && listed?.canSubmitUtr == true) Panel(gap = 14.dp) { Text("Already sent the money?", type.strong); UtrForm(2, utr) { g.sendUtr(id, it) } }
                Spacer(Modifier.height(12.dp))
            }
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = Gutter), Arrangement.spacedBy(16.dp)) {
            val paying = o.paying || id in g.claims || answer?.paying == true
            val left = o.expiresIn?.let { it - (time - load.at) } ?: ((o.expiresAt ?: 0) - time)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                // A countdown would only worry someone whose payment is already on its way.
                if (paying) Text("Held for you", type.strong)
                else Column { Text("Held for you", type.label, Ink.muted); Text(countdown(left), type.title, if (left < 120_000) Ink.pending else Ink.text) }
                Column(horizontalAlignment = Alignment.End) { Text(o.code, type.label, Ink.muted); Text(rupees(o.amount), type.title, Ink.accent) }
            }
            if (o.note.isNotEmpty()) Panel { Mark("Please check", Icons.alert, Ink.pending); Text(o.note, type.small) }
            if (waiting != null) UtrWaiting(g, waiting)
            if (paying) StoreWaiting()
            when (val p = o.payment.takeIf { left > 0 }) {
                is PayAction.Play -> if (!paying) StorePay(g, p, o.events.lastOrNull()?.takeIf { it.status == "payment_failed" }?.note)
                // With a UTR on its way there is nothing left to pay, so the ways to pay are gone too.
                is PayAction.Upi -> if (waiting == null && status == "reserved") UpiPay(g, p, utr) { g.sendUtr(id, it) }
                is PayAction.OpenUrl -> {
                    if (o.events.lastOrNull()?.let { it.status == "payment_failed" && it.at > opened } == true) Panel { Mark("Payment failed", Icons.alert, Ink.danger); Text("You were not charged. Try again while the hold lasts.", type.small) }
                    else if (opened > 0) Panel { Mark("Waiting for your payment", Icons.clock, Ink.pending); Text("If you have paid, stay here. Don't pay again.", type.small) }
                    else Text("The payment page opens on top of the app. Come back here when you are done.", color = Ink.muted)
                    Btn(if (opened > 0) "Open the payment page again" else "Pay ${rupees(o.amount)}", Modifier.fillMaxWidth(), icon = Icons.lock) {
                        val demo = g.demo
                        if (demo != null && p.url.startsWith("demo:")) overlay.show("Test payment") {
                            Column(Modifier.padding(Gutter), Arrangement.spacedBy(10.dp)) {
                                Text("No real money moves. This stands in for a real payment page.", color = Ink.muted)
                                Btn("Pay ${rupees(o.amount)}", Modifier.fillMaxWidth()) { overlay.close(); demo.payDemo(id, true); act { load.changed(g.api.order(id)) } }
                                Btn("Make it fail", Modifier.fillMaxWidth(), Look.Plain) { overlay.close(); demo.payDemo(id, false); act { load.changed(g.api.order(id)) } }
                            }
                        } else if (!g.platform.open(p.url)) overlay.say("No browser found to open the payment page.")
                        opened = now()
                    }
                }
                is PayAction.Unknown -> Empty(Icons.alert, "Please update the app", "This payment method needs a newer version.")
                null -> {
                    val late = left <= 0 && waiting == null && status == "reserved" && o.canSubmitUtr
                    if (waiting == null && !paying) Text(if (left > 0) "One moment…" else if (late) "The hold has run out. If you sent the money, enter the UTR below. Don't pay now." else "The hold has run out. If you sent the money, wait here. We are checking.", color = Ink.muted)
                    // The money may have left just before the hold did, and the server still takes a late UTR.
                    if (late) Panel(gap = 14.dp) { Text("Already sent the money?", type.strong); UtrForm(2, utr) { g.sendUtr(id, it) } }
                }
            }
            if (!paying && (waiting == null || waiting.refused != null)) Btn("Cancel order", Modifier.fillMaxWidth(), Look.Quiet, enabled = !busy) {
                overlay.show("Cancel this order?") {
                    Column(Modifier.padding(Gutter), Arrangement.spacedBy(10.dp)) {
                        Text("The profile goes back on sale. If you already sent the money, don't cancel.", color = Ink.muted)
                        Btn("Yes, cancel it", Modifier.fillMaxWidth(), Look.Danger) { overlay.close(); act { load.changed(g.api.cancel(id)) } }
                        Btn("Keep it", Modifier.fillMaxWidth(), Look.Plain) { overlay.close() }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

/** Google's sheet does the paying. Our server asks Google if it is true. */
@Composable
private fun StorePay(g: AppGraph, p: PayAction.Play, failed: String?) {
    val overlay = LocalOverlay.current
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    Text("Google Play opens on top of the app. You pay there with the methods saved in your Google account.", color = Ink.muted)
    (problem ?: failed)?.let { Panel { Mark("Not paid", Icons.alert, Ink.danger); Text(it, type.small) } }
    Btn("Pay ${rupees(p.amount)} with Google Play", Modifier.fillMaxWidth(), icon = Icons.lock, busy = busy, enabled = !g.offline) {
        problem = null
        val store = g.platform.store
        if (p.test) overlay.show("Test payment") {
            Column(Modifier.padding(Gutter), Arrangement.spacedBy(10.dp)) {
                Text("No real money moves. This stands in for Google's own sheet.", color = Ink.muted)
                listOf(Triple("paid", "Pay ${rupees(p.amount)}", Look.Main), Triple("later", "Pay slowly, like cash", Look.Plain), Triple("fail", "Make it fail", Look.Plain)).forEach { (kind, text, look) ->
                    Btn(text, Modifier.fillMaxWidth(), look) { overlay.close(); g.scope.launch { g.claim(Bought(p.profileId, "test:$kind:${p.profileId}:${p.accountId}:${p.productId}:${now()}")) } }
                }
            }
        } else if (store == null) problem = "This copy of the app was not installed from Google Play. Get it there, then pay."
        else {
            busy = true
            // Outside the screen, so closing it cannot lose the answer.
            g.scope.launch {
                when (val a = store.buy(p)) {
                    is StoreAnswer.Done -> { busy = false; g.claim(a.bought) }
                    StoreAnswer.Closed -> busy = false
                    is StoreAnswer.Failed -> { busy = false; problem = a.message }
                }
            }
        }
    }
}

@Composable
fun StoreWaiting() = Panel(gap = 6.dp) {
    Mark("Waiting for Google Play", Icons.clock, Ink.pending)
    Text("Google is confirming your payment. Some ways to pay take longer. Don't pay again.", type.small, Ink.muted)
}

@Composable
private fun UpiPay(g: AppGraph, p: PayAction.Upi, utr: MutableState<String>, submit: (String) -> Unit) {
    val overlay = LocalOverlay.current
    val clip = LocalClipboardManager.current
    fun copy(what: String, v: String) { clip.setText(androidx.compose.ui.text.AnnotatedString(v)); overlay.say("$what copied") }
    Panel(gap = 14.dp) {
        Text("1. Send exactly ${rupees(p.amount)}", type.strong)
        val payee = @Composable { Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(p.payeeName, type.strong); Text(p.vpa, type.small, Ink.muted); Text("Scan it from another phone, or use the button below.", type.small, Ink.muted) } }
        if (roomy) { Qr(p.qr, Modifier.size(180.dp)); payee() }
        else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Qr(p.qr, Modifier.size(132.dp)); payee() }
        Btn("Open UPI app", Modifier.fillMaxWidth()) { if (g.demo != null) overlay.say("Test build: no real payment. Enter any 12 digits below.") else if (!g.platform.open(p.uri)) overlay.say("No UPI app found. Copy the UPI ID instead.") }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            Btn("UPI ID", Modifier.weight(1f), Look.Plain, Icons.copy) { copy("UPI ID", p.vpa) }
            Btn("Amount", Modifier.weight(1f), Look.Plain, Icons.copy) { copy("Amount", "${p.amount}") }
        }
    }
    Panel(gap = 14.dp) { Text("2. Tell us the UTR", type.strong); UtrForm(p.reviewHours, utr, submit) }
}

/** Held by the page, not the form, so it survives when the page changes around it. */
@Composable
fun utrDraft(g: AppGraph, order: String): MutableState<String> {
    val state = rememberSaveable(order) { mutableStateOf(g.utrDrafts[order].orEmpty()) }
    val now = state.value
    SideEffect { g.utrDrafts[order] = now }
    return state
}

@Composable
fun UtrForm(hours: Int, typed: MutableState<String>, submit: (String) -> Unit) {
    var utr by typed
    var inside by remember { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    var error by remember { mutableStateOf<String?>(null) }
    fun send() { if (utr.length != 12) error = "A UTR is 12 digits. You have ${utr.length}." else submit(utr) }
    // While typing, the whole form stays above the keyboard: the message and the button too, not only the box.
    LaunchedEffect(inside, error) { if (inside) snapshotFlow { keyboard.getBottom(density) }.collectLatest { delay(80); view.bringIntoView() } }
    Column(Modifier.bringIntoViewRequester(view).onFocusChanged { inside = it.hasFocus }, Arrangement.spacedBy(12.dp)) {
        Text("It is the 12-digit number in your UPI app's payment details. Some apps call it RRN or UPI reference.", type.small, Ink.muted)
        Field(utr, { v -> utr = v.filter(Char::isDigit).take(12); error = null }, "UTR number", hint = "12 digits", error = error, big = true, options = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done), onDone = ::send)
        Btn("Send for checking", Modifier.fillMaxWidth(), enabled = utr.isNotEmpty(), onClick = ::send)
        Text("We match it with our bank, usually within $hours ${if (hours == 1) "hour" else "hours"}.", type.small, Ink.muted)
    }
}

/** A UTR that is not with the server yet, or that it turned down. It stays here until it is dealt with. */
@Composable
fun UtrWaiting(g: AppGraph, p: Pending) = Panel(gap = 10.dp) {
    if (p.refused == null) {
        Mark(if (g.offline) "Not sent yet" else "Sending your UTR", Icons.clock, Ink.pending)
        Text(p.value, type.title)
        Text(if (g.offline) "We send it as soon as you have internet. Don't pay again." else "One moment. Don't pay again.", type.small, Ink.muted)
        if (g.offline && !p.tried) Btn("Change it", Modifier.fillMaxWidth(), Look.Plain) { g.outbox.remove(p) }
    } else {
        Mark("This UTR was not accepted", Icons.alert, Ink.danger)
        Text(p.value, type.title)
        Text(p.refused, type.small, Ink.muted)
        if (g.config.supportUrl.isNotEmpty()) Btn("Contact support", Modifier.fillMaxWidth(), Look.Plain, Icons.help) { g.platform.open(g.config.supportUrl) }
        Btn("Enter another UTR", Modifier.fillMaxWidth(), Look.Plain) { g.outbox.remove(p) }
    }
}

/** Always dark on white, because scanners need it. */
@Composable
fun Qr(rows: List<String>, modifier: Modifier = Modifier) =
    androidx.compose.foundation.Canvas(modifier.background(Color.White, Corner).padding(8.dp).semantics { contentDescription = "Payment QR code" }) {
        if (rows.isEmpty()) return@Canvas
        val s = size.width / rows.size
        rows.forEachIndexed { y, r -> r.forEachIndexed { x, c -> if (c == '1') drawRect(Color.Black, Offset(x * s, y * s), Size(s + 0.5f, s + 0.5f)) } }
    }
