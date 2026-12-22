package com.rollychop.loadout

import com.rollychop.loadout.data.AppJson
import com.rollychop.loadout.model.Home
import com.rollychop.loadout.model.Section
import com.rollychop.loadout.util.clock
import com.rollychop.loadout.util.day
import com.rollychop.loadout.util.rupees
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FormatTest {
    @Test fun money() = assertEquals(listOf("₹99", "₹1,000", "₹99,999", "₹1,25,000", "₹1,00,00,000"), listOf(99, 1000, 99_999, 125_000, 10_000_000).map(::rupees))
    @Test fun dates() {
        assertEquals("1 Jan", day(0)); assertEquals("29 Feb", day(1_709_164_800_000)); assertEquals("5:30 am", clock(0))
        assertEquals("1 Jan", day(1_767_205_800_000)) // 31 Dec 18:30 UTC is midnight in India
    }
    @Test fun skipsUnknownSections() {
        val h = AppJson.decodeFromString<Home>("""{"sections":[{"id":"x","type":"hologram","z":1},{"id":"n","type":"notice","title":"a","body":"b","tone":"info"}]}""")
        assertIs<Section.Unknown>(h.sections[0]); assertIs<Section.Notice>(h.sections[1])
    }
}
