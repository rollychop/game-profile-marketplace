package com.rollychop.loadout.data

import com.rollychop.loadout.model.*
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

/** [message] is written for people and can be shown as it is. */
class ApiException(val code: String, override val message: String, val orderId: String? = null, val price: Int? = null) : Exception(message) {
    val offline get() = code == "offline"
}

val AppJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    serializersModule = SerializersModule {
        polymorphic(Section::class) { defaultDeserializer { Section.Unknown.serializer() } }
        polymorphic(PayAction::class) { defaultDeserializer { PayAction.Unknown.serializer() } }
    }
}

interface Api {
    suspend fun config(): AppConfig
    suspend fun home(): Home
    suspend fun listings(f: Filters, offset: Int, limit: Int = 20): Page
    suspend fun byIds(ids: List<Int>): List<Card>
    suspend fun listing(id: Int): Detail
    suspend fun requestCode(identifier: String): CodeSent
    suspend fun verify(identifier: String, code: String): Session
    suspend fun signOut()
    suspend fun createOrder(listingId: Int, price: Int): Order
    suspend fun orders(): List<Order>
    suspend fun order(id: String): Order
    suspend fun submitUtr(id: String, utr: String): Order
    suspend fun cancel(id: String): Order
    suspend fun reveal(id: String): Credentials
    suspend fun finish(id: String, works: Boolean, problem: String): Order
    suspend fun inbox(): Inbox
    suspend fun markRead()
}

class HttpApi(private val base: String, private val token: () -> String?, private val onSignedOut: () -> Unit) : Api {
    private val http = HttpClient {
        install(HttpTimeout) { requestTimeoutMillis = 20_000; connectTimeoutMillis = 10_000 }
    }

    private suspend fun raw(method: HttpMethod, path: String, query: List<Pair<String, String>> = emptyList(), body: JsonObject? = null): String {
        val sent = token()
        try {
            val res = http.request("$base/v1/$path") {
                this.method = method
                url { query.forEach { (k, v) -> parameters.append(k, v) } }
                sent?.let { bearerAuth(it) }
                if (body != null) { contentType(ContentType.Application.Json); setBody(body.toString()) }
            }
            val text = res.bodyAsText()
            if (res.status.isSuccess()) return text
            val o = runCatching { AppJson.parseToJsonElement(text) as JsonObject }.getOrNull()
            fun s(k: String) = o?.get(k)?.jsonPrimitive?.content
            if (res.status.value == 401 && sent != null) onSignedOut()
            throw ApiException(s("error") ?: "error", s("message") ?: "Something went wrong. Please try again.", s("orderId"), o?.get("price")?.jsonPrimitive?.intOrNull)
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw ApiException("offline", "Can't reach Loadout. Check your internet and try again.")
        }
    }

    private suspend inline fun <reified T> get(path: String, query: List<Pair<String, String>> = emptyList()): T = decode(raw(HttpMethod.Get, path, query))
    private suspend inline fun <reified T> post(path: String, noinline body: JsonObjectBuilder.() -> Unit = {}): T = decode(raw(HttpMethod.Post, path, body = buildJsonObject(body)))
    private inline fun <reified T> decode(s: String): T = try {
        AppJson.decodeFromString<T>(s)
    } catch (e: IllegalArgumentException) {
        throw ApiException("update", "This version of the app can't read that. Please update the app.")
    }

    override suspend fun config(): AppConfig = get("config")
    override suspend fun home(): Home = get("home")
    override suspend fun listings(f: Filters, offset: Int, limit: Int): Page = get("listings", buildList {
        f.game?.let { add("game" to it) }
        f.minPrice?.let { add("minPrice" to "$it") }
        f.maxPrice?.let { add("maxPrice" to "$it") }
        f.minLevel?.let { add("minLevel" to "$it") }
        if (f.ranks.isNotEmpty()) add("rank" to f.ranks.joinToString(","))
        if (f.logins.isNotEmpty()) add("login" to f.logins.joinToString(","))
        if (f.hideSold) add("hideSold" to "true")
        if (f.q.isNotBlank()) add("q" to f.q.trim())
        add("sort" to f.sort); add("offset" to "$offset"); add("limit" to "$limit")
    })
    override suspend fun byIds(ids: List<Int>): List<Card> = if (ids.isEmpty()) emptyList() else get<Page>("listings", listOf("ids" to ids.take(50).joinToString(","), "limit" to "50")).items
    override suspend fun listing(id: Int): Detail = get("listings/$id")
    override suspend fun requestCode(identifier: String): CodeSent = post("auth/code") { put("identifier", identifier) }
    override suspend fun verify(identifier: String, code: String): Session = post("auth/verify") { put("identifier", identifier); put("code", code) }
    override suspend fun signOut() { raw(HttpMethod.Post, "auth/sign-out", body = JsonObject(emptyMap())) }
    override suspend fun createOrder(listingId: Int, price: Int): Order = post("orders") { put("listingId", listingId); put("expectedPrice", price); put("acceptedRisk", true) }
    override suspend fun orders(): List<Order> = get<Orders>("orders").items
    override suspend fun order(id: String): Order = get("orders/$id")
    override suspend fun submitUtr(id: String, utr: String): Order = post("orders/$id/utr") { put("utr", utr) }
    override suspend fun cancel(id: String): Order = post("orders/$id/cancel")
    override suspend fun reveal(id: String): Credentials = post("orders/$id/reveal")
    override suspend fun finish(id: String, works: Boolean, problem: String): Order = post("orders/$id/finish") { put("works", works); put("problem", problem) }
    override suspend fun inbox(): Inbox = get("notifications")
    override suspend fun markRead() { raw(HttpMethod.Post, "notifications/read", body = JsonObject(emptyMap())) }
}
