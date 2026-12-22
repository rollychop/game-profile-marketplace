package com.rollychop.profiles.data

import com.rollychop.profiles.model.*

/** Filters profiles on the phone the way the server does. Used offline and by the demo. */
fun searchLocal(all: List<Detail>, f: Filters, games: List<GameInfo>): List<Card> {
    val words = f.q.lowercase().split(' ').filter { it.isNotBlank() }
    val labels = games.find { it.id == f.game }?.filters.orEmpty().associate { it.key to it.label.lowercase() }
    fun Detail.stat(label: String) = (stats + facts).find { it.label.lowercase() == label }?.value
    fun level(d: Detail) = d.stat("level")?.toIntOrNull() ?: 0
    return all.filter { d ->
        val text = (listOf(d.code, d.title, d.gameName, d.stat("rank").orEmpty()) + d.awards + d.groups.flatMap { it.items }).joinToString(" ").lowercase()
        (f.game == null || d.game == f.game) && d.price >= (f.minPrice ?: 0) && d.price <= (f.maxPrice ?: Int.MAX_VALUE) && level(d) >= (f.minLevel ?: 0) &&
            (f.ranks.isEmpty() || d.stat("rank") in f.ranks) && (f.logins.isEmpty() || d.loginTypes.any { it in f.logins }) && !(f.hideSold && d.status == "sold") &&
            f.fields.all { (key, want) ->
                val has = labels[key]?.let { d.stat(it) } ?: return@all false
                val least = want.toIntOrNull()
                if (least != null) (has.replace(",", "").toIntOrNull() ?: 0) >= least else if (want == "true") has == "Yes" else has == want
            } && words.all { it in text }
    }.let { l ->
        when (f.sort) {
            "price_asc" -> l.sortedBy { it.price }
            "price_desc" -> l.sortedByDescending { it.price }
            "level_desc" -> l.sortedByDescending(::level)
            else -> l.sortedByDescending { it.createdAt }
        }
    }.sortedBy { it.status == "sold" }.map { it.card() }
}
