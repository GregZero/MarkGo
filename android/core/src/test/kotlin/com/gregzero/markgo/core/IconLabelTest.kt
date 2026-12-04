package com.gregzero.markgo.core

import kotlin.test.Test
import kotlin.test.assertEquals

class IconLabelTest {
    @Test
    fun initialByDefault() {
        assertEquals("C", iconLabel("  carrefour", null))
        assertEquals("C", iconLabel("carrefour", "   "))
        assertEquals("?", iconLabel("", null))
    }

    @Test
    fun emojiIsKeptWhole() {
        assertEquals("🐧", iconLabel("🐧\n🐧", null))
    }

    @Test
    fun customTextIsCut() {
        assertEquals("LIDL", iconLabel("Lidl", " LIDL "))
        assertEquals("ABCDEF", iconLabel("x", "ABCDEFGH"))
    }
}
