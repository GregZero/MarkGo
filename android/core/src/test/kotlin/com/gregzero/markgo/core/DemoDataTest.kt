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

        val device = "11111111-2222-4333-8444-555555555555"
        DemoData.add(folder, device)
        val withDemo = folder.load()
        assertTrue(DemoData.hasActive(withDemo))
        val conflict = withDemo.conflicts.single()
        assertEquals(DemoData.DEMO_DEVICE, conflict.device)
        assertEquals(ConflictNewest.ORIGINAL, conflict.newest)
        assertTrue(folder.conflictDetail(conflict).differences.any { it.field == "notes" })
        assertEquals(6, withDemo.activeCards().size)
        assertEquals(3, withDemo.activeStores().size)
        assertEquals(6, withDemo.activeProducts().size)
        assertEquals(6, withDemo.listItems(withDemo.activeLists().single().id).size)
        assertEquals(1, withDemo.archivedLists().size)
        assertTrue(withDemo.activeProducts().any { it.brand != null })
        val apples = withDemo.activeProducts().single { it.name == "Pommes" }
        assertTrue(withDemo.photo(MarkGoFolder.PRODUCTS, apples.id, PhotoSlot.PHOTO) != null)
        val history = folder.loadHistory()
        // Passages en caisse (0.6.15) : neuf, dont un avec la photo du ticket.
        assertEquals(10, withDemo.activeCheckouts().size)
        assertEquals(1, withDemo.activeCheckouts().count { withDemo.photo(MarkGoFolder.CHECKOUTS, it.id, PhotoSlot.TICKET) != null })
        assertEquals(12, Histories.purchases(withDemo, history).size)
        // Pain et café à racheter ; le lait aussi, sauf dans la liste qui le contient déjà.
        val all = Histories.suggestions(withDemo, history, java.time.Instant.now()).map { it.product.name }
        assertTrue("Pain de mie" in all && "Café moulu" in all && "Lait demi-écrémé" in all)
        val forList = Histories.suggestions(withDemo, history, java.time.Instant.now(), withDemo.activeLists().single().id).map { it.product.name }
        assertFalse("Lait demi-écrémé" in forList)
        // Types de magasin et rayons (0.6.11) ; ouvertures des cartes.
        assertEquals(listOf("Alimentation", "Bricolage", "Boulangerie", "Santé", "Culture"), Categories.names(withDemo, CategoryKind.STORE_TYPE))
        val (linked, others) = Categories.aisles(withDemo, "Boulangerie")
        assertEquals(listOf("Boulangerie"), linked)
        assertEquals(listOf("Fruits et légumes", "Crèmerie", "Épicerie", "Bricolage"), others)
        val library = withDemo.activeCards().single { it.name == "Médiathèque" }
        assertEquals("Culture", Categories.cardType(withDemo, library))
        assertEquals("Alimentation", Categories.cardType(withDemo, withDemo.activeCards().single { it.name == "Carte Supermarché du Centre" }))
        assertEquals(7, history.opens.values.maxOf { it.count })
        // Chaque magasin référencé par une carte de démo existe.
        withDemo.activeCards().mapNotNull { it.storeId }.forEach { assertTrue(withDemo.store(it) != null) }

        DemoData.remove(folder, withDemo, device)
        val after = folder.load()
        assertTrue(Histories.purchases(after, folder.loadHistory()).isEmpty())
        assertFalse(DemoData.hasActive(after))
        assertTrue(after.activeLists().isEmpty() && after.activeProducts().isEmpty())
        assertTrue(after.conflicts.isEmpty())
        assertTrue(Categories.list(after, CategoryKind.AISLE).isEmpty())
        assertEquals(listOf(mine.id), after.activeCards().map { it.id })
    }

    @Test
    fun eanCheckDigit() {
        assertEquals("4006381333931", DemoData.ean("400638133393"))
        assertEquals("96385074", DemoData.ean("9638507"))
    }
}
