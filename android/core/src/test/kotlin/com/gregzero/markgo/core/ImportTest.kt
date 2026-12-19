package com.gregzero.markgo.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import kotlin.io.path.copyToRecursively
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Mêmes cas que le test web « import zip » (web/test/core.test.js). */
class ImportTest {
    private val samples: Path = Paths.get(System.getProperty("markgo.samples"))

    private fun exportSamples(): ByteArray {
        val dir = Files.createTempDirectory("markgo-src")
        @OptIn(kotlin.io.path.ExperimentalPathApi::class)
        samples.copyToRecursively(dir, followLinks = false, overwrite = true)
        val out = ByteArrayOutputStream()
        MarkGoFolder(LocalFolderStore(dir)).exportZip(out)
        return out.toByteArray()
    }

    @Test
    fun mergeThenReplace() {
        val zip = exportSamples()
        val src = MarkGoFolder(LocalFolderStore(samples)).load()
        val folder = MarkGoFolder(LocalFolderStore(Files.createTempDirectory("markgo-imp")))
        folder.initialize()

        folder.importZip(ByteArrayInputStream(zip), FolderImport.Mode.MERGE)
        var s = folder.load()
        assertEquals(src.activeCards().map { it.id }.sorted(), s.activeCards().map { it.id }.sorted())
        assertEquals(src.photos.sorted(), s.photos.sorted())
        val purchases = folder.loadHistory().purchases.size
        assertEquals(MarkGoFolder(LocalFolderStore(samples)).loadHistory().purchases.size, purchases)

        // Fusion : la fiche locale plus récente reste, le magasin local aussi, l'historique n'est pas doublé.
        val card = s.cards.getValue(s.activeCards().first().id)
        val later = Instant.parse("2030-01-01T00:00:00Z")
        folder.saveCard(card.value.copy(name = "Renommée ici", updatedAt = later), card.raw)
        val extra = Store(id = newId(), name = "Magasin local", createdAt = later, updatedAt = later)
        folder.saveStore(extra)
        folder.importZip(ByteArrayInputStream(zip), FolderImport.Mode.MERGE)
        s = folder.load()
        assertEquals("Renommée ici", s.cards.getValue(card.value.id).value.name)
        assertTrue(!s.stores.getValue(extra.id).value.isDeleted)
        assertEquals(purchases, folder.loadHistory().purchases.size)

        // Remplacer : le zip l'emporte, le magasin local part à la corbeille.
        val res = folder.importZip(ByteArrayInputStream(zip), FolderImport.Mode.REPLACE)
        s = folder.load()
        assertEquals(src.cards.getValue(card.value.id).value.name, s.cards.getValue(card.value.id).value.name)
        assertTrue(s.stores.getValue(extra.id).value.isDeleted)
        assertTrue(res.deleted >= 1)

        val notMarkGo = ByteArrayOutputStream().also { out ->
            java.util.zip.ZipOutputStream(out).use { z -> z.putNextEntry(java.util.zip.ZipEntry("a.txt")); z.write(1); z.closeEntry() }
        }.toByteArray()
        assertFailsWith<FolderImport.ImportException> { folder.importZip(ByteArrayInputStream(notMarkGo), FolderImport.Mode.MERGE) }
    }
}
