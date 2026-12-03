package com.gregzero.markgo.core

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DemoDataTest {
    @Test
    fun addThenRemove() {
        val folder = MarkGoFolder(LocalFolderStore(Files.createTempDirectory("markgo")))
        folder.initialize()
        val mine = Card.create("Ma vraie carte")
        folder.saveCard(mine)

        DemoData.add(folder)
        val withDemo = folder.load()
        assertTrue(DemoData.hasActive(withDemo))
        assertEquals(6, withDemo.activeCards().size)
        assertEquals(3, withDemo.activeStores().size)
        // Chaque magasin référencé par une carte de démo existe.
        withDemo.activeCards().mapNotNull { it.storeId }.forEach { assertTrue(withDemo.store(it) != null) }

        DemoData.remove(folder, withDemo)
        val after = folder.load()
        assertFalse(DemoData.hasActive(after))
        assertEquals(listOf(mine.id), after.activeCards().map { it.id })
    }

    @Test
    fun eanCheckDigit() {
        assertEquals("4006381333931", DemoData.ean("400638133393"))
        assertEquals("96385074", DemoData.ean("9638507"))
    }
}
