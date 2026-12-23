package com.rollychop.profiles

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rollychop.profiles.data.*
import com.rollychop.profiles.model.*
import com.rollychop.profiles.ui.kit.Ink
import com.rollychop.profiles.util.now
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
sealed interface Route {
    @Serializable data class Listing(val id: Int, val from: String) : Route
    @Serializable data class Checkout(val id: Int) : Route
    @Serializable data class Pay(val orderId: String) : Route
    @Serializable data class OrderPage(val id: String, val justPaid: Boolean = false) : Route
    @Serializable data class SignIn(val next: Route? = null) : Route
    @Serializable data class EventPage(val id: Int) : Route
    @Serializable data class Page(val name: String) : Route
    /** A tab that the server left out of the bottom bar. Links to it must still work. */
    @Serializable data class TabPage(val tab: Tab) : Route
    @Serializable data object Inbox : Route
    @Serializable data object Settings : Route
}
private val Route.isPrivate get() = this is Route.Checkout || this is Route.Pay || this is Route.OrderPage || this is Route.Inbox
@Serializable enum class Tab { Home, Browse, Events, Saved, Orders }

/** What a screen is doing. [data] stays on screen while a refresh runs or fails. */
class Load<T> {
    var data by mutableStateOf<T?>(null)
    var busy by mutableStateOf(false)
    var error by mutableStateOf<ApiException?>(null)
    var at by mutableStateOf(0L)
    /** Goes up with every request and every local change. An answer to an older turn is thrown away. */
    internal var turn = 0
    fun changed(value: T?) { turn++; busy = false; data = value }
}

@Serializable data class SavedItem(val card: Card, val savedPrice: Int)
@Serializable private data class Nav(val tab: Tab, val stack: List<Route>)

