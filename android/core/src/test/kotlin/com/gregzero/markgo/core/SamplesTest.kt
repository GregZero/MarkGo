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
    }

    @Test
    fun noProblemsExceptKnownOnes() {
        assertEquals(emptyList(), snapshot.problems)
    }
}
