package com.rollychop.loadout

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rollychop.loadout.ui.kit.*
import com.rollychop.loadout.ui.screens.*

private val NAV = 60.dp

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(g: AppGraph) = Theme {
    val overlay = remember { Overlay() }
    val holder = rememberSaveableStateHolder()
    LaunchedEffect(g) { g.refreshAll() }
    // A sheet belongs to the screen that opened it.
    LaunchedEffect(g.stack.lastOrNull(), g.tab) { overlay.close() }

    CompositionLocalProvider(LocalOverlay provides overlay) {
        Box(Modifier.fillMaxSize().background(Ink.bg)) {
            if (g.mustUpdate) { Empty(Icons.alert, "Please update Loadout", "This version is too old to buy safely.", modifier = Modifier.align(Alignment.Center)); return@Box }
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
                        if (route == null) Tabs(g, holder, NAV + nav)
                        else holder.SaveableStateProvider(route.toString()) {
                            when (route) {
                                is Route.Listing -> ListingScreen(g, route)
                                is Route.Checkout -> CheckoutScreen(g, route.id)
                                is Route.Pay -> PayScreen(g, route.orderId)
                                is Route.OrderPage -> OrderScreen(g, route)
                                is Route.SignIn -> SignInScreen(g, route.next)
                                Route.Inbox -> InboxScreen(g)
                                Route.Settings -> SettingsScreen(g)
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(g.stack.isEmpty(), Modifier.align(Alignment.BottomCenter), enter = slideInVertically(spring(1f, 500f)) { it } + fadeIn(), exit = slideOutVertically(tween(160)) { it } + fadeOut()) { NavBar(g, nav) }
            g.platform.Back(overlay.open) { overlay.close() }
            OverlayHost(overlay, if (g.stack.isEmpty()) NAV else 72.dp)
        }
    }
}

@Composable
private fun Tabs(g: AppGraph, holder: androidx.compose.runtime.saveable.SaveableStateHolder, bottom: androidx.compose.ui.unit.Dp) =
    AnimatedContent(g.tab, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }) { tab ->
        holder.SaveableStateProvider(tab.name) {
            when (tab) { Tab.Home -> HomeScreen(g, bottom); Tab.Browse -> BrowseScreen(g, bottom); Tab.Saved -> SavedScreen(g, bottom); Tab.Orders -> OrdersScreen(g, bottom) }
        }
    }

@Composable
private fun NavBar(g: AppGraph, inset: androidx.compose.ui.unit.Dp) {
    val x by animateFloatAsState(g.tab.ordinal.toFloat(), spring(0.78f, 520f))
    Row(
        Modifier.fillMaxWidth().background(Ink.surface).drawBehind {
            val w = size.width / 4
            drawRect(Ink.line, Offset.Zero, Size(size.width, 1.dp.toPx()))
            drawRect(Ink.accent, Offset(w * x + w * 0.25f, 0f), Size(w * 0.5f, 3.dp.toPx()))
        }.padding(bottom = inset),
    ) {
        for ((tab, icon) in listOf(Tab.Home to Icons.home, Tab.Browse to Icons.browse, Tab.Saved to Icons.save, Tab.Orders to Icons.orders)) {
            val on = g.tab == tab
            Column(Modifier.weight(1f).height(NAV).tap(role = Role.Tab, depth = 0.92f) { g.tab = tab }.semantics { selected = on }, Arrangement.spacedBy(3.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
                Icon(icon, if (on) Ink.accent else Ink.muted); Text(tab.name, type.label, if (on) Ink.text else Ink.muted, lines = 1)
            }
        }
    }
}
