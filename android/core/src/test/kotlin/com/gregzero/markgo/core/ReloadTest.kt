package com.gregzero.markgo.core

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame

/** Relecture rapide (0.6.2) : un fichier inchangé n'est pas redécodé, un fichier modifié l'est. */
class ReloadTest {

    /** Stockage qui rend le même tableau tant que le fichier n'a pas changé, comme le stockage Android. */
    private class CachingStore(private val inner: LocalFolderStore, private val root: Path) : FolderStore by inner {
        private val cache = HashMap<String, Pair<Long, ByteArray>>()
        override fun readBytes(path: String): ByteArray? {
            val file = root.resolve(path)
            if (!Files.isRegularFile(file)) return null
            val stamp = Files.getLastModifiedTime(file).toMillis() * 31 + Files.size(file)
            cache[path]?.let { (s, bytes) -> if (s == stamp) return bytes }
            return inner.readBytes(path)!!.also { cache[path] = stamp to it }
        }
    }

    @Test
    fun unchangedFilesAreNotDecodedAgain() {
        val dir = Files.createTempDirectory("markgo-reload")
        val folder = MarkGoFolder(CachingStore(LocalFolderStore(dir), dir))
        folder.initialize()
        val now = Timestamps.now()
        val a = Product(id = newId(), name = "Lait", createdAt = now, updatedAt = now)
        val b = Product(id = newId(), name = "Pain", createdAt = now, updatedAt = now)
        folder.saveProduct(a)
        folder.saveProduct(b)

        val first = folder.load()
        val second = folder.load()
        assertSame(first.products[a.id], second.products[a.id])

        // Modification par un autre appareil : nouveau contenu, nouvelle date.
        val file = dir.resolve("products/${b.id}.json")
        file.writeText(file.toFile().readText().replace("Pain", "Pain complet"))
        Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000))
        val third = folder.load()
        assertSame(second.products[a.id], third.products[a.id])
        assertNotSame(second.products[b.id], third.products[b.id])
        assertEquals("Pain complet", third.products[b.id]!!.value.name)
    }
}
