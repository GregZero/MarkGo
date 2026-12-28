package com.gregzero.markgo.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Lit samples/ et compare à samples/expected.json (contrat partagé avec la page web). */
class SamplesTest {
    private val samples: Path = Paths.get(System.getProperty("markgo.samples"))
    private val expected: JsonObject = Codec.parseObject(samples.resolve("expected.json").toFile().readText())
    private val folder = MarkGoFolder(LocalFolderStore(samples))
    private val snapshot = folder.load()

    private fun ids(vararg keys: String): List<String> {
        var node: JsonObject = expected
        for (k in keys.dropLast(1)) node = node[k]!!.jsonObject
        return (node[keys.last()] as JsonArray).map { it.jsonPrimitive.content }.sorted()
    }

    @Test
    fun status() {
        assertEquals(FolderStatus.Ready(SCHEMA_VERSION, readOnly = false), folder.status())
    }

    @Test
    fun cards() {
        assertEquals(ids("cards", "active"), snapshot.activeCards().map { it.id }.sorted())
        assertEquals(ids("cards", "deleted"), snapshot.cards.values.map { it.value }.filter { it.isDeleted }.map { it.id }.sorted())
        assertEquals(ids("cards", "favorites"), snapshot.activeCards().filter { it.favorite }.map { it.id }.sorted())
    }

    @Test
    fun stores() {
        assertEquals(ids("stores", "active"), snapshot.activeStores().map { it.id }.sorted())
        assertEquals(ids("stores", "deleted"), snapshot.stores.values.map { it.value }.filter { it.isDeleted }.map { it.id }.sorted())
    }

    @Test
    fun products() {
        assertEquals(ids("products", "active"), snapshot.activeProducts().map { it.id }.sorted())
        assertEquals(ids("products", "deleted"), snapshot.products.values.map { it.value }.filter { it.isDeleted }.map { it.id }.sorted())
    }

    @Test
    fun categories() {
        // Ordre non trié : on compare tel quel (rangées d'abord, puis les noms sans fichier par ordre alphabétique).
        fun names(key: String) = expected["categories"]!!.jsonObject[key]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(names("storeType"), Categories.names(snapshot, CategoryKind.STORE_TYPE))
        assertEquals(names("aisle"), Categories.names(snapshot, CategoryKind.AISLE))
        assertEquals(names("linkedToAlimentation"), Categories.aisles(snapshot, "Alimentation").first)
        // Tris (0.7.3) : l'ordre choisi vaut partout ; l'ordre manuel ne change pas.
        val history = folder.loadHistory()
        for ((sort, key) in listOf(CategorySort.NAME to "aisleByName", CategorySort.MODIFIED to "aisleByModified", CategorySort.USED to "aisleByUsed", CategorySort.MANUAL to "aisle")) {
            val ordered = Categories.ordered(snapshot, history, mapOf(CategoryKind.AISLE to sort))
            assertEquals(names(key), Categories.names(ordered, CategoryKind.AISLE))
            assertEquals(names("storeType"), Categories.names(ordered, CategoryKind.STORE_TYPE))
        }
        for ((kind, counts) in expected["categories"]!!.jsonObject["purchased"]!!.jsonObject) {
            assertEquals(counts.jsonObject.mapValues { it.value.jsonPrimitive.content.toInt() }, Categories.purchased(snapshot, history, kind))
        }
    }

    @Test
    fun photos() {
        // Les photos sont à côté de leur objet ; le conflit Syncthing sur une photo est ignoré.
        assertEquals(ids("photos"), snapshot.photos.sorted())
        assertEquals(1, snapshot.photos.count { it.startsWith("products/") })
    }

    @Test
    fun lists() {
        assertEquals(ids("lists", "active"), snapshot.activeLists().map { it.id }.sorted())
        assertEquals(ids("lists", "archived"), snapshot.archivedLists().map { it.id }.sorted())
        assertEquals(ids("lists", "deleted"), snapshot.lists.values.map { it.list.value }.filter { it.isDeleted }.map { it.id }.sorted())
        assertEquals(ids("lists", "ignoredFolders"), snapshot.ignoredListFolders.sorted())
        val itemsExpected = expected["lists"]!!.jsonObject["items"]!!.jsonObject
        for ((listId, exp) in itemsExpected) {
            val items = snapshot.lists.getValue(listId).items.values.map { it.value }
            val e = exp.jsonObject
            fun list(k: String) = e[k]!!.jsonArray.map { it.jsonPrimitive.content }.sorted()
            assertEquals(list("active"), items.filter { !it.isDeleted }.map { it.id }.sorted())
            assertEquals(list("checked"), items.filter { !it.isDeleted && it.checked }.map { it.id }.sorted())
            assertEquals(list("deleted"), items.filter { it.isDeleted }.map { it.id }.sorted())
        }
    }

