package com.gregzero.markgo.core

import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CategoriesTest {
    private val t = Instant.parse("2026-12-19T10:00:00Z")

    private fun folder(): MarkGoFolder = MarkGoFolder(LocalFolderStore(Files.createTempDirectory("markgo"))).also { it.initialize() }

    private fun product(f: MarkGoFolder, name: String, category: String?) =
        Product(newId(), name, category = category, createdAt = t, updatedAt = t).also { f.saveProduct(it) }

    @Test
    fun namesWithoutFileAreListedAfterOrderedOnes() {
        val f = folder()
        product(f, "Lait", "Crèmerie")
        product(f, "Pommes", "Fruits")
        Categories.create(f, f.load(), CategoryKind.AISLE, "Épicerie")
        assertEquals(listOf("Épicerie", "Crèmerie", "Fruits"), Categories.names(f.load(), CategoryKind.AISLE))
        Categories.move(f, f.load(), CategoryKind.AISLE, "Fruits", -2)
        assertEquals(listOf("Fruits", "Épicerie", "Crèmerie"), Categories.names(f.load(), CategoryKind.AISLE))
    }

    @Test
    fun renameMergeDelete() {
        val f = folder()
        val milk = product(f, "Lait", "Cremerie")
        product(f, "Beurre", "Crèmerie")
        val store = Store(newId(), "Super", type = "Alim", createdAt = t, updatedAt = t).also { f.saveStore(it) }
        Categories.setStoreTypes(f, f.load(), "Cremerie", listOf("Alim"))
        Categories.rename(f, f.load(), CategoryKind.AISLE, "Cremerie", "Crèmerie") // nom pris : fusion
        var s = f.load()
        assertEquals(listOf("Crèmerie"), Categories.names(s, CategoryKind.AISLE))
        assertEquals("Crèmerie", s.product(milk.id)!!.category)
        assertEquals(listOf("Alim"), Categories.list(s, CategoryKind.AISLE).single().storeTypes)

        Categories.rename(f, s, CategoryKind.STORE_TYPE, "Alim", "Alimentation")
        s = f.load()
        assertEquals("Alimentation", s.store(store.id)!!.type)
        assertEquals(listOf("Crèmerie"), Categories.aisles(s, "Alimentation").first)

        Categories.delete(f, s, CategoryKind.AISLE, "Crèmerie")
        s = f.load()
        assertNull(s.product(milk.id)!!.category)
        // Sans rayon : « À compléter » (0.7.2).
        assertEquals(AISLE_TO_COMPLETE, s.product(milk.id).aisle)
        assertEquals(listOf(AISLE_TO_COMPLETE), Categories.names(s, CategoryKind.AISLE))
    }

    @Test
    fun productWithoutAisleIsToComplete() {
        val f = folder()
        product(f, "Piles", null)
        product(f, "Colle", " ")
        product(f, "Zeste", "Épicerie")
        val s = f.load()
        // Non rangé, il vient après les autres rayons ; les fichiers ne sont pas réécrits.
        assertEquals(listOf("Épicerie", AISLE_TO_COMPLETE), Categories.names(s, CategoryKind.AISLE))
        assertEquals(2, Categories.used(s, CategoryKind.AISLE)[AISLE_TO_COMPLETE])
        assertNull(s.activeProducts().single { it.name == "Piles" }.category)
        assertEquals(AISLE_TO_COMPLETE, (null as Product?).aisle)
    }
}
