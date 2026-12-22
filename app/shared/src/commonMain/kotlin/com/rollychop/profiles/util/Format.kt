package com.rollychop.profiles.util

import kotlin.time.Clock

fun now(): Long = Clock.System.now().toEpochMilliseconds()

/** Indian grouping: 1,25,000. */
fun rupees(n: Int): String {
    val s = n.toString()
    if (s.length <= 3) return "₹$s"
    return "₹${s.dropLast(3).reversed().chunked(2).joinToString(",").reversed()},${s.takeLast(3)}"
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
private const val IST = 19_800_000L

/** Day and month in India time. Civil-from-days algorithm by Howard Hinnant. */
fun day(ms: Long): String {
    val z = (ms + IST).floorDiv(86_400_000L) + 719_468
    val doe = z - z.floorDiv(146_097L) * 146_097
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    return "${doy - (153 * mp + 2) / 5 + 1} ${MONTHS[(if (mp < 10) mp + 2 else mp - 10).toInt()]}"
}

fun clock(ms: Long): String {
    val m = (ms + IST).mod(86_400_000L) / 60_000
    val h = m / 60
    return "${if (h % 12 == 0L) 12 else h % 12}:${(m % 60).toString().padStart(2, '0')} ${if (h < 12) "am" else "pm"}"
}

fun ago(ms: Long, at: Long = now()): String {
    val m = (at - ms) / 60_000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 24 * 60 -> "${m / 60} h ago"
        m < 7 * 24 * 60 -> "${m / 1440} d ago"
        else -> day(ms)
    }
}
fun countdown(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "${(s / 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}" }
