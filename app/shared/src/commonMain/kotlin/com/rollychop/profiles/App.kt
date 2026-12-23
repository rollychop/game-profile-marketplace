package com.rollychop.profiles

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.rollychop.profiles.ui.kit.*
import com.rollychop.profiles.ui.screens.*

private val NAV = 60.dp

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(g: AppGraph) = Theme {
    val overlay = remember { Overlay() }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(g) { g.refreshAll() }
    LaunchedEffect(g) { kotlinx.coroutines.delay(1500); g.ads.settle() }
    LaunchedEffect(g) { snapshotFlow { g.tab to g.stack.toList() }.collect { g.keepPlace() } }
    // A closed page starts fresh the next time it is opened.
    LaunchedEffect(g) {
        var before = g.stack.toList()
        snapshotFlow { g.stack.toList() }.collect { now -> (before - now.toSet()).forEach { holder.removeState(it.toString()) }; before = now }
    }
    LaunchedEffect(Ink.look) { g.platform.bars(darkIcons = Ink.look.light) }
    LaunchedEffect(g.say) { g.say?.let { overlay.say(it); g.say = null } }
    LaunchedEffect(g.askUrl) { g.askUrl?.let { url -> g.askUrl = null; overlay.show("Leave the app?") { LeaveSheet(g, overlay, url) } } }
    // A sheet belongs to the screen that opened it.
    LaunchedEffect(g.stack.lastOrNull(), g.tab) { overlay.close() }

    CompositionLocalProvider(LocalOverlay provides overlay) {
        Box(Modifier.fillMaxSize().background(Ink.bg)) {
            g.platform.Back(g.stack.isNotEmpty() || g.tab != Tab.Home) { if (g.stack.isNotEmpty()) g.back() else g.tab = Tab.Home }
            val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            SharedTransitionLayout(Modifier.fillMaxSize()) {
                AnimatedContent(
                    g.stack.size to g.stack.lastOrNull(), Modifier.fillMaxSize(), contentKey = { it.second ?: "tabs" },
                    transitionSpec = {
                        val forward = targetState.first >= initialState.first
                        val to = if (forward) 1 else -1
                        (fadeIn(tween(220)) + slideInHorizontally(spring(1f, 420f)) { it / 8 * to }) togetherWith (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { -it / 12 * to })
                    },
                ) { (_, route) ->
                    CompositionLocalProvider(LocalShared provides (this@SharedTransitionLayout to this@AnimatedContent)) {
                        val gate = g.updateGate
                        if (route == null && gate != null) UpdateGate(g, gate)
                        else if (route == null) Tabs(g, holder, NAV + nav)
                        else holder.SaveableStateProvider(route.toString()) {
                            when (route) {
                                is Route.Listing -> ListingScreen(g, route)
                                is Route.Checkout -> CheckoutScreen(g, route.id)
                                is Route.Pay -> PayScreen(g, route.orderId)
                                is Route.OrderPage -> OrderScreen(g, route)
                                is Route.SignIn -> SignInScreen(g, route.next)
                                is Route.EventPage -> EventScreen(g, route.id)
                                is Route.Page -> PageScreen(g, route.name)
                                is Route.TabPage -> Box(Modifier.fillMaxSize().background(Ink.bg).navigationBarsPadding()) { when (route.tab) {
                                    Tab.Home -> Unit
                                    Tab.Browse -> Column { TopBar("Browse", g::back); Box(Modifier.consumeWindowInsets(WindowInsets.statusBars)) { BrowseScreen(g, 0.dp) } }
                                    Tab.Events -> EventsScreen(g, 0.dp, g::back)
                                    Tab.Saved -> SavedScreen(g, 0.dp, g::back)
                                    Tab.Orders -> OrdersScreen(g, 0.dp, g::back)
                                } }
                                Route.Inbox -> InboxScreen(g)
                                Route.Settings -> SettingsScreen(g)
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(g.stack.isEmpty() && g.updateGate == null, Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(1f, 500f)) { it } + fadeIn(), exit = slideOutVertically(tween(160)) { it } + fadeOut()) { NavBar(g, nav) }
            g.platform.Back(overlay.open) { overlay.close() }
            OverlayHost(overlay, if (g.stack.isEmpty()) NAV else 72.dp)
        }
    }
}

@Composable
private fun Tabs(g: AppGraph, holder: androidx.compose.runtime.saveable.SaveableStateHolder, bottom: androidx.compose.ui.unit.Dp) =
    AnimatedContent(g.tab, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }) { tab ->
        holder.SaveableStateProvider(tab.name) {
            when (tab) { Tab.Home -> HomeScreen(g, bottom); Tab.Browse -> BrowseScreen(g, bottom); Tab.Events -> EventsScreen(g, bottom); Tab.Saved -> SavedScreen(g, bottom); Tab.Orders -> OrdersScreen(g, bottom) }
        }
    }

@Composable
private fun NavBar(g: AppGraph, inset: androidx.compose.ui.unit.Dp) {
    val tabs = g.tabs
    val x by animateFloatAsState(tabs.indexOf(g.tab).coerceAtLeast(0).toFloat(), spring(0.78f, 520f))
    // Five labels have to fit side by side, so they stop growing with the phone's text size.
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.15f))) {
    Row(
        Modifier.fillMaxWidth().background(Ink.surface).drawBehind {
            val w = size.width / tabs.size
            drawRect(Ink.line, Offset.Zero, Size(size.width, 1.dp.toPx()))
            drawRect(Ink.accent, Offset(w * x + w * 0.25f, 0f), Size(w * 0.5f, 3.dp.toPx()))
        }.padding(bottom = inset),
    ) {
        for (tab in tabs) {
            val icon = when (tab) { Tab.Home -> Icons.home; Tab.Browse -> Icons.browse; Tab.Events -> Icons.cup; Tab.Saved -> Icons.save; Tab.Orders -> Icons.orders }
            val on = g.tab == tab
            Column(Modifier.weight(1f).height(NAV).tap(role = Role.Tab, depth = 0.92f) { g.tab = tab }.semantics { selected = on }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(icon, if (on) Ink.accent else Ink.muted); Text(tab.name, type.label, if (on) Ink.text else Ink.muted, lines = 1)
            }
        }
    }
}
}

@Composable
private fun LeaveSheet(g: AppGraph, o: Overlay, url: String) = Column(Modifier.padding(Gutter), Arrangement.spacedBy(10.dp)) {
    val host = url.removePrefix("https://").takeWhile { it !in "/?#\\" }.substringAfterLast('@')
    Text("This opens $host in your browser. We never ask you to pay or sign in there.", color = Ink.muted)
    Btn("Open $host", Modifier.fillMaxWidth()) { o.close(); if (!g.platform.open(url)) o.say("No browser found.") }
    Btn("Stay here", Modifier.fillMaxWidth(), Look.Plain) { o.close() }
}
