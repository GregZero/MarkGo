package com.gregzero.markgo.core

import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlin.io.path.isDirectory
import kotlin.io.path.name

data class FolderEntry(val name: String, val isDirectory: Boolean)

/**
 * Accès au dossier MarkGo. Les chemins sont relatifs à la racine, séparés par `/`.
 * Implémentations : [LocalFolderStore] (JVM, tests) et le Storage Access Framework côté Android.
 */
interface FolderStore {
    /** Contenu d'un dossier ; liste vide s'il n'existe pas. `""` désigne la racine. */
    fun list(dir: String): List<FolderEntry>

    /** Contenu d'un fichier texte, ou `null` s'il n'existe pas. */
    fun readText(path: String): String?

    /** Écrit un fichier sans qu'un lecteur puisse voir un contenu partiel (DATA_FORMAT.md § 6.1). Crée les dossiers parents. */
    fun writeTextAtomic(path: String, text: String)
}

class LocalFolderStore(private val root: Path) : FolderStore {
    override fun list(dir: String): List<FolderEntry> {
        val path = resolve(dir)
        if (!path.isDirectory()) return emptyList()
        return Files.list(path).use { stream ->
            stream.map { FolderEntry(it.name, it.isDirectory()) }.toList()
        }
    }

    override fun readText(path: String): String? {
        val file = resolve(path)
        return if (Files.isRegularFile(file)) Files.readString(file) else null
    }

    override fun writeTextAtomic(path: String, text: String) {
        val target = resolve(path)
        Files.createDirectories(target.parent)
        val tmp = target.resolveSibling(".${target.name}.${UUID.randomUUID().toString().take(8)}.tmp")
        try {
            Files.writeString(tmp, text)
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }

    private fun resolve(path: String): Path = if (path.isEmpty()) root else root.resolve(path)
}
