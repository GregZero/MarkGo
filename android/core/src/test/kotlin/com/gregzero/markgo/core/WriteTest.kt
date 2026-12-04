package com.gregzero.markgo.core

import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import kotlin.io.path.copyToRecursively
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class WriteTest {
    private val samples: Path = Paths.get(System.getProperty("markgo.samples"))

    private fun copyOfSamples(): Path {
        val dir = Files.createTempDirectory("markgo")
        @OptIn(kotlin.io.path.ExperimentalPathApi::class)
        samples.copyToRecursively(dir, followLinks = false, overwrite = true)
        return dir
    }

    @Test
    fun unknownFieldsAreKeptOnRewrite() {
        val dir = copyOfSamples()
        val folder = MarkGoFolder(LocalFolderStore(dir))
        val stored = folder.load().cards.values.single { it.raw?.containsKey("loyaltyTier") == true }
        val now = Instant.parse("2026-12-04T10:00:00Z")
        folder.saveCard(stored.value.copy(name = "Brico Plus (pro)", updatedAt = now), stored.raw)

        val raw = Codec.parseObject(dir.resolve("cards/${stored.value.id}.json").readText())
        assertEquals("gold", raw["loyaltyTier"]!!.jsonPrimitive.content)
        assertEquals("Brico Plus (pro)", raw["name"]!!.jsonPrimitive.content)
        assertEquals("2026-12-04T10:00:00.000Z", raw["updatedAt"]!!.jsonPrimitive.content)
        assertEquals("CODE_128", raw["barcode"]!!.jsonObject["format"]!!.jsonPrimitive.content)
    }

    @Test
    fun clearedFieldsAreRemoved() {
        val dir = copyOfSamples()
        val folder = MarkGoFolder(LocalFolderStore(dir))
        val stored = folder.load().cards.values.single { it.value.account != null }
        folder.saveCard(stored.value.copy(account = null, notes = null), stored.raw)
        val raw = Codec.parseObject(dir.resolve("cards/${stored.value.id}.json").readText())
        assertTrue("account" !in raw && "notes" !in raw)
    }

    @Test
    fun createAndSoftDelete() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        assertEquals(FolderStatus.Empty, folder.status())
        folder.initialize()
        assertEquals(FolderStatus.Ready(SCHEMA_VERSION, false), folder.status())

        val card = Card.create("Carte test").copy(barcode = Barcode("1234", "CODE_128"))
        folder.saveCard(card)
        val stored = folder.load().cards.getValue(card.id)
        assertEquals(card, stored.value)

        folder.deleteCard(stored)
        val after = folder.load()
        assertNotNull(after.cards.getValue(card.id).value.deletedAt)
        assertTrue(after.activeCards().isEmpty())
        // Aucun fichier temporaire ne reste.
        assertEquals(listOf("${card.id}.json"), dir.resolve("cards").listDirectoryEntries().map { it.name })
    }

    @Test
    fun storeEditAndSoftDelete() {
        val dir = copyOfSamples()
        val folder = MarkGoFolder(LocalFolderStore(dir))
        val stored = folder.load().stores.values.first { !it.value.isDeleted }
        val now = Instant.parse("2026-12-04T10:00:00Z")
        folder.saveStore(stored.value.copy(address = "1 rue du Test", updatedAt = now), stored.raw)
        val edited = folder.load().stores.getValue(stored.value.id)
        assertEquals("1 rue du Test", edited.value.address)

        folder.deleteStore(edited)
        val after = folder.load()
        assertNotNull(after.stores.getValue(stored.value.id).value.deletedAt)
        assertEquals(null, after.store(stored.value.id))
    }

    @Test
    fun trashRestoreAndEmpty() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val shared = folder.savePhoto(byteArrayOf(1, 2, 3))
        val own = folder.savePhoto(byteArrayOf(4, 5, 6))
        val kept = Card.create("Gardée").copy(photoFront = shared)
        val gone = Card.create("Jetée").copy(photoFront = shared, iconPhoto = own)
        val restored = Card.create("Restaurée")
        listOf(kept, gone, restored).forEach { folder.saveCard(it) }
        folder.load().cards.let { folder.deleteCard(it.getValue(gone.id)); folder.deleteCard(it.getValue(restored.id)) }

        folder.restoreCard(folder.load().cards.getValue(restored.id))
        assertEquals(setOf("Gardée", "Restaurée"), folder.load().activeCards().map { it.name }.toSet())

        assertEquals(1, folder.emptyTrash(folder.load()))
        val after = folder.load()
        assertEquals(setOf(kept.id, restored.id), after.cards.keys)
        // La photo encore utilisée par une autre carte reste ; celle de la carte effacée part.
        assertEquals(setOf(shared), after.photos)
    }

    @Test
    fun photosAreStoredOnceByHash() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val hash = folder.savePhoto(jpeg)
        assertEquals(MarkGoFolder.sha256(jpeg), hash)
        assertEquals(hash, folder.savePhoto(jpeg))
        assertEquals(listOf("$hash.jpg"), dir.resolve("photos").listDirectoryEntries().map { it.name })
        assertTrue(folder.readPhoto(hash)!!.contentEquals(jpeg))
        assertTrue(hash in folder.load().photos)
    }

    @Test
    fun samplePhotoNamesMatchTheirHash() {
        val photos = samples.resolve("photos").listDirectoryEntries()
        assertTrue(photos.isNotEmpty())
        for (p in photos) assertEquals(p.name.removeSuffix(".jpg"), MarkGoFolder.sha256(Files.readAllBytes(p)))
    }

    @Test
    fun newerSchemaIsReadOnly() {
        val dir = Files.createTempDirectory("markgo")
        dir.resolve("markgo.json").writeText("""{ "schemaVersion": ${SCHEMA_VERSION + 1} }""")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        assertEquals(FolderStatus.Ready(SCHEMA_VERSION + 1, readOnly = true), folder.status())
        assertFailsWith<IllegalStateException> { folder.saveCard(Card.create("x")) }
    }

    @Test
    fun nonEmptyFolderNeedsConfirmation() {
        val dir = Files.createTempDirectory("markgo")
        dir.resolve("notes.txt").writeText("autre chose")
        Files.createDirectory(dir.resolve(".stfolder"))
        assertEquals(FolderStatus.NotMarkGo, MarkGoFolder(LocalFolderStore(dir)).status())
    }

    @Test
    fun timestampsWithoutMillisAreAccepted() {
        assertEquals(Instant.parse("2026-10-15T15:30:00Z"), Timestamps.parse("2026-10-15T15:30:00Z"))
        assertEquals("2026-10-15T15:30:00.000Z", Timestamps.format(Instant.parse("2026-10-15T15:30:00Z")))
    }
}
