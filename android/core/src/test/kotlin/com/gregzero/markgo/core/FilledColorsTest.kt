package com.gregzero.markgo.core

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** Mêmes cas que web/test/core.test.js. */
class FilledColorsTest {
    @Test
    fun `couleurs pleines d'une carte`() {
        assertEquals(FilledColors(null, null), filledColors(null, null, null))
        assertEquals(FilledColors("#D32F2F", "#FFFFFF"), filledColors("#D32F2F", null, null))
        // Lettre de la couleur du fond : illisible, remplacée.
        assertEquals(FilledColors("#D32F2F", "#FFFFFF"), filledColors("#D32F2F", "#D32F2F", null))
        // Fond choisi : la lettre prend le contour s'il se lit dessus.
        assertEquals(FilledColors("#388E3C", "#FFFFFF"), filledColors("#FFFFFF", null, "#388E3C"))
        assertEquals(FilledColors("#FFFFFF", "#1976D2"), filledColors("#1976D2", null, "#FFFFFF"))
        assertEquals(FilledColors("#AFB42B", "#212121"), filledColors("#AFB42B", null, null))
    }
}
