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

    /** Partage de démonstration (0.8.0) : deux personnes, une carte et une liste reçues, un article ajouté chez moi. */
    @Test
    fun demoShare() {
        val personal = LocalFolderStore(Files.createTempDirectory("markgo"))
        val share = LocalFolderStore(Files.createTempDirectory("partage"))
        MarkGoFolder(personal).initialize()
        val id = SharedFolderStore.createShare(share, DemoData.SHARE_NAME)
        val store = SharedFolderStore(personal, mapOf("demo" to share))
        val folder = MarkGoFolder(store)
        store.sync()
        store.saveProfile("Moi", "#1976D2", demo = true)
        val weekly = DemoData.add(folder, shareId = id)
        DemoData.fillShare(share, weekly)
        store.join(id, DemoData.SHARE_NAME, demo = true)
        store.sync()
        val snapshot = folder.load()

        val info = snapshot.sharing.shares.single()
        assertEquals(null, info.error)
        assertEquals(5 to 4, info.sent to info.received)
        assertEquals(listOf("Léa", "Tom"), snapshot.sharedWith(listOf(ShareRight(id, ShareRight.READ))).map { it.name })
        val pool = snapshot.activeCards().single { it.from != null }
        assertEquals("Piscine municipale" to false, pool.name to pool.canEdit)
        val party = snapshot.activeLists().single { it.from != null }
        assertTrue(party.canEdit)
        assertEquals(listOf(false, false, true, true), snapshot.listItems(party.id).map { it.checked })
        assertTrue(snapshot.listItems(party.id).single { it.name == "Ballons" }.let(snapshot::isPaid))
        assertEquals("Léa", snapshot.listItems(weekly).single { it.name == "Tomates grappe" }.addedBy?.let { snapshot.person(it).name })
        // Le partage de démonstration ne remplace pas mes données : sans lui, rien de reçu ne reste.
        store.leave(id)
        val alone = SharedFolderStore(personal)
        alone.sync()
        val mine = MarkGoFolder(alone)
        DemoData.remove(mine, mine.load())
        alone.deleteDemoProfile()
        assertFalse(DemoData.hasActive(mine.load()))
        assertFalse(personal.readBytes("me.json") != null)
    }
}
