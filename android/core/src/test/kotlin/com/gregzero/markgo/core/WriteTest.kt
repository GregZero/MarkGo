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
import kotlin.test.assertFalse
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
        val kept = Card.create("Gardée")
        val gone = Card.create("Jetée")
        val restored = Card.create("Restaurée")
        listOf(kept, gone, restored).forEach { folder.saveCard(it) }
        folder.savePhoto(photoPath("cards", kept.id, PhotoSlot.FRONT), byteArrayOf(1, 2, 3))
        folder.savePhoto(photoPath("cards", gone.id, PhotoSlot.FRONT), byteArrayOf(1, 2, 3))
        folder.savePhoto(photoPath("cards", gone.id, PhotoSlot.ICON), byteArrayOf(4, 5, 6))
        folder.load().cards.let { folder.deleteCard(it.getValue(gone.id)); folder.deleteCard(it.getValue(restored.id)) }

        folder.restoreCard(folder.load().cards.getValue(restored.id))
        assertEquals(setOf("Gardée", "Restaurée"), folder.load().activeCards().map { it.name }.toSet())

        assertEquals(1, folder.emptyTrash(folder.load()))
        val after = folder.load()
        assertEquals(setOf(kept.id, restored.id), after.cards.keys)
        // Les photos de la carte effacée partent avec elle.
        assertEquals(setOf(photoPath("cards", kept.id, PhotoSlot.FRONT)), after.photos)
    }

    @Test
    fun photosLiveNextToTheirObject() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val card = Card.create("Carte")
        folder.saveCard(card)
        val path = photoPath("cards", card.id, PhotoSlot.BACK)
        folder.savePhoto(path, byteArrayOf(1, 2))
        folder.savePhoto(path, byteArrayOf(3, 4))
        assertTrue(folder.readPhoto(path)!!.contentEquals(byteArrayOf(3, 4)))
        assertEquals(path, folder.load().photo("cards", card.id, PhotoSlot.BACK))
        assertEquals(setOf("${card.id}.json", "${card.id}.back.jpg"), dir.resolve("cards").listDirectoryEntries().map { it.name }.toSet())
        folder.deletePhoto(path)
        assertEquals(null, folder.load().photo("cards", card.id, PhotoSlot.BACK))
        assertFailsWith<IllegalArgumentException> { folder.savePhoto("cards/x.jpg", byteArrayOf(1)) }
    }

    @Test
    fun migrationFromSchema1MovesPhotos() {
        val dir = Files.createTempDirectory("markgo")
        val cardId = "d923744d-ed0a-5777-9cd6-a5b4c12afb85"
        val storeId = "0a8dd64f-b1fe-538c-951f-86aeaa218bd2"
        val front = byteArrayOf(1, 1)
        val icon = byteArrayOf(2, 2)
        val hFront = sha256(front)
        val hIcon = sha256(icon)
        Files.createDirectories(dir.resolve("photos"))
        Files.write(dir.resolve("photos/$hFront.jpg"), front)
        Files.write(dir.resolve("photos/$hIcon.jpg"), icon)
        Files.write(dir.resolve("photos/${"a".repeat(64)}.jpg"), byteArrayOf(9)) // non référencée : gardée
        dir.resolve("markgo.json").writeText("""{ "schemaVersion": 1 }""")
        Files.createDirectories(dir.resolve("cards"))
        Files.createDirectories(dir.resolve("stores"))
        dir.resolve("cards/$cardId.json").writeText(
            """{ "id": "$cardId", "name": "Carte", "photoFront": "$hFront", "photoBack": "${"0".repeat(64)}",
               "loyaltyTier": "gold", "createdAt": "2026-10-01T08:00:00Z", "updatedAt": "2026-10-01T08:00:00Z" }""",
        )
        dir.resolve("stores/$storeId.json").writeText(
            """{ "id": "$storeId", "name": "Magasin", "iconPhoto": "$hIcon", "createdAt": "2026-10-01T08:00:00Z", "updatedAt": "2026-10-01T08:00:00Z" }""",
        )

        val folder = MarkGoFolder(LocalFolderStore(dir))
        assertTrue((folder.status() as FolderStatus.Ready).needsMigration)
        assertEquals(2, folder.migrate())
        assertEquals(FolderStatus.Ready(SCHEMA_VERSION, readOnly = false), folder.status())

        val snapshot = folder.load()
        assertEquals(setOf("cards/$cardId.front.jpg", "stores/$storeId.icon.jpg"), snapshot.photos)
        assertTrue(Files.readAllBytes(dir.resolve("cards/$cardId.front.jpg")).contentEquals(front))
        val raw = Codec.parseObject(dir.resolve("cards/$cardId.json").readText())
        assertTrue("photoFront" !in raw && "photoBack" !in raw)
        assertEquals("gold", raw["loyaltyTier"]!!.jsonPrimitive.content)
        assertEquals(listOf("a".repeat(64) + ".jpg"), dir.resolve("photos").listDirectoryEntries().map { it.name })
        // Rejouer ne change rien.
        assertEquals(0, folder.migrate())
    }

    private fun sha256(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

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

    @Test
    fun checkoutTakesCheckedItemsOnly() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val t = Instant.parse("2026-12-19T10:00:00Z")
        val store = Store(id = newId(), name = "Épicerie", createdAt = t, updatedAt = t).also { folder.saveStore(it) }
        val milk = Product(id = newId(), name = "Lait", createdAt = t, updatedAt = t).also { folder.saveProduct(it) }
        val list = ShoppingList(id = newId(), name = "Lundi", createdAt = t, updatedAt = t).also { folder.saveList(it) }
        folder.saveItem(list.id, ListItem(id = newId(), productId = milk.id, quantity = 2.0, checked = true, createdAt = t, updatedAt = t))
        folder.saveItem(list.id, ListItem(id = newId(), name = "Fleurs", createdAt = t.plusMillis(1), updatedAt = t))
        var s = folder.load()
        val c = folder.checkout(s, list.id, store.id, 12.5, otherItems = true, now = t)
        s = folder.load()
        // L'article payé reste dans la liste, coché, avec le lien vers le passage (0.6.16).
        assertEquals(listOf("Fleurs", "Lait"), s.listItems(list.id).map { s.itemName(it) })
        val paid = s.listItems(list.id).last()
        assertTrue(paid.checked)
        assertEquals(c.id, paid.checkoutId)
        assertTrue(s.isPaid(paid))
        assertEquals(0.0, s.quantityInList(list.id, milk.id))
        val saved = s.checkout(c.id)!!
        assertEquals(listOf("Lait"), saved.items.map { it.name })
        assertEquals(2.0, saved.items.single().quantity)
        assertEquals(12.5, saved.total)
        assertEquals("Lundi", saved.listName)
        val bought = Histories.purchases(s, folder.loadHistory())
        assertEquals(listOf(milk.id), bought.map { it.productId })
        assertEquals(store.id, bought.single().storeId)
        // Deuxième passage : il ne reste rien de coché.
        assertTrue(folder.checkout(s, list.id, null, null, false, t).items.isEmpty())
        // Supprimé : ses achats ne comptent plus, et vider la corbeille efface le fichier et sa photo.
        folder.savePhoto(photoPath(MarkGoFolder.CHECKOUTS, c.id, PhotoSlot.TICKET), byteArrayOf(1, 2, 3))
        s = folder.load()
        folder.saveCheckout(saved.copy(deletedAt = t, updatedAt = t), s.checkouts[c.id]!!.raw)
        s = folder.load()
        assertTrue(Histories.purchases(s, folder.loadHistory()).isEmpty())
        // Passage supprimé : l'article revient dans le panier.
        assertFalse(s.isPaid(s.listItems(list.id).last()))
        assertEquals(2.0, s.quantityInList(list.id, milk.id))
        // Décocher un article payé retire le lien.
        val stored = s.lists[list.id]!!.items.values.single { it.value.productId == milk.id }
        folder.setChecked(newId(), folder.loadHistory(), list.id, stored, false, t)
        assertEquals(null, folder.load().lists[list.id]!!.items[stored.value.id]!!.value.checkoutId)
        folder.emptyTrash(s)
        assertFalse(dir.resolve("checkouts/${c.id}.json").toFile().exists())
        assertFalse(dir.resolve("checkouts/${c.id}.ticket.jpg").toFile().exists())
    }

    @Test
    fun freeCheckoutItemsGoToCatalogue() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val t = Instant.parse("2026-12-19T10:00:00Z")
        val milk = Product(id = newId(), name = "Lait", createdAt = t, updatedAt = t).also { folder.saveProduct(it) }
        val (items, created) = linkFreeItems(
            folder.load(),
            listOf(CheckoutItem(name = " lait "), CheckoutItem(name = "Bougies"), CheckoutItem(name = "bougies", quantity = 2.0), CheckoutItem(productId = milk.id)),
            t,
        )
        assertEquals(listOf(milk.id, created.single().id, created.single().id, milk.id), items.map { it.productId })
        assertEquals("Bougies", created.single().name)
        assertEquals(AISLE_TO_COMPLETE, created.single().category)
        assertEquals(2.0, items[2].quantity)
    }

    @Test
    fun shoppingCheckUncheckCopyAndTrash() {
        val dir = Files.createTempDirectory("markgo")
        val folder = MarkGoFolder(LocalFolderStore(dir))
        folder.initialize()
        val device = "11111111-2222-4333-8444-555555555555"
        val t = Instant.parse("2026-12-04T10:00:00Z")
        val store = Store(id = newId(), name = "Épicerie", createdAt = t, updatedAt = t).also { folder.saveStore(it) }
        val milk = Product(id = newId(), name = "Lait", barcode = Barcode("3000000000017", "EAN_13"), storeId = store.id, createdAt = t, updatedAt = t)
        folder.saveProduct(milk)
        val list = ShoppingList(id = newId(), name = "Samedi", createdAt = t, updatedAt = t).also { folder.saveList(it) }
        val item = ListItem(id = newId(), productId = milk.id, quantity = 2.0, createdAt = t, updatedAt = t)
        folder.saveItem(list.id, item)
        folder.saveItem(list.id, ListItem(id = newId(), name = "Fleurs", createdAt = t.plusMillis(1), updatedAt = t))

        var s = folder.load()
        assertEquals(milk.id, s.productByBarcode(" 3000000000017 ")?.id)
        assertEquals(2.0, s.quantityInList(list.id, milk.id))
        // Cocher met dans le panier sans rien écrire dans l'historique (0.6.15).
        folder.setChecked(device, folder.loadHistory(), list.id, s.lists[list.id]!!.items[item.id]!!, true, t)
        s = folder.load()
        assertEquals(0, folder.loadHistory().purchases.size)
        assertEquals(item.id, s.listItems(list.id).last().id)
        // Achat écrit par une version précédente : décocher l'annule encore.
        folder.appendHistory(device, mapOf("type" to "purchase", "productId" to milk.id, "itemId" to item.id), t)
        var h = folder.loadHistory()
        folder.setChecked(device, h, list.id, s.lists[list.id]!!.items[item.id]!!, false, t)
        h = folder.loadHistory()
        assertEquals(0, h.purchases.size)
        assertEquals(1, h.cancelled.size)
        assertEquals(2, dir.resolve("history/$device.jsonl").readText().trim().lines().size)

        s = folder.load()
        // Couleurs et texte de l'icône repris (0.7.3) ; l'enseigne d'une liste d'avant 0.7.3 reste dans son fichier.
        dir.resolve("lists/${list.id}/_list.json").writeText("""{ "id": "${list.id}", "name": "Samedi", "storeId": "${store.id}", "createdAt": "2026-10-01T08:00:00Z", "updatedAt": "2026-10-01T08:00:00Z" }""")
        s = folder.load()
        folder.saveList(s.lists[list.id]!!.list.value.copy(color = "#1976D2", iconText = "S"), s.lists[list.id]!!.list.raw)
        assertTrue(dir.resolve("lists/${list.id}/_list.json").readText().contains(store.id))
        s = folder.load()
        val again = folder.copyList(s, list.id, "Samedi suivant", t)
        assertEquals(listOf("#1976D2", "S"), listOf(again.color, again.iconText))
        s = folder.load()
        assertEquals(listOf("Lait", "Fleurs"), s.listItems(again.id).map { s.itemName(it) })

        folder.deleteItem(list.id, s.lists[list.id]!!.items[item.id]!!)
        folder.deleteProduct(s.products[milk.id]!!)
        folder.deleteList(s.lists[again.id]!!.list)
        s = folder.load()
        assertEquals(1, s.activeLists().size)
        assertEquals(2, folder.emptyTrash(s))
        s = folder.load()
        assertEquals(listOf(list.id), s.lists.keys.toList())
        assertEquals(1, s.lists[list.id]!!.items.size)
        assertTrue(s.products.isEmpty())
    }

    @Test
    fun resolveConflictsAndProblems() {
        val dir = copyOfSamples()
        val folder = MarkGoFolder(LocalFolderStore(dir))
        var snapshot = folder.load()
        val card = snapshot.conflicts.single { it.originalPath.startsWith("cards/") }
        assertEquals("ABCDEFG", card.device)
        assertEquals("2026-12-01 09:15", card.date)
        val detail = folder.conflictDetail(card)
        assertTrue(detail.differences.any { it.field == "notes" && it.copy!!.contains("7 tampons") })
        assertTrue(detail.differences.none { it.field == "updatedAt" })

        // Garder la copie : réécrite sous le nom d'origine avec un updatedAt neuf, copie effacée.
        val now = Instant.parse("2026-12-06T10:00:00Z")
        folder.resolveConflict(card, keepCopy = true, now = now)
        val raw = Codec.parseObject(dir.resolve(card.originalPath).readText())
        assertTrue(raw["notes"]!!.jsonPrimitive.content.contains("7 tampons"))
        assertEquals("2026-12-06T10:00:00.000Z", raw["updatedAt"]!!.jsonPrimitive.content)
        assertTrue(Files.notExists(dir.resolve(card.copyPath)))

        // Garder l'original de la liste.
        folder.resolveConflict(snapshot.conflicts.single { it.originalPath.endsWith("_list.json") }, keepCopy = false, now = now)
        snapshot = folder.load()
        assertTrue(snapshot.conflicts.isEmpty())
        assertEquals("Courses de la semaine", snapshot.list("be91b6ea-8fed-5261-91f7-c443ca8505d3")!!.name)

        // Copie vide : signalée, et impossible à garder.
        val id = "11111111-2222-4333-8444-555555555555"
        folder.saveCard(Card(id = id, name = "A", createdAt = now, updatedAt = now))
        dir.resolve("cards/$id.sync-conflict-20261201-091500-XYZ.json").writeText("")
        snapshot = folder.load()
        val bad = snapshot.conflicts.single { it.originalPath == "cards/$id.json" }
        assertEquals(ConflictNewest.UNKNOWN, bad.newest)
        assertFailsWith<IllegalStateException> { folder.resolveConflict(bad, keepCopy = true) }
        assertTrue(snapshot.problems.any { it.path == bad.copyPath && "vide" in it.message })

        // Fichier abîmé effacé sur demande ; les chemins hors des fiches sont refusés.
        val problem = snapshot.problems.single { it.path.startsWith("stores/") }
        folder.deleteProblemFile(problem)
        assertFailsWith<IllegalArgumentException> { folder.deleteProblemFile(Problem("markgo.json", "")) }
        assertTrue(folder.load().problems.none { it.path == problem.path })
    }

    @Test
    fun exportZip() {
        val dir = copyOfSamples()
        val out = java.io.ByteArrayOutputStream()
        val count = MarkGoFolder(LocalFolderStore(dir)).exportZip(out)
        val names = mutableListOf<String>()
        java.util.zip.ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                names += e.name
                if (e.name == "MarkGo/markgo.json") assertTrue(zip.readBytes().decodeToString().contains("schemaVersion"))
            }
        }
        assertEquals(count, names.size)
        assertTrue("MarkGo/cards/d923744d-ed0a-5777-9cd6-a5b4c12afb85.front.jpg" in names)
        assertTrue(names.any { it.startsWith("MarkGo/history/") })
        assertTrue(names.none { it.endsWith(".tmp") })
    }
}