    @Test
    fun conflicts() {
        val exp = expected["conflicts"]!!.jsonArray.map { it.jsonObject }
        assertEquals(exp.size, snapshot.conflicts.size)
        for (e in exp) {
            val c = snapshot.conflicts.single { it.originalPath == e["original"]!!.jsonPrimitive.content }
            assertEquals(e["copy"]!!.jsonPrimitive.content, c.copyPath)
            assertEquals(e["newest"]!!.jsonPrimitive.content.uppercase(), c.newest.name)
            if (c.newest == ConflictNewest.COPY) {
                // La version affichée est celle de la copie, plus récente.
                val id = c.originalPath.substringAfterLast('/').removeSuffix(".json")
                assertTrue(snapshot.cards.getValue(id).value.notes!!.contains("7 tampons"))
            }
        }
        // Conflit sur _list.json : la copie, plus ancienne, n'est pas affichée.
        assertEquals("Courses de la semaine", snapshot.list("be91b6ea-8fed-5261-91f7-c443ca8505d3")!!.name)
    }

    @Test
    fun noProblemsExceptKnownOnes() {
        assertEquals(ids("problems"), snapshot.problems.map { it.path }.sorted())
        snapshot.problems.forEach { assertTrue("abîmé" in it.message) }
    }

    @Test
    fun checkouts() {
        assertEquals(ids("checkouts", "active"), snapshot.activeCheckouts().map { it.id }.sorted())
        assertEquals(ids("checkouts", "deleted"), snapshot.checkouts.values.map { it.value }.filter { it.isDeleted }.map { it.id }.sorted())
        val c = snapshot.activeCheckouts().single()
        assertEquals(23.45, c.total)
        assertTrue(c.otherItems)
        assertEquals(listOf("Pommes", "Éponges", "Bougies"), c.items.map { it.name })
        assertTrue(snapshot.photo(MarkGoFolder.CHECKOUTS, c.id, PhotoSlot.TICKET) != null)
        val fromCheckouts = Histories.purchases(snapshot, folder.loadHistory()).filter { it.checkoutId != null }
        assertEquals(expected["checkouts"]!!.jsonObject["purchases"]!!.jsonPrimitive.content.toInt(), fromCheckouts.size)
        assertTrue(fromCheckouts.all { it.storeId == c.storeId && it.at == c.at })
    }

    @Test
    fun historyAndSuggestions() {
        val history = folder.loadHistory()
        val h = expected["history"]!!.jsonObject
        assertEquals(h["parsedLines"]!!.jsonPrimitive.content.toInt(), history.parsedLines)
        assertEquals(h["ignoredLines"]!!.jsonPrimitive.content.toInt(), history.ignoredLines)
        // Le journal et sa copie de conflit sont réunis sans doublon.
        assertEquals(h["purchases"]!!.jsonPrimitive.content.toInt(), history.purchases.size)
        assertEquals(ids("history", "cancelledPurchases"), history.cancelled.sorted())

        val sug = expected["suggestions"]!!.jsonObject
        val now = java.time.Instant.parse(sug["now"]!!.jsonPrimitive.content)
        val all = Histories.suggestions(snapshot, history, now)
        assertEquals(sug["order"]!!.jsonArray.map { it.jsonPrimitive.content }, all.map { it.product.id })
        val ratios = sug["ratios"]!!.jsonObject
        for (s in all) assertEquals(ratios[s.product.id]!!.jsonPrimitive.content.toDouble(), Math.round(s.ratio * 10000) / 10000.0)
        val forList = sug["forList"]!!.jsonObject
        assertEquals(
            forList["order"]!!.jsonArray.map { it.jsonPrimitive.content },
            Histories.suggestions(snapshot, history, now, forList["listId"]!!.jsonPrimitive.content).map { it.product.id },
        )
    }
}
