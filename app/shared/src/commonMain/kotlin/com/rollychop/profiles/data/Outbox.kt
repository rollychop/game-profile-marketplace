package com.rollychop.profiles.data

import androidx.compose.runtime.mutableStateListOf
import com.rollychop.profiles.util.now
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.Serializable

/**
 * Something the person did that the server may not know yet.
 * [kind] is join, leave, read or utr, and [target] is the tournament or order. [tried] is set before the first send:
 * from then on the server may have it, even if no reply came. [refused] keeps the server's final "no" for a UTR.
 */
@Serializable
data class Pending(val id: Long, val user: String, val kind: String, val target: String, val value: String = "", val tried: Boolean = false, val refused: String? = null)

/**
 * Changes that show at once and are sent when there is internet. Every one of them is safe to send twice.
 * Buying, paying and opening a login never go through here. Items belong to one user and wait while someone else is signed in.
 */
class Outbox(private val read: () -> String?, private val write: (String) -> Unit) {
    val items = mutableStateListOf<Pending>().apply { read()?.let { s -> runCatching { AppJson.decodeFromString<List<Pending>>(s) }.getOrNull()?.let(::addAll) } }
    private val lock = Mutex()
    private fun keep() = write(AppJson.encodeToString(items.toList()))
    private fun update(p: Pending, to: Pending?) { val i = items.indexOfFirst { it.id == p.id }; if (i >= 0) { if (to == null) items.removeAt(i) else items[i] = to; keep() } }

    fun find(user: String?, target: String, vararg kinds: String): Pending? = items.lastOrNull { it.user == user && it.target == target && it.kind in kinds }
    fun remove(p: Pending) = update(p, null)

    fun add(user: String, kind: String, target: String, value: String = "") {
        val same = items.filter { it.user == user && it.target == target && !it.tried }
        when (kind) {
            "join", "leave" -> {
                val opposite = same.lastOrNull { it.kind == if (kind == "join") "leave" else "join" }
                // Nothing left the phone, so the two cancel out.
                if (opposite != null) { items.remove(opposite); keep(); return }
                items.removeAll(same.filter { it.kind == kind })
            }
            "read" -> items.removeAll(same.filter { it.kind == "read" })
            // A corrected UTR replaces the one that was refused or never sent.
            "utr" -> items.removeAll { it.user == user && it.target == target && it.kind == "utr" && (!it.tried || it.refused != null) }
        }
        items.add(Pending(maxOf(now(), (items.maxOfOrNull { it.id } ?: 0) + 1), user, kind, target, value))
        keep()
    }

    /**
     * Sends what is waiting for [user], in order. Returns false when something is left for later.
     * [send] throws [ApiException]. [refused] is told about items the server turned down.
     */
    suspend fun flush(user: String, send: suspend (Pending) -> Unit, refused: (Pending, ApiException) -> Unit): Boolean {
        if (!lock.tryLock()) return true
        try {
            while (true) {
                val p = items.firstOrNull { it.user == user && it.refused == null } ?: return true
                val sent = p.copy(tried = true)
                update(p, sent)
                try {
                    send(sent)
                    update(p, null)
                } catch (e: ApiException) {
                    if (e.temporary || e.status == 401) return false
                    // Money may already be on its way, so a UTR is kept until the person deals with it.
                    update(p, if (p.kind == "utr") sent.copy(refused = e.message) else null)
                    refused(sent, e)
                }
            }
        } finally {
            lock.unlock()
        }
    }
}