/** App-wide state. It outlives screens and rotation, and keeps lists and filters while you move around. */
class AppGraph(
    val platform: Platform,
    private val apiOverride: Api? = null,
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main),
    io: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1),
) {
    val cache = Cache(platform.disk, scope, io)
    val outbox = Outbox({ platform.read("outbox") }, { platform.write("outbox", it) })
    private val install = platform.read("install") ?: Random.nextBytes(16).toHexString().also { platform.write("install", it) }

    // Navigation -----------------------------------------------------------
    var tab by mutableStateOf(Tab.Home)
    val stack = mutableStateListOf<Route>()
    /** A web address waiting for a yes, so a server-driven button can never send people somewhere unseen. */
    var askUrl by mutableStateOf<String?>(null)
    /** A short message for the person, shown once. */
    var say by mutableStateOf<String?>(null)
    fun open(r: Route) { if (stack.lastOrNull() != r) stack.add(r) }
    fun replace(r: Route) { stack.removeLastOrNull(); stack.add(r) }
    fun back() { stack.removeLastOrNull() }
    fun go(t: Tab) { stack.clear(); if (t in tabs) tab = t else stack.add(Route.TabPage(t)) }
    fun keepPlace() = platform.write("nav", AppJson.encodeToString(Nav(tab, stack.toList())))
    /** Android closed the app in the background and the person came back to it. */
    fun restorePlace() {
        if (stack.isNotEmpty() || tab != Tab.Home) return
        platform.read("nav")?.let { s -> runCatching { AppJson.decodeFromString<Nav>(s) }.getOrNull() }?.let { n ->
            tab = n.tab.takeIf { it in tabs } ?: Tab.Home
            stack.addAll(n.stack.filter { user != null || !it.isPrivate })
        }
    }

    // Server ----------------------------------------------------------------
    var user by mutableStateOf(platform.read("user"))
        private set
    var userId by mutableStateOf(platform.read("userId"))
        private set
    private var token: String? = platform.read("token")
    /** Changes at every sign-in and sign-out. Private answers from an older session are thrown away. */
    private var session = 0
    var server by mutableStateOf(platform.apiUrl.ifEmpty { platform.read("server").orEmpty() })
        private set
    var api: Api = build()
        private set
    val demo get() = api as? DemoApi
    /** The last request could not reach the server. Buying and paying wait until this clears. */
    var offline by mutableStateOf(!platform.online.value)
        private set

    private fun build(): Api = apiOverride ?: if (server.isEmpty()) DemoApi() else HttpApi(server, install, "${platform.channel}/${platform.versionCode}", { token }) { old -> if (old == token) expired() }

    fun useServer(url: String) {
        forget()
        server = url.trim().trimEnd('/')
        platform.write("server", server.ifEmpty { null })
        cache.wipe()
        api = build()
        home.changed(null); browse.changed(null); events.changed(null)
        refreshAll()
    }

    private fun forget() {
        session++
        token = null; user = null; userId = null
        for (k in listOf("token", "user", "userId")) platform.write(k, null)
        orders.changed(null); inbox.changed(null); events.changed(null)
        cache.wipe("me-"); utrDrafts.clear(); claims.clear(); claimed = null; claiming?.cancel()
    }
    /** The server ended this session. Private pages turn into the sign-in page and come back after it. */
    private fun expired() {
        forget()
        stack.lastOrNull()?.takeIf { it.isPrivate }?.let { replace(Route.SignIn(it)) }
        stack.removeAll { it.isPrivate }
    }
    fun signedIn(s: Session) {
        session++
        token = s.token; user = s.user.identifier; userId = s.user.id
        platform.write("token", s.token); platform.write("user", s.user.identifier); platform.write("userId", s.user.id)
        loadInbox(); loadOrders(); loadEvents(); flush(); claimOwned()
    }
    fun signOut() {
        val (old, t) = api to token
        forget()
        stack.removeAll { it.isPrivate }
        if (t != null) scope.launch { runCatching { old.signOut(t) } }
    }

    // Data ------------------------------------------------------------------
    var config by mutableStateOf(cache.get<AppConfig>("config")?.value ?: AppConfig())
        private set
    val tabs get() = (listOf(Tab.Home) + config.tabs.mapNotNull { t -> Tab.entries.find { it.name.lowercase() == t } }).distinct()
    val home = Load<Home>()
    val orders = Load<List<Order>>()
    val inbox = Load<Inbox>()
    val events = Load<List<Event>>()
    /** Old versions can look around and open their orders, but cannot buy. */
    val mustUpdate get() = config.minAppVersion > platform.versionCode
    /** The game's own setting has the last word, so a saved profile cannot be bought after its game left the shop. */
    fun sells(c: Card) = c.forSale && (config.games.isEmpty() || config.games.any { it.id == c.game && it.mode == "sale" })
    val anySale get() = config.games.any { it.mode == "sale" }

    /**
     * Runs a request into a screen. With [key], the last answer is shown first and the new one is saved.
     * [private] answers are dropped if the person signed out meanwhile. [strip] removes what must not be saved.
     */
    inline fun <reified T : Any> load(into: Load<T>, key: String? = null, private: Boolean = key?.startsWith("me-") == true, noinline strip: (T) -> T = { it }, noinline block: suspend () -> T): Job {
        if (key != null && into.data == null) cache.get<T>(key)?.let { into.data = it.value; into.at = it.at }
        return run(into, private, block, gone = { if (key != null) cache.remove(key) }) { if (key != null) cache.put(key, strip(it)) }
    }
    /** Starts with the saved answer already in place, so a page you come back to is full height on its first frame and keeps its scroll position. */
    inline fun <reified T : Any> primed(key: String) = Load<T>().apply { cache.get<T>(key)?.let { data = it.value; at = it.at } }
    fun <T : Any> run(into: Load<T>, private: Boolean, block: suspend () -> T, gone: () -> Unit = {}, done: (T) -> Unit): Job {
        val turn = ++into.turn
        val s = session
        fun mine() = turn == into.turn && (!private || s == session)
        into.busy = true
        return scope.launch {
            try {
                val value = block()
                reached(true)
                if (mine()) { into.data = value; into.error = null; into.at = now(); done(value) }
            } catch (e: ApiException) {
                if (e.offline) reached(false)
                if (mine()) { into.error = e; if (e.status == 404) { into.data = null; gone() } }
            } finally {
                if (turn == into.turn) into.busy = false
            }
        }
    }
    fun reached(yes: Boolean) {
        if (offline != yes) return
        offline = !yes
        if (yes) { back = now(); refreshed++; ads.online(); refreshAll() } else listen()
    }
    /** Goes up when the server can be reached again, so an open screen loads itself again. */
    var refreshed by mutableStateOf(0)
        private set
    private var listening: Job? = null
    private var wait = 3_000L
    private var back = 0L
    /** One slow request does not mean the network dropped, so nothing else may tell us that it is back. */
    private fun listen() {
        if (listening?.isActive == true) return
        listening = scope.launch {
            // One request that always times out must not turn into a fast loop, so the wait only resets after a calm minute.
            if (now() - back > 60_000) wait = 3_000
            while (offline) {
                delay(wait); platform.visible.first { it }
                if (offline && runCatching { api.config() }.isSuccess) reached(true)
                wait = (wait * 2).coerceAtMost(60_000)
            }
        }
    }

    val ads = AdBoard(platform.ads, { offline }, { stack.isEmpty() && (tab == Tab.Home || tab == Tab.Browse) && platform.visible.value })

    init {
        Ink.use(config.theme)
        ads.use(config.ads)
        cache.get<Home>("home")?.let { home.data = it.value; home.at = it.at }
        // The demo forgets its orders when the app closes, so saved ones would be ghosts.
        if (api is DemoApi) cache.wipe("me-")
        if (offline) listen()
        platform.store?.onChange = { scope.launch { claimOwned() } }
        scope.launch { platform.online.drop(1).collect { if (it) refreshAll() else reached(false) } }
        scope.launch { platform.visible.drop(1).collect { if (it) { flush(); claimOwned(); updater?.resumed(); if (now() - home.at > 5 * 60_000) refreshAll() } } }
    }
    fun refreshAll(): Job {
        loadConfig()
        if (user != null) { loadInbox(); loadOrders() }
        flush(); claimOwned()
        return loadHome()
    }
    private fun loadConfig() {
        val from = api
        scope.launch {
            runCatching { from.config() }.onSuccess { if (from === api) { config = it; cache.put("config", it); Ink.use(it.theme); ads.use(it.ads, open = home.data != null); if (tab !in tabs) tab = Tab.Home } }
        }
    }
    fun loadHome() = load(home, "home") { api.home() }
    // Payment details are left out: an old QR code must never be paid.
    fun loadOrders() = load(orders, "me-orders", strip = { l -> l.map { it.copy(payment = null) } }) { api.orders() }
    fun loadInbox() = load(inbox, "me-inbox") { api.inbox() }
    fun loadEvents() = load(events, "me-events") { api.events() }
    fun loadOrder(into: Load<Order>, id: String) = load(into, "me-order-$id", strip = { it.copy(payment = null) }) { api.order(id) }
    fun loadListing(into: Load<Detail>, id: Int) = load(into, "listing-$id") { api.listing(id) }

    /** A server-driven screen, or null for the native one. Falls back to the saved copy when offline. */
    suspend fun screen(name: String, listing: Int? = null): ScreenPage? {
        val key = "screen-$name-${listing ?: ""}"
        return try {
            val s = api.screen(name, listing)
            if (s == null) cache.remove(key) else cache.put(key, s)
            s
        } catch (e: ApiException) {
            cache.get<ScreenPage>(key)?.value
        }
    }
    fun savedScreen(name: String, listing: Int? = null) = cache.get<ScreenPage>("screen-$name-${listing ?: ""}")?.value

    /** Calls [block] again and again while the app is on screen. */
    suspend fun poll(every: () -> Long, block: suspend () -> Boolean) {
        while (true) { platform.visible.first { it }; if (!block()) return; delay(every()) }
    }

    // Changes that show at once -------------------------------------------------
    private var retry: Job? = null
    private var waits = 0
    fun flush() {
        val me = userId ?: return
        scope.launch {
            val s = session
            val done = outbox.flush(me, { p -> if (s != session) throw ApiException("offline", ""); send(p, s) }, ::refused)
            retry?.cancel()
            if (done) { waits = 0; return@launch }
            retry = scope.launch { delay(listOf(5_000L, 15_000, 60_000, 300_000)[waits++.coerceAtMost(3)]); platform.visible.first { it }; flush() }
        }
    }
    private suspend fun send(p: Pending, s: Int) {
        val answer: Any? = try { when (p.kind) {
            "join" -> api.join(p.target.toInt(), p.value)
            "leave" -> api.leave(p.target.toInt())
            "read" -> api.markRead(p.value.toInt())
            "utr" -> api.submitUtr(p.target, p.value).also { if (it.status in setOf("reserved", "cancelled", "expired")) throw ApiException("utr_checked", "We checked this UTR and could not find the money. Enter the right one, or contact support.", status = 409) }
            else -> null
        } } catch (e: ApiException) {
            // The server said yes in words this version cannot read. It must not look like a no.
            if (e.code != "update") throw e
            null
        }
        if (s != session) return
        when (p.kind) { "read" -> loadInbox(); "utr" -> if (answer == null) { loadOrders(); orderChanged++ }; else -> if (answer == null) { loadEvents(); eventChanged++ } }
        when (answer) {
            is Event -> keep(answer)
            is Order -> keep(answer)
        }
        reached(true)
    }
    private fun refused(p: Pending, e: ApiException) {
        when (p.kind) {
            "join", "leave" -> { say = e.message; loadEvents(); eventChanged++ }
            "utr" -> say = "Your UTR was not accepted. Open the order to see why."
        }
    }
    /** Goes up when an open tournament or order page should show a newer answer. */
    var eventChanged by mutableStateOf(0)
        private set
    var orderChanged by mutableStateOf(0)
        private set
    private fun keep(e: Event) {
        events.changed(events.data?.map { if (it.id == e.id) e else it })
        events.data?.let { cache.put("me-events", it) }
        cache.put("me-event-${e.id}", e)
        eventChanged++
    }
    fun keep(o: Order) {
        orders.changed(orders.data?.map { if (it.id == o.id) o else it })
        orders.data?.let { l -> cache.put("me-orders", l.map { it.copy(payment = null) }) }
        cache.put("me-order-${o.id}", o.copy(payment = null))
        orderChanged++
        loadOrders()
    }
    /** The tournament as the person sees it: the server's version with their own waiting change on top. */
    fun seen(e: Event): Pair<Event, Boolean> {
        val p = outbox.find(userId, "${e.id}", "join", "leave") ?: return e to false
        val on = p.kind == "join"
        val step = if (on && e.player == null) 1 else if (!on && e.player != null) -1 else 0
        return e.copy(player = p.value.takeIf { on }, joined = (e.joined + step).coerceIn(0, e.slots)) to true
    }
    fun join(e: Event, player: String) { userId?.let { outbox.add(it, "join", "${e.id}", player); flush() } }
    fun leave(e: Event) { userId?.let { outbox.add(it, "leave", "${e.id}"); flush() } }
    fun markSeen() {
        val box = inbox.data ?: return
        val me = userId ?: return
        val top = box.items.maxOfOrNull { it.id } ?: return
        if (box.unread == 0) return
        inbox.changed(Inbox(box.items.map { it.copy(readAt = it.readAt ?: now()) }, 0))
        inbox.data?.let { cache.put("me-inbox", it) }
        outbox.add(me, "read", "inbox", "$top"); flush()
    }
    /** Runs outside the screen: once asked, the server may hold the profile even if the person goes back. */
    fun buy(id: Int, price: Int, done: (ApiException?) -> Unit) {
        val s = session
        scope.launch {
            val result = try { api.createOrder(id, price).also { if (s == session && stack.lastOrNull() == Route.Checkout(id)) replace(Route.Pay(it.id)) }; null } catch (e: ApiException) { if (e.offline) reached(false); e }
            if (s == session) loadOrders()
            done(result)
        }
    }
    // App store purchases ---------------------------------------------------------
    /** Order to purchase token, while our server has not answered about it. Nothing is saved: the store itself keeps every purchase until the server is done. */
    val claims = mutableStateMapOf<String, String>()
    /** The server's last answer about a purchase. An open page takes it at once, so its Pay button cannot come back in between. */
    var claimed by mutableStateOf<Order?>(null)
        private set
    private var claiming: Job? = null
    private var claimAgain = false
    /** Brings the server anything the store still holds, so a crash or a lost connection never loses a payment. */
    fun claimOwned() {
        val store = platform.store ?: return
        if (user == null) return
        claimAgain = true
        if (claiming?.isActive == true) return
        // Side by side, so one that has to wait does not hold up the others.
        claiming = scope.launch { while (claimAgain) { claimAgain = false; store.owned()?.filter { it.orderId !in claims }?.forEach { b -> scope.launch { claim(b) } } } }
    }
    suspend fun claim(b: Bought) {
        val s = session
        claims[b.orderId] = b.token
        while (s == session) {
            try {
                val o = api.claim(b.orderId, b.token)
                if (s != session) return
                if (o != null) { claimed = o; keep(o) }
                claims.remove(b.orderId)
                return
            } catch (e: ApiException) {
                if (s != session) return
                if (e.offline) reached(false)
                // Money may be on its way, so only a clear no ends this. The server checks again by itself as well.
                if (!e.temporary) { claims.remove(b.orderId); if (e.code != "not_found") say = e.message; return }
            }
            delay(8_000); platform.visible.first { it }
        }
    }

    // App updates -------------------------------------------------------------
    private val pretend by lazy { PretendUpdater(scope) }
    val updater: Updater? get() = if (demo != null) pretend else platform.updater
    private var skipped by mutableStateOf(platform.read("skipped")?.toIntOrNull() ?: 0)
    /** A newer version this phone can really get. */
    val update: AppUpdate? get() = config.update?.takeIf { it.version > platform.versionCode && updater != null && (demo != null || platform.channel != "direct" || it.url.isNotEmpty()) }
    val updateCard: AppUpdate? get() = update?.takeIf { !mustUpdate && it.version > skipped }
    val updateGate: AppUpdate? get() = update?.takeIf { mustUpdate }
    fun notNow(u: AppUpdate) { skipped = u.version; if (demo == null) platform.write("skipped", "${u.version}") }

    /** Half-typed UTRs by order, so the digits follow the person from the payment page to the order page. */
    val utrDrafts = mutableMapOf<String, String>()
    fun sendUtr(order: String, utr: String) { userId?.let { outbox.add(it, "utr", order, utr); flush() } }

    // Browse ----------------------------------------------------------------
    var filters by mutableStateOf(Filters())
        private set
    val browse = Load<Page>()
    /** True when the list was put together from profiles saved on this phone. */
    var browseLocal by mutableStateOf(false)
        private set
    var moreError by mutableStateOf(false)
        private set
    private var browseJob: Job? = null
    private var moreJob: Job? = null
    fun setFilters(f: Filters, wait: Long = 0) {
        if (f == filters && browse.data != null && browse.error == null) return
        filters = f
        startBrowse(wait)
    }
    fun reloadBrowse(): Job = startBrowse(0)
    private fun startBrowse(wait: Long): Job {
        browseJob?.cancel(); moreJob?.cancel(); moreError = false
        return scope.launch { delay(wait); fillBrowse(filters) }.also { browseJob = it }
    }
    private suspend fun fillBrowse(f: Filters) {
        val key = "browse-${AppJson.encodeToString(f).fold(1469598103934665603L) { h, c -> (h xor c.code.toLong()) * 1099511628211L }.toULong().toString(36)}"
        val old = cache.get<Page>(key)
        if (old != null) { browse.data = old.value; browse.at = old.at; browseLocal = false }
        val turn = ++browse.turn
        browse.busy = true
        try {
            val page = api.listings(f, 0)
            reached(true)
            if (turn == browse.turn) { browse.data = page; browse.at = now(); browse.error = null; browseLocal = false; cache.put(key, page) }
        } catch (e: ApiException) {
            if (e.offline) reached(false)
            if (turn == browse.turn) {
                browse.error = e
                if (old == null && e.offline) searchSaved(f).let { if (it.isNotEmpty() || browse.data != null) { browse.data = Page(it, it.size); browseLocal = true } }
                else if (old == null) browse.data = null
            }
        } finally {
            if (turn == browse.turn) browse.busy = false
        }
    }
    private fun searchSaved(f: Filters) = searchLocal(cache.names("listing-").mapNotNull { cache.get<Detail>(it)?.value }, f, config.games)
    /** For the filter sheet's button. Null when nobody knows. */
    suspend fun count(f: Filters): Int? = try { api.listings(f, 0, 1).total } catch (e: ApiException) { if (e.offline) searchSaved(f).size else null }
    fun loadMore() {
        val page = browse.data ?: return
        val next = page.nextOffset ?: return
        if (moreJob?.isActive == true || browse.busy) return
        val f = filters
        moreError = false
        moreJob = scope.launch {
            val more = try { api.listings(f, next) } catch (e: ApiException) { moreError = true; return@launch }
            if (filters == f && browse.data === page) browse.data = more.copy(items = (page.items + more.items).distinctBy { it.id })
        }
    }

    fun openLink(l: Link) {
        when (l.type) {
            "browse" -> { setFilters(Filters(game = l.game, minPrice = l.minPrice, maxPrice = l.maxPrice, sort = l.sort ?: "newest")); go(Tab.Browse) }
            "listing" -> l.id?.let { open(Route.Listing(it, "link")) }
            "event" -> l.id?.let { open(Route.EventPage(it)) }
            "events" -> go(Tab.Events)
            "page" -> l.page?.let { open(Route.Page(it)) }
            "url" -> l.url?.takeIf { it.startsWith("https://") }?.let { askUrl = it }
        }
    }
    /** Links from notifications and from the payment page: order/ID, listing/ID, event/ID or browse. */
    fun openPath(path: String) {
        val (kind, id) = path.split('/', limit = 2).let { it[0] to it.getOrNull(1) }
        when (kind) {
            "order" -> if (id != null) {
                val pay = stack.indexOf(Route.Pay(id))
                when {
                    user == null -> open(Route.SignIn(Route.OrderPage(id)))
                    // Back from the payment page. It keeps asking the server and moves on by itself.
                    pay >= 0 -> while (stack.size > pay + 1) stack.removeLastOrNull()
                    else -> { stack.removeAll { it is Route.OrderPage }; open(Route.OrderPage(id)) }
                }
            }
            "listing" -> id?.toIntOrNull()?.let { open(Route.Listing(it, "link")) }
            "event" -> id?.toIntOrNull()?.let { open(Route.EventPage(it)) }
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
