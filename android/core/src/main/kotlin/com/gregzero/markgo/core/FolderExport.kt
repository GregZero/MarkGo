package com.gregzero.markgo.core

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Export de tout le dossier en un fichier zip (DATA_FORMAT.md § 12) : fiches, photos, journaux, copies de conflit.
 * Les fichiers temporaires `*.tmp` sont laissés de côté. Le zip décompressé est un dossier MarkGo complet.
 */
object FolderExport {
    /** Dossier racine dans le zip. */
    const val ROOT = "MarkGo/"

    /** Écrit le zip dans [out] (sans le fermer) ; renvoie le nombre de fichiers exportés. */
    fun write(store: FolderStore, out: OutputStream): Int {
        val zip = ZipOutputStream(out)
        var count = 0
        fun walk(dir: String) {
            for (entry in store.list(dir).sortedBy { it.name }) {
                val path = if (dir.isEmpty()) entry.name else "$dir/${entry.name}"
                if (entry.isDirectory) {
                    walk(path)
                    continue
                }
                if (entry.name.endsWith(".tmp")) continue
                val bytes = store.readBytes(path) ?: continue
                zip.putNextEntry(ZipEntry(ROOT + path))
                zip.write(bytes)
                zip.closeEntry()
                count++
            }
        }
        walk("")
        zip.finish()
        zip.flush()
        return count
    }

    /** Nom proposé pour le fichier, par exemple `MarkGo-2026-12-06.zip`. */
    fun fileName(date: java.time.LocalDate = java.time.LocalDate.now()) = "MarkGo-$date.zip"
}
