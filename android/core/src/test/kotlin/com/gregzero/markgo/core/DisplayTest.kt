package com.gregzero.markgo.core

import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Mêmes cas que le test web « affichage » (web/test/core.test.js). */
class DisplayTest {
    @Test
    fun agoAndShortNumber() {
        val now = Instant.parse("2026-12-19T12:00:00Z")
        fun ago(d: Duration) = Display.ago(now.minus(d), now)
        assertEquals("à l'instant", ago(Duration.ofSeconds(30)))
        assertEquals("il y a 5 min", ago(Duration.ofMinutes(5)))
        assertEquals("il y a 3 h", ago(Duration.ofHours(3)))
        assertEquals("hier", ago(Duration.ofHours(30)))
        assertEquals("il y a 2 jours", ago(Duration.ofDays(2)))
        assertEquals("il y a 2 semaines", ago(Duration.ofDays(20)))
        assertEquals("il y a 3 mois", ago(Duration.ofDays(90)))
        assertEquals("il y a 2 ans", ago(Duration.ofDays(800)))
        assertEquals("12345678", Display.shortNumber("12345678"))
        assertEquals("…567890", Display.shortNumber("1234567890"))
        assertNull(Display.shortNumber("  "))
    }

    @Test
    fun photoColors() {
        fun px(rgb: Int, n: Int) = IntArray(n) { (0xFF shl 24) or rgb }
        val pixels = px(0xFAFAFA, 10) + px(0xC81E1E, 5) + px(0x141414, 2)
        val found = PhotoColors.extract(pixels, listOf("#D32F2F", "#212121", "#FFFFFF"))
        assertEquals(PhotoColors.Result("#D32F2F", "#212121", "#FFFFFF", listOf("#FFFFFF", "#D32F2F", "#212121")), found)
        assertNull(PhotoColors.extract(IntArray(1), listOf("#FFFFFF")))
    }
}
