package com.rollychop.loadout

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rollychop.loadout.data.Api
import com.rollychop.loadout.data.ApiException
import com.rollychop.loadout.data.AppJson
import com.rollychop.loadout.data.DemoApi
import com.rollychop.loadout.data.HttpApi
import com.rollychop.loadout.model.*
import com.rollychop.loadout.util.now
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
sealed interface Route {
    @Serializable data class Listing(val id: Int, val from: String) : Route
    @Serializable data class Checkout(val id: Int) : Route
    @Serializable data class Pay(val orderId: String) : Route
    @Serializable data class OrderPage(val id: String, val justPaid: Boolean = false) : Route
    @Serializable data class SignIn(val next: Route? = null) : Route
    @Serializable data object Inbox : Route
    @Serializable data object Settings : Route
}
enum class Tab { Home, Browse, Saved, Orders }

/** What a screen is doing. [data] stays on screen while a refresh runs or fails. */
class Load<T> {
    var data by mutableStateOf<T?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<ApiException?>(null)
    var at by mutableStateOf(0L)
}

@Serializable data class SavedItem(val card: Card, val savedPrice: Int)
@Serializable private data class Cached(val at: Long, val home: Home)

/** App-wide state. It outlives screens and rotation, and keeps lists and filters while you move around. */
class AppGraph(val platform: Platform, private val apiOverride: Api? = null, val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)) {
    // Navigation -----------------------------------------------------------
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Route>()
    fun open(r: Route) { if (stack.lastOrNull() != r) stack.add(r) }
    fun replace(r: Route) { stack.removeLastOrNull(); stack.add(r) }
    fun back() { stack.removeLastOrNull() }
    fun go(t: Tab) { stack.clear(); tab = t }

    // Server ----------------------------------------------------------------
    var user by mutableStateOf(platform.read("user"))
        private set
    private var token: String? = platform.read("token")
    var server by mutableStateOf(platform.apiUrl.ifEmpty { platform.read("server").orEmpty() })
        private set
    var api: Api = build()
        private set
    val demo get() = api is DemoApi
    private fun build(): Api = apiOverride ?: if (server.isEmpty()) DemoApi() else HttpApi(server, { token }, ::forget)

    fun useServer(url: String) {
        forget()
        server = url.trim().trimEnd('/')
        platform.write("server", server.ifEmpty { null })
        platform.write("home", null)
        api = build()
        home.data = null; browse.data = null; details.clear()
        refreshAll()
    }

    private fun forget() {
        token = null; user = null
        platform.write("token", null); platform.write("user", null)
        orders.data = null; inbox.data = null
    }
    fun signedIn(s: Session) {
        token = s.token; user = s.user.identifier
        platform.write("token", s.token); platform.write("user", s.user.identifier)
        loadInbox()
    }
    fun signOut() { val old = api; scope.launch { runCatching { old.signOut() }; forget() } }

    // Data ------------------------------------------------------------------
    var config by mutableStateOf(AppConfig())
        private set
    val home = Load<Home>()
    val orders = Load<List<Order>>()
    val inbox = Load<Inbox>()
    val details = mutableStateMapOf<Int, Detail>()
    val mustUpdate get() = config.minAppVersion > platform.versionCode

    fun <T> load(into: Load<T>, block: suspend () -> T): Job = scope.launch {
        into.busy = true
        try {
            into.data = block(); into.error = null; into.at = now()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            into.error = e
        } finally {
            into.busy = false
        }
    }

    init {
        platform.read("home")?.let { s -> runCatching { AppJson.decodeFromString<Cached>(s) }.getOrNull()?.let { home.data = it.home; home.at = it.at } }
    }
    fun refreshAll() { loadConfig(); loadHome(); if (user != null) loadInbox() }
    private fun loadConfig() { scope.launch { runCatching { api.config() }.onSuccess { config = it } } }
    fun loadHome() = load(home) { api.home().also { if (!demo) platform.write("home", AppJson.encodeToString(Cached(now(), it))) } }
    fun loadOrders() = load(orders) { api.orders() }
    fun loadInbox() = load(inbox) { api.inbox() }

    // Browse ----------------------------------------------------------------
    var filters by mutableStateOf(Filters())
        private set
    val browse = Load<Page>()
    private var browseJob: Job? = null
    private var moreJob: Job? = null
    fun setFilters(f: Filters, wait: Long = 0) {
        if (f == filters && browse.data != null && browse.error == null) return
        filters = f
        browseJob?.cancel(); moreJob?.cancel()
        browseJob = scope.launch { delay(wait); load(browse) { api.listings(f, 0) }.join() }
    }
    fun reloadBrowse() { browseJob?.cancel(); moreJob?.cancel(); browseJob = load(browse) { api.listings(filters, 0) } }
    fun loadMore() {
        val page = browse.data ?: return
        val next = page.nextOffset ?: return
        if (moreJob?.isActive == true || browse.busy) return
        val f = filters
        moreJob = scope.launch {
            val more = try { api.listings(f, next) } catch (e: ApiException) { return@launch }
            if (filters == f) browse.data = more.copy(items = (page.items + more.items).distinctBy { it.id })
        }
    }
    fun openLink(l: Link) {
        when (l.type) {
            "browse" -> { setFilters(Filters(game = l.game, minPrice = l.minPrice, maxPrice = l.maxPrice, sort = l.sort ?: "newest")); go(Tab.Browse) }
            "listing" -> l.id?.let { open(Route.Listing(it, "link")) }
            "url" -> l.url?.takeIf { it.startsWith("https://") }?.let { platform.open(it) }
        }
    }
    /** Links from notifications and from the payment page: order/ID, listing/ID or browse. */
    fun openPath(path: String) {
        val (kind, id) = path.split('/', limit = 2).let { it[0] to it.getOrNull(1) }
        when (kind) {
            "order" -> if (id != null && user != null) { stack.removeAll { it is Route.Pay || it is Route.OrderPage }; open(Route.OrderPage(id)) }
            "listing" -> id?.toIntOrNull()?.let { open(Route.Listing(it, "link")) }
            "browse" -> go(Tab.Browse)
        }
    }

    // Saved, kept on the phone ------------------------------------------------
    val saved = mutableStateListOf<SavedItem>().apply { platform.read("saved")?.let { s -> runCatching { AppJson.decodeFromString<List<SavedItem>>(s) }.getOrNull()?.let(::addAll) } }
    private fun keepSaved() = platform.write("saved", AppJson.encodeToString(saved.toList()))
    fun isSaved(id: Int) = saved.any { it.card.id == id }
    fun toggleSaved(c: Card) { if (!saved.removeAll { it.card.id == c.id }) saved.add(0, SavedItem(c, c.price)); keepSaved() }
    fun refreshSaved() {
        scope.launch {
            val fresh = runCatching { api.byIds(saved.map { it.card.id }) }.getOrNull()?.associateBy { it.id } ?: return@launch
            for (i in saved.indices) fresh[saved[i].card.id]?.let { saved[i] = saved[i].copy(card = it) }
            keepSaved()
        }
    }
}
