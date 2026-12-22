package com.rollychop.profiles.data

import com.rollychop.profiles.util.now
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer

/** A folder of small text files. Each call may block for a moment. */
interface Disk {
    fun read(name: String): String?
    fun write(name: String, text: String?)
    /** Names with their sizes, oldest first. */
    fun list(): List<Pair<String, Int>>
}

class Saved<T>(val value: T, val at: Long)

/**
 * The last answer the server gave for each screen, so the app opens at once and works offline.
 * Names that start with "me-" belong to the signed-in person and are wiped at sign-out.
 * Logins and payment details must never be put here.
 */
class Cache(private val disk: Disk, private val scope: CoroutineScope, private val io: CoroutineDispatcher) {
    /** Written but maybe not on disk yet. Only touched on the main thread. */
    private val waiting = mutableMapOf<String, String?>()
    private var writes = 0

    private fun put(name: String, text: String?) {
        waiting[name] = text
        val trim = text != null && ++writes % 12 == 0
        scope.launch {
            kotlinx.coroutines.withContext(io) { runCatching { disk.write(name, text); if (trim) trim() } }
            if (waiting[name] === text) waiting.remove(name)
        }
    }

    fun <T> put(name: String, value: T, type: KSerializer<T>) = put(name, "$VERSION ${now()}\n${AppJson.encodeToString(type, value)}")
    fun <T> get(name: String, type: KSerializer<T>): Saved<T>? {
        val text = (if (name in waiting) waiting[name] else runCatching { disk.read(name) }.getOrNull()) ?: return null
        val head = text.substringBefore('\n').split(' ')
        if (head.getOrNull(0) != VERSION) return null
        // A file cut short by a crash, or written by an older app, counts as missing.
        return runCatching { Saved(AppJson.decodeFromString(type, text.substringAfter('\n')), head[1].toLong()) }.getOrNull()
    }
    inline fun <reified T> put(name: String, value: T) = put(name, value, serializer<T>())
    inline fun <reified T> get(name: String): Saved<T>? = get(name, serializer<T>())

    fun names(prefix: String): List<String> = (disk.list().map { it.first } + waiting.keys).distinct().filter { it.startsWith(prefix) && !(it in waiting && waiting[it] == null) }
    fun remove(name: String) = put(name, null)
    fun wipe(prefix: String = "") = names(prefix).forEach(::remove)

    private fun trim() {
        val all = disk.list()
        for ((prefix, most) in LIMITS) all.map { it.first }.filter { it.startsWith(prefix) }.dropLast(most).forEach { disk.write(it, null) }
        var size = disk.list().sumOf { it.second }
        for ((name, bytes) in disk.list()) { if (size <= MAX_BYTES) break; if (name != "config" && name != "home") { disk.write(name, null); size -= bytes } }
    }

    companion object {
        /** Raise this when a model changes in a way old files cannot be read. */
        private const val VERSION = "1"
        private const val MAX_BYTES = 8_000_000
        private val LIMITS = listOf("listing-" to 100, "screen-" to 100, "browse-" to 20, "me-order-" to 50, "me-event-" to 50)
    }
}
